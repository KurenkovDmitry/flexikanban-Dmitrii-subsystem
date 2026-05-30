# User Service

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [User Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [security](security.md) | [sso](sso.md) | [data](data.md) | [outbox](outbox.md)

Коротко
- Spring Boot сервис управления пользователями, аутентификацией и внутренними служебными сценариями.
- REST API живёт под `/api/**`, Swagger включён, а HTTP-поверхность работает по принципу deny-by-default.
- Публичными оставлены только нужные точки входа: регистрация, подтверждение email, восстановление пароля, login/refresh/logout, discovery/JWKS/introspection, Swagger и ограниченный набор actuator endpoint-ов.
- Auth-контур поддерживает несколько параллельных браузерных сессий: новый login не выбивает соседние refresh-сессии, а logout работает только для текущей cookie.
- JWT/JWKS контур теперь умеет controlled key rotation: сервис может одновременно публиковать активный и legacy public key и валидировать входящие токены по `kid`.
- Внутри security/jwt `JwtTokenProviderRS` оставлен фасадом: загрузка ключей, JWK-публикация и генерация токенов разнесены по отдельным helper-классам без смены внешних endpoint-ов и `jwt.*` конфигурации.
- Базовые claims access token теперь собираются централизованно через общий helper: `AuthController`, `ProfileController` и `JwtAuthenticationFilterRS` используют один и тот же контракт `user_id/safe_mode/roles`.
- Внешние ответы контроллеров нормализованы: `forgot-password` всегда отвечает одинаково, `confirm` отдаёт только безопасные reason-коды, а invalid refresh возвращает стабильный `401` и очищает refresh cookie.
- Internal REST API под `/api/users/internal/**` закрыт отдельной проверкой `X-Internal-Token` на уровне Spring Security и дополнительно перепроверяется в контроллере.
- Самые чувствительные internal-операции по управлению admin-ролями теперь дополнительно требуют отдельный `X-Internal-Admin-Token`, чтобы они не делили тот же секрет со всем остальным internal API.
- Internal impersonation теперь ограничен по TTL, валидирует `requestedBy` через конфигурацию и по умолчанию запрещён для привилегированных target user; refresh token использует тот же TTL, что задан в `jwt.refresh-token.expiration-ms`.
- Новые refresh/confirmation token теперь хранятся в БД через SHA-256 hash, а legacy plaintext-колонки оставлены только для мягкого rollout уже выданных cookie и email-ссылок.
- `service`-слой тоже приведён к фактическому security-контракту: временный пароль генерируется через `SecureRandom`, аватары принимают только PNG/JPEG, profile/update делает честный snapshot для outbox, а email в основных user-flow теперь нормализуется централизованно.
- Парольный контур теперь поддерживает мягкий rollout pepper: новые BCrypt-хэши могут создаваться через `security.password.pepper.current`, а проверка остаётся совместимой со старыми hash без pepper и с legacy pepper из `security.password.pepper.accepted`.
- `validation/web` слой тоже синхронизирован с реальным контрактом: `UserValidator` строже валидирует email/URL/пароль, а `CookieUtil` теперь конфигурирует имя/domain/TTL refresh cookie и fail-fast режет `SameSite=None` без `Secure`.
- Profile web-контур тоже нормализован: `profile/update` держит стабильный DTO-ответ на `400/500`, а `DELETE /api/users/profile/sessions/{sessionId}` возвращает предсказуемый `404` с кодом `SESSION_NOT_FOUND`.
- gRPC user sync сейчас остаётся внутренним контуром без включённой transport security; фактический порт по умолчанию `9093`.
- `UserSyncGrpcService` теперь валидирует `last_sync_timestamp`, читает пользователей из БД уже в стабильном порядке `updatedAt/id` и возвращает детерминированный `sync_timestamp` как watermark по реально отданным данным, а не по текущему времени сервера.
- В user-sync snapshot теперь входит и `technical_newsletter_subscribed`: downstream-сервисы получают этот флаг через sync-контракт, а не через отдельный internal REST lookup специально для notification flow.
- gRPC `SyncUsers` пока остаётся unary-методом без pagination/server streaming: full sync должен вернуть весь matching snapshot за один ответ, а вводить курсоры или server-side batching можно только синхронным rollout protobuf и клиентов в `project-service` и `chat-service`.
- `repository`-слой в user-service приведён к фактическому поведению: для trusted clients появились явные security-lookups по `clientId`, для marketing-сегмента email выдаются уже очищенными/уникальными и только при активном consent (`marketingNewsletterSubscribed + marketingConsentGivenAt`), а для refresh/confirmation token добавлены cleanup и узкие lookup-методы без ломки legacy rollout.
- Интеграция с `email-service` по gRPC использует явный deadline, корректно закрывает канал при shutdown и пишет в логи только маскированный email; transport по умолчанию остаётся plaintext до отдельного TLS rollout обеих сторон.
- HTML-шаблоны confirmation/reset теперь экранируют динамические значения и дополнительно не принимают небезопасные confirmation-ссылки вне абсолютных `http/https` URL.
- Kafka/outbox слой теперь типизирует `aggregate/type` через enum, хранит `aggregate_type` и `updated_at`, fail-fast роняет бизнес-операцию при неуспешной записи outbox, валидирует битые payload/ack и пишет Micrometer-метрики publish/ack.
- Хранение: PostgreSQL (JPA), интеграции: Kafka outbox/user sync, email-service, JWKS/SSO.

Что читать дальше
- [API](api.md)
- [Конфигурация](config.md)
- [Безопасность и JWT](security.md)
- [SSO и межсервисная авторизация](sso.md)
- [Данные и модели](data.md)
- [Outbox + Kafka sync](outbox.md)

Полезные исходники
- Контроллеры: ../../../user-service/src/main/java/com/flexikanban/userservice/controller
- Конфиг приложения: ../../../user-service/src/main/resources/application.yml
- HTTP security: ../../../user-service/src/main/java/com/flexikanban/userservice/config/SecurityConfig.java
- JWT и security: ../../../user-service/src/main/java/com/flexikanban/userservice/security
- Outbox: ../../../user-service/src/main/java/com/flexikanban/userservice/outbox
- Kafka: ../../../user-service/src/main/java/com/flexikanban/userservice/kafka
- Диаграммы (C4 + mindmap): ../../diagrams/c4/flexikanban/flexikanban-user-service-components.puml, ../../diagrams/c4/flexikanban/flexikanban-user-service-mindmap.puml
