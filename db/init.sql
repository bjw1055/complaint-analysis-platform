-- MySQL 컨테이너 최초 기동 시 1회 실행된다.
-- 테이블은 여기서 만들지 않는다 (backend의 Flyway가 생성).
-- 'change-me'는 .env의 DB_PASSWORD와 같은 값으로 바꾼다.
-- MSA로 전환할 때 서비스별 DB·계정으로 나눈다 (docs/design/MSA_MIGRATION.md).

CREATE DATABASE IF NOT EXISTS complaint_platform CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
CREATE USER IF NOT EXISTS 'app_svc'@'%' IDENTIFIED BY 'change-me';
GRANT ALL PRIVILEGES ON complaint_platform.* TO 'app_svc'@'%';
FLUSH PRIVILEGES;
