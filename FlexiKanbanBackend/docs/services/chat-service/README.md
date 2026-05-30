# Chat Service

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Chat Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [data](data.md)


Коротко
- Go‑сервис чатов: gRPC API + административный HTTP + WebSocket для сообщений.
- Хранение: Cassandra.
- Поддержка вложений в сообщениях (изображения/файлы) через multipart upload.
- Интеграция: Kafka события для других сервисов.
- Асинхронная модерация сообщений через Kafka (`moderation-jobs` / `moderation-results`).
- Safe mode: в ответах возвращается moderated-контент, с ожиданием результата в пределах таймаута.
- Авторизация сообщений: chat-token, выдаваемый project-service.
- Вложениями управляет storage guard: TTL + общий лимит объема + фоновая очистка.
- Локальный кэш профилей пользователей (`user_profile_by_id`) синхронизируется из user-service: bootstrap full sync по gRPC при старте и дальнейшие обновления через Kafka `user-sync`.
- После обработки Kafka `user-sync` chat-service отправляет protobuf `Ack` обратно в `user-service`; `Ack.status` теперь общий enum `AckStatus`, а сама отправка ack вынесена в async producer queue, чтобы handler не ждал Kafka delivery в своём потоке.
- Bootstrap gRPC sync профилей сейчас использует unary `SyncUsers` без pagination/server streaming, поэтому chat-service рассчитывает получить полный snapshot одним ответом и должен обновляться синхронно с любым будущим proto-rollout курсоров/streaming.
- Аватары в ответах чатов отдаются через подписанные proxy-URL chat-service. Такие URL не требуют chat-token, но файлы-вложения по-прежнему защищены токеном.
- WebSocket рассылает не только события сообщений, но и обновления viewer safe mode и изменения профиля пользователя в активных комнатах.

Что читать дальше
- [API (gRPC + HTTP)](api.md)
- [Конфигурация](config.md)
- [Хранилище и схема](data.md)

Полезные исходники
- README сервиса: ../../../chat-service/README.md
- gRPC proto: ../../../chat-service/proto/chat/v1/chat.proto
- HTTP сервер: ../../../chat-service/internal/adapters/http/server.go
- WS хаб: ../../../chat-service/internal/adapters/websocket
- Cassandra репозиторий: ../../../chat-service/internal/adapters/repository
 
## Тестирование
- Покрытие сделано с упором на unit-тесты (core/usecase, HTTP helpers, websocket, projectservice validator, config, cassandra helpers).
- Интеграционные сценарии оставлены минимальными, чтобы CI оставался быстрым и детерминированным.
- Локальный запуск: `cd chat-service && go test ./...`
- CI-обёртка с отчётом: `bash scripts/ci/run-chat-service-tests.sh`
