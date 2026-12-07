package com.complaintplatform.analysis.infrastructure;

import com.complaintplatform.analysis.application.AnalysisFailedException;
import com.complaintplatform.analysis.application.AnalysisProperties;
import com.complaintplatform.analysis.application.ClusterResult;
import com.complaintplatform.analysis.application.ComplaintAnalyzer;
import com.complaintplatform.complaint.ComplaintText;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * AnalysisConfig가 만든 분석 클라이언트를 진짜 HTTP 서버(127.0.0.1)에 붙여서, 제한 시간과 오류 처리가 실제로 걸리는지 본다.
 * MockRestServiceServer는 requestFactory를 거치지 않으므로 제한 시간 설정은 이렇게만 시험할 수 있다.
 * 느린 서버는 테스트가 끝나면 바로 풀어 준다.
 */
class AnalysisConfigTest {

    /** 제한 시간을 넘기는 테스트에 쓰는 짧은 제한 시간 */
    private static final Duration SHORT_TIMEOUT = Duration.ofMillis(500);
    /** 제때 응답하는 테스트에 쓰는 제한 시간. 처음 호출할 때 클래스를 읽느라 느려도 넘지 않게 넉넉히 둔다. */
    private static final Duration ENOUGH_TIMEOUT = Duration.ofSeconds(3);
    private static final List<ComplaintText> COMPLAINTS = List.of(
            new ComplaintText(11L, "여권 발급 기간", "여권을 새로 만들면 며칠 걸리나요"),
            new ComplaintText(12L, "기초연금 신청 자격", "부모님이 기초연금을 받을 수 있나요"));
    private static final String CLUSTERS_BODY = """
            {"k": 2, "silhouette": 0.5, "documents": 2, "labels": [0, 1],
             "clusters": [{"cluster": 0, "keywords": ["여권"], "count": 1},
                          {"cluster": 1, "keywords": ["기초연금"], "count": 1}],
             "neighbors": [[], []]}
            """;

    /** 서버가 응답을 어디서 멈추고 기다리는지 */
    private enum Stall { NONE, BEFORE_HEADERS, IN_BODY }

    private final CountDownLatch release = new CountDownLatch(1);
    private final ExecutorService executor = Executors.newCachedThreadPool();
    private HttpServer server;

    @AfterEach
    void tearDown() {
        release.countDown();
        if (server != null) {
            server.stop(0);
        }
        executor.shutdownNow();
    }

    /** 운영과 같은 방법(AnalysisConfig#complaintAnalyzer)으로 만든 분석 클라이언트 */
    private static ComplaintAnalyzer configuredAnalyzer(int port, Duration connectTimeout, Duration timeout) {
        return new AnalysisConfig().complaintAnalyzer(URI.create("http://127.0.0.1:" + port),
                new AnalysisProperties(1000, connectTimeout, timeout), JsonMapper.builder().build());
    }

    /** 요청 본문을 다 읽고 status와 body로 응답하는 서버를 띄우고 포트를 돌려준다. stall이면 release까지 기다린다. */
    private int startServer(int status, String body, Stall stall) throws IOException {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            try {
                exchange.getRequestBody().readAllBytes();
                if (stall == Stall.BEFORE_HEADERS) {
                    release.await(10, TimeUnit.SECONDS);
                }
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, bytes.length);
                OutputStream out = exchange.getResponseBody();
                out.write(bytes, 0, 1);
                out.flush();
                if (stall == Stall.IN_BODY) {
                    release.await(10, TimeUnit.SECONDS);   // 본문 첫 1바이트만 보내고 멈춘다
                }
                out.write(bytes, 1, bytes.length - 1);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException e) {
                // 클라이언트가 제한 시간에 연결을 끊었다
            } finally {
                exchange.close();
            }
        });
        server.setExecutor(executor);
        server.start();
        return server.getAddress().getPort();
    }

    @Test
    void 제때_응답하면_결과를_받는다() throws Exception {
        int port = startServer(200, CLUSTERS_BODY, Stall.NONE);

        ClusterResult result = configuredAnalyzer(port, Duration.ofSeconds(1), ENOUGH_TIMEOUT).clusters(COMPLAINTS, null);

        assertThat(result.k()).isEqualTo(2);
        assertThat(result.assignments()).extracting(ClusterResult.Assignment::complaintId).containsExactly(11L, 12L);
    }

    @Test
    void 응답이_제한_시간을_넘기면_기다리지_않고_제한_시간_초과로_알린다() throws Exception {
        int port = startServer(200, CLUSTERS_BODY, Stall.BEFORE_HEADERS);
        ComplaintAnalyzer analyzer = configuredAnalyzer(port, Duration.ofSeconds(1), SHORT_TIMEOUT);

        long start = System.nanoTime();
        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("분석 서버(model-service)가 제한 시간 안에 응답하지 않았습니다.");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void 본문이_도중에_멈춰도_제한_시간_초과로_알린다() throws Exception {
        // 헤더를 받은 뒤라 HttpTimeoutException이 아니라 "closed" IOException이 온다 (ModelServiceAnalyzer#timedOut)
        int port = startServer(200, CLUSTERS_BODY, Stall.IN_BODY);
        ComplaintAnalyzer analyzer = configuredAnalyzer(port, Duration.ofSeconds(1), SHORT_TIMEOUT);

        long start = System.nanoTime();
        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("분석 서버(model-service)가 제한 시간 안에 응답하지 않았습니다.");
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofSeconds(3));
    }

    @Test
    void 서버가_없는_포트면_연결하지_못했다고_알린다() throws Exception {
        int closedPort;
        try (ServerSocket socket = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            closedPort = socket.getLocalPort();
        }
        // 연결 거부가 늦게 오는 환경이어도 제한 시간 초과로 보이지 않게 두 제한 시간을 넉넉히 둔다
        ComplaintAnalyzer analyzer = configuredAnalyzer(closedPort, ENOUGH_TIMEOUT, ENOUGH_TIMEOUT);

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("분석 서버(model-service)에 연결하지 못했습니다.");
    }

    @Test
    void 계산_중에_model_service가_죽어_연결이_끊기면_끊겼다고_알린다() throws Exception {
        // 요청을 받고 응답 없이 연결을 닫는다 (model-service 프로세스가 계산 중에 죽거나 강제로 꺼진 경우)
        try (ServerSocket listener = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            executor.execute(() -> {
                while (!listener.isClosed()) {
                    try (Socket socket = listener.accept()) {
                        socket.getInputStream().read(new byte[8192]);
                    } catch (IOException e) {
                        return;   // 테스트가 끝나 listener가 닫혔다
                    }
                }
            });
            ComplaintAnalyzer analyzer = configuredAnalyzer(listener.getLocalPort(), Duration.ofSeconds(1), ENOUGH_TIMEOUT);

            assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                    .isInstanceOf(AnalysisFailedException.class)
                    .hasMessage("분석 서버(model-service)와의 연결이 도중에 끊겼습니다.");
        }
    }

    @Test
    void 주소에_HTTP가_아닌_프로그램이_있으면_응답_형식_오류로_알린다() throws Exception {
        // 연결을 끊지 않고 HTTP가 아닌 첫 줄로 답한다 (예: 그 포트에 SSH 서버가 있음). 끊긴 것이 아니라 형식이 틀린 것이다.
        try (ServerSocket listener = new ServerSocket(0, 0, InetAddress.getLoopbackAddress())) {
            executor.execute(() -> {
                try (Socket socket = listener.accept()) {
                    socket.getInputStream().read(new byte[8192]);
                    socket.getOutputStream().write("SSH-2.0-OpenSSH_9.6\r\n\r\n".getBytes(StandardCharsets.US_ASCII));
                    socket.getOutputStream().flush();
                    release.await(10, TimeUnit.SECONDS);   // 테스트가 끝날 때까지 연결을 열어 둔다
                } catch (IOException e) {
                    // 테스트가 끝나 연결이 닫혔다
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            });
            ComplaintAnalyzer analyzer = configuredAnalyzer(listener.getLocalPort(), Duration.ofSeconds(1), ENOUGH_TIMEOUT);

            assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                    .isInstanceOf(AnalysisFailedException.class)
                    .hasMessage("분석 서버(model-service)의 응답 형식이 올바르지 않습니다.");
        }
    }

    @Test
    void 민원이_부족하다는_422는_model_service가_만든_이유를_그대로_쓴다() throws Exception {
        int port = startServer(422, "{\"detail\": \"다른 민원과 겹치는 명사가 있는 민원이 2건이라 토픽 7개를 뽑을 수 없습니다.\"}", Stall.NONE);

        assertThatThrownBy(() -> configuredAnalyzer(port, Duration.ofSeconds(1), ENOUGH_TIMEOUT).topics(COMPLAINTS, 7))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("다른 민원과 겹치는 명사가 있는 민원이 2건이라 토픽 7개를 뽑을 수 없습니다.");
    }

    @Test
    void 기다리는_중에_스레드가_끊기면_서버가_멈추는_중이라고_알린다() throws Exception {
        // 서버를 끌 때 작업 스레드 풀이 계산 스레드를 끊는(interrupt) 경우
        int port = startServer(200, CLUSTERS_BODY, Stall.BEFORE_HEADERS);
        ComplaintAnalyzer analyzer = configuredAnalyzer(port, Duration.ofSeconds(1), ENOUGH_TIMEOUT);
        AtomicReference<Throwable> thrown = new AtomicReference<>();
        Thread worker = new Thread(() -> {
            try {
                analyzer.clusters(COMPLAINTS, null);
            } catch (Throwable e) {
                thrown.set(e);
            }
        });

        worker.start();
        Thread.sleep(200);
        worker.interrupt();
        worker.join(3000);

        assertThat(worker.isAlive()).isFalse();
        assertThat(thrown.get())
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("서버가 멈추는 중이라 분석을 끝내지 못했습니다. 다시 요청해 주세요.");
    }
}
