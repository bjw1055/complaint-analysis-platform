package com.complaintplatform.analysis.api;

import com.complaintplatform.analysis.application.DashboardService;
import com.complaintplatform.analysis.application.DashboardStats;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/dashboard")
public class DashboardController {

    private final DashboardService dashboardService;

    public DashboardController(DashboardService dashboardService) {
        this.dashboardService = dashboardService;
    }

    /** 대시보드 숫자: 이번 달 민원 수, 분류 완료율, 분야별 건수. */
    @GetMapping("/stats")
    public DashboardStats stats() {
        return dashboardService.getStats();
    }
}
