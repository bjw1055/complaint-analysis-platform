package com.complaintplatform.analysis.api;

import com.complaintplatform.analysis.application.DashboardService;
import com.complaintplatform.analysis.application.DashboardStats;
import com.complaintplatform.common.security.JwtConfig;
import com.complaintplatform.common.security.JwtTokenIssuer;
import com.complaintplatform.common.security.SecurityConfig;
import com.complaintplatform.complaint.ComplaintStatistics.CategoryCount;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 실제 보안 필터와 JWT 검증을 거쳐 대시보드 API를 호출한다 (DB는 쓰지 않음).
 */
@WebMvcTest(controllers = DashboardController.class,
        properties = "jwt.secret=test-secret-for-unit-tests-only-0123456789")
@Import({SecurityConfig.class, JwtConfig.class})
class DashboardControllerTest {

    @Autowired
    MockMvc mockMvc;

    @Autowired
    JwtTokenIssuer jwtTokenIssuer;

    @MockitoBean
    DashboardService dashboardService;

    @Test
    void 통계를_JSON으로_돌려준다() throws Exception {
        given(dashboardService.stats()).willReturn(new DashboardStats(
                4, 3, 1, 0, 0.75, 2, "행정", List.of(new CategoryCount("행정", 2), new CategoryCount("복지", 1))));

        mockMvc.perform(get("/api/dashboard/stats")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenIssuer.issue(2001L, "USER").value()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalComplaints").value(4))
                .andExpect(jsonPath("$.classified").value(3))
                .andExpect(jsonPath("$.failed").value(1))
                .andExpect(jsonPath("$.classificationRate").value(0.75))
                .andExpect(jsonPath("$.thisMonth").value(2))
                .andExpect(jsonPath("$.topCategory").value("행정"))
                .andExpect(jsonPath("$.categories[0].category").value("행정"))
                .andExpect(jsonPath("$.categories[0].count").value(2))
                .andExpect(jsonPath("$.categories[1].category").value("복지"));
    }

    @Test
    void 토큰_없이_요청하면_401() throws Exception {
        mockMvc.perform(get("/api/dashboard/stats"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
        then(dashboardService).shouldHaveNoInteractions();
    }
}
