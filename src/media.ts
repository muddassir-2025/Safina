import type { Hono, Context } from "hono";
import { createHash } from "node:crypto";
import { and, count, countDistinct, desc, eq, max, min, sql } from "drizzle-orm";
import { db } from "./db/client.js";
import { auditLog, mediaChannels, mediaReports, mediaSettings } from "./db/schema.js";
import { ContentError } from "./content.js";
import { rateLimit } from "./rate.js";

/**
 * Global protection of the Media tab. People report videos; a channel with more
 * reports than the admin's limit, over all its videos together, disappears for
 * everyone until an admin approves (blocked for good) or rejects (allowed).
 */

const SETTINGS_ID = "global";
const DEFAULT_LIMIT = 5;
const MAX_LIMIT = 1000;
const MAX_REASON = 500;
const VIDEO_RE = /^[\w-]{11}$/;
const CHANNEL_ID_RE = /^UC[\w-]{22}$/;
const HANDLE_RE = /^@[^\s/?#@]{2,60}$/u;
const STATUSES = ["requested", "blocked", "allowed"] as const;
type Status = (typeof STATUSES)[number];

/** "@handle" (lower case) or "UC…" from a handle, an id or a channel link; null if it is neither. */
export function channelKey(raw: unknown): string | null {
  if (typeof raw !== "string") return null;
  let text = raw.trim().replace(/^https?:\/\/(www\.|m\.)?youtube\.com/i, "").replace(/^\/(channel\/)?/, "");
  text = text.split(/[/?#]/)[0] ?? "";
  try {
    text = decodeURIComponent(text);
  } catch {
    return null;
  }
  if (CHANNEL_ID_RE.test(text)) return text;
  return HANDLE_RE.test(text) ? text.toLowerCase() : null;
}

function clean(raw: unknown, length: number): string {
  return typeof raw === "string" ? raw.replace(/[\u0000-\u001f\u007f]+/g, " ").trim().slice(0, length) : "";
}

async function body(c: Context): Promise<Record<string, unknown>> {
  const value = await c.req.json().catch(() => null);
  return value && typeof value === "object" ? (value as Record<string, unknown>) : {};
}

type Owner = { key: string; name: string; title: string };

/**
 * Asks YouTube whose video this is, so that a report can't name a channel the
 * video doesn't belong to. "missing" means there is no such video; null means
 * YouTube didn't say (embedding is off, or it couldn't be reached).
 */
async function ownerOf(videoId: string): Promise<Owner | "missing" | null> {
  try {
    const target = encodeURIComponent(`https://www.youtube.com/watch?v=${videoId}`);
    const res = await fetch(`https://www.youtube.com/oembed?format=json&url=${target}`, {
      signal: AbortSignal.timeout(5000),
    });
    if (res.status === 400 || res.status === 404) return "missing";
    if (!res.ok) return null;
    const about = (await res.json()) as Record<string, unknown>;
    const key = channelKey(about.author_url);
    return key ? { key, name: clean(about.author_name, 120), title: clean(about.title, 200) } : null;
  } catch {
    return null;
  }
}

async function reportLimit(): Promise<number> {
  const rows = await db.select().from(mediaSettings).where(eq(mediaSettings.id, SETTINGS_ID)).limit(1);
  return rows[0]?.reportLimit ?? DEFAULT_LIMIT;
}

/** Every channel with its totals. `hidden` is what the app acts on. */
async function channels() {
  const limit = await reportLimit();
  const rows = await db
    .select({
      key: mediaChannels.key,
      name: mediaChannels.name,
      status: mediaChannels.status,
      reason: mediaChannels.reason,
      decidedAt: mediaChannels.decidedAt,
      reports: count(mediaReports.id),
      videos: countDistinct(mediaReports.videoId),
      people: countDistinct(mediaReports.reporter),
      lastReportedAt: max(mediaReports.createdAt),
    })
    .from(mediaChannels)
    .leftJoin(mediaReports, eq(mediaReports.channelKey, mediaChannels.key))
    .groupBy(mediaChannels.key)
    .orderBy(desc(count(mediaReports.id)), desc(max(mediaReports.createdAt)));
  const items = rows.map((r) => ({
    key: r.key,
    name: r.name,
    status: r.status as Status,
    hidden: r.status === "blocked" || (r.status === "requested" && Number(r.reports) > limit),
    reason: r.reason,
    reports: Number(r.reports),
    videos: Number(r.videos),
    people: Number(r.people),
    decidedAt: r.decidedAt?.getTime() ?? 0,
    lastReportedAt: r.lastReportedAt ? new Date(r.lastReportedAt).getTime() : 0,
  }));
  return { limit, items };
}

async function audit(action: string, targetId: string, meta?: unknown) {
  await db.insert(auditLog).values({ action, targetType: "media_channel", targetId, meta: meta ?? null });
}

async function knownChannel(c: Context): Promise<string> {
  const key = channelKey(c.req.param("key"));
  const rows = key
    ? await db.select({ key: mediaChannels.key }).from(mediaChannels).where(eq(mediaChannels.key, key)).limit(1)
    : [];
  if (!rows[0]) throw new ContentError(404, "Channel not found");
  return rows[0].key;
}

export function registerMediaRoutes(app: Hono<any>) {
  /* ---------------- everyone ---------------- */

  /** The channels the app leaves out. Says nothing about why or how many reports. */
  app.get("/media/blocked", async (c) => {
    const { items } = await channels();
    const keys = items.filter((i) => i.hidden).map((i) => i.key).sort();
    const etag = `"${createHash("sha256").update(keys.join("\n")).digest("hex").slice(0, 24)}"`;
    c.header("ETag", etag);
    if (c.req.header("if-none-match") === etag) return c.body(null, 304);
    return c.json({ channels: keys });
  });

  app.post(
    "/media/reports",
    rateLimit({ name: "media-report", limit: 40, windowMs: 60 * 60 * 1000 }),
    async (c) => {
      const input = await body(c);
      const videoId = typeof input.videoId === "string" ? input.videoId : "";
      const device = clean(input.device, 100);
      if (!VIDEO_RE.test(videoId) || device.length < 16) throw new ContentError(400, "Nothing to report");
      const owner = await ownerOf(videoId);
      if (owner === "missing") throw new ContentError(404, "This video doesn't exist");
      const key = owner?.key ?? channelKey(input.channel);
      if (!key) throw new ContentError(400, "The channel is unknown");
      const name = owner?.name || clean(input.channelName, 120);

      await db
        .insert(mediaChannels)
        .values({ key, name })
        .onConflictDoUpdate({
          target: mediaChannels.key,
          set: { name: sql`coalesce(nullif(excluded.name, ''), ${mediaChannels.name})` },
        });
      // The same person reporting a video again doesn't count twice.
      await db
        .insert(mediaReports)
        .values({
          channelKey: key,
          videoId,
          title: owner?.title || clean(input.title, 200),
          short: input.short === true,
          reporter: createHash("sha256").update(device).digest("hex"),
        })
        .onConflictDoNothing();
      return c.json({ ok: true });
    }
  );

  /* ---------------- admin (guarded by /admin/* in app.ts) ---------------- */

  app.get("/admin/media/channels", async (c) => {
    const { limit, items } = await channels();
    const status = c.req.query("status");
    const find = (c.req.query("q") ?? "").trim().toLowerCase();
    const counts = Object.fromEntries(STATUSES.map((s) => [s, items.filter((i) => i.status === s).length]));
    return c.json({
      limit,
      counts,
      items: items
        .filter((i) => !status || i.status === status)
        .filter((i) => !find || i.key.toLowerCase().includes(find) || i.name.toLowerCase().includes(find))
        .slice(0, 300),
    });
  });

  app.get("/admin/media/channels/:key/videos", async (c) => {
    const key = await knownChannel(c);
    const rows = await db
      .select({
        videoId: mediaReports.videoId,
        title: max(mediaReports.title),
        short: sql<boolean>`bool_or(${mediaReports.short})`,
        reports: count(mediaReports.id),
        lastReportedAt: max(mediaReports.createdAt),
      })
      .from(mediaReports)
      .where(eq(mediaReports.channelKey, key))
      .groupBy(mediaReports.videoId)
      .orderBy(desc(count(mediaReports.id)), desc(max(mediaReports.createdAt)))
      .limit(500);
    return c.json({
      items: rows.map((r) => ({
        videoId: r.videoId,
        title: r.title ?? "",
        short: r.short,
        reports: Number(r.reports),
        lastReportedAt: r.lastReportedAt ? new Date(r.lastReportedAt).getTime() : 0,
      })),
    });
  });

  /** Approve = blocked, reject = allowed; "requested" takes the decision back. */
  app.put("/admin/media/channels/:key", async (c) => {
    const key = await knownChannel(c);
    const input = await body(c);
    const set: Partial<typeof mediaChannels.$inferInsert> = {};
    if (input.status !== undefined) {
      if (!STATUSES.includes(input.status as Status)) throw new ContentError(400, "Unknown status");
      set.status = input.status as Status;
      set.decidedAt = input.status === "requested" ? null : new Date();
      // A reason belongs to a block.
      if (input.status !== "blocked") set.reason = "";
    }
    if (input.reason !== undefined) {
      if (set.status === undefined || set.status === "blocked") set.reason = clean(input.reason, MAX_REASON);
    }
    if (Object.keys(set).length === 0) throw new ContentError(400, "Nothing to change");
    const where =
      set.status === undefined
        ? and(eq(mediaChannels.key, key), eq(mediaChannels.status, "blocked"))
        : eq(mediaChannels.key, key);
    const changed = await db.update(mediaChannels).set(set).where(where).returning({ key: mediaChannels.key });
    if (!changed[0]) throw new ContentError(409, "Only a blocked channel has a reason");
    await audit(set.status ? `media.${set.status}` : "media.reason", key, set.reason ? { reason: set.reason } : null);
    return c.json({ ok: true });
  });

  app.put("/admin/media/settings", async (c) => {
    const limit = Number((await body(c)).limit);
    if (!Number.isInteger(limit) || limit < 1 || limit > MAX_LIMIT) {
      throw new ContentError(400, `The limit must be between 1 and ${MAX_LIMIT}`);
    }
    await db
      .insert(mediaSettings)
      .values({ id: SETTINGS_ID, reportLimit: limit })
      .onConflictDoUpdate({ target: mediaSettings.id, set: { reportLimit: limit } });
    await audit("media.limit", SETTINGS_ID, { limit });
    return c.json({ limit });
  });

  app.get("/admin/media/export", async (c) => {
    const { limit, items } = await channels();
    const reports = await db
      .select({
        channelKey: mediaReports.channelKey,
        videoId: mediaReports.videoId,
        title: max(mediaReports.title),
        reports: count(mediaReports.id),
        first: min(mediaReports.createdAt),
        last: max(mediaReports.createdAt),
      })
      .from(mediaReports)
      .groupBy(mediaReports.channelKey, mediaReports.videoId)
      .orderBy(desc(count(mediaReports.id)));
    const iso = (value: Date | number | null) => (value ? new Date(value).toISOString() : null);
    const videos = new Map<string, unknown[]>();
    for (const r of reports) {
      const list = videos.get(r.channelKey) ?? [];
      list.push({
        videoId: r.videoId,
        url: `https://www.youtube.com/watch?v=${r.videoId}`,
        title: r.title ?? "",
        reports: Number(r.reports),
        firstReportedAt: iso(r.first),
        lastReportedAt: iso(r.last),
      });
      videos.set(r.channelKey, list);
    }
    return c.json({
      exportedAt: new Date().toISOString(),
      reportLimit: limit,
      channels: items.map((i) => ({
        channel: i.key,
        url: `https://www.youtube.com/${i.key.startsWith("@") ? i.key : `channel/${i.key}`}`,
        name: i.name,
        status: i.status,
        hiddenForEveryone: i.hidden,
        reason: i.reason,
        totalReports: i.reports,
        reportedBy: i.people,
        decidedAt: iso(i.decidedAt),
        lastReportedAt: iso(i.lastReportedAt),
        videos: videos.get(i.key) ?? [],
      })),
    });
  });
}
