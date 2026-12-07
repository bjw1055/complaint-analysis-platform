package com.complaintplatform.analysis.domain;

/**
 * 분석 종류. analysis_jobs.type 컬럼(ENUM)과 같은 값이다.
 */
public enum AnalysisType {

    /** LDA 토픽 분석 (대시보드의 주요 토픽) */
    TOPIC,

    /** TF-IDF + KMeans 군집 분석 (민원 상세의 유사 민원) */
    CLUSTER
}
