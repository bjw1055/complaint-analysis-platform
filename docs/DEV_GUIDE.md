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

결과: 교재 모델의 차이가 22.7%p라 AI Hub 데이터로 다시 학습했다 (`docs/experiments/02-aihub-bilstm.md`, 차이 10.1%p). 2026-12-03부터 `/predict`의 기본 모델은 `bilstm-aihub-v1`이었고, 2026-12-08부터는 AI Hub 18개 분야 전체로 학습한 `bilstm-aihub18-v2`다 (`docs/experiments/05-aihub18-vocab20k.md`). 환경변수 `MODEL_DIR`로 3개 분야 모델이나 교재 모델로 되돌릴 수 있다.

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

전체(mysql, model-service, backend, frontend)를 docker compose로 함께 띄운다. 화면은 http://localhost:3000 이다.

```bash
docker compose up --build -d --wait   # 처음, 그리고 코드를 바꾼 뒤(git pull 포함): 이미지를 만들고 넷 다 준비될 때까지 기다린다
docker compose up -d --wait           # 시연 때: 이미 만든 이미지로 띄운다 (인터넷이 없어도 된다)
docker compose ps -a                  # 상태 보기 (-a가 없으면 꺼진 컨테이너는 안 보인다)
docker compose logs -f backend        # 로그 보기
docker compose down                   # 끄기 (DB 데이터는 남는다)
```

- 화면은 frontend 이미지의 nginx가 내보낸다. nginx가 `/api` 요청을 backend로 넘기므로 브라우저에는 화면과 API가 같은 주소로 보여서 CORS 설정이 필요 없다 (개발 때 vite 프록시와 같은 방식, `frontend/nginx.conf`). index.html은 열 때마다 바뀌었는지 묻게 해서(`Cache-Control: no-cache`) 다시 빌드한 뒤에도 예전 화면이 뜨지 않는다.
- 밖에 여는 포트는 화면(3000)과 DB(3307)뿐이고 둘 다 이 PC에서만 접속된다. backend·model-service는 컨테이너끼리만 통신하므로 로컬 개발 서버(8080·8000·5173)와 포트는 겹치지 않는다. `backend/http/*.http`를 도커의 backend에 보내려면 주소를 `http://localhost:3000`으로 바꾼다.
- 다만 도커의 backend와 로컬 backend(8080)는 같은 DB를 쓰므로 함께 켜지 않는다. backend는 서버가 한 대라고 보고 시작할 때 진행 중인 분석 작업을 모두 `FAILED`로 바꾸므로, 한쪽이 다시 켜지면 다른 쪽이 돌리던 분석이 "서버가 다시 시작되어 분석이 중단되었습니다"로 끝난다. 도커로 띄우기 전에 로컬 backend를 끄고, 다시 로컬로 개발할 때는 `docker compose stop frontend backend model-service`로 DB만 남긴다.
- 뜨는 순서는 mysql·model-service → backend → frontend다. backend는 model-service가 모델을 다 불러올 때까지 기다리지만, model-service가 끝내 뜨지 못해도 backend는 뜬다 (`required: false`). 그동안 등록한 민원은 분류만 `FAILED`가 된다. 이때 `--wait`는 넷 다 떠야 성공으로 보므로, 화면이 떠 있어도 `container ...-model-service-1 exited (1)`을 내고 실패(종료 코드 1)로 끝난다. `docker compose ps -a`와 `docker compose logs model-service`로 원인을 보고, 고친 뒤 같은 명령을 다시 실행하면 model-service만 다시 만든다. backend는 다시 켜지 않아도 그 뒤에 등록하는 민원부터 분류한다. 그동안 `FAILED`가 된 민원은 다시 분류되지 않으므로 시연 민원은 model-service가 뜬 뒤에 넣는다.
- backend가 뜨지 못하면(예: DB를 처음 만든 뒤 `.env`의 `DB_PASSWORD`를 바꿈) `--wait`가 `container ...-backend-1 is unhealthy`로 끝난다. 원인은 `docker compose logs backend`로 본다. backend는 실행 중에 비정상 종료되면 3번까지 다시 띄운다.
- mysql 상태 확인은 TCP(`-h 127.0.0.1`)로 한다. 처음 띄울 때 DB를 만드는 동안 뜨는 임시 서버는 소켓으로만 받아서, 소켓으로 확인하면 준비가 끝나기 전에 healthy가 될 수 있다. 그 대신 DB를 만드는 동안은 확인이 실패하므로 처음 60초의 실패는 세지 않는다 (`start_period`). 이 설정이 바뀌었으므로 8단계 뒤 처음 띄우면 compose가 mysql 컨테이너를 알아서 다시 만든다 (따로 할 일은 없고 DB 데이터도 그대로다).
- 이미지 버전은 확인한 버전으로 고정한다 (JDK·JRE 21.0.13.1, Python 3.11.18, Node 26.13.1, nginx 1.30 계열). mysql은 `mysql:8.0` 그대로 둔다. 이미 만든 DB 데이터보다 낮은 버전으로 고정하면 DB가 뜨지 않을 수 있어서다.
- `--build`는 바뀐 것이 없어도 베이스 이미지(eclipse-temurin, python, node, nginx)를 Docker Hub에 확인하러 가서, 인터넷이 안 되면 캐시가 다 있어도 실패하고 아무것도 뜨지 않는다. 시연 PC에서는 `--build` 없이 띄운다. 인터넷 없이 다시 빌드해야 할 수도 있으면 베이스 이미지를 미리 받아 둔다. `docker pull`은 이미지를 하나씩 받는다 (Git Bash: `for i in eclipse-temurin:21.0.13.1_2-jdk eclipse-temurin:21.0.13.1_2-jre python:3.11.18-slim node:26.13.1-alpine nginx:1.30-alpine; do docker pull $i; done`).
- backend 이미지는 테스트를 돌리지 않고 jar만 만든다 (테스트는 로컬에서 `./gradlew test`). Gradle과 라이브러리는 빌드 캐시에 받아 두므로 소스만 고쳐 다시 빌드하면 새로 받지 않는다.
- model-service 이미지에는 코드와 `models/`(모델 파일)만 들어간다. 학습 데이터는 넣지 않는다.

시연 민원은 화면 주소로 등록한다 (도커로만 띄우면 backend의 8080은 밖에 열리지 않는다). 주소는 `localhost`가 아니라 `127.0.0.1`로 준다. 화면 포트는 127.0.0.1에만 열려 있어서, Windows의 파이썬은 `localhost`를 `::1`로 먼저 연결하려다 요청마다 2초씩 기다린다 (브라우저는 느려지지 않는다).

```bash
python scripts/seed_demo.py --base-url http://127.0.0.1:3000/api --email demo@example.com --password <비밀번호> --name 시연용
```

확인: `docker compose up --build -d --wait` 한 번으로 전체가 뜨고 시연 순서(회원가입 → 로그인 → 민원 등록 → 분류 → 대시보드 → 분석)가 끝까지 된다.

결과 (2026-12-07):

- 처음 빌드는 이 PC에서 5분쯤 걸렸다 (대부분 model-service의 TensorFlow 설치). 이미지가 있으면 빈 DB로 띄우는 데 33초, backend 소스만 고쳐 다시 빌드하는 데 15초 걸린다.
- 화면에서 시연 순서가 끝까지 된다 (`localhost`, `127.0.0.1` 모두). 빈 DB에서는 대시보드에 "아직 분석 결과가 없습니다"가 나오고, 시연 민원 50건을 넣고 분석을 실행하면 토픽 7개와 유사 민원 묶음 9개가 나온다.
- model-service를 일부러 실패시키면 `--wait`는 실패로 끝나지만 backend와 화면은 떠 있고, 민원은 등록되며 분류만 `FAILED`가 된다. model-service가 다시 뜨면 backend를 다시 켜지 않아도 그 뒤에 등록한 민원은 분류된다 (먼저 `FAILED`가 된 민원은 그대로다).
- backend의 DB 비밀번호를 일부러 틀리게 하면 `--wait`가 1분 안에 실패로 끝나고, backend는 3번 다시 시도한 뒤 멈춘다.
- backend를 다시 띄워 컨테이너 주소가 바뀌어도 nginx가 따라간다. backend가 꺼져 있는 동안 `/api`는 5초 안에 오류(502·504)를 돌려준다.
- 이미지 크기는 frontend 102MB, backend 572MB, model-service 2.74GB다.
- 민원 1,000건의 분석 시간 (토픽 + 군집, 시연 민원을 이어 붙여 길이를 바꿨다):

| 민원 평균 길이 | 도커 | 로컬 |
| --- | --- | --- |
| 62자 | 9.1초 + 1.6초 | 10.3초 + 1.7초 |
| 211자 | 17.7초 + 3.9초 | 19.7초 + 5.1초 |
| 410자 | 31.2초 + 8.3초 | 36.6초 + 7.6초 |

긴 민원(평균 400자쯤)이 1,000건 쌓이면 토픽 분석이 제한 시간(30초)을 넘어 `FAILED`가 될 수 있다. 시연 민원 50건은 2초 안에 끝나므로 시연에는 영향이 없다. 실제로 그렇게 되면 `backend/src/main/resources/application.yml`의 `analysis.timeout`(최대 90초)을 늘리거나 `analysis.max-complaints`를 줄이고 `--build`로 다시 띄운다 (application.yml은 backend 이미지의 jar 안에 들어간다). 도커에서만 바꾸려면 `docker-compose.yml`의 backend `environment:`에 `ANALYSIS_TIMEOUT: 60s`를 넣고 `docker compose up -d --wait`로 다시 띄운다 (`docker compose restart`로는 바뀐 설정이 적용되지 않는다). `.env`에 적으면 backend에 전달되지 않는다.

### 외부 공개 (Cloudflare Tunnel + Access)

https://minlens.junwoo.shop 으로 밖에서 접속하게 한다.
- 요청은 브라우저 → Cloudflare(HTTPS, Access 이메일 확인) → 이 PC의 cloudflared 컨테이너 → frontend(nginx) 순서로 지나간다.
- cloudflared는 이 PC에서 Cloudflare로 나가는 연결만 쓴다. 그래서 공유기 설정이나 포트 개방이 필요 없고, 집 IP도 드러나지 않는다.
- 접속은 Cloudflare Access로 허용한 이메일만 할 수 있다. 앱의 회원가입·로그인은 그 안에서 그대로 쓴다.

처음 한 번 Cloudflare 대시보드에서 설정한다 (메뉴 이름은 바뀔 수 있다).

1. 도메인 junwoo.shop을 Cloudflare(Free)에 추가한다. 가비아의 네임서버를 Cloudflare가 알려 준 두 개로 바꾸고 DNSSEC는 끈다. 도메인 상태가 Active가 될 때까지 최대 24시간 걸린다.
2. **Access를 터널보다 먼저 만든다.** 그래야 사이트가 아무에게나 열리는 순간이 없다.
   - Zero Trust → Access → Applications → Add an application → Self-hosted를 고르고, 도메인은 `minlens.junwoo.shop`으로 한다.
   - 정책은 Allow로 하고, Include에 Emails로 허용할 이메일을 넣는다.
   - 로그인 방법은 One-time PIN(이메일로 받은 코드)만 쓴다.
     - 먼저 Zero Trust → Integrations → Identity providers에 One-time PIN이 있는지 확인하고, 없으면 추가한다.
     - 새 계정에는 "Cloudflare" 로그인 방법만 자동으로 생길 수 있다. 이 방법은 Cloudflare 계정 구성원만 통과하므로, 다른 사람은 "Cloudflare sign-in is restricted to members of the account"가 뜨며 막힌다.
     - 앱의 Authentication에서 "Accept all available identity providers"를 끄고 One-time PIN만 고른 뒤, Instant Auth를 켠다.
3. 터널을 만든다.
   - Networks → Tunnels → Create a tunnel → Cloudflared를 고르고, 이름은 `minlens`, 환경은 Docker로 한다.
   - 화면의 명령에서 `--token` 뒤의 값을 `.env`의 `CLOUDFLARE_TUNNEL_TOKEN`에 넣는다. 토큰은 레포나 채팅에 올리지 않는다. 새어 나가면 대시보드에서 바꾼다.
   - Routes → Published application으로 subdomain `minlens`, domain `junwoo.shop`, Service URL `http://frontend:80`을 넣는다(`https`나 `localhost`가 아니다). DNS 레코드는 자동으로 생긴다.

```bash
docker compose -f docker-compose.yml -f docker-compose.public.yml up --build -d --wait   # 공개 (전체 + cloudflared)
docker compose -f docker-compose.yml -f docker-compose.public.yml stop cloudflared       # 밖에서 못 들어오게만 막기
docker compose -f docker-compose.yml -f docker-compose.public.yml down                   # 전체 끄기 (DB 데이터는 남는다)
```

- `docker-compose.public.yml`은 모든 서비스에 `restart: unless-stopped`와 로그 크기 제한(컨테이너마다 10MB × 3개)을 더한다. 재부팅이나 Docker Desktop 재시작 뒤에도 다시 뜨고, `stop`으로 끈 것은 그대로 둔다.
- 사이트는 이 PC가 켜져 있을 때만 열린다.
  - Windows 절전은 끈다.
  - Docker Desktop은 설정에서 "Start Docker Desktop when you sign in"을 켠다.
  - 재부팅하면 Windows에 로그인해야 Docker가 뜬다.
- 확인 방법:
  - 휴대폰 데이터망에서 https://minlens.junwoo.shop 을 열면 Cloudflare 이메일 확인 화면이 나와야 한다.
  - 허용한 이메일은 코드를 입력하면 로그인 화면이 나온다.
  - 허용하지 않은 이메일은 들어가지 못한다.
- 허용 이메일을 더하거나 빼는 일은 Access 정책에서 한다. 코드는 바꾸지 않는다.
  - 한 번 들어온 사람은 세션 시간(24시간) 동안 다시 묻지 않는다. 목록에서 뺀 사람을 바로 막으려면 Zero Trust의 Users에서 그 사람의 세션을 끊는다.
  - Access의 이메일은 사이트에 들어오는 문이다. 앱 계정(예: 시연용 `demo@example.com`)은 그 뒤 MinLens 로그인 화면에서 따로 쓴다.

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
