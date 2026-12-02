package com.complaintplatform.complaint.api;

import com.complaintplatform.complaint.application.ComplaintSummary;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/**
 * 민원 목록의 한 줄.
 */
public record ComplaintSummaryResponse(Long id, String title, String status, String category,
                                       BigDecimal confidence, LocalDateTime createdAt) {

    public static ComplaintSummaryResponse from(ComplaintSummary complaint) {
        return new ComplaintSummaryResponse(complaint.id(), complaint.title(), complaint.status(),
                complaint.category(), complaint.confidence(), complaint.createdAt());
    }
}
