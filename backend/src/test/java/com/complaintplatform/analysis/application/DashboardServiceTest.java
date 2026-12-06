package com.complaintplatform.analysis.application;

import com.complaintplatform.complaint.ComplaintStatistics;
import com.complaintplatform.complaint.ComplaintStatistics.CategoryCount;
import com.complaintplatform.complaint.ComplaintStatisticsService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** 오늘을 2026-12-07 10:00 (서울)로 고정한다. */
    private static final Clock CLOCK = Clock.fixed(Instant.parse("2026-12-07T01:00:00Z"), SEOUL);
    private static final LocalDateTime MONTH_START = LocalDateTime.of(2026, 12, 1, 0, 0);

    @Mock
    ComplaintStatisticsService complaintStatisticsService;

    private DashboardService dashboardService() {
        return new DashboardService(complaintStatisticsService, CLOCK);
    }

    @Test
    void 이번_달_1일_0시부터_센_건수와_분류_완료율_최다_분야를_돌려준다() {
        given(complaintStatisticsService.statistics(MONTH_START)).willReturn(new ComplaintStatistics(
                3, 2, 1, 0, 3, List.of(new CategoryCount("행정", 2))));

        DashboardStats stats = dashboardService().stats();

        assertThat(stats.totalComplaints()).isEqualTo(3);
        assertThat(stats.classified()).isEqualTo(2);
        assertThat(stats.failed()).isEqualTo(1);
        assertThat(stats.classificationRate()).isEqualTo(0.6667);
        assertThat(stats.thisMonth()).isEqualTo(3);
        assertThat(stats.topCategory()).isEqualTo("행정");
        assertThat(stats.categories()).containsExactly(new CategoryCount("행정", 2));
    }

    @Test
    void 민원이_없으면_완료율_0_최다_분야_null() {
        given(complaintStatisticsService.statistics(MONTH_START))
                .willReturn(new ComplaintStatistics(0, 0, 0, 0, 0, List.of()));

        DashboardStats stats = dashboardService().stats();

        assertThat(stats.classificationRate()).isZero();
        assertThat(stats.topCategory()).isNull();
        assertThat(stats.categories()).isEmpty();
    }
}
