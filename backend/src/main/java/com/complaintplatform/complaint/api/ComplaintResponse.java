package com.complaintplatform.complaint.api;

import com.complaintplatform.complaint.application.ComplaintDetail;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 민원 등록 응답과 상세 조회 응답. 제목과 내용은 개인정보를 가린 뒤 저장된 값이다.
 * 분류 전(RECEIVED)이거나 실패(FAILED)면 category, confidence, modelVersion은 null이다.
 */
public record ComplaintResponse(Long id, String title, String content, String status, String category,
                                BigDecimal confidence, String modelVersion, LocalDateTime createdAt) {

    public static ComplaintResponse from(ComplaintDetail complaint) {
        return new ComplaintResponse(complaint.id(), complaint.title(), complaint.content(), complaint.status(),
                complaint.category(), complaint.confidence(), complaint.modelVersion(), complaint.createdAt());
    }
}
