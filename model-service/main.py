"""model-service.

- /predict: 5단계에서 학습한 BiLSTM 모델로 민원 분야를 분류한다.
- /topics, /clusters: 아직 고정 결과를 돌려주는 가짜다. 7단계에서 실제 구현으로 바꾼다.
API 형식은 docs/design/API_SPEC.md 의 model-service 부분과 같다.
무상태 서비스다. 모델 파일을 읽기만 하고, 결과 저장은 backend가 한다.
"""
import os
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, HTTPException, Request
from pydantic import BaseModel

from classifier import Classifier, NoWordsError

# 서빙할 모델 폴더. 기본은 AI Hub 데이터로 다시 학습한 모델(실험 02)이다.
# 교재 모델로 되돌리려면 환경변수 MODEL_DIR에 models/bilstm-120-v1 경로를 준다.
MODEL_DIR = Path(os.environ.get("MODEL_DIR", Path(__file__).resolve().parent / "models" / "bilstm-aihub-v1"))


@asynccontextmanager
async def lifespan(app: FastAPI):
    # 모델은 서버가 시작할 때 한 번만 불러온다.
    classifier = Classifier.load(MODEL_DIR)
    # 첫 요청은 모델 컴파일 때문에 느리다. backend가 분류를 호출할 때 거는 타임아웃(3초, 4단계)에
    # 걸리지 않도록 미리 한 번 돌려 둔다.
    classifier.predict(title="서버 시작", content="확인")
    app.state.classifier = classifier
    yield


app = FastAPI(title="model-service", lifespan=lifespan)


class PredictRequest(BaseModel):
    # backend는 민원 제목과 내용을 그대로 보낸다. 모델에 넣을 문서는 classifier가 학습 때와 같은 방법으로 만든다.
    # 둘 다 비었거나 기호·공백뿐이면 classifier가 NoWordsError를 내고, 아래에서 422로 돌려준다.
    title: str
    content: str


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
def predict(req: PredictRequest, request: Request) -> PredictResponse:
    classifier: Classifier = request.app.state.classifier
    try:
        result = classifier.predict(req.title, req.content)
    except NoWordsError as e:
        raise HTTPException(status_code=422, detail=str(e)) from e
    return PredictResponse(
        category=result.category,
        confidence=result.confidence,
        model_version=classifier.model_version,
    )


@app.post("/topics")
def topics(req: TopicsRequest) -> dict:
    # 7단계에서 LDA로 바꾼다. 지금은 고정 결과다.
    return {"topics": [{"topic": i, "keywords": ["예시", "키워드"]} for i in range(req.n_topics)]}


@app.post("/clusters")
def clusters(req: ClustersRequest) -> dict:
    # 7단계에서 TF-IDF + KMeans로 바꾼다. 지금은 고정 결과다.
    return {"labels": [i % req.k for i in range(len(req.texts))], "silhouette": 0.0}


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}
