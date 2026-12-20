import { readdirSync, readFileSync } from "node:fs";
import { countPassages, splitFrontMatter } from "../src/contentParser";

function expect(name: string, actual: number, wanted: number) {
  if (actual !== wanted) throw new Error(`${name}: expected ${wanted}, got ${actual}`);
  console.log(`  ok  ${name}`);
}

expect("hadith headings", countPassages("## Hadith 1\n\na\n\n##### hadith 2\n\nb"), 2);
expect("numbered headings", countPassages("## 1. Shahada\n\na\n\n## 2) Salah\n\nb"), 2);
expect("chapter title is not a passage", countPassages("## 1. Salat\n\n##### Hadith 1\n\na"), 1);
expect("plain article", countPassages("# Title\n\n## Section\n\n1. list item"), 0);
expect("code is ignored", countPassages("```\n## Hadith 1\n```"), 0);

expect("front matter is skipped", countPassages("---\ntitle: T\nsubtitle: S\n---\n## 1. One\n\na"), 1);
expect("front matter body", splitFrontMatter("---\nsubtitle: S\n---\nBody").body.length, 4);
expect("a divider is not front matter", splitFrontMatter("---\nNote: x\n---\nBody").body.length, 20);

// Numbering restarts per section in the bundled chapters; every one still counts.
const dir = "content/hadith";
const total = readdirSync(dir)
  .filter((file) => file.endsWith(".md"))
  .reduce((sum, file) => sum + countPassages(readFileSync(`${dir}/${file}`, "utf8")), 0);
expect("bundled hadith", total, 1507);
