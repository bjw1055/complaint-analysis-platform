package com.complaintplatform.analysis.api;

import com.complaintplatform.analysis.domain.AnalysisType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

/**
 * POST /api/analysis 요청. 예: {"type": "TOPIC", "params": {"nTopics": 7}}, {"type": "CLUSTER"}
 *
 * @param type   TOPIC 또는 CLUSTER
 * @param params 생략할 수 있다. TOPIC은 nTopics, CLUSTER는 k만 쓴다. 그 종류에서 쓰지 않는 값은 무시하지만,
 *               범위(2~10) 검사는 종류와 상관없이 한다 (예: CLUSTER에 nTopics 1을 보내면 400).
 */
public record AnalysisRequest(
        @NotNull(message = "분석 종류(type)는 TOPIC 또는 CLUSTER여야 합니다.") AnalysisType type,
        @Valid Params params) {

    /**
     * @param nTopics 토픽 수 (2~10). 생략하면 7
     * @param k       군집 수 (2~10). 생략하면 실루엣 점수로 고른다.
     */
    public record Params(
            @Min(value = 2, message = "토픽 수(nTopics)는 2 이상이어야 합니다.")
            @Max(value = 10, message = "토픽 수(nTopics)는 10 이하여야 합니다.") Integer nTopics,
            @Min(value = 2, message = "군집 수(k)는 2 이상이어야 합니다.")
            @Max(value = 10, message = "군집 수(k)는 10 이하여야 합니다.") Integer k) {
    }
}
