package com.complaintplatform.complaint;

import java.time.LocalDateTime;
import java.util.List;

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

    /**
     * 토픽·군집 분석에 쓸 민원 글. 가장 최근에 등록된 민원부터 최대 limit건을 골라
     * id 오름차순(등록 순서)으로 돌려준다.
     *
     * @param limit 1 이상
     */
    List<ComplaintText> getRecentTexts(int limit);

    /**
     * 민원 한 줄 정보. ids 순서대로 돌려주고, 없는 id는 건너뛴다.
     */
    List<ComplaintBrief> getBriefs(List<Long> ids);
}
