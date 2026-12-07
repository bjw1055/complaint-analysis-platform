package com.complaintplatform.analysis.api;

import com.complaintplatform.analysis.application.AnalysisJobCreated;
import com.complaintplatform.analysis.application.AnalysisJobService;
import com.complaintplatform.analysis.application.AnalysisJobView;
import com.complaintplatform.analysis.application.SimilarComplaints;
import com.complaintplatform.analysis.domain.AnalysisJobStatus;
import com.complaintplatform.analysis.domain.AnalysisType;
import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.common.security.JwtConfig;
import com.complaintplatform.common.security.JwtTokenIssuer;
import com.complaintplatform.common.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 보안 필터와 JWT 검증을 거쳐 분석 API를 호출한다 (DB와 model-service는 쓰지 않음).
 */
@WebMvcTest(controllers = AnalysisController.class,
        properties = "jwt.secret=test-secret-for-unit-tests-only-0123456789")
@Import({SecurityConfig.class, JwtConfig.class})
class AnalysisControllerTest {

    private static final long USER_ID = 2001L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 7, 15, 0, 0);
    private static final LocalDateTime FINISHED_AT = LocalDateTime.of(2026, 12, 7, 15, 0, 1);

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenIssuer jwtTokenIssuer;

    @MockitoBean
    AnalysisJobService analysisJobService;

    private String bearerToken() {
        return "Bearer " + jwtTokenIssuer.issue(USER_ID, "USER").value();
    }

    @Test
    void 분석을_요청하면_토큰의_user_id로_요청하고_202와_jobId() throws Exception {
        given(analysisJobService.request(USER_ID, AnalysisType.TOPIC, 5, null))
                .willReturn(new AnalysisJobCreated(7L, AnalysisJobStatus.PENDING));

        mockMvc.perform(post("/api/analysis").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "TOPIC", "params": {"nTopics": 5}}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(7))
                .andExpect(jsonPath("$.status").value("PENDING"));
    }

    @Test
    void params를_생략하면_조건_없이_요청한다() throws Exception {
        given(analysisJobService.request(USER_ID, AnalysisType.CLUSTER, null, null))
                .willReturn(new AnalysisJobCreated(8L, AnalysisJobStatus.PENDING));

        mockMvc.perform(post("/api/analysis").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "CLUSTER"}
                                """))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.jobId").value(8));
    }

    @Test
    void 분석_종류가_없으면_400() throws Exception {
        mockMvc.perform(post("/api/analysis").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("type"));
        then(analysisJobService).should(never()).request(any(), any(), any(), any());
    }

    @Test
    void 모르는_분석_종류면_400() throws Exception {
        mockMvc.perform(post("/api/analysis").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "SENTIMENT"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void 토픽_수가_범위를_벗어나면_400() throws Exception {
        mockMvc.perform(post("/api/analysis").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"type": "TOPIC", "params": {"nTopics": 11}}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("params.nTopics"));
    }

    @Test
    void 작업을_조회하면_저장한_JSON을_객체로_내보낸다() throws Exception {
        given(analysisJobService.get(7L)).willReturn(new AnalysisJobView(7L, AnalysisType.TOPIC, AnalysisJobStatus.DONE,
                "{\"nTopics\": 7}",
                "{\"topics\": [{\"count\": 10, \"topic\": 3, \"keywords\": [\"여권\", \"발급\"]}], \"documents\": 46, \"complaintCount\": 50}",
                null, CREATED_AT, FINISHED_AT));

        mockMvc.perform(get("/api/analysis/7").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(7))
                .andExpect(jsonPath("$.type").value("TOPIC"))
                .andExpect(jsonPath("$.status").value("DONE"))
                .andExpect(jsonPath("$.params.nTopics").value(7))
                .andExpect(jsonPath("$.result.complaintCount").value(50))
                .andExpect(jsonPath("$.result.topics[0].keywords[0]").value("여권"))
                .andExpect(jsonPath("$.message").value(nullValue()))
                .andExpect(jsonPath("$.createdAt").value("2026-12-07T15:00:00"))
                .andExpect(jsonPath("$.finishedAt").value("2026-12-07T15:00:01"));
    }

    @Test
    void 실패한_작업은_result_없이_이유를_내보낸다() throws Exception {
        given(analysisJobService.get(9L)).willReturn(new AnalysisJobView(9L, AnalysisType.CLUSTER,
                AnalysisJobStatus.FAILED, "{}", null, "분석할 민원이 없습니다.", CREATED_AT, FINISHED_AT));

        mockMvc.perform(get("/api/analysis/9").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.result").value(nullValue()))
                .andExpect(jsonPath("$.message").value("분석할 민원이 없습니다."));
    }

    @Test
    void 없는_작업이면_404() throws Exception {
        given(analysisJobService.get(404L)).willThrow(new BusinessException(ErrorCode.ANALYSIS_NOT_FOUND));

        mockMvc.perform(get("/api/analysis/404").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ANALYSIS_NOT_FOUND"));
    }

    @Test
    void 가장_최근_분석을_종류별로_조회한다() throws Exception {
        given(analysisJobService.latest(AnalysisType.TOPIC)).willReturn(new AnalysisJobView(7L, AnalysisType.TOPIC,
                AnalysisJobStatus.DONE, "{\"nTopics\": 7}", "{\"topics\": [], \"documents\": 0, \"complaintCount\": 1}",
                null, CREATED_AT, FINISHED_AT));

        mockMvc.perform(get("/api/analysis/latest").param("type", "TOPIC")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.jobId").value(7));
    }

    @Test
    void 끝난_분석이_없으면_404() throws Exception {
        given(analysisJobService.latest(AnalysisType.CLUSTER)).willThrow(new BusinessException(ErrorCode.ANALYSIS_NOT_FOUND));

        mockMvc.perform(get("/api/analysis/latest").param("type", "CLUSTER")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("ANALYSIS_NOT_FOUND"));
    }

    @Test
    void 분석_종류_형식이_틀리면_400() throws Exception {
        mockMvc.perform(get("/api/analysis/latest").param("type", "topic")
                        .header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void 분석_종류_없이_최근_분석을_조회하면_400_INVALID_INPUT() throws Exception {
        mockMvc.perform(get("/api/analysis/latest").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("type"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("필수 값입니다."));
        then(analysisJobService).should(never()).latest(any());
    }

    @Test
    void 분석_종류가_비어_있으면_400_INVALID_INPUT() throws Exception {
        mockMvc.perform(get("/api/analysis/latest?type=").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("type"))
                .andExpect(jsonPath("$.fieldErrors[0].message").value("필수 값입니다."));
        then(analysisJobService).should(never()).latest(any());
    }

    @Test
    void 유사_민원을_조회한다() throws Exception {
        given(analysisJobService.similar(46L)).willReturn(new SimilarComplaints(46L, 8L, FINISHED_AT, true, null, 3,
                List.of("기초연금", "대리"),
                List.of(new SimilarComplaints.Item(49L, "기초연금 지급일", "복지", "CLASSIFIED", 0.6872))));

        mockMvc.perform(get("/api/analysis/similar/46").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.complaintId").value(46))
                .andExpect(jsonPath("$.analyzed").value(true))
                .andExpect(jsonPath("$.notAnalyzedReason").value(nullValue()))
                .andExpect(jsonPath("$.cluster").value(3))
                .andExpect(jsonPath("$.keywords[0]").value("기초연금"))
                .andExpect(jsonPath("$.similar[0].id").value(49))
                .andExpect(jsonPath("$.similar[0].title").value("기초연금 지급일"))
                .andExpect(jsonPath("$.similar[0].category").value("복지"))
                .andExpect(jsonPath("$.similar[0].status").value("CLASSIFIED"))
                .andExpect(jsonPath("$.similar[0].similarity").value(0.6872));
    }

    @Test
    void 분석에_없던_민원은_그_이유를_내보낸다() throws Exception {
        given(analysisJobService.similar(12L)).willReturn(new SimilarComplaints(12L, 8L, FINISHED_AT, false,
                SimilarComplaints.NotAnalyzedReason.OUT_OF_RANGE, null, List.of(), List.of()));

        mockMvc.perform(get("/api/analysis/similar/12").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.analyzed").value(false))
                .andExpect(jsonPath("$.notAnalyzedReason").value("OUT_OF_RANGE"))
                .andExpect(jsonPath("$.cluster").value(nullValue()))
                .andExpect(jsonPath("$.similar").isEmpty());
    }

    @Test
    void 토큰_없이_호출하면_401() throws Exception {
        mockMvc.perform(post("/api/analysis").contentType(MediaType.APPLICATION_JSON).content("""
                        {"type": "TOPIC"}
                        """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        mockMvc.perform(get("/api/analysis/similar/46"))
                .andExpect(status().isUnauthorized());
    }
}
