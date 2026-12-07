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
| analysis | GET | `/api/dashboard/stats` | 분야별 건수, 분류 완료율 | 필요 |

인증: `Authorization: Bearer <JWT>`. 지금은 backend의 Spring Security 필터가 검증한다.

## model-service (FastAPI, 8000, 내부 전용)

| 메서드 | 경로 | 요청 | 응답 |
| --- | --- | --- | --- |
| POST | `/predict` | `{ "title": "...", "content": "..." }` | `{ "category": "행정", "confidence": 0.5047, "model_version": "bilstm-aihub-v1" }` |
| POST | `/topics` | `{ "texts": [...], "n_topics": 5 }` | `{ "topics": [ { "topic": 0, "keywords": ["버스", "배차"] } ] }` |
| POST | `/clusters` | `{ "texts": [...], "k": 4 }` | `{ "labels": [0, 2, 1], "silhouette": 0.31 }` |
| GET | `/health` | – | `{ "status": "ok" }` |

`category` 값은 학습 데이터의 레이블을 따른다. 데이터셋을 바꾸면 목록이 바뀌므로 backend·frontend에서 분야 이름을 하드코딩하지 않는다.

`/predict`는 민원의 제목(`title`)과 내용(`content`)을 받는다. backend는 개인정보를 가린 뒤 저장한 제목과 내용을 그대로 보낸다. 모델에 넣을 문서는 model-service가 학습 때와 같은 방법으로 만든다 (모델 폴더 `config.json`의 `document_separator`. 지금 모델 `bilstm-aihub-v1`은 제목과 내용을 공백 하나로 이어 붙이고, 교재 모델 `bilstm-120-v1`은 공백 없이 이어 붙인다). 그래서 모델을 바꿔도 backend는 고치지 않는다. 제목과 내용에 단어가 하나도 없으면(둘 다 비었거나 기호나 공백뿐인 경우) 422를 돌려준다.

모델은 문서의 앞쪽 일부만 본다. 지금 모델 `bilstm-aihub-v1`은 앞쪽 60단어(제목 포함)로 분류하고, 그 뒤의 내용은 분류에 쓰지 않는다. 자르는 방향은 모델 폴더 `config.json`의 `truncating`이다 (`post`: 앞쪽을 남김. 교재 모델은 500단어까지 보고 `pre`).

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
  "modelVersion": "bilstm-aihub-v1",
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

### POST /api/analysis → GET /api/analysis/{jobId}

```json
// 요청
{ "type": "TOPIC", "params": { "nTopics": 5 } }
// 응답 202
{ "jobId": 7, "status": "PENDING" }

// 조회 결과
{ "jobId": 7, "type": "TOPIC", "status": "DONE",
  "result": { "topics": [ { "topic": 0, "keywords": ["버스", "배차", "정류장"] } ] } }
```

`type`은 `TOPIC`(LDA) 또는 `CLUSTER`(KMeans, `params.k` 사용).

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
| 400 | `INVALID_INPUT` | 입력 검증 실패, 요청 본문이 JSON이 아님, 경로·쿼리 파라미터 형식이나 범위 오류 (예: `/api/complaints/abc`, `size=101`) |
| 400 | `PASSWORD_TOO_LONG` | 비밀번호가 72바이트 초과 |
| 401 | `UNAUTHORIZED` | 토큰 없음 |
| 401 | `INVALID_TOKEN` | 토큰 위조·만료 → 다시 로그인 |
| 401 | `INVALID_CREDENTIALS` | 로그인 실패 |
| 403 | `FORBIDDEN` | 권한 없음 |
| 404 | `USER_NOT_FOUND` | 사용자 없음 |
| 404 | `COMPLAINT_NOT_FOUND` | 민원 없음 |
| 409 | `DUPLICATE_EMAIL` | 이메일 중복 |
| 500 | `INTERNAL_ERROR` | 서버 오류 |

404(없는 경로)·405(지원하지 않는 메서드)처럼 Spring이 직접 내는 에러는 `code`에 HTTP 상태 이름(`NOT_FOUND` 등)이 들어간다.
