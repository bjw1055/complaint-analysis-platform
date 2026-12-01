# API 명세

현재 단계(모듈러 모놀리스)에서는 frontend가 backend(8080)를 직접 호출한다. model-service는 backend만 호출하며 외부에 노출하지 않는다. MSA 전환 후에는 같은 경로를 API Gateway가 받는다 (경로는 바뀌지 않는다).

## backend (Spring Boot, 8080)

| 모듈 | 메서드 | 경로 | 설명 | 인증 |
| --- | --- | --- | --- | --- |
| user | POST | `/api/auth/signup` | 회원가입 | 불필요 |
| user | POST | `/api/auth/login` | 로그인, JWT 발급 | 불필요 |
| user | GET | `/api/users/me` | 내 정보 조회 | 필요 |
| complaint | POST | `/api/complaints` | 민원 등록 → 분류 호출 → 결과 저장 | 필요 |
| complaint | GET | `/api/complaints` | 목록 (분야 필터, 페이징) | 필요 |
| complaint | GET | `/api/complaints/{id}` | 상세 + 분류 결과 | 필요 |
| analysis | POST | `/api/analysis` | 토픽·군집 분석 요청, jobId 즉시 반환 | 필요 |
| analysis | GET | `/api/analysis/{jobId}` | 분석 상태·결과 조회 | 필요 |
| analysis | GET | `/api/dashboard/stats` | 분야별 건수, 분류 완료율 | 필요 |

인증: `Authorization: Bearer <JWT>`. 지금은 backend의 Spring Security 필터가 검증한다.

## model-service (FastAPI, 8000, 내부 전용)

| 메서드 | 경로 | 요청 | 응답 |
| --- | --- | --- | --- |
| POST | `/predict` | `{ "text": "..." }` | `{ "category": "교통", "confidence": 0.92, "model_version": "bilstm-v1" }` |
| POST | `/topics` | `{ "texts": [...], "n_topics": 5 }` | `{ "topics": [ { "topic": 0, "keywords": ["버스", "배차"] } ] }` |
| POST | `/clusters` | `{ "texts": [...], "k": 4 }` | `{ "labels": [0, 2, 1], "silhouette": 0.31 }` |
| GET | `/health` | – | `{ "status": "ok" }` |

`category` 값은 학습 데이터의 레이블을 따른다. 데이터셋을 바꾸면 목록이 바뀌므로 backend·frontend에서 분야 이름을 하드코딩하지 않는다.

## 요청·응답 예시

### POST /api/complaints

```json
// 요청
{ "title": "버스 배차 간격 문의", "content": "출근 시간에 배차 간격이 너무 깁니다." }

// 응답 201
{
  "id": 42,
  "status": "CLASSIFIED",
  "category": "교통",
  "confidence": 0.9213,
  "modelVersion": "bilstm-v1",
  "createdAt": "2026-11-30T09:12:00"
}
```

분류 호출이 실패하면 `status`는 `FAILED`, `category`와 `confidence`는 `null`이다.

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
