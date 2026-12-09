# asr-service

Speech-to-text for the bulk uploader: turns tracks without sidecar, embedded or LRCLIB lyrics into timed WebVTT subtitles. FastAPI + [faster-whisper](https://github.com/SYSTRAN/faster-whisper) (CTranslate2) on CPU. It has no database and keeps no state outside the container — jobs live in memory and temp files are deleted when they finish.

## API

All endpoints are private: the browser only calls the gateway (`/api/asr/*`), never this service directly.

| Method | Path | Purpose |
|--------|------|---------|
| `POST` | `/jobs` | `multipart/form-data`: `file` (required), `language` (`ru`, `en`; empty = auto-detect), `duration` (client-probed seconds, improves progress). Returns `202` with the job. |
| `GET` | `/jobs/{jobId}` | Current state: `QUEUED`, `RUNNING`, `DONE`, `FAILED`, `CANCELLED`. `DONE` carries `vtt`, `lrc`, `text`, `language`, `durationSeconds`. |
| `DELETE` | `/jobs/{jobId}` | Cancels the job and drops its temp file. `204`. |
| `GET` | `/health` | Status, model, device, whether the model is loaded, queue depth. |

Job JSON (camelCase):

```json
{
  "jobId": "5f0c…",
  "status": "RUNNING",
  "progress": 0.42,
  "requestedLanguage": null,
  "language": "ru",
  "durationSeconds": 213.5,
  "vtt": null,
  "lrc": null,
  "text": null,
  "error": null
}
```

Errors are FastAPI's `{ "detail": "..." }` with `400` (bad file/duration), `413` (too large), `415` (unsupported extension), `429` (queue full), `404` (unknown job).

## Configuration

| Variable | Default | Meaning |
|----------|---------|---------|
| `ASR_MODEL` | `small` | Whisper model size or name (`base`, `small`, `medium`, `large-v3`, …). Baked into the image at build time. |
| `ASR_DEVICE` | `cpu` | `cpu` or `cuda`. |
| `ASR_COMPUTE_TYPE` | `int8` | CTranslate2 precision (`int8` on CPU, `float16` on GPU). |
| `ASR_LANGUAGE` | — | Force a language for every job; empty = auto-detect. |
| `ASR_WORKERS` | `1` | Worker threads; one job transcribes at a time per worker. |
| `ASR_BEAM_SIZE` | `1` | Whisper beam size. |
| `ASR_CPU_THREADS` | `0` | Threads per worker; `0` lets CTranslate2 decide. |
| `ASR_VAD_FILTER` | `true` | Skip silence with Silero VAD. |
| `ASR_QUEUE_SIZE` | `64` | Max queued jobs before `429`. |
| `ASR_MAX_FILE_MB` | `200` | Upload limit. |
| `ASR_JOB_TTL_SECONDS` | `3600` | Finished jobs are pruned after this. |
| `ASR_MODEL_DIR` | `/models` | Where the model is cached inside the image. |

`ASR_MODEL` is a **build arg and runtime env** at the same time: the image downloads the model at build, so the runtime value must match the one passed to `docker compose build asr-service`.

Approximate model sizes (int8, CPU): `base` ≈ 150 MB, `small` ≈ 0.5 GB, `medium` ≈ 1.5 GB. On CPU, transcription is roughly 1–3× the track duration with `small` and `int8`; that is why the frontend keeps ASR off by default.

## Build and run

The service is part of the root compose stack:

```bash
docker compose build asr-service   # downloads the model once
docker compose up -d asr-service
```

Rebuild after changing `ASR_MODEL`. Swagger-ish docs are not mounted; test with curl:

```bash
curl -F file=@song.mp3 -F language=ru http://localhost:8087/jobs
curl http://localhost:8087/jobs/<jobId>
curl http://localhost:8087/health
```

## Output

`vtt` is standard WebVTT with `HH:MM:SS.mmm` cues; `lrc` is the same cues in `[mm:ss.xx]` form (handy for manual editing); `text` is a plain transcript. Segments without letters or digits and segments shorter than 0.3 s are dropped, and `-->` inside text is replaced so the VTT stays valid.
