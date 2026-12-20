ALTER TABLE "content_collections" ADD COLUMN IF NOT EXISTS "icon" text NOT NULL DEFAULT '';
--> statement-breakpoint
ALTER TABLE "content_collections" ADD COLUMN IF NOT EXISTS "accent" text NOT NULL DEFAULT '';
--> statement-breakpoint
ALTER TABLE "content_collections" ADD COLUMN IF NOT EXISTS "show_on_home" boolean NOT NULL DEFAULT false;
--> statement-breakpoint
ALTER TABLE "content_collections" ADD COLUMN IF NOT EXISTS "show_on_read" boolean NOT NULL DEFAULT true;
--> statement-breakpoint
UPDATE "content_collections" SET "show_on_home" = true WHERE "slug" IN ('hadith', 'learn_islam');
--> statement-breakpoint
ALTER TABLE "content_documents" ADD COLUMN IF NOT EXISTS "changed_version" integer NOT NULL DEFAULT 1;
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "content_deletions" (
  "document_id" uuid PRIMARY KEY NOT NULL,
  "deleted_version" integer NOT NULL,
  "deleted_at" timestamptz NOT NULL DEFAULT now()
);
