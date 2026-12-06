package com.complaintplatform.complaint;

import java.util.List;

/**
 * 다른 모듈에 넘기는 민원 통계. Complaint 엔티티 대신 이것을 쓴다.
 *
 * @param total      전체 민원 수
 * @param classified 분류 완료(CLASSIFIED) 수
 * @param failed     분류 실패(FAILED) 수
 * @param received   분류 전(RECEIVED) 수
 * @param since      기준 시각 이후 등록된 민원 수
 * @param categories 분야별 건수. 건수가 많은 순, 같으면 분야 이름 가나다순
 */
public record ComplaintStatistics(long total, long classified, long failed, long received, long since,
                                  List<CategoryCount> categories) {

    public record CategoryCount(String category, long count) {
    }
}
