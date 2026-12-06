package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.ComplaintStatistics;
import com.complaintplatform.complaint.ComplaintStatistics.CategoryCount;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class ComplaintStatisticsServiceImplTest {

    private static final LocalDateTime SINCE = LocalDateTime.of(2026, 12, 1, 0, 0);

    @Mock
    ComplaintRepository complaintRepository;

    @InjectMocks
    ComplaintStatisticsServiceImpl statisticsService;

    /** 쿼리 결과 행 목록 (각 행은 Object[]). */
    private static List<Object[]> rows(Object[]... rows) {
        return Arrays.asList(rows);
    }

    @Test
    void 상태별_분야별_건수와_기간_내_건수를_모은다() {
        given(complaintRepository.countByStatus()).willReturn(rows(
                new Object[]{ComplaintStatus.CLASSIFIED, 7L},
                new Object[]{ComplaintStatus.FAILED, 2L},
                new Object[]{ComplaintStatus.RECEIVED, 1L}));
        given(complaintRepository.countByCategory()).willReturn(rows(
                new Object[]{"행정", 5L},
                new Object[]{"복지", 2L}));
        given(complaintRepository.countByCreatedAtGreaterThanEqual(SINCE)).willReturn(4L);

        ComplaintStatistics stats = statisticsService.statistics(SINCE);

        assertThat(stats.total()).isEqualTo(10);
        assertThat(stats.classified()).isEqualTo(7);
        assertThat(stats.failed()).isEqualTo(2);
        assertThat(stats.received()).isEqualTo(1);
        assertThat(stats.since()).isEqualTo(4);
        assertThat(stats.categories()).containsExactly(new CategoryCount("행정", 5), new CategoryCount("복지", 2));
    }

    @Test
    void 민원이_없으면_모두_0이고_분야는_빈_목록() {
        given(complaintRepository.countByStatus()).willReturn(rows());
        given(complaintRepository.countByCategory()).willReturn(rows());
        given(complaintRepository.countByCreatedAtGreaterThanEqual(SINCE)).willReturn(0L);

        ComplaintStatistics stats = statisticsService.statistics(SINCE);

        assertThat(stats).isEqualTo(new ComplaintStatistics(0, 0, 0, 0, 0, List.of()));
    }
}
