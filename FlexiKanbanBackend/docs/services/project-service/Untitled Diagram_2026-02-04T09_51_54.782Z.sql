CREATE TABLE IF NOT EXISTS "project" (
	"id" UUID NOT NULL UNIQUE,
	"user_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"comment" TEXT,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	"board_style" JSONB,
	"visible_for_roles" TEXT ARRAY,
	"task_reminder_frequency" TEXT,
	"task_reminder_next_send" TIMESTAMP,
	PRIMARY KEY("id")
);

COMMENT ON COLUMN "project"."visible_for_roles" IS 'text[]';


CREATE INDEX "project_index_0"
ON "project" ("title");

CREATE TABLE IF NOT EXISTS "kanban" (
	"id" UUID NOT NULL UNIQUE,
	"project_id" UUID NOT NULL,
	"user_id" UUID NOT NULL,
	"template_id" UUID,
	"title" TEXT NOT NULL,
	"comment" TEXT,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	-- например избранное или нет
	"status" JSONB,
	"parent_id" UUID,
	"board_style" JSONB,
	"personal_style" JSONB,
	PRIMARY KEY("id")
);


COMMENT ON COLUMN "kanban"."status" IS 'например избранное или нет';


CREATE TABLE IF NOT EXISTS "columns" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"comment" TEXT,
	-- {code: [<R>, <G>, <B>]} or {code: <hex>} or {oclch: [<oclch>]}
	"color" JSONB NOT NULL,
	-- {<Ключ подкатегории uuid>: <Столбец int>}
	"position" JSONB NOT NULL,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	"status" JSONB,
	-- text[]
	"visible_for_roles" TEXT ARRAY,
	PRIMARY KEY("id")
);


COMMENT ON COLUMN "columns"."color" IS '{code: [<R>, <G>, <B>]} or {code: <hex>} or {oclch: [<oclch>]}';
COMMENT ON COLUMN "columns"."position" IS '{<Ключ подкатегории uuid>: <Столбец int>}';
COMMENT ON COLUMN "columns"."visible_for_roles" IS 'text[]';
CREATE INDEX "columns_index_0"
ON "columns" ("title");
CREATE INDEX "columns_index_1"
ON "columns" ("kanban_id");

CREATE TABLE IF NOT EXISTS "kanban_task" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"description" TEXT,
	"performings" JSONB ARRAY,
	"performings_img" TEXT ARRAY,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	"status" JSONB,
	"comment" TEXT,
	"visible_for_roles" TEXT ARRAY,
	"parent_tasks_id" UUID ARRAY,
	"priority" TEXT,
	"sprint" JSONB,
	"difficulty_of_implementation" TEXT,
	"color_indication" TEXT,
	PRIMARY KEY("id")
);


CREATE INDEX "kanban_task_index_0"
ON "kanban_task" ("title");
CREATE INDEX "kanban_task_index_1"
ON "kanban_task" ("description");

CREATE TABLE IF NOT EXISTS "kanban_task_status" (
	"id" UUID NOT NULL UNIQUE,
	"status" TEXT NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kanban_task_rating" (
	"id" UUID NOT NULL UNIQUE,
	"quanity" BIGINT NOT NULL,
	"sum" BIGINT NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kano_task" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"description" TEXT,
	"performing" TEXT,
	"performing_img" TEXT,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	"status" JSONB,
	"comment" TEXT,
	"visible_for_roles" TEXT ARRAY,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kano_task_status" (
	"id" UUID NOT NULL UNIQUE,
	"status" TEXT NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "moscow_task" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"description" TEXT,
	"performing" TEXT,
	"performing_img" TEXT,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	"status" JSONB,
	"comment" TEXT,
	"visible_for_roles" TEXT ARRAY,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "moscow_task_status" (
	"id" UUID NOT NULL UNIQUE,
	"status" TEXT NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "moscow_task_rating" (
	"id" UUID NOT NULL UNIQUE,
	"quanity" BIGINT NOT NULL DEFAULT 0,
	"sum" BIGINT NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "invitation" (
	"invitee_id" UUID NOT NULL UNIQUE,
	"inviter_id" UUID NOT NULL,
	"project_id" UUID NOT NULL,
	"access_rights" JSONB,
	"is_active" BOOLEAN NOT NULL DEFAULT false,
	PRIMARY KEY("invitee_id", "inviter_id", "project_id")
);




CREATE TABLE IF NOT EXISTS "invitation_token" (
	"invitation_token_pkey" UUID NOT NULL UNIQUE,
	"invitee_id" UUID NOT NULL,
	"inviter_id" UUID NOT NULL,
	"project_id" UUID NOT NULL,
	"token" TEXT NOT NULL,
	"confirmed_at" TIMESTAMP NOT NULL,
	"created_at" TIMESTAMP NOT NULL,
	"expires_at" TIMESTAMP NOT NULL,
	PRIMARY KEY("invitation_token_pkey")
);




CREATE TABLE IF NOT EXISTS "kano_task_rating" (
	"id" UUID NOT NULL UNIQUE,
	"quanity" BIGINT NOT NULL,
	"sum" BIGINT NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "feature_store" (
	"id" UUID NOT NULL UNIQUE,
	-- 'task' or 'user'
	"entity_type" TEXT NOT NULL,
	-- References task or user ID
	"entity_id" UUID NOT NULL,
	-- e.g., 'task_completion_time'
	"feature_name" TEXT NOT NULL,
	-- Flexible value storage
	"feature_value" JSONB NOT NULL,
	-- Creation/update time
	"timestamp" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);


COMMENT ON COLUMN "feature_store"."entity_type" IS '''task'' or ''user''';
COMMENT ON COLUMN "feature_store"."entity_id" IS 'References task or user ID';
COMMENT ON COLUMN "feature_store"."feature_name" IS 'e.g., ''task_completion_time''';
COMMENT ON COLUMN "feature_store"."feature_value" IS 'Flexible value storage';
COMMENT ON COLUMN "feature_store"."timestamp" IS 'Creation/update time';
CREATE INDEX "feature_store_index_0"
ON "feature_store" ("entity_id", "entity_type");
CREATE INDEX "feature_store_index_1"
ON "feature_store" ("feature_name");

CREATE TABLE IF NOT EXISTS "kanban_template" (
	"id" UUID NOT NULL UNIQUE,
	"author_id" UUID NOT NULL,
	"name" TEXT NOT NULL,
	"who_can_use" UUID ARRAY,
	"description" TEXT,
	"comment" TEXT,
	"structure" JSONB,
	"status" JSONB,
	PRIMARY KEY("id")
);

CREATE TABLE IF NOT EXISTS "column_template" (
	"id" UUID NOT NULL UNIQUE,
	"author_id" UUID NOT NULL,
	"name" TEXT NOT NULL,
	"who_can_use" UUID ARRAY,
	"description" TEXT,
	"comment" TEXT,
	"structure" JSONB,
	"status" JSONB,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "task_reminder" (
	"id" UUID NOT NULL UNIQUE,
	"task_id" UUID NOT NULL,
	"user_id" UUID NOT NULL,
	"frequency" TEXT NOT NULL,
	"next_send" TIMESTAMP,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "task_file" (
	"id" UUID NOT NULL UNIQUE,
	"task_id" UUID NOT NULL,
	"file_url" TEXT NOT NULL,
	"file_type" TEXT NOT NULL,
	"uploaded_at" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "project_file" (
	"id" UUID NOT NULL UNIQUE,
	"project_id" UUID NOT NULL,
	"file_url" TEXT NOT NULL,
	"file_type" TEXT NOT NULL,
	"uploaded_at" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kanban_file" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_id" UUID NOT NULL,
	"file_url" TEXT NOT NULL,
	"file_type" TEXT NOT NULL,
	"uploaded_at" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "closure_table" (
	"ancestor_id" UUID NOT NULL UNIQUE,
	-- task, kanban
	"descendant_id" UUID NOT NULL,
	"ancestor_kanban_id" UUID NOT NULL,
	-- Ссылка на id задачи или доски
	"depth" INTEGER NOT NULL,
	"title" TEXT NOT NULL,
	"description" TEXT,
	"visible_for_roles" TEXT,
	PRIMARY KEY("ancestor_id", "descendant_id")
);


COMMENT ON COLUMN "closure_table"."descendant_id" IS 'task, kanban';
COMMENT ON COLUMN "closure_table"."depth" IS 'Ссылка на id задачи или доски';


CREATE TABLE IF NOT EXISTS "project_status" (
	"id" UUID NOT NULL UNIQUE,
	"status" JSONB,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kanban_task_column" (
	"id" UUID NOT NULL UNIQUE,
	"column" UUID NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "moscow_task_column" (
	"id" UUID NOT NULL UNIQUE,
	"column" UUID NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kano_task_column" (
	"id" UUID NOT NULL UNIQUE,
	"column" UUID NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "project_position" (
	"id" UUID NOT NULL UNIQUE,
	-- Избранное, в каком порядке и т.д.
	"position" JSONB NOT NULL,
	PRIMARY KEY("id")
);


COMMENT ON COLUMN "project_position"."position" IS 'Избранное, в каком порядке и т.д.';


CREATE TABLE IF NOT EXISTS "kanban_task_files" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_task_id" UUID NOT NULL,
	"file_url" TEXT NOT NULL,
	"file_type" TEXT NOT NULL,
	"uploaded_at" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kanban_task_time" (
	"id" UUID NOT NULL UNIQUE,
	"start_date" TIMESTAMP,
	"end_date" TIMESTAMP,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "architecture_layer" (
	"id" UUID NOT NULL UNIQUE,
	"title" TEXT NOT NULL,
	"description" TEXT,
	-- custom | togaf | lifecycle | ...
	"source" TEXT NOT NULL,
	"position" INTEGER,
	PRIMARY KEY("id")
);


COMMENT ON COLUMN "architecture_layer"."source" IS 'custom | togaf | lifecycle | ...';


CREATE TABLE IF NOT EXISTS "architecture_entry" (
	"id" UUID NOT NULL UNIQUE,
	"layer_id" UUID NOT NULL,
	-- 'task_description' | 'note_content'
	"source_type" TEXT NOT NULL,
	-- id задачи или записки
	"source_id" UUID NOT NULL,
	-- сам выделенный текст
	"excerpt" TEXT NOT NULL,
	"comment" TEXT,
	"created_at" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);


COMMENT ON COLUMN "architecture_entry"."source_type" IS '''task_description'' | ''note_content''';
COMMENT ON COLUMN "architecture_entry"."source_id" IS 'id задачи или записки';
COMMENT ON COLUMN "architecture_entry"."excerpt" IS 'сам выделенный текст';


CREATE TABLE IF NOT EXISTS "task_note" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_task_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"content" TEXT,
	"created_at" TIMESTAMP NOT NULL,
	"updated_at" TIMESTAMP NOT NULL,
	-- "текст", "архитектура", "обоснование"
	"note_type" TEXT NOT NULL,
	PRIMARY KEY("id")
);


COMMENT ON COLUMN "task_note"."note_type" IS '"текст", "архитектура", "обоснование"';


CREATE TABLE IF NOT EXISTS "users" (
	"id" UUID NOT NULL UNIQUE,
	"name" TEXT NOT NULL,
	"avatar_url" TEXT,
	"email" TEXT,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "kanban_chat_postgres" (
	"kanban_id" UUID NOT NULL UNIQUE,
	"recent_messages" JSONB,
	"users_data" JSONB ARRAY NOT NULL,
	"ava_url" TEXT,
	"title" TEXT NOT NULL,
	PRIMARY KEY("kanban_id")
);




CREATE TABLE IF NOT EXISTS "project_chat_postgres" (
	"project_id" UUID NOT NULL UNIQUE,
	"recent_messages" JSONB,
	"users_data" JSONB ARRAY NOT NULL,
	"ava_url" TEXT,
	"title" TEXT NOT NULL,
	PRIMARY KEY("project_id")
);




CREATE TABLE IF NOT EXISTS "task_chat_postgres" (
	"task_id" UUID NOT NULL UNIQUE,
	"recent_messages" JSONB,
	"users_data" JSONB ARRAY NOT NULL,
	"ava_url" TEXT,
	"title" TEXT NOT NULL,
	PRIMARY KEY("task_id")
);




CREATE TABLE IF NOT EXISTS "user_chat_postgres" (
	"id" UUID NOT NULL UNIQUE,
	"app_user1_id" UUID,
	"app_user2_id" UUID,
	"recent_messages" JSONB,
	"user1_data" JSONB NOT NULL,
	"user2_data" JSONB NOT NULL,
	"ava_url" TEXT,
	"title" TEXT NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "chat_data_mapping" (
	-- Ссылка на основной объект в PostgreSQL
	"pg_id" UUID NOT NULL UNIQUE,
	-- ID во внешней БД (Mongo/Cassandra)
	"external_chat_id" TEXT NOT NULL,
	-- 'mongo', 'cassandra'
	-- 
	-- Чтобы знать, с какой СУБД связаться
	"external_db_type" TEXT NOT NULL,
	-- Для масштабирования: определяет, куда идти
	"shard_id" TEXT NOT NULL,
	-- 'task_chat', 'user_chat', ...
	-- 
	-- Контекст: чат задачи, пользователя или системный
	"link_type" TEXT NOT NULL,
	-- 'synced', 'pending', 'failed'
	-- 
	-- DEFAULT 'synced'
	-- 
	-- Механизм контроля консистентности
	"sync_status" TEXT NOT NULL,
	-- Расширение: регион, тег команды, tenant ID и т.п.
	"meta" JSONB,
	"created_at" TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
	"updated_at" TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
	PRIMARY KEY("pg_id")
);


COMMENT ON COLUMN "chat_data_mapping"."pg_id" IS 'Ссылка на основной объект в PostgreSQL';
COMMENT ON COLUMN "chat_data_mapping"."external_chat_id" IS 'ID во внешней БД (Mongo/Cassandra)';
COMMENT ON COLUMN "chat_data_mapping"."external_db_type" IS '''mongo'', ''cassandra''

Чтобы знать, с какой СУБД связаться';
COMMENT ON COLUMN "chat_data_mapping"."shard_id" IS 'Для масштабирования: определяет, куда идти';
COMMENT ON COLUMN "chat_data_mapping"."link_type" IS '''task_chat'', ''user_chat'', ...

Контекст: чат задачи, пользователя или системный';
COMMENT ON COLUMN "chat_data_mapping"."sync_status" IS '''synced'', ''pending'', ''failed''

DEFAULT ''synced''

Механизм контроля консистентности';
COMMENT ON COLUMN "chat_data_mapping"."meta" IS 'Расширение: регион, тег команды, tenant ID и т.п.';

ALTER TABLE "invitation"
ADD FOREIGN KEY("project_id") REFERENCES "project"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "invitation_token"
ADD FOREIGN KEY("project_id") REFERENCES "project"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban"
ADD FOREIGN KEY("project_id") REFERENCES "project"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "columns"
ADD FOREIGN KEY("kanban_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kano_task"
ADD FOREIGN KEY("kanban_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task"
ADD FOREIGN KEY("kanban_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "moscow_task"
ADD FOREIGN KEY("kanban_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "moscow_task_status"
ADD FOREIGN KEY("id") REFERENCES "moscow_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "moscow_task_rating"
ADD FOREIGN KEY("id") REFERENCES "moscow_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task_status"
ADD FOREIGN KEY("id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task_rating"
ADD FOREIGN KEY("id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kano_task_status"
ADD FOREIGN KEY("id") REFERENCES "kano_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kano_task_rating"
ADD FOREIGN KEY("id") REFERENCES "kano_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban"
ADD FOREIGN KEY("template_id") REFERENCES "kanban_template"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "task_reminder"
ADD FOREIGN KEY("id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task"
ADD FOREIGN KEY("parent_tasks_id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "task_file"
ADD FOREIGN KEY("task_id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "closure_table"
ADD FOREIGN KEY("ancestor_id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "closure_table"
ADD FOREIGN KEY("descendant_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "closure_table"
ADD FOREIGN KEY("ancestor_kanban_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "project_status"
ADD FOREIGN KEY("id") REFERENCES "project"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task_column"
ADD FOREIGN KEY("id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "moscow_task_column"
ADD FOREIGN KEY("id") REFERENCES "moscow_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kano_task_column"
ADD FOREIGN KEY("id") REFERENCES "kano_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kano_task_column"
ADD FOREIGN KEY("column") REFERENCES "columns"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task_column"
ADD FOREIGN KEY("column") REFERENCES "columns"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "moscow_task_column"
ADD FOREIGN KEY("column") REFERENCES "columns"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "project_position"
ADD FOREIGN KEY("id") REFERENCES "project"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "project_file"
ADD FOREIGN KEY("project_id") REFERENCES "project"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_file"
ADD FOREIGN KEY("kanban_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task_files"
ADD FOREIGN KEY("kanban_task_id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_task_time"
ADD FOREIGN KEY("id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "architecture_entry"
ADD FOREIGN KEY("layer_id") REFERENCES "architecture_layer"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "task_note"
ADD FOREIGN KEY("kanban_task_id") REFERENCES "kanban_task"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "kanban_chat_postgres"
ADD FOREIGN KEY("kanban_id") REFERENCES "kanban"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "project_chat_postgres"
ADD FOREIGN KEY("project_id") REFERENCES "project"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "user_chat_postgres"
ADD FOREIGN KEY("app_user1_id") REFERENCES "users"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "user_chat_postgres"
ADD FOREIGN KEY("app_user2_id") REFERENCES "users"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "invitation"
ADD FOREIGN KEY("inviter_id") REFERENCES "users"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "invitation"
ADD FOREIGN KEY("invitee_id") REFERENCES "users"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "invitation_token"
ADD FOREIGN KEY("invitee_id") REFERENCES "users"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
ALTER TABLE "invitation_token"
ADD FOREIGN KEY("inviter_id") REFERENCES "users"("id")
ON UPDATE NO ACTION ON DELETE NO ACTION;
