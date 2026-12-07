package com.complaintplatform.analysis.application;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 민원 한 건의 유사 민원 (GET /api/analysis/similar/{complaintId}). 가장 최근에 끝난 군집 분석 결과로 찾는다.
 *
 * @param jobId             그 군집 분석 작업
 * @param analyzedAt        그 분석이 끝난 시각
 * @param analyzed          그 분석에 이 민원이 들어 있었는지
 * @param notAnalyzedReason analyzed가 false인 이유. true이면 null
 * @param cluster           이 민원의 군집 번호. 분석에 없었거나, 명사가 없어 군집에 들지 못했으면 null
 * @param keywords          그 군집의 키워드
 * @param similar           같은 군집에서 비슷한 민원 (비슷한 순). 분석 뒤에 지워진 민원은 뺀다.
 */
public record SimilarComplaints(Long complaintId, Long jobId, LocalDateTime analyzedAt, boolean analyzed,
                                NotAnalyzedReason notAnalyzedReason, Integer cluster, List<String> keywords,
                                List<Item> similar) {

    /**
     * 분석에 들어 있지 않은 이유. 분석은 그때 가장 최근에 등록된 민원 analysis.max-complaints건(기본 1,000건)만 본다.
     */
    public enum NotAnalyzedReason {

        /** 그 분석 뒤에 등록된 민원 */
        REGISTERED_AFTER,

        /** 분석한 범위(최근 민원)보다 먼저 등록된 오래된 민원 */
        OUT_OF_RANGE
    }

    /**
     * @param category   분류된 분야 (분류 전이거나 실패했으면 null)
     * @param status     분류 상태 (RECEIVED, CLASSIFIED, FAILED). category가 null인 이유를 화면이 구분하는 데 쓴다.
     * @param similarity TF-IDF 코사인 유사도 (0~1)
     */
    public record Item(Long id, String title, String category, String status, double similarity) {
    }
}
