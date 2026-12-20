export type ParsedContentEntry = {
  number: number;
  markdown: string;
  plainText: string;
  excerpt: string;
  narrator: string;
  reference: string;
};

const ENTRY_HEADING = /^#{2,6}\s+Hadith\s+(\d+)\s*$/i;

export function markdownToPlainText(markdown: string): string {
  return markdown
    .replace(/\x60\x60\x60[\s\S]*?\x60\x60\x60/g, " ")
    .replace(/\x60([^\x60]*)\x60/g, "$1")
    .replace(/!\[[^\]]*\]\([^)]*\)/g, " ")
    .replace(/\[([^\]]*)\]\([^)]*\)/g, "$1")
    .replace(/^#{1,6}\s+/gm, "")
    .replace(/^\s*[-*+]\s+/gm, "")
    .replace(/^\s*\d+\.\s+/gm, "")
    .replace(/^>\s?/gm, "")
    .replace(/[*_~]/g, "")
    .replace(/\s+/g, " ")
    .trim();
}

function excerptOf(text: string, max = 180): string {
  if (text.length <= max) return text;
  return text.slice(0, max - 1).trimEnd() + "…";
}

function fieldFromBody(body: string, label: RegExp): string {
  const line = body.split(/\r?\n/).find((value) => label.test(value.trim()));
  return line
    ?.replace(label, "")
    ?.replace(/^\s*>?\s*/, "")
    .replace(/^\*+|\*+$/g, "")
    .replace(/^[-–—]\s*/, "")
    .trim() ?? "";
}

export function parseContentEntries(markdown: string): ParsedContentEntry[] {
  if (!markdown.split(/\r?\n/).some((line) => ENTRY_HEADING.test(line.trim()))) return [];
  const entries: ParsedContentEntry[] = [];
  let number: number | null = null;
  let body: string[] = [];
  const flush = () => {
    if (number === null) return;
    const markdownBody = body.join("\n").trim();
    const plainText = markdownToPlainText(markdownBody);
    entries.push({
      number,
      markdown: markdownBody,
      plainText,
      excerpt: excerptOf(plainText),
      narrator: fieldFromBody(markdownBody, /^(?:narrator|narrated by)\s*:/i),
      reference: fieldFromBody(markdownBody, /^(?:source|reference)\s*:/i),
    });
  };
  for (const line of markdown.split(/\r?\n/)) {
    const heading = ENTRY_HEADING.exec(line.trim());
    if (heading) {
      flush();
      number = Number(heading[1]);
      body = [];
    } else if (number !== null) {
      body.push(line);
    }
  }
  flush();
  return entries;
}
