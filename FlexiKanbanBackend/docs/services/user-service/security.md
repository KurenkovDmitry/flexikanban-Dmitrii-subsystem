# User Service - безопасность

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [User Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [security](security.md) | [sso](sso.md) | [data](data.md) | [outbox](outbox.md)

HTTP-поверхность
- `/api/users/register`, `/api/users/confirm`, `/api/users/forgot-password` - публичны.
- `/api/users/auth/login`, `/api/users/auth/refresh`, `/api/users/auth/logout` - публичны и перечислены явно; весь остальной `/api/users/auth/**` автоматически не открывается.
- `/api/users/internal/**` - требует `X-Internal-Token` на уровне Spring Security; контроллер дополнительно перепроверяет токен как defense in depth.
- `/api/**` (всё остальное) - требует Bearer JWT.
- Публичны только `/swagger-ui.html`, `/swagger-ui/**`, `/v3/api-docs/**`, `/.well-known/**`, `/oauth2/introspect`, `/actuator/health`, `/actuator/info`, `/actuator/prometheus`.
- Для всех прочих HTTP-путей работает deny-by-default fallback chain.

JWT
- Алгоритм: `RS256`.
- Ключи: `classpath:keys/jwt-private.pem` и `classpath:keys/jwt-public.pem`.
- Для controlled rotation можно дополнительно задать `jwt.keys.additional-public` и `jwt.additional-key-ids`, чтобы сервис одновременно публиковал и принимал legacy public key по `kid`.
- `issuer`: `jwt.issuer` (по умолчанию `http://user-service:8080`).
- `audience`: `jwt.audience` (по умолчанию `flexikanban-services`).
- `key id`: `jwt.key-id`; если не задан, вычисляется из public key.
- TTL access token: 15 минут.
- TTL refresh token: `jwt.refresh-token.expiration-ms`; это значение теперь реально используется и для БД-хранилища refresh token, а не только описано в конфиге.
- Базовые claims access token: `user_id`, `safe_mode`, `roles`, `session_id` (для обычных пользовательских сессий), а также стандартные `sub`, `iss`, `aud`, `exp`, `iat`, `jti`.
- `AccessTokenClaimsFactory` теперь является единым источником правды для этих claims: один и тот же helper используется при выпуске access token в `AuthController`, при перевыпуске токена в `ProfileController` и при восстановлении authorities в `JwtAuthenticationFilterRS`.
- `JwtTokenProviderRS` теперь оставлен тонким фасадом: `JwtKeyMaterialLoader` отвечает за чтение PEM и сбор verification key set, `JwtJwkPublisher` за публикацию активного и legacy JWK, `JwtTokenGenerator` за выпуск access/refresh JWT. Внешний bean API и набор `jwt.*` properties при этом не менялись.
- `roles` сериализуются как список строк `ROLE_*` без дублей.
- `JwtTokenProviderRS.parse(...)` теперь использует единый parser-контракт для JWT, выпущенных самим сервисом: подпись, `issuer`, `audience` и срок жизни проверяются одинаково и для access JWT, и для вспомогательного JWT-refresh, который может создаваться этим провайдером в тестовых/служебных сценариях.
- Если в JWT header есть `kid`, провайдер выбирает public key адресно из активного и legacy набора. Если `kid` отсутствует, для обратной совместимости используется текущий активный public key.
- Custom claims перед подписью санитизируются: внешняя карта не может молча переопределить зарезервированные поля `sub`, `iss`, `aud`, `exp`, `iat`, `jti`, `nbf`.
- `JwtAuthenticationFilterRS` восстанавливает Spring authorities только из строковых значений `roles` или `roles[].authority`; мусорные/битые элементы claims намеренно игнорируются.
- При чтении входящего JWT filter не добавляет `ROLE_USER` автоматически, если `roles` claim отсутствует совсем: это сделано специально, чтобы старые или внешние legacy токены не получали новые полномочия постфактум.
- Пустой `sub` в JWT считается невалидным auth-контекстом: фильтр очищает `SecurityContext` и пропускает запрос дальше как анонимный, не раскрывая токен в логах.
- Если в пользовательском access token есть `session_id`, `JwtAuthenticationFilterRS` дополнительно сверяет его с активной refresh-сессией. Это закрывает окно, когда устройство раньше могло жить до конца TTL access token даже после ручного завершения своей сессии.

Refresh token
- Хранится в cookie.
- Для refresh cookie выставляются `HttpOnly`, конфигурируемые `SameSite/Path`, а имя cookie и `Domain` при необходимости тоже берутся из `app.cookies.*`.
- TTL refresh cookie теперь конфигурируется отдельно и по умолчанию синхронизирован с `jwt.refresh-token.expiration-ms`, чтобы браузер не терял cookie раньше server-side refresh token.
- Пустое значение refresh cookie на входе теперь трактуется как отсутствие cookie, а не как “псевдо-токен” из пустой строки.
- `SameSite=None` без `Secure` теперь не проходит: сервис режет такую конфигурацию/запрос как неконсистентные.
- На стороне БД новые refresh token сохраняются не в plaintext, а как `SHA-256` в `refresh_tokens.token_hash`; legacy колонка `token` пока оставлена только для мягкого rollout старых cookie.
- Сервис поддерживает несколько параллельных browser/device-сессий на один аккаунт: каждый успешный login создаёт отдельный refresh token и не выбивает другие браузеры.
- Refresh flow ротирует только предъявленный refresh token текущей сессии и заново записывает cookie именно для этой сессии.
- Invalid refresh token теперь всегда даёт стабильный `401` и очищает cookie, чтобы клиент не держал заведомо битое значение.
- Logout инвалидирует только текущий refresh token из cookie и очищает cookie этой сессии; отдельный logout-all endpoint пока не введён.
- Именно из этой refresh-записи теперь берётся `session_id` для новых пользовательских access JWT. Поэтому удаление записи в `/profile/sessions` или обычный logout гасит не только будущий refresh, но и уже выданный access token на ближайшем защищённом запросе.

JWT lifecycle
- Access JWT по-прежнему остаётся self-contained по подписи и базовым claims, но пользовательские токены с `session_id` теперь дополнительно завязаны на server-side refresh-сессию.
- Новый login в другом браузере всё ещё не отзывает соседние access JWT автоматически, но ручное завершение конкретной сессии теперь прекращает принимать и связанный access token на следующем защищённом запросе, не дожидаясь полного TTL.

Публичный lifecycle аккаунта
- `confirm` больше не прокидывает наружу сырые тексты внутренних исключений.
- В redirect после подтверждения используются только безопасные reason-коды.
- `user.confirm.redirect-url` валидируется на старте как абсолютный `http/https` URL без user-info.
- Новые confirmation token в БД тоже сохраняются как `SHA-256` в `confirmation_token.token_hash`; старые plaintext-ссылки всё ещё поддерживаются на переходный период через legacy fallback lookup.
- `forgot-password` всегда отвечает одинаково успешно и пишет в лог только маскированный email, чтобы не усиливать user enumeration.
- Временный пароль для `forgot-password` теперь генерируется через `SecureRandom`, а не через `Math.random()`, и всегда содержит хотя бы одну заглавную букву, одну строчную букву и одну цифру.
- Login и register теперь проходят раннюю DTO-валидацию до основной бизнес-логики; для login битый payload получает `400` с кодом `INVALID_AUTH_REQUEST`.
- Неподтверждённый email в auth-flow возвращает стабильный машинный код `EMAIL_NOT_CONFIRMED`; при необходимости controller может отдать и более узкий код, не меняя HTTP-структуру ответа.
- HTML-шаблоны confirmation/reset экранируют имя пользователя, ссылку и временный пароль перед вставкой в письмо, чтобы исключить HTML/XSS-инъекции на уровне email-разметки.
- Confirmation link дополнительно проверяется как абсолютный `http/https` URL без `user-info`, поэтому ошибочная конфигурация не превращается в произвольный `href` внутри письма.

Внутренний REST-контур
- Internal API теперь не считается «просто публичным HTTP с ручной проверкой в контроллере».
- Проверка `X-Internal-Token` вынесена в отдельный security filter chain.
- В контроллере токен сравнивается в constant-time стиле через `MessageDigest.isEqual(...)`.
- Если `USER_INTERNAL_API_TOKEN` не задан, internal API отвечает `503`, а не работает в полураскрытом режиме.
- Для impersonation token добавлены ограничения: max TTL, валидация `requestedBy`, запрет на `deleteAccessExpiresAt > expiresAt`, audit-логирование без утечки токена и deny-by-default policy для привилегированных target user.
- Для `/api/users/internal/roles/admin` добавлен отдельный controller-level токен `X-Internal-Admin-Token`; без него операции выдачи/отзыва/list admin-ролей получают `403`, а при отсутствии server-side секрета — `503`.
- Ошибки trusted client storage больше не раскрывают наружу конкретные SQL/driver детали.
- При создании trusted client право introspection теперь по умолчанию не выдается, если его явно не запросили.
- Пустое тело create/update для trusted client больше не приводит к косвенным fallback-эффектам или скрытому no-op.

Introspection и trusted clients
- `POST /oauth2/introspect` принимает trusted client через Basic auth или form credentials.
- При валидном trusted client и невалидном access token ответом будет `{"active": false}`, а не `401`.
- При валидном токене introspection отдаёт также impersonation-поля `act_as`, `impersonated_by`, `impersonation_expires_at`, `delete_access`, `delete_access_expires_at`, `token_purpose`, если они есть.
- Жёсткий reject всех токенов без `token_purpose` пока сознательно не включён: старые выпущенные токены ещё не содержат этот claim.

Actuator и служебные endpoint-ы
- Внешне опубликованы только `health`, `info`, `prometheus`.
- Конфигурация `management.endpoints.web.exposure.include` по умолчанию больше не равна `*`.
- Это снижает риск случайно открыть чувствительные диагностические endpoint-ы в production.

CORS
- `allowed origins` больше не зашиты в Java-коде.
- Настройка вынесена в `app.security.cors.*`.
- По умолчанию разрешён только локальный фронт `http://localhost:5173`.

Защита от brute force
- Логин защищён тремя лимитами с хранением состояния в БД, поэтому ограничения не сбрасываются при рестарте инстанса.
- `source + login`: защита от перебора пароля по одному аккаунту.
- `source + password`: защита от password-spray, когда один пароль гоняют по разным логинам с одного источника.
- `source`: более мягкий общий лимит на смешанный перебор логинов и паролей с одного источника.
- Все `security.auth-throttle.*` значения теперь валидируются на старте сервиса.
- `AuthThrottleService` логирует факт срабатывания блокировки и insert-race без сырых email/password/IP; в логах остаются только scope, число попыток и `retryAfterSeconds`.
- Сущность `AuthThrottleEntry` по-прежнему опирается на pessimistic lock в репозитории; отдельный `@Version` пока сознательно не добавлялся, чтобы не смешивать два разных механизма конкуррентного контроля без отдельного аудита.

Пароли
- Используется `BCryptPasswordEncoder`.
- Strength задаётся через `security.password.strength` и валидируется в диапазоне enterprise-safe значений.
- В схеме проверки по-прежнему используется комбинация `salt + password`, после чего результат сверяется с BCrypt-хэшем.
- PasswordEncoder теперь умеет работать и с pepper: новые хэши создаются через `security.password.pepper.current`, а проверка при необходимости последовательно пробует текущий pepper, список `security.password.pepper.accepted` и legacy fallback без pepper.
- Такой контракт позволяет включать pepper без мгновенной миграции всех пользовательских паролей и `trusted client` secret-ов в БД.
- `UserSecurityPrincipal.eraseCredentials()` теперь дополнительно очищает и пользовательскую соль, чтобы она не жила в памяти дольше, чем нужно для проверки логина.
- `PasswordService` валидирует `user != null` и непустой пароль ещё до записи соли/хэша, чтобы не получать скрытые `NullPointerException` внутри auth-flow.
- `UserValidator.validatePassword(...)` больше не держит противоречивое правило “кириллическая заглавная буква разрешена, а кириллическая строчная нет”: строчная кириллица теперь тоже валидна.
- Если pepper не задан, сервис остаётся в совместимом legacy-режиме без него; список `accepted` нельзя включать без активного `current`, и это валидируется на старте.

Аватары и профиль
- `AvatarStorageService` теперь принимает только PNG/JPEG; GIF заблокирован и по MIME-типу, и по реально распознанному формату изображения.
- Конфиг `avatar.storage.*` валидируется на старте: location/base-url не должны быть пустыми, все числовые лимиты обязаны быть положительными.
- При загрузке аватара сервис пишет безопасные логи об успешном сохранении и отказах валидации, не логируя содержимое файла.
- `UserValidator.validateImageUrl(...)` теперь проверяет URL через `URI`, а не через `startsWith("http")`; query-параметры и верхний регистр расширения больше не ломают валидацию.
- Email-валидация в `UserValidator` стала строже по структуре адреса и поддерживает IDN-домены, но full RFC 5322 / SMTPUTF8 экзотика сознательно не включалась без отдельного контрактного rollout.
- `ProfileService` больше не полагается на "идеальный" `SecurityContext`: отсутствие аутентификации или пустой `Authentication.getName()` теперь переводится в явную ошибку вместо случайного `NullPointerException`.
- Снимок пользователя для profile-outbox теперь копирует `Who` и `Roles` отдельными объектами, чтобы snapshot не менялся задним числом вместе с managed-сущностью.
- `ProfileControllerAdvice` централизованно держит web-контракт profile endpoint-ов: `profile/update` стабильно возвращает `UpdateUserResponse` на `400/500`, а ошибки удаления сессии нормализуются в `404` с кодом `SESSION_NOT_FOUND`.
- При этом внутренние 500 в `profile/update` теперь диагностируются точнее: лог различает сбой сохранения профиля (`ProfileService`/outbox/БД) и сбой перевыпуска access token после уже успешного update, не меняя наружный DTO-контракт.

Что важно понимать про gRPC
- gRPC security auto-config сейчас выключена в `application.yml`.
- Текущий `project-service` client использует insecure transport и не шлёт auth metadata.
- Поэтому gRPC user sync пока надо размещать только во внутренней сети или за отдельным сетевым контуром.
- Клиент `user-service` -> `email-service` тоже по умолчанию остаётся на plaintext transport, потому что server-side TLS/mTLS для gRPC у `email-service` пока не раскатан.
- `UserSyncGrpcService` валидирует битый `last_sync_timestamp` как `INVALID_ARGUMENT` и не отдаёт клиенту сырые Java stack trace через gRPC status description.
- TODO на TLS/mTLS/Bearer в коде оставлен специально с пояснением, потому что это требует согласованного rollout обеих сторон.
- `EmailServiceClient` теперь навешивает deadline на каждый RPC, проверяет прикладной `success` в ответе и пишет в лог только маскированный email плюс технические длины, а не тему/HTML письма.

Где смотреть
- HTTP security: ../../../user-service/src/main/java/com/flexikanban/userservice/config/SecurityConfig.java
- Internal token filter: ../../../user-service/src/main/java/com/flexikanban/userservice/config/InternalApiTokenAuthenticationFilter.java
- Password config: ../../../user-service/src/main/java/com/flexikanban/userservice/config/PasswordConfig.java
- Auth throttle config: ../../../user-service/src/main/java/com/flexikanban/userservice/config/AuthThrottleProperties.java
- JWT provider: ../../../user-service/src/main/java/com/flexikanban/userservice/security/jwt
- JWT key material loader: ../../../user-service/src/main/java/com/flexikanban/userservice/security/jwt/JwtKeyMaterialLoader.java
- JWT JWK publisher: ../../../user-service/src/main/java/com/flexikanban/userservice/security/jwt/JwtJwkPublisher.java
- JWT token generator: ../../../user-service/src/main/java/com/flexikanban/userservice/security/jwt/JwtTokenGenerator.java
- Access token claims factory: ../../../user-service/src/main/java/com/flexikanban/userservice/security/jwt/AccessTokenClaimsFactory.java
- AuthController: ../../../user-service/src/main/java/com/flexikanban/userservice/controller/AuthController.java
- ProfileController: ../../../user-service/src/main/java/com/flexikanban/userservice/controller/ProfileController.java
- UserController: ../../../user-service/src/main/java/com/flexikanban/userservice/controller/UserController.java
- InternalController: ../../../user-service/src/main/java/com/flexikanban/userservice/controller/InternalController.java
- OIDC/JWKS controller: ../../../user-service/src/main/java/com/flexikanban/userservice/controller/OidcDiscoveryController.java
- Introspection controller: ../../../user-service/src/main/java/com/flexikanban/userservice/controller/TokenIntrospectionController.java
- Email gRPC client: ../../../user-service/src/main/java/com/flexikanban/userservice/email/EmailServiceClient.java
- Email templates: ../../../user-service/src/main/java/com/flexikanban/userservice/email/EmailTemplates.java
