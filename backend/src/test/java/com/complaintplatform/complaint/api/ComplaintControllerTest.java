package com.complaintplatform.complaint.api;

import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.common.security.JwtConfig;
import com.complaintplatform.common.security.JwtTokenIssuer;
import com.complaintplatform.common.security.SecurityConfig;
import com.complaintplatform.complaint.application.ComplaintDetail;
import com.complaintplatform.complaint.application.ComplaintQueryService;
import com.complaintplatform.complaint.application.ComplaintRegistrationService;
import com.complaintplatform.complaint.application.ComplaintSummary;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.hamcrest.Matchers.nullValue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 보안 필터와 JWT 검증을 거쳐 민원 API를 호출한다 (DB는 쓰지 않음).
 */
@WebMvcTest(controllers = ComplaintController.class,
        properties = "jwt.secret=test-secret-for-unit-tests-only-0123456789")
@Import({SecurityConfig.class, JwtConfig.class})
class ComplaintControllerTest {

    private static final long USER_ID = 2001L;
    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 3, 9, 0);
    private static final String REGISTER_BODY = """
            {"title": "주민등록등본 발급 방법", "content": "인터넷으로 발급받을 수 있나요"}
            """;

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenIssuer jwtTokenIssuer;

    @MockitoBean
    ComplaintRegistrationService registrationService;

    @MockitoBean
    ComplaintQueryService queryService;

    private String bearerToken() {
        return "Bearer " + jwtTokenIssuer.issue(USER_ID, "USER").value();
    }

    private static ComplaintDetail classified() {
        return new ComplaintDetail(1001L, "주민등록등본 발급 방법", "인터넷으로 발급받을 수 있나요", "CLASSIFIED",
                "행정", new BigDecimal("0.9168"), "bilstm-120-v1", CREATED_AT);
    }

    @Test
    void 등록하면_토큰의_user_id로_저장하고_201과_분류_결과() throws Exception {
        given(registrationService.register(USER_ID, "주민등록등본 발급 방법", "인터넷으로 발급받을 수 있나요"))
                .willReturn(classified());

        mockMvc.perform(post("/api/complaints").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON).content(REGISTER_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1001))
                .andExpect(jsonPath("$.title").value("주민등록등본 발급 방법"))
                .andExpect(jsonPath("$.status").value("CLASSIFIED"))
                .andExpect(jsonPath("$.category").value("행정"))
                .andExpect(jsonPath("$.confidence").value(0.9168))
                .andExpect(jsonPath("$.modelVersion").value("bilstm-120-v1"))
                .andExpect(jsonPath("$.createdAt").value("2026-12-03T09:00:00"));
    }

    @Test
    void 분류에_실패해도_201이고_분류_값은_null() throws Exception {
        given(registrationService.register(eq(USER_ID), anyString(), anyString())).willReturn(new ComplaintDetail(
                1002L, "제목", "내용", "FAILED", null, null, null, CREATED_AT));

        mockMvc.perform(post("/api/complaints").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON).content(REGISTER_BODY))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.category").value(nullValue()))
                .andExpect(jsonPath("$.confidence").value(nullValue()))
                .andExpect(jsonPath("$.modelVersion").value(nullValue()));
    }

    @Test
    void 제목이나_내용이_비면_400과_항목별_오류() throws Exception {
        mockMvc.perform(post("/api/complaints").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"title\": \"  \", \"content\": \"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors.length()").value(2));
        then(registrationService).shouldHaveNoInteractions();
    }

    @Test
    void 토큰_없이_등록하면_401() throws Exception {
        mockMvc.perform(post("/api/complaints").contentType(MediaType.APPLICATION_JSON).content(REGISTER_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        then(registrationService).shouldHaveNoInteractions();
    }

    @Test
    void 목록은_분야_검색어_페이지를_넘기고_페이지_형식으로_응답한다() throws Exception {
        ComplaintSummary summary = new ComplaintSummary(1001L, "주민등록등본 발급 방법", "CLASSIFIED", "행정",
                new BigDecimal("0.9168"), CREATED_AT);
        given(queryService.search("행정", "등본", 1, 10))
                .willReturn(new PageImpl<>(List.of(summary), PageRequest.of(1, 10), 11));

        mockMvc.perform(get("/api/complaints").header(HttpHeaders.AUTHORIZATION, bearerToken())
                        .param("category", "행정").param("keyword", "등본").param("page", "1").param("size", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(1001))
                .andExpect(jsonPath("$.content[0].title").value("주민등록등본 발급 방법"))
                .andExpect(jsonPath("$.content[0].category").value("행정"))
                .andExpect(jsonPath("$.content[0].content").doesNotExist())
                .andExpect(jsonPath("$.page").value(1))
                .andExpect(jsonPath("$.size").value(10))
                .andExpect(jsonPath("$.totalElements").value(11))
                .andExpect(jsonPath("$.totalPages").value(2));
    }

    @Test
    void 목록_기본값은_첫_페이지_20건() throws Exception {
        given(queryService.search(null, null, 0, 20)).willReturn(Page.empty());

        mockMvc.perform(get("/api/complaints").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk());
        then(queryService).should().search(null, null, 0, 20);
    }

    @Test
    void size가_100을_넘으면_400() throws Exception {
        mockMvc.perform(get("/api/complaints").header(HttpHeaders.AUTHORIZATION, bearerToken()).param("size", "101"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("size"));
        then(queryService).shouldHaveNoInteractions();
    }

    @Test
    void page가_숫자가_아니면_500이_아니라_400() throws Exception {
        mockMvc.perform(get("/api/complaints").header(HttpHeaders.AUTHORIZATION, bearerToken()).param("page", "abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("page"));
    }

    @Test
    void id가_숫자가_아니면_500이_아니라_400() throws Exception {
        mockMvc.perform(get("/api/complaints/abc").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("INVALID_INPUT"));
    }

    @Test
    void 상세_조회() throws Exception {
        given(queryService.get(1001L)).willReturn(classified());

        mockMvc.perform(get("/api/complaints/1001").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("주민등록등본 발급 방법"))
                .andExpect(jsonPath("$.content").value("인터넷으로 발급받을 수 있나요"))
                .andExpect(jsonPath("$.category").value("행정"));
    }

    @Test
    void 없는_민원이면_404_COMPLAINT_NOT_FOUND() throws Exception {
        given(queryService.get(404L)).willThrow(new BusinessException(ErrorCode.COMPLAINT_NOT_FOUND));

        mockMvc.perform(get("/api/complaints/404").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("COMPLAINT_NOT_FOUND"));
    }

    @Test
    void 분야_목록() throws Exception {
        given(queryService.categories()).willReturn(List.of("경제", "복지", "행정"));

        mockMvc.perform(get("/api/complaints/categories").header(HttpHeaders.AUTHORIZATION, bearerToken()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(3))
                .andExpect(jsonPath("$[0]").value("경제"));
    }
}
