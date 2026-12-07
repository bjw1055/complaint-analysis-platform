"""민원 토픽 분석(LDA)과 군집 분석(TF-IDF + KMeans). DEV_GUIDE 7단계.

- 한국어 문장은 Kiwi 형태소 분석기로 나눠 명사만 쓴다. 띄어 쓰지 않고 붙여 쓴 명사(주민 + 등록 + 등본)는
  원문 그대로 한 단어(주민등록등본)로 합친다. 그래야 키워드가 사람이 쓴 말과 같아진다.
- 두 민원 이상에 나온 명사만 쓴다. 한 민원에만 나온 명사는 민원끼리 묶는 데 도움이 안 된다.
- 같은 입력이면 같은 결과가 나오도록 난수 시드를 고정한다.
- 무상태다. 민원 id와 결과 저장은 backend가 한다 (입력 순서 = 출력 순서).
- 시간 (이 PC, 제목과 내용을 합쳐 60자쯤인 민원): 50건이면 토픽 1.5초(LDA 10번), 군집(군집 수 자동 선택) 0.4초,
  1,000건이면 토픽 10초(LDA 3번), 군집 2초, 2,000건이면 토픽 8초(LDA 1번), 군집 3초쯤 걸린다.
  대시보드처럼 토픽과 군집을 동시에 돌리면 서로 느려져서 가장 오래 걸리는 경우가 12초쯤이다 (1,000건 토픽).
  민원이 길수록 오래 걸린다 (110자쯤이면 같은 경우가 16초). Kiwi 모델을 처음 읽을 때 2초쯤 더 걸린다.
"""
import re
import unicodedata
from functools import lru_cache

import numpy as np
from sklearn.cluster import KMeans
from sklearn.decomposition import LatentDirichletAllocation
from sklearn.feature_extraction.text import CountVectorizer, TfidfVectorizer
from sklearn.metrics import silhouette_score
from sklearn.metrics.pairwise import cosine_similarity

SEED = 42
NOUN_TAGS = {"NNG", "NNP"}  # 일반 명사, 고유 명사
PREFIX_TAG = "XPN"  # 명사 앞에 붙는 접두사 (예: '소'상공인). 바로 뒤의 명사와 합친다.
# 보이지 않는 글자: 폭 없는 공백 U+200B, 폭 없는 비결합자·결합자, 왼쪽·오른쪽 방향 표시(LRM·RLM),
# 단어 결합자, BOM, 한글 초성·중성 채움 문자. 웹 페이지에서 복사한 글에 섞여 오는데, Kiwi가 명사로 보고
# 앞뒤 명사에 붙여 버린다 (보이지 않는 글자 전체를 넣어 본 결과 Kiwi 0.25가 명사로 보는 것이 이것들이다).
# 화면에 보이는 대로 지운다.
INVISIBLE = re.compile("[\u115f\u1160\u200b-\u200f\u2060\ufeff]")
# 대부분의 민원에 나와서 주제를 가르는 데 도움이 안 되는 말 (민원에서 흔한 행정 용어 포함)
STOPWORDS = {
    "문의", "민원", "요청", "부탁", "안내", "궁금", "방법", "경우", "관련", "내용", "확인", "생각",
    "정도", "이번", "지금", "때문", "어디", "무엇", "언제", "얼마", "누구", "연락처", "감사",
    "신청", "지원", "서비스", "필요", "며칠", "이유", "시간", "가능", "여부", "제도", "사업", "기간",
}
# LDA 사전 분포. 민원은 짧아서 한 민원에는 토픽이 적고(doc_topic_prior), 한 토픽에는 단어가 적다고(topic_word_prior) 본다.
# 기본값(1/토픽 수)보다 작게 두면 토픽이 덜 섞인다 (docs/experiments/03-topic-cluster.md).
TOPIC_PRIORS = {"doc_topic_prior": 0.1, "topic_word_prior": 0.01}
# 토픽 키워드로 쓸 최소 배정량. 배정된 단어는 1(한 번 나온 만큼) 가까이 이상이고, 배정되지 않은 단어는
# 1e-6보다 훨씬 작아서 그 사이 값이면 어느 쪽인지 갈린다 (시연 민원 50건에서 확인).
ASSIGNED_MIN = 1e-6


def _topic_restarts(n_docs):
    """LDA를 시작값을 바꿔 몇 번 학습할지. 민원이 적을수록 결과가 시작값에 크게 흔들려서 여러 번 돌려 고른다.
    민원이 많으면 덜 흔들리고 한 번에 오래 걸려서 적게 돌린다. backend의 분석 제한 시간(30초) 안에 끝나도록
    1,000건은 3번(10초쯤), 2,000건은 1번(8초쯤)으로 맞췄다."""
    if n_docs <= 200:
        return 10
    return 3 if n_docs <= 1000 else 1


MAX_AUTO_K = 10  # 군집 수를 정해 주지 않으면 2~10개 중 실루엣 점수가 가장 높은 것을 고른다
NEIGHBORS = 5  # 민원마다 같은 군집 안에서 가장 비슷한 민원을 몇 건까지 돌려줄지
# 유사 민원으로 보여 줄 최소 코사인 유사도. 시연 민원 50건에서 같은 이슈끼리는 대부분 0.26 이상이었고,
# 이보다 낮으면 '서류', '대기' 같은 단어 하나만 겹치는 경우였다.
MIN_SIMILARITY = 0.25


class NotEnoughDataError(ValueError):
    """분석하기에 민원이나 단어가 부족하다."""


@lru_cache(maxsize=1)
def _kiwi():
    # 처음 쓸 때 한 번만 불러온다 (모델을 읽는 데 2초쯤 걸린다).
    from kiwipiepy import Kiwi
    return Kiwi()


def document_text(title, content):
    """민원 제목과 내용을 분석할 문서 하나로 잇는다.
    줄바꿈으로 이어서, 제목 끝 명사와 내용 첫 명사가 붙어 한 단어로 합쳐지지 않게 한다."""
    return f"{title}\n{content}"


def nouns(text):
    """문장에서 명사만 뽑는다. 붙여 쓴 명사는 원문 그대로 하나로 합친다 (예: 기초연금, 주민등록등본, 소상공인).

    먼저 보이지 않는 글자를 지우고 한글을 완성형(NFC)으로 맞춘다. 자모가 나뉜 한글(NFD, macOS 파일 이름이나
    일부 PDF에서 복사한 글)은 Kiwi가 동사까지 모든 어절을 명사로 보기 때문이다. 지운 뒤에 맞춰야
    자모 사이에 끼어 있던 보이지 않는 글자 때문에 글자가 덜 합쳐지지 않는다.
    """
    text = unicodedata.normalize("NFC", INVISIBLE.sub("", text))
    words, start, end = [], None, None
    prefix_start, prefix_end = None, None  # 바로 앞에 붙은 접두사
    for token in _kiwi().tokenize(text):
        token_end = token.start + token.len
        if token.tag in NOUN_TAGS:
            if start is not None and token.start == end:
                end = token_end  # 바로 앞 명사와 붙어 있다 → 이어 붙인다
                continue
            if start is not None:
                words.append(text[start:end])
            start = prefix_start if prefix_end == token.start else token.start
            end = token_end
            prefix_start = prefix_end = None
            continue
        if start is not None:
            words.append(text[start:end])
            start = None
        prefix_start, prefix_end = (token.start, token_end) if token.tag == PREFIX_TAG else (None, None)
    if start is not None:
        words.append(text[start:end])
    return [word for word in words if len(word) >= 2 and word not in STOPWORDS]


def _vectorize(vectorizer_class, docs):
    """명사 목록들을 행렬로 바꾼다. 두 민원 이상에 나온 명사만 쓴다."""
    vectorizer = vectorizer_class(analyzer=lambda doc: doc, min_df=2)
    try:
        return vectorizer, vectorizer.fit_transform(docs)
    except ValueError as e:  # 남는 단어가 없다 (민원이 한 건뿐일 때도 여기로 온다)
        raise NotEnoughDataError("여러 민원에 함께 나온 명사가 없어 분석할 수 없습니다.") from e


def fit_lda(docs, n_topics, seeds=None, priors=TOPIC_PRIORS):
    """명사 목록들로 LDA를 학습한다. topics()와 평가(training/eval_analysis.py)가 같이 쓴다.

    시작값(seeds)마다 따로 학습해서 근사 로그 우도(score)가 가장 높은, 즉 민원을 가장 잘 설명하는 결과를 쓴다.
    같은 점수면 먼저 학습한 것(앞의 시드)을 쓰므로, 같은 입력이면 늘 같은 결과다.
    seeds를 주지 않으면 0, 1, 2, ... 를 _topic_restarts(남은 단어가 있는 민원 수)개 쓴다. priors는 LDA 사전 분포다 ({}이면 기본값).
    (단어 목록, 학습한 LDA, 민원별 토픽 비중, 민원별로 남은 단어가 있는지)를 돌려준다.
    """
    vectorizer, counts = _vectorize(CountVectorizer, docs)
    has_words = np.asarray(counts.sum(axis=1)).ravel() > 0
    documents = int(has_words.sum())
    if documents < n_topics:
        raise NotEnoughDataError(f"다른 민원과 겹치는 명사가 있는 민원이 {documents}건이라 토픽 {n_topics}개를 뽑을 수 없습니다.")
    best = None
    for seed in (range(_topic_restarts(documents)) if seeds is None else seeds):
        lda = LatentDirichletAllocation(n_components=n_topics, learning_method="batch", max_iter=50,
                                        random_state=seed, **priors)
        doc_topic = lda.fit_transform(counts)
        score = lda.score(counts)
        if best is None or score > best[0]:
            best = (score, lda, doc_topic)
    _, lda, doc_topic = best
    return vectorizer.get_feature_names_out(), lda, doc_topic, has_words


def topics(texts, n_topics, n_keywords=5):
    """LDA 토픽. 토픽마다 키워드와, 그 토픽의 비중이 가장 큰 민원 수(count)를 돌려준다.

    민원이 많은 토픽부터 준다. count가 0인 토픽(비중이 가장 큰 민원이 하나도 없는 토픽)은 빼므로
    토픽이 n_topics개보다 적을 수 있다. documents는 남은 단어가 있어 분석에 쓰인 민원 수다.
    키워드는 그 토픽에 배정된 단어 중 비중이 큰 것부터 최대 n_keywords개다 (배정된 단어가 적으면 그보다 적다).
    """
    vocab, lda, doc_topic, has_words = fit_lda([nouns(text) for text in texts], n_topics)
    main_topic = doc_topic.argmax(axis=1)
    # 토픽마다 단어에 배정된 양 (batch 학습에서 components_ = topic_word_prior + 배정된 양).
    # 이 토픽에 한 번도 배정되지 않은 단어는 사전 분포 값만 남아 있어서, 그대로 상위 5개를 고르면
    # 단어가 적은 토픽에 관계없는 단어가 채워진다. 배정된 양이 있는 단어만 키워드로 쓴다.
    assigned = lda.components_ - lda.topic_word_prior_
    result = []
    for topic in range(n_topics):
        count = int(((main_topic == topic) & has_words).sum())
        if count == 0:
            continue
        top = [i for i in lda.components_[topic].argsort()[::-1][:n_keywords] if assigned[topic, i] > ASSIGNED_MIN]
        result.append({"topic": topic, "keywords": [str(vocab[i]) for i in top], "count": count})
    result.sort(key=lambda item: (-item["count"], item["topic"]))
    return {"topics": result, "documents": int(has_words.sum())}


def _distinct_rows(matrix):
    """희소 행렬에서 서로 다른 행의 수. 단어 구성이 같은 민원은 TF-IDF 벡터도 같아서 KMeans에는 한 점이다.
    계산 오차만큼 다른 벡터도 같은 점으로 보도록 반올림해서 비교한다."""
    matrix = matrix.tocsr().sorted_indices()
    return len({(matrix.indices[a:b].tobytes(), np.round(matrix.data[a:b], 10).tobytes())
                for a, b in zip(matrix.indptr[:-1], matrix.indptr[1:])})


def clusters(texts, k=None, n_keywords=5):
    """TF-IDF + KMeans 군집.

    labels는 입력 순서대로의 군집 번호다 (남은 단어가 없는 민원은 -1). k를 주지 않으면 실루엣 점수가 가장 높은 k를 고른다.
    documents는 군집에 들어간 민원 수다 (labels가 -1이 아닌 민원).
    clusters의 keywords는 군집 안에서 TF-IDF 평균이 큰 단어다 (군집 민원에 나온 단어만, 최대 n_keywords개).
    neighbors는 민원마다 같은 군집 안에서 가장 비슷한(TF-IDF 코사인 유사도) 민원이다.
    {"index": 입력 순서 번호, "similarity": 유사도} 목록이고, 비슷한 순, 최대 NEIGHBORS개, 유사도 MIN_SIMILARITY 이상만 넣는다.
    """
    docs = [nouns(text) for text in texts]
    rows = [i for i, doc in enumerate(docs) if doc]
    vectorizer, tfidf = _vectorize(TfidfVectorizer, [docs[i] for i in rows])
    present = np.asarray(tfidf.sum(axis=1)).ravel() > 0  # 두 민원 이상에 나온 명사가 없는 민원은 군집에서 뺀다
    rows = [row for row, keep in zip(rows, present) if keep]
    matrix = tfidf[present]
    n = matrix.shape[0]
    if n < 3:
        raise NotEnoughDataError(f"다른 민원과 겹치는 명사가 있는 민원이 {n}건이라 군집을 나눌 수 없습니다 (3건 이상 필요).")
    # 단어 구성이 같은 민원은 한 점이라, 서로 다른 점보다 군집이 많으면 빈 군집이 생긴다.
    distinct = _distinct_rows(matrix)
    if k is not None and not 2 <= k < n:
        raise NotEnoughDataError(f"군집 수 k는 2 이상, 분석할 민원 수({n})보다 작아야 합니다.")
    if k is not None and k > distinct:
        raise NotEnoughDataError(f"단어 구성이 서로 다른 민원이 {distinct}건이라 군집 {k}개로 나눌 수 없습니다.")

    best = None
    for candidate in ([k] if k is not None else range(2, min(MAX_AUTO_K, n - 1, distinct) + 1)):
        labels = KMeans(n_clusters=candidate, n_init=10, random_state=SEED).fit_predict(matrix)
        if len(set(labels)) < candidate:  # 빈 군집이 생긴 결과는 쓰지 않는다
            continue
        score = float(silhouette_score(matrix, labels, metric="cosine"))
        if best is None or score > best[0]:
            best = (score, candidate, labels)
    if best is None:
        raise NotEnoughDataError("민원들이 너무 비슷해서 군집을 나눌 수 없습니다.")
    score, chosen_k, labels = best

    vocab = vectorizer.get_feature_names_out()
    similarity = cosine_similarity(matrix)
    all_labels = [-1] * len(texts)
    neighbors = [[] for _ in texts]
    for pos, row in enumerate(rows):
        all_labels[row] = int(labels[pos])
        same = np.flatnonzero((labels == labels[pos]) & (similarity[pos] >= MIN_SIMILARITY))
        same = same[same != pos]
        # 비슷한 순. 유사도가 같으면 입력 순서가 앞인 민원부터 (안정 정렬)
        same = same[np.argsort(-similarity[pos, same], kind="stable")][:NEIGHBORS]
        neighbors[row] = [{"index": rows[other], "similarity": round(float(similarity[pos, other]), 4)}
                          for other in same]
    summary = []
    for cluster in range(chosen_k):  # 군집 번호가 군집 수만큼 다 나온 결과만 골랐으므로 빈 군집은 없다
        members = labels == cluster
        weights = np.asarray(matrix[members].mean(axis=0)).ravel()
        top = [i for i in weights.argsort()[::-1][:n_keywords] if weights[i] > 0]
        summary.append({"cluster": cluster, "keywords": [str(vocab[i]) for i in top], "count": int(members.sum())})
    summary.sort(key=lambda item: (-item["count"], item["cluster"]))
    return {"k": chosen_k, "silhouette": round(score, 4), "documents": n, "labels": all_labels,
            "clusters": summary, "neighbors": neighbors}
