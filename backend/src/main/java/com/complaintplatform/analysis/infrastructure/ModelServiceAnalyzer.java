package com.complaintplatform.analysis.infrastructure;

import com.complaintplatform.analysis.application.AnalysisFailedException;
import com.complaintplatform.analysis.application.ClusterResult;
import com.complaintplatform.analysis.application.ComplaintAnalyzer;
import com.complaintplatform.analysis.application.TopicResult;
import com.complaintplatform.complaint.ComplaintText;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientResponseException;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.net.ProtocolException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipException;

/**
 * model-service의 POST /topics, /clusters로 분석한다 (요청·응답 형식은 docs/design/API_SPEC.md).
 * model-service는 민원을 입력 순서 번호로만 돌려주므로, 여기서 순서 번호를 민원 id로 바꾼다.
 *
 * <p>실패하면 화면에 보여 줄 이유를 담아 AnalysisFailedException을 던진다. 응답 본문은 로그나 이유에 넣지 않는다.
 * FastAPI의 입력 검증 오류(422)는 요청(민원 내용)을 그대로 담고 있기 때문이다. 단, 민원이 부족하다는 422의
 * detail 문자열은 model-service가 직접 만든 문장(민원 내용 없음)이라 그대로 쓴다.
 */
public class ModelServiceAnalyzer implements ComplaintAnalyzer {

    private static final Logger log = LoggerFactory.getLogger(ModelServiceAnalyzer.class);

    /** FastAPI가 처리할 수 없는 요청에 돌려주는 상태 코드 */
    private static final int UNPROCESSABLE = 422;

    private final RestClient restClient;
    private final JsonMapper jsonMapper;
    private final Duration timeout;

    /**
     * @param timeout restClient에 건 호출 전체 제한 시간 (AnalysisConfig의 setReadTimeout과 같은 값).
     *                응답 본문이 늦어 끊긴 경우를 알아보는 데 쓴다.
     */
    public ModelServiceAnalyzer(RestClient restClient, JsonMapper jsonMapper, Duration timeout) {
        this.restClient = restClient;
        this.jsonMapper = jsonMapper;
        this.timeout = timeout;
    }

    @Override
    public TopicResult topics(List<ComplaintText> complaints, int nTopics) {
        TopicsResponse response = post("/topics", new TopicsRequest(documents(complaints), nTopics), TopicsResponse.class);
        if (response == null || response.topics() == null) {
            throw invalidResponse();
        }
        return new TopicResult(complaints.size(), response.documents(), response.topics().stream()
                .map(topic -> new TopicResult.Topic(topic.topic(), topic.keywords(), topic.count()))
                .toList());
    }

    @Override
    public ClusterResult clusters(List<ComplaintText> complaints, Integer k) {
        ClustersResponse response = post("/clusters", new ClustersRequest(documents(complaints), k), ClustersResponse.class);
        int size = complaints.size();
        if (response == null || response.clusters() == null || response.labels() == null || response.neighbors() == null
                || response.labels().size() != size || response.neighbors().size() != size) {
            throw invalidResponse();
        }
        List<ClusterResult.Assignment> assignments = new ArrayList<>(size);
        for (int i = 0; i < size; i++) {
            List<ClusterResult.Neighbor> similar = new ArrayList<>();
            for (Neighbor neighbor : response.neighbors().get(i)) {
                if (neighbor.index() < 0 || neighbor.index() >= size) {
                    throw invalidResponse();
                }
                similar.add(new ClusterResult.Neighbor(complaints.get(neighbor.index()).id(), neighbor.similarity()));
            }
            assignments.add(new ClusterResult.Assignment(complaints.get(i).id(), response.labels().get(i), similar));
        }
        return new ClusterResult(size, response.documents(), response.k(), response.silhouette(),
                response.clusters().stream()
                        .map(cluster -> new ClusterResult.Cluster(cluster.cluster(), cluster.keywords(), cluster.count()))
                        .toList(),
                assignments);
    }

    private static List<Document> documents(List<ComplaintText> complaints) {
        return complaints.stream().map(complaint -> new Document(complaint.title(), complaint.content())).toList();
    }

    private <T> T post(String path, Object body, Class<T> responseType) {
        long start = System.nanoTime();
        try {
            return restClient.post()
                    .uri(path)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(body)
                    .retrieve()
                    .onStatus(status -> status.value() == UNPROCESSABLE,
                            (request, response) -> {
                                throw new AnalysisFailedException(unprocessableReason(response));
                            })
                    .body(responseType);
        } catch (AnalysisFailedException e) {
            throw e;
        } catch (RestClientResponseException e) {
            log.warn("model-service 분석 실패 ({}): HTTP {}", path, e.getStatusCode().value());
            throw new AnalysisFailedException("분석 서버(model-service)가 오류를 돌려주었습니다 (HTTP "
                    + e.getStatusCode().value() + ").");
        } catch (RuntimeException e) {
            // 연결 거부, 제한 시간 초과, 연결 끊김(model-service가 죽음), HTTP·JSON 형식 오류, 이 서버가 멈추는 중 등
            log.warn("model-service 분석 실패 ({}): {}", path, describe(e));
            if (Thread.currentThread().isInterrupted() || hasCause(e, InterruptedException.class)) {
                // 서버를 끌 때 작업 스레드 풀이 계산 스레드를 끊으면(interrupt) 여기로 온다.
                throw new AnalysisFailedException("서버가 멈추는 중이라 분석을 끝내지 못했습니다. 다시 요청해 주세요.");
            }
            // 연결 제한 시간 초과(HttpConnectTimeoutException)도 HttpTimeoutException이므로 제한 시간보다 먼저 본다.
            if (hasCause(e, ConnectException.class) || hasCause(e, HttpConnectTimeoutException.class)) {
                throw new AnalysisFailedException("분석 서버(model-service)에 연결하지 못했습니다.");
            }
            if (timedOut(e, start)) {
                throw new AnalysisFailedException("분석 서버(model-service)가 제한 시간 안에 응답하지 않았습니다.");
            }
            if (hasCause(e, ProtocolException.class) || hasCause(e, ZipException.class)) {
                // 연결은 살아 있는데 HTTP 응답 자체가 틀렸다 (상태 줄이 HTTP가 아님, 압축이 틀림).
                // model-service 주소에 다른 프로그램이 있을 때 생긴다. 둘 다 IOException이라 아래보다 먼저 본다.
                throw invalidResponse();
            }
            if (hasCause(e, IOException.class)) {
                // 제한 시간 전에 연결이 끊겼다 (model-service가 계산 중에 죽었거나 강제로 꺼짐, 응답이 중간에 잘림).
                // JSON 형식이 틀린 응답은 입출력 오류가 없어 아래의 응답 형식 오류로 간다.
                throw new AnalysisFailedException("분석 서버(model-service)와의 연결이 도중에 끊겼습니다.");
            }
            throw invalidResponse();
        }
    }

    /** 422의 detail이 문자열이면(민원이 부족함 등) 그 문장을, 아니면(입력 검증 오류) 일반 문장을 돌려준다. */
    private String unprocessableReason(ClientHttpResponse response) {
        try {
            ErrorBody error = jsonMapper.readValue(response.getBody(), ErrorBody.class);
            if (error != null && error.detail() instanceof String detail && !detail.isBlank()) {
                return detail;
            }
        } catch (IOException | JacksonException e) {
            // 아래의 일반 문장을 쓴다
        }
        return "분석 서버(model-service)가 요청을 처리하지 못했습니다 (HTTP 422).";
    }

    /**
     * 제한 시간을 넘겨 끊겼는지. 응답 헤더가 늦으면 HttpTimeoutException이 온다.
     * 본문이 늦으면 Spring(JdkClientHttpRequest)이 제한 시간에 본문을 닫아 버려서, "closed" 같은 일반 IOException만 오고
     * 제한 시간이라는 표시가 없다. 그래서 호출을 시작하고 제한 시간이 지난 뒤에 난 입출력 오류도 제한 시간 초과로 본다.
     */
    private boolean timedOut(RuntimeException e, long start) {
        if (hasCause(e, HttpTimeoutException.class)) {
            return true;
        }
        Duration elapsed = Duration.ofNanos(System.nanoTime() - start);
        return hasCause(e, IOException.class) && elapsed.compareTo(timeout) >= 0;
    }

    private static AnalysisFailedException invalidResponse() {
        return new AnalysisFailedException("분석 서버(model-service)의 응답 형식이 올바르지 않습니다.");
    }

    private static boolean hasCause(Throwable e, Class<? extends Throwable> type) {
        for (Throwable cause = e; cause != null; cause = cause.getCause()) {
            if (type.isInstance(cause)) {
                return true;
            }
        }
        return false;
    }

    private static String describe(RuntimeException e) {
        Throwable cause = e.getCause();
        return e.getClass().getSimpleName() + (cause != null ? " (" + cause.getClass().getSimpleName() + ")" : "");
    }

    /** 요청의 민원 한 건. 제목과 내용을 한 문서로 잇는 것은 model-service가 한다. */
    record Document(String title, String content) {
    }

    /** POST /topics 요청 */
    record TopicsRequest(List<Document> documents, @JsonProperty("n_topics") int nTopics) {
    }

    /** POST /clusters 요청. k가 null이면 model-service가 군집 수를 고른다. */
    record ClustersRequest(List<Document> documents, Integer k) {
    }

    /** POST /topics 응답 */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record TopicsResponse(List<Topic> topics, int documents) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Topic(int topic, List<String> keywords, int count) {
    }

    /** POST /clusters 응답. labels와 neighbors는 요청한 민원 순서다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ClustersResponse(int k, double silhouette, int documents, List<Integer> labels,
                            List<Cluster> clusters, List<List<Neighbor>> neighbors) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Cluster(int cluster, List<String> keywords, int count) {
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    record Neighbor(int index, double similarity) {
    }

    /** FastAPI 오류 응답. detail은 문자열(직접 만든 이유) 또는 목록(입력 검증 오류)이다. */
    @JsonIgnoreProperties(ignoreUnknown = true)
    record ErrorBody(Object detail) {
    }
}
