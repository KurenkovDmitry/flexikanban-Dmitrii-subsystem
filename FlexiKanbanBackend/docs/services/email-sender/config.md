# Email Sender - конфигурация

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Sender](README.md)
- Разделы: [config](config.md) | [kafka](kafka.md) | [smtp](smtp.md)


Основное (application.yml)
- spring.kafka.bootstrap-servers - Kafka brokers.
- spring.kafka.consumer.* - базовые настройки консьюмера (manual ack, offsets, read_committed).
- spring.mail.accounts - список аккаунтов "user:pass".
- spring.mail.routing.priority-index - индекс SMTP аккаунта для `email-priority`.
- spring.mail.routing.proto-index - индекс SMTP аккаунта для `email-proto`.
- app.kafka.consumer.priority-group-id / proto-group-id - раздельные consumer groups.
- app.kafka.consumer.priority-concurrency / proto-concurrency - раздельная параллельность по топикам.
- app.kafka.executors.priority.* / app.kafka.executors.proto.* - размеры thread pools для listener executors.
- spring.mail.host/port - SMTP сервер.
- logging.loki.url - endpoint Loki (включается при профиле `monitoring`).
- management.* - Prometheus/Actuator.
- auth.jwt.issuer / auth.jwt.audience / auth.jwt.jwks-url - SSO проверка Bearer JWT для HTTP-слоя сервиса.
- auth.jwt.jwks-url при пустом значении собирается как `<issuer>/.well-known/jwks.json`.
- HTTP security stateless; реально открытым оставлен только `/actuator/**`.

Профили логирования
- `prod` - только консольные логи.
- `prod,monitoring` - консоль + отправка логов в Loki.

Для docker-compose
- `EMAIL_SENDER_PROFILES` - профиль `email-sender` (по умолчанию `prod,monitoring`).
- `EMAIL_SENDER_LOGGING_LOKI_URL` - Loki URL для отправки логов.
- `AUTH_JWT_ISSUER` - ожидаемый issuer access token `user-service`.
- `AUTH_JWT_AUDIENCE` - ожидаемый audience access token.
- `AUTH_JWT_JWKS_URL` - URL JWKS `user-service`; если не задан, собирается из issuer.

Где смотреть
- Конфиг: ../../../email-sender/src/main/resources/application.yml
