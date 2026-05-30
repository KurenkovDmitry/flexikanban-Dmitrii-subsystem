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



CREATE INDEX IF NOT EXISTS "project_index_0"
ON "project" ("title");

CREATE TABLE IF NOT EXISTS "kanban" (
	"id" UUID NOT NULL UNIQUE,
	"project_id" UUID NOT NULL,
	"user_id" UUID NOT NULL,
	"template_id" UUID,
	"title" TEXT NOT NULL,
	"comment" TEXT,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	"status" JSONB,
	"parent_id" UUID,
	"board_style" JSONB,
	"personal_style" JSONB,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "columns" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"comment" TEXT,
	"color" JSONB NOT NULL,
	"position" JSONB NOT NULL,
	"is_deleted" BOOLEAN NOT NULL DEFAULT false,
	"status" JSONB,
	"visible_for_roles" TEXT ARRAY,
	PRIMARY KEY("id")
);


CREATE INDEX IF NOT EXISTS "columns_index_0"
ON "columns" ("title");
CREATE INDEX IF NOT EXISTS "columns_index_1"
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


CREATE INDEX IF NOT EXISTS "kanban_task_index_0"
ON "kanban_task" ("title");
CREATE INDEX IF NOT EXISTS "kanban_task_index_1"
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
	"entity_type" TEXT NOT NULL,
	"entity_id" UUID NOT NULL,
	"feature_name" TEXT NOT NULL,
	"feature_value" JSONB NOT NULL,
	"timestamp" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);


CREATE INDEX IF NOT EXISTS "feature_store_index_0"
ON "feature_store" ("entity_id", "entity_type");
CREATE INDEX IF NOT EXISTS "feature_store_index_1"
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
	"descendant_id" UUID NOT NULL,
	"ancestor_kanban_id" UUID NOT NULL,
	"depth" INTEGER NOT NULL,
	"title" TEXT NOT NULL,
	"description" TEXT,
	"visible_for_roles" TEXT,
	PRIMARY KEY("ancestor_id", "descendant_id")
);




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
	"position" JSONB NOT NULL,
	PRIMARY KEY("id")
);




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
	"source" TEXT NOT NULL,
	"position" INTEGER,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "architecture_entry" (
	"id" UUID NOT NULL UNIQUE,
	"layer_id" UUID NOT NULL,
	"source_type" TEXT NOT NULL,
	"source_id" UUID NOT NULL,
	"excerpt" TEXT NOT NULL,
	"comment" TEXT,
	"created_at" TIMESTAMP NOT NULL,
	PRIMARY KEY("id")
);




CREATE TABLE IF NOT EXISTS "task_note" (
	"id" UUID NOT NULL UNIQUE,
	"kanban_task_id" UUID NOT NULL,
	"title" TEXT NOT NULL,
	"content" TEXT,
	"created_at" TIMESTAMP NOT NULL,
	"updated_at" TIMESTAMP NOT NULL,
	"note_type" TEXT NOT NULL,
	PRIMARY KEY("id")
);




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
	"pg_id" UUID NOT NULL UNIQUE,
	"external_chat_id" TEXT NOT NULL,
	"external_db_type" TEXT NOT NULL,
	"shard_id" TEXT NOT NULL,
	"link_type" TEXT NOT NULL,
	"sync_status" TEXT NOT NULL,
	"meta" JSONB,
	"created_at" TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
	"updated_at" TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
	PRIMARY KEY("pg_id")
);



