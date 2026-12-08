"""model-service.

- /predict: 5단계에서 학습한 BiLSTM 모델로 민원 분야를 분류한다.
- /topics, /clusters: 7단계 토픽(LDA)·군집(TF-IDF + KMeans) 분석. 계산은 analysis.py에 있다.
API 형식은 docs/design/API_SPEC.md 의 model-service 부분과 같다.
무상태 서비스다. 모델 파일을 읽기만 하고, 결과 저장은 backend가 한다.
"""
import os
from contextlib import asynccontextmanager
from pathlib import Path

from fastapi import FastAPI, HTTPException, Request
from pydantic import BaseModel, Field

import analysis
from classifier import Classifier, NoWordsError

# 서빙할 모델 폴더. 기본은 AI Hub 18개 분야 전체로 학습한 모델(실험 05)이다.
# 3개 분야 모델로 되돌리려면 환경변수 MODEL_DIR에 models/bilstm-aihub-v1 경로를 준다 (교재 모델은 models/bilstm-120-v1).
MODEL_DIR = Path(os.environ.get("MODEL_DIR", Path(__file__).resolve().parent / "models" / "bilstm-aihub18-v2"))


@asynccontextmanager
async def lifespan(app: FastAPI):
    # 모델은 서버가 시작할 때 한 번만 불러온다.
    classifier = Classifier.load(MODEL_DIR)
    # 첫 요청은 모델 컴파일 때문에 느리다. backend가 분류를 호출할 때 거는 타임아웃(3초, 4단계)에
    # 걸리지 않도록 미리 한 번 돌려 둔다.
    classifier.predict(title="서버 시작", content="확인")
    # 분석에 쓰는 형태소 분석기(Kiwi)도 처음 읽을 때 2초쯤 걸리므로 미리 읽어 둔다.
    analysis.nouns("서버 시작 확인")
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


# 분석 한 번에 받는 민원 수 상한. backend의 분석 제한 시간(30초) 안에 끝나는 크기로 정했다 (시간은 analysis.py 참고).
# backend는 최근 민원을 이보다 많이 보내지 않는다 (application.yml의 analysis.max-complaints).
MAX_DOCUMENTS = 2000


class AnalysisDocument(BaseModel):
    # /predict처럼 제목과 내용을 따로 받고, 한 문서로 잇는 것은 model-service가 한다 (analysis.document_text).
    title: str
    content: str


class TopicsRequest(BaseModel):
    documents: list[AnalysisDocument] = Field(min_length=1, max_length=MAX_DOCUMENTS)
    n_topics: int = Field(ge=2, le=10)


class ClustersRequest(BaseModel):
    documents: list[AnalysisDocument] = Field(min_length=1, max_length=MAX_DOCUMENTS)
    # 주지 않으면(null) 2~10개 중 실루엣 점수가 가장 높은 군집 수를 고른다.
    k: int | None = Field(default=None, ge=2, le=10)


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


def _texts(documents: list[AnalysisDocument]) -> list[str]:
    return [analysis.document_text(doc.title, doc.content) for doc in documents]


# 민원이나 단어가 부족해 분석할 수 없으면 422와 이유(detail 문자열)를 돌려준다. 이유에는 민원 내용을 넣지 않는다.
@app.post("/topics")
def topics(req: TopicsRequest) -> dict:
    try:
        return analysis.topics(_texts(req.documents), req.n_topics)
    except analysis.NotEnoughDataError as e:
        raise HTTPException(status_code=422, detail=str(e)) from e


@app.post("/clusters")
def clusters(req: ClustersRequest) -> dict:
    try:
        return analysis.clusters(_texts(req.documents), req.k)
    except analysis.NotEnoughDataError as e:
        raise HTTPException(status_code=422, detail=str(e)) from e


@app.get("/health")
def health() -> dict:
    return {"status": "ok"}
