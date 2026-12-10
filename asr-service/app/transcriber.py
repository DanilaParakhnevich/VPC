"""faster-whisper wrapper. The heavy import happens on the first job, not at app start."""

from __future__ import annotations

import os
import threading
from dataclasses import dataclass
from pathlib import Path
from typing import Callable

from .subtitles import Segment

MODEL_SIZE = os.getenv("ASR_MODEL", "small")
DEVICE = os.getenv("ASR_DEVICE", "cpu")
COMPUTE_TYPE = os.getenv("ASR_COMPUTE_TYPE", "int8")
BEAM_SIZE = int(os.getenv("ASR_BEAM_SIZE", "5"))
CPU_THREADS = int(os.getenv("ASR_CPU_THREADS", "0"))
VAD_FILTER = os.getenv("ASR_VAD_FILTER", "false").lower() in {"1", "true", "yes"}
# Music confuses Whisper without context: it skips singing as "non-speech" or loops.
INITIAL_PROMPT = os.getenv("ASR_INITIAL_PROMPT", "The following is a song with sung lyrics.") or None
MODEL_DIR = os.getenv("ASR_MODEL_DIR", "/models")

_model = None
_model_lock = threading.Lock()


@dataclass(frozen=True)
class TranscriptionResult:
    language: str | None
    duration: float | None
    segments: list[Segment]


def model_loaded() -> bool:
    return _model is not None


def _get_model():
    global _model
    if _model is None:
        with _model_lock:
            if _model is None:
                from faster_whisper import WhisperModel

                _model = WhisperModel(
                    MODEL_SIZE,
                    device=DEVICE,
                    compute_type=COMPUTE_TYPE,
                    cpu_threads=CPU_THREADS,
                    download_root=MODEL_DIR,
                )
    return _model


def transcribe_file(
    path: Path,
    language: str | None,
    duration: float | None,
    on_progress: Callable[[float, str | None], None],
    cancelled: Callable[[], bool],
) -> TranscriptionResult:
    model = _get_model()
    segments_iter, info = model.transcribe(
        str(path),
        language=language or None,
        beam_size=BEAM_SIZE,
        vad_filter=VAD_FILTER,
        condition_on_previous_text=False,
        initial_prompt=INITIAL_PROMPT,
    )

    detected = getattr(info, "language", None)
    total = duration if duration and duration > 0 else getattr(info, "duration", None)
    segments: list[Segment] = []
    last_end = 0.0

    for segment in segments_iter:
        if cancelled():
            break
        text = (segment.text or "").strip()
        if text:
            segments.append(Segment(start=float(segment.start), end=float(segment.end), text=text))
        last_end = float(segment.end)
        if total and total > 0:
            on_progress(min(0.99, last_end / total), detected)

    resolved_duration = total if total and total > 0 else (last_end or None)
    return TranscriptionResult(language=detected, duration=resolved_duration, segments=segments)
