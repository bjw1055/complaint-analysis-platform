package com.complaintplatform.analysis.application;

import java.util.List;
import java.util.Optional;

/**
 * 군집 분석(TF-IDF + KMeans) 결과. analysis_jobs.result에 이 모양의 JSON으로 저장하고, API에도 그대로 내보낸다.
 * model-service는 민원을 입력 순서 번호로만 알기 때문에, 순서 번호를 민원 id로 바꿔서 저장한다.
 *
 * @param complaintCount 분석에 보낸 민원 수
 * @param documents      군집에 들어간 민원 수 (명사가 없는 민원은 빠진다)
 * @param k              군집 수. 요청에 없으면 실루엣 점수로 고른 값이다.
 * @param silhouette     실루엣 계수 (-1~1, 클수록 군집이 잘 나뉘었다)
 * @param clusters       군집별 키워드와 민원 수 (민원이 많은 군집부터)
 * @param assignments    분석에 보낸 민원마다 군집 번호와 유사 민원
 */
public record ClusterResult(int complaintCount, int documents, int k, double silhouette,
                            List<Cluster> clusters, List<Assignment> assignments) {

    /** 명사가 없어 군집에 들지 못한 민원의 군집 번호 */
    public static final int NO_CLUSTER = -1;

    public Optional<Assignment> assignmentOf(long complaintId) {
        return assignments.stream().filter(item -> item.complaintId() == complaintId).findFirst();
    }

    public Optional<Cluster> cluster(int number) {
        return clusters.stream().filter(item -> item.cluster() == number).findFirst();
    }

    /**
     * @param keywords 이 군집에서 TF-IDF 평균이 큰 단어 (큰 것부터)
     */
    public record Cluster(int cluster, List<String> keywords, int count) {
    }

    /**
     * @param cluster 군집 번호. 명사가 없으면 {@link #NO_CLUSTER}
     * @param similar 같은 군집에서 비슷한 민원 (비슷한 순, 최대 5건, 유사도 0.25 이상만)
     */
    public record Assignment(long complaintId, int cluster, List<Neighbor> similar) {
    }

    /**
     * @param similarity TF-IDF 코사인 유사도 (0~1)
     */
    public record Neighbor(long complaintId, double similarity) {
    }
}
