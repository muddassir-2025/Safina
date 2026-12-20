/**
 * Passage headings inside a document, at level 2-6: `## Hadith 12`, or
 * `## 3. Title` when the file has no Hadith headings (there, a numbered heading
 * is the chapter title). The app owns full parsing (ContentPassages.kt); the
 * server only counts passages for list subtitles. Keep the rules in step.
 */
const HADITH_HEADING = /^#{2,6}\s+Hadith\s+\d+\s*$/i;
const NUMBERED_HEADING = /^#{2,6}\s+\d+[.)]\s+\S.*$/;

export function countPassages(markdown: string): number {
  let inCode = false;
  let hadith = 0;
  let numbered = 0;
  for (const raw of splitFrontMatter(markdown).body.split("\n")) {
    const line = raw.trim();
    // "```this```" closes on its own line, so it doesn't start a block.
    if (/^`{3,}[^`]*$/.test(line)) inCode = !inCode;
    else if (inCode) continue;
    else if (HADITH_HEADING.test(line)) hadith++;
    else if (NUMBERED_HEADING.test(line)) numbered++;
  }
  return hadith || numbered;
}

/** Optional `---` block at the top of a file. Only `title` and `subtitle` are used. */
export function splitFrontMatter(markdown: string): { subtitle: string; body: string } {
  const text = markdown.replace(/\r\n?/g, "\n");
  const match = /^\uFEFF?\s*---[ \t]*\n([\s\S]*?)\n---[ \t]*(?:\n|$)/.exec(text);
  const field = (name: string) =>
    new RegExp(`^\\s*${name}\\s*:(.*)$`, "im").exec(match?.[1] ?? "")?.[1]?.trim().replace(/^["']|["']$/g, "");
  // A leading "---" can also be a plain divider; only our own fields count.
  if (!match || (field("title") === undefined && field("subtitle") === undefined)) return { subtitle: "", body: text };
  return { subtitle: field("subtitle") ?? "", body: text.slice(match[0].length) };
}
