package com.complaintplatform.complaint.application;

import java.math.BigDecimal;

/**
 * 분류 결과. ComplaintClassifier 구현이 DB에 들어갈 수 있는 값인지 확인한 뒤 넘긴다.
 *
 * @param category     분야 (모델의 레이블, 하드코딩하지 않는다)
 * @param confidence   확신도 0~1, 소수 넷째 자리 (DECIMAL(5,4))
 * @param modelVersion 분류에 쓴 모델 버전
 */
public record Classification(String category, BigDecimal confidence, String modelVersion) {
}
