package com.complaintplatform.analysis.application;

import com.complaintplatform.complaint.ComplaintStatistics;
import com.complaintplatform.complaint.ComplaintStatisticsService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 대시보드 통계 (GET /api/dashboard/stats). 민원 데이터는 complaint 모듈의
 * {@link ComplaintStatisticsService}로만 가져온다 (complaints 테이블을 직접 조회하지 않음).
 */
@Service
public class DashboardService {

    private final ComplaintStatisticsService complaintStatisticsService;
    private final Clock clock;

    @Autowired
    public DashboardService(ComplaintStatisticsService complaintStatisticsService) {
        // 시간대는 JVM 기본값을 쓴다 (docker-compose에서 TZ=Asia/Seoul, MySQL과 같음).
        this(complaintStatisticsService, Clock.systemDefaultZone());
    }

    /** 테스트에서 "오늘"을 고정하기 위한 생성자. */
    DashboardService(ComplaintStatisticsService complaintStatisticsService, Clock clock) {
        this.complaintStatisticsService = complaintStatisticsService;
        this.clock = clock;
    }

    public DashboardStats stats() {
        LocalDateTime monthStart = LocalDate.now(clock).withDayOfMonth(1).atStartOfDay();
        ComplaintStatistics s = complaintStatisticsService.statistics(monthStart);

        double rate = s.total() == 0 ? 0.0 : Math.round(s.classified() * 10000.0 / s.total()) / 10000.0;
        String topCategory = s.categories().isEmpty() ? null : s.categories().getFirst().category();

        return new DashboardStats(s.total(), s.classified(), s.failed(), s.received(),
                rate, s.since(), topCategory, s.categories());
    }
}
