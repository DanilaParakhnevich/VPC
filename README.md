# VPC

Backend for a music, video streaming platform: users with JWT auth, a catalog of bands / musicians / genres / albums / tracks, audio uploads with subtitles to S3, and streaming via presigned URLs.

## Why it exists

- **One entry point.** The frontend talks only to `gateway-service` over HTTP/JSON. Everything behind it is an implementation detail.
- **Files never flow through services.** The browser uploads and reads audio directly from S3 (SeaweedFS) via presigned URLs — the gateway only signs links, it never proxies megabytes.
- **Services are decoupled.** The gateway talks to them over Kafka (request/reply); services know nothing about each other and scale independently.
- **Streaming with seek.** Presigned GET + native HTTP Range support in S3: seeking works without any proxying.
- **Ready for video and photo.** The media layer is typed by kind (`MUSIC` / `VIDEO` / `PHOTO`); audio and video can be uploaded with or without WebVTT subtitles. Replacing a track's file through `PUT /api/tracks/{id}/media` cleans up the old S3 objects.

## Architecture

```
React ──HTTP──▶ gateway-service (Spring Boot, JWT)
                     │  Kafka: users-*, music-*, media-*
        ┌────────────┼─────────────┐
        ▼            ▼             ▼
  user-service  music-service  media-service     (Quarkus)
        │            │             │
    users-db      music-db     SeaweedFS (S3) ◀── browser: PUT/GET via presigned URLs
```

## Stack

| Layer | What |
|-------|------|
| Gateway | Spring Boot 4, Spring Security + JJWT, Spring Kafka, springdoc |
| Services | Quarkus 3, Hibernate Panache, Flyway, SmallRye Reactive Messaging, SmallRye Health |
| Infra | Kafka (KRaft), PostgreSQL 16, SeaweedFS (S3), Docker Compose |
| Build | Java 21, Gradle 8.14 (multi-module), MapStruct, Lombok |

## Modules

| Module | Port | Responsibility |
|--------|------|----------------|
| `gateway-service` | 8080 | The only public API: auth, users, music, S3 link issuance |
| `user-service` | 8082 | Registration, login, profiles, JWT, cross-device playback state |
| `music-service` | 8083 | Catalog: bands, musicians, genres, collections, tracks, playlists |
| `media-service` | 8084 | S3 presigned upload/download, no database of its own |
| `common-dto` | — | Shared request/response DTOs for Kafka and REST |

## Running

```bash
docker compose up --build
```

- API: `http://localhost:8080` (Swagger — `http://localhost:8080/swagger-ui/index.html`)
- S3 (SeaweedFS): `http://localhost:8333`, Filer UI — `http://localhost:8888`
- Every port, password and S3 credential lives in `.env`
- SeaweedFS data is stored in the Docker volume `data` (override with `SEAWEEDFS_DATA_VOLUME`); check it with `docker volume inspect data`

**Remote deployment:** presigned URLs are signed against `S3_PUBLIC_ENDPOINT` from `.env` and opened by the user's browser, so on a server it must be the server's public address (e.g. `http://100.99.140.75:8333`), not `localhost` — otherwise the browser gets `CORS request did not succeed` with status `(null)`. After changing it, recreate `media-service`; SeaweedFS needs `-s3.allowedOrigins=*` (already in `docker-compose.yml`) and a recent image for CORS.

URL hosts are configurable per media kind: `S3_PUBLIC_ENDPOINT` is the fallback, and `S3_PUBLIC_ENDPOINT_AUDIO` / `S3_PUBLIC_ENDPOINT_VIDEO` / `S3_PUBLIC_ENDPOINT_IMAGE` override it for `music/`, `video/` and `photo/` object keys (empty = fallback). Presigned links are signed with the endpoint the browser will actually open them at.

Photos (`photo/` keys, uploaded via `POST /api/media/photos/upload-url`) get a permanent `publicUrl` instead of a presigned one. `seaweedfs/s3.json` contains an extra anonymous identity with `Read:media/photo/*`, so these URLs work in `<img src>` without credentials; audio and video stay private. After editing `s3.json`, recreate `seaweedfs` (`docker compose up -d --force-recreate seaweedfs`).

There are no seeded users — create the first account via `POST /api/auth/register`.

## What works today

- Registration/login with JWT (60 days), profile, partial updates
- CRUD across the whole music hierarchy with pagination and filters
- Band membership and genres: attach `musicianIds` / `genreIds` on create and update
- Track upload: create → get presigned URLs → push audio + WebVTT subtitles straight to S3 → attach the keys (duration is detected server-side with `ffprobe` from the uploaded file; the media-service image installs `ffmpeg`)
- Streaming: signed URLs for audio and subtitles, seek via Range
- Per-user playlists with ordered tracks (sparse positions) and a default "Liked Songs" playlist; likes are add/remove on it
- Cross-device playback state (track, position, queue, shuffle/repeat) — resume on phone or desktop
- Track deletion also removes its audio and subtitles from S3
- Image uploads for avatars, bands, musicians, playlists and collections: presigned `PUT` + permanent anonymous-read `publicUrl`
- Health checks on every service, OpenAPI on the gateway

## Not there yet

- Deleting replaced images (old objects stay in the bucket; only track media is cleaned up)
- Server-side role enforcement and protection against editing someone else's profile

## Docs

- [FRONTEND_API.md](./FRONTEND_API.md) — every endpoint, payload shape, upload and streaming flow for the frontend
