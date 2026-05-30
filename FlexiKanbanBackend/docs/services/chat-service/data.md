# Chat Service - данные и схема

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Chat Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [data](data.md)


Хранение
- Cassandra используется как основное хранилище сообщений и метаданных чатов.
- В таблицах сообщений хранятся:
  - `content` (JSON-пейлоад с `content`, `attachments`, `attributes`),
  - `content_moderated` (текст после модерации),
  - `moderation_status` (`pending|ready|error`).
- В строках сообщений также лежит snapshot отправителя (`sender_data`), но он не переписывается массово при смене имени или аватара пользователя.
- Для актуальных данных профиля используется отдельная таблица `user_profile_by_id`:
  - `user_id`,
  - `display_name`,
  - `avatar_url`,
  - `email`,
  - `safe_mode`,
  - `updated_at`.
- При чтении chat-service гидрирует sender/member/interlocutor из `user_profile_by_id`, поэтому новые аватарки и display name отражаются без переписывания исторических message rows в Cassandra.
- Бинарные данные вложений хранятся в файловой директории (`CHAT_ATTACHMENTS_STORAGE_DIR`), а не в Cassandra.
- Бинарные данные аватаров в chat-service не хранятся: сервис держит только путь и проксирует запрос в `user-service` или `project-service` по подписанному URL.

Синхронизация профилей
- При старте сервис может сделать full sync профилей из `user-service` по gRPC.
- После старта актуальность поддерживается Kafka consumer'ом `user-sync`, который делает upsert в `user_profile_by_id`.
- Такой подход убирает необходимость обновлять уже записанные сообщения в Cassandra каждый раз, когда пользователь меняет аватар или имя.

Политики хранения вложений
- Включены ограничения:
  - TTL файлов (`CHAT_ATTACHMENTS_RETENTION`),
  - общий лимит storage (`CHAT_ATTACHMENTS_MAX_STORAGE_BYTES`),
  - фоновая очистка (`CHAT_ATTACHMENTS_PRUNE_INTERVAL`).
- При исчерпании лимита storage upload отклоняется с `507 Insufficient Storage`.

Инициализация схемы
- HTTP: POST /internal/schema
- gRPC: InitializeSchema

Где смотреть
- Cassandra репозиторий: ../../../chat-service/internal/adapters/repository
- HTTP endpoint: ../../../chat-service/internal/adapters/http/server.go
- Attachment storage/cleanup: ../../../chat-service/internal/adapters/http/attachments.go
- README: ../../../chat-service/README.md
