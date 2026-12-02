package com.complaintplatform.complaint.domain;

/**
 * 분류 상태. 등록하면 RECEIVED, model-service 분류에 성공하면 CLASSIFIED, 실패하면 FAILED.
 */
public enum ComplaintStatus {
    RECEIVED,
    CLASSIFIED,
    FAILED
}
