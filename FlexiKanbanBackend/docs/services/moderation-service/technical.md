# Moderation Service - техническая документация

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Moderation Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [pipeline](pipeline.md)

## Сверху вниз

Что делает сервис
- Принимает текст или файл.
- Текст возвращает с маскированием плохих слов и предупреждениями на сомнительных фрагментах.
- Изображения проверяет по перцептивному хэшу (dHash) и возвращает статус (clean/warning/blocked).
- Поддерживает авто‑накопление: жалобы разных пользователей -> добавление в список запрета.
- В Kafka режиме читает задания модерации текста и изображений и публикует результаты обратно в source-service.
- Поддерживает ежедневный `end_of_day` пересмотр ранее сохранённых полей при изменении лексикона.

Как устроена модерация текста
- Нормализация: приведение к нижнему регистру, удаление разделителей, сглаживание повторов, замена leet‑символов.
- База терминов: `hard` (всегда блок) и `soft` (контекстное предупреждение).
- Контекстный скоринг: учитывает местоимения, негативные подсказки, усилители, шаблоны оскорблений.
- SimHash‑эмбеддинги: сравнение токена с базой по похожести, чтобы ловить искажения.
- Итог: `censored` для уверенных с маской, `warning` для сомнительных, `clean` для остальных.

Формат результата
- `text`: безопасная версия с маской.
- `segments`: массив сегментов с `kind`, `text`, `hidden_text` (для warning), `confidence`, `reasons`.
- `warnings`: общее предупреждение, если есть сомнительные сегменты.

Как устроена модерация изображений
- Для HTTP `/moderate/file` сервис сначала считает `sha256:<hex>` и проверяет exact match по image dictionary.
- Затем дополнительно считает `dhash:<hex>` и legacy dHash, чтобы поймать near-duplicate и немного изменённые картинки.
- Для Kafka pipeline image payload приходит уже как `image_hash`, без бинарного файла.
- Поддерживаются два формата словаря:
  - `sha256:<64 hex>` - жёсткое совпадение, сразу `blocked`;
  - `dhash:<16 hex>` или просто `16 hex` - perceptual hash с Hamming distance.
- Пороги задаются через env:
  - `IMAGE_BLOCK_DISTANCE` - при `distance <= threshold` ответ `blocked`;
  - `IMAGE_WARN_DISTANCE` - при `distance <= threshold` ответ `warning`.
- В image-result сервис возвращает:
  - `status = clean|warning|blocked`;
  - `hash` в canonical формате;
  - `similarity` для dHash-сценария;
  - `warning` с текстом причины.

Авто‑накопление и админский ввод
- `POST /reports/text` и `POST /reports/image` создают запись репорта с уникальностью по (user, term/hash).
- При достижении `AUTO_BAN_THRESHOLD` термин/хэш переводится в запрет.
- User-facing HTTP routes `/moderate/*` и `/reports/*` перед выполнением идут в `user-service /api/users/profile/me` с Bearer token и получают текущий профиль.
- Для `POST /reports/*` сервис сверяет `user_id` из body c `id` пользователя из SSO; чужие `user_id` отклоняются с `403`.
- `GET /admin/images`, `POST /admin/image`, `DELETE /admin/image/{hash}` управляют image dictionary напрямую. Требуются `ADMIN_API_KEY` и signed admin-panel headers `X-Admin-Panel-*` с секретом `ADMIN_PANEL_REQUEST_SIGNING_SECRET` или `MODERATION_ADMIN_PANEL_SIGNING_SECRET`.
- `POST /admin/image` принимает либо готовый `hash`, либо `multipart` image file; для файла сервис сам считает `sha256` + `dhash`.
- Для изображений в БД хранится canonical hash и source (`admin|auto`).

Производительность
- Лексикон и хэши кешируются в памяти.
- SimHash используется как дешёвый embedding‑суррогат.
- Маскирование только для отдельных токенов, не для всего текста.
- Обработка Kafka выполняется несколькими worker-горутинами (`MODERATION_KAFKA_WORKERS`).

## Внутренние блоки

Лексикон
- Файл: `moderation-service/internal/app/lexicon_data.go`.
- Содержит списки `hard` и `soft` базовых терминов и словарь контекстных подсказок.
- При старте сервис синхронизирует built‑in термины с БД.

Нормализация
- Файл: `moderation-service/internal/app/lexicon.go`.
- Избавляется от пробелов/символов, приводит к базе, сглаживает повтор.

Хранилище
- Файл: `moderation-service/internal/adapters/db/repository.go`.
- MongoDB коллекции: `lexicon_terms`, `term_reports`, `image_hashes`, `image_reports`, `moderation_state`, `moderation_meta`.
- Индексы создаются автоматически при старте (`EnsureIndexes`).

HTTP слой
- Файл: `moderation-service/internal/adapters/http/handlers.go`.
- Основные ручки: `/moderate/text`, `/moderate/file`, `/reports/*`, `/admin/*`, `/health`.

Kafka pipeline
- Файл: `moderation-service/internal/app/pipeline.go`.
- Файл: `moderation-service/internal/adapters/kafka/queue.go`.
- Pipeline принимает `payload_type=text|image`.
- Для `image` job использует поле `image_hash`; в result пишет `image_hash`, `image_status`, `needs_blur`, `warnings`.
- Публикация результатов выполняется в JSON-формате.
- Для EOD используется коллекция состояния `moderation_state` и мета-ключ `last_eod_lexicon_version`.

Конфигурация
- Файл: `moderation-service/internal/infra/config.go`.
- Все пороги задаются через env.
- Подключение к MongoDB задаётся через `MONGODB_URI` и `MONGODB_DATABASE`.
- Для user-facing SSO используются `MODERATION_USER_SERVICE_BASE_URL` и `MODERATION_USER_SERVICE_TIMEOUT_SECONDS`.
- Для pipeline используются:
  - `MODERATION_KAFKA_BROKERS`
  - `MODERATION_KAFKA_PROJECT_JOBS_TOPIC` / `MODERATION_KAFKA_PROJECT_RESULTS_TOPIC`
  - `MODERATION_KAFKA_CHAT_JOBS_TOPIC` / `MODERATION_KAFKA_CHAT_RESULTS_TOPIC`
  - `MODERATION_KAFKA_PROJECT_GROUP_ID`
  - `MODERATION_KAFKA_CHAT_GROUP_ID`
  - `MODERATION_KAFKA_WORKERS`
  - `MODERATION_EOD_ENABLED`
  - `MODERATION_EOD_HOUR`
  - `MODERATION_EOD_MINUTE`
  - `IMAGE_BLOCK_DISTANCE`
  - `IMAGE_WARN_DISTANCE`
