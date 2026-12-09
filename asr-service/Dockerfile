FROM python:3.12-slim

ENV PYTHONUNBUFFERED=1 \
    PYTHONDONTWRITEBYTECODE=1 \
    PIP_NO_CACHE_DIR=1 \
    HF_HOME=/models \
    ASR_MODEL_DIR=/models

WORKDIR /app

RUN apt-get update && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*

COPY asr-service/requirements.txt ./requirements.txt
RUN pip install --no-cache-dir -r requirements.txt

# Bake the model into the image so the first job does not download ~0.5 GB.
# Change with: docker compose build --build-arg ASR_MODEL=medium asr-service
ARG ASR_MODEL=small
ENV ASR_MODEL=${ASR_MODEL}
RUN python -c "from faster_whisper import WhisperModel; WhisperModel('${ASR_MODEL}', device='cpu', compute_type='int8', download_root='/models')"

COPY asr-service/app ./app

RUN useradd --system --uid 1000 appuser \
    && chown -R appuser:appuser /app /models

USER appuser

EXPOSE 8080

ENTRYPOINT ["uvicorn", "app.main:app", "--host", "0.0.0.0", "--port", "8080", "--workers", "1"]
