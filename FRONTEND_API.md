# VPC Gateway API — для React-фронтенда

Документ описывает все публичные эндпоинты `gateway-service`, форматы запросов/ответов и последовательности вызовов для логина, регистрации, работы с музыкой, видео и фото (включая загрузку медиа и стриминг из S3).

## 1. База

- Базовый URL (dev): `http://localhost:8080` (порт из `GATEWAY_SERVICE_SERVER_PORT` в `.env`).
- Все запросы и ответы — `application/json`.
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`, OpenAPI JSON: `http://localhost:8080/v3/api-docs`.
- CORS: разрешены любые origin, методы `GET/POST/PUT/DELETE/OPTIONS/PATCH`, любые заголовки, `credentials: true`. Фронт может ходить напрямую с `localhost:5173` и т.п.
- S3 (SeaweedFS, `http://localhost:8333`) теперь тоже отдаёт CORS-заголовки (`Access-Control-Allow-Origin: *`, все методы/заголовки, preflight `OPTIONS` обрабатывается). Браузер может грузить медиа напрямую в S3 и читать его без проксирования через gateway.

### Авторизация

- JWT передаётся заголовком `Authorization: Bearer <accessToken>`.
- Токен живёт **60 дней**, выпускается при `register` и `login`.
- Публичные эндпоинты (без токена): `POST /api/auth/register`, `POST /api/auth/login`, `/swagger-ui/**`, `/v3/api-docs/**`, `/actuator/**`.
- Всё остальное, включая чтение музыки, требует валидный токен.
- Бэкенд также умеет читать токен из cookie с именем `token`, но **cookie не выставляется** — используйте `Authorization` + `localStorage`/`sessionStorage`.
- Если отправлен невалидный/просроченный токен, будет **401 даже на публичных эндпоинтах** (фильтр срабатывает раньше). Поэтому: на любой 401 — удалить токен из хранилища.

Ответ 401 (тело):

```json
{
  "timestamp": "2026-12-08T10:00:00",
  "status": 401,
  "error": "Unauthorized",
  "message": "Invalid or expired token",
  "path": ""
}
```

### Общие коды ошибок

| Код | Когда |
|-----|-------|
| 400 | Невалидные данные / bad credentials / неизвестные поля |
| 401 | Нет токена или токен невалиден (на защищённых эндпоинтах) |
| 404 | Сущность не найдена |
| 409 | Дубликат (username/email/название) |
| 504 | Внутренний сервис (user/music/video/photo) не ответил за 6 с |
| 504 | media-service не ответил за 45 с на обработке изображения/постера (`ffmpeg`/ImageIO) |
| 500 | Внутренняя ошибка |

Важно: у `login`/`register` **тело ошибки пустое** — только статус. Нельзя отличить «нет пользователя» от «неверный пароль» (оба 400).

---

## 2. Форматы ответов музыки

Все `/api/bands|genres|musicians|collections|tracks` возвращают один из трёх конвертов (поле `responseType`):

### Одиночная сущность

```json
{
  "responseType": "SINGLE",
  "entity": "TRACK",
  "requestId": "5f0c...",
  "id": 1,
  "...": "поля сущности",
  "responseCode": "OK",
  "dateTime": "2026-12-08T10:15:30.123"
}
```

`entity`: `BAND | TRACK | GENRE | MUSICIAN | COLLECTION | DELETED`.

### Страница

```json
{
  "responseType": "PAGE",
  "requestId": "5f0c...",
  "content": [ { "responseType": "SINGLE", "entity": "TRACK", "...": "..." } ],
  "page": 0,
  "size": 20,
  "totalElements": 42,
  "totalPages": 3,
  "responseCode": "OK",
  "dateTime": "2026-12-08T10:15:30.123"
}
```

### Ошибка

```json
{
  "responseType": "ERROR",
  "requestId": "5f0c...",
  "responseCode": "NOT_FOUND",
  "message": null,
  "dateTime": "2026-12-08T10:15:30.123"
}
```

`responseCode`: `OK | BAD_REQUEST | NOT_FOUND | ALREADY_EXISTS | TIMEOUT` и дублирует HTTP-статус. `message` у ошибок music-сервиса обычно `null` — ориентируйтесь на `responseCode`.

`responseType` и `entity` — служебные поля Jackson-полиморфизма, можно их игнорировать.

Даты: `dateTime/createdAt/updatedAt` — ISO-8601 без зоны (`2026-12-08T10:15:30.123`), у пользователей — с offset.

Pagination: `page` с 0, `size` по умолчанию 20.

Partial update (`PUT`): передавайте **только изменяемые поля**. Поля, отсутствующие в теле, не меняются. Поля со значением `null` отбрасываются (DTO помечены `@JsonInclude(NON_NULL)`) — «обнулить» строку можно только пустой строкой `""`.

---

## 3. Auth

### POST /api/auth/register

Регистрация + сразу выдача токена.

```json
{ "username": "user", "email": "user@example.com", "password": "secret" }
```

200:

```json
{
  "id": 1,
  "username": "user",
  "email": "user@example.com",
  "avatarUrl": null,
  "role": "USER",
  "status": null,
  "createdAt": "2026-12-08T10:15:30.123+0300",
  "lastLoginAt": "2026-12-08T10:15:30.123+0300",
  "accessToken": "eyJhbGciOiJIUzI1NiJ9..."
}
```

- 409 — username или email уже заняты (пустое тело).
- 400 — невалидное тело / дубликат по БД (пустое тело).
- Серверных проверок формата email/пароля нет — валидируйте на фронте.
- `status` всегда `null` (поле-заглушка), `role` всегда `USER`.

### POST /api/auth/login

```json
{ "username": "user", "password": "secret" }
```

200 — та же структура, что у register (включая `accessToken`). Логин идёт **по username**, не по email.

- 400 — нет пользователя или неверный пароль (пустое тело).
- 504/500 — сервис недоступен.

---

## 4. Users

### GET /api/users/find?userId=1 | ?username=user

Ровно один параметр из двух, иначе 400 (пустое тело). Ответ — обёрнутый `UserResponse.Single` (не DTO!):

```json
{
  "responseType": "SINGLE",
  "requestId": "5f0c...",
  "userId": "1",
  "username": "user",
  "email": "user@example.com",
  "role": "USER",
  "accessToken": null,
  "avatarUrl": null,
  "responseCode": "OK",
  "dateTime": "2026-12-08T10:15:30.123+03:00",
  "lastLoginAt": "2026-12-08T10:15:30.123+03:00",
  "createdAt": "2026-12-01T09:00:00.000+03:00"
}
```

Обратите внимание: здесь `userId` — **строка**, а не число (в auth-ответах `id` — число).

### GET /api/users?page=0&size=20&emailLike=&usernameLike=

Страница пользователей (`responseType: "PAGE"`, элементы — такие же `Single` с `userId`-строкой). Фильтры — case-insensitive подстрока.

### PUT /api/users/{userId}

Разрешённые поля: `username`, `email`, `password`, `avatarUrl`, `role`.

```json
{ "email": "new@example.com", "avatarUrl": "https://cdn/avatar.png" }
```

200 — обновлённый `Single` (без токена). 404 — нет пользователя, 409 — username/email заняты.

400 с телом при неизвестных полях:

```json
{
  "responseType": "ERROR",
  "requestId": null,
  "responseCode": "BAD_REQUEST",
  "message": "Unknown fields: [foo]",
  "dateTime": "..."
}
```

⚠️ Сервер сейчас не проверяет, что пользователь редактирует **себя**: любой авторизованный может изменить любого и даже выдать себе `role: "ADMIN"`. Не выводите редактирование чужих профилей в UI; на бэке это нужно чинить.

Роли: `USER | MODERATOR | ADMIN`. Роли пока **не ограничивают** доступ к эндпоинтам — только отображаются в UI.

---

## 5. Music

### 5.1 Bands — `/api/bands`

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/bands` | Создать |
| GET | `/api/bands/{id}` | По id |
| GET | `/api/bands?page&size&nameLike&geo` | Страница (`nameLike` — подстрока, `geo` — точное совпадение, напр. `SE`) |
| PUT | `/api/bands/{id}` | Partial update |
| DELETE | `/api/bands/{id}` | Удалить |

Create/Update body (`name` обязателен при создании, уникален; списки id заменяются целиком, несуществующие id игнорируются):

```json
{
  "name": "Opeth",
  "description": "Swedish progressive metal band",
  "geo": "SE",
  "imageUrl": "https://cdn/band.png",
  "musicianIds": [1, 2],
  "genreIds": [3]
}
```

Ответ `BAND`:

```json
{
  "responseType": "SINGLE", "entity": "BAND",
  "id": 1, "name": "Opeth", "description": "...", "geo": "SE",
  "imageUrl": "...", "musicianIds": [1, 2], "genreIds": [3],
  "createdAt": "...", "updatedAt": "...",
  "responseCode": "OK", "dateTime": "..."
}
```

Состав группы и жанры задаются со стороны группы: `musicianIds`/`genreIds` в `POST`/`PUT /api/bands`. Пустой массив очищает связь.

### 5.2 Genres — `/api/genres`

| Метод | Путь |
|-------|------|
| POST | `/api/genres` |
| GET | `/api/genres/{id}` |
| GET | `/api/genres?page&size&titleLike` |
| PUT | `/api/genres/{id}` |
| DELETE | `/api/genres/{id}` |

Body: `{ "title": "Progressive Metal", "description": "..." }`. `title` уникален (409). Поля `GENRE`: `id, title, description, createdAt, updatedAt`.

### 5.3 Musicians — `/api/musicians`

| Метод | Путь |
|-------|------|
| POST | `/api/musicians` |
| GET | `/api/musicians/{id}` |
| GET | `/api/musicians?page&size&nameLike&bandId` |
| PUT | `/api/musicians/{id}` |
| DELETE | `/api/musicians/{id}` |

Body: `{ "name": "Mikael Akerfeldt", "imageUrl": "...", "birthDate": "1974-04-17" }` (`birthDate` — `YYYY-MM-DD`). Поля `MUSICIAN`: `id, name, imageUrl, birthDate, bandIds, createdAt, updatedAt`.

⚠️ `bandIds` у музыканта — только для чтения; связи задаются со стороны группы (`musicianIds` в `PUT /api/bands/{id}`). `bandId` в списке фильтрует по существующим связям.

### 5.4 Collections (альбомы/EP/демо) — `/api/collections`

| Метод | Путь |
|-------|------|
| POST | `/api/collections` |
| GET | `/api/collections/{id}` |
| GET | `/api/collections?page&size&titleLike&collectionType` |
| PUT | `/api/collections/{id}` |
| DELETE | `/api/collections/{id}` |

Body:

```json
{
  "title": "Deliverance",
  "description": "Studio album, 2002",
  "imageUrl": "https://cdn/cover.png",
  "collectionType": "ALBUM",
  "trackIds": [1, 2, 3]
}
```

`collectionType`: `ALBUM | SINGLE_OR_EP | DEMO_ALBUM` (невалидное значение → 400). `trackIds` в update **заменяет** список целиком; пустой массив очищает. Несуществующие id молча игнорируются.

Поля `COLLECTION`: `id, title, description, imageUrl, collectionType, trackIds, createdAt, updatedAt`.

### Экспорт релиза в ZIP

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/collections/{id}/export` | Запускает фоновую сборку архива, отвечает `202` со статусом |
| GET | `/api/collections/{id}/export` | Статус сборки; когда `READY` — presigned `archiveUrl` |

`POST` собирает все треки релиза, у которых загружено аудио: каждый файл перемуксовывается без перекодирования (бит-в-бит) с тегами `title`, `artist`, `album`, `album_artist`, `track`, `genre`, `date` и упаковывается в `<название релиза>.zip`. Имя файла внутри — `Группа - Песня.<исходное расширение>` (mp3 остаётся mp3, flac — flac и т.д.). Порядок — по id треков.

Ответ (`POST` и `GET`):

```json
{
  "state": "PROCESSING",
  "archiveUrl": null,
  "progress": 40,
  "message": "4 of 10 tracks packed"
}
```

`state`: `NONE | PROCESSING | READY | FAILED`. Пока `PROCESSING` — опрашивайте раз в 3–5 с; `progress` — проценты. Когда `READY`, `archiveUrl` — presigned GET-ссылка (живёт ~30 минут, скачивание по прямой ссылке из S3). `FAILED` — текст причины в `message`. Пустой релиз (нет аудио) → `400`. Повторный `POST` пересобирает архив (старые архивы удаляются).

### 5.5 Tracks — `/api/tracks`

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/tracks` | Создать трек |
| GET | `/api/tracks/{id}` | По id |
| GET | `/api/tracks?page&size&titleLike&bandId&genreId&musicianId` | Страница |
| PUT | `/api/tracks/{id}` | Partial update |
| DELETE | `/api/tracks/{id}` | Удалить (аудио и субтитры удаляются из S3) |
| POST | `/api/tracks/{id}/upload-url?contentType=audio/mpeg&withSubtitles=false` | Presigned URL на загрузку аудио (`audio/*`) или видео (`video/*`); субтитры — по флагу |
| PUT | `/api/tracks/{id}/media` | Прикрепить/заменить медиа после загрузки (старые файлы удаляются из S3) |
| GET | `/api/tracks/{id}/stream-url` | Presigned URL на стриминг медиа (+ субтитры, если загружены) |

Create body:

```json
{
  "title": "Deliverance",
  "bandIds": [1],
  "collectionIds": [10],
  "genreIds": [3, 5]
}
```

`duration` при создании **не передаётся** (и `null` тоже) — после загрузки файла `PUT /api/tracks/{id}/media` сам определит длительность и запишет её в трек.

`trackPathId` можно не передавать — создаётся «черновик» без аудио, файл прикрепляется после загрузки (раздел 8).

Update body (все поля опциональны): `title`, `trackPathId`, `subtitlePathId`, `duration`, `bandIds`, `collectionIds`, `genreIds` (списки заменяются целиком).

Поля `TRACK`:

```json
{
  "responseType": "SINGLE", "entity": "TRACK",
  "id": 1, "title": "Deliverance",
  "trackPathId": "music/1/8f1c.mp3", "subtitlePathId": "music/1/8f1c.vtt",
  "duration": 825,
  "bandIds": [1], "collectionIds": [10], "genreIds": [3, 5],
  "createdAt": "...", "updatedAt": "...",
  "responseCode": "OK", "dateTime": "..."
}
```

DELETE → 200:

```json
{
  "responseType": "SINGLE", "entity": "DELETED",
  "requestId": "...", "id": 1, "deletedEntity": "TRACK",
  "description": null, "responseCode": "OK", "dateTime": "..."
}
```

---

## 6. Мои плейлисты и лайки — `/api/me`

Все эндпоинты требуют JWT; пользователь берётся из токена (чужой id в теле не передаётся). Конверты ответов — те же `SINGLE` / `PAGE` / `ERROR` с `entity: "PLAYLIST"`.

Дефолтный плейлист **«Liked Songs»** (`isDefault: true`) создаётся автоматически при первом обращении к списку или лайкам. Удалить его нельзя (400).

| Метод | Путь | Описание |
|-------|------|----------|
| GET | `/api/me/playlists` | `PAGE` моих плейлистов (без треков, с `trackCount`), дефолтный первым |
| POST | `/api/me/playlists` | Создать: `{ "title": "...", "description": "...", "imageUrl": "..." }` |
| GET | `/api/me/playlists/{id}` | Плейлист **со встроенными треками** в порядке воспроизведения |
| PUT | `/api/me/playlists/{id}` | Partial update: `title`, `description`, `imageUrl` |
| DELETE | `/api/me/playlists/{id}` | Удалить (дефолтный — 400) |
| POST | `/api/me/playlists/{id}/tracks` | `{ "trackId": 42, "position": 0 }` — `position` = индекс вставки, без него — в конец; идемпотентно |
| DELETE | `/api/me/playlists/{id}/tracks/{trackId}` | Убрать трек |
| PATCH | `/api/me/playlists/{id}/tracks/{trackId}` | `{ "position": 3 }` — перенос на 0-based позицию |
| GET | `/api/me/likes` | Дефолтный плейлист с треками |
| PUT | `/api/me/likes/{trackId}` | Лайк (идемпотентно), возвращает дефолтный плейлист |
| DELETE | `/api/me/likes/{trackId}` | Анлайк (идемпотентно), возвращает дефолтный плейлист |

Поля `PLAYLIST`:

```json
{
  "responseType": "SINGLE", "entity": "PLAYLIST", "requestId": "...",
  "id": 5, "ownerId": 7, "title": "Road trip", "description": null,
  "imageUrl": null, "isDefault": false, "trackCount": 12,
  "tracks": [ { "responseType": "SINGLE", "entity": "TRACK", "id": 42, "...": "..." } ],
  "createdAt": "...", "updatedAt": "...", "responseCode": "OK", "dateTime": "..."
}
```

- В списке `GET /api/me/playlists` поле `tracks` пустое — полный состав только у `GET /api/me/playlists/{id}` и `/api/me/likes`.
- `trackCount` актуален всегда.
- Чужой плейлист (не ваш) → 404.
- Изменения позиций/состава возвращают обновлённый плейлист целиком — UI можно перерисовывать без доп. запросов.
- Позиции хранятся разреженно (шаг 1024), перестановка трека — один UPDATE; перенумерация случается редко и прозрачна для клиента.

---

## 7. Синхронизация воспроизведения (телефон ↔ ПК)

Состояние — «последний писатель побеждает». Очередь хранится как список id треков; метаданные клиент берёт из своего кеша/плейлиста.

### GET /api/me/playback-state

200 — конверт `PLAYBACK_STATE` (**не** `MusicResponse`):

```json
{
  "responseType": "PLAYBACK_STATE",
  "requestId": "...",
  "userId": "7",
  "trackId": 42,
  "positionMs": 15230,
  "queue": [1, 5, 42, 9],
  "queueIndex": 2,
  "repeatMode": "OFF",
  "shuffle": false,
  "updatedAt": "2026-12-09T12:30:00.000+03:00",
  "responseCode": "OK",
  "dateTime": "..."
}
```

Пустое состояние (ещё ничего не сохранялось): `trackId: null`, `positionMs: 0`, `queue: []`.

### PUT /api/me/playback-state

```json
{
  "trackId": 42,
  "positionMs": 15230,
  "queue": [1, 5, 42, 9],
  "queueIndex": 2,
  "repeatMode": "OFF",
  "shuffle": false
}
```

Все поля опциональны; ответ — сохранённый `PLAYBACK_STATE`.

Рекомендуемый протокол на клиенте:

1. При старте — `GET`; есть `trackId` → восстановить очередь, текущий трек и позицию (`currentTime = positionMs / 1000`).
2. Во время игры — `PUT` раз в 5–10 секунд, а также при смене трека, паузе, stop, закрытии вкладки (`navigator.sendBeacon`/`keepalive`).
3. `repeatMode`: `OFF | ONE | ALL`.

Субтитры синхронизировать отдельно не нужно: WebVTT привязан к времени медиа, поэтому восстановление `positionMs` автоматически восстанавливает и текст.

---

## 8. Загрузка медиа (S3 presigned URLs): аудио, видео, субтитры, изображения

Файлы **не проходят через gateway** — браузер грузит их напрямую в S3 (SeaweedFS). К треку можно прикрепить аудио или видео; субтитры (WebVTT) опциональны — с текстом или без.

### Шаг 1. Создать трек-черновик

`POST /api/tracks` → получить `id`.

### Шаг 2. Получить ссылки

`POST /api/tracks/{id}/upload-url?contentType=audio/mpeg&withSubtitles=false`

- `contentType` — MIME загружаемого файла. Аудио: `audio/mpeg` (mp3), `audio/mp4` (m4a), `audio/flac`, `audio/x-flac`, `audio/wav`, `audio/ogg`. Видео: `video/mp4`, `video/webm`. По префиксу `video/` выбирается медиа-тип VIDEO, иначе MUSIC; неизвестный тип → расширение `.bin`.
- `withSubtitles=true` — дополнительно выдаётся пара ссылок на субтитры (`.vtt`, строго `text/vtt`). Работает и для аудио, и для видео. По умолчанию `false` — загрузка без текста.

200 (обычный JSON, **без** конверта `responseType`):

```json
{
  "audioKey": "music/1/5b0f3e2a-....mp3",
  "audioUploadUrl": "http://localhost:8333/media/music/1/5b0f3e2a-....mp3?X-Amz-Algorithm=...",
  "audioContentType": "audio/mpeg",
  "subtitlesKey": null,
  "subtitlesUploadUrl": null,
  "expiresIn": 1800
}
```

При `withSubtitles=true` поля `subtitlesKey`/`subtitlesUploadUrl` заполнены.

Хост в ссылках (`localhost:8333` в примерах) задаётся сервером и может отличаться по типам медиа: музыка — `S3_PUBLIC_ENDPOINT_AUDIO`, видео — `S3_PUBLIC_ENDPOINT_VIDEO`, изображения — `S3_PUBLIC_ENDPOINT_IMAGE` (пустой параметр = общий `S3_PUBLIC_ENDPOINT`). Никогда не собирайте URL вручную — берите готовые из ответов.

Ошибки: 404 — трек не найден (тело — `MusicResponse.ErrorResponse`), 504/500 — пустое тело. Ошибка media-сервиса приходит телом `MediaResponse` (`{ requestId, responseCode, urls: [], message }`).

### Шаг 3. Загрузить файлы напрямую в S3

```ts
await fetch(res.audioUploadUrl, {
  method: 'PUT',
  headers: { 'Content-Type': res.audioContentType }, // ОБЯЗАТЕЛЬНО ровно этот тип!
  body: audioFile,
});

await fetch(res.subtitlesUploadUrl, {
  method: 'PUT',
  headers: { 'Content-Type': 'text/vtt' },            // подписано именно так
  body: subtitleVttText,                              // содержимое WebVTT, начинается с "WEBVTT"
});
```

- `Content-Type` входит в подпись URL: любой другой/отсутствующий заголовок → `SignatureDoesNotMatch` (403 от S3). Для аудио отправляйте `audioContentType` из ответа, для субтитров — строго `text/vtt`.
- **CORS уже настроен на S3-сервере** (`-s3.allowedOrigins=*`): никаких заголовков со стороны фронта добавлять не нужно, cookie/credentials не используйте. `PUT` с заголовком `Content-Type` триггерит preflight `OPTIONS` — сервер отвечает на него сам.
- Ссылки на S3 **не требуют** `Authorization` — токен JWT нужен только для `/api/*` на gateway. Не пробрасывайте `Authorization` на `localhost:8333`: он попадёт в CORS-preflight и ничего не добавит.
- Если браузер пишет `Cross-Origin Request Blocked ... (Reason: CORS request did not succeed)` со статусом `(null)` — **это не CORS, а недоступный хост в URL**. В частности, URL с `localhost:8333` при бэкенде на другом сервере указывает на сам компьютер пользователя, где S3 не слушает. На сервере `S3_PUBLIC_ENDPOINT` должен быть `http://<ip-сервера>:8333` (в `.env`), после смены — пересоздать `media-service`.
- Если ответ приходит, но без `Access-Control-Allow-Origin` — значит, запущен старый образ SeaweedFS; пересоздайте контейнер (`docker compose pull seaweedfs && docker compose up -d --force-recreate seaweedfs`).
- `audioUploadUrl`/`subtitlesUploadUrl` — **только для `PUT`-загрузки** (в их подписи есть `content-type`). Для воспроизведения всегда берите URL из `GET /api/tracks/{id}/stream-url` — он подписан под `GET` и подходит для `<audio>/<video>/<track>`. При попытке сыграть upload-URL будет `403 SignatureDoesNotMatch`.
- Субтитры ожидаются в формате **WebVTT** (ключ всегда `.vtt`).
- Ссылки живут 30 минут (`expiresIn` в секундах). Если истекли — запросите новые (ключи при этом будут новые).
- Ключи уникальны для каждого вызова: неиспользованные ссылки оставляют «осиротевшие» объекты в бакете, очистки нет — запрашивайте ссылки один раз непосредственно перед загрузкой.

### Шаг 4. Прикрепить файлы к треку

`PUT /api/tracks/{id}/media`:

```json
{
  "audioKey": "music/1/5b0f3e2a-....mp3",
  "subtitleKey": "music/1/7d1c9a44-....vtt",
  "duration": 825
}
```

- `audioKey` обязателен; `subtitleKey` можно не передавать или поставить `null` — трек будет без субтитров (прежние субтитры удаляются из S3).
- `duration` можно **не передавать**: после загрузки audioKey сервер сам определит длительность (media-service читает файл из S3 через ffprobe) и обновит `duration` у трека. Если передать — сохранится присланное значение (полезно, если хотите переопределить).
- `duration` в ответе трека появляется сразу после этого вызова; до него (у черновика) — `0`.
- **Сжатие без потерь**: если прикреплён несжатый `audio/wav` или `audio/aiff`, media-service в фоне перекодирует его в FLAC (PCM сохраняется бит-в-бит) и сам подменит ключ трека — обычно за несколько секунд. `PUT /media` сразу возвращает исходный ключ; после обработки `trackPathId` (в `GET /api/tracks/{id}` и `stream-url`) станет `music/<id>/<uuid>.flac`, исходный `.wav` удаляется из S3. Уже сжатые форматы (`mp3`, `m4a`, `ogg`, `flac`) не трогаются: пережать их «без потерь» нельзя.
- Этот же эндпоинт — способ **заменить аудио/видеофайл**: запросите новые ссылки, загрузите файл, вызовите `PUT /{id}/media` ещё раз. Ключи, которые изменились, автоматически удаляются из S3 (старый аудиофайл и/или старые субтитры).
- Прикрепить ключи можно и через `PUT /api/tracks/{id}` (`trackPathId`/`subtitlePathId`), но тогда старые объекты останутся в бакете.

### Стриминг

`GET /api/tracks/{id}/stream-url`

200:

```json
{
  "audioUrl": "http://localhost:8333/media/music/1/....mp3?X-Amz-Algorithm=...",
  "subtitlesUrl": "http://localhost:8333/media/music/1/....vtt?X-Amz-Algorithm=...",
  "expiresIn": 1800
}
```

- 404 (`MusicResponse.ErrorResponse`) — трека нет или у трека не загружено аудио/видео (`"message": "Track 1 has no uploaded audio"`).
- `audioUrl` — ссылка на аудио или видеофайл (тип определяется по расширению ключа); `subtitlesUrl` — `null`, если субтитры не загружены.
- URL можно отдавать прямо в `<audio src>` / `<video src>` / `<track src>`: S3 поддерживает HTTP Range (seek работает без проксирования) и CORS-заголовки на `GET`, так что кросс-доменное воспроизведение с `localhost:5173` разрешено. Ссылки истекают — перезапрашивайте перед долгим воспроизведением/после паузы дольше TTL.
- `DELETE /api/tracks/{id}` удаляет и запись, и её аудио/видео/субтитры из S3 (ошибка удаления медиа только логируется — трек к этому моменту уже удалён).

### Изображения: аватары, фото групп/артистов, обложки плейлистов и релизов

Любая картинка грузится тем же способом: gateway выдаёт presigned `PUT` и **постоянный** `publicUrl`.

`POST /api/media/photos/upload-url?contentType=image/jpeg` (нужен `Authorization: Bearer`, иначе 401)

- `contentType`: `image/jpeg`, `image/png` или `image/webp`. Не `image/*` → 400 `{ "message": "contentType must be an image/* MIME type" }`.
- Один эндпоинт для всех сущностей: уникальный ключ генерируется на каждый вызов, `objectId` в ключе — id текущего пользователя.

200:

```json
{
  "key": "photo/5/2f9c6d1e-....jpg",
  "uploadUrl": "http://<s3-host>:8333/media/photo/5/2f9c6d1e-....jpg?X-Amz-Algorithm=...",
  "publicUrl": "http://<s3-host>:8333/media/photo/5/2f9c6d1e-....jpg",
  "contentType": "image/jpeg",
  "expiresIn": 1800
}
```

Загрузка — как у аудио: `PUT uploadUrl` с заголовком `Content-Type` **ровно** из ответа, без `Authorization`. `uploadUrl` живёт 30 минут. После загрузки сохраните `publicUrl` в поле сущности:

| Сущность | Куда сохранять `publicUrl` |
|----------|----------------------------|
| Пользователь (аватар) | `PUT /api/users/{userId}` → `{ "avatarUrl": "<publicUrl>" }` |
| Группа (бэнд) | `PUT /api/bands/{id}` → `{ "imageUrl": "<publicUrl>" }` |
| Артист/музыкант | `PUT /api/musicians/{id}` → `{ "imageUrl": "<publicUrl>" }` |
| Плейлист | `PUT /api/me/playlists/{id}` → `{ "imageUrl": "<publicUrl>" }` |
| Релиз (коллекция) | `PUT /api/collections/{id}` → `{ "imageUrl": "<publicUrl>" }` |

- `publicUrl` постоянный (не истекает) и читается анонимно — его можно сразу ставить в `<img src>`; CORS на S3 включён.
- Это единственное исключение из правила «не собирайте URL вручную»: для картинок берите готовый `publicUrl` из ответа, а не обрезайте query у `uploadUrl`.
- Замена фото: загрузите новую картинку и перезапишите поле. Старый объект остаётся в бакете — очистки нет (не грузите лишние варианты «на всякий случай»).

**Сжатие под размер отображения.** Сразу после `PUT` попросите сервер перекодировать картинку:

`POST /api/media/images/process?key=<imageKey>&preset=cover&deleteSource=true`

| `preset` | Размер | Для чего |
|----------|--------|----------|
| `avatar` | 512×512, центр-кроп | аватары пользователей, групп и музыкантов (круглые) |
| `cover` | 1024×1024, центр-кроп | обложки релизов, плейлистов, фотоальбомов |
| `poster` | 600×900, центр-кроп | постеры фильмов, сериалов и сезонов (2:3) |
| `backdrop` | 1600×900, центр-кроп | фоны страниц фильма/сериала (16:9) |
| `thumb` | 640×640, центр-кроп | квадратные превью фотогалереи |
| `photo` | max 2048 px, без кропа | полноэкранный просмотр фото |

Ответ: `{ "key", "url", "publicUrl", "expiresIn", "width", "height" }`. Сохраняйте `publicUrl`, а не исходный. `deleteSource=true` удаляет загруженный оригинал (вызывайте только после успешного ответа). JPEG-качество — `media.image.jpeg-quality` (по умолчанию 0.85). ImageIO + WebP-кодек понимают JPEG/PNG/WebP/GIF/BMP; при ошибке декодирования фронт может остаться на исходном `publicUrl`.
- Старое имя эндпоинта `POST /api/media/thumbnails?key=...` работает как `preset=thumb` (без удаления оригинала).

---

## 9. Видео: фильмы, сериалы, сезоны, эпизоды, озвучки — `/api/video/*`

### 9.1 Форматы ответов

Те же конверты, что у музыки, но **без поля `entity`**: тип лежит только в `responseType`.

| `responseType` | Что это |
|----------------|---------|
| `MOVIE` | фильм |
| `SERIES` | сериал (со сводкой сезонов) |
| `SEASON` | сезон |
| `EPISODE` | эпизод |
| `VOICEOVER` | озвучка |
| `RATING` | результат оценки |
| `PAGE` | страница; `content` — массив таких же объектов |
| `DELETED` | результат удаления |
| `ERROR` | ошибка |

`responseCode`: `OK | BAD_REQUEST | NOT_FOUND | ALREADY_EXISTS | TIMEOUT`, дублирует HTTP-статус. В отличие от музыки, `message` у ошибок видео **заполнен** (`"Episode 2 already exists in season 1"` и т.п.).

Pagination: `page` с 0, `size` по умолчанию 20. Partial update (`PUT`) — только изменяемые поля.

Пример `MOVIE`:

```json
{
  "responseType": "MOVIE",
  "requestId": "5f0c...",
  "id": 1,
  "title": "Interstellar",
  "description": null,
  "releaseYear": 2014,
  "posterUrl": "http://<s3-host>:8333/media/photo/5/....jpg",
  "backdropUrl": null,
  "videoKey": "video/1/5b0f3e2a-....mp4",
  "subtitleKey": "video/1/7d1c9a44-....vtt",
  "durationSeconds": 10140,
  "averageRating": 8.7,
  "ratingCount": 120,
  "createdAt": "2026-12-10T10:15:30.123",
  "updatedAt": "2026-12-10T10:15:30.123",
  "responseCode": "OK",
  "dateTime": "2026-12-10T10:15:30.123"
}
```

### 9.2 Фильмы — `/api/video/movies`

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/video/movies` | Создать фильм |
| GET | `/api/video/movies/{id}` | По id |
| GET | `/api/video/movies?page&size&titleLike&releaseYear` | Страница |
| PUT | `/api/video/movies/{id}` | Partial update |
| DELETE | `/api/video/movies/{id}` | Удалить фильм + видео/субтитры из S3 |
| POST | `/api/video/movies/{id}/upload-url?contentType=video/mp4&withSubtitles=true` | Presigned URL на видео и (опционально) субтитры |
| PUT | `/api/video/movies/{id}/media` | Прикрепить/заменить видео и субтитры; запускает HLS-упаковку |
| GET | `/api/video/movies/{id}/stream-url` | HLS master (или исходный файл, пока идёт упаковка) + субтитры всех озвучек |
| GET | `/api/video/movies/{id}/hls-status` | Статус HLS-упаковки: `NONE / PROCESSING / READY / FAILED` |
| POST | `/api/video/movies/{id}/poster` | Сделать постер из загруженного видео (ffmpeg) |
| PUT | `/api/video/movies/{id}/rating` | Оценить 1–10 |
| GET | `/api/video/movies/{id}/rating` | Моя оценка + средняя |

Create body (обязателен только `title`; медиа можно прикрепить позже):

```json
{
  "title": "Interstellar",
  "description": "Space, time, corn",
  "releaseYear": 2014,
  "posterUrl": "<publicUrl из /api/media/photos/upload-url>",
  "backdropUrl": null,
  "videoKey": null,
  "subtitleKey": null,
  "durationSeconds": null
}
```

Update — `title`, `description`, `releaseYear`, `posterUrl`, `backdropUrl`, `videoKey`, `subtitleKey`, `durationSeconds`.

### 9.3 Сериалы и сезоны — `/api/video/series`, `/api/video/seasons`

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/video/series` | Создать сериал: `{ title, description?, startYear?, endYear?, posterUrl?, backdropUrl? }` |
| GET | `/api/video/series/{id}` | Сериал со сводкой сезонов |
| GET | `/api/video/series?page&size&titleLike` | Страница |
| PUT | `/api/video/series/{id}` | Partial update |
| DELETE | `/api/video/series/{id}` | Удалить сериал (каскадно сезоны/эпизоды в БД) |
| GET | `/api/video/series/{id}/seasons` | Сезоны сериала |
| POST | `/api/video/seasons` | Создать сезон: `{ seriesId, number, title?, posterUrl? }` |
| GET | `/api/video/seasons/{id}` | Сезон по id |
| GET | `/api/video/seasons?seriesId=1` | Сезоны сериала (`seriesId` обязателен) |
| PUT | `/api/video/seasons/{id}` | Partial update: `number`, `title`, `posterUrl` |
| DELETE | `/api/video/seasons/{id}` | Удалить сезон (каскадно эпизоды) |

`SERIES` содержит `seasons` и `episodeCount`:

```json
{
  "responseType": "SERIES",
  "id": 3, "title": "Dark", "description": null,
  "startYear": 2017, "endYear": 2020,
  "posterUrl": "...", "backdropUrl": null,
  "seasons": [
    { "id": 10, "number": 1, "title": "Season 1", "posterUrl": null, "episodeCount": 10 }
  ],
  "episodeCount": 10,
  "responseCode": "OK", "dateTime": "..."
}
```

`SEASON` содержит `id, seriesId, number, title, posterUrl, episodeCount`.

Уникальность: `number` сезона уникален внутри сериала, `number` эпизода — внутри сезона (409 `ALREADY_EXISTS`).

### 9.4 Эпизоды — `/api/video/episodes`

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/video/episodes` | Создать эпизод |
| GET | `/api/video/episodes/{id}` | По id |
| GET | `/api/video/episodes?page&size&seasonId&seriesId&titleLike` | Страница |
| PUT | `/api/video/episodes/{id}` | Partial update (можно `seasonId`/`number`) |
| DELETE | `/api/video/episodes/{id}` | Удалить + видео/субтитры из S3 |
| POST | `/api/video/episodes/{id}/upload-url?contentType=video/mp4&withSubtitles=true` | Presigned URL |
| PUT | `/api/video/episodes/{id}/media` | Прикрепить/заменить медиа; запускает HLS-упаковку |
| GET | `/api/video/episodes/{id}/stream-url` | HLS master (или исходный файл, пока идёт упаковка) + субтитры всех озвучек |
| GET | `/api/video/episodes/{id}/hls-status` | Статус HLS-упаковки: `NONE / PROCESSING / READY / FAILED` |
| PUT | `/api/video/episodes/{id}/rating` | Оценить 1–10 |
| GET | `/api/video/episodes/{id}/rating` | Моя оценка + средняя |

Create body (`seasonId`, `number`, `title` обязательны):

```json
{
  "seasonId": 10,
  "number": 1,
  "title": "Secrets",
  "description": null,
  "videoKey": null,
  "subtitleKey": null,
  "durationSeconds": null
}
```

`EPISODE` содержит `id, seasonId, seriesId, number, title, description, videoKey, subtitleKey, durationSeconds, averageRating, ratingCount`.

### 9.5 Озвучки — `/api/video/voiceovers`

Озвучка привязана ровно к одному фильму **или** эпизоду и может нести полное видео либо только аудио-дорожку, плюс свои субтитры.

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/video/voiceovers` | Создать `{ movieId XOR episodeId, name, language?, videoKey?, audioKey?, subtitleKey? }` |
| GET | `/api/video/voiceovers/{id}` | По id |
| GET | `/api/video/voiceovers?movieId=1` или `?episodeId=2` | Список озвучек целиком (без пагинации) |
| PUT | `/api/video/voiceovers/{id}` | Partial update: `name`, `language`, `videoKey`, `audioKey`, `subtitleKey` |
| DELETE | `/api/video/voiceovers/{id}` | Удалить + медиа из S3 |
| POST | `/api/video/voiceovers/{id}/upload-url?contentType=audio/mpeg&withSubtitles=true` | `audio/*` — аудио-дорожка, `video/*` — полное видео |
| PUT | `/api/video/voiceovers/{id}/media` | `{ videoKey? | audioKey?, subtitleKey? }` |
| GET | `/api/video/voiceovers/{id}/stream-url` | Presigned URL на медиа озвучки |

- Ровно один из `movieId` / `episodeId`: оба или ни одного → 400.
- `name` обязателен; `language` — свободная строка (`"ru"`, `"en"`).
- `GET` списка без `movieId`/`episodeId` → 400.

### 9.5.1 Субтитры — `/api/video/subtitles`

Переводы субтитров живут **отдельно от озвучек**: один и тот же перевод можно смотреть с любой дорожкой. Привязаны ровно к одному фильму или эпизоду.

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/video/subtitles` | Создать `{ movieId XOR episodeId, name, language?, subtitleKey? }` |
| GET | `/api/video/subtitles/{id}` | По id |
| GET | `/api/video/subtitles?movieId=1` или `?episodeId=2` | Список переводов (без пагинации) |
| PUT | `/api/video/subtitles/{id}` | Partial update: `name`, `language`, `subtitleKey` |
| DELETE | `/api/video/subtitles/{id}` | Удалить запись и её `.vtt` из S3 |
| POST | `/api/video/subtitles/{id}/upload-url` | Presigned URL на загрузку `.vtt` |
| PUT | `/api/video/subtitles/{id}/media` | Привязать/заменить файл: `{ subtitleKey }` |

- `name` обязателен (это подпись в плеере, например `"English (SDH)"`), `language` — свободная строка для `srclang`.
- `subtitleKey` при создании можно не передавать: сначала `POST /api/video/subtitles` (получаете `id`), потом `POST .../{id}/upload-url`, `PUT` файла в S3, `PUT .../{id}/media` с ключом. Ровно так же, как у треков.
- Заменённый файл при `PUT .../media` удаляется из S3.
- Ответ — `SUBTITLE`: `{ responseType, requestId, id, movieId, episodeId, name, language, subtitleKey, createdAt, updatedAt, responseCode, dateTime }`.

Все эти переводы попадут в `subtitles[]` у `GET .../stream-url` вместе с легаси-субтитрами озвучек (дедуп по ключу).

### 9.6 Загрузка видео и субтитров

Аналогично трекам: черновик → presigned URL → `PUT` в S3 → `PUT .../media`.

`POST /api/video/movies/{id}/upload-url?contentType=video/mp4&withSubtitles=true` (или эпизод):

```json
{
  "videoKey": "video/1/5b0f3e2a-....mp4",
  "videoUploadUrl": "http://<s3-host>:8333/media/video/1/5b0f3e2a-....mp4?X-Amz-...",
  "videoContentType": "video/mp4",
  "subtitlesKey": "video/1/7d1c9a44-....vtt",
  "subtitlesUploadUrl": "http://<s3-host>:8333/media/video/1/7d1c9a44-....vtt?X-Amz-...",
  "expiresIn": 1800
}
```

- `contentType` обязан быть `video/*` (иначе 400). Для субтитров — `withSubtitles=true`, `PUT` с `Content-Type: text/vtt`.
- Для озвучки тот же эндпоинт у `/api/video/voiceovers/{id}/upload-url`; при `audio/*` ответ содержит `"mediaType": "AUDIO"`, ключ в `key`, ссылка в `uploadUrl` (единая форма, не `audioKey/audioUploadUrl`).
- Затем `PUT /api/video/movies/{id}/media`:

```json
{ "videoKey": "video/1/....mp4", "subtitleKey": "video/1/....vtt", "duration": 10140 }
```

`duration` можно не передавать — сервер определит через `ffprobe`. Заменённые видео/субтитры удаляются из S3.
- Озвучка: `PUT /api/video/voiceovers/{id}/media` с `videoKey` **или** `audioKey` и `subtitleKey`.
- **После `PUT .../media` сервер запускает фоновую HLS-упаковку.** Ответ приходит сразу, исходный файл ещё существует. Прогресс — через `GET .../hls-status`; фронт может опрашивать раз в 10–15 с или просто показать «готовится к просмотру». Когда `READY`, исходник удаляется (экономия места), а `stream-url` начинает отдавать HLS.
- Стриминг: `GET /api/video/movies/{id}/stream-url`. Пока `hlsStatus != READY` — легаси-поля `videoUrl`/`subtitlesUrl` (обычный файл, Range/seek работает). После — `masterUrl` (публичный HLS master) и `subtitles` (все переводы озвучек). У озвучки эндпоинт прежний, поле `mediaUrl`.

### 9.7 Постеры и изображения

- Постер/фон — обычная картинка: `POST /api/media/photos/upload-url?contentType=image/jpeg` → `PUT` в S3 → `POST /api/media/images/process?key=<imageKey>&preset=poster|backdrop&deleteSource=true` → сохранить полученный `publicUrl` в `posterUrl`/`backdropUrl` при создании/обновлении.
- Пресеты и размеры — в разделе «Изображения» выше; `POST /api/media/thumbnails?key=<imageKey>` остался как `preset=thumb`.
- Сделать постер из самого фильма: `POST /api/video/movies/{id}/poster` — вызов синхронный, может занять до ~45 с; ответ — обновлённый `MOVIE` с заполненным `posterUrl`.

### 9.8 Рейтинги фильмов и эпизодов

`PUT /api/video/movies/{id}/rating` (или `/api/video/episodes/{id}/rating`):

```json
{ "score": 8 }
```

`score` — целое **1..10**, иначе 400. Пользователь берётся из JWT — `userId` в теле не передаётся. Повторная оценка перезаписывает предыдущую.

200 — `RATING`:

```json
{
  "responseType": "RATING",
  "requestId": "...",
  "targetType": "MOVIE",
  "targetId": 1,
  "userId": 7,
  "score": 8,
  "averageRating": 8.7,
  "ratingCount": 120,
  "responseCode": "OK",
  "dateTime": "..."
}
```

`GET .../rating` возвращает то же самое; `score` будет `null`, если пользователь ещё не оценивал. Средняя и количество уже денормализованы в `MOVIE`/`EPISODE`, так что в списках достаточно `averageRating`/`ratingCount`.

### 9.9 Удаление и S3

- `DELETE` фильма/эпизода удаляет запись, исходные файлы, **всю HLS-папку** (`video/{movie|episode}-{id}/hls/`) и `.vtt` всех его отдельных субтитров (записи в БД удаляются каскадом).
- `DELETE` озвучки удаляет её медиа, HLS-дорожку `audio/{voiceoverId}/` и перестраивает master playlist без неё.
- `DELETE` субтитра (`/api/video/subtitles/{id}`) удаляет запись и его `.vtt` из S3.
- `DELETE` сериала/сезона каскадно удаляет эпизоды **в БД**; файлы этих эпизодов в S3 не чистятся (ограничение, см. раздел 12).

### 9.10 HLS: озвучки и переводы субтитров

Видео хранится один раз (1080p, ~2–3 ГБ на 2 часа), каждая озвучка — отдельная **аудио-дорожка** (AAC 96 kbps, ~90 МБ на 2 часа). Исходный 20-гигабайтный файл удаляется после упаковки.

`GET /api/video/movies/{id}/stream-url` (или эпизода) после `READY`:

```json
{
  "videoUrl": null,
  "subtitlesUrl": null,
  "masterUrl": "https://<s3-host>:8333/media/video/movie-1/hls/master.m3u8",
  "hlsState": "READY",
  "subtitles": [
    { "id": 4, "name": "Русский", "language": "ru", "url": "...vtt?X-Amz-..." },
    { "id": 5, "name": "English (SDH)", "language": "en", "url": "...vtt?X-Amz-..." }
  ],
  "expiresIn": 0
}
```

- `masterUrl` — публичный, без подписи; отдавайте его в `hls.js`/Safari напрямую.
- **Переключение озвучек** — встроенные аудио-дорожки HLS: `hls.audioTracks` / `hls.audioTrack = i` (в Safari — `video.audioTracks`). Названия берутся из `EXT-X-MEDIA:NAME` (имя озвучки), язык — `LANGUAGE`.
- **Переключение субтитров** — по массиву `subtitles`: создайте по `<track kind="subtitles" srclang label>` на элемент, `mode = "showing"` для выбранного. `id` — id записи субтитра из `/api/video/subtitles`, либо id озвучки для старых субтитров, привязанных к дубляжу. Ссылки живут 30 минут — перезапрашивайте `stream-url` при истечении.
- Пока `hlsState` = `PROCESSING`, играйте легаси `videoUrl` (если он есть) или показывайте «готовится». `FAILED` — исходник сохранён, играйте `videoUrl`; упаковку можно перезапустить повторным `PUT .../media`.
- Порядок для нескольких озвучек: загружайте их **после** видео (или в любом порядке) — master перестраивается автоматически после каждой дорожки.

```js
import Hls from "hls.js";

const hls = new Hls();
hls.loadSource(stream.masterUrl);
hls.attachMedia(video);

// выбрать дорожку по language/name
hls.on(Hls.Events.MANIFEST_PARSED, () => {
  const idx = hls.audioTracks.findIndex(t => t.lang === "ru");
  if (idx >= 0) hls.audioTrack = idx;
});

// субтитры — обычные <track>
stream.subtitles.forEach((t, i) => {
  const el = document.createElement("track");
  el.kind = "subtitles";
  el.label = t.name;
  el.srclang = t.language;
  el.src = t.url;
  video.appendChild(el);
});
```

**Аплоад озвучек.** Полное видео-дубло (20 ГБ) загружать не нужно: для новой озвучки достаточно **аудиофайла** (`.m4a/.mp3/.aac` — с `upload-url?contentType=audio/mpeg`). Загруженное видео-дубло сервер сам разберёт на аудио и удалит.

**Субтитры отдельно.** Переводы больше не обязаны быть привязаны к озвучке: создайте запись через `POST /api/video/subtitles` (раздел 9.5.1), загрузите `.vtt` и привяжите — перевод появится в `subtitles[]` и будет доступен с любой аудио-дорожкой. Старый способ (`subtitleKey` у озвучки) продолжает работать, но для UI управления переводами используйте `/api/video/subtitles`: список, добавление и удаление переводов не трогают озвучки.

### 9.11 Скачивание торрентов — `/api/downloads`

Шлюз проксирует qBittorrent Web API. Поиск раздач по названию сервер **не** делает: клиент присылает готовую magnet-ссылку или `.torrent`. Файлы качаются в `/downloads` внутри контейнера (`DOWNLOADS_PATH` на хосте, по умолчанию `/mnt/data/downloads`).

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/downloads` (multipart) | `file` (`.torrent`) и/или `magnet`, опционально `savePath`, `paused`, `category` |
| POST | `/api/downloads` (JSON) | `{ magnet, savePath?, paused?, category? }` — только magnet |
| GET | `/api/downloads?filter=all` | Список торрентов с прогрессом |
| GET | `/api/downloads/{hash}` | Один торрент по info-hash |
| POST | `/api/downloads/{hash}/pause` | Пауза |
| POST | `/api/downloads/{hash}/resume` | Продолжить |
| POST | `/api/downloads/{hash}/import` | Скопировать завершённое видео в S3 и получить `videoKey` |
| DELETE | `/api/downloads/{hash}?deleteFiles=false` | Удалить из клиента; `deleteFiles=true` — вместе с файлами |

Добавление magnet:

```bash
curl -X POST http://localhost:8080/api/downloads \
  -H "Authorization: Bearer $TOKEN" -H "Content-Type: application/json" \
  -d '{"magnet":"magnet:?xt=urn:btih:..."}'
# 202 { "status": "ADDED", "savePath": "/downloads" }
```

Добавление `.torrent`:

```bash
curl -X POST http://localhost:8080/api/downloads \
  -H "Authorization: Bearer $TOKEN" \
  -F "file=@Movie.torrent" -F "category=movies"
```

`GET /api/downloads` — массив:

```json
[
  {
    "hash": "8c2f...",
    "name": "Movie.2014.1080p.BluRay.x264-GRP",
    "size": 23622320128,
    "totalSize": 23622320128,
    "progress": 0.42,
    "downloadSpeed": 5242880,
    "uploadSpeed": 102400,
    "eta": 3600,
    "state": "downloading",
    "category": "movies",
    "savePath": "/downloads/",
    "contentPath": "/downloads/Movie.2014.1080p.BluRay.x264-GRP",
    "seeds": 12,
    "leechers": 3,
    "ratio": 0.1,
    "downloaded": 9921371828,
    "amountLeft": 13700948299
  }
]
```

- `progress` — доля 0..1; `eta` — секунды, `8640000` означает «бесконечно»; `state` — состояние qBittorrent (`downloading`, `stalledDL`, `pausedDL`/`stoppedDL`, `uploading`, `queuedDL`, ...).
- `GET /api/downloads?filter=` принимает `all | downloading | completed | paused | active | inactive | stalled | errored`.
- 503 — qBittorrent недоступен; 502 — клиент отклонил торрент или ответил ошибкой.
- Web UI qBittorrent: `http://127.0.0.1:8090` на сервере (наружу не публикуется; при необходимости — SSH-туннель).

**Импорт в библиотеку.** После завершения раздачи её можно превратить в обычную загрузку:

```bash
curl -X POST http://localhost:8080/api/downloads/<hash>/import \
  -H "Authorization: Bearer $TOKEN"
# 200 { "videoKey": "video/imported/<uuid>.mkv", "durationSeconds": 7120,
#       "contentPath": "/downloads/Movie.2014.1080p.BluRay.x264-GRP", "name": "Movie.2014..." }
```

- Сервер копирует файл из `/downloads` в S3 (`video/imported/`); если `contentPath` — папка, берётся самый большой видеофайл внутри.
- Дальше — обычный путь: `PUT /api/video/movies/{id}/media` или `PUT /api/video/episodes/{id}/media` с `{ videoKey }`. Gateway сам определит длительность, а media-service сделает постер и HLS-упаковку, как при обычной выгрузке.
- 409 — торрент ещё не скачан; 400 — файл вне `/downloads`; 502 — media-service не смог скопировать файл.
- Локальная копия в `/downloads` не удаляется: она уйдёт вместе с торрентом при `DELETE ...?deleteFiles=true`.
- Автоматического импорта по завершении нет: импорт запускает клиент.

---

## 10. Фото: альбомы и фотографии — `/api/photo/*`

### 10.1 Форматы ответов

| `responseType` | Что это |
|----------------|---------|
| `ALBUM` | альбом (`photoCount` — число фото) |
| `PHOTO` | фотография |
| `PAGE` | страница |
| `DELETED` | удаление |
| `ERROR` | ошибка с `message` |

`responseCode` — как у видео. Все фото и альбомы принадлежат пользователю из JWT.

### 10.2 Альбомы — `/api/photo/albums`

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/photo/albums` | Создать альбом текущего пользователя |
| GET | `/api/photo/albums/{id}` | По id |
| GET | `/api/photo/albums?ownerId&page&size&titleLike` | Страница; без `ownerId` — альбомы текущего пользователя |
| PUT | `/api/photo/albums/{id}` | Partial update (только владелец) |
| DELETE | `/api/photo/albums/{id}` | Удалить (только владелец); фото остаются с `albumId: null` |

Create body:

```json
{ "title": "Trip to Italy", "description": "2024", "coverUrl": "<publicUrl>" }
```

`ALBUM`:

```json
{
  "responseType": "ALBUM",
  "id": 5, "ownerId": 7, "title": "Trip to Italy", "description": "2024",
  "coverUrl": "...", "photoCount": 42,
  "createdAt": "...", "updatedAt": "...",
  "responseCode": "OK", "dateTime": "..."
}
```

Чужой альбом при `PUT`/`DELETE` → **404** (не 403 — не раскрываем существование).

### 10.3 Фотографии — `/api/photo/photos`

| Метод | Путь | Описание |
|-------|------|----------|
| POST | `/api/photo/photos/upload-url?contentType=image/jpeg` | Presigned URL + постоянный `publicUrl` |
| POST | `/api/photo/photos` | Создать фото текущего пользователя (+ сжатие до 2048 px и авто-превью) |
| GET | `/api/photo/photos/{id}` | По id |
| GET | `/api/photo/photos?ownerId&albumId&page&size&titleLike` | Страница; без `ownerId` — фото текущего пользователя |
| PUT | `/api/photo/photos/{id}` | Partial update (только владелец) |
| DELETE | `/api/photo/photos/{id}` | Удалить (только владелец) + картинку из S3 |
| POST | `/api/photo/photos/{id}/thumbnail` | Пересобрать превью из `imageKey` |

Upload-url ответ:

```json
{
  "key": "photo/7/2f9c6d1e-....jpg",
  "uploadUrl": "http://<s3-host>:8333/media/photo/7/2f9c6d1e-....jpg?X-Amz-...",
  "publicUrl": "http://<s3-host>:8333/media/photo/7/2f9c6d1e-....jpg",
  "contentType": "image/jpeg",
  "expiresIn": 1800
}
```

Create body (`imageUrl` обязателен):

```json
{
  "albumId": 5,
  "title": "Colosseum",
  "description": "Rome",
  "imageKey": "photo/7/2f9c6d1e-....jpg",
  "imageUrl": "<publicUrl из upload-url>",
  "width": 4032,
  "height": 3024,
  "takenAt": "2024-05-12T18:30:00"
}
```

- Если передан `imageKey`, gateway сам перекодирует оригинал: `imageUrl`/`imageKey` заменяются на сжатый JPEG (max 2048 px по длинной стороне), исходный загруженный объект удаляется, а при пустом `thumbnailUrl` генерируется квадратное превью 640×640. `width`/`height` в ответе — фактический размер сжатой картинки. Вызов синхронный — до ~45 с на большую картинку.
- Если обработка невозможна (экзотический формат), фото сохраняется с исходными `imageKey`/`imageUrl`, а `thumbnailUrl` может остаться пустым.
- `PUT` принимает те же поля; `albumId: null` отвязывает фото от альбома; `takenAt` — ISO-8601 без зоны. При смене `imageKey` старый файл удаляется из S3.
- Сортировка списка: по `takenAt` (если есть), иначе по `createdAt`, по убыванию.
- `PHOTO`:

```json
{
  "responseType": "PHOTO",
  "id": 9, "ownerId": 7, "albumId": 5,
  "title": "Colosseum", "description": "Rome",
  "imageKey": "photo/7/....jpg",
  "imageUrl": "http://<s3-host>:8333/media/photo/7/....jpg",
  "thumbnailUrl": "http://<s3-host>:8333/media/photo/thumbnails/....jpg",
  "width": 4032, "height": 3024,
  "takenAt": "2024-05-12T18:30:00",
  "createdAt": "...", "updatedAt": "...",
  "responseCode": "OK", "dateTime": "..."
}
```

### 10.4 Пайплайн загрузки фото

1. `POST /api/photo/photos/upload-url?contentType=image/jpeg` (с JWT) → `key`, `uploadUrl`, `publicUrl`.
2. `PUT uploadUrl` с `Content-Type` **ровно** из ответа, без `Authorization`.
3. `POST /api/photo/photos` с `imageKey` и `imageUrl = publicUrl`; сервер сожмёт картинку до 2048 px, заменит `imageKey`/`imageUrl` на сжатый объект, удалит оригинал и сгенерирует превью 640×640.
4. В UI можно сразу использовать `thumbnailUrl` (или `imageUrl`) в `<img src>` — ссылки постоянные и анонимные.

Ограничения: ImageIO + WebP-кодек понимают JPEG/PNG/WebP/GIF/BMP; прозрачность PNG/WebP заливается белым (JPEG без альфы). Превью 640×640 — центр-кроп. Повторно пересобрать превью: `POST /api/photo/photos/{id}/thumbnail`.

---

## 11. ASR: речь в текст (опционально) — `/api/asr/*`

Отдельный сервис `asr-service` (faster-whisper, CPU) превращает аудио в тайминги. Джобы асинхронные: загрузка файла отвечает сразу, результат забирается поллингом. Bulk-загрузчик фронта включает ASR галочкой и использует его только для треков, где нет текста из sidecar/тегов/LRCLIB.

### POST /api/asr/jobs

`multipart/form-data`, JWT обязателен.

| Поле | Обяз. | Описание |
|------|-------|----------|
| `file` | да | mp3, m4a, mp4, flac, wav, ogg, opus, webm, aac, wma, mkv, mov; до 200 МБ (`ASR_MAX_FILE_MB`) |
| `language` | нет | `ru`, `en`; пусто = автоопределение |
| `duration` | нет | длительность в секундах (клиентский probe), улучшает прогресс |

`202` — сразу объект джобы:

```json
{ "jobId": "5f0c…", "status": "QUEUED", "progress": null, "language": null,
  "durationSeconds": null, "vtt": null, "lrc": null, "text": null, "error": null }
```

Ошибки: `400` пустой/битый файл или неверный `duration`, `413` слишком большой, `415` расширение не поддержано, `429` очередь заполнена, `504` asr-service недоступен.

### GET /api/asr/jobs/{jobId}

Поллинг раз в ~2 с:

```json
{
  "jobId": "5f0c…",
  "status": "RUNNING",        // QUEUED | RUNNING | DONE | FAILED | CANCELLED
  "progress": 0.42,           // 0..1, null пока не начался
  "language": null,           // определённый язык (до DONE может быть null)
  "durationSeconds": 213.5,
  "vtt": null,                // после DONE — WebVTT
  "lrc": null,                // после DONE — LRC [mm:ss.xx]
  "text": null,               // после DONE — plain-текст
  "error": null               // после FAILED
}
```

`404` — такой джобы нет (истекла по TTL через час после завершения). Готовый `vtt` — обычный WebVTT: его можно сохранить как субтитры трека (`PUT /api/tracks/{id}/upload-url?...&withSubtitles=true` → `PUT` в S3 → `PUT .../media`), а `lrc` удобно показывать в редакторе.

### DELETE /api/asr/jobs/{jobId}

`204` — отменить джобу и удалить временный файл; `404` — уже нет.

Ограничения: воркеров `ASR_WORKERS=1` по умолчанию и один файл на воркер; на CPU транскрипция занимает примерно длительность трека (модель `small`), поэтому прогресс и предупреждение в UI обязательны. Модель фиксируется при сборке образа (`ASR_MODEL`).

---

## 12. Чего пока нет (важно для планирования UI)

1. **Удаление старых изображений** — при замене фото прежний объект остаётся в бакете; эндпоинта удаления картинок нет (в отличие от медиа трека).
2. **Замена медиа** — используйте `PUT /api/tracks/{id}/media` (старые объекты удаляются из S3). При замене через обычный `PUT /api/tracks/{id}` старые объекты остаются в бакете.
3. **Сортировки** в списках нет, только фильтры + пагинация.
4. **Роли не проверяются** на бэке; `role` в JWT отсутствует (subject — username).
5. Смена пароля — через `PUT /api/users/{id}` (поля `password` + current token не инвалидируется).
6. Логаут — только на клиенте (удалить токен); серверного blacklist нет.
7. Синхронизация воспроизведения — через polling (`PUT` раз в 5–10 с + `GET` при старте), без push/WebSocket и без «активного устройства», как в Spotify Connect. Гонка двух устройств разрешается «последний писатель побеждает».
8. Плейлисты принадлежат пользователю и проверяют владельца (чужие → 404), но остальные эндпоинты по-прежнему без ролевых ограничений.
9. **Видео: каскадное удаление файлов** — `DELETE` сериала/сезона чистит эпизоды в БД, но их видео/субтитры остаются в S3. Удаление каждого эпизода по отдельности сначала чистит файлы.
10. **Видео: обработка синхронная** — генерация постера (`POST .../poster`) и превью фото идут через Kafka и ждут до ~45 с; показывайте спиннер и не выставляйте клиентский таймаут меньше минуты.
11. **Фото: нет удаления превью отдельно** — при смене `imageKey` старый файл удаляется, а осиротевшее превью (`photo/thumbnails/...`) остаётся; пересобрать — `POST /api/photo/photos/{id}/thumbnail`.
12. **Фото: сортировки фиксированы** — по `takenAt`/`createdAt` по убыванию; сортировку по другим полям фронт делает сам.
13. **ASR медленный и без базы** — джобы живут в памяти asr-service: при перезапуске контейнера незавершённые пропадают, готовые доступны час. На CPU это минуты на трек; не включайте ASR по умолчанию и не ставьте клиентский таймаут меньше часа на всю джобу.

---

## 13. Мини-пример на фронте

```ts
const API = 'http://localhost:8080';

async function login(username: string, password: string) {
  const r = await fetch(`${API}/api/auth/login`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ username, password }),
  });
  if (!r.ok) throw new Error(r.status === 400 ? 'Неверный логин или пароль' : `Ошибка ${r.status}`);
  const data = await r.json();       // { id, username, email, role, accessToken, ... }
  localStorage.setItem('token', data.accessToken);
  return data;
}

async function api<T>(path: string, init?: RequestInit): Promise<T> {
  const token = localStorage.getItem('token');
  const r = await fetch(`${API}${path}`, {
    ...init,
    headers: {
      'Content-Type': 'application/json',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
      ...init?.headers,
    },
  });
  if (r.status === 401) { localStorage.removeItem('token'); throw new Error('UNAUTHORIZED'); }
  if (!r.ok) throw new Error(`HTTP ${r.status}`);
  return r.status === 204 ? (undefined as T) : r.json();
}

// список треков
const page = await api<{ content: any[]; totalElements: number }>(
  '/api/tracks?page=0&size=20&titleLike=deliver',
);
```

---

## 14. Что изменилось и чек-лист фронтенда

### 14.1 Изменения на бэке, на которые нужно отреагировать

| Изменение | Что делать на фронте |
|-----------|----------------------|
| Включён CORS на локальном S3 (`http://localhost:8333`) | Грузить медиа в S3 и играть из S3 напрямую из браузера. Убрать любые dev-proxy/обходы CORS, если они были |
| `PUT /api/tracks/{id}/media` + presigned upload | Реализовать полный цикл загрузки: черновик → `upload-url` → `PUT` в S3 → `PUT media` |
| `POST /api/media/photos/upload-url` (новое) | Загрузка картинок для аватаров, бэндов, артистов, плейлистов и релизов: `upload-url` → `PUT` в S3 → сохранить `publicUrl` в `avatarUrl`/`imageUrl` |
| Видео и субтитры (`withSubtitles=true`, `text/vtt`) | Плеер должен уметь `<video>` и `<track kind="subtitles">` |
| Новый сервис видео `/api/video/*` | Разделы «Фильмы» и «Сериалы», страница сезона/эпизода, выбор озвучки, оценки 1–10, генерация постера |
| Новый сервис фото `/api/photo/*` | Экран «Альбомы» и «Фотографии»: загрузка, сетка превью (`thumbnailUrl`), лайтбокс (`imageUrl`), владение через JWT |
| Плейлисты и лайки `/api/me/playlists`, `/api/me/likes` | Экран «Мои плейлисты», дефолтный «Liked Songs», лайк на треке |
| Состояние воспроизведения `/api/me/playback-state` | Синхронизация позиции/очереди между устройствами через polling |
| ASR `/api/asr/jobs` | Галочка «транскрибировать, если нет текста» в bulk-загрузке: `POST` → поллинг → `vtt` идёт в субтитры трека |

### 14.2 Чек-лист

**Auth и общий слой**
- [ ] `accessToken` в `localStorage`, каждый `/api/*`-запрос с `Authorization: Bearer`.
- [ ] Любой `401` → удалить токен и разлогинить (даже если эндпоинт публичный).
- [ ] `504` от gateway (сервис не ответил за 6 с) — показать ошибку с retry.

**Загрузка медиа**
- [ ] `POST /api/tracks` → `POST /api/tracks/{id}/upload-url?contentType=...&withSubtitles=...`.
- [ ] `PUT` файла в S3 с заголовком `Content-Type` **ровно** из `audioContentType` (иначе 403 `SignatureDoesNotMatch`). Без `Authorization` и без `credentials`.
- [ ] Субтитры — `PUT` с `Content-Type: text/vtt`, тело начинается с `WEBVTT`.
- [ ] `PUT /api/tracks/{id}/media` с `audioKey` (и `subtitleKey`, если есть). `duration` можно не передавать — сервер определит его после загрузки; передавайте только для переопределения.
- [ ] Прогресс загрузки: `fetch` не умеет progress — используйте `XMLHttpRequest.upload.onprogress`.
- [ ] Если ссылка истекла (`expiresIn`) или пришёл 403 — запросите новые URL и повторите (ключи будут новые).

**Плеер**
- [ ] `GET /api/tracks/{id}/stream-url` → `audioUrl` в `<audio>` или `<video>` (по расширению/`entity`), `subtitlesUrl` в `<track kind="subtitles" srclang="ru">`.
- [ ] Preflight/CORS на S3 больше не мешает: URL можно ставить в `src` напрямую.
- [ ] Ссылки живут 30 минут: обновляйте перед долгим воспроизведением и после паузы дольше TTL (при ошибке `media` → перезапросить `stream-url` и восстановить `currentTime`).
- [ ] Seek работает через HTTP Range — ничего дополнительно проксировать не нужно.

**Изображения (аватар, бэнд, артист, плейлист, релиз)**
- [ ] `POST /api/media/photos/upload-url?contentType=image/jpeg` (с JWT) → `PUT` файла в `uploadUrl` с `Content-Type` из ответа.
- [ ] В форму/сущность сохранять `publicUrl` из ответа: `avatarUrl` пользователя, `imageUrl` бэнда/артиста/плейлиста/релиза.
- [ ] `<img src="{publicUrl}">` — ссылка постоянная и анонимно читаемая; превью можно показать сразу после `PUT`, не дожидаясь `PUT` сущности.
- [ ] Превью и валидация на клиенте: принимать `image/jpeg|png|webp`, сжимать большие файлы, показывать прогресс (XHR).
- [ ] При замене фото старый файл остаётся в S3 — это ожидаемо, отдельного удаления нет.

**Видео: фильмы и сериалы**
- [ ] Списки `/api/video/movies` и `/api/video/series` — пагинация как у треков (`page`/`size`, фильтр `titleLike`); `responseType` вместо `entity`.
- [ ] Страница сериала: `GET /api/video/series/{id}` (сезоны со сводкой) → `GET /api/video/episodes?seriesId=...` для сетки.
- [ ] Загрузка видео: `upload-url?contentType=video/mp4&withSubtitles=true` → `PUT` видео и `PUT` `.vtt` (`text/vtt`) → `PUT .../media` (`videoKey`, `subtitleKey`; `duration` необязателен).
- [ ] Плеер: `stream-url` → `videoUrl` в `<video>`, `subtitlesUrl` в `<track kind="subtitles">`; ссылки 30 минут, обновляйте перед долгим просмотром.
- [ ] Озвучки: `GET /api/video/voiceovers?movieId=`/`?episodeId=` → список; **само переключение озвучек после HLS-упаковки — через `hls.audioTracks`**, а `stream-url` озвучки (`mediaUrl`) нужен только для превью/легаси.
- [ ] После `PUT .../media` опрашивайте `GET /api/video/{movies|episodes}/{id}/hls-status` (10–15 с) или показывайте «готовится»; `masterUrl` появляется только при `READY`.
- [ ] Плеер: `hls.js` + `masterUrl`; пока `masterUrl` нет — легаси `videoUrl`. Субтитры — из `subtitles[]` (`<track>`), не из `subtitlesUrl`.
- [ ] Новые озвучки грузите как **аудио**, не как 20-гигабайтное видео: `upload-url?contentType=audio/mpeg`; видео-дубль сервер сам сожмёт до аудио и удалит.
- [ ] Переводы субтитров — через `/api/video/subtitles` (не через озвучки): `POST` → `POST .../{id}/upload-url` → `PUT` `.vtt` (`text/vtt`) → `PUT .../{id}/media`; в плеере — `subtitles[]` из `stream-url`.
- [ ] Оценки: `PUT .../rating { score: 1..10 }` (идемпотентно, перезаписывает); в списках показывайте `averageRating`/`ratingCount`, свою оценку — из `GET .../rating`.
- [ ] Постер: либо картинка через `/api/media/photos/upload-url`, либо `POST /api/video/movies/{id}/poster` (до ~45 с, показывайте спиннер).
- [ ] Удаление сериала/сезона чистит эпизоды в БД, но не их файлы в S3 — не рассчитывайте на серверную уборку всего дерева.

**Фото: альбомы и фотографии**
- [ ] Загрузка: `POST /api/photo/photos/upload-url?contentType=image/jpeg` → `PUT` → `POST /api/photo/photos` с `imageKey` + `imageUrl=publicUrl`; превью соберётся само.
- [ ] Сетка альбома — `thumbnailUrl`, лайтбокс — `imageUrl`; обе ссылки постоянные и анонимные, авторизация для `<img>` не нужна.
- [ ] Владение: списки без `ownerId` отдают «мои» объекты; `PUT`/`DELETE` чужого → `404` (трактуйте как «не найдено»).
- [ ] Альбом: `photoCount` для карточки, `coverUrl` для обложки; удаление альбома отвязывает фото (`albumId: null`), а не удаляет их.
- [ ] Обработку превью (до ~45 с) показывайте состоянием «обрабатывается»; при ошибке доступен `POST /api/photo/photos/{id}/thumbnail`.
- [ ] Клиентская валидация: `image/jpeg|png|gif|bmp` (WebP сервер не декодирует), сжатие и прогресс через XHR.

**Плейлисты и лайки**
- [ ] `GET /api/me/playlists` → сайдбар, дефолтный плейлист первым, `trackCount` в строке.
- [ ] `POST/PUT/DELETE /api/me/playlists[/{id}]`; у `isDefault` кнопку удаления скрыть/дисейблить (сервер вернёт 400).
- [ ] `GET /api/me/playlists/{id}` → треки в порядке массива `tracks`.
- [ ] Добавление: `POST .../tracks` с `position` (индекс вставки) или без — в конец; идемпотентно.
- [ ] Удаление: `DELETE .../tracks/{trackId}`; перенос: `PATCH .../tracks/{trackId}` с `{ position }` (0-based).
- [ ] Лайк/анлайк: `PUT/DELETE /api/me/likes/{trackId}` — можно оптимистично обновлять UI, ответ содержит актуальный плейлист.
- [ ] Чужой плейлист → `404`: обработать как «не найдено», не как ошибку сервера.

**Синхронизация воспроизведения**
- [ ] При старте приложения — `GET /api/me/playback-state`; при `trackId != null` восстановить очередь (`queue`), текущий трек (`queueIndex`) и позицию (`positionMs / 1000`).
- [ ] Во время игры — `PUT /api/me/playback-state` раз в 5–10 секунд + на смене трека, паузе, stop, `visibilitychange`/`pagehide` (`navigator.sendBeacon` или `fetch(..., { keepalive: true })`).
- [ ] `repeatMode: OFF | ONE | ALL`, `shuffle: boolean` — хранить в состоянии плеера и отправлять на сервер.
- [ ] Конфликт двух устройств — «последний писатель побеждает»; не нужен WebSocket/Connect.

**ASR (опционально)**
- [ ] ASR выключен по умолчанию; включается галочкой и работает только для треков без текста из sidecar/тегов/LRCLIB.
- [ ] `POST /api/asr/jobs` (multipart `file`, опц. `language`, `duration`) → `jobId`; `202`, лимит файла 200 МБ.
- [ ] Поллинг `GET /api/asr/jobs/{jobId}` раз в 2 с: `progress` — в прогресс-бар строки, `status DONE` → `vtt` в субтитры трека, `lrc` — в редактор.
- [ ] `FAILED`/`CANCELLED` не блокируют загрузку: трек всё равно сохраняется без субтитров, покажите предупреждение.
- [ ] `429` (очередь) и `504` (сервис лежит) — мягкая ошибка с retry, не «упавший» трек.
- [ ] `DELETE /api/asr/jobs/{jobId}` при отмене/таймауте, чтобы не держать CPU.

**Ограничения, учитываемые в UI**
- [ ] Замена картинки не удаляет старый объект из S3 — не плодите лишние загрузки.
- [ ] Роли на бэке не ограничивают доступ — не строить на них безопасность.

