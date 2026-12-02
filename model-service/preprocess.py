"""학습과 서빙이 같이 쓰는 전처리.

교재(「모두의 한국어 텍스트 분석 with 파이썬」 7.2)와 같은 방식이다.
- 문서는 민원 제목과 내용을 공백 없이 이어 붙인 문자열이다 (교재: 문서 = 제목 + 내용).
- Keras Tokenizer가 문장부호를 지우고 띄어쓰기 단위로 나눈 뒤, 단어를 번호로 바꾼다.
  자주 나온 단어(번호가 num_words보다 작은 단어)만 쓰고 나머지는 <oov> 번호가 된다.
- 길이를 max_length로 맞춘다. 짧으면 뒤를 0으로 채우고(교재: padding="post"),
  길면 앞쪽을 잘라 낸다(교재가 따로 정하지 않아 Keras 기본값 "pre"를 쓴다).

학습 스크립트(training/)와 서버(classifier.py)가 이 함수들을 같이 써야 결과가 맞는다.
"""
from tensorflow.keras.preprocessing.sequence import pad_sequences
from tensorflow.keras.preprocessing.text import Tokenizer

PADDING = "post"
TRUNCATING = "pre"


def make_document(title, content):
    """제목과 내용을 교재처럼 공백 없이 이어 붙인다. 문자열과 pandas Series 모두 받는다."""
    return title + content


def fit_tokenizer(texts, num_words, oov_token):
    tokenizer = Tokenizer(num_words=num_words, oov_token=oov_token)
    tokenizer.fit_on_texts(texts)
    return tokenizer


def to_padded_sequences(tokenizer, texts, max_length):
    """문서 목록을 모델 입력(정수 배열, 모양 [문서 수, max_length])으로 바꾼다."""
    sequences = tokenizer.texts_to_sequences(texts)
    return pad_sequences(sequences, maxlen=max_length, padding=PADDING, truncating=TRUNCATING)


def compact_tokenizer(tokenizer):
    """서빙에 필요한 단어만 남긴 토크나이저를 만든다 (저장 파일을 작게 하려는 것).

    번호가 num_words 이상인 단어는 원래 토크나이저에서도 <oov> 번호로 바뀌고,
    남기지 않은 단어는 사전에 없으므로 역시 <oov> 번호로 바뀐다.
    그래서 texts_to_sequences 결과는 원래 토크나이저와 같다 (학습 스크립트가 확인한다).
    """
    compact = Tokenizer(
        num_words=tokenizer.num_words,
        filters=tokenizer.filters,
        lower=tokenizer.lower,
        split=tokenizer.split,
        char_level=tokenizer.char_level,
        oov_token=tokenizer.oov_token,
    )
    compact.word_index = {w: i for w, i in tokenizer.word_index.items() if i < tokenizer.num_words}
    compact.index_word = {i: w for w, i in compact.word_index.items()}
    compact.document_count = tokenizer.document_count
    return compact
