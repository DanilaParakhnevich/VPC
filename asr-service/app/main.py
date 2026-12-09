from __future__ import annotations

import logging
import os
import queue
import tempfile
import threading
import time
import uuid
from contextlib import asynccontextmanager
from dataclasses import dataclass, field
from pathlib import Path

from fastapi import FastAPI, File, Form, HTTPException, UploadFile
from fastapi.responses import Response

from . import transcriber
from .subtitles import build_lrc, build_plain, build_vtt
from .transcriber import MODEL_SIZE, DEVICE, COMPUTE_TYPE

logging.basicConfig(level=logging.INFO, format="%(asctime)s %(levelname)s [%(threadName)s] %(message)s")
LOGGER = logging.getLogger("asr")

MAX_FILE_MB = int(os.getenv("ASR_MAX_FILE_MB", "200"))
MAX_FILE_BYTES = MAX_FILE_MB * 1024 * 1024
QUEUE_SIZE = int(os.getenv("ASR_QUEUE_SIZE", "64"))
JOB_TTL_SECONDS = int(os.getenv("ASR_JOB_TTL_SECONDS", "3600"))
DEFAULT_LANGUAGE = os.getenv("ASR_LANGUAGE", "").strip() or None
WORKERS = max(1, int(os.getenv("ASR_WORKERS", "1")))

ALLOWED_EXTENSIONS = {
    ".mp3", ".m4a", ".mp4", ".flac", ".wav", ".ogg", ".oga", ".opus",
    ".webm", ".aac", ".wma", ".mkv", ".mov",
}

QUEUE: "queue.Queue[str]" = queue.Queue(maxsize=QUEUE_SIZE)
STOP = threading.Event()
JOBS: dict[str, "Job"] = {}
LOCK = threading.Lock()


@dataclass
class Job:
    id: str
    status: str = "QUEUED"
    progress: float = 0.0
    requested_language: str | None = None
    language: str | None = None
    duration: float | None = None
    vtt: str | None = None
    lrc: str | None = None
    text: str | None = None
    error: str | None = None
    path: str | None = None
    cancel_requested: bool = False
    created_at: float = field(default_factory=time.time)
    updated_at: float = field(default_factory=time.time)

    def to_dict(self) -> dict:
        return {
            "jobId": self.id,
            "status": self.status,
            "progress": round(self.progress, 3),
            "language": self.language,
            "durationSeconds": self.duration,
            "vtt": self.vtt,
            "lrc": self.lrc,
            "text": self.text,
            "error": self.error,
        }


def _touch(job: Job) -> None:
    job.updated_at = time.time()


def _unlink(path: str | None) -> None:
    if not path:
        return
    try:
        Path(path).unlink(missing_ok=True)
    except OSError as exc:
        LOGGER.warning("Cannot remove temp file %s: %s", path, exc)


def _cleanup_expired() -> None:
    deadline = time.time() - JOB_TTL_SECONDS
    with LOCK:
        expired = [
            job_id
            for job_id, job in JOBS.items()
            if job.status in {"DONE", "FAILED", "CANCELLED"} and job.updated_at < deadline
        ]
        for job_id in expired:
            job = JOBS.pop(job_id)
            _unlink(job.path)


def _process(job: Job) -> None:
    cancelled = lambda: job.cancel_requested or job.id not in JOBS

    def on_progress(fraction: float, language: str | None) -> None:
        if cancelled():
            return
        with LOCK:
            job.progress = max(job.progress, min(0.99, fraction))
            if language and not job.language:
                job.language = language
            _touch(job)

    with LOCK:
        job.status = "RUNNING"
        _touch(job)

    try:
        result = transcriber.transcribe_file(
            Path(job.path),
            job.requested_language or DEFAULT_LANGUAGE,
            job.duration,
            on_progress,
            cancelled,
        )
        if cancelled():
            with LOCK:
                job.status = "CANCELLED"
                job.progress = 0.0
                _touch(job)
            return

        vtt = build_vtt(result.segments)
        if not vtt:
            raise RuntimeError("No speech detected in the audio.")

        with LOCK:
            job.vtt = vtt
            job.lrc = build_lrc(result.segments)
            job.text = build_plain(result.segments)
            job.language = result.language or job.language
            job.duration = result.duration or job.duration
            job.progress = 1.0
            job.status = "DONE"
            _touch(job)
        LOGGER.info("Job %s done: %d segments, language=%s", job.id, len(result.segments), job.language)
    except Exception as exc:  # noqa: BLE001 - job errors must not kill the worker
        LOGGER.exception("Job %s failed", job.id)
        with LOCK:
            job.status = "FAILED"
            job.error = str(exc)
            _touch(job)
    finally:
        _unlink(job.path)
        with LOCK:
            job.path = None


def _worker_loop() -> None:
    while not STOP.is_set():
        try:
            job_id = QUEUE.get(timeout=1)
        except queue.Empty:
            continue
        try:
            with LOCK:
                job = JOBS.get(job_id)
            if job is None:
                continue
            if job.cancel_requested:
                with LOCK:
                    job.status = "CANCELLED"
                    _touch(job)
                _unlink(job.path)
                continue
            _process(job)
        finally:
            QUEUE.task_done()


@asynccontextmanager
async def lifespan(_: FastAPI):
    for index in range(WORKERS):
        threading.Thread(target=_worker_loop, name=f"asr-worker-{index}", daemon=True).start()
    LOGGER.info("ASR ready: model=%s device=%s compute=%s workers=%d", MODEL_SIZE, DEVICE, COMPUTE_TYPE, WORKERS)
    yield
    STOP.set()


app = FastAPI(title="VPC ASR service", version="1.0.0", lifespan=lifespan)


async def _store_upload(file: UploadFile) -> str:
    suffix = Path(file.filename or "").suffix.lower()
    if suffix and suffix not in ALLOWED_EXTENSIONS:
        raise HTTPException(status_code=415, detail=f"Unsupported audio type: {suffix}")
    if not suffix and not (file.content_type or "").startswith(("audio/", "video/")):
        raise HTTPException(status_code=415, detail="Expected an audio or video file")

    fd, path = tempfile.mkstemp(prefix="asr-", suffix=suffix or ".audio")
    size = 0
    try:
        with os.fdopen(fd, "wb") as output:
            while chunk := await file.read(1024 * 1024):
                size += len(chunk)
                if size > MAX_FILE_BYTES:
                    raise HTTPException(status_code=413, detail=f"File is larger than {MAX_FILE_MB} MB")
                output.write(chunk)
    except Exception:
        _unlink(path)
        raise
    if size == 0:
        _unlink(path)
        raise HTTPException(status_code=400, detail="The uploaded file is empty")
    return path


@app.get("/health")
def health() -> dict:
    return {
        "status": "UP",
        "model": MODEL_SIZE,
        "device": DEVICE,
        "computeType": COMPUTE_TYPE,
        "modelLoaded": transcriber.model_loaded(),
        "jobs": len(JOBS),
        "queued": QUEUE.qsize(),
    }


@app.post("/jobs", status_code=202)
async def create_job(
    file: UploadFile = File(...),
    language: str | None = Form(default=None),
    duration: float | None = Form(default=None),
) -> dict:
    _cleanup_expired()
    path = await _store_upload(file)
    job = Job(
        id=uuid.uuid4().hex,
        requested_language=(language or "").strip() or None,
        duration=duration if duration and duration > 0 else None,
        path=path,
    )
    with LOCK:
        JOBS[job.id] = job
    try:
        QUEUE.put_nowait(job.id)
    except queue.Full:
        with LOCK:
            JOBS.pop(job.id, None)
        _unlink(path)
        raise HTTPException(status_code=429, detail="ASR queue is full, retry later")
    LOGGER.info("Job %s queued (%s, %.1f MB)", job.id, file.filename, os.path.getsize(path) / 1024 / 1024)
    return job.to_dict()


@app.get("/jobs/{job_id}")
def get_job(job_id: str) -> dict:
    with LOCK:
        job = JOBS.get(job_id)
    if job is None:
        raise HTTPException(status_code=404, detail="Job not found")
    return job.to_dict()


@app.delete("/jobs/{job_id}", status_code=204)
def delete_job(job_id: str) -> Response:
    with LOCK:
        job = JOBS.pop(job_id, None)
        if job is not None:
            job.cancel_requested = True
            _touch(job)
    if job is None:
        raise HTTPException(status_code=404, detail="Job not found")
    _unlink(job.path)
    return Response(status_code=204)
