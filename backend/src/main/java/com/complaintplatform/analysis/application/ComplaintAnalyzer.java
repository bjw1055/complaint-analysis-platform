package com.complaintplatform.analysis.application;

import com.complaintplatform.complaint.ComplaintText;

import java.util.List;

/**
 * 토픽·군집을 계산하는 쪽. 구현은 model-service를 호출하는 infrastructure.ModelServiceAnalyzer다
 * (모델과 텍스트 전처리는 model-service에만 둔다).
 *
 * <p>계산하지 못하면 화면에 보여 줄 이유를 담아 {@link AnalysisFailedException}을 던진다.
 */
public interface ComplaintAnalyzer {

    /**
     * LDA 토픽.
     *
     * @param complaints 분석할 민원 (1건 이상)
     * @param nTopics    토픽 수 (2~10)
     */
    TopicResult topics(List<ComplaintText> complaints, int nTopics);

    /**
     * TF-IDF + KMeans 군집과 민원별 유사 민원.
     *
     * @param complaints 분석할 민원 (1건 이상)
     * @param k          군집 수 (2~10). null이면 실루엣 점수가 가장 높은 군집 수를 고른다.
     */
    ClusterResult clusters(List<ComplaintText> complaints, Integer k);
}
