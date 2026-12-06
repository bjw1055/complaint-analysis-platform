package com.complaintplatform.complaint;

import java.time.LocalDateTime;

/**
 * complaint 모듈이 다른 모듈(analysis의 대시보드)에 공개하는 통계 인터페이스.
 * 다른 모듈은 complaints 테이블을 직접 조회하지 않고 이것만 쓴다.
 * MSA 전환 때는 이 인터페이스의 구현만 REST 클라이언트로 바꾼다.
 */
public interface ComplaintStatisticsService {

    /**
     * 전체 민원의 상태별·분야별 건수와, since 이후에 등록된 민원 수.
     */
    ComplaintStatistics statistics(LocalDateTime since);
}
