import { parseContentEntries } from "../src/contentParser";

const markdown = Array.from({ length: 300 }, (_, index) => `## Hadith ${index + 1}` + "\n\n" + `Narrator: Narrator ${index + 1}` + "\n\n" + `The text of hadith ${index + 1} with **rendered** markdown.` + "\n\n" + `Reference: Test Reference ${index + 1}` ).join("\n\n");
const entries = parseContentEntries(markdown);
if (entries.length !== 300) throw new Error(`Expected 300 entries, got ${entries.length}`);
if (entries[0]?.number !== 1 || entries[299]?.number !== 300) throw new Error("Entry numbering failed");
if (entries.some((entry) => entry.plainText.includes("**") || entry.plainText.includes("##"))) throw new Error("Markdown syntax was not normalized");
if (entries[299]?.narrator !== "Narrator 300" || entries[299]?.reference !== "Test Reference 300") throw new Error("Metadata parsing failed");
console.log(`Parsed ${entries.length} Hadith entries successfully`);
