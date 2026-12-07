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
| params | JSON | 분석 조건. TOPIC은 `{"nTopics": 7}`, CLUSTER는 `{}` 또는 `{"k": 5}` |
| status | ENUM('PENDING','RUNNING','DONE','FAILED') | `PENDING` → `RUNNING` → `DONE` 또는 `FAILED` |
| result | JSON NULL | `DONE`: 분석 결과 (API_SPEC.md의 `result` 형식). `FAILED`: `{"message": "실패 이유"}`. 진행 중에는 NULL |
| requested_by | BIGINT | 요청자 user_id, FK 없음 |
| created_at | DATETIME | |
| finished_at | DATETIME NULL | `DONE` 또는 `FAILED`가 된 시각 |

- `result`에는 민원을 id로만 저장한다 (군집 결과의 `assignments`). 유사 민원의 제목과 분야는 조회할 때 complaint 모듈이 공개한 `ComplaintService`로 가져온다 (complaints와 JOIN하지 않는다).
- 결과는 지우지 않고 쌓인다. 화면은 종류마다 가장 최근에 끝난 작업만 쓴다.
- 상태는 짧은 트랜잭션에서 그 행을 `SELECT ... FOR UPDATE`로 다시 읽은 뒤 바꾼다. 계산 스레드와 다른 요청이 같은 작업을 동시에 바꿔도 앞의 변경을 덮어쓰지 않는다 (버전 컬럼은 두지 않는다).
- `created_at`·`finished_at`은 backend 서버의 시간대로 저장한다 (DATETIME에는 시간대가 없다). 서버가 다시 시작되면 시각과 상관없이 진행 중인 작업을 모두 `FAILED`로 바꾸므로, 그 정리는 시간대가 바뀌어도 맞다.
