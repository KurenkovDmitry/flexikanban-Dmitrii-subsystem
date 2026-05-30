# Moderation Service - данные

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Moderation Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [pipeline](pipeline.md)

## Коллекции

### lexicon_terms
Список запретных/сомнительных терминов.
- `term` TEXT
- `normalized` TEXT (unique)
- `severity` TEXT (`hard` или `soft`)
- `source` TEXT (`builtin`, `auto`, `admin`)
- `created_at`, `updated_at` TIMESTAMP

### term_reports
Жалобы пользователей на термин.
- `term_normalized` TEXT
- `user_id` STRING (UUID как строка)
- `created_at` TIMESTAMP
- unique индекс: (`term_normalized`, `user_id`)

### image_hashes
Запрещённые изображения по dHash.
- `hash` TEXT (hex)
- `source` TEXT
- `created_at`, `updated_at` TIMESTAMP

### image_reports
Жалобы пользователей на изображение.
- `hash` TEXT
- `user_id` STRING (UUID как строка)
- `created_at` TIMESTAMP
- unique индекс: (`hash`, `user_id`)

### moderation_state
Состояние последней модерации текстового поля (для async применения и EOD пересмотра).
- `source_service` TEXT
- `entity_type` TEXT
- `entity_id` TEXT
- `field_name` TEXT
- `raw_text` TEXT
- `moderated_text` TEXT
- `clean` BOOLEAN
- `warnings` ARRAY<string>
- `metadata` OBJECT<string,string>
- `lexicon_version` BIGINT
- `created_at`, `updated_at` TIMESTAMPTZ
- unique индекс: (`source_service`, `entity_type`, `entity_id`, `field_name`)

### moderation_meta
Технические ключи pipeline (например, версия последнего EOD пересмотра).
- `key` TEXT (unique)
- `value` TEXT
- `updated_at` TIMESTAMPTZ
