"""7단계 토픽·군집 분석을 시연 민원으로 평가한다 (docs/experiments/03-topic-cluster.md).

시연 민원(scripts/seed_demo.py, 직접 쓴 50건) 중 반복 이슈 민원에는 이슈 이름을 붙일 수 있다.
그 이름을 정답으로 보고 두 가지를 잰다.

1. 토픽(LDA): 민원마다 비중이 가장 큰 토픽이 이슈와 얼마나 맞는지 (조정 랜드 지수 ARI, 1이면 완전히 일치).
   민원을 한 건 더하거나 빼도 결과가 크게 흔들리지 않는지 보려고, 민원 집합을 조금씩 바꾼 여러 경우의 평균과 최저를 본다.
   LDA 학습은 서비스와 같은 analysis.fit_lda를 쓰고, 설정(사전 분포, 시작값)만 바꿔 비교한다.
2. 유사 민원(TF-IDF + KMeans): 유사 민원으로 보여 준 민원 중 같은 이슈인 민원의 비율.

실행 (model-service 폴더에서): uv run python training/eval_analysis.py
"""
import sys
import time
from pathlib import Path

import numpy as np
from sklearn.metrics import adjusted_rand_score

ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "model-service"))
sys.path.insert(0, str(ROOT / "scripts"))
import analysis  # noqa: E402
from seed_demo import COMPLAINTS  # noqa: E402

N_TOPICS = 7

# 비교할 LDA 설정: (이름, analysis.fit_lda에 줄 인자). 지금 설정은 서비스(analysis.topics)와 같은 기본값이다.
SETTINGS = [
    ("처음 설정 (기본 사전 분포, 시드 42로 1번 학습)", {"seeds": [analysis.SEED], "priors": {}}),
    ("지금 설정 (작은 사전 분포, 10번 중 최고)", {}),
]

# 반복 이슈 이름 (seed_demo.py의 순서 번호). 20~49는 반복 이슈로 쓴 30건이고,
# 처음 20건 중에도 같은 이슈인 민원(여권 재발급 준비물 등)은 이름을 붙인다. 나머지 14건은 이슈 없음.
ISSUES = {
    "여권": [3, 20, 21, 22, 23, 24, 25],
    "증명서": [6, 9, 19, 26, 27, 28, 29],
    "소상공인": [14, 17, 30, 31, 32, 33, 34],
    "지역화폐": [35, 36, 37, 38, 39],
    "기초연금": [40, 41, 42, 43, 44],
    "어린이집·아이돌봄": [45, 46, 47, 48, 49],
}
ISSUE_OF = {index: issue for issue, indexes in ISSUES.items() for index in indexes}

# 시연 중에 새로 등록할 만한 민원 (한 건씩 더해 본다)
EXTRA = [
    ("e2e 7단계 확인용 민원", "분석 뒤에 등록한 민원입니다."),
    ("버스 정류장 위치 변경 요청", "집 앞 버스 정류장이 너무 멀어서 노인분들이 불편합니다. 정류장을 옮겨 주세요."),
    ("도로 파손 신고", "아파트 앞 도로에 큰 구멍이 생겨 차량이 다니기 위험합니다."),
    ("여권 발급 수수료 문의", "여권을 10년짜리로 발급받으면 수수료가 얼마인가요?"),
    ("어린이집 차량 안전 문의", "아이가 다니는 어린이집 통학 차량에 보호자가 함께 타나요?"),
]


def variants():
    """(이름, 시연 민원 순서 번호들, 더할 민원들). 시연 민원 그대로, 한 건 더하기, 이슈 없는 민원 한 건 빼기."""
    everything = list(range(len(COMPLAINTS)))
    yield "시연 민원 50건", everything, []
    for extra in EXTRA:
        yield f"+ {extra[0]}", everything, [extra]
    for index in everything:
        if index not in ISSUE_OF:
            yield f"- {COMPLAINTS[index][0]}", [i for i in everything if i != index], []


def texts_of(indexes, extras):
    return ([analysis.document_text(*COMPLAINTS[i]) for i in indexes]
            + [analysis.document_text(*extra) for extra in extras])


def main_topics(texts, settings):
    """민원마다 비중이 가장 큰 토픽 번호와, 남은 단어가 있는지를 돌려준다 (analysis.topics와 같은 계산)."""
    _, _, doc_topic, has_words = analysis.fit_lda([analysis.nouns(text) for text in texts], N_TOPICS, **settings)
    return doc_topic.argmax(axis=1), has_words


def issue_ari(indexes, main_topic, has_words):
    """반복 이슈 민원만 놓고 이슈와 토픽의 ARI와, 거기에 쓴 민원 수를 돌려준다.
    남은 단어가 없는 민원은 토픽 비중이 사전 분포 그대로라 가장 큰 토픽에 뜻이 없어서 뺀다."""
    labeled = [(ISSUE_OF[index], main_topic[pos]) for pos, index in enumerate(indexes)
               if index in ISSUE_OF and has_words[pos]]
    return adjusted_rand_score([issue for issue, _ in labeled], [topic for _, topic in labeled]), len(labeled)


def evaluate_topics():
    print("1. 토픽(LDA): 이슈와의 일치도 ARI (민원 집합을 바꾼 경우마다)")
    for name, settings in SETTINGS:
        started = time.time()
        results = [issue_ari(indexes, *main_topics(texts_of(indexes, extras), settings))
                   for _, indexes, extras in variants()]
        scores = np.array([score for score, _ in results])
        print(f"   {name}: 평균 {scores.mean():.3f}, 최저 {scores.min():.3f}, 표준편차 {scores.std():.3f}"
              f" ({len(scores)}가지 경우, {time.time() - started:.0f}초)")
    # 단어가 남은 민원은 LDA 설정과 상관없다. 첫 경우(시연 민원 50건 그대로)의 수를 보인다.
    print(f"   (반복 이슈 민원 {len(ISSUE_OF)}건 중 단어가 남아 ARI에 쓴 민원: 시연 민원 50건 그대로일 때 {results[0][1]}건)")
    result = analysis.topics(texts_of(range(len(COMPLAINTS)), []), N_TOPICS)
    print(f"   지금 설정, 시연 민원 50건의 토픽 (분석된 민원 {result['documents']}건):")
    for topic in result["topics"]:
        print(f"     {topic['count']:>2}건  {' · '.join(topic['keywords'])}")


def evaluate_similar():
    indexes = list(range(len(COMPLAINTS)))
    result = analysis.clusters(texts_of(indexes, []))
    shown = same = with_similar = 0
    for index, neighbors in enumerate(result["neighbors"]):
        if index not in ISSUE_OF:
            continue
        with_similar += bool(neighbors)
        for neighbor in neighbors:
            shown += 1
            same += ISSUE_OF.get(neighbor["index"]) == ISSUE_OF[index]
    labeled = len(ISSUE_OF)
    print(f"2. 유사 민원(군집 {result['k']}개 자동 선택, 실루엣 {result['silhouette']}, 군집에 든 민원 {result['documents']}건)")
    print(f"   반복 이슈 민원 {labeled}건 중 유사 민원이 1건 이상인 민원: {with_similar}건")
    print(f"   보여 준 유사 민원 {shown}건 중 같은 이슈: {same}건 ({same / shown:.1%})")
    print("   군집:")
    for cluster in result["clusters"]:
        print(f"     {cluster['count']:>2}건  {' · '.join(cluster['keywords'])}")


if __name__ == "__main__":
    analysis.nouns("준비")  # Kiwi 모델을 먼저 읽어 둔다
    evaluate_topics()
    evaluate_similar()
