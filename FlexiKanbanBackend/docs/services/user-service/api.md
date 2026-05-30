# User Service - API

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [User Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [security](security.md) | [sso](sso.md) | [data](data.md) | [outbox](outbox.md)

Базовые публичные маршруты
- `POST /api/users/register` - регистрация пользователя. Успешный ответ теперь содержит `success`, `message`, `code`.
- `GET /api/users/confirm?token=...` - подтверждение email с редиректом на `user.confirm.redirect-url`.
- Lookup confirmation token на сервере теперь идёт по `SHA-256` hash; старые plaintext-ссылки до конца rollout всё ещё принимаются.
- У `confirm` используются только безопасные reason-коды: `TOKEN_NOT_FOUND`, `TOKEN_ALREADY_CONFIRMED`, `TOKEN_EXPIRED`, `CONFIRMATION_FAILED`.
- `POST /api/users/forgot-password` - запуск восстановления пароля; наружу всегда возвращается `200 OK`, чтобы не раскрывать существование аккаунта.
- `forgot-password` всё ещё выдаёт пользователю новый временный пароль по email, но сам пароль теперь генерируется криптографически стойко и не опирается на `Math.random()`.

Аутентификация
- `POST /api/users/auth/login` - логин, отдаёт `accessToken`; битый payload теперь режется ранней DTO-валидацией с `400` и кодом `INVALID_AUTH_REQUEST`. Повторный login в другом браузере больше не выбивает уже существующие refresh-сессии пользователя.
- `POST /api/users/auth/refresh` - обновление `accessToken` по refresh cookie и ротация refresh token только для текущей сессии.
- Серверное хранилище refresh token для новых записей больше не использует plaintext: lookup идёт по `refresh_tokens.token_hash`, а legacy plaintext поддерживается только как временный fallback.
- Invalid refresh отвечает `401` с кодом `INVALID_REFRESH_TOKEN` и одновременно очищает refresh cookie.
- `POST /api/users/auth/logout` - идемпотентный выход только из текущей сессии и очистка refresh cookie; другие браузеры остаются залогинены.
- Только эти три auth endpoint-а публичны; новые пути под `/api/users/auth/**` автоматически не открываются.
- Access token во всех основных auth flow теперь содержит единый набор claims: `user_id`, `safe_mode`, `roles`.
- `roles` сериализуются как нормализованный список строк `ROLE_*`, а не как сырой объект Spring Security; тот же контракт используется и при `profile/update`, когда сервис перевыпускает access token после изменения профиля.

SSO / Discovery
- `GET /.well-known/openid-configuration` - OpenID discovery metadata.
- `GET /.well-known/oauth-authorization-server` - OAuth Authorization Server metadata.
- `GET /.well-known/jwks.json` - публичный JWKS для валидации JWT в других сервисах.
- Discovery/JWKS теперь может публиковать активный signing key и дополнительные legacy public key одновременно, чтобы ротация `kid` проходила без мгновенного отзыва уже выданных токенов.
- `POST /oauth2/introspect` - introspection для доверенных серверов.
- Introspection аутентифицирует trusted client либо через `Authorization: Basic ...`, либо через `client_id + client_secret` в form-параметрах.
- При валидном клиенте, но невалидном токене, introspection возвращает `200` с `{"active": false}`.
- В положительном introspection-ответе отдаются стандартные claims токена и impersonation-поля, если токен выпущен для подменного доступа.

Internal API
- Весь `/api/users/internal/**` требует `X-Internal-Token`.
- `GET /api/users/internal/marketing-subscribers` - список email подписчиков маркетинговой рассылки; ответ формируется из уникальных, непустых и уже нормализованных email, но в выборку попадают только пользователи с активным opt-in и непустым внутренним `marketingConsentGivenAt`.
- Отдельного `GET /api/users/internal/technical-subscribers` больше нет: флаг `technical_newsletter_subscribed` передаётся downstream-сервисам через gRPC/Kafka user-sync и используется, например, в `project-service` для upstream-фильтрации notification кандидатов.
- `GET /api/users/internal/safe-mode?userId=...` - признак `safeMode` по UUID пользователя.
- `GET /api/users/internal/context?userId=...` - компактный внутренний контекст пользователя.
- `POST /api/users/internal/impersonation-token` - выпуск impersonation access token.
- Для impersonation обязательны `userId`, `expiresAt`, `requestedBy`; `deleteAccessExpiresAt` опционален, но не может жить дольше основного токена.
- Максимальный TTL impersonation token ограничен конфигом `user.internal.impersonation.max-ttl-seconds`.
- `requestedBy` нормализуется и валидируется как короткий технический идентификатор.
- По умолчанию impersonation для привилегированных ролей запрещён; разрешать его можно только явным конфигом `user.internal.impersonation.allow-privileged-targets=true`.
- `POST /api/users/internal/roles/admin` - выдать admin-роль пользователю по email.
- `GET /api/users/internal/roles/admin` - список администраторов.
- `DELETE /api/users/internal/roles/admin?email=...` - отозвать admin-роль.
- Все операции `/roles/admin` теперь требуют не только общий `X-Internal-Token`, но и отдельный `X-Internal-Admin-Token`.
- `GET /api/users/internal/sso/clients` - список доверенных SSO-клиентов.
- `POST /api/users/internal/sso/clients` - создать доверенный SSO-клиент и получить `clientSecret` один раз; если `allowIntrospection` не передан, по умолчанию остаётся `false`.
- `PUT /api/users/internal/sso/clients/{clientId}` - обновить имя, описание и статус клиента; пустое тело запроса больше не считается скрытым no-op и режется как `400`.
- `POST /api/users/internal/sso/clients/{clientId}/rotate-secret` - перевыпустить секрет клиента.
- `DELETE /api/users/internal/sso/clients/{clientId}` - удалить доверенный SSO-клиент.
- Ошибки хранилища доверенных клиентов теперь не раскрывают SQL или driver детали наружу и сводятся к стабильному `SSO client storage error`.

Профиль
- `GET /api/users/profile/me` - профиль текущего пользователя.
- `PUT /api/users/profile/update` (`application/json`) - обновление профиля.
- `PUT /api/users/profile/update` (`multipart/form-data`) - обновление профиля + аватар.
- `DELETE /api/users/profile/avatar` - удаление текущей аватарки пользователя.
- `GET /api/users/profile/sessions` - список активных refresh-сессий текущего пользователя.
- `DELETE /api/users/profile/sessions/{sessionId}` - завершение конкретной refresh-сессии; при отсутствии или недоступности сессии сервис возвращает `404` с телом `{ "error": "...", "code": "SESSION_NOT_FOUND" }`.
- После успешного обновления профиля endpoint возвращает DTO с `success`, `message`, `code` и новым `accessToken`, чтобы frontend сразу получил актуальные claims того же формата, что и в login/refresh.
- Если в `profile/update` передан `marketingNewsletterSubscribed=true`, backend дополнительно фиксирует внутренний timestamp consent; при `false` этот timestamp очищается. Публичный DTO профиля при этом не меняется.
- При валидационной ошибке или битом `JSON/multipart` `profile/update` отвечает тем же DTO-форматом с `success=false` и кодом `PROFILE_UPDATE_VALIDATION_FAILED`.
- При внутренней ошибке `profile/update` отвечает стабильным DTO-форматом с `success=false` и кодом `PROFILE_UPDATE_FAILED`.
- В профиле доступно поле `safeMode`; его можно переключать через update endpoint.
- Профильный service-layer теперь жёстче валидирует auth-контекст: пустой/битый `SecurityContext` больше не превращается в скрытый `NullPointerException`.
- При загрузке новой аватарки сервис сохраняет новый файл и затем удаляет предыдущие файлы пользователя из локального storage, чтобы каталог не зарастал устаревшими изображениями.

Аватары
- `GET /avatars/{userId}/{fileName}` - отдача аватара.
- Аватары отдаются с публичным кэшированием на 24 часа и безопасным fallback `application/octet-stream`, если MIME-тип определить не удалось.
- Загрузка аватара принимает только PNG/JPEG; GIF отклоняется даже если клиент подменил `Content-Type` на `image/png`, потому что сервис проверяет и фактический формат файла.

Служебные HTTP endpoint-ы
- `GET /actuator/health`
- `GET /actuator/info`
- `GET /actuator/prometheus`
- Другие actuator endpoint-ы по умолчанию не публикуются наружу.

Swagger
- UI: `/swagger-ui.html`
- OpenAPI JSON: `/v3/api-docs`

Где смотреть
- Контроллеры: ../../../user-service/src/main/java/com/flexikanban/userservice/controller
- Swagger конфиг: ../../../user-service/src/main/java/com/flexikanban/userservice/config/OpenApiConfig.java
- HTTP security: ../../../user-service/src/main/java/com/flexikanban/userservice/config/SecurityConfig.java
