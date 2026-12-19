/**
 * Imports the bundled Hadith chapter markdown files into the published
 * "hadith" collection as six document subcards in a single "Hadith" category.
 * Idempotent: rerunning updates matching document titles and preserves ids.
 *
 * Run: node --env-file=.env.local --import tsx scripts/import-hadith.ts
 */
import { randomUUID } from "node:crypto";
import { readFileSync, readdirSync } from "node:fs";
import { join, resolve } from "node:path";
import app from "../src/app";
import { signAdminToken } from "../src/auth";
import type { ContentSnapshot } from "../src/content";

const CHAPTER_TITLES: Record<string, string> = {
  "01-introduction-iman.md": "Introduction – Iman",
  "02-salat-prayers.md": "Salat – Prayers",
  "03-ilm-and-dhikr.md": "Ilm and Dhikr",
  "04-ikram-ul-muslim.md": "Ikram-ul-Muslim",
  "05-sincerity-of-intention.md": "Sincerity of Intention",
  "06-dawat-and-tabligh.md": "Dawat and Tabligh",
};

async function call(path: string, init: RequestInit = {}) {
  const res = await app.request(path, init);
  const text = await res.text();
  let json: any = null;
  try {
    json = JSON.parse(text);
  } catch {
    // non-json response
  }
  return { status: res.status, json, text };
}

function fallbackTitle(file: string): string {
  return file
    .replace(/^\d+-/, "")
    .replace(/\.md$/, "")
    .replace(/-/g, " ")
    .replace(/\b\w/g, (c) => c.toUpperCase());
}

async function main() {
  const dir = resolve(process.cwd(), "content/hadith");
  const files = readdirSync(dir)
    .filter((file) => file.endsWith(".md"))
    .sort();
  if (files.length === 0) throw new Error(`No markdown files found in ${dir}`);

  const { token } = await signAdminToken("hadith-import@local");
  const headers = {
    "content-type": "application/json",
    authorization: `Bearer ${token}`,
  };

  const workspace = await call("/admin/content/workspace", { headers });
  if (workspace.status !== 200) {
    throw new Error(`workspace failed: ${workspace.status} ${workspace.text}`);
  }

  const snapshot = workspace.json.published as ContentSnapshot;
  const baseVersion = Number(workspace.json.version);
  const hadith = snapshot.collections.find((c) => c.slug === "hadith");
  if (!hadith) throw new Error("Published hadith collection is missing");

  const legacyTitles = new Set(
    Object.values(CHAPTER_TITLES).map((title) => title.toLowerCase())
  );
  const chapterTitles = new Set(
    files.map((file) => (CHAPTER_TITLES[file] ?? fallbackTitle(file)).toLowerCase())
  );
  const existingByTitle = new Map<string, { id: string }>();
  for (const existingCategory of hadith.categories) {
    for (const doc of existingCategory.documents) {
      existingByTitle.set(doc.title.toLowerCase(), doc);
    }
  }

  let category = hadith.categories.find(
    (c) => c.title.toLowerCase() === "hadith"
  );
  if (!category) {
    category = {
      id: randomUUID(),
      title: "Hadith",
      description: "",
      sortOrder: 0,
      documents: [],
    };
  }
  const target = category;
  const extraDocs = target.documents.filter(
    (doc) => !chapterTitles.has(doc.title.toLowerCase())
  );
  target.documents = [
    ...files.map((file, index) => {
      const title = CHAPTER_TITLES[file] ?? fallbackTitle(file);
      const existing = existingByTitle.get(title.toLowerCase());
      return {
        id: existing?.id ?? randomUUID(),
        title,
        content: readFileSync(join(dir, file), "utf8"),
        sortOrder: index,
      };
    }),
    ...extraDocs.map((doc, index) => ({
      ...doc,
      sortOrder: files.length + index,
    })),
  ];
  // Replace the old one-category-per-chapter import with one "Hadith"
  // category whose documents render as subcards (like Quran surahs).
  const otherCategories = hadith.categories
    .filter((c) => c.id !== target.id && !legacyTitles.has(c.title.toLowerCase()))
    .map((c, index) => ({ ...c, sortOrder: index + 1 }));
  hadith.categories = [target, ...otherCategories];

  const publish = await call("/admin/content/publish", {
    method: "POST",
    headers,
    body: JSON.stringify({
      baseVersion,
      revision: workspace.json.draft?.revision ?? null,
      snapshot,
    }),
  });
  if (publish.status !== 200) {
    throw new Error(`publish failed: ${publish.status} ${publish.text}`);
  }

  const tree = await call("/content/collections");
  if (tree.status !== 200) {
    throw new Error(`public tree failed: ${tree.status} ${tree.text}`);
  }
  const published = (tree.json?.items ?? []).find((c: any) => c.slug === "hadith");
  console.log(`Imported ${files.length} Hadith chapters (version ${publish.json?.version})`);
  for (const collection of tree.json?.items ?? []) {
    console.log(
      `${collection.slug}: ${collection.categories?.length ?? 0} categories, ` +
        `${(collection.categories ?? []).reduce((n: number, c: any) => n + (c.documents?.length ?? 0), 0)} documents`
    );
  }
  for (const category of published?.categories ?? []) {
    console.log(`  - ${category.title} (${category.documents?.length ?? 0} doc)`);
  }
}

main().catch((err) => {
  console.error(err);
  process.exit(1);
});
