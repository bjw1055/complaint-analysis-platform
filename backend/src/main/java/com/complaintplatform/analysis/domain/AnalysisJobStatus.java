package com.complaintplatform.analysis.domain;

import java.util.Set;

/**
 * 분석 작업 상태: PENDING(요청됨) → RUNNING(계산 중) → DONE(완료) 또는 FAILED(실패).
 * analysis_jobs.status 컬럼(ENUM)과 같은 값이다.
 */
public enum AnalysisJobStatus {
    PENDING,
    RUNNING,
    DONE,
    FAILED;

    /** 아직 끝나지 않은 상태 */
    public static final Set<AnalysisJobStatus> IN_PROGRESS = Set.of(PENDING, RUNNING);

    public boolean inProgress() {
        return IN_PROGRESS.contains(this);
    }
}
