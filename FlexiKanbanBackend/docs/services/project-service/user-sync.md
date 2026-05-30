# Project Service - User Sync

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Project Service](README.md)
- Разделы: [техническая](technical.md) | [бизнесовая](business.md) | [api](api.md) | [данные](data.md) | [user-sync](user-sync.md) | [chat-sync](chat-sync.md) | [storage](storage.md)

Назначение
- Локально хранить минимальные данные пользователя (`id`, `name`, `email`, `avatar`, `enabled`, `locked`, `safe_mode`, `technical_newsletter_subscribed`).
- Уменьшить зависимость от `user-service` в runtime.
- Давать downstream-сценариям `project-service` локальный eligibility-контекст пользователя без отдельного сетевого hop-а в `user-service`.

Режимы работы
- `USER_SYNC_MODE=kafka` (по умолчанию) - слушает Kafka и пишет пользователей в БД.
- `USER_SYNC_MODE=grpc` - периодически ходит в `user-service` gRPC `UserSyncService`, делает full/incremental sync и upsert-ит пользователей в локальное хранилище.
- `USER_SYNC_MODE=mock` - создаёт одного тестового пользователя в локальной БД.
- `USER_SYNC_MODE=disabled/off/none` - полностью выключает синхронизацию.

Kafka
- Консьюмер читает сообщения `User`, валидирует и upsert-ит в таблицу `users` (включая `enabled`, `locked`, `safe_mode`, `technical_newsletter_subscribed`).
- После обработки отправляет ack (если `event id` присутствует) через protobuf enum `AckStatus`: `ACK_STATUS_SUCCESS` или `ACK_STATUS_FAILED`.
- Ack publish не блокирует `HandleMessage`: handler только ставит protobuf `Ack` в локальную async-очередь producer-а, а фоновые worker-ы уже отдельно ждут broker ack и пишут ошибки в лог callback-ом.
- Конфиг Kafka: `KAFKA_USER_SYNC_BOOTSTRAP_SERVERS`, `KAFKA_USER_SYNC_TOPIC`, `KAFKA_USER_SYNC_ACK_TOPIC`, `KAFKA_USER_SYNC_GROUP_ID`.

gRPC
- Конфиг клиента читается из `USER_SYNC_GRPC_TARGET`, `USER_SYNC_GRPC_REQUEST_TIMEOUT`, `USER_SYNC_GRPC_POLL_INTERVAL`, `USER_SYNC_GRPC_FULL_SYNC_ON_START`.
- Дефолтный target: `user-service:9093`.
- Текущая реализация клиента подключается через `insecure.NewCredentials()`.
- В protobuf snapshot теперь входит и `technical_newsletter_subscribed`, поэтому reminder-поток для `notification-service` может фильтроваться прямо в `project-service`, без отдельного internal REST в `user-service`.
- `last_sync_timestamp` должен передаваться как ISO-8601 instant; при битом формате или заведомо слишком будущем значении `user-service` вернёт `INVALID_ARGUMENT`.
- `sync_timestamp` в ответе теперь является watermark по реально отданным данным: это `max(updatedAt)` из batch, а для пустого incremental-ответа сервер возвращает предыдущий watermark без сдвига вперёд.
- Текущий protobuf-контракт `SyncUsers` остаётся unary и без pagination: full sync ожидает полный snapshot за один ответ. Если `user-service` когда-нибудь перейдёт на cursor/server streaming, клиент `project-service` надо обновлять синхронно с новым proto.
- Это означает, что текущий gRPC sync надо размещать только во внутренней trusted сети, пока `user-service` и `project-service` не перейдут на согласованный TLS/mTLS или Bearer metadata rollout.

Mock-пользователь
- `USER_SYNC_MOCK_ID` (UUID) - по умолчанию `00000000-0000-0000-0000-000000000001`.
- `USER_SYNC_MOCK_NAME` - по умолчанию `Standalone User`.
- `USER_SYNC_MOCK_EMAIL` - по умолчанию `standalone@example.local`.
- `USER_SYNC_MOCK_AVATAR_URL` - опционально.

Где смотреть
- Режимы: ../../../project-service-main/internal/sync/mode.go
- gRPC client: ../../../project-service-main/internal/adapters/grpc/client_user.go
- Mock seed: ../../../project-service-main/internal/sync/mock_user.go
- Handler: ../../../project-service-main/internal/sync/handler.go
- Repo: ../../../project-service-main/internal/sync/repository.go
- Kafka consumer/producer: ../../../project-service-main/internal/kafka
