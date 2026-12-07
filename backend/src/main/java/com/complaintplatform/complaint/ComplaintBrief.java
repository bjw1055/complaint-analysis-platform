package com.complaintplatform.complaint;

import java.time.LocalDateTime;

/**
 * 다른 모듈에 넘기는 민원 한 줄 정보 (예: 유사 민원 목록). 내용(content)은 넣지 않는다.
 *
 * @param category 분류된 분야. 분류 전이거나 실패했으면 null
 * @param status   RECEIVED, CLASSIFIED, FAILED
 */
public record ComplaintBrief(Long id, String title, String category, String status, LocalDateTime createdAt) {
}
