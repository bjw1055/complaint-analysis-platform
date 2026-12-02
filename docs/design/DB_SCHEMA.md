# DB 설계 (MySQL 8)

- 현재: database `complaint_platform` 하나, 계정 `app_svc` 하나. DB와 권한은 `db/init.sql`이, 계정은 docker-compose가 `.env`의 `DB_PASSWORD`로 만든다.
- 테이블은 backend의 Flyway가 만든다. 마이그레이션 파일은 `backend/src/main/resources/db/migration/`에 있다 (V1: users, V2: complaints·analysis_jobs).
- DB는 하나지만 **테이블마다 소유 모듈이 정해져 있다.** 다른 모듈의 테이블을 직접 조회하거나 JOIN하지 않는다. 그래야 MSA 전환 때 테이블을 그대로 옮길 수 있다.

## 테이블과 소유 모듈

| 테이블 | 소유 모듈 | MSA 전환 후 |
| --- | --- | --- |
| users | user | user_db (user-service) |
| complaints | complaint | complaint_db (complaint-service) |
| analysis_jobs | analysis | complaint_db (complaint-service) |

## users

| 컬럼 | 타입 | 설명 |
| --- | --- | --- |
| id | BIGINT PK AUTO_INCREMENT | |
| email | VARCHAR(255) UNIQUE | 로그인 ID |
| password_hash | VARCHAR(255) | BCrypt 해시 |
| name | VARCHAR(50) | |
| role | ENUM('USER','ADMIN') | 권한 |
| created_at | DATETIME | |

## complaints

| 컬럼 | 타입 | 설명 |
| --- | --- | --- |
| id | BIGINT PK AUTO_INCREMENT | |
| user_id | BIGINT | 작성자 ID, FK 없음 |
| title | VARCHAR(200) | |
| content | TEXT | 민원 본문 |
| category | VARCHAR(50) NULL | 예측 분야 |
| confidence | DECIMAL(5,4) NULL | 예측 확률 |
| model_version | VARCHAR(30) NULL | 분류에 사용한 모델 버전 |
| status | ENUM('RECEIVED','CLASSIFIED','FAILED') | 분류 상태 |
| created_at | DATETIME | |

## analysis_jobs

| 컬럼 | 타입 | 설명 |
| --- | --- | --- |
| id | BIGINT PK AUTO_INCREMENT | jobId |
| type | ENUM('TOPIC','CLUSTER') | LDA 또는 KMeans |
| params | JSON | 토픽 수, k 등 |
| status | ENUM('PENDING','RUNNING','DONE','FAILED') | |
| result | JSON NULL | 분석 결과 |
| requested_by | BIGINT | 요청자 user_id |
| created_at | DATETIME | |
| finished_at | DATETIME NULL | |
