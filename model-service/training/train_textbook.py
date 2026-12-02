"""교재 7.2 BiLSTM 재현 학습.

교재: 「모두의 한국어 텍스트 분석 with 파이썬」 7.2. seoul-120-baseline-rnn.ipynb
      https://github.com/pytextbook/pytextbook
교재의 데이터, 데이터 나누는 방식, 모델 구조, 학습 설정을 그대로 따른다.
교재와 다른 곳은 코드에 "[교재와 다름]"으로 표시했고, 결과 파일(metrics.json)에도 적는다.

실행 (model-service 폴더에서):
    uv pip install -r requirements-train.txt
    uv run python -m training.train_textbook

만드는 파일:
    models/bilstm-120-v1/                     서버가 쓰는 모델, 토크나이저, 분야 순서, 설정
    ../docs/experiments/01-textbook-bilstm/   그래프 3개, 에폭별 기록, 수치, 모델 요약 (실험 기록 문서에서 쓴다)
"""
import datetime as dt
import hashlib
import json
import os
import platform
import sys
import urllib.request
from pathlib import Path

os.environ.setdefault("TF_CPP_MIN_LOG_LEVEL", "1")  # TensorFlow 안내 로그를 줄인다.

import keras  # noqa: E402
import matplotlib  # noqa: E402

matplotlib.use("Agg")  # 창을 띄우지 않고 파일로만 저장한다.

import matplotlib.pyplot as plt  # noqa: E402
import numpy as np  # noqa: E402
import pandas as pd  # noqa: E402
import sklearn  # noqa: E402
import tensorflow as tf  # noqa: E402
from matplotlib import font_manager  # noqa: E402
from matplotlib.colors import LinearSegmentedColormap, to_rgb  # noqa: E402
from matplotlib.ticker import FuncFormatter, MaxNLocator  # noqa: E402
from sklearn.metrics import classification_report, confusion_matrix  # noqa: E402
from sklearn.model_selection import train_test_split  # noqa: E402
from tensorflow.keras import Sequential  # noqa: E402
from tensorflow.keras.callbacks import EarlyStopping  # noqa: E402
from tensorflow.keras.layers import (  # noqa: E402
    LSTM,
    BatchNormalization,
    Bidirectional,
    Dense,
    Dropout,
    Embedding,
    Input,
)

from classifier import Classifier  # noqa: E402
from preprocess import (  # noqa: E402
    PADDING,
    TRUNCATING,
    compact_tokenizer,
    fit_tokenizer,
    make_document,
    to_padded_sequences,
)

MODEL_SERVICE_DIR = Path(__file__).resolve().parents[1]
REPO_DIR = MODEL_SERVICE_DIR.parent

# 교재 노트북이 읽는 https://bit.ly/seoul-120-text-csv 가 가리키는 파일이다.
# 파일 내용이 바뀌면 교재와 같은 데이터가 아니므로 학습을 멈춘다.
DATA_URL = "https://raw.githubusercontent.com/corazzon/web_scraping/master/seoul-120/seoul-120-text.csv"
DATA_SHA256 = "2a3dac43ffcae67807eaef4573497f0e1318a4e9a68f4710456bf9415a274ddf"
DATA_PATH = MODEL_SERVICE_DIR / "training" / "data" / "seoul-120-text.csv"  # git에 올리지 않는다 (.gitignore)

MODEL_VERSION = "bilstm-120-v1"
MODEL_DIR = MODEL_SERVICE_DIR / "models" / MODEL_VERSION
REPORT_DIR = REPO_DIR / "docs" / "experiments" / "01-textbook-bilstm"

# ---- 교재 설정 (바꾸지 않는다) ----
LABELS_USED = ["행정", "경제", "복지"]  # 10개 분야 중 건수가 많은 3개만 쓴다.
TEST_SIZE = 0.2
SPLIT_RANDOM_STATE = 42
VOCAB_SIZE = 1000
OOV_TOKEN = "<oov>"
MAX_LENGTH = 500
EMBEDDING_DIM = 64
EPOCHS = 100
BATCH_SIZE = 64
VALIDATION_SPLIT = 0.2
PATIENCE = 5

# [교재와 다름] 다시 돌려도 같은 결과가 나오게 난수를 고정한다. 교재에는 없다.
SEED = 42

# 과적합 판단 기준 (계획서 목표): 마지막 에폭의 학습·검증 정확도 차이가 5%p 이내
TARGET_GAP_PP = 5.0

# 교재 노트북에 저장된 출력. 재현이 맞는지 비교하는 데 쓴다.
TEXTBOOK = {
    "rows_after_filter": 2138,
    "train_size": 1710,
    "test_size": 428,
    "y_train_first_index": [2052, 2594, 1061, 78, 70],
    "y_train_last_index": [1571, 1533, 671, 550, 1239],
    "vocabulary_size": 36509,
    "total_params": 172867,
    "trainable_params": 172611,
    "non_trainable_params": 256,
    "epochs_run": 18,
    "final_train_accuracy": 0.961257,
    "final_val_accuracy": 0.666667,
    "best_val_loss_epoch": 13,
    "test_loss": 0.956456,
    "test_accuracy": 0.670561,
}

DEVIATIONS = [
    "fit()의 use_multiprocessing=True를 뺐다. Keras 3에는 이 인자가 없어 오류가 나고, "
    "넘파이 배열로 학습할 때는 원래도 효과가 없다.",
    "Embedding(input_length=500) 대신 맨 앞에 Input(shape=(500,))을 뒀다. Keras 3에서는 input_length가 "
    "무시되어 학습 전 모델 요약이 비어 나오기 때문이다. 모델 구조와 파라미터 수는 같다.",
    "난수 시드(42)를 고정하고 연산 결정성(op determinism)을 켰다. 다시 돌려도 같은 결과가 나오게 하려는 것이다.",
    "서빙용 토크나이저는 번호 1000 미만인 단어만 남겨 저장했다. 단어를 번호로 바꾼 결과는 "
    "원래 토크나이저와 같다 (데이터 전체로 확인했다).",
]

# ---- 그래프 색 (dataviz 기본 팔레트: 범주 1번 파랑, 2번 주황 / 순차 파랑 단계) ----
COLOR_TRAIN = "#257de0"
COLOR_VAL = "#f47230"
INK = "#191919"
INK_SECONDARY = "#666666"
GRID = "#e7e7e7"
AXIS = "#c2c2c2"
SEQUENTIAL_BLUE = ["#cce3fd", "#9dc8f7", "#6aabf1", "#338ced", "#2370cd", "#1757ac", "#0e3d7e"]


def download_data():
    if not DATA_PATH.exists():
        DATA_PATH.parent.mkdir(parents=True, exist_ok=True)
        print(f"데이터 내려받기: {DATA_URL}")
        with urllib.request.urlopen(DATA_URL, timeout=60) as response:
            DATA_PATH.write_bytes(response.read())
    digest = hashlib.sha256(DATA_PATH.read_bytes()).hexdigest()
    if digest != DATA_SHA256:
        raise SystemExit(
            f"데이터 파일이 교재 때와 다릅니다 (sha256 {digest}).\n"
            f"{DATA_PATH} 를 지우고 다시 실행하거나, 원본 파일이 바뀌었는지 확인하세요."
        )
    return DATA_PATH


def build_model(n_class):
    return Sequential(
        [
            # [교재와 다름] 교재는 Embedding(input_length=500)으로 입력 길이를 정했다.
            # Keras 3에서는 그 인자가 무시되므로 같은 역할을 하는 Input 층을 맨 앞에 둔다.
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


def count_params(model):
    trainable = int(sum(np.prod(w.shape) for w in model.trainable_weights))
    non_trainable = int(sum(np.prod(w.shape) for w in model.non_trainable_weights))
    return {"total": trainable + non_trainable, "trainable": trainable, "non_trainable": non_trainable}


def save_model_files(model, tokenizer, labels, all_texts, split_sizes):
    MODEL_DIR.mkdir(parents=True, exist_ok=True)
    model.save(str(MODEL_DIR / "model.keras"))

    compact = compact_tokenizer(tokenizer)
    texts = list(all_texts)
    if compact.texts_to_sequences(texts) != tokenizer.texts_to_sequences(texts):
        raise SystemExit("줄인 토크나이저의 결과가 원래 토크나이저와 다릅니다.")
    (MODEL_DIR / "tokenizer.json").write_text(compact.to_json(ensure_ascii=False), encoding="utf-8")

    (MODEL_DIR / "labels.json").write_text(json.dumps(labels, ensure_ascii=False), encoding="utf-8")

    config = {
        "model_version": MODEL_VERSION,
        "max_length": MAX_LENGTH,
        "padding": PADDING,
        "truncating": TRUNCATING,
        "num_words": VOCAB_SIZE,
        "oov_token": OOV_TOKEN,
        "input_text": "민원 제목과 내용을 공백 없이 이어 붙인 문자열 (교재: 문서 = 제목 + 내용)",
        "trained_on": {
            "data": "교재 120다산콜재단 데이터 중 행정·경제·복지",
            "url": DATA_URL,
            "sha256": DATA_SHA256,
            **split_sizes,
        },
        "framework": {"tensorflow": tf.__version__, "keras": keras.__version__},
        "trained_at": dt.datetime.now().isoformat(timespec="seconds"),
    }
    (MODEL_DIR / "config.json").write_text(json.dumps(config, ensure_ascii=False, indent=2), encoding="utf-8")


def setup_plot_style():
    available = {f.name for f in font_manager.fontManager.ttflist}
    for name in ("Malgun Gothic", "AppleGothic", "NanumGothic"):
        if name in available:
            plt.rcParams["font.family"] = name
            break
    plt.rcParams.update(
        {
            "axes.unicode_minus": False,
            "savefig.dpi": 200,
            "font.size": 10,
            "text.color": INK,
            "axes.edgecolor": AXIS,
            "axes.linewidth": 0.8,
            "axes.labelcolor": INK_SECONDARY,
            "axes.spines.top": False,
            "axes.spines.right": False,
            "axes.grid": True,
            "axes.axisbelow": True,
            "grid.color": GRID,
            "grid.linewidth": 0.8,
            "grid.linestyle": "-",
            "xtick.color": INK_SECONDARY,
            "ytick.color": INK_SECONDARY,
            "legend.frameon": False,
        }
    )


def add_titles(fig, title, subtitle):
    fig.text(0.07, 0.95, title, fontsize=14, fontweight="bold", color=INK, va="top")
    fig.text(0.07, 0.885, subtitle, fontsize=10, color=INK_SECONDARY, va="top")


def plot_curves(df_hist, metric, title, subtitle, ylabel, path, as_percent, best_epoch=None):
    """학습·검증 곡선 하나를 그린다. 범례와 함께 선 끝에 마지막 값을 적는다."""
    fig, ax = plt.subplots(figsize=(8, 4.8))
    fig.subplots_adjust(left=0.1, right=0.83, top=0.76, bottom=0.12)
    epochs = df_hist.index.to_numpy()
    scale = 100 if as_percent else 1
    series = [(metric, COLOR_TRAIN, "학습"), (f"val_{metric}", COLOR_VAL, "검증")]
    ends = {}
    for column, color, name in series:
        values = df_hist[column].to_numpy() * scale
        ax.plot(epochs, values, color=color, linewidth=2, solid_capstyle="round", solid_joinstyle="round", label=name)
        ax.plot(epochs[-1], values[-1], "o", markersize=8, color=color, markeredgecolor="white", markeredgewidth=2, zorder=3)
        label = f"{name} {values[-1]:.1f}%" if as_percent else f"{name} {values[-1]:.3f}"
        ax.annotate(label, (epochs[-1], values[-1]), xytext=(9, 0), textcoords="offset points", va="center", color=INK, annotation_clip=False)
        ends[column] = values[-1]

    if as_percent:
        # 마지막 에폭의 학습·검증 차이를 세로선으로 보여 준다.
        top, bottom = ends[metric], ends[f"val_{metric}"]
        ax.plot([epochs[-1], epochs[-1]], [bottom, top], color=INK_SECONDARY, linewidth=1, zorder=2)
        ax.annotate(f"차이 {top - bottom:.1f}%p", (epochs[-1], (top + bottom) / 2), xytext=(-8, 0), textcoords="offset points", ha="right", va="center", color=INK, fontweight="bold")
        ax.set_ylim(0, 100)
        ax.yaxis.set_major_formatter(FuncFormatter(lambda v, _: f"{v:.0f}%"))
    else:
        ax.set_ylim(0, max(df_hist[metric].max(), df_hist[f"val_{metric}"].max()) * 1.12)

    if best_epoch is not None:
        ax.axvline(best_epoch, color=AXIS, linewidth=1, zorder=1)
        ax.annotate(f"검증 손실 최저 ({best_epoch}에폭)", (best_epoch, ax.get_ylim()[1]), xytext=(4, -4), textcoords="offset points", va="top", color=INK_SECONDARY)

    ax.set_xlim(0.5, epochs[-1] + 0.5)
    ax.xaxis.set_major_locator(MaxNLocator(integer=True))
    ax.set_xlabel("에폭")
    ax.set_ylabel(ylabel)
    ax.legend(loc="lower left", bbox_to_anchor=(0, 1.0), ncol=2, handlelength=1.6, borderaxespad=0.2)
    add_titles(fig, title, subtitle)
    fig.savefig(path)
    plt.close(fig)


def relative_luminance(color):
    def channel(c):
        return c / 12.92 if c <= 0.04045 else ((c + 0.055) / 1.055) ** 2.4

    r, g, b = (channel(c) for c in to_rgb(color))
    return 0.2126 * r + 0.7152 * g + 0.0722 * b


def plot_confusion(cm, labels, path, title, subtitle):
    """혼동행렬. 칸 색은 실제 분야 안에서의 비율, 글자는 건수와 비율."""
    row_share = cm / cm.sum(axis=1, keepdims=True)
    cmap = LinearSegmentedColormap.from_list("sequential_blue", SEQUENTIAL_BLUE)
    n = len(labels)
    fig, ax = plt.subplots(figsize=(6.6, 5.6))
    fig.subplots_adjust(left=0.16, right=0.9, top=0.78, bottom=0.12)
    mesh = ax.pcolormesh(row_share, cmap=cmap, vmin=0, vmax=1, edgecolors="white", linewidth=2)
    ax.invert_yaxis()
    ax.set_aspect("equal")
    ax.grid(False)
    for spine in ax.spines.values():
        spine.set_visible(False)
    ax.tick_params(length=0)
    ax.set_xticks(np.arange(n) + 0.5, labels)
    ax.set_yticks(np.arange(n) + 0.5, labels)
    ax.set_xlabel("모델이 예측한 분야")
    ax.set_ylabel("실제 분야")
    for i in range(n):
        for j in range(n):
            fill = cmap(row_share[i, j])
            text_color = "#ffffff" if relative_luminance(fill) < 0.3 else INK
            ax.text(j + 0.5, i + 0.5, f"{cm[i, j]}건\n{row_share[i, j]:.0%}", ha="center", va="center", color=text_color, fontsize=11)
    cbar = fig.colorbar(mesh, ax=ax, fraction=0.046, pad=0.04, ticks=[0, 0.5, 1])
    cbar.ax.set_yticklabels(["0%", "50%", "100%"])
    cbar.outline.set_visible(False)
    cbar.ax.tick_params(length=0, colors=INK_SECONDARY)
    cbar.set_label("실제 분야 안에서의 비율", color=INK_SECONDARY)
    add_titles(fig, title, subtitle)
    fig.savefig(path)
    plt.close(fig)


def r6(value):
    return round(float(value), 6)


def main():
    if hasattr(sys.stdout, "reconfigure"):
        sys.stdout.reconfigure(encoding="utf-8")

    # [교재와 다름] 난수 고정과 연산 결정성 (DEVIATIONS 참고)
    keras.utils.set_random_seed(SEED)
    tf.config.experimental.enable_op_determinism()

    # ---- 데이터 (교재와 같음) ----
    df = pd.read_csv(download_data())
    df["문서"] = make_document(df["제목"], df["내용"])
    df = df[df["분류"].isin(LABELS_USED)]
    X = df["문서"]
    y = df["분류"]
    y_onehot = pd.get_dummies(y)
    labels = [str(c) for c in y_onehot.columns]  # 모델 출력 순서 (가나다순)

    X_train, X_test, y_train, y_test = train_test_split(
        X, y_onehot, test_size=TEST_SIZE, random_state=SPLIT_RANDOM_STATE, stratify=y_onehot
    )

    tokenizer = fit_tokenizer(X_train, VOCAB_SIZE, OOV_TOKEN)
    X_train_sp = to_padded_sequences(tokenizer, X_train, MAX_LENGTH)
    X_test_sp = to_padded_sequences(tokenizer, X_test, MAX_LENGTH)

    reproduction = {
        "rows_after_filter": len(X),
        "train_size": len(X_train),
        "test_size": len(X_test),
        "y_train_first_index": [int(i) for i in y_train.index[:5]],
        "y_train_last_index": [int(i) for i in y_train.index[-5:]],
        "vocabulary_size": len(tokenizer.word_counts),
    }

    # ---- 모델 (교재와 같음) ----
    model = build_model(n_class=y_train.shape[1])
    model.compile(loss="categorical_crossentropy", optimizer="adam", metrics=["accuracy"])
    summary_lines = []
    model.summary(print_fn=summary_lines.append)
    summary_text = "\n".join(summary_lines)
    print(summary_text)
    params = count_params(model)
    reproduction.update({f"{k}_params": v for k, v in params.items()})

    # ---- 학습 (교재와 같음) ----
    early_stop = EarlyStopping(monitor="val_loss", patience=PATIENCE)
    # [교재와 다름] 교재의 use_multiprocessing=True는 뺐다 (DEVIATIONS 참고).
    # verbose=2는 에폭마다 한 줄씩만 출력하게 하는 것으로, 학습에는 영향이 없다.
    history = model.fit(
        X_train_sp,
        y_train,
        epochs=EPOCHS,
        batch_size=BATCH_SIZE,
        callbacks=early_stop,
        validation_split=VALIDATION_SPLIT,
        verbose=2,
    )
    df_hist = pd.DataFrame(history.history)[["loss", "accuracy", "val_loss", "val_accuracy"]]
    df_hist.index = pd.RangeIndex(1, len(df_hist) + 1, name="epoch")

    # ---- 평가 (교재와 같음 + 분야별 결과) ----
    y_pred = model.predict(X_test_sp, verbose=0)
    y_predict = np.argmax(y_pred, axis=1)
    y_test_val = np.argmax(y_test.to_numpy(), axis=1)
    test_loss, test_acc = model.evaluate(X_test_sp, y_test, verbose=0)
    cm = confusion_matrix(y_test_val, y_predict, labels=list(range(len(labels))))
    report = classification_report(y_test_val, y_predict, target_names=labels, output_dict=True, zero_division=0)

    final = df_hist.iloc[-1]
    gap_pp = (final["accuracy"] - final["val_accuracy"]) * 100
    best_epoch = int(df_hist["val_loss"].idxmin())
    best = df_hist.loc[best_epoch]

    # ---- 저장: 서버가 쓰는 파일 ----
    split_sizes = {"rows": len(X), "train_size": len(X_train), "test_size": len(X_test)}
    save_model_files(model, tokenizer, labels, X, split_sizes)

    # 서버와 같은 방법(Classifier)으로 다시 불러와서 같은 예측이 나오는지 확인한다.
    reloaded = Classifier.load(MODEL_DIR)
    reload_probs = reloaded.predict_proba(list(X_test))
    reload_same = bool((np.argmax(reload_probs, axis=1) == y_predict).all())
    if not reload_same:
        raise SystemExit("저장한 모델로 다시 예측한 결과가 학습 직후 결과와 다릅니다.")

    # ---- 저장: 실험 기록용 파일 ----
    REPORT_DIR.mkdir(parents=True, exist_ok=True)
    df_hist.round(6).to_csv(REPORT_DIR / "history.csv", encoding="utf-8")
    (REPORT_DIR / "model_summary.txt").write_text(summary_text + "\n", encoding="utf-8")

    same_split = (
        reproduction["y_train_first_index"] == TEXTBOOK["y_train_first_index"]
        and reproduction["y_train_last_index"] == TEXTBOOK["y_train_last_index"]
    )
    metrics = {
        "experiment": "01-textbook-bilstm",
        "model_version": MODEL_VERSION,
        "run_date": dt.date.today().isoformat(),
        "data": {
            "source": "「모두의 한국어 텍스트 분석 with 파이썬」 7.2 예제 데이터 (120다산콜재단)",
            "url": DATA_URL,
            "sha256": DATA_SHA256,
            "labels_used": LABELS_USED,
            "class_counts": {str(k): int(v) for k, v in y.value_counts().items()},
        },
        "settings": {
            "test_size": TEST_SIZE,
            "split_random_state": SPLIT_RANDOM_STATE,
            "vocab_size": VOCAB_SIZE,
            "oov_token": OOV_TOKEN,
            "max_length": MAX_LENGTH,
            "padding": PADDING,
            "truncating": TRUNCATING,
            "embedding_dim": EMBEDDING_DIM,
            "epochs_max": EPOCHS,
            "batch_size": BATCH_SIZE,
            "validation_split": VALIDATION_SPLIT,
            "early_stopping": {"monitor": "val_loss", "patience": PATIENCE, "restore_best_weights": False},
            "seed": SEED,
        },
        "deviations_from_textbook": DEVIATIONS,
        "reproduction_check": {"ours": reproduction, "textbook": TEXTBOOK, "same_split_as_textbook": same_split},
        "results": {
            "epochs_run": len(df_hist),
            "final_epoch": {
                "epoch": int(df_hist.index[-1]),
                "train_accuracy": r6(final["accuracy"]),
                "val_accuracy": r6(final["val_accuracy"]),
                "gap_pp": round(float(gap_pp), 2),
                "train_loss": r6(final["loss"]),
                "val_loss": r6(final["val_loss"]),
            },
            "best_val_loss_epoch": {
                "epoch": best_epoch,
                "train_accuracy": r6(best["accuracy"]),
                "val_accuracy": r6(best["val_accuracy"]),
                "gap_pp": round(float((best["accuracy"] - best["val_accuracy"]) * 100), 2),
                "val_loss": r6(best["val_loss"]),
            },
            "test": {"loss": r6(test_loss), "accuracy": r6(test_acc), "size": len(X_test)},
            "per_class": {
                name: {
                    "precision": r6(report[name]["precision"]),
                    "recall": r6(report[name]["recall"]),
                    "f1": r6(report[name]["f1-score"]),
                    "support": int(report[name]["support"]),
                }
                for name in labels
            },
            "macro_f1": r6(report["macro avg"]["f1-score"]),
            "confusion_matrix": {"labels": labels, "rows_actual_cols_predicted": cm.tolist()},
        },
        "overfitting_check": {
            "target_gap_pp": TARGET_GAP_PP,
            "gap_pp": round(float(gap_pp), 2),
            "passed": bool(gap_pp <= TARGET_GAP_PP),
        },
        "serving_check": {
            "reloaded_predictions_equal": reload_same,
            "max_abs_probability_diff": float(np.abs(reload_probs - y_pred).max()),
        },
        "environment": {
            "python": platform.python_version(),
            "tensorflow": tf.__version__,
            "keras": keras.__version__,
            "numpy": np.__version__,
            "pandas": pd.__version__,
            "scikit-learn": sklearn.__version__,
            "os": platform.system(),
        },
    }
    (REPORT_DIR / "metrics.json").write_text(json.dumps(metrics, ensure_ascii=False, indent=2), encoding="utf-8")

    # ---- 저장: 그래프 ----
    setup_plot_style()
    plot_curves(
        df_hist,
        "accuracy",
        title="정확도: 학습 vs 검증 (교재 데이터, BiLSTM)",
        subtitle=(
            f"마지막 {len(df_hist)}에폭 기준 차이 {gap_pp:.1f}%p · 목표는 5%p 이내 · "
            f"테스트 정확도 {test_acc * 100:.1f}%"
        ),
        ylabel="정확도",
        path=REPORT_DIR / "accuracy.png",
        as_percent=True,
    )
    plot_curves(
        df_hist,
        "loss",
        title="손실: 학습 vs 검증 (교재 데이터, BiLSTM)",
        subtitle=f"검증 손실이 {best_epoch}에폭 뒤 {PATIENCE}에폭 동안 줄지 않아 {len(df_hist)}에폭에서 학습을 멈췄다",
        ylabel="손실 (categorical cross-entropy)",
        path=REPORT_DIR / "loss.png",
        as_percent=False,
        best_epoch=best_epoch,
    )
    plot_confusion(
        cm,
        labels,
        path=REPORT_DIR / "confusion_matrix.png",
        title="테스트 데이터 분류 결과 (혼동행렬)",
        subtitle=f"테스트 {len(X_test)}건 · 정확도 {test_acc * 100:.1f}% · 칸 색은 실제 분야 안에서의 비율",
    )

    print("\n=== 결과 ===")
    print(f"데이터 분할이 교재와 같은가: {'예' if same_split else '아니오'} (학습 {len(X_train)}건, 테스트 {len(X_test)}건)")
    print(f"파라미터 수: {params['total']:,} (교재 {TEXTBOOK['total_params']:,})")
    print(f"학습한 에폭: {len(df_hist)} (교재 {TEXTBOOK['epochs_run']})")
    print(
        f"마지막 에폭 정확도: 학습 {final['accuracy'] * 100:.1f}% / 검증 {final['val_accuracy'] * 100:.1f}% "
        f"→ 차이 {gap_pp:.1f}%p (목표 {TARGET_GAP_PP:.0f}%p 이내: {'통과' if gap_pp <= TARGET_GAP_PP else '통과 못 함'})"
    )
    print(f"테스트 정확도: {test_acc * 100:.1f}% (교재 {TEXTBOOK['test_accuracy'] * 100:.1f}%)")
    print(f"저장한 모델로 다시 예측: {'같음' if reload_same else '다름'}")
    print(f"모델: {MODEL_DIR}")
    print(f"실험 기록 파일: {REPORT_DIR}")


if __name__ == "__main__":
    main()
