import type { Hono, Context } from "hono";
import { createHash, randomUUID } from "node:crypto";
import { and, asc, desc, eq, gt, sql } from "drizzle-orm";
import { db } from "./db/client.js";
import {
  auditLog,
  contentBookmarks,
  contentCategories,
  contentCollections,
  contentDocuments,
  contentDeletions,
  contentDrafts,
  contentMeta,
} from "./db/schema.js";
import { bearer, verifyUserToken } from "./auth.js";
import { rateLimit, userKey } from "./rate.js";
import { countPassages, splitFrontMatter } from "./contentParser.js";

type Vars = { userId?: string; userEmail?: string; adminEmail?: string };
type Ctx = Context<{ Variables: Vars }>;

export class ContentError extends Error {
  constructor(
    readonly status: number,
    message: string,
    readonly code?: string,
    readonly extra?: Record<string, unknown>
  ) {
    super(message);
  }
}

const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const SLUG_RE = /^[a-z0-9_]{2,40}$/;
const META_ID = "global";
const DRAFT_ID = "global";
const MAX_COLLECTION_TITLE = 80;
const MAX_CATEGORY_TITLE = 120;
const MAX_DOC_TITLE = 200;
const MAX_DOC_BYTES = 1024 * 1024;

/** What a new database starts with. */
const SEED_COLLECTIONS = [
  {
    slug: "hadith",
    title: "Hadith",
    description: "Prophetic traditions and collections",
    sortOrder: 1,
  },
  {
    slug: "learn_islam",
    title: "Learn Islam",
    description: "Foundations, practice and understanding",
    sortOrder: 2,
  },
];

/** The app ships its own Hadith chapters and would show the card again, so it can't be deleted. */
const isProtected = (slug: string) => slug === "hadith";

/* ------------------------------------------------------------------ */
/* Types                                                               */
/* ------------------------------------------------------------------ */

export type SnapshotDocument = {
  id: string;
  title: string;
  content: string;
  sortOrder: number;
};

export type SnapshotCategory = {
  id: string;
  title: string;
  description: string;
  sortOrder: number;
  documents: SnapshotDocument[];
};

export type SnapshotCollection = {
  id: string;
  slug: string;
  title: string;
  description: string;
  sortOrder: number;
  isSystem: boolean;
  /** Absent when an older app publishes; the stored value is then kept. */
  icon?: string;
  accent?: string;
  showOnHome?: boolean;
  showOnRead?: boolean;
  categories: SnapshotCategory[];
};

export type ContentSnapshot = {
  collections: SnapshotCollection[];
};

type DocumentMeta = {
  id: string;
  title: string;
  excerpt: string;
  sortOrder: number;
  version: number;
  contentHash: string;
  entryCount: number;
  changedVersion: number;
};

type CategoryTree = {
  id: string;
  title: string;
  description: string;
  sortOrder: number;
  documents: DocumentMeta[];
};

type CollectionTree = {
  id: string;
  slug: string;
  title: string;
  description: string;
  sortOrder: number;
  isSystem: boolean;
  icon: string;
  accent: string;
  showOnHome: boolean;
  showOnRead: boolean;
  categories: CategoryTree[];
};

/* ------------------------------------------------------------------ */
/* Helpers                                                             */
/* ------------------------------------------------------------------ */

function uuid(value: string | undefined): string {
  if (!value || !UUID_RE.test(value)) throw new ContentError(404, "Not found");
  return value;
}

async function jsonBody(c: Ctx): Promise<Record<string, unknown>> {
  try {
    const value = await c.req.json();
    return value && typeof value === "object" ? (value as Record<string, unknown>) : {};
  } catch {
    return {};
  }
}

async function optionalUser(c: Ctx) {
  try {
    return await verifyUserToken(bearer(c.req.header("authorization")));
  } catch {
    return null;
  }
}

async function requireUser(c: Ctx) {
  const user = await optionalUser(c);
  if (!user) throw new ContentError(401, "Sign in required", "UNAUTHORIZED");
  return user;
}

async function writeAudit(action: string, targetType: string, targetId: string, meta?: unknown) {
  await db.insert(auditLog).values({
    action,
    targetType,
    targetId,
    meta: meta ?? null,
  });
}

function slugify(value: string): string {
  const slug = value
    .toLowerCase()
    .replace(/[^a-z0-9]+/g, "_")
    .replace(/^_+|_+$/g, "")
    .slice(0, 40);
  return slug.length >= 2 ? slug : `collection_${randomUUID().slice(0, 6)}`;
}

/** Plain-text excerpt derived from markdown (no raw syntax). */
export function markdownExcerpt(markdown: string, max = 180): string {
  const { subtitle, body } = splitFrontMatter(markdown);
  if (subtitle) return subtitle.length <= max ? subtitle : `${subtitle.slice(0, max - 1).trimEnd()}…`;
  const text = body
    .replace(/```[\s\S]*?```/g, " ")
    .replace(/`([^`]*)`/g, "$1")
    .replace(/!\[[^\]]*\]\([^)]*\)/g, " ")
    .replace(/\[([^\]]*)\]\([^)]*\)/g, "$1")
    .replace(/^#{1,6}\s+.*$/gm, " ")
    .replace(/^\s*[-*+]\s+/gm, "")
    .replace(/^\s*\d+\.\s+/gm, "")
    .replace(/^>\s?/gm, "")
    .replace(/[*_~]/g, "")
    .replace(/\s+/g, " ")
    .trim();
  if (text.length <= max) return text;
  return `${text.slice(0, max - 1).trimEnd()}…`;
}

/** Ensures the two base collections and the version row exist. Idempotent. */
/** A draft saved earlier may still carry an older idea of what is protected. */
function withProtection(snapshot: ContentSnapshot): ContentSnapshot {
  return { collections: snapshot.collections.map((col) => ({ ...col, isSystem: isProtected(col.slug) })) };
}

async function ensureSeed() {
  // Only once: a category an admin deleted must not come back.
  const started = await db.select({ id: contentMeta.id }).from(contentMeta).where(eq(contentMeta.id, META_ID)).limit(1);
  if (started[0]) return;
  for (const seed of SEED_COLLECTIONS) {
    await db
      .insert(contentCollections)
      .values({
        slug: seed.slug,
        title: seed.title,
        description: seed.description,
        sortOrder: seed.sortOrder,
        isSystem: isProtected(seed.slug),
        showOnHome: true,
      })
      .onConflictDoNothing({ target: contentCollections.slug });
  }
  await db
    .insert(contentMeta)
    .values({ id: META_ID, version: 1 })
    .onConflictDoNothing({ target: contentMeta.id });
}

async function getVersion(): Promise<number> {
  const rows = await db.select().from(contentMeta).where(eq(contentMeta.id, META_ID)).limit(1);
  return rows[0]?.version ?? 1;
}

let derivedReady = false;

/**
 * Backfills the hash and passage count of documents published before those
 * columns existed. Publishing keeps them current, so one pass per process is
 * enough and the manifest never has to read document bodies.
 */
async function ensureDerivedColumns() {
  if (derivedReady) return;
  const rows = await db.select().from(contentDocuments).where(eq(contentDocuments.contentHash, ""));
  for (const doc of rows) {
    await db
      .update(contentDocuments)
      .set({ contentHash: hashOf(doc.content), entryCount: countPassages(doc.content) })
      .where(eq(contentDocuments.id, doc.id));
  }
  derivedReady = true;
}

function hashOf(content: string): string {
  return createHash("sha256").update(content).digest("hex");
}

/** Published tree, metadata only (no markdown bodies). */
async function buildPublishedTree(): Promise<{ version: number; collections: CollectionTree[] }> {
  await ensureDerivedColumns();
  const [collections, categories, documents, version] = await Promise.all([
    db.select().from(contentCollections).orderBy(asc(contentCollections.sortOrder), asc(contentCollections.createdAt)),
    db.select().from(contentCategories).orderBy(asc(contentCategories.sortOrder), asc(contentCategories.createdAt)),
    db
      .select({
        id: contentDocuments.id,
        categoryId: contentDocuments.categoryId,
        title: contentDocuments.title,
        excerpt: contentDocuments.excerpt,
        sortOrder: contentDocuments.sortOrder,
        version: contentDocuments.version,
        contentHash: contentDocuments.contentHash,
        entryCount: contentDocuments.entryCount,
        changedVersion: contentDocuments.changedVersion,
      })
      .from(contentDocuments)
      .orderBy(asc(contentDocuments.sortOrder), asc(contentDocuments.createdAt)),
    getVersion(),
  ]);

  const docsByCategory = new Map<string, DocumentMeta[]>();
  for (const doc of documents) {
    const list = docsByCategory.get(doc.categoryId) ?? [];
    list.push({
      id: doc.id,
      title: doc.title,
      excerpt: doc.excerpt,
      sortOrder: doc.sortOrder,
      version: doc.version,
      contentHash: doc.contentHash,
      entryCount: doc.entryCount,
      changedVersion: doc.changedVersion,
    });
    docsByCategory.set(doc.categoryId, list);
  }

  const catsByCollection = new Map<string, CategoryTree[]>();
  for (const cat of categories) {
    const list = catsByCollection.get(cat.collectionId) ?? [];
    list.push({
      id: cat.id,
      title: cat.title,
      description: cat.description,
      sortOrder: cat.sortOrder,
      documents: docsByCategory.get(cat.id) ?? [],
    });
    catsByCollection.set(cat.collectionId, list);
  }

  return {
    version,
    collections: collections.map((col) => ({
      id: col.id,
      slug: col.slug,
      title: col.title,
      description: col.description,
      sortOrder: col.sortOrder,
      isSystem: isProtected(col.slug),
      icon: col.icon,
      accent: col.accent,
      showOnHome: col.showOnHome,
      showOnRead: col.showOnRead,
      categories: catsByCollection.get(col.id) ?? [],
    })),
  };
}

/** Full editable snapshot, including markdown bodies. */
async function buildAdminSnapshot(): Promise<ContentSnapshot> {
  const [collections, categories, documents] = await Promise.all([
    db.select().from(contentCollections).orderBy(asc(contentCollections.sortOrder), asc(contentCollections.createdAt)),
    db.select().from(contentCategories).orderBy(asc(contentCategories.sortOrder), asc(contentCategories.createdAt)),
    db.select().from(contentDocuments).orderBy(asc(contentDocuments.sortOrder), asc(contentDocuments.createdAt)),
  ]);

  const docsByCategory = new Map<string, SnapshotDocument[]>();
  for (const doc of documents) {
    const list = docsByCategory.get(doc.categoryId) ?? [];
    list.push({
      id: doc.id,
      title: doc.title,
      content: doc.content,
      sortOrder: doc.sortOrder,
    });
    docsByCategory.set(doc.categoryId, list);
  }

  const catsByCollection = new Map<string, SnapshotCategory[]>();
  for (const cat of categories) {
    const list = catsByCollection.get(cat.collectionId) ?? [];
    list.push({
      id: cat.id,
      title: cat.title,
      description: cat.description,
      sortOrder: cat.sortOrder,
      documents: docsByCategory.get(cat.id) ?? [],
    });
    catsByCollection.set(cat.collectionId, list);
  }

  return {
    collections: collections.map((col) => ({
      id: col.id,
      slug: col.slug,
      title: col.title,
      description: col.description,
      sortOrder: col.sortOrder,
      isSystem: isProtected(col.slug),
      icon: col.icon,
      accent: col.accent,
      showOnHome: col.showOnHome,
      showOnRead: col.showOnRead,
      categories: catsByCollection.get(col.id) ?? [],
    })),
  };
}

function str(value: unknown, max: number): string | null {
  if (typeof value !== "string") return null;
  const trimmed = value.trim();
  if (!trimmed || trimmed.length > max) return null;
  return trimmed;
}

function orderOf(value: unknown, fallback: number): number {
  const n = Number(value);
  return Number.isFinite(n) ? Math.trunc(n) : fallback;
}

function accentOf(value: unknown): string | undefined {
  if (typeof value !== "string") return undefined;
  if (value === "" || /^#[0-9a-f]{6}$/i.test(value)) return value;
  throw new ContentError(400, "Category colour must look like #RRGGBB", "INVALID_SNAPSHOT");
}

/** Validates and normalizes an incoming snapshot. Throws ContentError(400). */
export function validateSnapshot(raw: unknown): ContentSnapshot {
  if (!raw || typeof raw !== "object") {
    throw new ContentError(400, "Snapshot is required", "INVALID_SNAPSHOT");
  }
  const rawCollections = (raw as { collections?: unknown }).collections;
  if (!Array.isArray(rawCollections)) {
    throw new ContentError(400, "Snapshot must contain collections", "INVALID_SNAPSHOT");
  }

  const seenIds = new Set<string>();
  const seenSlugs = new Set<string>();
  const claimId = (value: unknown, what: string): string => {
    if (typeof value !== "string" || !UUID_RE.test(value)) {
      throw new ContentError(400, `${what} has an invalid id`, "INVALID_SNAPSHOT");
    }
    if (seenIds.has(value)) {
      throw new ContentError(400, `${what} id is duplicated`, "INVALID_SNAPSHOT");
    }
    seenIds.add(value);
    return value;
  };

  const collections: SnapshotCollection[] = [];
  for (const rawCol of rawCollections as unknown[]) {
    if (!rawCol || typeof rawCol !== "object") {
      throw new ContentError(400, "Invalid collection", "INVALID_SNAPSHOT");
    }
    const col = rawCol as Record<string, unknown>;
    const id = claimId(col.id, "Collection");
    const title = str(col.title, MAX_COLLECTION_TITLE);
    if (!title) {
      throw new ContentError(400, "Collection title is required (max 80 chars)", "INVALID_SNAPSHOT");
    }
    const rawSlug = typeof col.slug === "string" ? col.slug.trim().toLowerCase() : "";
    const slug = rawSlug || slugify(title);
    if (!SLUG_RE.test(slug)) {
      throw new ContentError(400, `Invalid collection slug "${slug}"`, "INVALID_SNAPSHOT");
    }
    if (seenSlugs.has(slug)) {
      throw new ContentError(400, `Collection slug "${slug}" is duplicated`, "INVALID_SNAPSHOT");
    }
    seenSlugs.add(slug);
    const description =
      typeof col.description === "string" ? col.description.trim().slice(0, 500) : "";
    const rawCats = Array.isArray(col.categories) ? col.categories : [];
    const categories: SnapshotCategory[] = [];
    for (const rawCat of rawCats as unknown[]) {
      if (!rawCat || typeof rawCat !== "object") {
        throw new ContentError(400, "Invalid category", "INVALID_SNAPSHOT");
      }
      const cat = rawCat as Record<string, unknown>;
      const catId = claimId(cat.id, "Category");
      const catTitle = str(cat.title, MAX_CATEGORY_TITLE);
      if (!catTitle) {
        throw new ContentError(400, "Category title is required (max 120 chars)", "INVALID_SNAPSHOT");
      }
      const catDescription =
        typeof cat.description === "string" ? cat.description.trim().slice(0, 500) : "";
      const rawDocs = Array.isArray(cat.documents) ? cat.documents : [];
      const documents: SnapshotDocument[] = [];
      for (const rawDoc of rawDocs as unknown[]) {
        if (!rawDoc || typeof rawDoc !== "object") {
          throw new ContentError(400, "Invalid document", "INVALID_SNAPSHOT");
        }
        const doc = rawDoc as Record<string, unknown>;
        const docId = claimId(doc.id, "Document");
        const docTitle = str(doc.title, MAX_DOC_TITLE);
        if (!docTitle) {
          throw new ContentError(400, "Document title is required (max 200 chars)", "INVALID_SNAPSHOT");
        }
        if (typeof doc.content !== "string") {
          throw new ContentError(400, "Document content must be markdown text", "INVALID_SNAPSHOT");
        }
        if (Buffer.byteLength(doc.content, "utf8") > MAX_DOC_BYTES) {
          throw new ContentError(400, "Document is larger than 1 MB", "INVALID_SNAPSHOT");
        }
        documents.push({
          id: docId,
          title: docTitle,
          content: doc.content,
          sortOrder: orderOf(doc.sortOrder, documents.length),
        });
      }
      categories.push({
        id: catId,
        title: catTitle,
        description: catDescription,
        sortOrder: orderOf(cat.sortOrder, categories.length),
        documents,
      });
    }
    collections.push({
      id,
      slug,
      title,
      description,
      sortOrder: orderOf(col.sortOrder, collections.length),
      isSystem: isProtected(slug),
      icon: typeof col.icon === "string" ? col.icon.trim().slice(0, 40) : undefined,
      accent: accentOf(col.accent),
      showOnHome: typeof col.showOnHome === "boolean" ? col.showOnHome : undefined,
      showOnRead: typeof col.showOnRead === "boolean" ? col.showOnRead : undefined,
      categories,
    });
  }

  if (collections.length === 0) {
    throw new ContentError(400, "At least one collection is required", "INVALID_SNAPSHOT");
  }
  return { collections };
}

/** Applies a validated snapshot to the published tables inside [tx]. */
async function applySnapshot(
  tx: Parameters<Parameters<typeof db.transaction>[0]>[0],
  snapshot: ContentSnapshot,
  nextVersion: number
) {
  const existingCollections = await tx.select().from(contentCollections);
  const existingCategories = await tx.select().from(contentCategories);
  const existingDocuments = await tx.select().from(contentDocuments);
  const existingDocsById = new Map(existingDocuments.map((d) => [d.id, d]));
  const existingCollectionsById = new Map(existingCollections.map((c) => [c.id, c]));
  const existingCollectionsBySlug = new Map(existingCollections.map((c) => [c.slug, c]));

  const collectionIdByClientId = new Map<string, string>();
  const keepCollectionIds = new Set<string>();
  const keepCategoryIds = new Set<string>();
  const keepDocumentIds = new Set<string>();
  const now = new Date();

  const usedSlugs = new Set(existingCollections.map((c) => c.slug));

  for (const col of snapshot.collections) {
    // Preserve a system collection's id when its slug matches.
    const bySlug = existingCollectionsBySlug.get(col.slug);
    const byId = existingCollectionsById.get(col.id);
    const resolvedId = byId?.id ?? bySlug?.id ?? col.id;
    let slug = col.slug;
    if (slug !== bySlug?.slug && usedSlugs.has(slug) && bySlug?.id !== resolvedId) {
      slug = `${slug}_${randomUUID().slice(0, 6)}`;
    }
    usedSlugs.add(slug);
    collectionIdByClientId.set(col.id, resolvedId);
    keepCollectionIds.add(resolvedId);

    if (byId || bySlug) {
      await tx
        .update(contentCollections)
        .set({
          slug,
          title: col.title,
          description: col.description,
          sortOrder: col.sortOrder,
          isSystem: isProtected(slug),
          // undefined leaves the stored value untouched.
          icon: col.icon,
          accent: col.accent,
          showOnHome: col.showOnHome,
          showOnRead: col.showOnRead,
        })
        .where(eq(contentCollections.id, resolvedId));
    } else {
      await tx.insert(contentCollections).values({
        id: resolvedId,
        slug,
        title: col.title,
        description: col.description,
        sortOrder: col.sortOrder,
        isSystem: isProtected(slug),
        icon: col.icon,
        accent: col.accent,
        showOnHome: col.showOnHome,
        showOnRead: col.showOnRead,
      });
    }
  }

  for (const col of snapshot.collections) {
    const collectionId = collectionIdByClientId.get(col.id)!;
    for (const cat of col.categories) {
      keepCategoryIds.add(cat.id);
      const existing = existingCategories.find((c) => c.id === cat.id);
      if (existing) {
        await tx
          .update(contentCategories)
          .set({
            collectionId,
            title: cat.title,
            description: cat.description,
            sortOrder: cat.sortOrder,
            updatedAt: now,
          })
          .where(eq(contentCategories.id, cat.id));
      } else {
        await tx.insert(contentCategories).values({
          id: cat.id,
          collectionId,
          title: cat.title,
          description: cat.description,
          sortOrder: cat.sortOrder,
        });
      }

      for (const doc of cat.documents) {
        keepDocumentIds.add(doc.id);
        const old = existingDocsById.get(doc.id);
        const excerpt = markdownExcerpt(doc.content);
        const contentHash = hashOf(doc.content);
        const entryCount = countPassages(doc.content);
        if (old) {
          const changed =
            old.contentHash !== contentHash ||
            old.title !== doc.title ||
            old.content !== doc.content ||
            old.categoryId !== cat.id ||
            old.collectionId !== collectionId ||
            old.sortOrder !== doc.sortOrder ||
            old.excerpt !== excerpt;
          await tx
            .update(contentDocuments)
            .set({
              collectionId,
              categoryId: cat.id,
              title: doc.title,
              content: doc.content,
              excerpt,
              sortOrder: doc.sortOrder,
              version: changed ? old.version + 1 : old.version,
              contentHash,
              entryCount,
              changedVersion: changed ? nextVersion : old.changedVersion,
              updatedAt: changed ? now : old.updatedAt,
            })
            .where(eq(contentDocuments.id, doc.id));
        } else {
          await tx.insert(contentDocuments).values({
            id: doc.id,
            collectionId,
            categoryId: cat.id,
            title: doc.title,
            content: doc.content,
            excerpt,
            sortOrder: doc.sortOrder,
            version: 1,
            contentHash,
            entryCount,
            changedVersion: nextVersion,
          });
        }
      }
    }
  }

  // A document that was deleted earlier and is published again is live once more.
  for (const id of keepDocumentIds) {
    if (!existingDocsById.has(id)) {
      await tx.delete(contentDeletions).where(eq(contentDeletions.documentId, id));
    }
  }

  // Remove documents/categories/collections that disappeared from the snapshot.
  for (const doc of existingDocuments) {
    if (!keepDocumentIds.has(doc.id)) {
      await tx.delete(contentDocuments).where(eq(contentDocuments.id, doc.id));
      await tx
        .insert(contentDeletions)
        .values({ documentId: doc.id, deletedVersion: nextVersion })
        .onConflictDoUpdate({
          target: contentDeletions.documentId,
          set: { deletedVersion: nextVersion, deletedAt: now },
        });
    }
  }
  for (const cat of existingCategories) {
    if (!keepCategoryIds.has(cat.id)) {
      await tx.delete(contentCategories).where(eq(contentCategories.id, cat.id));
    }
  }
  for (const col of existingCollections) {
    if (!keepCollectionIds.has(col.id) && !isProtected(col.slug)) {
      await tx.delete(contentCollections).where(eq(contentCollections.id, col.id));
    }
  }
}

function documentJson(row: {
  id: string;
  title: string;
  content: string;
  excerpt: string;
  version: number;
  sortOrder: number;
  categoryId: string;
  categoryTitle: string | null;
  collectionId: string;
  collectionSlug: string | null;
  collectionTitle: string | null;
  contentHash: string;
  entryCount: number;
}) {
  return {
    id: row.id,
    title: row.title,
    content: row.content,
    excerpt: row.excerpt,
    version: row.version,
    sortOrder: row.sortOrder,
    categoryId: row.categoryId,
    categoryTitle: row.categoryTitle ?? "",
    collectionId: row.collectionId,
    collectionSlug: row.collectionSlug ?? "",
    collectionTitle: row.collectionTitle ?? "",
    contentHash: row.contentHash,
    entryCount: row.entryCount,
  };
}

/* ------------------------------------------------------------------ */
/* Routes                                                              */
/* ------------------------------------------------------------------ */

export function registerContentRoutes(app: Hono<any>) {
  /* ---------------- public content ---------------- */

  app.get("/content/manifest", async (c: Ctx) => {
    await ensureSeed();
    const tree = await buildPublishedTree();
    return c.json({ version: tree.version, items: tree.collections });
  });

  /**
   * What changed since content version N. The tree is metadata only and is the
   * authority on what exists; changed/deleted tell the client what to fetch and
   * drop. An unknown or newer `since` gets a full answer.
   */
  app.get("/content/changes", async (c: Ctx) => {
    await ensureSeed();
    const tree = await buildPublishedTree();
    const raw = Number(c.req.query("since") ?? 0);
    const since = Number.isInteger(raw) && raw > 0 && raw <= tree.version ? raw : 0;
    if (since === tree.version) {
      return c.json({ version: tree.version, since, unchanged: true });
    }
    const changed = tree.collections
      .flatMap((col) => col.categories)
      .flatMap((cat) => cat.documents)
      .filter((doc) => since === 0 || doc.changedVersion > since)
      .map((doc) => doc.id);
    const deleted = await db
      .select({ id: contentDeletions.documentId })
      .from(contentDeletions)
      .where(gt(contentDeletions.deletedVersion, since));
    return c.json({
      version: tree.version,
      since,
      unchanged: false,
      items: tree.collections,
      changed,
      deleted: deleted.map((row) => row.id),
    });
  });

  app.get("/content/collections", async (c: Ctx) => {
    await ensureSeed();
    const tree = await buildPublishedTree();
    const hash = createHash("sha1");
    hash.update(`v${tree.version};`);
    for (const col of tree.collections) {
      hash.update(
        `${col.id}:${col.title}:${col.description}:${col.sortOrder}:${col.icon}:${col.accent}:${col.showOnHome}:${col.showOnRead};`
      );
      for (const cat of col.categories) {
        hash.update(`c${cat.id}:${cat.title}:${cat.description}:${cat.sortOrder};`);
        for (const doc of cat.documents) {
          hash.update(`d${doc.id}:${doc.title}:${doc.version}:${doc.sortOrder};`);
        }
      }
    }
    const etag = `W/"${hash.digest("hex")}"`;
    if (c.req.header("if-none-match") === etag) {
      return new Response(null, { status: 304, headers: { ETag: etag } });
    }
    c.header("ETag", etag);
    c.header("Cache-Control", "no-cache");
    return c.json({ version: tree.version, items: tree.collections });
  });

  app.get("/content/documents/:id", async (c: Ctx) => {
    const id = uuid(c.req.param("id"));
    const viewer = await optionalUser(c);
    const rows = await db
      .select({
        id: contentDocuments.id,
        title: contentDocuments.title,
        content: contentDocuments.content,
        excerpt: contentDocuments.excerpt,
        version: contentDocuments.version,
        sortOrder: contentDocuments.sortOrder,
        categoryId: contentDocuments.categoryId,
        categoryTitle: contentCategories.title,
        collectionId: contentDocuments.collectionId,
        collectionSlug: contentCollections.slug,
        collectionTitle: contentCollections.title,
         contentHash: contentDocuments.contentHash,
         entryCount: contentDocuments.entryCount,
      })
      .from(contentDocuments)
      .leftJoin(contentCategories, eq(contentCategories.id, contentDocuments.categoryId))
      .leftJoin(contentCollections, eq(contentCollections.id, contentDocuments.collectionId))
      .where(eq(contentDocuments.id, id))
      .limit(1);
    const row = rows[0];
    if (!row) throw new ContentError(404, "Document not found");
    let isBookmarked = false;
    if (viewer) {
      const marks = await db
        .select({ documentId: contentBookmarks.documentId })
        .from(contentBookmarks)
        .where(and(eq(contentBookmarks.userId, viewer.userId), eq(contentBookmarks.documentId, id)))
        .limit(1);
      isBookmarked = marks.length > 0;
    }
    return c.json({ document: documentJson(row), isBookmarked });
  });

  app.get("/content/random", async (c: Ctx) => {
    const slug = (c.req.query("collection") ?? "hadith").trim().toLowerCase();
    const rows = await db
      .select({
        id: contentDocuments.id,
        title: contentDocuments.title,
        content: contentDocuments.content,
        excerpt: contentDocuments.excerpt,
        version: contentDocuments.version,
        sortOrder: contentDocuments.sortOrder,
        categoryId: contentDocuments.categoryId,
        categoryTitle: contentCategories.title,
        collectionId: contentDocuments.collectionId,
        collectionSlug: contentCollections.slug,
        collectionTitle: contentCollections.title,
        contentHash: contentDocuments.contentHash,
        entryCount: contentDocuments.entryCount,
      })
      .from(contentDocuments)
      .innerJoin(contentCollections, eq(contentCollections.id, contentDocuments.collectionId))
      .leftJoin(contentCategories, eq(contentCategories.id, contentDocuments.categoryId))
      .where(eq(contentCollections.slug, slug))
      .orderBy(sql`random()`)
      .limit(1);
    const row = rows[0];
    if (!row) throw new ContentError(404, "No documents published yet", "EMPTY");
    return c.json({ document: documentJson(row) });
  });

  app.get("/content/bookmarks", async (c: Ctx) => {
    const user = await requireUser(c);
    const rows = await db
      .select({
        documentId: contentDocuments.id,
        title: contentDocuments.title,
        excerpt: contentDocuments.excerpt,
        version: contentDocuments.version,
        sortOrder: contentDocuments.sortOrder,
        categoryId: contentDocuments.categoryId,
        categoryTitle: contentCategories.title,
        collectionId: contentDocuments.collectionId,
        collectionSlug: contentCollections.slug,
        collectionTitle: contentCollections.title,
        createdAt: contentBookmarks.createdAt,
      })
      .from(contentBookmarks)
      .innerJoin(contentDocuments, eq(contentDocuments.id, contentBookmarks.documentId))
      .leftJoin(contentCategories, eq(contentCategories.id, contentDocuments.categoryId))
      .leftJoin(contentCollections, eq(contentCollections.id, contentDocuments.collectionId))
      .where(eq(contentBookmarks.userId, user.userId))
      .orderBy(desc(contentBookmarks.createdAt));
    return c.json({
      items: rows.map((r) => ({
        id: r.documentId,
        title: r.title,
        excerpt: r.excerpt,
        version: r.version,
        sortOrder: r.sortOrder,
        categoryId: r.categoryId,
        categoryTitle: r.categoryTitle ?? "",
        collectionId: r.collectionId,
        collectionSlug: r.collectionSlug ?? "",
        collectionTitle: r.collectionTitle ?? "",
        bookmarkedAt: r.createdAt.getTime(),
      })),
    });
  });

  app.post(
    "/content/documents/:id/bookmark",
    rateLimit({ name: "content_bookmark", limit: 240, windowMs: 60 * 60 * 1000, key: userKey }),
    async (c: Ctx) => {
      const user = await requireUser(c);
      const id = uuid(c.req.param("id"));
      const docs = await db
        .select({ id: contentDocuments.id })
        .from(contentDocuments)
        .where(eq(contentDocuments.id, id))
        .limit(1);
      if (!docs[0]) throw new ContentError(404, "Document not found");
      await db
        .insert(contentBookmarks)
        .values({ userId: user.userId, documentId: id })
        .onConflictDoNothing();
      return c.json({ bookmarked: true });
    }
  );

  app.delete("/content/documents/:id/bookmark", async (c: Ctx) => {
    const user = await requireUser(c);
    const id = uuid(c.req.param("id"));
    await db
      .delete(contentBookmarks)
      .where(and(eq(contentBookmarks.userId, user.userId), eq(contentBookmarks.documentId, id)));
    return c.json({ bookmarked: false });
  });

  /* ---------------- admin content workspace (draft + publish) ---------------- */
  // `/admin/*` is gated by the middleware in app.ts (admin JWT or verified allowlisted user).

  app.get("/admin/content/workspace", async (c: Ctx) => {
    await ensureSeed();
    const [published, draftRows] = await Promise.all([
      buildAdminSnapshot(),
      db.select().from(contentDrafts).where(eq(contentDrafts.id, DRAFT_ID)).limit(1),
    ]);
    const version = await getVersion();
    const draft = draftRows[0];
    return c.json({
      version,
      published,
      draft: draft
        ? {
            baseVersion: draft.baseVersion,
            revision: draft.revision,
            snapshot: withProtection(draft.snapshot as ContentSnapshot),
            updatedAt: draft.updatedAt.getTime(),
            updatedBy: draft.updatedBy,
          }
        : null,
    });
  });

  app.put("/admin/content/draft", async (c: Ctx) => {
    await ensureSeed();
    const body = await jsonBody(c);
    const snapshot = validateSnapshot(body.snapshot);
    const version = await getVersion();
    const baseVersion = Number.isFinite(Number(body.baseVersion)) ? Number(body.baseVersion) : version;
    if (baseVersion !== version) {
      throw new ContentError(
        409,
        "Content changed since this draft started. Reload the workspace before editing.",
        "CONFLICT",
        { currentVersion: version }
      );
    }
    const existingRows = await db.select().from(contentDrafts).where(eq(contentDrafts.id, DRAFT_ID)).limit(1);
    const existing = existingRows[0];
    if (
      existing &&
      body.revision !== undefined &&
      body.revision !== null &&
      Number(body.revision) !== existing.revision
    ) {
      throw new ContentError(
        409,
        "Another administrator saved a newer draft. Reload or merge before saving.",
        "CONFLICT",
        {
          draft: {
            baseVersion: existing.baseVersion,
            revision: existing.revision,
            snapshot: existing.snapshot,
            updatedAt: existing.updatedAt.getTime(),
          },
        }
      );
    }
    const now = new Date();
    const updatedBy = c.get("adminEmail") ?? "admin";
    if (existing) {
      const [updated] = await db
        .update(contentDrafts)
        .set({
          baseVersion,
          revision: existing.revision + 1,
          snapshot,
          updatedBy,
          updatedAt: now,
        })
        .where(eq(contentDrafts.id, DRAFT_ID))
        .returning();
      return c.json({
        draft: {
          baseVersion: updated!.baseVersion,
          revision: updated!.revision,
          snapshot: updated!.snapshot,
          updatedAt: updated!.updatedAt.getTime(),
        },
      });
    }
    const [created] = await db
      .insert(contentDrafts)
      .values({ id: DRAFT_ID, baseVersion, revision: 1, snapshot, updatedBy })
      .returning();
    return c.json({
      draft: {
        baseVersion: created!.baseVersion,
        revision: created!.revision,
        snapshot: created!.snapshot,
        updatedAt: created!.updatedAt.getTime(),
      },
    });
  });

  app.delete("/admin/content/draft", async (c: Ctx) => {
    await db.delete(contentDrafts).where(eq(contentDrafts.id, DRAFT_ID));
    return c.json({ ok: true });
  });

  app.post("/admin/content/publish", async (c: Ctx) => {
    await ensureSeed();
    const body = await jsonBody(c);
    const baseVersion = Number(body.baseVersion);
    if (!Number.isFinite(baseVersion)) {
      throw new ContentError(400, "baseVersion is required", "INVALID_SNAPSHOT");
    }
    const bodySnapshot =
      body.snapshot !== undefined && body.snapshot !== null ? validateSnapshot(body.snapshot) : null;

    const result = await db.transaction(async (tx) => {
      // Lock the version row; concurrent publishes serialize on it.
      await tx.execute(sql`select ${contentMeta.id} from ${contentMeta} where ${contentMeta.id} = ${META_ID} for update`);
      const metaRows = await tx.select().from(contentMeta).where(eq(contentMeta.id, META_ID)).limit(1);
      const meta = metaRows[0];
      if (!meta) throw new ContentError(500, "Content metadata missing");
      const draftRows = await tx.select().from(contentDrafts).where(eq(contentDrafts.id, DRAFT_ID)).limit(1);
      const draft = draftRows[0];

      if (meta.version !== baseVersion) {
        throw new ContentError(
          409,
          "Content was published by someone else. Reload the workspace before publishing.",
          "CONFLICT",
          { currentVersion: meta.version }
        );
      }
      if (
        draft &&
        body.revision !== undefined &&
        body.revision !== null &&
        Number(body.revision) !== draft.revision
      ) {
        throw new ContentError(
          409,
          "Another administrator saved a newer draft. Reload before publishing.",
          "CONFLICT",
          { revision: draft.revision }
        );
      }

      const snapshot = bodySnapshot ?? (draft ? validateSnapshot(draft.snapshot) : null);
      if (!snapshot) {
        throw new ContentError(400, "There are no changes to publish", "EMPTY_DRAFT");
      }

      await applySnapshot(tx, snapshot, meta.version + 1);
      const [updatedMeta] = await tx
        .update(contentMeta)
        .set({ version: sql`${contentMeta.version} + 1`, updatedAt: new Date() })
        .where(eq(contentMeta.id, META_ID))
        .returning();
      await tx.delete(contentDrafts).where(eq(contentDrafts.id, DRAFT_ID));
      return { version: updatedMeta?.version ?? meta.version + 1 };
    });

    try {
      await writeAudit("content.publish", "content", "global", { version: result.version });
    } catch {
      // Audit failure must not undo a successful publish.
    }

    const tree = await buildPublishedTree();
    return c.json({ version: result.version, items: tree.collections });
  });

  // Aliases that map the draft/publish workflow onto the individual
  // collection/category/document operations described in the plan.
  app.get("/admin/content/collections", async (c: Ctx) => {
    await ensureSeed();
    const tree = await buildPublishedTree();
    return c.json({ version: tree.version, items: tree.collections });
  });

  app.post("/admin/content/collections", async (c: Ctx) => {
    await ensureSeed();
    const body = await jsonBody(c);
    const title = str(body.title, MAX_COLLECTION_TITLE);
    if (!title) throw new ContentError(400, "Collection title is required (max 80 chars)", "INVALID_TITLE");
    const description = typeof body.description === "string" ? body.description.trim().slice(0, 500) : "";
    const slug = (typeof body.slug === "string" && body.slug.trim()) || slugify(title);
    if (!SLUG_RE.test(slug)) throw new ContentError(400, "Invalid slug", "INVALID_SLUG");
    const existing = await db.select().from(contentCollections).where(eq(contentCollections.slug, slug)).limit(1);
    if (existing[0]) throw new ContentError(409, "A collection with that slug already exists", "DUPLICATE");
    const maxOrder = await db.select({ m: sql<number>`coalesce(max(${contentCollections.sortOrder}), 0)` }).from(contentCollections);
    const [created] = await db
      .insert(contentCollections)
      .values({
        slug,
        title,
        description,
        sortOrder: Number(maxOrder[0]?.m ?? 0) + 1,
        isSystem: false,
      })
      .returning();
    await writeAudit("content_collection.create", "content_collection", created!.id, { slug });
    return c.json({ collection: created }, 201);
  });
}
