package com.complaintplatform.complaint.application;

import com.complaintplatform.common.error.BusinessException;
import com.complaintplatform.common.error.ErrorCode;
import com.complaintplatform.complaint.domain.ComplaintRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * 민원 조회 (목록, 상세, 분야 목록). complaint 모듈 안(ComplaintController)에서만 쓴다.
 * 로그인한 사용자는 모두 전체 민원을 본다 (4단계에서 정함).
 */
@Service
@Transactional(readOnly = true)
public class ComplaintQueryService {

    /** 최신 민원부터. 등록 시각(초 단위)이 같으면 나중에 들어온 것(id가 큰 것)부터. */
    private static final Sort NEWEST_FIRST = Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id"));

    private final ComplaintRepository complaintRepository;

    public ComplaintQueryService(ComplaintRepository complaintRepository) {
        this.complaintRepository = complaintRepository;
    }

    /**
     * @throws BusinessException 민원이 없으면 COMPLAINT_NOT_FOUND
     */
    public ComplaintDetail get(Long id) {
        return complaintRepository.findById(id)
                .map(ComplaintDetail::from)
                .orElseThrow(() -> new BusinessException(ErrorCode.COMPLAINT_NOT_FOUND));
    }

    /**
     * category는 같은 값, keyword는 제목이나 내용에 들어 있는 민원을 찾는다.
     * 둘 다 비어 있으면(null, 빈 문자열, 공백) 그 조건 없이 찾는다. page는 0부터 센다.
     */
    public Page<ComplaintSummary> search(String category, String keyword, int page, int size) {
        return complaintRepository.search(blankToNull(category), toLikePattern(keyword),
                        PageRequest.of(page, size, NEWEST_FIRST))
                .map(ComplaintSummary::from);
    }

    /** 지금까지 분류된 분야 이름 (가나다순). */
    public List<String> categories() {
        return complaintRepository.findCategories();
    }

    /**
     * 검색어를 LIKE 패턴(%검색어%)으로 바꾼다. 검색어 안의 %, _는 글자 그대로 찾도록 '!'로 이스케이프한다.
     * 이스케이프 문자 '!'부터 먼저 바꿔야 한다.
     */
    static String toLikePattern(String keyword) {
        String trimmed = blankToNull(keyword);
        if (trimmed == null) {
            return null;
        }
        String escaped = trimmed.replace("!", "!!").replace("%", "!%").replace("_", "!_");
        return "%" + escaped + "%";
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}
