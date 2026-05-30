# User Service - SSO и интеграции

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [User Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [security](security.md) | [sso](sso.md) | [data](data.md) | [outbox](outbox.md)

Что реализовано
- `user-service` публикует OpenID discovery: `/.well-known/openid-configuration`.
- `user-service` публикует OAuth metadata: `/.well-known/oauth-authorization-server`.
- `user-service` публикует JWKS: `/.well-known/jwks.json`.
- JWKS теперь может публиковать активный signing key и дополнительные legacy public key для периода ротации.
- Внутри `security/jwt` выпуск токенов, загрузка ключей и JWK-публикация теперь разделены по отдельным helper-классам, но discovery/JWKS/introspection endpoint-ы и внешний `jwt.*` конфиг остались прежними.
- `user-service` публикует `POST /oauth2/introspect` для доверенных серверов.
- Introspection поддерживает два способа client auth: `Authorization: Basic ...` и `client_id + client_secret` в form-параметрах.
- Access token подписывается `RS256` и содержит `iss`, `aud`, `kid`, а также бизнес-claims `user_id`, `safe_mode`, `roles`.
- Бизнес-claims access token теперь собираются централизованно через `AccessTokenClaimsFactory`, поэтому `login`, `refresh` и профильный `profile/update` перевыпускают токены с одним и тем же payload-контрактом.
- При входящей валидации JWT сервис теперь тоже умеет выбирать public key по `kid`, поэтому старые токены могут переживать controlled key rotation, пока их public key ещё остаётся в JWKS.
- Входящий `roles` claim читается тем же общим normalizer-ом; если claim полностью отсутствует, filter не дорисовывает `ROLE_USER` автоматически и оставляет legacy token с пустым набором authorities.
- Internal административные вызовы `admin-panel` -> `user-service` идут через `X-Internal-Token`; этот токен проверяется и в filter chain, и повторно в самом контроллере.
- `POST /api/users/internal/impersonation-token` выпускает отдельный access token с признаками `token_purpose=impersonation`, `act_as=true`, `impersonated_by`, `impersonation_expires_at` и опциональным `delete_access`.
- Для impersonation enforced ограничения: max TTL из `user.internal.impersonation.max-ttl-seconds`, формат и длина `requestedBy`, а также запрет на `deleteAccessExpiresAt > expiresAt`.
- По умолчанию impersonation привилегированных пользователей выключен. Если бизнесу это действительно нужно, policy включается отдельно через `user.internal.impersonation.allow-privileged-targets` и список `user.internal.impersonation.privileged-roles`.
- `project-service`, `email-service` и `email-sender` валидируют Bearer JWT по подписи + `iss` + `aud`; у `email-service` REST дополнительно требует `ROLE_ADMIN` или `ROLE_OWNER`.
- Доверенные внешние серверы регистрируются как SSO clients с `client_id + client_secret`; IP allowlist не требуется.
- Новый trusted client по умолчанию создаётся без права introspection, пока его явно не включили через `allowIntrospection=true`.

Что не реализовано намеренно
- gRPC user sync пока не включён в SSO-контур.
- Для gRPC в `user-service` сейчас не включены TLS/mTLS/Bearer на уровне `grpc-spring` security auto-config.
- Это осознанное текущее состояние: действующий `project-service` client подключается к `user-service:9093` через insecure transport, поэтому unilateral switch сломал бы синхронизацию.
- Жёсткий reject JWT без `token_purpose` в introspection пока не включён, потому что старые access token ещё не несут обязательный purpose-claim.

Пошагово: как включить
1. Заполнить env в `.env`:
   - `JWT_ISSUER=https://auth.example.com`
   - `JWT_AUDIENCE=flexikanban-services`
   - `AUTH_JWT_ISSUER=https://auth.example.com`
   - `AUTH_JWT_AUDIENCE=flexikanban-services`
   - `AUTH_JWT_JWKS_URL=https://auth.example.com/.well-known/jwks.json`
   - `PROJECT_AUTH_INTERNAL_TOKEN=<длинный случайный токен, min 32>`
   - `USER_INTERNAL_API_TOKEN=<длинный случайный токен, min 32>`
   - `USER_INTERNAL_IMPERSONATION_MAX_TTL_SECONDS=1800`
   - `USER_INTERNAL_IMPERSONATION_REQUESTED_BY_MAX_LENGTH=64`
2. Проверить, что `AUTH_JWT_*` переданы в `project-service`, `email-service` и `email-sender`.
3. Проверить, что `PROJECT_AUTH_INTERNAL_TOKEN` и `USER_INTERNAL_API_TOKEN` переданы в `admin-panel`.
4. Создать доверенный серверный клиент:
   - `curl -X POST http://127.0.0.1:8080/api/users/internal/sso/clients -H 'X-Internal-Token: ...' -H 'Content-Type: application/json' -d '{"displayName":"laptop smoke test","description":"manual verification","allowIntrospection":true}'`
   - сохранить `clientId` и `clientSecret` из ответа: секрет показывается один раз; если право introspection нужно, его надо запросить явно.
5. Перезапустить сервисы:
   - `docker compose up -d --build user-service project-service email-service email-sender admin-panel`
6. Проверить discovery/JWKS:
   - `curl https://auth.example.com/.well-known/openid-configuration`
   - `curl https://auth.example.com/.well-known/oauth-authorization-server`
   - `curl https://auth.example.com/.well-known/jwks.json`
7. Проверить introspection:
   - `curl -u '<clientId>:<clientSecret>' -X POST https://auth.example.com/oauth2/introspect -d 'token=<access_token>'`
8. Проверить internal API:
   - запрос к `/api/users/internal/sso/clients` без `X-Internal-Token` должен вернуть `403`;
   - при пустом `USER_INTERNAL_API_TOKEN` сервис должен отвечать `503` на internal endpoint-ы.
9. Проверить impersonation:
   - `requestedBy` должен проходить только как короткий технический идентификатор;
   - слишком длинный TTL должен отклоняться до выпуска токена.

Практика безопасности
- Не делайте один `clientSecret` общим для нескольких внешних систем.
- `USER_INTERNAL_API_TOKEN` и `PROJECT_AUTH_INTERNAL_TOKEN` храните в secret manager, а не в коде или `docker-compose` по умолчанию.
- `JWKS` остаётся публичным: это нормально, потому что он содержит только public keys.
- Текущий gRPC user sync размещайте только во внутреннем сетевом контуре, пока не будет отдельного rollout на TLS/mTLS или Bearer metadata.
- `X-Internal-Token` пока остаётся рабочей схемой, но долгосрочно его лучше заменить на mTLS, internal JWT или service-account flow.

Что важно для chat-service и project-service
- `project-service` и `chat-service` продолжают использовать JWT/JWKS для HTTP-авторизации.
- `project-service` дополнительно умеет `USER_SYNC_MODE=grpc`, но этот канал пока не считается внешним защищённым интерфейсом.
