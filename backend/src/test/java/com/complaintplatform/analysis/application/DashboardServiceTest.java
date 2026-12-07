package com.complaintplatform.analysis.application;

import com.complaintplatform.complaint.ComplaintService;
import com.complaintplatform.complaint.ComplaintStats;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class DashboardServiceTest {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final Clock DEC_3 = Clock.fixed(ZonedDateTime.of(2026, 12, 3, 9, 30, 0, 0, SEOUL).toInstant(), SEOUL);

    @Mock
    ComplaintService complaintService;

    @Test
    void 이번_달_1일_0시부터_센_건수와_분류_완료율을_돌려준다() {
        // 전체·분류·이번 달 건수를 서로 다르게 둬서, 값이 뒤바뀌거나 율의 분모가 바뀌면 실패하게 한다.
        given(complaintService.getStats(LocalDateTime.of(2026, 12, 1, 0, 0))).willReturn(new ComplaintStats(
                23, 22, 5, List.of(new ComplaintStats.CategoryCount("행정", 16), new ComplaintStats.CategoryCount("경제", 6))));

        DashboardStats stats = new DashboardService(complaintService, DEC_3).getStats();

        assertThat(stats.totalCount()).isEqualTo(23);
        assertThat(stats.thisMonthCount()).isEqualTo(5);
        assertThat(stats.classifiedCount()).isEqualTo(22);
        assertThat(stats.classificationRate()).isEqualByComparingTo("0.9565");
        assertThat(stats.categoryCounts()).containsExactly(
                new DashboardStats.CategoryCount("행정", 16), new DashboardStats.CategoryCount("경제", 6));
    }

    @Test
    void 민원이_없으면_분류_완료율은_0() {
        given(complaintService.getStats(LocalDateTime.of(2026, 12, 1, 0, 0)))
                .willReturn(new ComplaintStats(0, 0, 0, List.of()));

        DashboardStats stats = new DashboardService(complaintService, DEC_3).getStats();

        assertThat(stats.classificationRate()).isEqualByComparingTo("0");
        assertThat(stats.categoryCounts()).isEmpty();
    }

    @Test
    void 분류_완료율은_소수_넷째_자리에서_반올림한다() {
        // 1/32 = 0.03125: 반올림(HALF_UP)이면 0.0313, 버림이나 짝수 반올림이면 0.0312
        given(complaintService.getStats(LocalDateTime.of(2026, 12, 1, 0, 0)))
                .willReturn(new ComplaintStats(32, 1, 32, List.of()));

        DashboardStats stats = new DashboardService(complaintService, DEC_3).getStats();

        assertThat(stats.classificationRate()).isEqualByComparingTo("0.0313");
    }
}
