# VPC Gateway API — для React-фронтенда

Документ описывает все публичные эндпоинты `gateway-service`, форматы запросов/ответов и последовательности вызовов для логина, регистрации и работы с музыкой (включая загрузку аудио и стриминг из S3).

## 1. База

- Базовый URL (dev): `http://localhost:8080` (порт из `GATEWAY_SERVICE_SERVER_PORT` в `.env`).
- Все запросы и ответы — `application/json`.
- Swagger UI: `http://localhost:8080/swagger-ui/index.html`, OpenAPI JSON: `http://localhost:8080/v3/api-docs`.
- CORS: разрешены любые origin, методы `GET/POST/PUT/DELETE/OPTIONS/PATCH`, любые заголовки, `credentials: true`. Фронт может ходить напрямую с `localhost:5173` и т.п.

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
| 504 | Внутренний сервис (user/music) не ответил за 6 с |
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
  "duration": 825,
  "bandIds": [1],
  "collectionIds": [10],
  "genreIds": [3, 5]
}
```

`trackPathId` можно не передавать — создаётся «черновик» без аудио, файл прикрепляется после загрузки (см. 6).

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

## 6. Загрузка аудио/видео и субтитров (S3 presigned URLs)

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
- `duration` можно посчитать на фронте из `Audio.duration`/`Video.duration`.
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
- URL можно отдавать прямо в `<audio src>` / `<video src>` / `<track src>`: S3 поддерживает HTTP Range, поэтому seek работает без проксирования. Ссылки истекают — перезапрашивайте перед долгим воспроизведением/после паузы дольше TTL.
- `DELETE /api/tracks/{id}` удаляет и запись, и её аудио/видео/субтитры из S3 (ошибка удаления медиа только логируется — трек к этому моменту уже удалён).

---

## 7. Чего пока нет (важно для планирования UI)

1. **Загрузка картинок** (обложки коллекций, фото групп/музыкантов, аватары) — эндпоинтов нет. media-service поддерживает тип `PHOTO`, но gateway их не выдаёт. Пока используйте внешние URL (`https://...`) в полях `imageUrl`/`avatarUrl`.
2. **Замена медиа** — используйте `PUT /api/tracks/{id}/media` (старые объекты удаляются из S3). При замене через обычный `PUT /api/tracks/{id}` старые объекты остаются в бакете.
3. **Сортировки** в списках нет, только фильтры + пагинация.
4. **Роли не проверяются** на бэке; `role` в JWT отсутствует (subject — username).
5. Смена пароля — через `PUT /api/users/{id}` (поля `password` + current token не инвалидируется).
6. Логаут — только на клиенте (удалить токен); серверного blacklist нет.

---

## 8. Мини-пример на фронте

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
