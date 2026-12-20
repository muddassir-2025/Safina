ALTER TABLE "content_documents" ADD COLUMN IF NOT EXISTS "content_hash" text NOT NULL DEFAULT '';
ALTER TABLE "content_documents" ADD COLUMN IF NOT EXISTS "entry_count" integer NOT NULL DEFAULT 0;

CREATE TABLE IF NOT EXISTS "content_entries" (
  "document_id" uuid NOT NULL REFERENCES "content_documents"("id") ON DELETE CASCADE,
  "number" integer NOT NULL,
  "markdown" text NOT NULL,
  "plain_text" text NOT NULL,
  "excerpt" text NOT NULL DEFAULT '',
  "narrator" text NOT NULL DEFAULT '',
  "reference" text NOT NULL DEFAULT '',
  "created_at" timestamptz NOT NULL DEFAULT now(),
  CONSTRAINT "content_entries_document_id_number_pk" PRIMARY KEY ("document_id", "number")
);

CREATE INDEX IF NOT EXISTS "content_entries_plain_text_idx" ON "content_entries" USING gin (to_tsvector('simple', "plain_text"));
