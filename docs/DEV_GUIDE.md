# 개발 진행 가이드

모듈러 모놀리스로 핵심 기능을 먼저 완성하고, 여유가 있으면 MSA로 전환한다. 단계마다 "확인"을 통과한 뒤 커밋하고 다음 단계로 넘어간다.

| 기간 | 단계 | 목표 |
| --- | --- | --- |
| 11/24~11/30 | 0~4단계 | 등록 → 분류(가짜) → 저장 → 조회가 API로 동작 |
| 12/1~12/7 | 5~7단계 | 실제 모델 연결, React 화면, 토픽·군집 분석 |
| 12/8~12/14 | 8단계 (+9단계 선택) | docker-compose 통합, 시연, 결과 보고서 |

모델 학습은 Colab이 아니라 이 PC(CPU)에서 한다 (5단계). 4단계는 가짜 model-service로도 진행할 수 있어서 모델을 기다리지 않아도 된다.

---

## 0단계. 준비

설치 확인: JDK 21, Node.js LTS, uv (Python 3.11은 3단계에서 uv가 내려받는다), Docker Desktop, Git, Claude Code

1. GitHub에 레포(`complaint-analysis-platform`)를 만들고 클론한다.
2. 이 패키지의 파일을 레포 루트에 복사하고 첫 커밋을 한다.
3. `cp .env.example .env` 후 `.env`의 세 값을 자기만의 무작위 값으로 바꾼다. 예시 값(`change-me` 등)은 레포에 그대로 있으므로 쓰지 않는다.
   - `JWT_SECRET`은 32자 이상이어야 한다. 무작위 값은 Git Bash에서 `openssl rand -hex 32`로 만들 수 있다.
   - 비밀번호는 `.env`에만 둔다. `db/init.sql`은 고치지 않는다 (`app_svc` 계정은 docker-compose가 `DB_PASSWORD`로 만든다).
   - DB를 만든 뒤에 `.env`의 비밀번호를 바꿨다면 `docker compose down -v`로 DB를 다시 만든다 (DB 데이터가 지워진다).
4. 레포 루트에서 Claude Code를 실행한다. `CLAUDE.md`를 자동으로 읽는다.

IDE: backend는 IntelliJ, model-service·frontend는 VS Code.

## 1단계. MySQL 기동

```bash
docker compose up -d mysql
```

확인: `app_svc` 계정으로 `complaint_platform` DB에 접속된다 (IntelliJ Database 탭 또는 MySQL Workbench).

## 2단계. backend 뼈대 + 회원·인증 (IntelliJ)

Claude Code에 요청 예시:

```text
DEV_GUIDE 2단계를 진행하자. backend/ 에 Spring Boot(Java 21, Gradle) 프로젝트를 만들어줘.
의존성: Web, Data JPA, MySQL Driver, Flyway(MySQL용 모듈 포함), Validation, Security, JWT 라이브러리.
패키지는 user, complaint, analysis, common 으로 나누고 CLAUDE.md 규칙을 지켜줘.
docs/snippets/migration/V1__create_users.sql 을 Flyway 마이그레이션으로 옮기고,
POST /api/auth/signup, POST /api/auth/login(JWT 발급), GET /api/users/me 를 구현해줘.
먼저 계획을 보여줘.
```

확인 (Postman 또는 IntelliJ HTTP Client):
- 실행하면 Flyway가 `users` 테이블을 만든다.
- 회원가입 → 로그인 → 토큰으로 `/api/users/me` 호출 시 내 정보가 나온다.
- 토큰 없이 `/api/users/me` 호출 시 401.

## 3단계. model-service 가짜 버전 (VS Code)

`docs/snippets/model-service-stub/`을 `model-service/`로 복사한다. 항상 고정 결과를 돌려주는 FastAPI다.
패키지는 model-service 전용 Python 3.11 가상환경(`model-service/.venv`)에 설치한다. PC에 원래 있는 Python에는 설치하지 않는다.

```bash
cd model-service
uv venv --python 3.11                # 처음 한 번만. Python 3.11이 없으면 uv가 내려받는다.
uv pip install -r requirements.txt   # requirements.txt가 바뀔 때마다
uv run uvicorn main:app --port 8000
```

VS Code에서 `fastapi` import에 경고 표시가 나오면 `Python: Select Interpreter`에서 `model-service\.venv`를 고른다.

확인: `http://localhost:8000/docs`에서 `/predict`, `/topics`, `/clusters`가 응답한다.

## 4단계. 민원 + 분류 연동

```text
DEV_GUIDE 4단계를 진행하자. V2__create_complaint_tables.sql 을 마이그레이션에 추가하고,
complaint 모듈에 민원 등록·목록·상세 API를 API_SPEC.md 대로 만들어줘.
등록 시 RECEIVED 로 저장한 뒤 model-service /predict 를 호출해서(타임아웃 3초)
성공하면 CLASSIFIED, 실패하면 FAILED 로 바꿔줘. 작성자는 로그인 사용자 ID로 저장해줘.
```

확인:
- 민원 등록 응답에 `category`, `confidence`가 채워진다.
- model-service를 끈 상태에서도 등록은 성공하고 `status`가 `FAILED`다.
- 목록에서 분야 필터와 페이징이 동작한다.

**여기까지가 핵심 흐름이다. 이 상태로도 시연이 가능하다.**

## 5단계. 실제 모델 연결

이 PC(CPU)에서 교재 7장 BiLSTM을 재현한다. 교재는 「모두의 한국어 텍스트 분석 with 파이썬」 7.2(`seoul-120-baseline-rnn.ipynb`)이고, 학습 스크립트는 `model-service/training/train_textbook.py`다.

```bash
cd model-service
uv pip install -r requirements-train.txt   # 학습할 때만 필요한 패키지 (서버 실행에는 requirements.txt만 쓴다)
uv run python -m training.train_textbook   # 데이터 내려받기 → 학습 → 평가 → 저장
```

스크립트가 저장하는 것:
- `model-service/models/<모델 버전>/`: 모델 파일(`.keras`), 토크나이저(json), 레이블 순서(번호 ↔ 분야), `max_length` 등 설정, 모델 버전 이름
- `docs/experiments/01-textbook-bilstm/`: 학습·검증 정확도/손실 곡선, 혼동행렬, 수치 (과적합 판단 근거, 보고서·발표에 사용). 실험 기록 문서도 `docs/experiments/`에 쓴다.
- 전처리 코드는 `model-service/preprocess.py` 하나다. 학습과 서빙이 같은 코드를 써야 결과가 맞는다.

그 다음 model-service의 `/predict`를 실제 모델로 바꾼다. 서버 시작 시 모델을 한 번만 불러온다.

확인: `/predict`에 민원 제목과 내용을 보내면 내용에 맞는 분야와 실제 모델 버전(`bilstm-120-v1`, AI Hub 데이터로 바꾼 뒤에는 `bilstm-aihub-v1`)이 나온다. 4단계를 마친 뒤에는 등록한 민원에 이 값이 저장되는지 본다.

과적합 판단: 학습·검증 정확도 차이가 크면(계획서 목표 5%p 이내) AI Hub 「민원 업무 자동화 인공지능 언어 데이터」로 교체한다.
- AI Hub 데이터는 약관상 재배포와 국외 반출이 금지다. 레포, Docker 이미지, 해외 클라우드(Colab 등)에 두지 않고, 이 PC의 레포 밖 폴더에 두고 학습한다.
- 같은 원문을 바꿔 쓴 문장이 많으므로 학습·검증 데이터는 원문 단위로 나눈다. 무작위로 나누면 검증 정확도가 부풀려진다.

결과: 교재 모델의 차이가 22.7%p라 AI Hub 데이터로 다시 학습했다 (`docs/experiments/02-aihub-bilstm.md`, 차이 10.1%p). 2026-12-03부터 `/predict`의 기본 모델은 `bilstm-aihub-v1`이고, 환경변수 `MODEL_DIR`로 교재 모델로 되돌릴 수 있다.

```bash
cd model-service
uv run python -m training.train_aihub --data-dir "<AI Hub 폴더>/01.데이터"   # 레포 밖에 둔 AI Hub zip을 직접 읽는다
```

## 6단계. React 화면 (VS Code)

```text
DEV_GUIDE 6단계. frontend/ 에 Vite + React 프로젝트를 만들고
docs/design/wireframe.png 의 3개 화면(민원 등록, 목록·상세, 대시보드)과 로그인 화면을 만들어줘.
API는 backend(localhost:8080)를 호출하고 JWT는 로그인 후 저장해서 요청 헤더에 붙여줘.
```

개발 서버(5173)가 `/api` 요청을 backend로 넘기므로(`frontend/vite.config.js`의 proxy) CORS 설정은 필요 없다. backend 주소를 바꾸려면 환경변수 `BACKEND_URL`을 준다.

```bash
cd frontend
npm install        # 처음 한 번, package.json이 바뀔 때마다
npm run dev        # http://localhost:5173
```

확인: 화면에서 회원가입 → 로그인 → 민원 등록 → 분류 결과 확인 → 목록 조회가 된다.

## 7단계. 토픽·군집 분석 + 대시보드

- model-service: `/topics`(LDA), `/clusters`(TF-IDF + KMeans, 실루엣 계수) 실제 구현. 명사는 Kiwi 형태소 분석기(`kiwipiepy`)로 뽑는다. 계산은 `model-service/analysis.py`에 있다. 한 번에 2,000건까지 받는다.
- backend analysis 모듈: `POST /api/analysis`가 `PENDING`으로 저장하고 jobId를 바로 반환 → `@Async`로 model-service 호출 → 결과를 `DONE`으로 저장
  - 민원은 complaint 모듈이 공개한 `ComplaintService`로 가져온다 (최근 1,000건의 id·제목·내용).
  - 군집 결과는 민원 id로 바꿔 저장한다. `GET /api/analysis/similar/{complaintId}`가 이것으로 상세의 "유사 민원 N건 보기"를 만든다.
  - `GET /api/analysis/latest?type=`이 가장 최근에 끝난 분석을 돌려준다 (대시보드의 주요 토픽).
  - 상태는 `AnalysisJobTransitions`만 바꾼다 (행을 잠그고 다시 읽은 뒤 바꿔서, 계산 스레드와 요청이 동시에 바꿔도 덮어쓰지 않는다). 2분 넘게 끝나지 않은 작업과 서버를 다시 켤 때 남아 있던 작업은 `FAILED`가 된다.
- `GET /api/dashboard/stats`: 분야별 건수, 분류 완료율, 이번 달 민원 수 (6단계 대시보드 화면을 위해 앞당겨 구현함). 대시보드의 "최다 분야"는 `categoryCounts`의 첫 항목이다.
- frontend: 대시보드에 "분석 실행" 버튼(토픽·군집을 함께 요청하고 끝날 때까지 기다림), 주요 토픽, 유사 민원 묶음. 민원 상세에 "유사 민원 N건 보기".

model-service에 패키지가 늘었으므로(scikit-learn, kiwipiepy와 그 모델 파일 kiwipiepy_model) 먼저 다시 설치한다.

```bash
cd model-service
uv pip install -r requirements.txt
```

시연 민원은 `scripts/seed_demo.py`로 등록한다. 직접 쓴 50건이다 (분야 분류 시연용 20건 + 같은 이슈를 여러 사람이 신고하는 상황 30건). 같은 제목이 이미 있으면 건너뛰므로 여러 번 실행해도 된다.

```bash
# backend·model-service를 띄운 뒤, 레포 폴더에서
python scripts/seed_demo.py --email demo@example.com --password <비밀번호> --name 시연용
```

LDA 설정(작은 사전 분포, 시작값을 바꿔 10번 학습)은 시연 민원으로 비교해 골랐다 (`docs/experiments/03-topic-cluster.md`). 토픽 수 7과 유사 민원 기준(코사인 유사도 0.25)은 비교 수치를 남기지 않고 시연 민원 결과를 보고 정했다. 토픽 7개일 때 반복 이슈(여권, 기초연금, 소상공인 등)가 가장 잘 나뉘었고, 같은 이슈 민원끼리는 유사도가 대부분 0.26 이상이었다 (그보다 낮으면 '서류', '대기' 같은 단어 하나만 겹쳤다).

LDA 설정 비교와 유사 민원 정확도를 다시 재 보려면 (토픽 수 7과 기준 0.25는 그대로 쓴다):

```bash
cd model-service
uv run python training/eval_analysis.py
```

확인: 분석 요청 후 상태가 `PENDING` → `DONE`으로 바뀌고 대시보드에 토픽이 표시된다. API는 `backend/http/analysis.http`로 확인한다.

결과 (2026-12-07, 시연 민원 50건): 분석 요청 → `PENDING` → `RUNNING` → `DONE`이 토픽 2초, 군집 1초 안에 끝난다. 50건 중 다른 민원과 겹치는 단어가 있는 46건이 분석되고, 대시보드에 토픽 7개(여권·발급, 소상공인·지원금, 어린이집·아이 등)와 유사 민원 묶음 9개가 나온다. 민원 상세에서는 같은 이슈의 민원이 유사 민원으로 나온다. 토픽은 비중이 가장 큰 민원이 없는 토픽을 빼므로 데이터에 따라 7개보다 적게 나올 수 있다. 민원 1,000건(60자쯤)이면 토픽·군집을 함께 돌려도 12초쯤 걸린다 (제한 시간 30초, `docs/experiments/03-topic-cluster.md`).

## 8단계. 통합 실행

docker-compose의 backend, model-service, frontend 주석을 풀고 각 Dockerfile을 만든다.

확인: `docker compose up --build` 한 번으로 전체가 뜨고 시연 순서(회원가입 → 로그인 → 민원 등록 → 분류 → 대시보드 → 분석)가 끝까지 된다.

## 9단계. (선택) MSA 전환

`docs/design/MSA_MIGRATION.md` 순서대로 진행한다. 어느 단계에서 멈춰도 동작하는 상태가 유지된다.

---

## 역할 분담 제안

| 단계 | 반준우 | 에즈라 |
| --- | --- | --- |
| 0~1 | 레포·환경 준비 | 함께 |
| 2, 4, 7(backend) | 리뷰 | backend 구현 |
| 3, 5, 7(model) | model-service, 모델 학습 | 리뷰 |
| 6 | React | API 연동 지원 |
| 8~9 | 함께 | 함께 (MSA 전환 주도) |

두 사람이 만나는 지점은 `/predict` 등 model-service API 형식(API_SPEC.md)이다. 형식을 바꿀 때는 먼저 합의한다.
