# video-service

Video catalog microservice: movies, series with seasons and episodes, voiceover (dub) variants,
S3-backed media with WebVTT subtitles, and 1–10 ratings for movies and episodes.

Built like `user-service` and `music-service`: Quarkus + Hibernate Panache + Flyway + SmallRye
Reactive Messaging (Kafka request/reply) + SmallRye Health. It has no HTTP API of its own —
the gateway is the only public entry point.

## Runtime

| | |
|---|---|
| Port (container) | `8080` (host `8085`) |
| Database | PostgreSQL `video-db`, Flyway migrations in `src/main/resources/db/migration` |
| Kafka | consumes `video-request`, emits `video-response` |
| Health | `GET /q/health` |

Environment: `DATASOURCE_HOST/PORT/DATABASE/USERNAME/PASSWORD`, `KAFKA_BOOTSTRAP_SERVER`,
`LOG_LEVEL`, `JPA_SHOW_SQL`.

## Model

```
Movie ──────────────── ratings (user_id + movie_id, partial unique)
Series ─ Season ─ Episode ── ratings (user_id + episode_id, partial unique)
Movie / Episode ── Voiceover (XOR movie_id / episode_id)
```

- `movies` — title, description, releaseYear, poster/backdrop URLs, `videoKey`, `subtitleKey`,
  `durationSeconds`, denormalized `averageRating` + `ratingCount`.
- `video_series` — title, description, start/end year, poster/backdrop URLs.
- `seasons` — `series_id` (cascade delete), `number` (unique per series), title, poster.
- `episodes` — `season_id` (cascade delete), `number` (unique per season), media keys,
  `durationSeconds`, denormalized `averageRating` + `ratingCount`.
- `voiceovers` — exactly one of `movie_id` / `episode_id`; `name`, `language`, `videoKey`
  (full-video dub), `audioKey` (audio-only dub), `subtitleKey`.
- `ratings` — `user_id` + target, `score` constrained to 1..10. Re-rating updates the same row;
  partial unique indexes (`ux_ratings_user_movie`, `ux_ratings_user_episode`) make that an upsert.

Deleting a series or a season cascades to its seasons/episodes in the database. Those cascade-
deleted episodes are **not** removed from S3 by the gateway; only direct episode deletion is.

## Gateway endpoints

All routes are served by `gateway-service` (port 8080) and require a JWT unless noted.

### Movies — `/api/video/movies`

| Method | Path | Description |
|---|---|---|
| POST | `/` | Create a movie (metadata + optional media keys) |
| GET | `/{id}` | Movie with rating aggregates |
| GET | `/` | Page: `page`, `size`, `titleLike`, `releaseYear` |
| PUT | `/{id}` | Partial update (JSON object; unknown fields ignored) |
| DELETE | `/{id}` | Delete movie + its video/subtitles from S3 |
| POST | `/{id}/upload-url?contentType=video/mp4&withSubtitles=true` | Presigned PUT URLs |
| PUT | `/{id}/media` | Attach `{videoKey, subtitleKey, duration?}`; replaces and deletes old objects |
| GET | `/{id}/stream-url` | Presigned GET URLs for video + subtitles |
| POST | `/{id}/poster` | Extract a poster frame from the uploaded video, set `posterUrl` |
| PUT | `/{id}/rating` | Rate 1..10 `{ "score": 8 }` (caller's score is upserted) |
| GET | `/{id}/rating` | Caller's score + movie average/count |

### Series — `/api/video/series`

| Method | Path | Description |
|---|---|---|
| POST | `/` | Create series |
| GET | `/{id}` | Series with a seasons summary (`episodeCount` per season) |
| GET | `/` | Page: `page`, `size`, `titleLike` |
| PUT | `/{id}` | Partial update |
| DELETE | `/{id}` | Delete series (cascades seasons/episodes in DB) |
| GET | `/{id}/seasons` | Seasons of the series |

### Seasons — `/api/video/seasons`

| Method | Path | Description |
|---|---|---|
| POST | `/` | Create `{seriesId, number, title?, posterUrl?}` |
| GET | `/{id}` | Season by id |
| GET | `/?seriesId=1` | Seasons of a series |
| PUT | `/{id}` | Partial update |
| DELETE | `/{id}` | Delete season (cascades episodes) |

### Episodes — `/api/video/episodes`

| Method | Path | Description |
|---|---|---|
| POST | `/` | Create `{seasonId, number, title?, description?}` |
| GET | `/{id}` | Episode with rating aggregates |
| GET | `/` | Page: `page`, `size`, `seasonId`, `seriesId`, `titleLike` |
| PUT | `/{id}` | Partial update (supports `seasonId`/`number`) |
| DELETE | `/{id}` | Delete episode + its video/subtitles from S3 |
| POST | `/{id}/upload-url` | Presigned PUT URLs (`contentType=video/*`) |
| PUT | `/{id}/media` | Attach `{videoKey, subtitleKey, duration?}` |
| GET | `/{id}/stream-url` | Presigned GET URLs |
| PUT | `/{id}/rating` | Rate 1..10 |
| GET | `/{id}/rating` | Caller's score + episode average/count |

### Voiceovers — `/api/video/voiceovers`

| Method | Path | Description |
|---|---|---|
| POST | `/` | Create `{movieId XOR episodeId, name, language?, videoKey?, audioKey?, subtitleKey?}` |
| GET | `/{id}` | Voiceover by id |
| GET | `/?movieId=1` or `/?episodeId=2` | List variants of a target (one filter required) |
| PUT | `/{id}` | Partial update |
| DELETE | `/{id}` | Delete voiceover + its media from S3 |
| POST | `/{id}/upload-url?contentType=...&withSubtitles=true` | `video/*` → video upload, `audio/*` → audio upload |
| PUT | `/{id}/media` | Attach `{videoKey? OR audioKey?, subtitleKey?}` |
| GET | `/{id}/stream-url` | Presigned GET URL for the variant media + subtitles |

## Upload pipeline

Object keys carry the kind prefix: `video/<movieId>/…` for movies/episodes, `video/…` or
`music/…` for voiceovers depending on the MIME type. Presigned URLs expire in 30 minutes.

1. Create the entity (or use an existing one) so it has an id.
2. `POST /api/video/movies/{id}/upload-url?contentType=video/mp4&withSubtitles=true`.
   The response contains `videoKey`, `videoUploadUrl`, and — when requested — the subtitle pair.
3. `PUT` the file to the URL with the **same** `Content-Type` header. For subtitles, `PUT` the
   `.vtt` body with `text/vtt`.
4. `PUT /api/video/movies/{id}/media` with `{ "videoKey": "...", "subtitleKey": "..." }`.
   When `duration` is omitted, `media-service` probes the uploaded file with `ffprobe`.
   The previous video/subtitles are deleted from S3.
5. Play via `GET /api/video/movies/{id}/stream-url` — S3 supports HTTP Range, so seeking works
   without proxying.

Posters and backdrops are regular images: obtain a permanent public URL with
`POST /api/media/photos/upload-url`, upload to it, and store the returned `publicUrl` in
`posterUrl` / `backdropUrl`. `POST /api/media/images/process?key=…&preset=poster` (600×900) or
`preset=backdrop` (1600×900) compresses the upload to the displayed size; add
`deleteSource=true` to drop the original. To derive a poster from the movie video itself use
`POST /api/video/movies/{id}/poster`.

```bash
# 1. presigned upload
curl -s -X POST "http://localhost:8080/api/video/movies/1/upload-url?contentType=video/mp4&withSubtitles=true" \
  -H "Authorization: Bearer $TOKEN"
# 2. upload the bytes
curl -X PUT "$VIDEO_UPLOAD_URL" -H "Content-Type: video/mp4" --data-binary @movie.mp4
curl -X PUT "$SUBTITLES_UPLOAD_URL" -H "Content-Type: text/vtt" --data-binary @movie.vtt
# 3. attach
curl -X PUT "http://localhost:8080/api/video/movies/1/media" \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"videoKey":"video/1/...mp4","subtitleKey":"video/1/...vtt"}'
```

## Ratings

- Score range is enforced twice: bean-style validation in the service and a `CHECK` constraint
  in the database.
- On every rating the average is recomputed from the target's ratings and rounded to one decimal;
  `averageRating` / `ratingCount` on the movie or episode are updated in the same transaction.
- `GET .../rating` returns the caller's score (may be `null`) together with the current average.

## Kafka contract

Requests are the sealed `VideoRequest` hierarchy from `common-dto`; the JSON carries an `action`
type id (`MOVIE_CREATE`, `SERIES_GET_ALL`, `EPISODE_RATE`, …). Responses are the flat sealed
`VideoResponse` hierarchy with a `responseType` id (`MOVIE`, `SERIES`, `EPISODE`, `RATING`,
`PAGE`, `DELETED`, `ERROR`). Each request has a `requestId`; the consumer echoes it so the
gateway can match the reply. Errors map to `NOT_FOUND` (404), `BAD_REQUEST` (400),
`ALREADY_EXISTS` (409); a missing reply produces `TIMEOUT` (408) in the gateway.

## Docker

`video-service/Dockerfile` builds `:video-service:quarkusBuild` and runs the fast-jar with
`Xmx256m`, logging to `/var/log/video-service`. In `docker-compose.yml` it depends on
`video-db` and `broker` health checks and joins `video-network` + `broker-network`.

```bash
docker compose up -d --build video-db video-service
```
