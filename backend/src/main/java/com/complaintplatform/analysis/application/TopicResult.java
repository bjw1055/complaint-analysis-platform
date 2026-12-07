package com.complaintplatform.analysis.application;

import java.util.List;

/**
 * 토픽 분석(LDA) 결과. analysis_jobs.result에 이 모양의 JSON으로 저장하고, API에도 그대로 내보낸다.
 *
 * @param complaintCount 분석에 보낸 민원 수
 * @param documents      명사가 있어 실제로 분석에 쓰인 민원 수
 * @param topics         토픽 (민원이 많은 토픽부터)
 */
public record TopicResult(int complaintCount, int documents, List<Topic> topics) {

    /**
     * @param topic    토픽 번호 (LDA가 매긴 번호라 순서에 뜻은 없다)
     * @param keywords 이 토픽에서 비중이 큰 단어 (큰 것부터, 최대 5개. 그 토픽에 배정된 단어만이라 더 적을 수 있다)
     * @param count    이 토픽의 비중이 가장 큰 민원 수
     */
    public record Topic(int topic, List<String> keywords, int count) {
    }
}
