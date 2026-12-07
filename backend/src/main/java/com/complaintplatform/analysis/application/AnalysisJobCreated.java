package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJobStatus;

/**
 * 분석 요청의 응답. 상태는 보통 PENDING이고, 같은 종류의 분석이 이미 진행 중이었으면 그 작업의 상태다.
 */
public record AnalysisJobCreated(Long jobId, AnalysisJobStatus status) {
}
