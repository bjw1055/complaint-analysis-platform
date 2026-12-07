package com.complaintplatform.analysis.application;

import com.complaintplatform.complaint.ComplaintService;
import com.complaintplatform.complaint.ComplaintStats;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * 대시보드 통계. 민원 데이터는 complaint 모듈이 공개한 ComplaintService로만 가져온다 (Repository·JOIN 없음).
 */
@Service
public class DashboardService {

    private final ComplaintService complaintService;
    private final Clock clock;

    @Autowired
    public DashboardService(ComplaintService complaintService) {
        this(complaintService, Clock.systemDefaultZone());
    }

    /** 테스트에서 날짜를 고정할 때 쓴다. */
    DashboardService(ComplaintService complaintService, Clock clock) {
        this.complaintService = complaintService;
        this.clock = clock;
    }

    public DashboardStats getStats() {
        LocalDateTime monthStart = LocalDate.now(clock).withDayOfMonth(1).atStartOfDay();
        ComplaintStats stats = complaintService.getStats(monthStart);
        BigDecimal classificationRate = stats.totalCount() == 0
                ? BigDecimal.ZERO
                : BigDecimal.valueOf(stats.classifiedCount())
                        .divide(BigDecimal.valueOf(stats.totalCount()), 4, RoundingMode.HALF_UP);
        return new DashboardStats(stats.totalCount(), stats.countSince(), stats.classifiedCount(), classificationRate,
                stats.categoryCounts().stream()
                        .map(item -> new DashboardStats.CategoryCount(item.category(), item.count()))
                        .toList());
    }
}
