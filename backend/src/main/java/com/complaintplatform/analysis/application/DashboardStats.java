package com.complaintplatform.analysis.application;

import java.math.BigDecimal;
import java.util.List;

/**
 * 대시보드 숫자.
 *
 * @param totalCount         전체 민원 수
 * @param thisMonthCount     이번 달(서버 시간 기준 1일 0시부터) 등록된 민원 수
 * @param classifiedCount    분류 완료(CLASSIFIED) 민원 수
 * @param classificationRate 분류 완료율 0~1 (소수 넷째 자리). 민원이 없으면 0
 * @param categoryCounts     분야별 민원 수 (많은 순)
 */
public record DashboardStats(long totalCount, long thisMonthCount, long classifiedCount,
                             BigDecimal classificationRate, List<CategoryCount> categoryCounts) {

    public record CategoryCount(String category, long count) {
    }
}
