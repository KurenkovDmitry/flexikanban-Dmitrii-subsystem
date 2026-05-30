CREATE TABLE IF NOT EXISTS "global_user_chat_link" (
	"id" UUID NOT NULL UNIQUE,
	"chat_id" TEXT NOT NULL,
	"chat_type" TEXT NOT NULL DEFAULT 'user',
	"member_a_user_id" UUID NOT NULL,
	"member_b_user_id" UUID NOT NULL,
	"created_by" UUID NOT NULL,
	"created_at" TIMESTAMP NOT NULL DEFAULT now(),
	PRIMARY KEY("id"),
	CONSTRAINT "global_user_chat_link_distinct_members" CHECK ("member_a_user_id" <> "member_b_user_id"),
	CONSTRAINT "global_user_chat_link_member_order" CHECK (("member_a_user_id")::text < ("member_b_user_id")::text),
	CONSTRAINT "global_user_chat_link_user_type" CHECK ("chat_type" = 'user')
);

CREATE UNIQUE INDEX IF NOT EXISTS "global_user_chat_link_chat_id_key"
ON "global_user_chat_link" ("chat_id");

CREATE UNIQUE INDEX IF NOT EXISTS "global_user_chat_link_member_pair_key"
ON "global_user_chat_link" ("member_a_user_id", "member_b_user_id");

CREATE INDEX IF NOT EXISTS "global_user_chat_link_member_a_idx"
ON "global_user_chat_link" ("member_a_user_id");

CREATE INDEX IF NOT EXISTS "global_user_chat_link_member_b_idx"
ON "global_user_chat_link" ("member_b_user_id");

COMMENT ON TABLE "global_user_chat_link" IS 'Глобальные личные чаты между пользователями вне контекста проектов.';
COMMENT ON COLUMN "global_user_chat_link"."id" IS 'Первичный ключ связи глобального user-chat.';
COMMENT ON COLUMN "global_user_chat_link"."chat_id" IS 'Идентификатор чата во внешнем chat-service.';
COMMENT ON COLUMN "global_user_chat_link"."chat_type" IS 'Тип чата. Для этой таблицы допустим только user.';
COMMENT ON COLUMN "global_user_chat_link"."member_a_user_id" IS 'Первый участник чата в детерминированном порядке.';
COMMENT ON COLUMN "global_user_chat_link"."member_b_user_id" IS 'Второй участник чата в детерминированном порядке.';
COMMENT ON COLUMN "global_user_chat_link"."created_by" IS 'Пользователь, который впервые инициировал чат.';
COMMENT ON COLUMN "global_user_chat_link"."created_at" IS 'Время первого создания глобального личного чата.';
