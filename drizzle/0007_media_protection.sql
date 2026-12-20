CREATE TABLE IF NOT EXISTS "media_channels" (
  "key" text PRIMARY KEY NOT NULL,
  "name" text NOT NULL DEFAULT '',
  "status" text NOT NULL DEFAULT 'requested',
  "reason" text NOT NULL DEFAULT '',
  "decided_at" timestamptz,
  "created_at" timestamptz NOT NULL DEFAULT now()
);
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "media_reports" (
  "id" uuid PRIMARY KEY DEFAULT gen_random_uuid() NOT NULL,
  "channel_key" text NOT NULL REFERENCES "media_channels"("key") ON DELETE CASCADE,
  "video_id" text NOT NULL,
  "title" text NOT NULL DEFAULT '',
  "short" boolean NOT NULL DEFAULT false,
  "reporter" text NOT NULL,
  "created_at" timestamptz NOT NULL DEFAULT now()
);
--> statement-breakpoint
CREATE UNIQUE INDEX IF NOT EXISTS "media_reports_once_idx" ON "media_reports" ("reporter", "video_id");
--> statement-breakpoint
CREATE INDEX IF NOT EXISTS "media_reports_channel_idx" ON "media_reports" ("channel_key");
--> statement-breakpoint
CREATE TABLE IF NOT EXISTS "media_settings" (
  "id" text PRIMARY KEY NOT NULL,
  "report_limit" integer NOT NULL DEFAULT 5
);
