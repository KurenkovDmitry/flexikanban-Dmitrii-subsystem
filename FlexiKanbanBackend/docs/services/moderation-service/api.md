# Moderation Service - API

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Moderation Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [pipeline](pipeline.md)

## POST /moderate/text

Headers:
- `Authorization: Bearer <access_token>` от `user-service`

Запрос:
```json
{
  "text": "string",
  "user_id": "uuid (optional)"
}
```

Ответ:
```json
{
  "clean": false,
  "text": "safe text",
  "segments": [
    {
      "kind": "clean|censored|warning",
      "text": "string",
      "hidden_text": "string (only for warning)",
      "start": 0,
      "end": 10,
      "confidence": 0.8,
      "reasons": ["soft_lexicon"],
      "notice": "possible offensive language"
    }
  ],
  "warnings": ["possible offensive language detected; warning segments require consent"]
}
```

Примечания:
- если `user_id` передан, он должен совпадать с пользователем из Bearer token;
- без Bearer token endpoint отвечает `401`.

## POST /moderate/file

Headers:
- `Authorization: Bearer <access_token>` от `user-service`

Multipart form:
- `file`: файл (text/* или image/*)

Ответ (текст):
```json
{
  "type": "text",
  "filename": "name.txt",
  "result": { "clean": true, "text": "...", "segments": [] }
}
```

Ответ (изображение):
```json
{
  "type": "image",
  "filename": "name.png",
  "result": {
    "status": "clean|warning|blocked",
    "hash": "sha256:...|dhash:...",
    "similarity": 0.93,
    "warning": "image matches banned content"
  }
}
```

Примечания:
- HTTP file moderation сама считает и `sha256`, и `dhash`, затем выбирает более строгий результат.
- `sha256:<hex>` нужен для exact-ban, `dhash:<hex>` - для near-duplicate и немного изменённых изображений.
- без Bearer token endpoint отвечает `401`.

## POST /reports/text

Headers:
- `Authorization: Bearer <access_token>` от `user-service`

Запрос:
```json
{ "user_id": "uuid", "term": "string" }
```

Ответ:
```json
{ "banned": true, "count": 3 }
```

Примечания:
- `user_id` в body должен совпадать с пользователем из Bearer token, иначе сервис вернёт `403`.

## POST /reports/image

Headers:
- `Authorization: Bearer <access_token>` от `user-service`

Запрос:
```json
{ "user_id": "uuid", "hash": "sha256:<hex>|dhash:<hex>|<16-hex-dhash>" }
```

Ответ:
```json
{ "banned": true, "count": 3 }
```

Примечания:
- `user_id` в body должен совпадать с пользователем из Bearer token, иначе сервис вернёт `403`.

## POST /admin/lexicon

Headers: `X-Admin-Key: <ADMIN_API_KEY>` и signed admin-panel headers `X-Admin-Panel-*`.

Запрос:
```json
{ "term": "string", "severity": "hard|soft" }
```

Ответ:
```json
{ "status": "ok" }
```

## GET /admin/lexicon

Headers: `X-Admin-Key: <ADMIN_API_KEY>` и signed admin-panel headers `X-Admin-Panel-*`.

Ответ:
```json
{
  "terms": [
    {
      "term": "term value",
      "normalized": "termvalue",
      "severity": "hard",
      "source": "admin"
    }
  ],
  "total": 1
}
```

## DELETE /admin/lexicon/{normalized}

Headers: `X-Admin-Key: <ADMIN_API_KEY>` и signed admin-panel headers `X-Admin-Panel-*`.

Ответ:
```json
{
  "deleted": true,
  "normalized": "termvalue",
  "note": "Lexicon updated. EOD recheck will revisit previously moderated fields at scheduled hour."
}
```

## GET /admin/states

Headers: `X-Admin-Key: <ADMIN_API_KEY>` и signed admin-panel headers `X-Admin-Panel-*`.

Query params:
- `limit` — число записей (по умолчанию `200`, диапазон `1..500`)
- `only_blurred` — только замодерированные/заблюренные поля (`true|false`, по умолчанию `true`)

Ответ:
```json
{
  "items": [
    {
      "source_service": "project-service",
      "entity_type": "task",
      "entity_id": "8f1e36f8-95ec-42d0-a337-3e8a0b7fcbf9",
      "field_name": "description",
      "raw_text": "original text",
      "moderated_text": "masked text",
      "clean": false,
      "warnings": ["possible offensive language detected; warning segments require consent"],
      "metadata": { "project_id": "..." },
      "lexicon_version": 12,
      "updated_at": "2026-02-26T09:10:00Z"
    }
  ],
  "total": 1,
  "only_blurred": true,
  "limit": 200
}
```

## POST /admin/image

Headers: `X-Admin-Key: <ADMIN_API_KEY>` и signed admin-panel headers `X-Admin-Panel-*`.

Запрос, вариант 1 (ручной hash):
```json
{ "hash": "sha256:<hex>|dhash:<hex>|<16-hex-dhash>" }
```

Запрос, вариант 2 (предпочтительный для админки):
- `multipart/form-data`
- поле `file`: изображение `image/*`

Ответ:
```json
{
  "status": "ok",
  "hashes": ["sha256:...", "dhash:..."],
  "note": "Image dictionary updated. EOD recheck will revisit previously moderated image fields at scheduled hour."
}
```

Примечания:
- При upload изображения сервис сам считает `sha256` и `dhash`, затем добавляет их в image dictionary.
- Ручной hash остаётся доступным для точечных/служебных сценариев.

## GET /admin/images

Headers: `X-Admin-Key: <ADMIN_API_KEY>` и signed admin-panel headers `X-Admin-Panel-*`.

Ответ:
```json
{
  "images": [
    {
      "hash": "dhash:0123456789abcdef",
      "source": "admin"
    }
  ],
  "total": 1
}
```

## DELETE /admin/image/{hash}

Headers: `X-Admin-Key: <ADMIN_API_KEY>` и signed admin-panel headers `X-Admin-Panel-*`.

Ответ:
```json
{
  "deleted": true,
  "hash": "dhash:0123456789abcdef",
  "note": "Image dictionary updated. EOD recheck will revisit previously moderated image fields at scheduled hour."
}
```

## GET /health

Ответ:
```json
{ "status": "ok" }
```

## Kafka contracts (внутренние)

Topics:
- `moderation-project-jobs`
- `moderation-project-results`
- `moderation-chat-jobs`
- `moderation-chat-results`

Job (JSON):
```json
{
  "event_id": "uuid",
  "source_service": "project-service",
  "entity_type": "project|task|chat_message",
  "entity_id": "uuid-or-id",
  "field_name": "title|comment|description|content",
  "payload_type": "text|image",
  "text": "raw text",
  "image_hash": "",
  "cause": "create|update|end_of_day",
  "metadata": {},
  "requested_at": "2026-02-16T22:18:34Z"
}
```

Result (JSON):
```json
{
  "event_id": "uuid",
  "source_service": "project-service",
  "entity_type": "project|task|chat_message",
  "entity_id": "uuid-or-id",
  "field_name": "title|comment|description|content",
  "payload_type": "text|image",
  "original_text": "raw text",
  "moderated_text": "safe text",
  "clean": true,
  "warnings": [],
  "image_hash": "",
  "image_status": "clean|warning|blocked",
  "needs_blur": false,
  "status": "ready|error",
  "error": "",
  "cause": "create|update|end_of_day",
  "metadata": {},
  "moderated_at": "2026-02-16T22:18:34Z"
}
```
