# User Service - конфигурация

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [User Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [security](security.md) | [sso](sso.md) | [data](data.md) | [outbox](outbox.md)

Основное (`application.yml`)
- `spring.datasource.url/username/password` берутся из env (`USER_SERVICE_DB_*`), секрет БД больше не захардкожен в репозитории.
- `server.port` - HTTP порт (по умолчанию `8080`).
- `grpc.server.port` - gRPC порт (по умолчанию `9093`, переопределяется через `GRPC_PORT`).
- `spring.autoconfigure.exclude=GrpcServerSecurityAutoConfiguration` - gRPC security auto-config сейчас намеренно выключена; текущий gRPC sync считается только внутренним trusted-network каналом.
- `email.service.host/port` - адрес `email-service`.
- `email.service.use-plaintext` - транспорт gRPC-клиента `EmailServiceClient`; по умолчанию `true`, потому что серверная TLS-конфигурация для `email-service` ещё не раскатана согласованно.
- `email.service.rpc-timeout-ms` - deadline одного gRPC-вызова до `email-service`; защищает поток от бесконечного ожидания.
- `spring.kafka.*` - Kafka для outbox и user-sync; producer дополнительно фиксирует `acks=all`, `retries`, `idempotence`, транзакционный `transaction-id-prefix`.
- `app.kafka.topics.user-sync` и `app.kafka.topics.user-sync-response` - имена Kafka topic для публикации user-sync событий и получения downstream ack.
- `app.kafka.publisher.send-timeout-ms` - верхняя граница ожидания broker ack внутри одной async publish-задачи `KafkaPublisher`.
- `app.kafka.publisher.async-threads` - число worker thread-ов для async Kafka publish; по умолчанию `4`.
- `app.kafka.publisher.async-queue-capacity` - размер очереди задач async publish; по умолчанию `100`.
- `app.outbox.processor.batch-size` - размер одной пачки `PENDING`-событий, которую забирает `OutboxProcessor`.
- `app.outbox.processor.fixed-delay-ms` - пауза между циклами `OutboxProcessor`.
- `security.password.strength` - явный BCrypt strength, по умолчанию `12`; сервис валидирует диапазон на старте.
- `security.password.pepper.current` - активный pepper для новых BCrypt-хэшей; если пусто, сервис остаётся в legacy-режиме без pepper.
- `security.password.pepper.accepted` - список legacy pepper через запятую для мягкой ротации; без `current` такая конфигурация считается ошибкой старта.
- `security.auth-throttle.*` - политики throttle для login/password spray/source burst; значения валидируются при старте приложения.
- `app.security.cors.*` - browser CORS, включая `allowed-origin-patterns`, методы, заголовки и `max-age`.
- `app.cookies.name` - имя refresh cookie; по умолчанию `refreshToken`.
- `app.cookies.domain` - необязательный cookie domain; если не задан, остается более узкая host-only cookie.
- `app.cookies.secure` - явное переопределение Secure-флага; допускает только `true`, `false` или пустое значение.
- `app.cookies.same-site` - политика `Strict/Lax/None`; некорректные значения режутся на старте.
- `app.cookies.refresh-token-path` - path refresh cookie; по умолчанию `/api/users`, чтобы cookie доходила и до `/api/users/auth/*`, и до `/api/users/profile/sessions`; должен начинаться с `/`.
- `app.cookies.refresh-token-max-age-ms` - TTL refresh cookie; по умолчанию синхронизирован с `jwt.refresh-token.expiration-ms`.
- `management.endpoints.web.exposure.include` - по умолчанию ограничен списком `health,info,prometheus`, а не `*`.
- `springdoc.*` - Swagger/OpenAPI; версия API берётся из Spring Boot build-info, а если build-info нет, используется runtime fallback.
- `jwt.access-token.expiration-ms` - TTL access token. Для обычных пользовательских JWT он теперь сочетается с server-side `session_id`, поэтому удалённая сессия может быть погашена раньше собственного `exp`.
- `jwt.refresh-token.expiration-ms` - TTL refresh token; это же значение теперь использует `RefreshTokenService` при сохранении и проверке refresh token в БД.
- `jwt.additional-key-ids` - необязательный CSV-список `kid` для legacy public key, публикуемых в JWKS во время ротации.
- `jwt.keys.additional-public` - необязательный CSV-список resource location для legacy public key; эти ключи публикуются в JWKS и используются для проверки старых JWT по `kid`.
- Внутренний split JWT-инфраструктуры не вводил новых env/property: тот же набор `jwt.*` по-прежнему покрывает загрузку ключей, JWK-публикацию и выпуск access/refresh токенов.
- `user.internal.api.token` - токен защиты `/api/users/internal/**`.
- `user.internal.admin-role.token` - отдельный токен для чувствительных операций `/api/users/internal/roles/admin`; если не задан, эти endpoint-ы отвечают `503`.
- `user.internal.impersonation.max-ttl-seconds` - максимальный TTL для internal impersonation token.
- `user.internal.impersonation.requested-by-max-length` - максимальная длина `requestedBy` для internal impersonation.
- `user.internal.impersonation.allow-privileged-targets` - явное разрешение impersonation для привилегированных target user; по умолчанию `false`.
- `user.internal.impersonation.privileged-roles` - список ролей, которые считаются привилегированными целями для impersonation; по умолчанию `ADMIN`.
- `user.confirm.public-base-url` и `user.confirm.redirect-url` - публичные URL для email-confirmation flow; redirect URL валидируется на старте, а confirmation link дополнительно проверяется в шаблоне письма как абсолютный `http/https` адрес без user-info.
- `avatar.storage.*` - папка хранения аватаров и лимиты; сервис валидирует `location/base-url` и все числовые ограничения на старте, чтобы не жить с битой конфигурацией.

Переменные окружения, используемые напрямую
- `USER_SERVICE_DB_URL`, `USER_SERVICE_DB_USERNAME`, `USER_SERVICE_DB_PASSWORD` - подключение к PostgreSQL.
- `GRPC_PORT` - порт gRPC, дефолт `9093`.
- `EMAIL_SERVICE_HOST`, `EMAIL_SERVICE_PORT` - адрес `email-service`.
- `EMAIL_SERVICE_USE_PLAINTEXT` - включает plaintext transport для gRPC-клиента `user-service` -> `email-service`.
- `EMAIL_SERVICE_RPC_TIMEOUT_MS` - timeout одного gRPC-вызова к `email-service`.
- `KAFKA_SYNC_BOOTSTRAP_SERVERS`, `KAFKA_BOOTSTRAP_SERVERS` - Kafka brokers.
- `KAFKA_USER_SYNC_*` - consumer/producer/runtime настройки user-sync Kafka, включая topic публикации и topic ack.
- `APP_KAFKA_PUBLISHER_SEND_TIMEOUT_MS` - timeout ожидания broker ack внутри одной async publish-задачи `KafkaPublisher`.
- `APP_KAFKA_PUBLISHER_ASYNC_THREADS` - число worker thread-ов async publish.
- `APP_KAFKA_PUBLISHER_ASYNC_QUEUE_CAPACITY` - ёмкость очереди async publish-задач.
- `APP_OUTBOX_PROCESSOR_BATCH_SIZE`, `APP_OUTBOX_PROCESSOR_FIXED_DELAY_MS` - размер пачки и частота запуска outbox-обработчика.
- `SPRING_PROFILES_ACTIVE` - профиль Spring.
- `LOGGING_LOKI_URL` - URL Loki push endpoint.
- `USER_SERVICE_PROFILES` - профиль для `user-service` в `docker-compose.yml`.
- `USER_CONFIRM_PUBLIC_BASE_URL`, `USER_CONFIRM_REDIRECT_URL` - публичные URL для подтверждения email.
- `JWT_ISSUER`, `JWT_AUDIENCE`, `JWT_KEY_ID` - параметры JWT/JWKS.
- `JWT_ADDITIONAL_KEY_IDS`, `JWT_ADDITIONAL_PUBLIC_KEYS` - параметры multi-key JWKS и мягкой ротации public key.
- `USER_INTERNAL_API_TOKEN` - внутренний токен для `/api/users/internal/**`.
- `USER_INTERNAL_ADMIN_ROLE_TOKEN` - отдельный токен для операций управления admin-ролями.
- `ADMIN_PANEL_REQUEST_SIGNING_SECRET` или `USER_ADMIN_PANEL_SIGNING_SECRET` - HMAC-секрет для подтверждения REST-вызовов из admin-panel к административным internal endpoint-ам.
- `USER_INTERNAL_IMPERSONATION_MAX_TTL_SECONDS` - верхняя граница жизни impersonation token.
- `USER_INTERNAL_IMPERSONATION_REQUESTED_BY_MAX_LENGTH` - лимит длины `requestedBy`.
- `USER_INTERNAL_IMPERSONATION_ALLOW_PRIVILEGED_TARGETS` - явное разрешение impersonation для привилегированных пользователей.
- `USER_INTERNAL_IMPERSONATION_PRIVILEGED_ROLES` - CSV-список ролей, которые считаются привилегированными целями.
- `SECURITY_PASSWORD_STRENGTH` - сила BCrypt.
- `SECURITY_PASSWORD_PEPPER_CURRENT`, `SECURITY_PASSWORD_PEPPER_ACCEPTED` - активный и legacy pepper для мягкого rollout/ротации BCrypt-хэшей.
- `AUTH_THROTTLE_*` - значения throttle-политик.
- `APP_SECURITY_CORS_ALLOWED_ORIGIN_PATTERNS`, `APP_SECURITY_CORS_ALLOWED_METHODS`, `APP_SECURITY_CORS_ALLOWED_HEADERS`, `APP_SECURITY_CORS_MAX_AGE_SECONDS` - CORS.
- `APP_COOKIES_NAME`, `APP_COOKIES_DOMAIN`, `APP_COOKIES_SECURE`, `APP_COOKIES_SAME_SITE`, `APP_REFRESH_COOKIE_PATH`, `APP_REFRESH_COOKIE_MAX_AGE_MS` - политика refresh cookie.
- `MANAGEMENT_WEB_EXPOSURE_INCLUDE` - список публично публикуемых actuator endpoint-ов.
- `AVATAR_STORAGE_LOCATION`, `AVATAR_STORAGE_BASE_URL`, `AVATAR_MAX_*` - настройки аватаров.

Что важно понимать про service-layer
- `PasswordService` генерирует временный пароль через `SecureRandom` и гарантирует смесь заглавных, строчных символов и цифр.
- `PasswordConfig` теперь умеет мягко включать pepper без одномоментной миграции всех хэшей: новые записи идут через `current`, а проверка допускает `accepted` и legacy fallback без pepper.
- `AvatarStorageService` хранит только PNG/JPEG-аватары; GIF и другие форматы на входе не принимаются.
- `AuthThrottleService` пишет безопасные operational-логи по факту блокировки и insert-race, но не логирует сырые email/password/IP.
- `RefreshTokenService` логирует причины `missing/not_found/expired` без сырого токена; наружный HTTP-контракт при этом не меняется.
- `RefreshTokenService` теперь ещё и подтверждает, что `session_id` из пользовательского access token всё ещё существует в таблице refresh-сессий. За счёт этого удалённый logout/`Это не я` перестаёт зависеть только от TTL access JWT.
- `CookieUtil` теперь валидирует cookie-конфиг на старте, игнорирует пустое значение refresh cookie на входе и не позволяет выпустить `SameSite=None` без `Secure`.
- `UserValidator` поддерживает IDN-домены в email, разбирает URL аватара через `URI` и больше не режет строчную кириллицу в паролях.
- `InternalController` теперь отделяет управление admin-ролями от прочих internal endpoint-ов через отдельный `user.internal.admin-role.token`, а не только через общий internal API token.

Что важно понимать про gRPC сейчас
- Порт по умолчанию: `9093`.
- gRPC security auto-config в `user-service` выключена.
- Текущий клиент `project-service` ходит к `user-service:9093` через insecure transport и не шлёт auth metadata.
- Поэтому gRPC user sync сейчас надо рассматривать как внутренний сетевой канал, а не как внешний защищённый интерфейс.
- `UserSyncGrpcService` принимает `last_sync_timestamp` только в формате ISO-8601 instant; битое значение уходит клиенту как `INVALID_ARGUMENT`, а не как сырое серверное исключение.
- `UserSyncGrpcService` читает данные под явным `transactionManager` из JPA-контура. Это не косметика: в приложении уже есть и `kafkaTransactionManager`, поэтому неявный выбор транзакционного менеджера приводит к runtime-падению gRPC метода.
- `sync_timestamp` в ответе теперь равен `max(updatedAt)` среди реально возвращённых пользователей; если incremental batch пуст, сервис возвращает предыдущий watermark клиента, чтобы не пропускать записи между циклами.
- `SyncUsers` сейчас не умеет pagination/server streaming: full sync возвращает весь matching snapshot одним unary-ответом, поэтому добавлять server-only batch limit нельзя, пока не обновлён protobuf-контракт и клиенты downstream сервисов.
- Отдельный gRPC-клиент до `email-service` тоже сейчас по умолчанию работает во внутреннем plaintext-контуре. Переводить `email.service.use-plaintext=false` безопасно только после согласованного server/client rollout TLS.
- `EmailServiceClient` дополнительно применяет `email.service.rpc-timeout-ms`, проверяет флаг `success` в `SendEmailResponse` и штатно закрывает канал при остановке приложения.

Где смотреть
- Конфиг: ../../../user-service/src/main/resources/application.yml
- HTTP security: ../../../user-service/src/main/java/com/flexikanban/userservice/config/SecurityConfig.java
- Kafka config: ../../../user-service/src/main/java/com/flexikanban/userservice/config/KafkaConfig.java
- Password config: ../../../user-service/src/main/java/com/flexikanban/userservice/config/PasswordConfig.java
- Auth throttle config: ../../../user-service/src/main/java/com/flexikanban/userservice/config/AuthThrottleProperties.java
- Refresh token service: ../../../user-service/src/main/java/com/flexikanban/userservice/service/RefreshTokenService.java
- Email gRPC client: ../../../user-service/src/main/java/com/flexikanban/userservice/email/EmailServiceClient.java
- Email templates: ../../../user-service/src/main/java/com/flexikanban/userservice/email/EmailTemplates.java
