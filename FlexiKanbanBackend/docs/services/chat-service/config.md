# Chat Service - конфигурация

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Chat Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [data](data.md)


Основные переменные окружения (CHAT_*)
- CHAT_HTTP_ADDR - HTTP адрес (по умолчанию :8086).
- CHAT_GRPC_ADDR - gRPC адрес (по умолчанию :9095).
- CHAT_GRPC_UI_ENABLED - включить grpcui.
- CHAT_GRPC_UI_ADDR - адрес grpcui (по умолчанию :8090).
- CHAT_ALLOWED_ORIGINS - разрешённые Origin для WS/HTTP (через запятую).
- CHAT_USER_FRIEND_INVITE_BASE_URL - базовый URL для self-invite/deep-link в personal chat (по умолчанию `/friends/invite`).
- CHAT_CASSANDRA_HOSTS - список хостов Cassandra.
- CHAT_CASSANDRA_KEYSPACE - keyspace (по умолчанию flexikanban_chat).
- CHAT_SCHEMA_AUTO_MIGRATE - авто‑создание схемы.
- CHAT_KAFKA_BROKERS - Kafka brokers.
- CHAT_KAFKA_TOPIC - Kafka topic для событий чата.
- CHAT_PROJECT_SERVICE_BASE_URL - базовый URL project-service для proxy-запросов к avatar/project ресурсам.
- CHAT_PROJECT_VALIDATE_URL - URL project-service для проверки chat-token.
- CHAT_PROJECT_INTERNAL_TOKEN - внутренний токен для доступа к project-service validate.
- CHAT_PROJECT_VALIDATE_TIMEOUT - таймаут HTTP-запросов в project-service/user-service proxy.
- CHAT_USER_SERVICE_BASE_URL - базовый URL user-service для proxy-запросов к user avatar.
- CHAT_INTERNAL_TOKEN - внутренний токен для админ‑эндпоинтов chat-service.
- CHAT_WS_RATE_LIMIT - лимит сообщений в секунду для WS (по умолчанию 10).
- CHAT_WS_MAX_MESSAGE_BYTES - макс размер входящего WS сообщения (по умолчанию 65536).
- CHAT_WS_SAFE_MODE_REFRESH_INTERVAL - период фоновой перепроверки safe mode для WS-клиентов.
- CHAT_ATTACHMENTS_STORAGE_DIR - директория хранения файлов вложений.
- CHAT_ATTACHMENTS_MAX_FILES - максимум вложений на сообщение.
- CHAT_ATTACHMENTS_MAX_FILE_SIZE_BYTES - максимум размера одного файла.
- CHAT_ATTACHMENTS_MAX_TOTAL_SIZE_BYTES - максимум суммарного размера файлов в одном сообщении.
- CHAT_ATTACHMENTS_MAX_REQUEST_BYTES - максимум размера multipart-запроса.
- CHAT_ATTACHMENTS_RETENTION - TTL вложений (например `168h`).
- CHAT_ATTACHMENTS_MAX_STORAGE_BYTES - общий лимит диска под вложения.
- CHAT_ATTACHMENTS_PRUNE_INTERVAL - интервал фоновой очистки вложений.
- CHAT_MODERATION_ENABLED - включить moderation pipeline для чатов.
- CHAT_MODERATION_BROKERS - Kafka brokers для moderation pipeline.
- CHAT_MODERATION_JOBS_TOPIC - topic заданий модерации.
- CHAT_MODERATION_RESULTS_TOPIC - topic результатов модерации.
- CHAT_MODERATION_RESULTS_GROUP_ID - consumer group для чтения результатов.
- CHAT_MODERATION_SOURCE_SERVICE - source_service в moderation payload (обычно `chat-service`).
- CHAT_MODERATION_SAFE_WAIT_TIMEOUT - максимум ожидания moderated-данных в safe mode.
- CHAT_MODERATION_SAFE_POLL_INTERVAL - интервал повторного опроса при ожидании в safe mode.
- CHAT_USER_SYNC_MODE - режим user sync: `kafka` или `disabled`; по умолчанию включён `kafka`.
- CHAT_USER_SYNC_BOOTSTRAP_SERVERS - Kafka brokers для чтения `user-sync`.
- CHAT_USER_SYNC_TOPIC - topic входящих user-sync сообщений.
- CHAT_USER_SYNC_ACK_TOPIC - topic protobuf ack-ответов (`AckStatus`) после обработки `user-sync`; publish ack идёт асинхронно через локальную очередь producer-а.
- CHAT_USER_SYNC_GROUP_ID - consumer group chat-service для user-sync.
- CHAT_USER_SYNC_GRPC_TARGET - gRPC endpoint user-service для bootstrap full sync.
- CHAT_USER_SYNC_GRPC_REQUEST_TIMEOUT - таймаут одного bootstrap sync RPC.
- CHAT_USER_SYNC_GRPC_POLL_INTERVAL - интервал повторной попытки bootstrap sync, если user-service недоступен.
- CHAT_USER_SYNC_GRPC_FULL_SYNC_ON_START - запускать ли bootstrap full sync при старте.
- Текущий `SyncUsers` контракт unary и без pagination/server streaming, поэтому bootstrap full sync ожидает весь snapshot одним ответом; server-side batching без обновления proto/client здесь недопустим.

Совместимость и fallback имён
- Для user-sync сохранены fallback-переменные `USER_SYNC_*`, `KAFKA_USER_SYNC_*`, `KAFKA_BOOTSTRAP_SERVERS_USER_SYNC`.
- Если `CHAT_USER_SYNC_MODE` пуст, сервис пытается читать старое `USER_SYNC_MODE`.

Рекомендации для ограниченного сервера
- Держите `CHAT_ATTACHMENTS_MAX_STORAGE_BYTES` жестко ограниченным (например 2-4 GiB).
- Ставьте `CHAT_ATTACHMENTS_RETENTION` 72h-168h, чтобы storage не рос бесконечно.
- `CHAT_ATTACHMENTS_PRUNE_INTERVAL` 10m-30m обычно достаточно.
- `CHAT_ATTACHMENTS_MAX_REQUEST_BYTES` не должен быть сильно больше `CHAT_ATTACHMENTS_MAX_TOTAL_SIZE_BYTES`.
- Для production лучше оставлять `CHAT_USER_SYNC_GRPC_FULL_SYNC_ON_START=true`, чтобы после деплоя локальный кэш профилей восстановился без ожидания новых Kafka-событий.

Где смотреть
- Полная конфигурация: ../../../chat-service/internal/infra/config/config.go
- README: ../../../chat-service/README.md
