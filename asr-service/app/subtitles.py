"""Segment -> WebVTT / LRC / plain text rendering. No ASR dependencies here."""

from __future__ import annotations

import re
from dataclasses import dataclass


@dataclass(frozen=True)
class Segment:
    start: float
    end: float
    text: str


def clean_text(value: str) -> str:
    text = re.sub(r"\s+", " ", value or "").strip()
    return text.replace("-->", "→")


def _has_words(text: str) -> bool:
    return re.search(r"\w", text, re.UNICODE) is not None


def usable_segments(segments: list[Segment]) -> list[Segment]:
    cleaned: list[Segment] = []
    for segment in segments:
        text = clean_text(segment.text)
        if not text or not _has_words(text):
            continue
        start = max(0.0, float(segment.start))
        end = max(start + 0.3, float(segment.end))
        cleaned.append(Segment(start=start, end=end, text=text))
    return cleaned


def _vtt_timestamp(seconds: float) -> str:
    total_ms = max(0, round(seconds * 1000))
    millis = total_ms % 1000
    total_seconds = total_ms // 1000
    secs = total_seconds % 60
    minutes = (total_seconds // 60) % 60
    hours = total_seconds // 3600
    return f"{hours:02d}:{minutes:02d}:{secs:02d}.{millis:03d}"


def _lrc_timestamp(seconds: float) -> str:
    total_cs = max(0, round(seconds * 100))
    centis = total_cs % 100
    total_seconds = total_cs // 100
    secs = total_seconds % 60
    minutes = total_seconds // 60
    return f"{minutes:02d}:{secs:02d}.{centis:02d}"


def build_vtt(segments: list[Segment]) -> str:
    lines = usable_segments(segments)
    if not lines:
        return ""
    blocks = [
        f"{_vtt_timestamp(line.start)} --> {_vtt_timestamp(line.end)}\n{line.text}"
        for line in lines
    ]
    return "WEBVTT\n\n" + "\n\n".join(blocks) + "\n"


def build_lrc(segments: list[Segment]) -> str:
    lines = usable_segments(segments)
    if not lines:
        return ""
    return "\n".join(f"[{_lrc_timestamp(line.start)}]{line.text}" for line in lines)


def build_plain(segments: list[Segment]) -> str:
    return "\n".join(line.text for line in usable_segments(segments))
