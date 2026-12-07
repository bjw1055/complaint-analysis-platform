package com.complaintplatform.complaint;

import java.util.List;

/**
 * 다른 모듈에 넘기는 민원 통계. Complaint 엔티티 대신 이것을 쓴다.
 *
 * @param totalCount      전체 민원 수
 * @param classifiedCount 분류된(CLASSIFIED) 민원 수
 * @param countSince      기준 시각 이후 등록된 민원 수
 * @param categoryCounts  분야별 민원 수 (많은 순, 같으면 분야 이름순). 분류되지 않은 민원은 빠진다.
 */
public record ComplaintStats(long totalCount, long classifiedCount, long countSince, List<CategoryCount> categoryCounts) {

    public record CategoryCount(String category, long count) {
    }
}
