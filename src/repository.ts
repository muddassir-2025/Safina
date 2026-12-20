import type { Hono, Context } from "hono";
import { randomUUID } from "node:crypto";
import { and, asc, desc, eq, ilike, or, sql, type SQL } from "drizzle-orm";
import { bearer, verifyUserToken, type SceneUser } from "./auth.js";
import { ContentError, markdownExcerpt } from "./content.js";
import { db } from "./db/client.js";
import {
  auditLog,
  profiles,
  repoBookmarks,
  repoDocuments,
  repoFollows,
  repoHearts,
  repoReports,
} from "./db/schema.js";
import { rateLimit } from "./rate.js";

/**
 * Public Repository: Markdown files anyone can read and signed-in people publish
 * under their channel name. Account ids and emails are only ever sent to admins.
 */

const PAGE = 50;
const MAX_TITLE = 120;
const MAX_CATEGORY = 40;
const MAX_CONTENT_BYTES = 200 * 1024;
const MAX_REASON = 300;
const UUID_RE = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i;
const HOUR = 60 * 60 * 1000;

const notFound = () => new ContentError(404, "This file is no longer available", "NOT_FOUND");

async function viewerOf(c: Context): Promise<SceneUser | null> {
  return verifyUserToken(bearer(c.req.header("authorization"))).catch(() => null);
}

async function requireUser(c: Context): Promise<SceneUser> {
  const user = await viewerOf(c);
  if (!user) throw new ContentError(401, "Sign in first", "UNAUTHORIZED");
  return user;
}

/** The reviewer sign-in only types an address, and admins write to the addresses they see here. */
async function requireGoogleUser(c: Context): Promise<SceneUser> {
  const user = await requireUser(c);
  if (!user.emailVerified) throw new ContentError(403, "Sign in with Google first", "GOOGLE_REQUIRED");
  return user;
}

async function requireAuthor(c: Context): Promise<SceneUser> {
  const user = await requireGoogleUser(c);
  const [profile] = await db.select().from(profiles).where(eq(profiles.userId, user.userId)).limit(1);
  if (!profile) throw new ContentError(409, "Choose a channel name before publishing", "CHANNEL_REQUIRED");
  if (profile.blocked) throw new ContentError(403, "This account can no longer publish", "BLOCKED");
  return user;
}

async function bodyOf(c: Context): Promise<Record<string, unknown>> {
  const value = await c.req.json().catch(() => null);
  return value && typeof value === "object" ? (value as Record<string, unknown>) : {};
}

const line = (raw: unknown) =>
  typeof raw === "string" ? raw.replace(/[\u0000-\u001f\u007f]+/g, " ").replace(/\s+/g, " ").trim() : "";

function docId(c: Context): string {
  const id = c.req.param("id") ?? "";
  if (!UUID_RE.test(id)) throw notFound();
  return id;
}

const pattern = (q: string) => `%${q.replace(/[\\%_]/g, "\\$&")}%`;
const pageOf = (c: Context) => Math.min(10_000, Math.max(1, Number.parseInt(c.req.query("page") ?? "1", 10) || 1));

async function readFile(body: Record<string, unknown>) {
  const title = line(body.title);
  const typed = line(body.category);
  const content = typeof body.content === "string" ? body.content.replace(/\u0000/g, "").trim() : "";
  if (!title || title.length > MAX_TITLE) {
    throw new ContentError(400, `Add a title of up to ${MAX_TITLE} characters`, "INVALID_TITLE");
  }
  if (!typed || typed.length > MAX_CATEGORY) {
    throw new ContentError(400, `Add a category of up to ${MAX_CATEGORY} characters`, "INVALID_CATEGORY");
  }
  if (!content) throw new ContentError(400, "This file is empty", "INVALID_CONTENT");
  if (Buffer.byteLength(content, "utf8") > MAX_CONTENT_BYTES) {
    throw new ContentError(400, "Files can be up to 200 KB", "INVALID_CONTENT");
  }
  // "seerah" joins an existing "Seerah" instead of starting a second group.
  const [known] = await db
    .select({ category: repoDocuments.category })
    .from(repoDocuments)
    .where(sql`lower(${repoDocuments.category}) = lower(${typed})`)
    .orderBy(asc(repoDocuments.createdAt))
    .limit(1);
  return { title, category: known?.category ?? typed, content, excerpt: markdownExcerpt(content) };
}

/** What [viewer] sees of each file. Blocked authors' files are left out. */
async function listFiles(viewer: SceneUser | null, filters: SQL[], order: SQL[], page: number) {
  const me = viewer?.userId ?? "";
  const rows = await db
    .select({
      id: repoDocuments.id,
      title: repoDocuments.title,
      category: repoDocuments.category,
      excerpt: repoDocuments.excerpt,
      createdAt: repoDocuments.createdAt,
      author: profiles.channelName,
      own: sql<boolean>`${repoDocuments.ownerId} = ${me}`,
      hearts: sql<number>`(select count(*)::int from repo_hearts h where h.document_id = ${repoDocuments.id})`,
      hearted: sql<boolean>`exists (select 1 from repo_hearts h where h.document_id = ${repoDocuments.id} and h.user_id = ${me})`,
      saved: sql<boolean>`exists (select 1 from repo_bookmarks b where b.document_id = ${repoDocuments.id} and b.user_id = ${me})`,
    })
    .from(repoDocuments)
    .innerJoin(profiles, eq(profiles.userId, repoDocuments.ownerId))
    .where(and(eq(profiles.blocked, false), ...filters))
    .orderBy(...order, desc(repoDocuments.createdAt), asc(repoDocuments.id))
    .limit(PAGE + 1)
    .offset((page - 1) * PAGE);
  return {
    items: rows.slice(0, PAGE).map((row) => ({ ...row, createdAt: row.createdAt.getTime() })),
    hasMore: rows.length > PAGE,
  };
}

async function visibleFile(viewer: SceneUser | null, id: string) {
  const { items } = await listFiles(viewer, [eq(repoDocuments.id, id)], [], 1);
  if (!items[0]) throw notFound();
  return items[0];
}

async function channelOwner(name: string): Promise<string> {
  const [row] = await db
    .select({ userId: profiles.userId })
    .from(profiles)
    .where(and(sql`lower(${profiles.channelName}) = lower(${name})`, eq(profiles.blocked, false)))
    .limit(1);
  if (!row) throw new ContentError(404, "This channel is no longer available", "NOT_FOUND");
  return row.userId;
}

export function registerRepositoryRoutes(app: Hono<any>) {
  /* ---------------- reading ---------------- */

  app.get("/repository/documents", async (c: Context) => {
    const saved = c.req.query("saved") === "true";
    const viewer = saved ? await requireUser(c) : await viewerOf(c);
    const q = line(c.req.query("q"));
    const author = line(c.req.query("channel"));
    const filters: SQL[] = [];
    if (q) {
      const like = pattern(q);
      filters.push(
        or(
          ilike(repoDocuments.title, like),
          ilike(repoDocuments.category, like),
          ilike(repoDocuments.content, like),
          // Inside one channel its name would match every file.
          author ? undefined : ilike(profiles.channelName, like)
        )!
      );
    }
    if (author) filters.push(sql`lower(${profiles.channelName}) = lower(${author})`);
    if (saved) {
      filters.push(
        sql`exists (select 1 from repo_bookmarks b where b.document_id = ${repoDocuments.id} and b.user_id = ${viewer!.userId})`
      );
    }
    return c.json(await listFiles(viewer, filters, [sql`lower(${repoDocuments.category})`], pageOf(c)));
  });

  app.get("/repository/documents/:id", async (c: Context) => {
    const id = docId(c);
    const document = await visibleFile(await viewerOf(c), id);
    const [row] = await db
      .select({ content: repoDocuments.content })
      .from(repoDocuments)
      .where(eq(repoDocuments.id, id));
    if (!row) throw notFound();
    return c.json({ document: { ...document, content: row.content } });
  });

  app.get("/repository/categories", async (c: Context) => {
    const rows = await db
      .select({ name: repoDocuments.category })
      .from(repoDocuments)
      .innerJoin(profiles, eq(profiles.userId, repoDocuments.ownerId))
      .where(eq(profiles.blocked, false))
      .groupBy(repoDocuments.category)
      .orderBy(desc(sql`count(*)`), asc(repoDocuments.category))
      .limit(30);
    return c.json({ items: rows.map((row) => row.name) });
  });

  /** The followed channels and the viewer's own; with a search, every channel that has files and matches. */
  app.get("/repository/channels", async (c: Context) => {
    const me = (await viewerOf(c))?.userId ?? "";
    const q = line(c.req.query("q"));
    const name = line(c.req.query("name"));
    // Written out because a query on one table leaves its name off the columns.
    const files = sql<number>`(select count(*)::int from repo_documents d where d.owner_id = "profiles"."user_id")`;
    const followers = sql<number>`(select count(*)::int from repo_follows f where f.channel_id = "profiles"."user_id")`;
    const following = sql<boolean>`exists (select 1 from repo_follows f where f.channel_id = "profiles"."user_id" and f.user_id = ${me})`;
    const filter = name
      ? sql`lower(${profiles.channelName}) = lower(${name})`
      : q
        ? and(ilike(profiles.channelName, pattern(q)), or(sql`${files} > 0`, following))
        : or(following, and(eq(profiles.userId, me), sql`${files} > 0`));
    const rows = await db
      .select({
        name: profiles.channelName,
        files,
        followers,
        following,
        own: sql<boolean>`${profiles.userId} = ${me}`,
      })
      .from(profiles)
      .where(and(eq(profiles.blocked, false), filter))
      .orderBy(desc(sql`${profiles.userId} = ${me}`), desc(following), sql`lower(${profiles.channelName})`)
      .limit(200);
    return c.json({ items: rows });
  });

  /* ---------------- publishing ---------------- */

  app.post("/repository/documents", rateLimit({ name: "repo-publish", limit: 20, windowMs: HOUR }), async (c: Context) => {
    const user = await requireAuthor(c);
    const body = await bodyOf(c);
    const file = await readFile(body);
    // The app picks the id, so sending the same file again after a lost answer adds nothing.
    const id = typeof body.id === "string" && UUID_RE.test(body.id) ? body.id : randomUUID();
    await db.insert(repoDocuments).values({ id, ownerId: user.userId, ...file }).onConflictDoNothing();
    const document = await visibleFile(user, id);
    if (!document.own) throw new ContentError(409, "Try publishing again", "CONFLICT");
    return c.json({ document: { ...document, content: file.content } }, 201);
  });

  app.put("/repository/documents/:id", rateLimit({ name: "repo-edit", limit: 60, windowMs: HOUR }), async (c: Context) => {
    const id = docId(c);
    const user = await requireAuthor(c);
    const file = await readFile(await bodyOf(c));
    const updated = await db
      .update(repoDocuments)
      .set({ ...file, updatedAt: new Date() })
      .where(and(eq(repoDocuments.id, id), eq(repoDocuments.ownerId, user.userId)))
      .returning({ id: repoDocuments.id });
    if (!updated[0]) throw notFound();
    return c.json({ document: { ...(await visibleFile(user, id)), content: file.content } });
  });

  app.delete("/repository/documents/:id", async (c: Context) => {
    const user = await requireUser(c);
    const gone = await db
      .delete(repoDocuments)
      .where(and(eq(repoDocuments.id, docId(c)), eq(repoDocuments.ownerId, user.userId)))
      .returning({ id: repoDocuments.id });
    if (!gone[0]) throw notFound();
    return c.json({ ok: true });
  });

  /* ---------------- hearts, bookmarks, follows, reports ---------------- */

  const often = rateLimit({ name: "repo-react", limit: 600, windowMs: HOUR });

  for (const [path, table] of [["heart", repoHearts], ["bookmark", repoBookmarks]] as const) {
    app.put(`/repository/documents/:id/${path}`, often, async (c: Context) => {
      const user = await requireUser(c);
      const id = docId(c);
      await visibleFile(user, id);
      await db.insert(table).values({ userId: user.userId, documentId: id }).onConflictDoNothing();
      return c.json({ document: await visibleFile(user, id) });
    });
    app.delete(`/repository/documents/:id/${path}`, often, async (c: Context) => {
      const user = await requireUser(c);
      const id = docId(c);
      await db.delete(table).where(and(eq(table.userId, user.userId), eq(table.documentId, id)));
      return c.json({ document: await visibleFile(user, id) });
    });
  }

  app.put("/repository/channels/:name/follow", often, async (c: Context) => {
    const user = await requireUser(c);
    const channelId = await channelOwner(c.req.param("name") ?? "");
    if (channelId === user.userId) throw new ContentError(400, "This is your own channel", "OWN_CHANNEL");
    await db.insert(repoFollows).values({ userId: user.userId, channelId }).onConflictDoNothing();
    return c.json({ following: true });
  });

  app.delete("/repository/channels/:name/follow", often, async (c: Context) => {
    const user = await requireUser(c);
    const channelId = await channelOwner(c.req.param("name") ?? "");
    await db.delete(repoFollows).where(and(eq(repoFollows.userId, user.userId), eq(repoFollows.channelId, channelId)));
    return c.json({ following: false });
  });

  app.post(
    "/repository/documents/:id/report",
    rateLimit({ name: "repo-report", limit: 30, windowMs: HOUR }),
    async (c: Context) => {
      const user = await requireGoogleUser(c);
      const id = docId(c);
      const reason = line((await bodyOf(c)).reason).slice(0, MAX_REASON);
      if (!reason) throw new ContentError(400, "Say what is wrong with this file", "INVALID_REASON");
      const file = await visibleFile(user, id);
      if (file.own) throw new ContentError(400, "This is your own file", "OWN_FILE");
      await db
        .insert(repoReports)
        .values({ documentId: id, reporterId: user.userId, reporterEmail: user.email, reason })
        .onConflictDoUpdate({ target: [repoReports.documentId, repoReports.reporterId], set: { reason } });
      return c.json({ ok: true });
    }
  );

  /* ---------------- admin (gated by the /admin middleware in app.ts) ---------------- */

  const audit = (c: Context, action: string, id: string, meta: unknown) =>
    db.insert(auditLog).values({
      action,
      targetType: "repo_document",
      targetId: id,
      actor: (c.get("adminEmail") as string | undefined) ?? "admin",
      meta,
    });

  app.get("/admin/repository/reports", async (c: Context) => {
    const q = line(c.req.query("q"));
    const like = pattern(q);
    const items = await db
      .select({
        id: repoDocuments.id,
        title: repoDocuments.title,
        category: repoDocuments.category,
        author: profiles.channelName,
        reports: sql<number>`count(${repoReports.id})::int`,
      })
      .from(repoReports)
      .innerJoin(repoDocuments, eq(repoDocuments.id, repoReports.documentId))
      .innerJoin(profiles, eq(profiles.userId, repoDocuments.ownerId))
      .where(
        q
          ? or(
              ilike(repoDocuments.title, like),
              ilike(repoDocuments.category, like),
              ilike(profiles.channelName, like),
              ilike(profiles.email, like)
            )
          : undefined
      )
      .groupBy(repoDocuments.id, profiles.userId)
      .orderBy(desc(sql`count(${repoReports.id})`), desc(sql`max(${repoReports.createdAt})`))
      .limit(200);
    const blocked = await db
      .select({ userId: profiles.userId, name: profiles.channelName, email: profiles.email })
      .from(profiles)
      .where(
        and(eq(profiles.blocked, true), q ? or(ilike(profiles.channelName, like), ilike(profiles.email, like)) : undefined)
      )
      .orderBy(asc(profiles.channelName))
      .limit(200);
    return c.json({ items, blocked });
  });

  /** A reported file with its author and everyone who reported it, also when the author is blocked. */
  app.get("/admin/repository/documents/:id", async (c: Context) => {
    const id = docId(c);
    const [row] = await db
      .select({ file: repoDocuments, author: profiles })
      .from(repoDocuments)
      .innerJoin(profiles, eq(profiles.userId, repoDocuments.ownerId))
      .where(eq(repoDocuments.id, id));
    if (!row) throw notFound();
    const reporters = await db
      .select({
        name: profiles.channelName,
        email: repoReports.reporterEmail,
        reason: repoReports.reason,
        createdAt: repoReports.createdAt,
      })
      .from(repoReports)
      .leftJoin(profiles, eq(profiles.userId, repoReports.reporterId))
      .where(eq(repoReports.documentId, id))
      .orderBy(desc(repoReports.createdAt))
      .limit(500);
    return c.json({
      id,
      title: row.file.title,
      category: row.file.category,
      content: row.file.content,
      author: {
        userId: row.author.userId,
        name: row.author.channelName,
        email: row.author.email,
        blocked: row.author.blocked,
      },
      reporters: reporters.map((r) => ({ ...r, createdAt: r.createdAt.getTime() })),
    });
  });

  app.delete("/admin/repository/documents/:id", async (c: Context) => {
    const id = docId(c);
    const [gone] = await db
      .delete(repoDocuments)
      .where(eq(repoDocuments.id, id))
      .returning({ title: repoDocuments.title, ownerId: repoDocuments.ownerId });
    if (!gone) throw notFound();
    await audit(c, "repository.delete", id, gone);
    return c.json({ ok: true });
  });

  /** The file is fine: forget its reports. */
  app.delete("/admin/repository/documents/:id/reports", async (c: Context) => {
    const id = docId(c);
    await db.delete(repoReports).where(eq(repoReports.documentId, id));
    await audit(c, "repository.keep", id, null);
    return c.json({ ok: true });
  });
}
