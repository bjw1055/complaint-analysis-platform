package com.complaintplatform.analysis.infrastructure;

import com.complaintplatform.analysis.application.AnalysisFailedException;
import com.complaintplatform.analysis.application.ClusterResult;
import com.complaintplatform.analysis.application.TopicResult;
import com.complaintplatform.complaint.ComplaintText;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.test.json.JsonCompareMode;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.ConnectException;
import java.net.ProtocolException;
import java.net.SocketException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.time.Duration;
import java.util.List;
import java.util.zip.ZipException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * model-service 분석 호출. 실제 서버 대신 MockRestServiceServer가 응답한다.
 * MockRestServiceServer는 requestFactory를 거치지 않으므로, 진짜 제한 시간은 AnalysisConfigTest에서 본다.
 */
class ModelServiceAnalyzerTest {

    private static final String BASE_URL = "http://model-service.test";
    private static final List<ComplaintText> COMPLAINTS = List.of(
            new ComplaintText(11L, "여권 발급 기간", "여권을 새로 만들면 며칠 걸리나요"),
            new ComplaintText(12L, "기초연금 신청 자격", "부모님이 기초연금을 받을 수 있나요"),
            new ComplaintText(13L, "기초연금 지급일", "기초연금은 매달 언제 들어오나요"));
    private static final String DOCUMENTS_JSON = """
            [{"title": "여권 발급 기간", "content": "여권을 새로 만들면 며칠 걸리나요"},
             {"title": "기초연금 신청 자격", "content": "부모님이 기초연금을 받을 수 있나요"},
             {"title": "기초연금 지급일", "content": "기초연금은 매달 언제 들어오나요"}]
            """;
    private static final String CLUSTERS_BODY = """
            {"k": 2, "silhouette": 0.3404, "documents": 3, "labels": [1, 0, 0],
             "clusters": [{"cluster": 0, "keywords": ["기초연금", "자격"], "count": 2},
                          {"cluster": 1, "keywords": ["여권"], "count": 1}],
             "neighbors": [[], [{"index": 2, "similarity": 0.6872}], [{"index": 1, "similarity": 0.6872}]]}
            """;

    private MockRestServiceServer server;
    private ModelServiceAnalyzer analyzer;

    @BeforeEach
    void setUp() {
        // 테스트용 builder에 mock을 묶은 뒤 그대로 build한다 (requestFactory를 다시 지정하면 mock이 빠진다).
        RestClient.Builder builder = RestClient.builder().baseUrl(BASE_URL);
        server = MockRestServiceServer.bindTo(builder).build();
        analyzer = new ModelServiceAnalyzer(builder.build(), JsonMapper.builder().build(), Duration.ofSeconds(30));
    }

    @Test
    void 토픽_요청에_제목과_내용을_따로_보내고_결과를_받는다() {
        server.expect(requestTo(BASE_URL + "/topics"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"documents\": " + DOCUMENTS_JSON + ", \"n_topics\": 2}", JsonCompareMode.STRICT))
                .andRespond(withSuccess("""
                        {"topics": [{"topic": 1, "keywords": ["기초연금", "자격"], "count": 2},
                                    {"topic": 0, "keywords": ["여권"], "count": 1}],
                         "documents": 3}
                        """, MediaType.APPLICATION_JSON));

        TopicResult result = analyzer.topics(COMPLAINTS, 2);

        assertThat(result).isEqualTo(new TopicResult(3, 3, List.of(
                new TopicResult.Topic(1, List.of("기초연금", "자격"), 2),
                new TopicResult.Topic(0, List.of("여권"), 1))));
        server.verify();
    }

    @Test
    void 군집_결과의_입력_순서_번호를_민원_id로_바꾼다() {
        server.expect(requestTo(BASE_URL + "/clusters"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("{\"documents\": " + DOCUMENTS_JSON + ", \"k\": null}", JsonCompareMode.STRICT))
                .andRespond(withSuccess(CLUSTERS_BODY, MediaType.APPLICATION_JSON));

        ClusterResult result = analyzer.clusters(COMPLAINTS, null);

        assertThat(result.complaintCount()).isEqualTo(3);
        assertThat(result.documents()).isEqualTo(3);
        assertThat(result.k()).isEqualTo(2);
        assertThat(result.silhouette()).isEqualTo(0.3404);
        assertThat(result.clusters()).containsExactly(
                new ClusterResult.Cluster(0, List.of("기초연금", "자격"), 2),
                new ClusterResult.Cluster(1, List.of("여권"), 1));
        assertThat(result.assignments()).containsExactly(
                new ClusterResult.Assignment(11L, 1, List.of()),
                new ClusterResult.Assignment(12L, 0, List.of(new ClusterResult.Neighbor(13L, 0.6872))),
                new ClusterResult.Assignment(13L, 0, List.of(new ClusterResult.Neighbor(12L, 0.6872))));
        server.verify();
    }

    @Test
    void 군집_수를_주면_그대로_보낸다() {
        server.expect(requestTo(BASE_URL + "/clusters"))
                .andExpect(content().json("{\"k\": 2}", JsonCompareMode.LENIENT))
                .andRespond(withSuccess(CLUSTERS_BODY, MediaType.APPLICATION_JSON));

        analyzer.clusters(COMPLAINTS, 2);

        server.verify();
    }

    @Test
    void 민원이_부족하다는_422는_model_service가_만든_이유를_그대로_쓴다() {
        server.expect(requestTo(BASE_URL + "/topics"))
                .andRespond(withStatus(HttpStatusCode.valueOf(422))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"detail": "여러 민원에 함께 나온 명사가 없어 분석할 수 없습니다."}
                                """));

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("여러 민원에 함께 나온 명사가 없어 분석할 수 없습니다.");
    }

    @Test
    void 입력_검증_422의_본문은_민원_내용을_담고_있어_이유에_넣지_않는다() {
        server.expect(requestTo(BASE_URL + "/topics"))
                .andRespond(withStatus(HttpStatusCode.valueOf(422))
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"detail": [{"type": "missing", "loc": ["body", "n_topics"], "msg": "Field required",
                                             "input": {"documents": [{"title": "여권 발급", "content": "010-1234-5678"}]}}]}
                                """));

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("HTTP 422")
                .hasMessageNotContaining("여권")
                .hasMessageNotContaining("010");
    }

    @Test
    void 서버_오류는_상태_코드만_알린다() {
        server.expect(requestTo(BASE_URL + "/clusters")).andRespond(withServerError().body("Traceback ... 여권 발급"));

        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("HTTP 500")
                .hasMessageNotContaining("여권");
    }

    @Test
    void 연결하지_못하면_그렇게_알린다() {
        server.expect(requestTo(BASE_URL + "/topics")).andRespond(withException(new ConnectException("Connection refused")));

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("연결하지 못했습니다");
    }

    @Test
    void 연결_제한_시간을_넘기면_연결하지_못했다고_알린다() {
        // HttpConnectTimeoutException은 HttpTimeoutException이지만 응답이 늦은 것이 아니라 연결이 안 된 것이다
        server.expect(requestTo(BASE_URL + "/topics"))
                .andRespond(withException(new HttpConnectTimeoutException("HTTP connect timed out")));

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("연결하지 못했습니다");
    }

    @Test
    void 제한_시간을_넘기면_그렇게_알린다() {
        server.expect(requestTo(BASE_URL + "/clusters")).andRespond(withException(new HttpTimeoutException("timed out")));

        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("제한 시간");
    }

    @Test
    void 제한_시간_전에_연결이_끊기면_끊겼다고_알린다() {
        // model-service가 계산 중에 죽으면 JDK HttpClient는 헤더를 하나도 못 받았다는 IOException을 던진다
        server.expect(requestTo(BASE_URL + "/topics")).andRespond(withException(
                new IOException("HTTP/1.1 header parser received no bytes", new SocketException("Connection reset"))));

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("분석 서버(model-service)와의 연결이 도중에 끊겼습니다.");
    }

    @Test
    void HTTP가_아닌_응답은_연결_끊김이_아니라_응답_형식_오류로_본다() {
        // model-service 주소에 다른 프로그램이 있으면 JDK HttpClient가 상태 줄을 읽지 못해 ProtocolException을 던진다
        server.expect(requestTo(BASE_URL + "/topics"))
                .andRespond(withException(new ProtocolException("Invalid status line: \"SSH-2.0-OpenSSH_9.6\"")));

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("분석 서버(model-service)의 응답 형식이 올바르지 않습니다.");
    }

    @Test
    void 압축이_틀린_응답도_응답_형식_오류로_본다() {
        server.expect(requestTo(BASE_URL + "/clusters")).andRespond(withException(new ZipException("Not in GZIP format")));

        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("분석 서버(model-service)의 응답 형식이 올바르지 않습니다.");
    }

    @Test
    void JSON이_아닌_응답은_연결_끊김이_아니라_응답_형식_오류로_본다() {
        server.expect(requestTo(BASE_URL + "/clusters")).andRespond(withSuccess("{\"k\": 2, \"labels\": [", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("응답 형식");
    }

    @Test
    void 서버를_끄느라_계산_스레드가_끊기면_그렇게_알린다() {
        // JdkClientHttpRequest는 기다리다 끊기면(interrupt) InterruptedException을 IOException에 담아 던진다
        server.expect(requestTo(BASE_URL + "/topics"))
                .andRespond(withException(new IOException("Request was interrupted", new InterruptedException())));

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessage("서버가 멈추는 중이라 분석을 끝내지 못했습니다. 다시 요청해 주세요.");
    }

    @Test
    void 응답의_민원_수가_요청과_다르면_실패로_본다() {
        server.expect(requestTo(BASE_URL + "/clusters")).andRespond(withSuccess("""
                {"k": 2, "silhouette": 0.3, "documents": 2, "labels": [0, 1],
                 "clusters": [], "neighbors": [[], []]}
                """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("응답 형식");
    }

    @Test
    void 없는_순서_번호가_오면_실패로_본다() {
        server.expect(requestTo(BASE_URL + "/clusters")).andRespond(withSuccess("""
                {"k": 2, "silhouette": 0.3, "documents": 3, "labels": [0, 1, 1],
                 "clusters": [], "neighbors": [[{"index": 3, "similarity": 0.5}], [], []]}
                """, MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> analyzer.clusters(COMPLAINTS, null))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("응답 형식");
    }

    @Test
    void 빈_응답은_실패로_본다() {
        server.expect(requestTo(BASE_URL + "/topics")).andRespond(withSuccess());

        assertThatThrownBy(() -> analyzer.topics(COMPLAINTS, 2))
                .isInstanceOf(AnalysisFailedException.class)
                .hasMessageContaining("응답 형식");
    }
}
