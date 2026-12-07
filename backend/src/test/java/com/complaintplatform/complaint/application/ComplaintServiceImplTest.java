package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.ComplaintStats;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;

@ExtendWith(MockitoExtension.class)
class ComplaintServiceImplTest {

    @Mock
    ComplaintRepository complaintRepository;

    @InjectMocks
    ComplaintServiceImpl complaintService;

    @Test
    void 저장소의_집계_결과로_통계를_만든다() {
        LocalDateTime since = LocalDateTime.of(2026, 12, 1, 0, 0);
        given(complaintRepository.count()).willReturn(23L);
        given(complaintRepository.countByStatus(ComplaintStatus.CLASSIFIED)).willReturn(22L);
        given(complaintRepository.countByCreatedAtGreaterThanEqual(since)).willReturn(20L);
        given(complaintRepository.countByCategory()).willReturn(List.of(
                new Object[]{"행정", 16L},
                new Object[]{"경제", 6L}));

        ComplaintStats stats = complaintService.getStats(since);

        assertThat(stats.totalCount()).isEqualTo(23);
        assertThat(stats.classifiedCount()).isEqualTo(22);
        assertThat(stats.countSince()).isEqualTo(20);
        assertThat(stats.categoryCounts()).containsExactly(
                new ComplaintStats.CategoryCount("행정", 16), new ComplaintStats.CategoryCount("경제", 6));
    }
}
