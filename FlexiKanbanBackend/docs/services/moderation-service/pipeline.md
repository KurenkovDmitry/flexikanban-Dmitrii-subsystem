# Moderation Service - Kafka pipeline и EOD

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Moderation Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [pipeline](pipeline.md)

## Назначение
- Асинхронно модерировать текстовые и image-hash payload'ы из `project-service` и `chat-service`.
- Возвращать результат в Kafka, чтобы сервисы применяли moderated-значения без блокирующих HTTP вызовов.
- Ночью запускать повторную проверку (`end_of_day`), если изменилась policy-version модерации.

## Топики и группы
- Рекомендуемый broker для pipeline: `kafka-moderation:9092` (отдельный кластер).
- Topics для `project-service`:
  - jobs: `moderation-project-jobs`
  - results: `moderation-project-results`
- Topics для `chat-service`:
  - jobs: `moderation-chat-jobs`
  - results: `moderation-chat-results`
- Группы moderation-service:
  - `MODERATION_KAFKA_PROJECT_GROUP_ID`
  - `MODERATION_KAFKA_CHAT_GROUP_ID`
- Для project-service results consumer: `PROJECT_MODERATION_KAFKA_GROUP_ID`.
- Для chat-service results consumer: `CHAT_MODERATION_RESULTS_GROUP_ID`.

## Формат Kafka job
```json
{
  "event_id": "uuid-or-string",
  "source_service": "project-service|chat-service",
  "entity_type": "project|task|chat_message",
  "entity_id": "uuid-or-id",
  "field_name": "title|comment|description|content",
  "payload_type": "text|image",
  "text": "raw text",
  "image_hash": "",
  "cause": "create|update|end_of_day",
  "metadata": { "key": "value" },
  "requested_at": "2026-02-16T22:18:34Z"
}
```

Для `payload_type=text` используется `text`.

Для `payload_type=image` используется `image_hash`:
- `sha256:<64 hex>` для exact match;
- `dhash:<16 hex>` для perceptual match.

## Формат Kafka result
```json
{
  "event_id": "same-or-generated",
  "source_service": "project-service|chat-service",
  "entity_type": "project|task|chat_message",
  "entity_id": "uuid-or-id",
  "field_name": "title|comment|description|content",
  "payload_type": "text|image",
  "original_text": "raw text",
  "moderated_text": "safe text",
  "clean": true,
  "warnings": [],
  "image_hash": "",
  "image_status": "",
  "needs_blur": false,
  "status": "ready|error",
  "error": "",
  "cause": "create|update|end_of_day",
  "metadata": { "key": "value" },
  "moderated_at": "2026-02-16T22:18:34Z"
}
```

Для image payload:
- `image_status=clean|warning|blocked`;
- `needs_blur=true`, если изображение нельзя показывать как есть в safe mode;
- `warnings` содержит человекочитаемую причину (`image matches banned content`, `image may contain inappropriate content`).

## End of day
- Параметры:
  - `MODERATION_EOD_ENABLED=true|false`
  - `MODERATION_EOD_HOUR=23`
  - `MODERATION_EOD_MINUTE=0`
- Логика:
  - сервис сравнивает текущую policy-version с последней обработанной;
  - если версия не менялась, EOD не запускается;
  - если версия изменилась, сервис публикует recheck jobs (`cause=end_of_day`) для всех записей из `moderation_state`;
  - для image-state повторно отправляется `image_hash`, для text-state повторно отправляется `text`.

## Параллелизм
- Реплики сервиса задаются при деплое:
  - `MODERATION_SERVICE_REPLICAS=3`
  - workflow использует `docker compose ... --scale moderation-service=${MODERATION_SERVICE_REPLICAS}`.
- Для равномерной загрузки нужен достаточный partition count у:
  - `moderation-project-jobs` / `moderation-project-results`
  - `moderation-chat-jobs` / `moderation-chat-results`
- По умолчанию для project-потока используется `PROJECT_MODERATION_KAFKA_PARTITIONS=6`.

## Где применяется результат
- `project-service`: пишет в `title_moderated/comment_moderated/description_moderated` (+ timestamps).
- `chat-service`: пишет в `content_moderated` и `moderation_status`.
- Для image payload downstream может использовать `image_status` + `needs_blur` как safe-mode сигнал.
- `safe mode` в клиентских запросах использует именно moderated-поля и image moderation flags.

## Где смотреть в коде
- Запуск и scheduler: `../../../moderation-service/cmd/moderation-service/main.go`
- Обработка jobs/results: `../../../moderation-service/internal/app/pipeline.go`
- Kafka adapter: `../../../moderation-service/internal/adapters/kafka/queue.go`
- Состояние для EOD: `../../../moderation-service/internal/adapters/db/repository.go`
