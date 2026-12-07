package com.complaintplatform.analysis.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * analysis_jobs 테이블 (V2__create_complaint_tables.sql). analysis 모듈 밖으로 내보내지 않는다.
 * 요청자는 user 모듈의 users.id 값만 저장한다 (FK·JOIN 없음).
 *
 * <p>params와 result는 MySQL JSON 컬럼이다. 문자열(JSON 텍스트)로 읽고 쓰며, 만들고 읽는 일은 application 계층이 한다.
 * MySQL은 JSON을 저장할 때 공백과 키 순서를 바꿀 수 있으므로 문자열을 그대로 비교하지 않는다.
 */
@Entity
@Table(name = "analysis_jobs")
public class AnalysisJob {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private AnalysisType type;

    /** 요청 조건 (예: {"nTopics": 7}) */
    @Column(nullable = false, updatable = false, columnDefinition = "json")
    private String params;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AnalysisJobStatus status;

    /** DONE이면 분석 결과, FAILED이면 실패 이유({"message": "..."}), 그 밖에는 null */
    @Column(columnDefinition = "json")
    private String result;

    @Column(name = "requested_by", nullable = false, updatable = false)
    private Long requestedBy;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(name = "finished_at")
    private LocalDateTime finishedAt;

    protected AnalysisJob() {
        // JPA용
    }

    private AnalysisJob(AnalysisType type, String params, Long requestedBy) {
        this.type = type;
        this.params = params;
        this.requestedBy = requestedBy;
        this.status = AnalysisJobStatus.PENDING;
    }

    /** 요청된(PENDING) 작업을 만든다. */
    public static AnalysisJob request(AnalysisType type, String params, Long requestedBy) {
        return new AnalysisJob(type, params, requestedBy);
    }

    @PrePersist
    void prePersist() {
        // DB 컬럼이 DATETIME(초 단위)이라 초 단위로 자른다 (Complaint와 같다).
        this.createdAt = now();
    }

    /** 지금 상태에서 시작할 수 있는지 (PENDING) */
    public boolean canStart() {
        return status == AnalysisJobStatus.PENDING;
    }

    /** 지금 상태에서 완료할 수 있는지 (RUNNING) */
    public boolean canFinish() {
        return status == AnalysisJobStatus.RUNNING;
    }

    /** 지금 상태에서 실패로 바꿀 수 있는지 (PENDING 또는 RUNNING) */
    public boolean canFail() {
        return status.inProgress();
    }

    /** 계산 시작: PENDING → RUNNING */
    public void start() {
        if (!canStart()) {
            throw new IllegalStateException("PENDING 작업만 시작할 수 있습니다: " + status);
        }
        this.status = AnalysisJobStatus.RUNNING;
    }

    /** 완료: RUNNING → DONE. result는 분석 결과 JSON이다. */
    public void finish(String result) {
        if (!canFinish()) {
            throw new IllegalStateException("RUNNING 작업만 완료할 수 있습니다: " + status);
        }
        this.status = AnalysisJobStatus.DONE;
        this.result = result;
        this.finishedAt = now();
    }

    /** 실패: PENDING 또는 RUNNING → FAILED. reason은 실패 이유 JSON이다. */
    public void fail(String reason) {
        if (!canFail()) {
            throw new IllegalStateException("끝난 작업은 실패로 바꿀 수 없습니다: " + status);
        }
        this.status = AnalysisJobStatus.FAILED;
        this.result = reason;
        this.finishedAt = now();
    }

    private static LocalDateTime now() {
        return LocalDateTime.now().truncatedTo(ChronoUnit.SECONDS);
    }

    public Long getId() {
        return id;
    }

    public AnalysisType getType() {
        return type;
    }

    public String getParams() {
        return params;
    }

    public AnalysisJobStatus getStatus() {
        return status;
    }

    public String getResult() {
        return result;
    }

    public Long getRequestedBy() {
        return requestedBy;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public LocalDateTime getFinishedAt() {
        return finishedAt;
    }
}
