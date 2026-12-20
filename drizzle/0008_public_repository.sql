CREATE TABLE IF NOT EXISTS "repo_documents" (
  "id" uuid PRIMARY KEY NOT NULL,
  "owner_id" text NOT NULL REFERENCES "profiles"("user_id") ON DELETE CASCADE,
  "title" text NOT NULL,
  "category" text NOT NULL,
  "content" text NOT NULL,
  "excerpt" text NOT NULL DEFAULT '',
  "created_at" timestamptz NOT NULL DEFAULT now(),
  "updated_at" timestamptz NOT NULL DEFAULT now()
);
--> statement-breakpoint
CREATE INDEX IF NOT EXISTS "repo_documents_owner_idx" ON "repo_documents" ("owner_id");
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "repo_hearts" (
  "document_id" uuid NOT NULL REFERENCES "repo_documents"("id") ON DELETE CASCADE,
  "user_id" text NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY ("document_id", "user_id")
);
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "repo_bookmarks" (
  "document_id" uuid NOT NULL REFERENCES "repo_documents"("id") ON DELETE CASCADE,
  "user_id" text NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY ("document_id", "user_id")
);
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "repo_follows" (
  "channel_id" text NOT NULL REFERENCES "profiles"("user_id") ON DELETE CASCADE,
  "user_id" text NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY ("channel_id", "user_id")
);
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "repo_reports" (
  "id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "document_id" uuid NOT NULL REFERENCES "repo_documents"("id") ON DELETE CASCADE,
  "reporter_id" text NOT NULL,
  "reporter_email" text,
  "reason" text NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT now()
);
--> statement-breakpoint
CREATE UNIQUE INDEX IF NOT EXISTS "repo_reports_once_idx" ON "repo_reports" ("document_id", "reporter_id");
