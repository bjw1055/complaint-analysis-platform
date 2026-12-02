package com.complaintplatform.complaint.application;

import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;

@ExtendWith(MockitoExtension.class)
class ComplaintQueryServiceTest {

    @Mock
    ComplaintRepository complaintRepository;

    @InjectMocks
    ComplaintQueryService queryService;

    @ParameterizedTest(name = "[{0}] → {1}")
    @CsvSource(delimiter = '|', nullValues = "NULL", value = {
            "버스|%버스%",
            "'  버스 배차  '|%버스 배차%",
            "50%|%50!%%",
            "a_b|%a!_b%",
            "!|%!!%",
            "''|NULL",
            "'   '|NULL",
            "NULL|NULL"
    })
    void 검색어를_특수문자를_이스케이프한_LIKE_패턴으로_바꾼다(String keyword, String expected) {
        assertThat(ComplaintQueryService.toLikePattern(keyword)).isEqualTo(expected);
    }

    @Test
    void 빈_분야와_검색어는_조건_없이_최신순으로_찾는다() {
        given(complaintRepository.search(any(), any(), any(Pageable.class))).willReturn(Page.empty());

        queryService.search(" ", "", 2, 20);

        then(complaintRepository).should().search(null, null,
                PageRequest.of(2, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
    }

    @Test
    void 분야는_앞뒤_공백을_지우고_찾는다() {
        given(complaintRepository.search(any(), any(), any(Pageable.class))).willReturn(Page.empty());

        queryService.search(" 행정 ", "등본", 0, 20);

        then(complaintRepository).should().search("행정", "%등본%",
                PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"))));
    }

    @Test
    void 없는_민원이면_COMPLAINT_NOT_FOUND() {
        given(complaintRepository.findById(404L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> queryService.get(404L))
                .isInstanceOf(BusinessException.class)
                .extracting("errorCode").isEqualTo(ErrorCode.COMPLAINT_NOT_FOUND);
    }
}
