"""실험 02: AI Hub 민원 데이터로 같은 BiLSTM을 다시 학습한다.

데이터: AI Hub 「민원 업무 자동화 인공지능 언어 데이터」 (NIA 사업 결과물, https://www.aihub.or.kr, dataSetSn=619)
- 약관상 재배포·국외 반출이 금지라서 레포에 넣지 않는다. 레포 밖 폴더에 둔 zip을 직접 읽는다.
- 교재(실험 01)와 같은 3개 분야(행정·경제·복지)만 쓴다. 데이터만 바꿨을 때의 효과를 보기 위해서다.

교재 모델과 같은 구조·설정을 쓰고, 아래만 바꿨다 (이유는 DEVIATIONS와 실험 기록에 적는다).
- 문서 길이 500 → 60 (문장이 짧다: 99%가 45단어 이하)
- 학습·검증·테스트를 원문 단위로 나눈다 (같은 원문을 바꿔 쓴 문장이 여러 개라, 무작위로 나누면 검증이 부풀려진다)

실행 (model-service 폴더에서):
    uv run python -m training.train_aihub --data-dir "<AI Hub 폴더>/01.데이터"

만드는 파일:
    models/bilstm-aihub-v1/                 서버가 쓰는 모델, 토크나이저, 분야 순서, 설정
    ../docs/experiments/02-aihub-bilstm/    그래프, 에폭별 기록, 수치, 모델 요약
"""
import argparse
import datetime as dt
import json
import os
import platform
import random
import sys
import zipfile
from collections import Counter
from pathlib import Path

os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "1")

import keras  # noqa: E402
import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402
import sklearn  # noqa: E402
import tensorflow as tf  # noqa: E402
from sklearn.metrics import classification_report, confusion_matrix  # noqa: E402
from tensorflow.keras import Sequential  # noqa: E402
from tensorflow.keras.callbacks import EarlyStopping  # noqa: E402
from tensorflow.keras.layers import LSTM, BatchNormalization, Bidirectional, Dense, Dropout, Embedding, Input  # noqa: E402

from classifier import Classifier  # noqa: E402
from preprocess import PADDING, TRUNCATING, compact_tokenizer, fit_tokenizer, to_padded_sequences  # noqa: E402
from training.train_textbook import (  # noqa: E402
    BATCH_SIZE,
    EMBEDDING_DIM,
    EPOCHS,
    OOV_TOKEN,
    PATIENCE,
    SEED,
    TARGET_GAP_PP,
    VOCAB_SIZE,
    count_params,
    plot_confusion,
    plot_curves,
    r6,
    setup_plot_style,
)

MODEL_SERVICE_DIR = Path(__file__).resolve().parents[1]
REPO_DIR = MODEL_SERVICE_DIR.parent

MODEL_VERSION = "bilstm-aihub-v1"
MODEL_DIR = MODEL_SERVICE_DIR / "models" / MODEL_VERSION
REPORT_DIR = REPO_DIR / "docs" / "experiments" / "02-aihub-bilstm"
TEXTBOOK_METRICS = REPO_DIR / "docs" / "experiments" / "01-textbook-bilstm" / "metrics.json"

DATASET_NAME = "민원 업무 자동화 인공지능 언어 데이터"
DATASET_URL = "https://www.aihub.or.kr/aihubdata/data/view.do?currMenu=115&topMenu=100&aihubDataSe=data&dataSetSn=619"
LABEL_ZIPS = {"TL1": "1.Training/라벨링데이터/TL1.zip", "VL1": "2.Validation/라벨링데이터/VL1.zip"}

LABELS_USED = ["행정", "경제", "복지"]  # 실험 01(교재)과 같은 3개 분야
MAX_LENGTH = 60
SPLIT = {"train": 0.8, "val": 0.1, "test": 0.1}  # 원문(그룹) 단위 비율

# 서버에서 민원을 모델 입력으로 만들 때 제목과 내용 사이에 넣는 글자 (preprocess.make_document).
# 학습 문장에는 제목이 없고 문장 하나라서, 제목과 내용을 공백으로 띄워 한 문장처럼 만든다.
DOCUMENT_SEPARATOR = " "

# 서버에서 60단어보다 긴 문서를 자르는 방향. 학습은 Keras 기본값("pre", 앞을 자름)으로 했다
# (60단어를 넘는 학습 문장은 0.4%뿐이다). 서버 입력은 '제목 + 내용'이라 길어질 수 있는데, "pre"면 맨 앞의
# 제목부터 잘려 분류에 쓰이지 않는다. 그래서 서버에서는 앞쪽(제목 포함)을 남긴다.
SERVING_TRUNCATING = "post"

DEVIATIONS = [
    "학습 데이터를 교재의 120다산콜재단 데이터에서 AI Hub 민원 데이터로 바꿨다 (이 실험의 목적).",
    "문서 길이(max_length)를 500에서 60으로 줄였다. AI Hub 문장은 짧아서(중앙값 8단어, 99%가 45단어 이하) "
    "500이면 대부분이 빈칸이고 CPU 학습이 몇 시간 걸린다.",
    "학습·검증·테스트를 원문(그룹) 단위로 8:1:1로 나눴다. 한 원문을 기계로 바꿔 쓴 문장이 4~5개씩 있어서, "
    "무작위로 나누거나 Keras validation_split을 쓰면 같은 원문의 문장이 학습과 검증에 함께 들어가 검증 정확도가 부풀려진다. "
    "그래서 validation_split 대신 따로 나눈 검증 세트를 validation_data로 넘긴다.",
    "AI Hub 공식 검증 세트(VL1)는 문장마다 같은 원문의 다른 문장이 학습 세트(TL1)에 있어서 그대로 쓰지 않았다. "
    "학습에는 TL1만 쓰고, VL1은 검증·테스트 그룹의 문장과 '누수 확인'에만 쓴다.",
    "난수 시드(42)와 연산 결정성은 실험 01과 같다.",
]


def zip_entry_name(info):
    """zip 안의 한글 이름을 바로잡는다 (UTF-8 표시가 없으면 zipfile이 cp437로 읽는다)."""
    if info.flag_bits & 0x800:
        return info.filename
    raw = info.filename.encode("cp437")
    for encoding in ("utf-8", "cp949"):
        try:
            return raw.decode(encoding)
        except UnicodeDecodeError:
            continue
    return info.filename


def load_rows(zip_path, source):
    """라벨 zip에서 쓰려는 분야의 문장만 읽는다. 분야마다 JSON 파일이 하나씩 있다."""
    rows = []
    with zipfile.ZipFile(zip_path) as zf:
        for info in zf.infolist():
            name = zip_entry_name(info)
            folder = name.split("/")[0]
            if info.is_dir() or folder not in LABELS_USED:
                continue
            data = json.loads(zf.read(info).decode("utf-8-sig"))
            for doc in data["documents"]:
                category = doc["labeling"]["intent"]["category"]
                if category not in LABELS_USED:
                    raise SystemExit(f"{name}에 다른 분야({category})가 섞여 있습니다.")
                rows.append({
                    "id": doc["id"],
                    # B10, B10-1, B10-2 ... 는 같은 원문(B10)에서 나온 문장이다. 분야마다 번호를 따로 매겼을 수 있어 분야도 붙인다.
                    "group": f"{category}/{doc['id'].split('-')[0]}",
                    "text": doc["Q_refined"],
                    "category": category,
                    "source": source,
                })
    missing = set(LABELS_USED) - {row["category"] for row in rows}
    if missing:
        raise SystemExit(f"{zip_path}에서 {sorted(missing)} 분야를 찾지 못했습니다 (zip 안의 폴더 이름 확인).")
    return rows


def split_groups(df):
    """분야마다 원문(그룹)을 섞어서 8:1:1로 나눈다. 같은 그룹의 문장은 한쪽에만 간다."""
    group_category = df.groupby("group")["category"].agg(lambda s: s.mode().iloc[0])
    rng = random.Random(SEED)
    assignment = {}
    for category in LABELS_USED:
        groups = sorted(group_category[group_category == category].index)
        rng.shuffle(groups)
        n_train = int(len(groups) * SPLIT["train"])
        n_val = int(len(groups) * SPLIT["val"])
        for i, group in enumerate(groups):
            assignment[group] = "train" if i < n_train else "val" if i < n_train + n_val else "test"
    return df["group"].map(assignment)


def build_model(n_class):
    """교재 모델과 같은 층 구성. 입력 길이만 MAX_LENGTH(60)다."""
    return Sequential(
        [
            Input(shape=(MAX_LENGTH,)),
            Embedding(input_dim=VOCAB_SIZE, output_dim=EMBEDDING_DIM),
            Bidirectional(LSTM(units=64, return_sequences=True)),
            BatchNormalization(),
            Bidirectional(LSTM(units=32)),
            Dropout(0.2),
            Dense(units=16, activation="relu"),
            Dense(units=n_class, activation="softmax"),
        ]
    )


def one_hot(categories, labels):
    index = {name: i for i, name in enumerate(labels)}
    out = np.zeros((len(categories), len(labels)), dtype="float32")
    for row, name in enumerate(categories):
        out[row, index[name]] = 1.0
    return out


def save_model_files(model, tokenizer, labels, train_texts, counts):
    MODEL_DIR.mkdir(parents=True, exist_ok=True)
    model.save(str(MODEL_DIR / "model.keras"))
    compact = compact_tokenizer(tokenizer)
    sample = list(train_texts[:20000])
    if compact.texts_to_sequences(sample) != tokenizer.texts_to_sequences(sample):
        raise SystemExit("줄인 토크나이저의 결과가 원래 토크나이저와 다릅니다.")
    (MODEL_DIR / "tokenizer.json").write_text(compact.to_json(ensure_ascii=False), encoding="utf-8")
    (MODEL_DIR / "labels.json").write_text(json.dumps(labels, ensure_ascii=False), encoding="utf-8")
    config = {
        "model_version": MODEL_VERSION,
        "max_length": MAX_LENGTH,
        "padding": PADDING,
        "truncating": SERVING_TRUNCATING,
        "training_truncating": TRUNCATING,
        "num_words": VOCAB_SIZE,
        "oov_token": OOV_TOKEN,
        "document_separator": DOCUMENT_SEPARATOR,
        "input_text": "민원 제목과 내용을 공백 하나로 이어 붙인 문자열 (학습 문장은 제목 없는 민원 문장 하나)",
        "trained_on": {
            "data": f"AI Hub 「{DATASET_NAME}」 중 행정·경제·복지 (NIA 사업 결과물, aihub.or.kr)",
            "url": DATASET_URL,
            "split": "원문(그룹) 단위 8:1:1, 학습은 TL1 문장만",
            **counts,
        },
        "framework": {"tensorflow": tf.__version__, "keras": keras.__version__},
        "trained_at": dt.datetime.now().isoformat(timespec="seconds"),
    }
    (MODEL_DIR / "config.json").write_text(json.dumps(config, ensure_ascii=False, indent=2), encoding="utf-8")


def plot_comparison(textbook, ours, path):
    """실험 01과 02를 작은 그래프 두 개로 나란히 비교한다 (단위가 달라 한 축에 그리지 않는다)."""
    import matplotlib.pyplot as plt
    from training.train_textbook import COLOR_TRAIN, COLOR_VAL, INK, INK_SECONDARY, add_titles

    names = ["교재\n(실험 01)", "AI Hub\n(실험 02)"]
    colors = [COLOR_VAL, COLOR_TRAIN]
    panels = [
        ("과적합: 학습·검증 차이 (%p)", [textbook["gap"], ours["gap"]], "%p", TARGET_GAP_PP),
        ("복지 민원 재현율 (%)", [textbook["welfare"], ours["welfare"]], "%", None),
        ("테스트 정확도 (%)", [textbook["test"], ours["test"]], "%", None),
    ]
    fig, axes = plt.subplots(1, 3, figsize=(12, 4.8))
    fig.subplots_adjust(left=0.05, right=0.98, top=0.72, bottom=0.2, wspace=0.3)
    fig.text(0.05, 0.03, "테스트 세트는 실험마다 다르다 (실험 02: 학습에 쓰지 않은 원문의 문장). "
             "과적합 차이는 각 실험 안에서 잰 값이라 비교할 수 있다.", fontsize=9, color=INK_SECONDARY)
    for ax, (label, values, unit, target) in zip(axes, panels):
        bars = ax.bar(names, values, color=colors, width=0.55)
        for bar, value in zip(bars, values):
            ax.annotate(f"{value:.1f}{unit}", (bar.get_x() + bar.get_width() / 2, value), xytext=(0, 4),
                        textcoords="offset points", ha="center", va="bottom", color=INK, fontweight="bold")
        if target is not None:
            ax.axhline(target, color=INK_SECONDARY, linewidth=1, linestyle="--")
            ax.annotate(f"목표 {target:.0f}%p", (1.45, target), xytext=(0, 4), textcoords="offset points",
                        ha="right", va="bottom", color=INK_SECONDARY)
        ax.set_title(label, fontsize=11, color=INK, loc="left")
        ax.set_ylim(0, max(max(values) * 1.25, 10) if unit == "%p" else 100)
        ax.grid(axis="x", visible=False)
    add_titles(fig, "데이터를 바꾸자 과적합이 줄고 분야 쏠림이 풀렸다 (같은 BiLSTM 모델)",
               "행정·경제·복지 3개 분야 · 실험 02는 같은 원문의 문장이 학습과 평가에 섞이지 않게 원문 단위로 나눔")
    fig.savefig(path)
    plt.close(fig)


def main():
    parser = argparse.ArgumentParser(description=__doc__.splitlines()[0])
    parser.add_argument("--data-dir", required=True, type=Path,
                        help="AI Hub 데이터의 '01.데이터' 폴더 (1.Training, 2.Validation이 들어 있는 곳)")
    args = parser.parse_args()
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    keras.utils.set_random_seed(SEED)
    tf.config.experimental.enable_op_determinism()

    # ---- 데이터 ----
    rows = []
    for source, relative in LABEL_ZIPS.items():
        zip_path = args.data_dir / relative
        if not zip_path.exists():
            raise SystemExit(f"{zip_path} 가 없습니다. --data-dir에 '01.데이터' 폴더를 주세요.")
        rows += load_rows(zip_path, source)
    df = pd.DataFrame(rows)
    df["split"] = split_groups(df)

    # 학습에는 TL1 문장만 쓴다. 검증·테스트는 학습에 없는 원문(그룹)의 문장 전부(TL1+VL1)다.
    train = df[(df["split"] == "train") & (df["source"] == "TL1")]
    val = df[df["split"] == "val"]
    test = df[df["split"] == "test"]
    # 누수 확인용: 학습한 원문을 바꿔 쓴 문장 중 학습에 넣지 않은 것(VL1). AI Hub 공식 검증 세트를 그대로 쓴 경우와 같다.
    leaked = df[(df["split"] == "train") & (df["source"] == "VL1")]
    for name, part in [("train", train), ("val", val), ("test", test), ("leaked", leaked)]:
        print(f"{name:6s} {len(part):6,} 문장 / 원문 {part['group'].nunique():5,} 개 / {dict(Counter(part['category']))}")
    assert not set(train["group"]) & set(val["group"]) and not set(train["group"]) & set(test["group"])

    labels = sorted(LABELS_USED)  # 실험 01과 같은 순서 (가나다순: 경제, 복지, 행정)
    tokenizer = fit_tokenizer(train["text"], VOCAB_SIZE, OOV_TOKEN)
    X_train, X_val, X_test, X_leaked = (to_padded_sequences(tokenizer, part["text"], MAX_LENGTH)
                                        for part in (train, val, test, leaked))
    y_train, y_val, y_test, y_leaked = (one_hot(part["category"], labels) for part in (train, val, test, leaked))

    # ---- 모델 (실험 01과 같은 구조) ----
    model = build_model(n_class=len(labels))
    model.compile(loss="categorical_crossentropy", optimizer="adam", metrics=["accuracy"])
    summary_lines = []
    model.summary(print_fn=summary_lines.append)
    summary_text = "\n".join(summary_lines)
    print(summary_text)
    params = count_params(model)

    # ---- 학습 ----
    history = model.fit(
        X_train,
        y_train,
        epochs=EPOCHS,
        batch_size=BATCH_SIZE,
        callbacks=EarlyStopping(monitor="val_loss", patience=PATIENCE),
        validation_data=(X_val, y_val),
        verbose=2,
    )
    df_hist = pd.DataFrame(history.history)[["loss", "accuracy", "val_loss", "val_accuracy"]]
    df_hist.index = pd.RangeIndex(1, len(df_hist) + 1, name="epoch")

    # ---- 평가 ----
    y_pred = model.predict(X_test, verbose=0)
    y_predict = np.argmax(y_pred, axis=1)
    y_test_val = np.argmax(y_test, axis=1)
    test_loss, test_acc = model.evaluate(X_test, y_test, verbose=0)
    leaked_loss, leaked_acc = model.evaluate(X_leaked, y_leaked, verbose=0)
    cm = confusion_matrix(y_test_val, y_predict, labels=list(range(len(labels))))
    report = classification_report(y_test_val, y_predict, target_names=labels, output_dict=True, zero_division=0)

    final = df_hist.iloc[-1]
    gap_pp = (final["accuracy"] - final["val_accuracy"]) * 100
    best_epoch = int(df_hist["val_loss"].idxmin())
    best = df_hist.loc[best_epoch]

    # ---- 저장: 서버가 쓰는 파일 + 같은 방법으로 다시 불러와 확인 ----
    counts = {"rows": len(train) + len(val) + len(test), "train_size": len(train),
              "val_size": len(val), "test_size": len(test)}
    save_model_files(model, tokenizer, labels, train["text"].tolist(), counts)
    reloaded = Classifier.load(MODEL_DIR)
    # 서버 설정(SERVING_TRUNCATING)이 아니라 학습 직후와 같은 조건으로 잘라서, 저장한 파일이 같은 결과를 내는지 본다.
    reload_probs = reloaded.predict_proba(list(test["text"]), truncating=TRUNCATING)
    reload_same = bool((np.argmax(reload_probs, axis=1) == y_predict).all())
    if not reload_same:
        raise SystemExit("저장한 모델로 다시 예측한 결과가 학습 직후 결과와 다릅니다.")

    # ---- 저장: 실험 기록 ----
    REPORT_DIR.mkdir(parents=True, exist_ok=True)
    df_hist.round(6).to_csv(REPORT_DIR / "history.csv", encoding="utf-8")
    (REPORT_DIR / "model_summary.txt").write_text(summary_text + "\n", encoding="utf-8")
    textbook = json.loads(TEXTBOOK_METRICS.read_text(encoding="utf-8"))["results"]
    metrics = {
        "experiment": "02-aihub-bilstm",
        "model_version": MODEL_VERSION,
        "run_date": dt.date.today().isoformat(),
        "data": {
            "source": f"AI Hub 「{DATASET_NAME}」 (NIA 사업 결과물, aihub.or.kr)",
            "url": DATASET_URL,
            "labels_used": LABELS_USED,
            "sentences": {name: int(len(part)) for name, part in
                          [("train", train), ("val", val), ("test", test), ("leaked_check", leaked)]},
            "originals": {name: int(part["group"].nunique()) for name, part in
                          [("train", train), ("val", val), ("test", test)]},
            "class_counts_train": {k: int(v) for k, v in Counter(train["category"]).items()},
        },
        "settings": {
            "split": "원문(그룹) 단위, 분야별 8:1:1, seed 42",
            "vocab_size": VOCAB_SIZE, "oov_token": OOV_TOKEN, "max_length": MAX_LENGTH,
            "padding": PADDING, "truncating": TRUNCATING, "serving_truncating": SERVING_TRUNCATING,
            "embedding_dim": EMBEDDING_DIM,
            "epochs_max": EPOCHS, "batch_size": BATCH_SIZE,
            "early_stopping": {"monitor": "val_loss", "patience": PATIENCE, "restore_best_weights": False},
            "seed": SEED, "params": params,
        },
        "deviations_from_experiment_01": DEVIATIONS,
        "results": {
            "epochs_run": len(df_hist),
            "final_epoch": {
                "epoch": int(df_hist.index[-1]),
                "train_accuracy": r6(final["accuracy"]), "val_accuracy": r6(final["val_accuracy"]),
                "gap_pp": round(float(gap_pp), 2),
                "train_loss": r6(final["loss"]), "val_loss": r6(final["val_loss"]),
            },
            "best_val_loss_epoch": {
                "epoch": best_epoch,
                "train_accuracy": r6(best["accuracy"]), "val_accuracy": r6(best["val_accuracy"]),
                "gap_pp": round(float((best["accuracy"] - best["val_accuracy"]) * 100), 2),
                "val_loss": r6(best["val_loss"]),
            },
            "test": {"loss": r6(test_loss), "accuracy": r6(test_acc), "size": int(len(test))},
            "leaked_check": {
                "description": "학습한 원문을 바꿔 쓴 문장(공식 검증 세트 VL1 중 학습 그룹)에서의 정확도. "
                               "공식 나누기를 그대로 썼다면 이 값처럼 부풀려진다.",
                "loss": r6(leaked_loss), "accuracy": r6(leaked_acc), "size": int(len(leaked)),
            },
            "per_class": {
                name: {"precision": r6(report[name]["precision"]), "recall": r6(report[name]["recall"]),
                       "f1": r6(report[name]["f1-score"]), "support": int(report[name]["support"])}
                for name in labels
            },
            "macro_f1": r6(report["macro avg"]["f1-score"]),
            "confusion_matrix": {"labels": labels, "rows_actual_cols_predicted": cm.tolist()},
        },
        "overfitting_check": {"target_gap_pp": TARGET_GAP_PP, "gap_pp": round(float(gap_pp), 2),
                              "passed": bool(gap_pp <= TARGET_GAP_PP)},
        "comparison_with_experiment_01": {
            "gap_pp": {"textbook": textbook["final_epoch"]["gap_pp"], "aihub": round(float(gap_pp), 2)},
            "test_accuracy": {"textbook": textbook["test"]["accuracy"], "aihub": r6(test_acc)},
            "macro_f1": {"textbook": textbook["macro_f1"], "aihub": r6(report["macro avg"]["f1-score"])},
            "welfare_recall": {"textbook": textbook["per_class"]["복지"]["recall"],
                               "aihub": r6(report["복지"]["recall"])},
        },
        "serving_check": {"reloaded_predictions_equal": reload_same,
                          "max_abs_probability_diff": float(np.abs(reload_probs - y_pred).max())},
        "environment": {"python": platform.python_version(), "tensorflow": tf.__version__,
                        "keras": keras.__version__, "numpy": np.__version__, "pandas": pd.__version__,
                        "scikit-learn": sklearn.__version__, "os": platform.system()},
    }
    (REPORT_DIR / "metrics.json").write_text(json.dumps(metrics, ensure_ascii=False, indent=2), encoding="utf-8")

    # ---- 저장: 그래프 ----
    setup_plot_style()
    plot_curves(df_hist, "accuracy", title="정확도: 학습 vs 검증 (AI Hub 데이터, BiLSTM)",
                subtitle=f"마지막 {len(df_hist)}에폭 기준 차이 {gap_pp:.1f}%p · 목표는 5%p 이내 · 테스트 정확도 {test_acc * 100:.1f}%",
                ylabel="정확도", path=REPORT_DIR / "accuracy.png", as_percent=True)
    plot_curves(df_hist, "loss", title="손실: 학습 vs 검증 (AI Hub 데이터, BiLSTM)",
                subtitle=f"검증 손실이 {best_epoch}에폭 뒤 {PATIENCE}에폭 동안 줄지 않아 {len(df_hist)}에폭에서 학습을 멈췄다",
                ylabel="손실 (categorical cross-entropy)", path=REPORT_DIR / "loss.png", as_percent=False,
                best_epoch=best_epoch)
    plot_confusion(cm, labels, path=REPORT_DIR / "confusion_matrix.png", title="테스트 데이터 분류 결과 (혼동행렬)",
                   subtitle=f"테스트 {len(test):,}문장 (학습에 없는 원문) · 정확도 {test_acc * 100:.1f}% · 칸 색은 실제 분야 안에서의 비율")
    plot_comparison({"gap": textbook["final_epoch"]["gap_pp"], "test": textbook["test"]["accuracy"] * 100,
                     "welfare": textbook["per_class"]["복지"]["recall"] * 100},
                    {"gap": float(gap_pp), "test": float(test_acc) * 100, "welfare": report["복지"]["recall"] * 100},
                    REPORT_DIR / "comparison.png")

    print("\n=== 결과 ===")
    print(f"학습한 에폭: {len(df_hist)}")
    print(f"마지막 에폭 정확도: 학습 {final['accuracy'] * 100:.1f}% / 검증 {final['val_accuracy'] * 100:.1f}% "
          f"→ 차이 {gap_pp:.1f}%p (목표 {TARGET_GAP_PP:.0f}%p 이내: {'통과' if gap_pp <= TARGET_GAP_PP else '통과 못 함'})")
    print(f"테스트 정확도 (처음 보는 원문): {test_acc * 100:.1f}%  |  누수 확인 (학습한 원문을 바꿔 쓴 문장): {leaked_acc * 100:.1f}%")
    print(f"분야별 재현율: " + ", ".join(f"{name} {report[name]['recall'] * 100:.1f}%" for name in labels))
    print(f"저장한 모델로 다시 예측: {'같음' if reload_same else '다름'}")
    print(f"모델: {MODEL_DIR}\n실험 기록 파일: {REPORT_DIR}")


if __name__ == "__main__":
    main()
