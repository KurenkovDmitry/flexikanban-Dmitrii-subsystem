# User Service - данные и модели

Навигация
- [Общая документация](../../README.md)
- [Микросервисы](../README.md)
- [User Service](README.md)
- Разделы: [api](api.md) | [config](config.md) | [security](security.md) | [data](data.md) | [outbox](outbox.md)

Основные сущности
- `AppUser` - агрегатный корень пользователя: имя, флаги аккаунта, `avatar_url`, `safe_mode`, `updated_at`; сеттеры связанных one-to-one сущностей теперь автоматически дотягивают обратную ссылку на владельца.
- `Who` - email и `recent_messages`; email теперь нормализуется в lower-case/trim перед сохранением.
- `Roles` - JSONB-карта ролей пользователя; модель и `schema.sql` больше не допускают `app_user_role = null`, для старых строк при старте делается backfill в пустой JSON.
- `OutboxEvent` - типизированное outbox-событие по пользователю: `aggregate_type`, `aggregate_id`, enum `type/status`, Base64 protobuf snapshot, `retries >= 0`, `created_at`, `updated_at`.
- `RefreshToken` - refresh токены для сессий; новые записи сохраняются через `token_hash` (SHA-256), принадлежат пользователю по FK `app_user_id`, а legacy plaintext-колонка `token` и дублирующий `email` оставлены только для обратной совместимости rollout. Одна запись теперь соответствует одной браузерной/клиентской сессии, поэтому у одного пользователя может быть несколько активных refresh token одновременно. Безопасный `toString()` не выводит сырой token.
- `ConfirmationToken` - токены подтверждения email; новые записи тоже сохраняются через `token_hash`, но старые plaintext-ссылки ещё временно поддерживаются. Модель валидирует, что `expires_at > created_at`, а `confirmed_at` не раньше создания.
- `DataSecret` - чувствительные данные пользователя (отдельная сущность с shared primary key и обязательными `password`/`salt`); у сущности появился явный безопасный `toString()` без утечки хэша и соли.
- `TrustedClient` - machine-to-machine клиенты; поля клиента нормализуются перед сохранением, а `last_rotated_at` автоматически обновляется при смене `secret_hash`.
- `AuthThrottleEntry` - счётчики и блокировки для login/password spray/source burst; модель проверяет базовую консистентность временных полей и счётчика попыток.

Хранение
- JPA + PostgreSQL.
- Репозитории в пакете `repository`.
- В `AppUser` хранится флаг `safe_mode`, текущее состояние marketing opt-in `marketing_newsletter_subscribed` и внутренний timestamp последнего consent `marketing_consent_given_at`.
- Связи `AppUser -> DataSecret/Who/Roles` реализованы как shared primary key one-to-one.
- `AppUserRepository` теперь отдаёт отдельные стабильные выборки для gRPC sync: full/incremental списки можно читать уже в порядке `updatedAt -> id`, без дополнительной сортировки в JVM.
- `WhoRepository.findEmailsForMarketingNewsletter()` теперь возвращает только нормализованные, непустые и уникальные email, сразу в детерминированном порядке, и дополнительно отсекает записи без `marketing_consent_given_at`.
- `TrustedClientRepository` получил явные lookup-методы по `clientId` и security-lookup для `active + allowIntrospection`, чтобы проверка introspection не тащила лишние состояния в сервис.
- `DataSecretRepository` и `RolesRepository` получили совместимые методы `findByAppUserId(...)`; технически это тот же shared-primary-key lookup, но код сервиса стал самодокументируемым.
- `RefreshTokenRepository` и `ConfirmationTokenRepository` теперь содержат отдельные методы для cleanup и узких lookup-ов по активным/неподтверждённым токенам; основной dual-read контракт для legacy rollout при этом сохранён.
- В `schema.sql` уже есть индексы `who_email_idx`, `confirmation_token_token_idx`, `confirmation_token_token_hash_*`, `refresh_tokens_email_idx`, `refresh_tokens_expiry_date_idx`, `refresh_tokens_token_hash_uq`, `auth_throttle_entry_*`, `trusted_client_active_idx`, `trusted_client_created_at_idx`, `app_user_updated_at_idx`, `app_user_marketing_delivery_idx` и `outbox_status_created_at_idx`; для outbox дополнительно поддерживаются `aggregate_type`, `updated_at` и check-constraint на неотрицательный `retries`.
- Для rollout на уже существующие БД блоки `confirmation_token` и `refresh_tokens` в `schema.sql` теперь сначала делают `ALTER TABLE ... ADD COLUMN IF NOT EXISTS token_hash`, и только потом создают индексы/комментарии на эту колонку. Иначе старт сервиса может упасть на старой схеме ещё до поднятия HTTP.

Что важно понимать сейчас
- Для `Who.email` в коде и репозитории уже предполагается логическая уникальность, но жёсткий UNIQUE constraint в БД пока не раскатан отдельной миграцией.
- Новые `RefreshToken` и `ConfirmationToken` больше не хранятся в БД в открытом виде; legacy plaintext-колонки оставлены только на переходный период, пока живут старые cookie и email-ссылки.
- `TrustedClient.allowIntrospection` по доменной политике должен считаться выключенным по умолчанию, пока право явно не выдали.
- Для маркетинговой рассылки сервис больше не опирается только на булев флаг: доставочный контур и метрика opt-in требуют одновременно `marketing_newsletter_subscribed = true` и непустой `marketing_consent_given_at`.
- Это всё ещё не полноценный GDPR audit trail: сервис хранит только последний timestamp consent, без отдельной истории revocation/версии policy-текста.

Где смотреть
- Модели: ../../../user-service/src/main/java/com/flexikanban/userservice/model
- Репозитории: ../../../user-service/src/main/java/com/flexikanban/userservice/repository
- DDL: ../../../user-service/src/main/resources/schema.sql
