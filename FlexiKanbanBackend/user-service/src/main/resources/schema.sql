CREATE TABLE IF NOT EXISTS app_user (
    id UUID PRIMARY KEY,
    name TEXT NOT NULL,
    locked BOOLEAN NOT NULL DEFAULT FALSE,
    enable BOOLEAN NOT NULL DEFAULT TRUE,
    ended_game BOOLEAN NOT NULL DEFAULT FALSE,
    safe_mode BOOLEAN NOT NULL DEFAULT FALSE,
    marketing_newsletter_subscribed BOOLEAN NOT NULL DEFAULT FALSE,
    technical_newsletter_subscribed BOOLEAN NOT NULL DEFAULT FALSE,
    marketing_consent_given_at TIMESTAMP,
    avatar_url TEXT,
    updated_at TIMESTAMP
);

CREATE INDEX IF NOT EXISTS app_user_updated_at_idx ON app_user (updated_at, id);
CREATE INDEX IF NOT EXISTS app_user_marketing_delivery_idx
    ON app_user (marketing_newsletter_subscribed, enable, locked, id);

ALTER TABLE app_user
    ADD COLUMN IF NOT EXISTS safe_mode BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE app_user
    ADD COLUMN IF NOT EXISTS marketing_newsletter_subscribed BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE app_user
    ADD COLUMN IF NOT EXISTS technical_newsletter_subscribed BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE app_user
    ADD COLUMN IF NOT EXISTS marketing_consent_given_at TIMESTAMP;

-- Для исторических opt-in записей точное время согласия уже не восстановить.
-- Берём максимально близкий технический surrogate: updated_at, иначе NOW().
UPDATE app_user
SET marketing_consent_given_at = COALESCE(marketing_consent_given_at, updated_at, NOW())
WHERE marketing_newsletter_subscribed = TRUE
  AND marketing_consent_given_at IS NULL;

CREATE TABLE IF NOT EXISTS data_secret (
    id UUID PRIMARY KEY,
    password TEXT NOT NULL,
    salt TEXT NOT NULL,
    CONSTRAINT data_secret_id_fkey
        FOREIGN KEY (id)
        REFERENCES app_user(id)
        ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS roles (
    id UUID PRIMARY KEY,
    app_user_role JSONB NOT NULL DEFAULT '{}'::jsonb,
    CONSTRAINT roles_id_fkey
        FOREIGN KEY (id)
        REFERENCES app_user(id)
        ON DELETE CASCADE
);

UPDATE roles
SET app_user_role = '{}'::jsonb
WHERE app_user_role IS NULL;

ALTER TABLE roles
    ALTER COLUMN app_user_role SET DEFAULT '{}'::jsonb;

ALTER TABLE roles
    ALTER COLUMN app_user_role SET NOT NULL;

CREATE TABLE IF NOT EXISTS who (
    id UUID PRIMARY KEY,
    email TEXT NOT NULL,
    recent_messages JSONB,
    CONSTRAINT who_id_fkey
        FOREIGN KEY (id)
        REFERENCES app_user(id)
        ON DELETE CASCADE
);

CREATE INDEX IF NOT EXISTS who_email_idx ON who (email);

CREATE TABLE IF NOT EXISTS confirmation_token (
    confirmation_token_pkey UUID PRIMARY KEY,
    app_user_id UUID NOT NULL UNIQUE,
    token TEXT,
    token_hash CHAR(64),
    confirmed_at TIMESTAMP,
    created_at TIMESTAMP NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMP NOT NULL,
    CONSTRAINT confirmation_token_app_user_id_fkey
        FOREIGN KEY (app_user_id)
        REFERENCES app_user(id)
        ON DELETE CASCADE
);

-- Для уже существующих БД `CREATE TABLE IF NOT EXISTS` не добавляет новые колонки.
-- Поэтому сначала делаем явное additive-изменение схемы, и только потом создаём индексы.
ALTER TABLE confirmation_token
    ADD COLUMN IF NOT EXISTS token_hash CHAR(64);

ALTER TABLE confirmation_token
    ALTER COLUMN token DROP NOT NULL;

CREATE INDEX IF NOT EXISTS confirmation_token_token_idx ON confirmation_token (token);
CREATE INDEX IF NOT EXISTS confirmation_token_token_hash_idx ON confirmation_token (token_hash);
CREATE UNIQUE INDEX IF NOT EXISTS confirmation_token_token_hash_uq
    ON confirmation_token (token_hash)
    WHERE token_hash IS NOT NULL;

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id UUID PRIMARY KEY,
    token TEXT UNIQUE,
    token_hash CHAR(64),
    app_user_id UUID,
    email TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    user_agent TEXT,
    expiry_date TIMESTAMPTZ NOT NULL
);

-- Тот же порядок нужен и здесь: сначала совместимая миграция старой таблицы, потом индексы.
ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS token_hash CHAR(64);

ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS app_user_id UUID;

ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;

ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS last_used_at TIMESTAMPTZ;

ALTER TABLE refresh_tokens
    ADD COLUMN IF NOT EXISTS user_agent TEXT;

-- Для исторических строк точное время создания/последнего использования уже неизвестно.
-- Поэтому backfill делаем в NOW(), чтобы старая БД не ломала новый session-contract.
UPDATE refresh_tokens
SET created_at = NOW()
WHERE created_at IS NULL;

UPDATE refresh_tokens
SET last_used_at = COALESCE(last_used_at, created_at, NOW())
WHERE last_used_at IS NULL;

-- Переходим от владения по email к владению по user id.
-- Для уже существующих строк backfill делаем по нормализованному email из who.
UPDATE refresh_tokens
SET app_user_id = (
    SELECT who.id
    FROM who
    WHERE who.email = LOWER(BTRIM(refresh_tokens.email))
    ORDER BY who.id
    LIMIT 1
)
WHERE app_user_id IS NULL;

-- Осиротевшие refresh-сессии без живого пользователя всё равно невалидны:
-- их лучше удалить до установки FK, чем тащить полубитые строки дальше.
DELETE FROM refresh_tokens
WHERE app_user_id IS NULL;

ALTER TABLE refresh_tokens
    ALTER COLUMN token DROP NOT NULL;

ALTER TABLE refresh_tokens
    ALTER COLUMN created_at SET DEFAULT NOW();

ALTER TABLE refresh_tokens
    ALTER COLUMN created_at SET NOT NULL;

ALTER TABLE refresh_tokens
    ALTER COLUMN last_used_at SET DEFAULT NOW();

ALTER TABLE refresh_tokens
    ALTER COLUMN last_used_at SET NOT NULL;

ALTER TABLE refresh_tokens
    ALTER COLUMN app_user_id SET NOT NULL;

-- Spring's SQL initializer splits schema.sql by ';' and cannot execute DO $$ ... $$ blocks
-- reliably. Recreate the FK with plain DDL so startup stays idempotent.
ALTER TABLE refresh_tokens
    DROP CONSTRAINT IF EXISTS refresh_tokens_app_user_id_fkey;

ALTER TABLE refresh_tokens
    ADD CONSTRAINT refresh_tokens_app_user_id_fkey
        FOREIGN KEY (app_user_id)
        REFERENCES app_user(id)
        ON DELETE CASCADE;

CREATE INDEX IF NOT EXISTS refresh_tokens_expiry_date_idx ON refresh_tokens (expiry_date);
CREATE INDEX IF NOT EXISTS refresh_tokens_app_user_id_idx ON refresh_tokens (app_user_id);
CREATE INDEX IF NOT EXISTS refresh_tokens_owner_user_activity_idx
    ON refresh_tokens (app_user_id, last_used_at, created_at);
CREATE UNIQUE INDEX IF NOT EXISTS refresh_tokens_token_hash_uq
    ON refresh_tokens (token_hash)
    WHERE token_hash IS NOT NULL;

CREATE TABLE IF NOT EXISTS auth_throttle_entry (
    id UUID PRIMARY KEY,
    scope TEXT NOT NULL,
    source_key VARCHAR(64) NOT NULL,
    subject_key VARCHAR(64) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    first_failure_at TIMESTAMPTZ NOT NULL,
    last_failure_at TIMESTAMPTZ NOT NULL,
    blocked_until TIMESTAMPTZ,
    expires_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT auth_throttle_entry_scope_source_subject_uq UNIQUE (scope, source_key, subject_key)
);

CREATE INDEX IF NOT EXISTS auth_throttle_entry_expires_at_idx ON auth_throttle_entry (expires_at);
CREATE INDEX IF NOT EXISTS auth_throttle_entry_scope_source_idx ON auth_throttle_entry (scope, source_key);

CREATE TABLE IF NOT EXISTS trusted_client (
    client_id TEXT PRIMARY KEY,
    display_name TEXT NOT NULL,
    description TEXT,
    secret_hash TEXT NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    allow_introspection BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_used_at TIMESTAMPTZ,
    last_rotated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS display_name TEXT;

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS secret_hash TEXT;

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS description TEXT;

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS allow_introspection BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS last_used_at TIMESTAMPTZ;

ALTER TABLE trusted_client
    ADD COLUMN IF NOT EXISTS last_rotated_at TIMESTAMPTZ NOT NULL DEFAULT NOW();

ALTER TABLE trusted_client
    ALTER COLUMN client_id TYPE TEXT,
    ALTER COLUMN display_name TYPE TEXT,
    ALTER COLUMN description TYPE TEXT,
    ALTER COLUMN secret_hash TYPE TEXT,
    ALTER COLUMN created_at TYPE TIMESTAMPTZ USING created_at::timestamptz,
    ALTER COLUMN updated_at TYPE TIMESTAMPTZ USING updated_at::timestamptz,
    ALTER COLUMN last_used_at TYPE TIMESTAMPTZ USING last_used_at::timestamptz,
    ALTER COLUMN last_rotated_at TYPE TIMESTAMPTZ USING last_rotated_at::timestamptz;

ALTER TABLE trusted_client
    ALTER COLUMN active SET DEFAULT TRUE;

ALTER TABLE trusted_client
    ALTER COLUMN allow_introspection SET DEFAULT FALSE;

ALTER TABLE trusted_client
    ALTER COLUMN created_at SET DEFAULT NOW();

ALTER TABLE trusted_client
    ALTER COLUMN updated_at SET DEFAULT NOW();

ALTER TABLE trusted_client
    ALTER COLUMN last_rotated_at SET DEFAULT NOW();

UPDATE trusted_client
SET display_name = client_id
WHERE display_name IS NULL OR BTRIM(display_name) = '';

UPDATE trusted_client
SET active = TRUE
WHERE active IS NULL;

UPDATE trusted_client
SET allow_introspection = FALSE
WHERE allow_introspection IS NULL;

UPDATE trusted_client
SET created_at = NOW()
WHERE created_at IS NULL;

UPDATE trusted_client
SET updated_at = COALESCE(updated_at, created_at, NOW())
WHERE updated_at IS NULL;

UPDATE trusted_client
SET last_rotated_at = COALESCE(last_rotated_at, updated_at, created_at, NOW())
WHERE last_rotated_at IS NULL;

ALTER TABLE trusted_client
    ALTER COLUMN display_name SET NOT NULL;

CREATE INDEX IF NOT EXISTS trusted_client_active_idx ON trusted_client (active);
CREATE INDEX IF NOT EXISTS trusted_client_created_at_idx ON trusted_client (created_at);

CREATE TABLE IF NOT EXISTS outbox (
    id BIGSERIAL PRIMARY KEY,
    aggregate_type TEXT NOT NULL,
    aggregate_id TEXT NOT NULL,
    type TEXT NOT NULL,
    payload_after TEXT,
    payload_before TEXT,
    status TEXT NOT NULL,
    retries INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT outbox_retries_non_negative_chk CHECK (retries >= 0)
);

ALTER TABLE IF EXISTS outbox
    ADD COLUMN IF NOT EXISTS aggregate_type TEXT;

UPDATE outbox
SET aggregate_type = 'USER'
WHERE aggregate_type IS NULL OR btrim(aggregate_type) = '';

ALTER TABLE IF EXISTS outbox
    ALTER COLUMN aggregate_type SET NOT NULL;

ALTER TABLE IF EXISTS outbox
    ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;

UPDATE outbox
SET updated_at = created_at
WHERE updated_at IS NULL;

UPDATE outbox
SET retries = 0
WHERE retries < 0;

ALTER TABLE IF EXISTS outbox
    ALTER COLUMN updated_at SET NOT NULL;

ALTER TABLE IF EXISTS outbox
    DROP CONSTRAINT IF EXISTS outbox_retries_non_negative_chk;

ALTER TABLE IF EXISTS outbox
    ADD CONSTRAINT outbox_retries_non_negative_chk CHECK (retries >= 0);

CREATE INDEX IF NOT EXISTS outbox_status_created_at_idx
    ON outbox (status, created_at);

COMMENT ON TABLE app_user IS 'Пользователи системы и основные настройки их аккаунта.';
COMMENT ON COLUMN app_user.id IS 'Первичный ключ пользователя.';
COMMENT ON COLUMN app_user.name IS 'Отображаемое имя пользователя.';
COMMENT ON COLUMN app_user.locked IS 'Флаг блокировки учетной записи.';
COMMENT ON COLUMN app_user.enable IS 'Флаг активности учетной записи.';
COMMENT ON COLUMN app_user.ended_game IS 'Служебный флаг завершения onboarding или игрового сценария.';
COMMENT ON COLUMN app_user.safe_mode IS 'Флаг безопасного режима пользователя.';
COMMENT ON COLUMN app_user.marketing_newsletter_subscribed IS 'Текущее состояние opt-in на маркетинговую рассылку.';
COMMENT ON COLUMN app_user.technical_newsletter_subscribed IS 'Флаг подписки пользователя на технические/security email-уведомления.';
COMMENT ON COLUMN app_user.marketing_consent_given_at IS 'Время последнего зафиксированного consent на маркетинговую рассылку; для legacy opt-in может быть backfilled из updated_at/NOW().';
COMMENT ON COLUMN app_user.avatar_url IS 'Публичный URL текущего аватара пользователя.';
COMMENT ON COLUMN app_user.updated_at IS 'Время последнего обновления профиля пользователя.';

COMMENT ON TABLE data_secret IS 'Секретные данные пользователя для аутентификации.';
COMMENT ON COLUMN data_secret.id IS 'ID пользователя, которому принадлежат секретные данные.';
COMMENT ON COLUMN data_secret.password IS 'Хэш пароля пользователя.';
COMMENT ON COLUMN data_secret.salt IS 'Соль, использованная при расчете хэша пароля.';

COMMENT ON TABLE roles IS 'Назначенные пользователю роли и права.';
COMMENT ON COLUMN roles.id IS 'ID пользователя.';
COMMENT ON COLUMN roles.app_user_role IS 'JSON с ролями пользователя; поле больше не должно быть NULL и по умолчанию хранит пустой объект.';

COMMENT ON TABLE who IS 'Контактные данные пользователя и вспомогательная пользовательская информация.';
COMMENT ON COLUMN who.id IS 'ID пользователя.';
COMMENT ON COLUMN who.email IS 'Электронная почта пользователя; индексирована для быстрого поиска, а уникальность пока поддерживается логикой приложения.';
COMMENT ON COLUMN who.recent_messages IS 'JSON с последними системными сообщениями или уведомлениями пользователя.';

COMMENT ON TABLE confirmation_token IS 'Токены подтверждения регистрации или смены почты.';
COMMENT ON COLUMN confirmation_token.confirmation_token_pkey IS 'Первичный ключ записи токена подтверждения.';
COMMENT ON COLUMN confirmation_token.app_user_id IS 'ID пользователя, для которого создан токен.';
COMMENT ON COLUMN confirmation_token.token IS 'Legacy plaintext токен подтверждения, сохраненный только для обратной совместимости rollout.';
COMMENT ON COLUMN confirmation_token.token_hash IS 'SHA-256 hash одноразового токена подтверждения для новых записей.';
COMMENT ON COLUMN confirmation_token.confirmed_at IS 'Время подтверждения токена.';
COMMENT ON COLUMN confirmation_token.created_at IS 'Время создания токена.';
COMMENT ON COLUMN confirmation_token.expires_at IS 'Время истечения срока действия токена.';

COMMENT ON TABLE refresh_tokens IS 'Refresh токены для обновления пользовательских сессий.';
COMMENT ON COLUMN refresh_tokens.id IS 'Первичный ключ записи refresh токена.';
COMMENT ON COLUMN refresh_tokens.token IS 'Legacy plaintext refresh token, оставленный только на переходный период.';
COMMENT ON COLUMN refresh_tokens.token_hash IS 'SHA-256 hash refresh token для новых записей.';
COMMENT ON COLUMN refresh_tokens.app_user_id IS 'FK-владелец refresh-сессии: внутренний UUID пользователя.';
COMMENT ON COLUMN refresh_tokens.email IS 'Нормализованный email владельца, временно дублируемый рядом с FK для совместимости rollout и диагностики.';
COMMENT ON COLUMN refresh_tokens.expiry_date IS 'Время окончания действия refresh токена.';

COMMENT ON TABLE auth_throttle_entry IS 'Счетчики и блокировки для защиты от brute force и спама в аутентификации.';
COMMENT ON COLUMN auth_throttle_entry.id IS 'Первичный ключ записи throttling.';
COMMENT ON COLUMN auth_throttle_entry.scope IS 'Область применения лимита, например login или register.';
COMMENT ON COLUMN auth_throttle_entry.source_key IS 'Ключ источника запроса, например IP или client_id.';
COMMENT ON COLUMN auth_throttle_entry.subject_key IS 'Ключ субъекта запроса, например email.';
COMMENT ON COLUMN auth_throttle_entry.attempt_count IS 'Количество подряд неуспешных попыток.';
COMMENT ON COLUMN auth_throttle_entry.first_failure_at IS 'Время первой неуспешной попытки в текущем окне.';
COMMENT ON COLUMN auth_throttle_entry.last_failure_at IS 'Время последней неуспешной попытки.';
COMMENT ON COLUMN auth_throttle_entry.blocked_until IS 'Время, до которого запросы блокируются.';
COMMENT ON COLUMN auth_throttle_entry.expires_at IS 'Время очистки записи throttling.';

COMMENT ON TABLE trusted_client IS 'Доверенные интеграционные клиенты для machine-to-machine доступа.';
COMMENT ON COLUMN trusted_client.client_id IS 'Уникальный идентификатор доверенного клиента.';
COMMENT ON COLUMN trusted_client.display_name IS 'Отображаемое имя доверенного клиента.';
COMMENT ON COLUMN trusted_client.description IS 'Описание назначения доверенного клиента.';
COMMENT ON COLUMN trusted_client.secret_hash IS 'Хэш секрета клиента.';
COMMENT ON COLUMN trusted_client.active IS 'Флаг активности доверенного клиента.';
COMMENT ON COLUMN trusted_client.allow_introspection IS 'Разрешено ли клиенту вызывать introspection.';
COMMENT ON COLUMN trusted_client.created_at IS 'Время создания доверенного клиента.';
COMMENT ON COLUMN trusted_client.updated_at IS 'Время последнего обновления доверенного клиента.';
COMMENT ON COLUMN trusted_client.last_used_at IS 'Время последнего использования клиентом.';
COMMENT ON COLUMN trusted_client.last_rotated_at IS 'Время последней ротации секрета клиента.';

COMMENT ON TABLE outbox IS 'Outbox события user-service для последующей доставки в Kafka и другие интеграции.';
COMMENT ON COLUMN outbox.id IS 'Первичный ключ outbox события.';
COMMENT ON COLUMN outbox.aggregate_type IS 'Тип агрегата, к которому относится outbox событие.';
COMMENT ON COLUMN outbox.aggregate_id IS 'ID агрегата, по которому было создано событие.';
COMMENT ON COLUMN outbox.type IS 'Тип outbox события (например CREATED или UPDATED).';
COMMENT ON COLUMN outbox.payload_after IS 'Base64 protobuf-снимок состояния сущности после изменения.';
COMMENT ON COLUMN outbox.payload_before IS 'Base64 protobuf-снимок состояния сущности до изменения.';
COMMENT ON COLUMN outbox.status IS 'Статус доставки outbox события.';
COMMENT ON COLUMN outbox.retries IS 'Количество попыток повторной доставки события; не может быть отрицательным.';
COMMENT ON COLUMN outbox.created_at IS 'Время создания outbox события.';
COMMENT ON COLUMN outbox.updated_at IS 'Время последнего изменения outbox записи.';
