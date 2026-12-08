# API 명세

현재 단계(모듈러 모놀리스)에서는 frontend가 backend(8080)를 직접 호출한다. model-service는 backend만 호출하며 외부에 노출하지 않는다. MSA 전환 후에는 같은 경로를 API Gateway가 받는다 (경로는 바뀌지 않는다).

## backend (Spring Boot, 8080)

| 모듈 | 메서드 | 경로 | 설명 | 인증 |
| --- | --- | --- | --- | --- |
| user | POST | `/api/auth/signup` | 회원가입 | 불필요 |
| user | POST | `/api/auth/login` | 로그인, JWT 발급 | 불필요 |
| user | GET | `/api/users/me` | 내 정보 조회 | 필요 |
| complaint | POST | `/api/complaints` | 민원 등록 → 분류 호출 → 결과 저장 | 필요 |
| complaint | GET | `/api/complaints` | 목록 (분야 필터, 검색어, 페이징) | 필요 |
| complaint | GET | `/api/complaints/categories` | 지금까지 분류된 분야 목록 (분야 필터용) | 필요 |
| complaint | GET | `/api/complaints/{id}` | 상세 + 분류 결과 | 필요 |
| analysis | POST | `/api/analysis` | 토픽·군집 분석 요청, jobId 즉시 반환 | 필요 |
| analysis | GET | `/api/analysis/{jobId}` | 분석 상태·결과 조회 | 필요 |
| analysis | GET | `/api/analysis/latest?type=` | 가장 최근에 끝난 분석 (대시보드의 주요 토픽·유사 민원 묶음) | 필요 |
| analysis | GET | `/api/analysis/similar/{complaintId}` | 유사 민원 (민원 상세의 "유사 민원 N건") | 필요 |
| analysis | GET | `/api/dashboard/stats` | 분야별 건수, 분류 완료율 | 필요 |

인증: `Authorization: Bearer <JWT>`. 지금은 backend의 Spring Security 필터가 검증한다.

## model-service (FastAPI, 8000, 내부 전용)

| 메서드 | 경로 | 요청 | 응답 |
| --- | --- | --- | --- |
| POST | `/predict` | `{ "title": "...", "content": "..." }` | `{ "category": "행정", "confidence": 0.5047, "model_version": "bilstm-aihub18-v2" }` |
| POST | `/topics` | `{ "documents": [ { "title": "...", "content": "..." } ], "n_topics": 7 }` | `{ "topics": [ { "topic": 2, "keywords": ["여권", "발급"], "count": 8 } ], "documents": 46 }` |
| POST | `/clusters` | `{ "documents": [ { "title": "...", "content": "..." } ], "k": null }` | `{ "k": 9, "silhouette": 0.3404, "documents": 46, "labels": [0, -1, 5], "clusters": [ { "cluster": 0, "keywords": ["여권", "재발급"], "count": 8 } ], "neighbors": [ [ { "index": 24, "similarity": 0.6238 } ], [], [] ] }` |
| GET | `/health` | – | `{ "status": "ok" }` |

`category` 값은 학습 데이터의 레이블을 따른다. 데이터셋을 바꾸면 목록이 바뀌므로 backend·frontend에서 분야 이름을 하드코딩하지 않는다.

`/predict`는 민원의 제목(`title`)과 내용(`content`)을 받는다. backend는 개인정보를 가린 뒤 저장한 제목과 내용을 그대로 보낸다. 모델에 넣을 문서는 model-service가 학습 때와 같은 방법으로 만든다 (모델 폴더 `config.json`의 `document_separator`. AI Hub 모델(`bilstm-aihub-v1`, 지금 모델 `bilstm-aihub18-v2`)은 제목과 내용을 공백 하나로 이어 붙이고, 교재 모델 `bilstm-120-v1`은 공백 없이 이어 붙인다). 그래서 모델을 바꿔도 backend는 고치지 않는다. 제목과 내용에 단어가 하나도 없으면(둘 다 비었거나 기호나 공백뿐인 경우) 422를 돌려준다.

모델은 문서의 앞쪽 일부만 본다. 지금 모델 `bilstm-aihub18-v2`는 앞쪽 60단어(제목 포함)로 분류하고, 그 뒤의 내용은 분류에 쓰지 않는다. 자르는 방향은 모델 폴더 `config.json`의 `truncating`이다 (`post`: 앞쪽을 남김. 교재 모델은 500단어까지 보고 `pre`).

`/topics`(LDA)와 `/clusters`(TF-IDF + KMeans)는 민원 목록(`documents`, 1~2,000건)을 받는다. 계산은 `model-service/analysis.py`에 있다.

- 민원마다 제목과 내용을 줄바꿈으로 잇고, 보이지 않는 글자(폭 없는 공백, 방향 표시 문자, 한글 채움 문자)를 지우고 한글을 완성형(NFC)으로 맞춘 뒤, Kiwi 형태소 분석기로 명사만 뽑는다. 붙여 쓴 명사는 원문대로 한 단어로 합친다(예: 주민등록등본). 흔한 말(문의, 신청 등)은 빼고, 한 민원에만 나온 단어도 뺀다. 그래서 다른 민원과 겹치는 단어가 하나도 없는 민원은 분석에서 빠진다.
- 결과는 입력 순서를 따른다 (`labels`, `neighbors`의 n번째 = n번째 민원, `index` = 입력 순서 번호). model-service는 민원 id를 모르므로, backend가 순서 번호를 민원 id로 바꿔 저장한다.
- `/topics`: `n_topics`는 2~10. `keywords`는 토픽에서 비중이 큰 단어 최대 5개(그 토픽에 배정된 단어만 넣으므로 민원이 적으면 5개보다 적을 수 있다), `count`는 그 토픽의 비중이 가장 큰 민원 수다. 민원이 많은 토픽부터 주고, `count`가 0인 토픽은 빼므로 `n_topics`개보다 적을 수 있다. `documents`는 남은 단어가 있어 분석에 쓰인 민원 수이고, 이것이 `n_topics`보다 적으면 422다. 시작값을 바꿔 여러 번(`documents`가 200건 이하면 10번, 1,000건 이하면 3번, 그보다 많으면 1번) 학습하고 가장 잘 맞는 결과를 쓴다 (`docs/experiments/03-topic-cluster.md`).
- `/clusters`: `k`는 2~10이고, `null`이거나 없으면 2~10 중 실루엣 점수가 가장 높은 값을 고른다. `k`를 주면 분석할 민원 수보다 작고, 단어 구성이 서로 다른 민원 수보다 크지 않아야 한다 (아니면 422). 자동으로 고를 때도 이 범위 안에서 고른다. `labels`는 민원별 군집 번호이고, 남은 단어가 없는 민원은 `-1`이다. `clusters`의 `keywords`는 군집 안에서 TF-IDF 평균이 큰 단어이고, 그 군집 민원에 나온 단어만 넣으므로 5개보다 적을 수 있다. `neighbors`는 민원별로 같은 군집에서 가장 비슷한 민원(TF-IDF 코사인 유사도 0.25 이상, 최대 5건, 비슷한 순)이다.
- 같은 입력이면 늘 같은 결과다 (난수 시드 고정).
- 분석할 단어나 민원이 부족하면 422이고, `detail`에 이유를 한국어로 준다 (예: "다른 민원과 겹치는 명사가 있는 민원이 2건이라 토픽 7개를 뽑을 수 없습니다.", "단어 구성이 서로 다른 민원이 3건이라 군집 4개로 나눌 수 없습니다."). 이유에는 민원 내용을 넣지 않는다. backend는 이 문장을 작업의 실패 이유로 저장한다.

## 요청·응답 예시

### POST /api/auth/signup

```json
// 요청
{ "email": "user@example.com", "password": "password1234", "name": "홍길동" }

// 응답 201
{ "id": 1, "email": "user@example.com", "name": "홍길동", "role": "USER", "createdAt": "2026-12-01T09:12:00" }
```

- 이메일은 소문자로 바꿔서 저장한다. 비밀번호는 8~64자(72바이트 이하), 이름은 1~50자.
- 이미 가입된 이메일이면 409 `DUPLICATE_EMAIL`, 입력값이 틀리면 400 `INVALID_INPUT`.

### POST /api/auth/login

```json
// 요청
{ "email": "user@example.com", "password": "password1234" }

// 응답 200
{ "accessToken": "eyJ...", "tokenType": "Bearer", "expiresIn": 3600 }
```

- 이메일이 없거나 비밀번호가 틀리면 둘 다 401 `INVALID_CREDENTIALS`다 (어느 쪽인지 알려주지 않는다).
- 토큰: HS256, 클레임 `sub` = user_id, `role` = `USER`/`ADMIN`, 유효 기간 1시간(`expiresIn`, 초). 재발급(refresh)은 없으므로 만료되면 다시 로그인한다.
- 이후 요청에는 `Authorization: Bearer <accessToken>` 헤더를 붙인다.

### GET /api/users/me

```json
// 응답 200
{ "id": 1, "email": "user@example.com", "name": "홍길동", "role": "USER", "createdAt": "2026-12-01T09:12:00" }
```

### POST /api/complaints

```json
// 요청
{ "title": "주민등록등본 발급 방법", "content": "주민센터에 가지 않고 인터넷으로 주민등록등본을 발급받을 수 있나요" }

// 응답 201
{
  "id": 42,
  "title": "주민등록등본 발급 방법",
  "content": "주민센터에 가지 않고 인터넷으로 주민등록등본을 발급받을 수 있나요",
  "status": "CLASSIFIED",
  "category": "행정",
  "confidence": 0.5047,
  "modelVersion": "bilstm-aihub18-v2",
  "createdAt": "2026-12-03T09:12:00"
}
```

- 제목은 1~200자, 내용은 1~5,000자다. 앞뒤 공백은 지우고 저장한다.
- 전화번호와 주민등록번호(외국인등록번호 포함)는 저장하기 전에 숫자를 `*`로 가린다. 응답의 제목과 내용도 가린 뒤의 값이다.
  - 예: `010-1234-5678` → `010-****-****`, `02-123-4567` → `02-***-****`, `900101-1234567` → `900101-*******`
  - 하이픈 없이 붙여 쓰거나 공백·점으로 띄운 번호도 가린다. 날짜, 금액, `1588-1234` 같은 번호는 그대로 둔다.
- 분류 호출(model-service `/predict`, 제한 시간 3초)이 실패해도 등록은 201로 성공한다. 이때 `status`는 `FAILED`이고 `category`, `confidence`, `modelVersion`은 `null`이다.
- 분류 결과를 저장하다 DB 오류가 나면 `status`가 `RECEIVED`(접수)로 남을 수 있다.

### GET /api/complaints

```json
// 요청: GET /api/complaints?category=행정&keyword=등본&page=0&size=20

// 응답 200
{
  "content": [
    { "id": 42, "title": "주민등록등본 발급 방법", "status": "CLASSIFIED", "category": "행정",
      "confidence": 0.5047, "createdAt": "2026-12-03T09:12:00" }
  ],
  "page": 0,
  "size": 20,
  "totalElements": 1,
  "totalPages": 1
}
```

- 로그인한 사용자는 모두 전체 민원을 본다 (작성자를 구분하지 않는다).
- 최신순이다. 등록 시각이 같으면 나중에 등록한 것(id가 큰 것)이 먼저다.
- `category`: 분야 이름이 같은 민원만 찾는다.
- `keyword`: 제목이나 내용에 들어 있는 민원을 찾는다. 최대 100자이고, `%`, `_`도 글자 그대로 찾는다.
- 값이 비어 있는 조건은 쓰지 않는다. 예를 들어 `category=`는 전체다.
- `page`는 0부터 센다(0~10000). `size`는 1~100이고 기본값은 20이다. 범위를 벗어나면 400 `INVALID_INPUT`이다.
- 목록에는 내용(`content`)이 없다. 내용은 상세에서 본다.

### GET /api/complaints/categories

```json
// 응답 200
["경제", "복지", "행정"]
```

지금까지 분류된 민원의 분야 이름을 가나다순으로 돌려준다. 분야 이름은 모델(학습 데이터)에 따라 바뀌므로, frontend는 분야 필터를 이 목록으로 만든다.

### GET /api/complaints/{id}

응답은 `POST /api/complaints`의 응답과 같은 형식이다. 없는 민원이면 404 `COMPLAINT_NOT_FOUND`다.

### GET /api/dashboard/stats

```json
// 응답 200
{
  "totalCount": 23,
  "thisMonthCount": 23,
  "classifiedCount": 22,
  "classificationRate": 0.9565,
  "categoryCounts": [ { "category": "행정", "count": 16 }, { "category": "경제", "count": 6 } ]
}
```

- `thisMonthCount`: 이번 달 1일 0시(서버 시간 기준)부터 등록된 민원 수
- `classificationRate`: 분류 완료(`CLASSIFIED`) 비율, 0~1. 민원이 없으면 0이다.
- `categoryCounts`: 분야별 민원 수. 많은 순서이고, 분류되지 않은 민원은 빠진다. 대시보드의 "최다 분야"는 첫 항목이다.

### POST /api/analysis

```json
// 요청 (params는 생략할 수 있다)
{ "type": "TOPIC", "params": { "nTopics": 7 } }
{ "type": "CLUSTER" }

// 응답 202
{ "jobId": 11, "status": "PENDING" }
```

- `type`: `TOPIC`(LDA 토픽) 또는 `CLUSTER`(TF-IDF + KMeans 군집). 없거나 다른 값이면 400 `INVALID_INPUT`이다.
- `params.nTopics`: 토픽 수, 2~10. 생략하면 7이다. `CLUSTER`에서는 쓰지 않지만, 값을 주면 범위는 검사한다 (예: `CLUSTER`에 `nTopics` 1 → 400).
- `params.k`: 군집 수, 2~10. 생략하면 model-service가 실루엣 점수로 고른다. `TOPIC`에서는 쓰지 않지만, 값을 주면 범위는 검사한다.
- 작업을 `PENDING`으로 저장하고 바로 202를 돌려준다. 계산은 따로 돌고(`@Async`) 상태가 `PENDING` → `RUNNING` → `DONE` 또는 `FAILED`로 바뀐다. 결과는 `GET /api/analysis/{jobId}`로 본다.
- 최근 등록된 민원 최대 1,000건을 분석한다 (작성자·분류 상태와 상관없이. `application.yml`의 `analysis.max-complaints`로 1~2,000건 사이에서 바꿀 수 있다).
- 같은 종류의 분석이 이미 진행 중(`PENDING`·`RUNNING`)이면 새로 만들지 않고 그 작업의 jobId와 지금 상태를 돌려준다. 버튼을 여러 번 눌러도 한 번만 돈다. 단, 만든 지 2분이 넘도록 끝나지 않은 작업은 멈춘 것으로 보고 `FAILED`("시간 안에 끝나지 않아 중단했습니다. 다시 요청해 주세요.")로 바꾼 뒤 새로 만든다. 그 작업의 결과가 나중에 오더라도 버린다.
- model-service 호출의 제한 시간은 30초(연결 1초)다 (`analysis.timeout`, 2분보다 넉넉히 짧은 90초까지만 받는다). 넘기거나 model-service가 꺼져 있으면 작업이 `FAILED`가 된다.
- 계산은 서버 안에서 돌기 때문에, 서버가 다시 시작되면 요청을 받기 전에 지난 실행에서 끝나지 못한 작업(`PENDING`·`RUNNING`)을 만든 시각과 상관없이 모두 `FAILED`("서버가 다시 시작되어 분석이 중단되었습니다. 다시 요청해 주세요.")로 바꾼다. 서버를 끌 때 돌던 작업도 다음에 켤 때 이렇게 바뀐다. 서버가 한 대라서 맞는 규칙이고, 서버를 여러 대 띄우면(MSA 전환 등) 다시 정한다.

### GET /api/analysis/{jobId}

```json
// 응답 200: 진행 중
{ "jobId": 11, "type": "TOPIC", "status": "PENDING", "params": { "nTopics": 7 },
  "result": null, "message": null, "createdAt": "2026-12-07T04:47:24", "finishedAt": null }

// 응답 200: TOPIC 완료 (topics는 7개 중 2개만 적음)
{
  "jobId": 11, "type": "TOPIC", "status": "DONE", "params": { "nTopics": 7 },
  "result": {
    "complaintCount": 50,
    "documents": 46,
    "topics": [
      { "topic": 2, "keywords": ["여권", "발급", "긴급", "민원실", "일자리"], "count": 8 },
      { "topic": 3, "keywords": ["소상공인", "지원금", "대출", "정책자금", "매출"], "count": 8 }
    ]
  },
  "message": null, "createdAt": "2026-12-07T04:47:24", "finishedAt": "2026-12-07T04:47:26"
}

// 응답 200: CLUSTER 완료 (clusters, assignments는 일부만 적음)
{
  "jobId": 12, "type": "CLUSTER", "status": "DONE", "params": {},
  "result": {
    "complaintCount": 50,
    "documents": 46,
    "k": 9,
    "silhouette": 0.3404,
    "clusters": [ { "cluster": 0, "keywords": ["여권", "재발급", "사진", "발급", "대기"], "count": 8 } ],
    "assignments": [
      { "complaintId": 28, "cluster": 0,
        "similar": [ { "complaintId": 49, "similarity": 0.6238 }, { "complaintId": 52, "similarity": 0.5646 } ] }
    ]
  },
  "message": null, "createdAt": "2026-12-07T04:47:26", "finishedAt": "2026-12-07T04:47:26"
}

// 응답 200: 실패
{ "jobId": 13, "type": "CLUSTER", "status": "FAILED", "params": {}, "result": null,
  "message": "분석 서버(model-service)에 연결하지 못했습니다.",
  "createdAt": "2026-12-07T05:00:00", "finishedAt": "2026-12-07T05:00:01" }
```

- `params`: 저장한 분석 조건. `TOPIC`은 `{"nTopics": n}`, `CLUSTER`는 `k`를 주었을 때만 `{"k": n}`이고 아니면 `{}`다.
- `result`: `DONE`일 때만 있다. 그 밖에는 `null`이다.
  - 공통: `complaintCount`는 분석에 보낸 민원 수, `documents`는 그중 다른 민원과 겹치는 단어가 있어 실제로 분석된 민원 수다. 대시보드는 "민원 {complaintCount}건 중 {documents}건을 분석"으로 보여 준다.
  - `TOPIC`: `topics`는 민원이 많은 토픽부터다. `keywords`는 비중이 큰 단어 최대 5개(그 토픽에 배정된 단어만)다. `count`는 그 토픽의 비중이 가장 큰 민원 수이고(모두 더하면 `documents`), `topic` 번호에는 순서의 뜻이 없다. `count`가 0인 토픽은 빼므로 `nTopics`개보다 적을 수 있다.
  - `CLUSTER`: `k`는 군집 수(요청에 없으면 자동으로 고른 값), `silhouette`은 실루엣 계수(-1~1, 클수록 잘 나뉨)다. `clusters`는 민원이 많은 군집부터이고(`count`를 모두 더하면 `documents`), `keywords`는 군집 안에서 TF-IDF 평균이 큰 단어(그 군집 민원에 나온 단어만, 최대 5개)다. `assignments`는 분석한 민원마다 군집 번호(남은 단어가 없으면 `-1`)와 같은 군집의 비슷한 민원(최대 5건, 유사도 0.25 이상, 비슷한 순)이다.
  - `result`는 DB의 JSON 컬럼에 저장한 그대로 내보내므로 키 순서가 예시와 다를 수 있다.
- `message`: `FAILED`일 때만 있는 실패 이유다. 화면에 그대로 보여 준다. 예: "분석할 민원이 없습니다.", "분석 서버(model-service)가 제한 시간 안에 응답하지 않았습니다.", "분석 서버(model-service)와의 연결이 도중에 끊겼습니다.", "다른 민원과 겹치는 명사가 있는 민원이 2건이라 토픽 7개를 뽑을 수 없습니다.", "서버가 다시 시작되어 분석이 중단되었습니다. 다시 요청해 주세요."
- 없는 작업이면 404 `ANALYSIS_NOT_FOUND`다.
- 화면은 상태가 `DONE` 또는 `FAILED`가 될 때까지 1초마다 이 API를 다시 부른다.

### GET /api/analysis/latest?type=TOPIC

응답은 `GET /api/analysis/{jobId}`와 같은 형식이다. 그 종류에서 가장 최근에 끝난(`DONE`) 작업을 돌려주고, 진행 중이거나 실패한 작업은 건너뛴다. 대시보드는 `TOPIC`으로 주요 토픽을, `CLUSTER`로 유사 민원 묶음을 그린다.

- 끝난 분석이 아직 없으면 404 `ANALYSIS_NOT_FOUND`다 (화면은 "아직 분석 결과가 없습니다"를 보여 준다).
- `type`이 없거나 비었으면 400 `INVALID_INPUT`(`fieldErrors`: `type` "필수 값입니다."), `TOPIC`·`CLUSTER`가 아니면 400 `INVALID_INPUT`(`type` "형식이 올바르지 않습니다.")이다.

### GET /api/analysis/similar/{complaintId}

```json
// 응답 200 (similar는 5건 중 2건만 적음)
{
  "complaintId": 28,
  "jobId": 12,
  "analyzedAt": "2026-12-07T04:47:26",
  "analyzed": true,
  "notAnalyzedReason": null,
  "cluster": 0,
  "keywords": ["여권", "재발급", "사진", "발급", "대기"],
  "similar": [
    { "id": 49, "title": "여권 재발급 온라인 신청", "category": "행정", "status": "CLASSIFIED", "similarity": 0.6238 },
    { "id": 52, "title": "여권 사진 규정", "category": null, "status": "FAILED", "similarity": 0.5646 }
  ]
}
```

- 가장 최근에 끝난 `CLUSTER` 분석에서 이 민원과 같은 군집의 비슷한 민원을 돌려준다 (`assignments`의 `similar`에 제목, 분야, 분류 상태를 붙인 것). `analyzedAt`은 그 분석이 끝난 시각, `keywords`는 그 군집의 키워드다.
- `similarity`는 TF-IDF 코사인 유사도(0~1)다. `category`는 분류 전이거나 분류에 실패한 민원이면 `null`이고, `status`(`RECEIVED`, `CLASSIFIED`, `FAILED`)로 둘을 구분한다. 화면은 분야가 없으면 목록과 같은 상태 이름(접수, 분류실패)을 보여 준다.
- 그 분석에 들어 있지 않은 민원이면 `analyzed`가 `false`이고 `cluster`는 `null`, `keywords`와 `similar`는 빈 목록이다. `notAnalyzedReason`은 그 이유다.
  - `REGISTERED_AFTER`: 그 분석 뒤에 등록된 민원
  - `OUT_OF_RANGE`: 분석은 최근 민원 `analysis.max-complaints`건(기본 1,000건)만 쓰는데, 그보다 오래된 민원
  - 분석한 민원 중 가장 작은 id보다 작으면 `OUT_OF_RANGE`, 아니면 `REGISTERED_AFTER`다. `analyzed`가 `true`이면 `null`이다.
- 분석에는 들어 있었지만 다른 민원과 겹치는 단어가 없어 군집에 들지 못한 민원은 `analyzed`가 `true`이고 `cluster`는 `null`, `keywords`와 `similar`는 빈 목록이다.
- 없는 민원이면 404 `COMPLAINT_NOT_FOUND`, 끝난 군집 분석이 아직 없으면 404 `ANALYSIS_NOT_FOUND`다.

## 에러 응답 (backend 공통)

모든 에러는 같은 형식이다. frontend는 `code`로 분기하고 `message`는 그대로 보여준다.

```json
// 예: 409
{ "code": "DUPLICATE_EMAIL", "message": "이미 가입된 이메일입니다." }

// 400 입력 검증 실패에는 fieldErrors가 붙는다
{
  "code": "INVALID_INPUT",
  "message": "입력값이 올바르지 않습니다.",
  "fieldErrors": [ { "field": "email", "message": "이메일 형식이 올바르지 않습니다." } ]
}
```

| 상태 | code | 상황 |
| --- | --- | --- |
| 400 | `INVALID_INPUT` | 입력 검증 실패, 요청 본문이 JSON이 아님, 필수 쿼리 파라미터가 없거나 빔, 경로·쿼리 파라미터 형식이나 범위 오류 (예: `/api/complaints/abc`, `size=101`, `/api/analysis/latest`) |
| 400 | `PASSWORD_TOO_LONG` | 비밀번호가 72바이트 초과 |
| 401 | `UNAUTHORIZED` | 토큰 없음 |
| 401 | `INVALID_TOKEN` | 토큰 위조·만료 → 다시 로그인 |
| 401 | `INVALID_CREDENTIALS` | 로그인 실패 |
| 403 | `FORBIDDEN` | 권한 없음 |
| 404 | `USER_NOT_FOUND` | 사용자 없음 |
| 404 | `COMPLAINT_NOT_FOUND` | 민원 없음 |
| 404 | `ANALYSIS_NOT_FOUND` | 분석 작업 없음, 또는 끝난 분석 결과가 아직 없음 |
| 409 | `DUPLICATE_EMAIL` | 이메일 중복 |
| 500 | `INTERNAL_ERROR` | 서버 오류 |

404(없는 경로)·405(지원하지 않는 메서드)처럼 Spring이 직접 내는 에러는 `code`에 HTTP 상태 이름(`NOT_FOUND` 등)이 들어간다.
