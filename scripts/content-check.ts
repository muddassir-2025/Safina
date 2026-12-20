/**
 * End-to-end check of the reading-library content API against the configured
 * database, using the Hono app in-process (no server needed). It publishes to
 * that database, so point it at a test branch, never at production.
 *
 * Run: node --env-file=.env.local --import tsx scripts/content-check.ts
 *
 * It creates a temporary collection, saves a draft, tests conflict rejection,
 * publishes, reads published content, tests unauthorized access, then restores
 * the published snapshot to its original state.
 */
import app from "../src/app";
import { signAdminToken, signReviewerToken, signSafinaUserToken } from "../src/auth";
import { config } from "../src/config";

let failures = 0;
function check(name: string, condition: boolean, detail?: unknown) {
  if (condition) {
    console.log(`  ok  ${name}`);
  } else {
    failures++;
    console.log(`FAIL  ${name}`, detail ?? "");
  }
}

async function call(path: string, init: RequestInit = {}) {
  const res = await app.request(path, init);
  const text = await res.text();
  let json: any = null;
  try { json = JSON.parse(text); } catch { /* non-json */ }
  return { status: res.status, json, text };
}

const jsonHeaders = (token?: string) => ({
  "content-type": "application/json",
  ...(token ? { authorization: `Bearer ${token}` } : {}),
});

async function main() {
  const health = await call("/health");
  check("health 200", health.status === 200, health.status);

  const publicTree = await call("/content/collections");
  check("public tree 200", publicTree.status === 200, publicTree.status);
  const slugs: string[] = (publicTree.json?.items ?? []).map((c: any) => c.slug);
  check("seeds hadith + learn_islam", slugs.includes("hadith") && slugs.includes("learn_islam"), slugs);

  const anonAdmin = await call("/admin/content/workspace");
  check("admin workspace rejects anonymous with 404", anonAdmin.status === 404, anonAdmin.status);

  const badToken = await call("/admin/content/workspace", {
    headers: { authorization: "Bearer not-a-jwt" },
  });
  check("admin workspace rejects bad token with 404", badToken.status === 404, badToken.status);

  // Admin rights need a verified, allowlisted sign-in. Typing the address is not enough.
  const adminEmail = config().ADMIN_EMAIL;
  const adminStatus = async (userToken: string) => {
    const workspace = await call("/admin/content/workspace", { headers: jsonHeaders(userToken) });
    const me = await call("/auth/me", { headers: jsonHeaders(userToken) });
    return `${workspace.status}/${me.json?.isAdmin}`;
  };
  const review = await call("/auth/review", {
    method: "POST",
    headers: jsonHeaders(),
    body: JSON.stringify({ email: adminEmail.toUpperCase() }),
  });
  check("reviewer sign-in refuses the admin email", review.status === 401, review.status);
  const reviewer = await adminStatus((await signReviewerToken(adminEmail)).token);
  check("reviewer token is never admin", reviewer === "404/false", reviewer);
  const unverified = await adminStatus((await signSafinaUserToken("check-unverified", adminEmail, false)).token);
  check("unverified admin email is not admin", unverified === "404/false", unverified);
  const stranger = await adminStatus((await signSafinaUserToken("check-stranger", "someone@example.com", true)).token);
  check("verified stranger is not admin", stranger === "404/false", stranger);
  const verified = await adminStatus((await signSafinaUserToken("check-admin", adminEmail, true)).token);
  check("verified admin email is admin", verified === "200/true", verified);

  const { token } = await signAdminToken("content-check@example.com");
  const ws = await call("/admin/content/workspace", { headers: jsonHeaders(token) });
  check("admin workspace 200", ws.status === 200, ws.status);
  if (ws.status !== 200) throw new Error("cannot continue without workspace");
  const originalSnapshot = ws.json.published;
  const baseVersion: number = ws.json.version;

  const stamp = Date.now().toString(36);
  const slug = `check_${stamp}`;
  const docId = crypto.randomUUID();
  const catId = crypto.randomUUID();
  const colId = crypto.randomUUID();
  const title = `Check Doc ${stamp}`;
  // Numbering restarts per section, as in the bundled Hadith chapters.
  const content =
    `# ${title}\n\nVerification body with **bold** and a list:\n\n- one\n- two\n\n` +
    "### A\n\n##### Hadith 1\n\nfirst\n\n### B\n\n##### Hadith 1\n\nsecond\n";
  const nextSnapshot = {
    collections: [
      ...originalSnapshot.collections,
      {
        id: colId,
        slug,
        title: `Verification ${stamp}`,
        description: "Temporary verification collection",
        sortOrder: originalSnapshot.collections.length,
        isSystem: false,
        icon: "book",
        accent: "#4A7C59",
        showOnHome: true,
        showOnRead: true,
        categories: [
          {
            id: catId,
            title: "Verification Category",
            description: "",
            sortOrder: 0,
            documents: [{ id: docId, title, content, sortOrder: 0 }],
          },
        ],
      },
    ],
  };

  // Non-admin / malformed snapshot rejected.
  const invalidDraft = await call("/admin/content/draft", {
    method: "PUT",
    headers: jsonHeaders(token),
    body: JSON.stringify({ baseVersion, snapshot: { collections: [{ id: "bad" }] } }),
  });
  check("invalid snapshot rejected (400)", invalidDraft.status === 400, invalidDraft.status);

  const save = await call("/admin/content/draft", {
    method: "PUT",
    headers: jsonHeaders(token),
    body: JSON.stringify({ baseVersion, revision: null, snapshot: nextSnapshot }),
  });
  check("save draft 200", save.status === 200, save.text.slice(0, 200));
  const revision: number = save.json?.draft?.revision;

  const staleSave = await call("/admin/content/draft", {
    method: "PUT",
    headers: jsonHeaders(token),
    body: JSON.stringify({ baseVersion, revision: (revision ?? 1) + 5, snapshot: nextSnapshot }),
  });
  check("stale draft revision returns 409", staleSave.status === 409, staleSave.status);

  // Draft must not leak into the public tree before publish.
  const beforePublish = await call("/content/collections");
  const beforeSlugs: string[] = (beforePublish.json?.items ?? []).map((c: any) => c.slug);
  check("draft invisible to public before publish", !beforeSlugs.includes(slug), beforeSlugs);

  const stalePublish = await call("/admin/content/publish", {
    method: "POST",
    headers: jsonHeaders(token),
    body: JSON.stringify({ baseVersion: baseVersion + 7, revision, snapshot: nextSnapshot }),
  });
  check("stale publish baseVersion returns 409", stalePublish.status === 409, stalePublish.status);

  const publish = await call("/admin/content/publish", {
    method: "POST",
    headers: jsonHeaders(token),
    body: JSON.stringify({ baseVersion, revision, snapshot: nextSnapshot }),
  });
  check("publish 200", publish.status === 200, publish.text.slice(0, 200));

  const afterTree = await call("/content/collections");
  const afterCol = (afterTree.json?.items ?? []).find((c: any) => c.slug === slug);
  check("published collection visible publicly", !!afterCol, afterTree.text.slice(0, 200));
  check(
    "published document listed under category",
    afterCol?.categories?.[0]?.documents?.[0]?.title === title,
    afterCol
  );

  check(
    "category presentation is published",
    afterCol?.icon === "book" && afterCol?.accent === "#4A7C59" && afterCol?.showOnHome === true,
    afterCol
  );
  check("repeated passage numbers are all counted", afterCol?.categories?.[0]?.documents?.[0]?.entryCount === 2, afterCol);

  const added = await call(`/content/changes?since=${baseVersion}`);
  check("changes lists only the new document", JSON.stringify(added.json?.changed) === JSON.stringify([docId]), added.json?.changed);
  const current = await call(`/content/changes?since=${baseVersion + 1}`);
  check("changes reports unchanged when current", current.json?.unchanged === true && !current.json?.items, current.json);
  const future = await call(`/content/changes?since=${baseVersion + 999}`);
  check("changes answers in full for an unknown version", future.json?.since === 0 && !!future.json?.items, future.json?.since);

  const doc = await call(`/content/documents/${docId}`);
  check("document body retrieved", doc.status === 200 && doc.json?.document?.content === content, doc.status);
  check("document excerpt derived", doc.json?.document?.excerpt?.includes("Verification body") === true, doc.json?.document?.excerpt);

  const random = await call(`/content/random?collection=${slug}`);
  check("random document endpoint", random.status === 200 && random.json?.document?.id === docId, random.status);

  const bookmarkAnon = await call(`/content/documents/${docId}/bookmark`, { method: "POST" });
  check("bookmark requires auth (401)", bookmarkAnon.status === 401, bookmarkAnon.status);

  // Simulate concurrent publish from another admin: stale version must be rejected.
  const ws2 = await call("/admin/content/workspace", { headers: jsonHeaders(token) });
  check("workspace reflects new published version", ws2.json?.version === baseVersion + 1, ws2.json?.version);
  check("draft cleared after publish", ws2.json?.draft === null, ws2.json?.draft);

  // An older app publishes without the presentation fields; they must survive.
  const legacy = JSON.parse(JSON.stringify(ws2.json.published));
  for (const col of legacy.collections) {
    delete col.icon; delete col.accent; delete col.showOnHome; delete col.showOnRead;
  }
  const legacyPublish = await call("/admin/content/publish", {
    method: "POST",
    headers: jsonHeaders(token),
    body: JSON.stringify({ baseVersion: ws2.json.version, revision: null, snapshot: legacy }),
  });
  const kept = (legacyPublish.json?.items ?? []).find((c: any) => c.slug === slug);
  check("older app keeps presentation fields", kept?.icon === "book" && kept?.showOnHome === true, legacyPublish.text.slice(0, 200));
  const noop = await call(`/content/changes?since=${ws2.json.version}`);
  check("unedited documents are not re-sent", noop.json?.changed?.length === 0, noop.json?.changed);

  // Restore original published content (remove the verification collection).
  const restore = await call("/admin/content/publish", {
    method: "POST",
    headers: jsonHeaders(token),
    body: JSON.stringify({ baseVersion: legacyPublish.json.version, revision: null, snapshot: originalSnapshot }),
  });
  check("restore publish 200", restore.status === 200, restore.text.slice(0, 200));

  const finalTree = await call("/content/collections");
  const finalSlugs: string[] = (finalTree.json?.items ?? []).map((c: any) => c.slug);
  check("verification collection cleaned up", !finalSlugs.includes(slug), finalSlugs);
  const gone = await call(`/content/documents/${docId}`);
  check("removed document returns 404", gone.status === 404, gone.status);

  const removed = await call(`/content/changes?since=${legacyPublish.json.version}`);
  check("changes reports the deletion", removed.json?.deleted?.includes(docId) === true, removed.json?.deleted);

  // Learn Islam can be deleted and stays deleted; Hadith can't be.
  const publishAs = (version: number, collections: any[]) =>
    call("/admin/content/publish", {
      method: "POST",
      headers: jsonHeaders(token),
      body: JSON.stringify({ baseVersion: version, revision: null, snapshot: { collections } }),
    });
  const system = Object.fromEntries((finalTree.json?.items ?? []).map((c: any) => [c.slug, c.isSystem]));
  check("only hadith is protected", system.hadith === true && system.learn_islam === false, system);
  const without = [
    { id: colId, slug, title: "Other", description: "", sortOrder: 0, isSystem: true, categories: [] },
  ];
  const deleted = await publishAs(restore.json.version, without);
  check("publish without learn_islam 200", deleted.status === 200, deleted.text.slice(0, 200));
  const left = ((await call("/content/collections")).json?.items ?? []).map((c: any) => c.slug);
  check("learn_islam stays deleted, hadith stays", !left.includes("learn_islam") && left.includes("hadith"), left);
  const back = await publishAs(deleted.json.version, originalSnapshot.collections);
  const again = ((await call("/content/collections")).json?.items ?? []).map((c: any) => c.slug).sort();
  check("original categories restored", back.status === 200 && JSON.stringify(again) === JSON.stringify([...finalSlugs].sort()), again);

  if (failures > 0) {
    console.error(`\n${failures} content check(s) failed`);
    process.exit(1);
  }
  console.log("\nAll content checks passed");
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
