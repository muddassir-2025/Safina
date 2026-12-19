/**
 * Imports the bundled Hadith chapter markdown files into the published
 * "hadith" collection. Each chapter becomes a category containing its document.
 * Idempotent: rerunning updates matching category/document titles.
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

  for (const file of files) {
    const title = CHAPTER_TITLES[file] ?? fallbackTitle(file);
    const content = readFileSync(join(dir, file), "utf8");

    let category = hadith.categories.find(
      (c) => c.title.toLowerCase() === title.toLowerCase()
    );
    if (!category) {
      category = {
        id: randomUUID(),
        title,
        description: "",
        sortOrder: hadith.categories.length,
        documents: [],
      };
      hadith.categories.push(category);
    }

    const existingDoc = category.documents.find(
      (d) => d.title.toLowerCase() === title.toLowerCase()
    );
    if (existingDoc) {
      existingDoc.content = content;
      existingDoc.sortOrder = 0;
    } else {
      category.documents.push({
        id: randomUUID(),
        title,
        content,
        sortOrder: category.documents.length,
      });
    }
  }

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
