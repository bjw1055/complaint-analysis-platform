-- 소유 모듈: complaints = complaint, analysis_jobs = analysis (docs/design/DB_SCHEMA.md).
-- 적용 후에는 이 파일을 고치지 않는다 (Flyway 체크섬).
-- user_id, requested_by 에는 user 모듈의 users.id 값만 저장한다 (모듈을 넘는 FK 없음).
CREATE TABLE complaints (
    id            BIGINT       NOT NULL AUTO_INCREMENT,
    user_id       BIGINT       NOT NULL,
    title         VARCHAR(200) NOT NULL,
    content       TEXT         NOT NULL,
    category      VARCHAR(50)  NULL,
    confidence    DECIMAL(5,4) NULL,
    model_version VARCHAR(30)  NULL,
    status        ENUM('RECEIVED','CLASSIFIED','FAILED') NOT NULL DEFAULT 'RECEIVED',
    created_at    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    PRIMARY KEY (id),
    KEY idx_complaints_user (user_id),
    KEY idx_complaints_category (category),
    KEY idx_complaints_created (created_at)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;

CREATE TABLE analysis_jobs (
    id           BIGINT   NOT NULL AUTO_INCREMENT,
    type         ENUM('TOPIC','CLUSTER') NOT NULL,
    params       JSON     NOT NULL,
    status       ENUM('PENDING','RUNNING','DONE','FAILED') NOT NULL DEFAULT 'PENDING',
    result       JSON     NULL,
    requested_by BIGINT   NOT NULL,
    created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    finished_at  DATETIME NULL,
    PRIMARY KEY (id),
    KEY idx_jobs_status (status)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci;
