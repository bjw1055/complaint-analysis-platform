"""가짜 model-service.

실제 모델이 준비되기 전에 backend 개발을 먼저 진행하기 위한 stub이다.
API 형식은 docs/design/API_SPEC.md 의 model-service 부분과 같다.
5단계(/predict)와 7단계(/topics, /clusters)에서 실제 구현으로 하나씩 바꾼다.
"""
from fastapi import FastAPI
from pydantic import BaseModel

app = FastAPI(title="model-service (stub)")


class PredictRequest(BaseModel):
    text: str


class PredictResponse(BaseModel):
    category: str
    confidence: float
    model_version: str


class TopicsRequest(BaseModel):
    texts: list[str]
    n_topics: int = 5


class ClustersRequest(BaseModel):
    texts: list[str]
    k: int = 4


@app.post("/predict", response_model=PredictResponse)
def predict(req: PredictRequest) -> PredictResponse:
    # 입력과 상관없이 고정 결과를 돌려준다.
    return PredictResponse(category="교통", confidence=0.9, model_version="stub")


@app.post("/topics")
def topics(req: TopicsRequest) -> dict:
    return {"topics": [{"topic": i, "keywords": ["예시", "키워드"]} for i in range(req.n_topics)]}


@app.post("/clusters")
def clusters(req: ClustersRequest) -> dict:
    return {"labels": [i % req.k for i in range(len(req.texts))], "silhouette": 0.0}


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}
