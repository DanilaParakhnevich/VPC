# VPC

Backend for a music, video and photo platform: users with JWT auth, a music catalog (bands / musicians / genres / collections / tracks / playlists), a video catalog (movies, series, seasons, episodes, voiceovers) with 1–10 ratings, user photo albums, uploads with WebVTT subtitles to S3, streaming via presigned URLs, server-side thumbnail/poster generation, and optional speech-to-text for lyrics.

## Why it exists

- **One entry point.** The frontend talks only to `gateway-service` over HTTP/JSON. Everything behind it is an implementation detail.
- **Files never flow through services.** The browser uploads and reads audio directly from S3 (SeaweedFS) via presigned URLs — the gateway only signs links, it never proxies megabytes.
- **Services are decoupled.** The gateway talks to them over Kafka (request/reply); services know nothing about each other and scale independently.
- **Streaming with seek.** Presigned GET + native HTTP Range support in S3: seeking works without any proxying.
- **Shared media layer.** The media service is typed by kind (`MUSIC` / `VIDEO` / `PHOTO`); audio and video uploads can carry WebVTT subtitles. It also runs the processing jobs: preset-based JPEG resizing/compression of images (`PROCESS_IMAGE`: avatar 512², cover 1024², poster 600×900, backdrop 1600×900, thumb 640², photo ≤2048) and poster frames from video via ffmpeg (`PROCESS_VIDEO`). Replacing track/video/photo media cleans up the old S3 objects.
- **Ratings stay cheap.** Movies and episodes keep a denormalized `averageRating` / `ratingCount`; one partial unique index per user and target makes re-rating an upsert.
- **ASR is separate and optional.** Speech-to-text (faster-whisper on CPU) runs as its own service behind async job endpoints, so a slow transcription never holds a gateway thread; the bulk uploader uses it only for tracks without lyrics found in sidecar files, tags or LRCLIB.

## Architecture

```
React ──HTTP──▶ gateway-service (Spring Boot, JWT)
                     │  Kafka: user-*, music-*, video-*, photo-*, media-*
        ┌────────────┼──────────────┬──────────────┬──────────────┐
        ▼            ▼              ▼              ▼              ▼
  user-service  music-service  video-service  photo-service  media-service   (Quarkus)
        │            │              │              │              │
    users-db      music-db       video-db       photo-db     SeaweedFS (S3)
                                                          ◀── browser: PUT/GET via presigned URLs

gateway-service ──HTTP (multipart)──▶ asr-service (FastAPI, faster-whisper)
```

## Stack

| Layer | What |
|-------|------|
| Gateway | Spring Boot 4, Spring Security + JJWT, Spring Kafka, springdoc |
| Services | Quarkus 3, Hibernate Panache, Flyway, SmallRye Reactive Messaging, SmallRye Health |
| ASR | Python 3.12, FastAPI, faster-whisper / CTranslate2 (CPU int8) |
| Infra | Kafka (KRaft), PostgreSQL 16, SeaweedFS (S3), Docker Compose |
| Build | Java 21, Gradle 8.14 (multi-module), MapStruct, Lombok |

## Modules

| Module | Port | Responsibility |
|--------|------|----------------|
| `gateway-service` | 8080 | The only public API: auth, users, music, video, photo, S3 link issuance, ASR proxy, torrent downloads |
| `user-service` | 8082 | Registration, login, profiles, JWT, cross-device playback state |
| `music-service` | 8083 | Catalog: bands, musicians, genres, collections, tracks, playlists |
| `media-service` | 8084 | S3 presigned upload/download, probing, image/video processing; no database of its own |
| `video-service` | 8085 | Movies, series, seasons, episodes, voiceovers, movie/episode ratings |
| `photo-service` | 8086 | User photo albums and photos |
| `asr-service` | 8087 | Speech-to-text: audio → timed WebVTT/LRC, async job queue (optional) |
| `common-dto` | — | Shared request/response DTOs for Kafka and REST |

## Build and rebuild

`scripts/vpc.sh` wraps docker compose so day-to-day work is one short command (a `Makefile` mirrors the same targets):

```bash
./scripts/vpc.sh rebuild gateway-service   # build + recreate one service
./scripts/vpc.sh build                     # build all images (cached)
./scripts/vpc.sh build --no-cache asr-service
./scripts/vpc.sh up                        # start everything in the background
./scripts/vpc.sh check                     # containers + gateway/ASR health + data disk
./scripts/vpc.sh logs gateway-service      # follow logs
./scripts/vpc.sh deploy gateway-service    # git pull --ff-only + rebuild + up
./scripts/vpc.sh front build               # typecheck + build ../VPC-front
```

The script auto-detects whether plain `docker` works or needs `sudo -S`, validates service names, and never touches data: `down` keeps Postgres volumes and the SeaweedFS bind mount. Images that are built locally: `gateway-service`, `user-service`, `music-service`, `media-service`, `video-service`, `photo-service`, `asr-service`; `broker`, `*-db` and `seaweedfs` use pulled images.

**Frontend on the server:** nginx (`/etc/nginx/sites-available/vpc`) serves `5173` over HTTPS and proxies `/api/` to `gateway-service` and everything else to the Vite dev server on `127.0.0.1:5174` (HMR websocket included), so the browser talks to a single origin and no CORS is needed. Port `80` redirects to `https://$host:5173`. TLS uses the Tailscale-managed Let's Encrypt certificate `/etc/nginx/ssl/ts.{crt,key}`, whose only SAN is `agallochum0.tailacd84f.ts.net` — only that hostname validates cleanly (`vpc` still works only if the browser has a stored cert exception, since subresource requests like `fetch()`/media cannot show the "accept the risk" page). `VPC-front/.env` sets `VITE_API_URL=` (empty → relative `/api`). Start Vite with `./scripts/vpc.sh front dev` and open `https://agallochum0.tailacd84f.ts.net:5173`.

SeaweedFS S3 is also served over TLS by the same nginx on `8333`: the container listens on loopback `127.0.0.1:8343` (`SEAWEEDFS_S3_BACKEND_PORT`) and nginx terminates TLS, forwarding the original `Host` header so SigV4 signatures stay valid. `.env` sets `S3_PUBLIC_ENDPOINT=https://agallochum0.tailacd84f.ts.net:8333`, which keeps presigned links usable on the HTTPS page (no mixed content, valid certificate, no CORS preflight issues).

## Running

```bash
docker compose up --build
```

- API: `http://localhost:8080` (Swagger — `http://localhost:8080/swagger-ui/index.html`)
- S3 (SeaweedFS): `http://localhost:8333`, Filer UI — `http://localhost:8888`
- Every port, password and S3 credential lives in `.env`
- SeaweedFS data lives in the host directory from `SEAWEEDFS_DATA_PATH` (on the server `.env` sets `/mnt/data`, the 1 TB disk; the default is `./seaweedfs-data` for local runs)
- PostgreSQL data lives in per-database subdirectories of `POSTGRES_DATA_PATH` (`users/`, `music/`, `video/`, `photo/`; on the server `.env` sets `/mnt/data/db`, the default is `./postgres-data`)
- The ASR Whisper model is baked into `asr-service` at build time (`ASR_MODEL`, `small` ≈ 0.5 GB by default); the first build takes a while and changing the model requires a rebuild
- ASR runs on music with `ASR_BEAM_SIZE=5`, `ASR_VAD_FILTER=false` and a "song lyrics" prompt (`ASR_INITIAL_PROMPT`) — the default VAD treats singing over music as non-speech and collapses a whole track into one bogus line

**Remote deployment:** presigned URLs are signed against `S3_PUBLIC_ENDPOINT` from `.env` and opened by the user's browser, so on a server it must be the address the browser actually reaches **with a certificate it trusts** — use `https://agallochum0.tailacd84f.ts.net:8333` (the only SAN in the Tailscale Let's Encrypt cert), not `localhost` and not `https://vpc:8333` (cert name mismatch; Firefox reports TLS failures for subresources as `CORS request did not succeed` with status `(null)`). After changing it, recreate `media-service`; SeaweedFS needs `-s3.allowedOrigins=*` (already in `docker-compose.yml`) and a recent image for CORS. Note: records that store the full public URL (avatars, release covers) keep the value they were saved with — update them in the database if the endpoint changes.

URL hosts are configurable per media kind: `S3_PUBLIC_ENDPOINT` is the fallback, and `S3_PUBLIC_ENDPOINT_AUDIO` / `S3_PUBLIC_ENDPOINT_VIDEO` / `S3_PUBLIC_ENDPOINT_IMAGE` override it for `music/`, `video/` and `photo/` object keys (empty = fallback). Presigned links are signed with the endpoint the browser will actually open them at.

Photos (`photo/` keys, uploaded via `POST /api/media/photos/upload-url`) get a permanent `publicUrl` instead of a presigned one. `seaweedfs/s3.json` contains an extra anonymous identity with `Read:media/photo/*` and `Read:media/video/*`, so photos work in `<img src>` and HLS players can resolve relative playlist/segment URLs without signatures (raw uploads themselves have UUID names and are deleted after packaging). Audio stays private. After editing `s3.json`, recreate `seaweedfs` (`docker compose up -d --force-recreate seaweedfs`).

## Video storage: one video, many audio tracks

A downloaded movie is often a 20 GB remux, so `PUT /api/video/movies|episodes/{id}/media` triggers a background transcode in `media-service` (ffmpeg, one worker by default):

- one 1080p H.264 HLS rendition (`-crf 28`, `-maxrate 3500k` ≈ 2–3 GB for 2 hours) with 6-second TS segments — stored once per movie/episode;
- one AAC 96 kbps HLS rendition of the original soundtrack (`audio/original`);
- every voiceover (`PUT /api/video/voiceovers/{id}/media`) adds its own audio-only rendition (~90 MB per 2 hours); the master playlist is rebuilt and the player switches dubs through `hls.audioTracks`;
- the uploaded 20 GB source (including full-video dubs, which are reduced to audio) is deleted once packaging succeeds; on `FAILED` the source is kept so the legacy `videoUrl` fallback still plays.

Subtitles stay per-voiceover `.vtt` files (not segmented): `GET .../stream-url` returns `subtitles[]` for every translation. HLS lives under `video/{movie|episode}-{id}/hls/`; `GET .../hls-status` reports `NONE / PROCESSING / READY / FAILED`. Knobs live under `media.hls.*` (`MEDIA_HLS_*` env), see `media-service/src/main/resources/application.properties`. The biggest saving is upstream: download 1080p encodes (5–10 GB) instead of remuxes (20+ GB), and only drop the resolution (`MEDIA_HLS_HEIGHT=720`) if the server disk gets tight.

## Torrent downloads

`qbittorrent` runs as a sidecar and the gateway exposes it at `/api/downloads` (add by magnet or `.torrent`, list with progress, pause/resume/delete). The server does **not** search trackers — the client supplies the link/file. Downloads land in `DOWNLOADS_PATH` (`/mnt/data/downloads` on the server). Once a torrent finishes, `POST /api/downloads/{hash}/import` copies the video into S3 and returns a `videoKey`; attach it with the usual `PUT /api/video/{movies|episodes}/{id}/media`, and probing, poster extraction and HLS packaging run exactly as for a normal upload. The qBittorrent Web UI is published on `127.0.0.1:${QBIT_WEBUI_PORT}` only (SSH tunnel if needed); the gateway reaches it over the `downloads-network` without auth via the subnet whitelist in `qbittorrent/config/qBittorrent/qBittorrent.conf`.

There are no seeded users — create the first account via `POST /api/auth/register`.

## What works today

- Registration/login with JWT (60 days), profile, partial updates
- CRUD across the whole music hierarchy with pagination and filters
- Band membership and genres: attach `musicianIds` / `genreIds` on create and update
- Track upload: create → get presigned URLs → push audio + WebVTT subtitles straight to S3 → attach the keys (duration is detected server-side with `ffprobe` from the uploaded file; the media-service image installs `ffmpeg`)
- Optional lyrics from speech: `asr-service` transcribes tracks without any other lyrics source into timed WebVTT (`/api/asr/jobs` on the gateway, async with progress)
- Streaming: signed URLs for audio and subtitles, seek via Range
- Per-user playlists with ordered tracks (sparse positions) and a default "Liked Songs" playlist; likes are add/remove on it
- Cross-device playback state (track, position, queue, shuffle/repeat) — resume on phone or desktop
- Track deletion also removes its audio and subtitles from S3
- Image uploads for avatars, bands, musicians, playlists and collections: presigned `PUT` + permanent anonymous-read `publicUrl`
- Movies and episodes: upload once → background HLS packaging (1080p video + original audio), stream via a master playlist, 1–10 ratings (average + count denormalized)
- Series → seasons → episodes tree; deleting a series or season cascades to its episodes
- Voiceovers: per-movie or per-episode dub variants; each dub is stored as an audio-only HLS rendition (~100 MB) and switched in the player
- Subtitles: independent WebVTT translations per movie/episode (`/api/video/subtitles`), selectable with any dub; legacy per-voiceover subtitles are still served in the same `subtitles[]` list
- Automatic processing: movie poster frames from the uploaded video; gallery photos are recompressed to ≤2048 px and get a square 640 px preview on create (preview can be rebuilt on demand)
- User-owned photo albums and photos with pagination, album filters and cover images
- Torrent downloads via qBittorrent: `/api/downloads` accepts a magnet or `.torrent`, reports progress, pause/resume/delete, and imports a finished video into the library with the normal probing/HLS pipeline
- Health checks on every service, OpenAPI on the gateway

## Not there yet

- Server-side role enforcement and protection against editing someone else's profile
- Cleaning up cascade-deleted series/season episode files in S3 (only directly deleted media is removed)

## Docs

- [FRONTEND_API.md](./FRONTEND_API.md) — auth, users, music endpoints, payload shapes, upload and streaming flows
- [video-service/README.md](./video-service/README.md) — video endpoints, schema, ratings, upload pipeline
- [photo-service/README.md](./photo-service/README.md) — photo endpoints, schema, thumbnail pipeline
- [asr-service/README.md](./asr-service/README.md) — speech-to-text jobs, model build arg, configuration
