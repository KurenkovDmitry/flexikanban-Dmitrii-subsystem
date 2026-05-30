# Email Service - конфигурация

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [Email Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [grpc](grpc.md) | [kafka](kafka.md)


Основное (application.properties)
- server.port - HTTP порт (8081).
- grpc.server.port - gRPC порт (GRPC_PORT).
- Для gRPC сейчас заданы только базовые `port/address`; отдельные server-side TLS/mTLS настройки в этом сервисе не описаны и не включены.
- spring.mail.* - SMTP настройки (EMAIL_USERNAME/EMAIL_PASSWORD).
- spring.kafka.bootstrap-servers - Kafka brokers.
- spring.kafka.producer.acks - `all` для надежной доставки.
- spring.kafka.producer.properties.enable.idempotence - включено.
- spring.kafka.producer.transaction-id-prefix - префикс producer transaction id.
- app.kafka.topics.priority.name - топик приоритетной отправки (по умолчанию `email-priority`).
- cors.allowed-origins - CORS.
- springdoc.* - Swagger/OpenAPI.
- management.* - Prometheus/Actuator.
- auth.jwt.issuer / auth.jwt.audience / auth.jwt.jwks-url - SSO проверка Bearer JWT от `user-service`.
- Для REST-ручек кроме валидного JWT требуется `roles` claim с `ROLE_ADMIN` или `ROLE_OWNER`.
- auth.jwt.jwks-url при пустом значении собирается как `<issuer>/.well-known/jwks.json`.
- HTTP security stateless: сессии Spring Security отключены.
- logging.loki.url - endpoint Loki (включается при профиле `monitoring`).

Профили логирования
- `prod` - только консольные логи.
- `prod,monitoring` - консоль + отправка логов в Loki.

Для docker-compose
- `EMAIL_SERVICE_PROFILES` - профиль `email-service` (по умолчанию `prod,monitoring`).
- `EMAIL_SERVICE_LOGGING_LOKI_URL` - Loki URL для отправки логов.
- `AUTH_JWT_ISSUER` - ожидаемый issuer access token `user-service`.
- `AUTH_JWT_AUDIENCE` - ожидаемый audience access token.
- `AUTH_JWT_JWKS_URL` - URL JWKS `user-service`; если не задан, собирается из issuer.
- Эти `AUTH_JWT_*` должны быть заданы, если сервис вызывается напрямую из `admin-panel` или других HTTP-клиентов по Bearer access token.
- Bearer token для REST должен быть именно admin/owner token; обычный пользовательский токен будет отвергнут с `403`.

Где смотреть
- Конфиг: ../../../email-service/src/main/resources/application.properties
