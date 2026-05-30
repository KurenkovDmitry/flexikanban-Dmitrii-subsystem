ALTER TABLE users
DROP COLUMN IF EXISTS technical_newsletter_subscribed,
DROP COLUMN IF EXISTS locked,
DROP COLUMN IF EXISTS enabled;
