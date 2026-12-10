# photo-service

User-owned photo library microservice: albums and photos, with permanent public image URLs in
S3 and automatic thumbnail generation through `media-service`.

Built like `user-service` and `music-service`: Quarkus + Hibernate Panache + Flyway + SmallRye
Reactive Messaging (Kafka request/reply) + SmallRye Health. The gateway is the only public API.

## Runtime

| | |
|---|---|
| Port (container) | `8080` (host `8086`) |
| Database | PostgreSQL `photo-db`, Flyway migrations in `src/main/resources/db/migration` |
| Kafka | consumes `photo-request`, emits `photo-response` |
| Health | `GET /q/health` |

Environment: `DATASOURCE_HOST/PORT/DATABASE/USERNAME/PASSWORD`, `KAFKA_BOOTSTRAP_SERVER`,
`LOG_LEVEL`, `JPA_SHOW_SQL`.

## Model

- `photo_albums` — `ownerId`, title, description, `coverUrl`; indexed by owner and title.
- `photos` — `ownerId`, nullable `albumId` (FK, `ON DELETE SET NULL`), title, description,
  `imageKey` (S3), `imageUrl` (NOT NULL, permanent public URL), `thumbnailUrl`, `width`, `height`,
  `takenAt`. Listing is ordered by `coalesce(takenAt, createdAt) DESC`.

Photos are private data owned by a user: the gateway resolves the caller from the JWT and treats
someone else's album/photo as **not found** on update/delete.

## Gateway endpoints

### Albums — `/api/photo/albums`

| Method | Path | Description |
|---|---|---|
| POST | `/` | Create an album owned by the current user |
| GET | `/{id}` | Album with `photoCount` |
| GET | `/` | Page of albums; `ownerId` defaults to the caller; `page`, `size`, `titleLike` |
| PUT | `/{id}` | Partial update (owner only) |
| DELETE | `/{id}` | Delete album (owner only); its photos remain with `albumId = null` |

### Photos — `/api/photo/photos`

| Method | Path | Description |
|---|---|---|
| POST | `/upload-url?contentType=image/jpeg` | Presigned PUT URL + permanent `publicUrl` |
| POST | `/` | Create a photo owned by the current user; auto-generates the thumbnail |
| GET | `/{id}` | Photo by id |
| GET | `/` | Page of photos; `ownerId` defaults to the caller; `albumId`, `titleLike` |
| PUT | `/{id}` | Partial update (owner only); replaced image files are removed from S3 |
| DELETE | `/{id}` | Delete photo (owner only) and its image from S3 |
| POST | `/{id}/thumbnail` | Regenerate the thumbnail from the uploaded image |

Create body:

```json
{
  "albumId": 1,
  "title": "Colosseum",
  "description": "Rome, 2024",
  "imageKey": "photo/7/uuid.jpg",
  "imageUrl": "http://<s3-host>:8333/media/photo/7/uuid.jpg",
  "width": 4032,
  "height": 3024,
  "takenAt": "2024-05-12T18:30:00"
}
```

`imageUrl` is required. When `imageKey` is set, the gateway runs two `PROCESS_IMAGE` calls in
`media-service`: the original is recompressed to a max edge of 2048px (`imageUrl`/`imageKey` are
replaced with that copy and the upload is deleted), and unless `thumbnailUrl` is supplied, a square
640×640 preview is stored under `photo/thumbnails/` and saved as `thumbnailUrl`.

## Thumbnail pipeline

1. `POST /api/photo/photos/upload-url?contentType=image/jpeg` → `{ key, uploadUrl, publicUrl }`.
2. `PUT` the image bytes to `uploadUrl` with `Content-Type: image/jpeg`.
3. `POST /api/photo/photos` with `imageKey = key` and `imageUrl = publicUrl`.
   The thumbnail is generated during this call; when generation fails the photo is still created
   without a thumbnail and the failure is logged.
4. `thumbnailUrl` can be rebuilt later with `POST /api/photo/photos/{id}/thumbnail`.

Image processing runs in `media-service` (Java ImageIO; transparent PNGs are composited over
white, output is JPEG). Nothing is proxied through the gateway or this service.

## Storage

Photos use `photo/` keys. `seaweedfs/s3.json` contains an anonymous identity with
`Read:media/photo/*`, so `imageUrl` and `thumbnailUrl` work directly in `<img src>` without
credentials; audio and video stay private. The presigned upload URL itself is issued by
`media-service` and expires in 30 minutes.

## Kafka contract

Requests are the sealed `PhotoRequest` hierarchy from `common-dto` (`action` type ids such as
`ALBUM_CREATE`, `PHOTO_GET_ALL`); responses are the flat sealed `PhotoResponse` hierarchy
(`responseType` ids `ALBUM`, `PHOTO`, `PAGE`, `DELETED`, `ERROR`). Errors map to `NOT_FOUND`
(404) / `BAD_REQUEST` (400); a missing reply becomes `TIMEOUT` (408) in the gateway.

## Docker

`photo-service/Dockerfile` builds `:photo-service:quarkusBuild` and runs the fast-jar with
`Xmx200m`, logging to `/var/log/photo-service`. It depends on `photo-db` and `broker` health
checks and joins `photo-network` + `broker-network`.

```bash
docker compose up -d --build photo-db photo-service
```
