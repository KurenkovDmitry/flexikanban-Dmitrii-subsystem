CREATE TABLE IF NOT EXISTS "chat_link" (
	"id" UUID NOT NULL UNIQUE,
	"chat_id" TEXT NOT NULL,
	"chat_type" TEXT NOT NULL,
	"project_id" UUID NOT NULL,
	"board_id" UUID,
	"task_id" UUID,
	"created_by" UUID NOT NULL,
	"created_at" TIMESTAMP NOT NULL DEFAULT now(),
	PRIMARY KEY("id")
);

CREATE UNIQUE INDEX IF NOT EXISTS "chat_link_chat_id_key"
ON "chat_link" ("chat_id");

CREATE INDEX IF NOT EXISTS "chat_link_project_idx"
ON "chat_link" ("project_id");

CREATE INDEX IF NOT EXISTS "chat_link_board_idx"
ON "chat_link" ("board_id");

CREATE INDEX IF NOT EXISTS "chat_link_task_idx"
ON "chat_link" ("task_id");
