ALTER TABLE users
ADD COLUMN IF NOT EXISTS enabled BOOLEAN NOT NULL DEFAULT TRUE,
ADD COLUMN IF NOT EXISTS locked BOOLEAN NOT NULL DEFAULT FALSE,
ADD COLUMN IF NOT EXISTS technical_newsletter_subscribed BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN "users"."enabled" IS 'Признак активности пользователя из user-service sync.';
COMMENT ON COLUMN "users"."locked" IS 'Признак блокировки пользователя из user-service sync.';
COMMENT ON COLUMN "users"."technical_newsletter_subscribed" IS 'Флаг разрешения технической рассылки из user-service sync.';
