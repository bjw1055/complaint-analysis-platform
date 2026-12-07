package com.complaintplatform.analysis.application;

import com.complaintplatform.analysis.domain.AnalysisJobStatus;
import com.complaintplatform.analysis.domain.AnalysisType;
import com.fasterxml.jackson.annotation.JsonRawValue;

import java.time.LocalDateTime;

/**
 * 분석 작업 한 건 (GET /api/analysis/{jobId}, /latest).
 * params와 result는 DB에 저장한 JSON을 그대로 내보낸다.
 *
 * @param params     분석 조건 ({@link AnalysisParams} 모양)
 * @param result     DONE일 때만: {@link TopicResult} 또는 {@link ClusterResult} 모양. 그 밖에는 null
 * @param message    FAILED일 때만: 실패 이유. 그 밖에는 null
 * @param finishedAt DONE 또는 FAILED가 된 시각
 */
public record AnalysisJobView(Long jobId, AnalysisType type, AnalysisJobStatus status,
                              @JsonRawValue String params, @JsonRawValue String result, String message,
                              LocalDateTime createdAt, LocalDateTime finishedAt) {
}
