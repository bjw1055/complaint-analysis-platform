package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.domain.Complaint;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import com.complaintplatform.complaint.domain.ComplaintStatus;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.times;

@ExtendWith(MockitoExtension.class)
class ComplaintRegistrationServiceTest {

    private static final long USER_ID = 2001L;
    private static final Classification ADMIN_RESULT =
            new Classification("행정", new BigDecimal("0.9168"), "bilstm-120-v1");

    @Mock
    ComplaintRepository complaintRepository;

    @Mock
    ComplaintClassifier complaintClassifier;

    @InjectMocks
    ComplaintRegistrationService registrationService;

    /** save()가 불린 순간의 상태 (같은 객체를 두 번 저장하므로 호출 시점에 기록해 둔다) */
    private final List<ComplaintStatus> savedStatuses = new ArrayList<>();

    /** DB처럼 처음 저장할 때 id와 등록 시각을 채운다. */
    private void saveLikeDatabase() {
        given(complaintRepository.save(any(Complaint.class))).willAnswer(invocation -> {
            Complaint complaint = invocation.getArgument(0);
            savedStatuses.add(complaint.getStatus());
            if (complaint.getId() == null) {
                ReflectionTestUtils.setField(complaint, "id", 1001L);
                ReflectionTestUtils.setField(complaint, "createdAt", LocalDateTime.of(2026, 12, 3, 9, 0));
            }
            return complaint;
        });
    }

    @Test
    void 접수로_저장한_뒤_분류에_성공하면_CLASSIFIED로_저장한다() {
        saveLikeDatabase();
        given(complaintClassifier.classify("주민등록등본 발급", "인터넷으로 되나요")).willReturn(Optional.of(ADMIN_RESULT));

        ComplaintDetail result = registrationService.register(USER_ID, "  주민등록등본 발급 ", "인터넷으로 되나요\n");

        assertThat(savedStatuses).containsExactly(ComplaintStatus.RECEIVED, ComplaintStatus.CLASSIFIED);
        assertThat(result.id()).isEqualTo(1001L);
        assertThat(result.title()).isEqualTo("주민등록등본 발급");
        assertThat(result.status()).isEqualTo("CLASSIFIED");
        assertThat(result.category()).isEqualTo("행정");
        assertThat(result.confidence()).isEqualByComparingTo("0.9168");
        assertThat(result.modelVersion()).isEqualTo("bilstm-120-v1");
        assertThat(result.createdAt()).isEqualTo(LocalDateTime.of(2026, 12, 3, 9, 0));
    }

    @Test
    void 분류에_실패해도_FAILED로_저장하고_등록은_성공한다() {
        saveLikeDatabase();
        given(complaintClassifier.classify(anyString(), anyString())).willReturn(Optional.empty());

        ComplaintDetail result = registrationService.register(USER_ID, "제목", "내용");

        assertThat(savedStatuses).containsExactly(ComplaintStatus.RECEIVED, ComplaintStatus.FAILED);
        assertThat(result.status()).isEqualTo("FAILED");
        assertThat(result.category()).isNull();
        assertThat(result.confidence()).isNull();
        assertThat(result.modelVersion()).isNull();
    }

    @Test
    void 저장하고_분류하기_전에_전화번호와_주민등록번호를_가린다() {
        saveLikeDatabase();
        given(complaintClassifier.classify(anyString(), anyString())).willReturn(Optional.empty());

        registrationService.register(USER_ID, "연락처 010-1234-5678", "주민번호 900101-1234567 확인 부탁");

        ArgumentCaptor<Complaint> saved = ArgumentCaptor.forClass(Complaint.class);
        then(complaintRepository).should(times(2)).save(saved.capture());
        assertThat(saved.getAllValues().getFirst().getTitle()).isEqualTo("연락처 010-****-****");
        assertThat(saved.getAllValues().getFirst().getContent()).isEqualTo("주민번호 900101-******* 확인 부탁");
        then(complaintClassifier).should().classify("연락처 010-****-****", "주민번호 900101-******* 확인 부탁");
    }

    @Test
    void 분류_결과_저장에_실패하면_접수_상태로_돌려준다() {
        given(complaintRepository.save(any(Complaint.class)))
                .willAnswer(invocation -> {
                    Complaint complaint = invocation.getArgument(0);
                    ReflectionTestUtils.setField(complaint, "id", 1001L);
                    return complaint;
                })
                .willThrow(new DataAccessResourceFailureException("DB 연결 끊김"));
        given(complaintClassifier.classify(anyString(), anyString())).willReturn(Optional.of(ADMIN_RESULT));

        ComplaintDetail result = registrationService.register(USER_ID, "제목", "내용");

        assertThat(result.status()).isEqualTo("RECEIVED");
        assertThat(result.category()).isNull();
    }
}
