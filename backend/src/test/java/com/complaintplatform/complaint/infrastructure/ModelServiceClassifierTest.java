package com.complaintplatform.complaint.infrastructure;

import com.complaintplatform.complaint.application.Classification;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * model-service 호출. 실제 서버 대신 MockRestServiceServer가 응답한다 (제한 시간 테스트만 진짜 느린 서버를 띄운다).
 */
class ModelServiceClassifierTest {

    private static final String BASE_URL = "http://model-service.test";
    private static final String SUCCESS_BODY = """
            {"category": "행정", "confidence": 0.9168, "model_version": "bilstm-120-v1"}
            """;

    private MockRestServiceServer server;
    private ModelServiceClassifier classifier;

    @BeforeEach
    void setUp() {
        // 테스트용 builder에 mock을 묶은 뒤 그대로 build한다 (requestFactory를 다시 지정하면 mock이 빠진다).
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        classifier = new ModelServiceClassifier(builder.build());
    }

    @Test
    void 제목과_내용을_보내고_분류_결과를_받는다() {
        server.expect(requestTo(BASE_URL + "/predict"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"title": "주민등록등본 발급", "content": "인터넷으로 발급되나요"}
                        """, JsonCompareMode.STRICT))
                .andRespond(withSuccess(SUCCESS_BODY, MediaType.APPLICATION_JSON));

        Optional<Classification> result = classifier.classify("주민등록등본 발급", "인터넷으로 발급되나요");

        assertThat(result).contains(new Classification("행정", new BigDecimal("0.9168"), "bilstm-120-v1"));
        server.verify();
    }

    @Test
    void 확신도는_소수_넷째_자리로_맞춘다() {
        server.expect(requestTo(BASE_URL + "/predict"))
                .andRespond(withSuccess("""
                        {"category": "경제", "confidence": 0.92, "model_version": "bilstm-120-v1"}
                        """, MediaType.APPLICATION_JSON));

        Optional<Classification> result = classifier.classify("제목", "내용");

        assertThat(result).get().extracting(Classification::confidence).isEqualTo(new BigDecimal("0.9200"));
        server.verify();
    }

    @Test
    void 단어가_없어_422를_받으면_실패로_본다() {
        server.expect(requestTo(BASE_URL + "/predict"))
                .andRespond(withStatus(HttpStatusCode.valueOf(422))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"detail\": \"제목과 내용에 분류할 단어가 없습니다.\"}"));

        assertThat(classifier.classify("?!", "")).isEmpty();
        server.verify();
    }

    @Test
    void 서버_오류면_실패로_본다() {
        server.expect(requestTo(BASE_URL + "/predict")).andRespond(withServerError());

        assertThat(classifier.classify("제목", "내용")).isEmpty();
        server.verify();
    }

    @Test
    void model_service가_꺼져서_연결이_거부되면_실패로_본다() {
        server.expect(requestTo(BASE_URL + "/predict")).andRespond(withException(new ConnectException("Connection refused")));

        assertThat(classifier.classify("제목", "내용")).isEmpty();
        server.verify();
    }

    @Test
    void 응답_본문이_비어_있으면_실패로_본다() {
        server.expect(requestTo(BASE_URL + "/predict")).andRespond(withSuccess("", MediaType.APPLICATION_JSON));

        assertThat(classifier.classify("제목", "내용")).isEmpty();
        server.verify();
    }

    static Stream<String> invalidBodies() {
        return Stream.of(
                "not json",
                "{\"category\": \"행정\", \"confidence\": 0.9168}",
                "{\"category\": \"\", \"confidence\": 0.9168, \"model_version\": \"v1\"}",
                "{\"category\": \"행정\", \"model_version\": \"v1\"}",
                "{\"category\": \"행정\", \"confidence\": 1.5, \"model_version\": \"v1\"}",
                "{\"category\": \"행정\", \"confidence\": -0.1, \"model_version\": \"v1\"}",
                "{\"category\": \"" + "가".repeat(51) + "\", \"confidence\": 0.5, \"model_version\": \"v1\"}",
                "{\"category\": \"행정\", \"confidence\": 0.5, \"model_version\": \"" + "v".repeat(31) + "\"}");
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void 응답이_형식에_맞지_않거나_DB에_넣을_수_없는_값이면_실패로_본다(String body) {
        server.expect(requestTo(BASE_URL + "/predict")).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThat(classifier.classify("제목", "내용")).isEmpty();
        server.verify();
    }

    @Test
    void 제한_시간_안에_응답이_없으면_기다리지_않고_실패로_본다() throws Exception {
        CountDownLatch release = new CountDownLatch(1);
        ExecutorService executor = Executors.newSingleThreadExecutor();
        HttpServer slowServer = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        slowServer.createContext("/predict", exchange -> {
            try {
                release.await(10, TimeUnit.SECONDS);   // 테스트가 끝날 때까지 응답하지 않는다
                byte[] body = SUCCESS_BODY.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().add("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, body.length);
                exchange.getResponseBody().write(body);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                exchange.close();
            }
        });
        slowServer.setExecutor(executor);
        slowServer.start();
        try {
            ModelServiceProperties properties = new ModelServiceProperties(
                    URI.create("http://127.0.0.1:" + slowServer.getAddress().getPort()),
                    Duration.ofSeconds(1), Duration.ofMillis(500));
            ModelServiceClassifier slowClassifier = new ModelServiceClassifier(RestClient.builder()
                    .baseUrl(properties.url().toString())
                    .requestFactory(ModelServiceConfig.requestFactory(properties))
                    .build());

            long start = System.nanoTime();
            Optional<Classification> result = slowClassifier.classify("제목", "내용");
            Duration elapsed = Duration.ofNanos(System.nanoTime() - start);

            assertThat(result).isEmpty();
            assertThat(elapsed).isLessThan(Duration.ofSeconds(3));
        } finally {
            release.countDown();
            slowServer.stop(0);
            executor.shutdownNow();
        }
    }
}
