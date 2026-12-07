package com.complaintplatform.analysis.api;

import com.complaintplatform.analysis.application.DashboardService;
import com.complaintplatform.analysis.application.DashboardStats;
import com.complaintplatform.common.security.JwtConfig;
import com.complaintplatform.common.security.JwtTokenIssuer;
import com.complaintplatform.common.security.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.util.List;

import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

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
    void 대시보드_숫자를_돌려준다() throws Exception {
        given(dashboardService.getStats()).willReturn(new DashboardStats(23, 23, 22, new BigDecimal("0.9565"),
                List.of(new DashboardStats.CategoryCount("행정", 16), new DashboardStats.CategoryCount("경제", 6))));

        mockMvc.perform(get("/api/dashboard/stats")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + jwtTokenIssuer.issue(2001L, "USER").value()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCount").value(23))
                .andExpect(jsonPath("$.thisMonthCount").value(23))
                .andExpect(jsonPath("$.classifiedCount").value(22))
                .andExpect(jsonPath("$.classificationRate").value(0.9565))
                .andExpect(jsonPath("$.categoryCounts[0].category").value("행정"))
                .andExpect(jsonPath("$.categoryCounts[0].count").value(16));
    }

    @Test
    void 토큰_없이_호출하면_401() throws Exception {
        mockMvc.perform(get("/api/dashboard/stats"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("UNAUTHORIZED"));
    }
}
