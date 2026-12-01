-- MySQL 컨테이너 최초 기동 시 1회 실행된다.
-- 테이블은 여기서 만들지 않는다 (backend의 Flyway가 생성).
-- app_svc 계정은 이 파일보다 먼저 docker-compose.yml의 MYSQL_USER·MYSQL_PASSWORD(.env의 DB_PASSWORD)로 만들어진다.
-- 비밀번호는 .env에만 두므로 이 파일에는 적지 않는다.
-- MSA로 전환할 때 서비스별 DB·계정으로 나눈다 (docs/design/MSA_MIGRATION.md).

CREATE DATABASE IF NOT EXISTS complaint_platform CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;
GRANT ALL PRIVILEGES ON complaint_platform.* TO 'app_svc'@'%';
FLUSH PRIVILEGES;
