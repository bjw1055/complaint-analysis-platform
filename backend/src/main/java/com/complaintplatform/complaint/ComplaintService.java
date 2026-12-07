package com.complaintplatform.complaint;

import java.time.LocalDateTime;

/**
 * complaint 모듈이 다른 모듈(analysis)에 공개하는 인터페이스.
 * MSA 전환(complaint-service 분리) 때는 이 인터페이스의 구현만 REST 클라이언트로 바꾼다.
 */
public interface ComplaintService {

    /**
     * 대시보드용 민원 통계.
     *
     * @param since 이 시각 이후(포함)에 등록된 민원 수를 {@link ComplaintStats#countSince()}로 센다
     */
    ComplaintStats getStats(LocalDateTime since);
}
