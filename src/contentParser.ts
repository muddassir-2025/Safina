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
  for (const raw of markdown.split(/\r?\n/)) {
    const line = raw.trim();
    if (line.startsWith("```")) inCode = !inCode;
    else if (inCode) continue;
    else if (HADITH_HEADING.test(line)) hadith++;
    else if (NUMBERED_HEADING.test(line)) numbered++;
  }
  return hadith || numbered;
}
