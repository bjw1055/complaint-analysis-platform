package com.complaintplatform.analysis.application;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * 분석 조건. analysis_jobs.params에 JSON으로 저장한다 (null인 값은 적지 않는다).
 * 토픽 분석은 {"nTopics": 7}, 군집 분석은 {"k": 4} 또는 군집 수를 자동으로 고를 때 {}.
 *
 * @param nTopics 토픽 수 (TOPIC만)
 * @param k       군집 수 (CLUSTER만). null이면 자동으로 고른다.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record AnalysisParams(Integer nTopics, Integer k) {
}
