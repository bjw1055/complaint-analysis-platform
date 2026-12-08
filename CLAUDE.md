# CLAUDE.md

민원 분석 플랫폼: 한국어 민원 텍스트를 BiLSTM으로 분야 분류하고 LDA·KMeans로 이슈를 분석하는 웹 서비스. 기간은 2026-12-14까지.

**개발 방식: 모듈러 모놀리스로 먼저 완성하고, 시간이 남으면 MSA로 단계적 전환한다.**
최종 목표 구조는 `docs/design/target-architecture.png`(MSA)지만, 지금 단계에서는 게이트웨이·서비스 분리·Kafka를 만들지 않는다.

## 먼저 읽을 문서

1. `docs/DEV_GUIDE.md`: 단계별 진행 순서와 단계별 확인 방법 (지금 어느 단계인지 여기서 확인)
2. `docs/design/API_SPEC.md`, `docs/design/DB_SCHEMA.md`: 엔드포인트, 테이블
3. `docs/design/MSA_MIGRATION.md`: 나중에 MSA로 나눌 때의 순서 (지금은 참고만)

## 현재 구조 (3개 실행 단위)

| 폴더 | 기술 | 포트 | 역할 |
| --- | --- | --- | --- |
| `backend/` | Spring Boot (Java 21), 모듈러 모놀리스 | 8080 | 회원·인증(JWT), 민원, 분석 작업, 대시보드 |
| `model-service/` | FastAPI (Python 3.11, TensorFlow) | 8000 | BiLSTM 분류, LDA 토픽, KMeans 군집 |
| `frontend/` | React (Vite) | 5173 (개발), 3000 (도커) | 민원 등록, 목록·상세, 대시보드 |

DB: MySQL 8 하나, database 1개(`complaint_platform`). docker-compose로 실행.
도커로 전체를 띄우면(8단계) 밖에 여는 포트는 화면(3000)과 DB(3307)뿐이다. 화면의 nginx가 `/api` 요청을 backend로 넘기고, backend·model-service는 컨테이너끼리만 통신한다. 도커 backend와 로컬 backend(8080)는 같은 DB를 쓰므로 함께 켜지 않는다.

## 반드시 지킬 규칙 (나중에 MSA로 나누기 위한 것)

- backend는 모듈별 패키지로 나눈다: `user`, `complaint`, `analysis`, `common`.
- 다른 모듈의 Repository·Entity를 직접 쓰지 않는다. 다른 모듈은 그 모듈이 공개한 Service 인터페이스로만 호출한다.
- 테이블은 모듈이 소유한다(users = user, complaints·analysis_jobs = complaint/analysis). 모듈을 넘는 FK와 JOIN은 금지하고 `user_id` 값만 저장한다.
- 모델 추론과 텍스트 전처리는 `model-service`(Python)에만 둔다. Spring에서 다시 구현하지 않는다.
  - 예외: 민원의 전화번호·주민등록번호 마스킹은 모델 전처리가 아니라 저장 규칙이라 backend complaint 모듈(`PersonalInfoMasker`)에 둔다. model-service가 꺼져 있어도 가려야 하기 때문이다.
- model-service는 무상태다. 결과 저장은 backend가 한다.
- 분류 호출이 실패해도 민원 등록은 성공해야 한다 (`RECEIVED` → `CLASSIFIED` 또는 `FAILED`). 호출에는 타임아웃을 건다.
- 테이블은 Flyway 마이그레이션으로 만든다. `db/init.sql`은 DB 생성과 권한 부여만 하고, `app_svc` 계정은 docker-compose가 `.env`의 `DB_PASSWORD`로 만든다.
- 비밀번호·JWT 키는 `.env`에만 둔다. `.env`는 커밋하지 않는다.
- 학습 데이터는 커밋하지 않는다. AI Hub 데이터는 약관상 재배포·국외 반출이 금지라서 레포, Docker 이미지, 해외 클라우드(Colab 등)에 두지 않는다.

## 확정된 결정

- 딥러닝: TensorFlow/Keras (교재 7장 BiLSTM 기반). 학습(이 PC)과 서빙(Docker) 모두 `tensorflow-cpu==2.21.0`, `keras==3.15.1`을 쓴다. 저장한 모델은 학습 때와 같은 Keras 버전으로 불러와야 한다.
- 학습 데이터: 교재(「모두의 한국어 텍스트 분석 with 파이썬」 7.2)의 120다산콜재단 데이터로 먼저 학습한다. 전체 2,645건(10개 분야) 중 교재처럼 행정·경제·복지 3개 분야 2,138건을 쓴다. 과적합이 크면 AI Hub 「민원 업무 자동화 인공지능 언어 데이터」로 교체한다.
- 모델 학습은 Colab이 아니라 이 PC(CPU)에서 한다. 실험 기록(그래프, 수치)은 `docs/experiments/`에 남긴다.
- DB: MySQL 8 (MariaDB 아님).

## 작업 방식

- 한 번에 DEV_GUIDE의 한 단계만 진행하고, 단계의 "확인"을 통과하면 커밋한다.
- 큰 변경 전에는 계획을 먼저 보여주고 승인받는다.
- 결정이 필요한 사항(라이브러리 선택, 구조 변경)은 임의로 정하지 말고 먼저 묻는다.

## 자주 쓰는 명령

```bash
cp .env.example .env          # 최초 1회
docker compose up -d mysql    # DB 기동
docker compose down -v        # DB 초기화 (init.sql 재적용)
docker compose up --build -d --wait   # 전체 실행, 처음과 코드를 바꾼 뒤 (화면 http://localhost:3000)
docker compose up -d --wait           # 전체 실행, 이미 만든 이미지로 (시연 때, 인터넷 없이도 된다)
docker compose down                   # 전체 끄기 (DB 데이터는 남는다)
docker compose stop frontend backend model-service   # 로컬 개발로 돌아갈 때 (DB만 남긴다)
docker compose -f docker-compose.yml -f docker-compose.public.yml up --build -d --wait   # 외부 공개 https://minlens.junwoo.shop (Cloudflare Tunnel, Access 허용 이메일만, DEV_GUIDE 참고)
```
