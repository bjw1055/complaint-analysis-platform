package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.domain.Complaint;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 민원 한 건 (등록 결과, 상세 조회). 분류 전이거나 실패했으면 category, confidence, modelVersion은 null이다.
 */
public record ComplaintDetail(Long id, String title, String content, String status,
                              String category, BigDecimal confidence, String modelVersion,
                              LocalDateTime createdAt) {

    public static ComplaintDetail from(Complaint complaint) {
        return new ComplaintDetail(complaint.getId(), complaint.getTitle(), complaint.getContent(),
                complaint.getStatus().name(), complaint.getCategory(), complaint.getConfidence(),
                complaint.getModelVersion(), complaint.getCreatedAt());
    }
}
