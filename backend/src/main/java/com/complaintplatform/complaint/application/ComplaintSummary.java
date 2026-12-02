package com.complaintplatform.complaint.application;

import com.complaintplatform.complaint.domain.Complaint;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 목록의 한 줄. 내용(content)은 넣지 않는다.
 */
public record ComplaintSummary(Long id, String title, String status, String category,
                               BigDecimal confidence, LocalDateTime createdAt) {

    public static ComplaintSummary from(Complaint complaint) {
        return new ComplaintSummary(complaint.getId(), complaint.getTitle(), complaint.getStatus().name(),
                complaint.getCategory(), complaint.getConfidence(), complaint.getCreatedAt());
    }
}
