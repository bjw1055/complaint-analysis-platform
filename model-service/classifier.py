"""학습한 분야 분류 모델을 불러와서 예측한다. 서버가 시작할 때 한 번만 불러온다.

모델 폴더(models/<모델 버전>/)에는 학습 스크립트가 만든 파일 4개가 있다.
- model.keras: Keras 모델
- tokenizer.json: 단어 → 번호 사전 (preprocess.compact_tokenizer로 줄인 것)
- labels.json: 모델 출력 순서대로 쓴 분야 이름
- config.json: 모델 버전, max_length 등 설정값
"""
import json
from dataclasses import dataclass
from pathlib import Path

import keras
import numpy as np
import tensorflow as tf
from tensorflow.keras.preprocessing.text import tokenizer_from_json

from preprocess import PADDING, TRUNCATING, make_document, to_padded_sequences


class NoWordsError(ValueError):
    """전처리하고 나면 단어가 하나도 남지 않는 민원 (제목과 내용이 비었거나 기호·공백뿐인 경우)."""


@dataclass(frozen=True)
class Prediction:
    category: str
    confidence: float


class Classifier:
    def __init__(self, model, tokenizer, labels, max_length, model_version, document_separator="",
                 truncating=TRUNCATING):
        self.model = model
        self.tokenizer = tokenizer
        self.labels = labels
        self.max_length = max_length
        self.model_version = model_version
        self.document_separator = document_separator
        self.truncating = truncating
        # 모델을 그래프로 한 번만 컴파일해 두고 쓴다. 모델을 그냥 호출하면(eager) LSTM이 단어 하나하나를
        # 파이썬에서 처리해서 한 건에 4초 넘게 걸린다 (컴파일하면 수십 ms). 컴파일은 첫 호출 때 한 번 일어난다.
        self._forward = tf.function(
            lambda inputs: self.model(inputs, training=False),
            input_signature=[tf.TensorSpec(shape=[None, max_length], dtype=tf.int32)],
        )

    @classmethod
    def load(cls, model_dir):
        model_dir = Path(model_dir)
        config = json.loads((model_dir / "config.json").read_text(encoding="utf-8"))
        if config.get("padding") != PADDING:
            raise ValueError(f"{model_dir} 모델의 padding 설정이 preprocess.py와 다릅니다.")
        # 긴 민원을 자르는 방향. 모델마다 config.json에 적는다 (AI Hub 모델은 제목이 남도록 "post").
        truncating = config.get("truncating", TRUNCATING)
        if truncating not in ("pre", "post"):
            raise ValueError(f"{model_dir} 모델의 truncating 값이 잘못됐습니다: {truncating}")
        labels = json.loads((model_dir / "labels.json").read_text(encoding="utf-8"))
        tokenizer = tokenizer_from_json((model_dir / "tokenizer.json").read_text(encoding="utf-8"))
        # 서빙에는 학습 설정(옵티마이저 등)이 필요 없으므로 compile=False로 불러온다.
        model = keras.models.load_model(str(model_dir / "model.keras"), compile=False)
        # 제목과 내용 사이에 넣을 글자. 이 값이 없는 모델(bilstm-120-v1)은 교재처럼 공백 없이 붙인다.
        separator = config.get("document_separator", "")
        return cls(model, tokenizer, labels, config["max_length"], config["model_version"], separator, truncating)

    def predict_proba(self, documents, truncating=None):
        """문서(make_document로 만든 것) 목록의 분야별 확률을 돌려준다. 열 순서는 self.labels와 같다.

        truncating을 주면 그 방향으로 자른다. 학습 스크립트가 저장한 모델을 학습 때와 같은 조건으로 확인할 때 쓴다.
        """
        inputs = to_padded_sequences(self.tokenizer, documents, self.max_length, truncating or self.truncating)
        return self._forward(tf.constant(inputs, dtype=tf.int32)).numpy()

    def predict(self, title, content):
        """민원 한 건을 분류한다. 제목과 내용은 학습 때와 같은 방법(make_document)으로 문서로 만든다."""
        document = make_document(title, content, self.document_separator)
        # 단어가 하나도 없으면 입력이 모두 0(빈칸)이 되어, 모델이 문장과 상관없는 값을 낸다. 분류하지 않는다.
        if not self.tokenizer.texts_to_sequences([document])[0]:
            raise NoWordsError("제목과 내용에 분류할 단어가 없습니다.")
        probs = self.predict_proba([document])[0]
        best = int(np.argmax(probs))
        # DB의 confidence 칸이 DECIMAL(5,4)라서 소수 넷째 자리까지만 돌려준다.
        return Prediction(category=self.labels[best], confidence=round(float(probs[best]), 4))
