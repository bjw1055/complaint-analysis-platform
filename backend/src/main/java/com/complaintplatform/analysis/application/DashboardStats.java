package com.complaintplatform.analysis.application;

import com.complaintplatform.complaint.ComplaintStatistics.CategoryCount;

import java.util.List;

/**
 * 대시보드 통계.
 *
 * @param classificationRate 분류 완료율 (분류 완료 ÷ 전체, 0~1, 소수 넷째 자리). 민원이 없으면 0
 * @param thisMonth          이번 달(1일 0시부터) 등록된 민원 수
 * @param topCategory        민원이 가장 많은 분야. 분류된 민원이 없으면 null
 */
public record DashboardStats(long totalComplaints, long classified, long failed, long received,
                             double classificationRate, long thisMonth, String topCategory,
                             List<CategoryCount> categories) {
}
