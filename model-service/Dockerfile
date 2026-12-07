# 학습 환경(이 PC의 Python 3.11.18)과 같은 버전으로 고정한다.
FROM python:3.11.18-slim
WORKDIR /app
COPY requirements.txt .
RUN pip install --no-cache-dir -r requirements.txt
COPY main.py classifier.py preprocess.py analysis.py ./
COPY models ./models
EXPOSE 8000
CMD ["uvicorn", "main:app", "--host", "0.0.0.0", "--port", "8000"]
