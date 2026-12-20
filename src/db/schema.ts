import {
  boolean,
  integer,
  jsonb,
  pgTable,
  primaryKey,
  text,
  timestamp,
  uniqueIndex,
  uuid,
} from "drizzle-orm/pg-core";

/**
 * Application tables. Neon Auth keeps its own users/sessions in the
 * `neon_auth` schema, so `owner_id` / `user_id` hold the Neon Auth `sub`.
 */

export const profiles = pgTable("profiles", {
  userId: text("user_id").primaryKey(),
  email: text("email"),
  channelName: text("channel_name").notNull().unique(),
  /** Moderated: a blocked author's scenes leave the public list. */
  blocked: boolean("blocked").notNull().default(false),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

export const publicScenes = pgTable(
  "public_scenes",
  {
    id: uuid("id").primaryKey().defaultRandom(),
    ownerId: text("owner_id").notNull(),
    title: text("title").notNull(),
    /** Inline HTML when the Postgres storage backend is active. */
    html: text("html"),
    /** Object key when the Object Storage backend is active. */
    storageKey: text("storage_key"),
    size: integer("size").notNull(),
    savedCount: integer("saved_count").notNull().default(0),
    /** Admin-published scenes show this instead of a user's channel name. */
    authorLabel: text("author_label"),
    isOfficial: boolean("is_official").notNull().default(false),
    isRemoved: boolean("is_removed").notNull().default(false),
    /** Moderated: the author can no longer delete or replace it. */
    locked: boolean("locked").notNull().default(false),
    removedBy: text("removed_by"),
    removedReason: text("removed_reason"),
    removedAt: timestamp("removed_at", { withTimezone: true }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
);

export const collections = pgTable(
  "collections",
  {
    id: uuid("id").primaryKey().defaultRandom(),
    userId: text("user_id").notNull(),
    name: text("name").notNull(),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => ({
    userCollectionNameIdx: uniqueIndex("collections_user_name_idx").on(t.userId, t.name),
  })
);

export const saves = pgTable(
  "saves",
  {
    id: uuid("id").primaryKey().defaultRandom(),
    userId: text("user_id").notNull(),
    sceneId: uuid("scene_id").notNull(),
    collectionId: uuid("collection_id"),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => ({
    userSceneIdx: uniqueIndex("saves_user_scene_idx").on(t.userId, t.sceneId),
  })
);

export const reports = pgTable("reports", {
  id: uuid("id").primaryKey().defaultRandom(),
  sceneId: uuid("scene_id").notNull(),
  reporterId: text("reporter_id").notNull(),
  reason: text("reason").notNull(),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

export const defaultScenes = pgTable("default_scenes", {
  id: uuid("id").primaryKey().defaultRandom(),
  title: text("title").notNull(),
  html: text("html").notNull(),
  size: integer("size").notNull(),
  sortOrder: integer("sort_order").notNull().default(0),
  version: integer("version").notNull().default(1),
  isActive: boolean("is_active").notNull().default(true),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * Bundled scenes are shipped in the APK, so their removal cannot be a row in
 * `default_scenes`. This table is the admin's global "retired" list: every
 * client hides these keys on its next defaults sync, including fresh installs.
 */
export const hiddenBundledScenes = pgTable("hidden_bundled_scenes", {
  key: text("key").primaryKey(),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

/* ------------------------------------------------------------------ */
/* Reading library: collections -> categories -> markdown documents    */
/* ------------------------------------------------------------------ */

export const contentCollections = pgTable("content_collections", {
  id: uuid("id").primaryKey().defaultRandom(),
  /** Stable key used by the client (e.g. "hadith", "learn_islam"). */
  slug: text("slug").notNull().unique(),
  title: text("title").notNull(),
  description: text("description").notNull().default(""),
  sortOrder: integer("sort_order").notNull().default(0),
  /** Icon key and #RRGGBB accent the app draws the category card with. */
  icon: text("icon").notNull().default(""),
  accent: text("accent").notNull().default(""),
  showOnHome: boolean("show_on_home").notNull().default(false),
  showOnRead: boolean("show_on_read").notNull().default(true),
  /** System collections (Hadith, Learn Islam) cannot be removed. */
  isSystem: boolean("is_system").notNull().default(false),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});

export const contentCategories = pgTable("content_categories", {
  id: uuid("id").primaryKey(),
  collectionId: uuid("collection_id")
    .notNull()
    .references(() => contentCollections.id, { onDelete: "cascade" }),
  title: text("title").notNull(),
  description: text("description").notNull().default(""),
  sortOrder: integer("sort_order").notNull().default(0),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

export const contentDocuments = pgTable("content_documents", {
  id: uuid("id").primaryKey(),
  collectionId: uuid("collection_id")
    .notNull()
    .references(() => contentCollections.id, { onDelete: "cascade" }),
  categoryId: uuid("category_id")
    .notNull()
    .references(() => contentCategories.id, { onDelete: "cascade" }),
  title: text("title").notNull(),
  /** Markdown source. */
  content: text("content").notNull(),
  excerpt: text("excerpt").notNull().default(""),
  sortOrder: integer("sort_order").notNull().default(0),
  version: integer("version").notNull().default(1),
  contentHash: text("content_hash").notNull().default(""),
  entryCount: integer("entry_count").notNull().default(0),
  /** Published content version in which this document last changed. */
  changedVersion: integer("changed_version").notNull().default(1),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

/** Documents removed by a publish, so clients can be told what to delete. */
export const contentDeletions = pgTable("content_deletions", {
  documentId: uuid("document_id").primaryKey(),
  deletedVersion: integer("deleted_version").notNull(),
  deletedAt: timestamp("deleted_at", { withTimezone: true }).notNull().defaultNow(),
});

/** Single-row published version counter for the content tree. */
export const contentMeta = pgTable("content_meta", {
  id: text("id").primaryKey(),
  version: integer("version").notNull().default(1),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

/**
 * One pending draft of the whole content tree. Admin edits stay here until
 * published; publish validates and applies it in one transaction.
 */
export const contentDrafts = pgTable("content_drafts", {
  id: text("id").primaryKey(),
  baseVersion: integer("base_version").notNull(),
  revision: integer("revision").notNull().default(1),
  snapshot: jsonb("snapshot").notNull(),
  updatedBy: text("updated_by"),
  updatedAt: timestamp("updated_at", { withTimezone: true }).notNull().defaultNow(),
});

export const contentBookmarks = pgTable(
  "content_bookmarks",
  {
    userId: text("user_id").notNull(),
    documentId: uuid("document_id")
      .notNull()
      .references(() => contentDocuments.id, { onDelete: "cascade" }),
    createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
  },
  (t) => ({
    pk: primaryKey({ columns: [t.userId, t.documentId] }),
  })
);

export const auditLog = pgTable("audit_log", {
  id: uuid("id").primaryKey().defaultRandom(),
  action: text("action").notNull(),
  targetType: text("target_type").notNull(),
  targetId: text("target_id"),
  actor: text("actor").notNull().default("admin"),
  meta: jsonb("meta"),
  createdAt: timestamp("created_at", { withTimezone: true }).notNull().defaultNow(),
});
