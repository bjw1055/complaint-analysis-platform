package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.ComplaintBrief;
import com.complaintplatform.complaint.ComplaintStats;
import com.complaintplatform.complaint.ComplaintText;
import com.complaintplatform.complaint.domain.Complaint;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;

@ExtendWith(MockitoExtension.class)
class ComplaintServiceImplTest {

    private static final LocalDateTime CREATED_AT = LocalDateTime.of(2026, 12, 7, 9, 0);

    @Mock
    ComplaintRepository complaintRepository;

    @InjectMocks
    ComplaintServiceImpl complaintService;

    private static Complaint complaint(long id, String title, String content) {
        Complaint complaint = Complaint.receive(2001L, title, content);
        ReflectionTestUtils.setField(complaint, "id", id);
        ReflectionTestUtils.setField(complaint, "createdAt", CREATED_AT);
        return complaint;
    }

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

    @Test
    void 분석용_민원은_최근_것부터_골라_등록_순서로_돌려준다() {
        given(complaintRepository.findAllByOrderByIdDesc(argThat(limit -> limit.max() == 3))).willReturn(List.of(
                complaint(9L, "아홉째", "내용9"), complaint(8L, "여덟째", "내용8"), complaint(7L, "일곱째", "내용7")));

        List<ComplaintText> texts = complaintService.getRecentTexts(3);

        assertThat(texts).containsExactly(
                new ComplaintText(7L, "일곱째", "내용7"),
                new ComplaintText(8L, "여덟째", "내용8"),
                new ComplaintText(9L, "아홉째", "내용9"));
    }

    @Test
    void 한_줄_정보는_요청한_id_순서대로_돌려주고_없는_id는_건너뛴다() {
        Complaint classified = complaint(2L, "기초연금 지급일", "언제 들어오나요");
        classified.markClassified("복지", new BigDecimal("0.9100"), "bilstm-aihub-v1");
        given(complaintRepository.findAllById(List.of(2L, 99L, 1L)))
                .willReturn(List.of(complaint(1L, "여권 발급 기간", "며칠 걸리나요"), classified));

        List<ComplaintBrief> briefs = complaintService.getBriefs(List.of(2L, 99L, 1L));

        assertThat(briefs).containsExactly(
                new ComplaintBrief(2L, "기초연금 지급일", "복지", "CLASSIFIED", CREATED_AT),
                new ComplaintBrief(1L, "여권 발급 기간", null, "RECEIVED", CREATED_AT));
    }

    @Test
    void 빈_id_목록이면_조회하지_않는다() {
        assertThat(complaintService.getBriefs(List.of())).isEmpty();

        then(complaintRepository).should(never()).findAllById(any());
    }
}
