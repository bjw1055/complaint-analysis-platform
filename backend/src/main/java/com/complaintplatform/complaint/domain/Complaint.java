package com.complaintplatform.complaint.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * complaints 테이블 (V2__create_complaint_tables.sql). complaint 모듈 밖으로 내보내지 않는다.
 * 작성자는 user 모듈의 users.id 값만 저장한다 (FK·JOIN 없음).
 */
@Entity
@Table(name = "complaints")
public class Complaint {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, updatable = false)
    private Long userId;

    @Column(nullable = false, length = 200)
    private String title;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(length = 50)
    private String category;

    @Column(precision = 5, scale = 4)
    private BigDecimal confidence;

    @Column(name = "model_version", length = 30)
    private String modelVersion;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private ComplaintStatus status;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    protected Complaint() {
        // JPA용
    }

    private Complaint(Long userId, String title, String content) {
        this.userId = userId;
        this.title = title;
        this.content = content;
        this.status = ComplaintStatus.RECEIVED;
    }

    /** 접수 상태(RECEIVED)의 민원을 만든다. 제목과 내용은 개인정보를 가린 뒤의 값이어야 한다. */
    public static Complaint receive(Long userId, String title, String content) {
        return new Complaint(userId, title, content);
    }

    @PrePersist
    void prePersist() {
        // DB 컬럼이 DATETIME(초 단위)이라, 저장 직후 응답과 나중에 조회한 값이 같도록 초 단위로 자른다.
        this.createdAt = LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }

    /** 분류 성공: 분야, 확신도, 분류에 쓴 모델 버전을 기록한다. */
    public void markClassified(String category, BigDecimal confidence, String modelVersion) {
        this.category = category;
        this.confidence = confidence;
        this.modelVersion = modelVersion;
        this.status = ComplaintStatus.CLASSIFIED;
    }

    /** 분류 실패: 분류 결과 없이 FAILED로 둔다. */
    public void markFailed() {
        this.category = null;
        this.confidence = null;
        this.modelVersion = null;
        this.status = ComplaintStatus.FAILED;
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getTitle() {
        return title;
    }

    public String getContent() {
        return content;
    }

    public String getCategory() {
        return category;
    }

    public BigDecimal getConfidence() {
        return confidence;
    }

    public String getModelVersion() {
        return modelVersion;
    }

    public ComplaintStatus getStatus() {
        return status;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }
}
