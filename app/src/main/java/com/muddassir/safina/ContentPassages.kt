package com.muddassir.safina

/* ------------------------------------------------------------------ */
/* Document format: front matter, passages and Arabic/translation parts */
/* ------------------------------------------------------------------ */

/**
 * One separately readable part of a document: a Hadith, a numbered section, or
 * the whole page when the file has no passage headings.
 *
 * [key] is what bookmarks store. It comes from the heading's own words, never
 * from its position, so editing or inserting other passages leaves it alone.
 */
internal data class Passage(
    val key: String,
    val label: String,
    val blocks: List<DocBlock>,
    val plainText: String,
    val excerpt: String
)

/** Key of the single passage that stands for a document without passage headings. */
internal const val WHOLE_PAGE_KEY = "page"

internal enum class BlockKind { ARABIC, TEXT, REFERENCE }

internal data class DocBlock(val block: MdBlock, val kind: BlockKind)

/** Which parts of a bilingual document the reader shows. */
enum class ReadingLanguage(val label: String) { BOTH("Both"), ARABIC("Arabic"), ENGLISH("English") }

internal sealed interface DocRow {
    data class Prose(val block: DocBlock) : DocRow
    data class Item(val passage: Passage) : DocRow
}

internal data class FrontMatter(val title: String, val subtitle: String)

private val FRONT_MATTER_RE =
    Regex("^\\uFEFF?\\s*---[ \\t]*\\n(.*?)\\n---[ \\t]*(?:\\n|$)", RegexOption.DOT_MATCHES_ALL)

/** Splits optional `---` front matter from the Markdown that readers see. */
internal fun splitFrontMatter(markdown: String): Pair<FrontMatter, String> {
    val text = markdown.replace("\r\n", "\n").replace('\r', '\n')
    if (!text.trimStart('\uFEFF', ' ', '\t', '\n').startsWith("---")) return FrontMatter("", "") to text
    val match = FRONT_MATTER_RE.find(text)
    val fields = match?.groupValues?.get(1)?.lines().orEmpty().mapNotNull { line ->
        val colon = line.indexOf(':')
        if (colon <= 0) null
        else line.take(colon).trim().lowercase() to line.drop(colon + 1).trim().trim('"', '\'')
    }.toMap()
    // A leading "---" can also be a plain divider; only our own fields count.
    if (match == null || ("title" !in fields && "subtitle" !in fields)) return FrontMatter("", "") to text
    return FrontMatter(fields["title"].orEmpty(), fields["subtitle"].orEmpty()) to text.substring(match.range.last + 1)
}

private val HEADING_RE = Regex("^(#{1,6})\\s+(.*?)\\s*#*$")
private val HADITH_TITLE_RE = Regex("^Hadith\\s+(\\d+)$", RegexOption.IGNORE_CASE)
private val NUMBERED_TITLE_RE = Regex("^\\d+[.)]\\s+(\\S.*)$")
private val NOT_WORD_RE = Regex("[^\\p{L}\\p{N}]+")

private class PassageHeading(val level: Int, val label: String, val key: String)

private class DocLine(val raw: String, val level: Int, val title: String)

/**
 * Splits a document into prose and passages. A passage starts at
 * `## Hadith 12`, or at `## 3. Title` when the file has no Hadith headings
 * (there, a numbered heading is the chapter title). It ends at the next heading
 * of the same or a higher level. Keep in step with src/contentParser.ts.
 */
internal fun parseDocument(markdown: String): List<DocRow> {
    var inCode = false
    val lines = splitFrontMatter(markdown).second.split('\n').map { raw ->
        val trimmed = raw.trim()
        if (trimmed.startsWith("```")) inCode = !inCode
        val heading = if (inCode || !trimmed.startsWith("#")) null else HEADING_RE.matchEntire(trimmed)
        DocLine(raw, heading?.groupValues?.get(1)?.length ?: 0, heading?.groupValues?.get(2).orEmpty())
    }
    val hasHadith = lines.any { it.level >= 2 && HADITH_TITLE_RE.matches(it.title) }

    fun passageHeading(line: DocLine): PassageHeading? {
        if (line.level < 2) return null
        if (hasHadith) {
            val number = HADITH_TITLE_RE.matchEntire(line.title)?.groupValues?.get(1) ?: return null
            return PassageHeading(line.level, "Hadith $number", "hadith-$number")
        }
        val title = stripInlineMarkdown(line.title)
        val name = NUMBERED_TITLE_RE.matchEntire(title)?.groupValues?.get(1) ?: return null
        val slug = name.lowercase().replace(NOT_WORD_RE, "-").trim('-').take(80)
        return PassageHeading(line.level, title, "s-" + slug.ifEmpty { title.takeWhile { it.isDigit() } })
    }

    val rows = mutableListOf<DocRow>()
    val used = mutableMapOf<String, Int>()
    val body = StringBuilder()
    var open: PassageHeading? = null

    fun flush() {
        val text = body.toString()
        body.clear()
        val heading = open
        open = null
        if (text.isBlank()) return
        val blocks = tagBlocks(parseMarkdown(text))
        if (heading == null) {
            blocks.forEach { rows += DocRow.Prose(it) }
        } else {
            // Numbering may restart in each section, so later repeats get a suffix.
            val count = (used[heading.key] ?: 0) + 1
            used[heading.key] = count
            rows += DocRow.Item(passageOf(if (count == 1) heading.key else "${heading.key}-$count", heading.label, blocks))
        }
    }

    for (line in lines) {
        val heading = passageHeading(line)
        val current = open
        if (heading != null) {
            flush()
            open = heading
        } else {
            if (current != null && line.level in 1..current.level) flush()
            body.append(line.raw).append('\n')
        }
    }
    flush()
    return rows
}

/** How many passages [parseDocument] finds, without parsing their text. */
internal fun countPassages(markdown: String): Int {
    var inCode = false
    var hadith = 0
    var numbered = 0
    splitFrontMatter(markdown).second.lineSequence().forEach { raw ->
        val line = raw.trim()
        if (line.startsWith("```")) inCode = !inCode
        if (inCode || !line.startsWith("##")) return@forEach
        val title = HEADING_RE.matchEntire(line)?.groupValues?.get(2) ?: return@forEach
        if (HADITH_TITLE_RE.matches(title)) hadith++
        else if (NUMBERED_TITLE_RE.matches(stripInlineMarkdown(title))) numbered++
    }
    return if (hadith > 0) hadith else numbered
}

private fun passageOf(key: String, label: String, blocks: List<DocBlock>): Passage {
    val plain = blocks.joinToString("\n\n") { stripInlineMarkdown(blockPlainText(it.block)) }.trim()
    // A preview reads better in one language; use the translation when there is one.
    val translation = blocks.filter { it.kind == BlockKind.TEXT && it.block !is MdBlock.Heading }
        .joinToString(" ") { stripInlineMarkdown(blockPlainText(it.block)) }
    return Passage(key, label, blocks, plain, shorten(translation.ifBlank { plain }))
}

/** Every passage of a document; a document without passage headings is one passage. */
internal fun passagesOf(rows: List<DocRow>, title: String): List<Passage> {
    val items = rows.filterIsInstance<DocRow.Item>().map { it.passage }
    if (items.isNotEmpty()) return items
    val blocks = rows.filterIsInstance<DocRow.Prose>().map { it.block }
    return if (blocks.isEmpty()) emptyList() else listOf(passageOf(WHOLE_PAGE_KEY, title, blocks))
}

private val SPACES_RE = Regex("\\s+")

internal fun shorten(text: String, max: Int = 180): String {
    // Only the start is kept, so don't tidy up a whole chapter for it.
    val flat = text.take(max * 10).replace(SPACES_RE, " ").trim()
    return if (flat.length <= max) flat else flat.take(max - 1).trimEnd() + "…"
}

/** The line under a document's title: its front-matter subtitle, else how it begins. */
internal fun documentExcerpt(markdown: String): String {
    val (front, body) = splitFrontMatter(markdown)
    if (front.subtitle.isNotBlank()) return shorten(front.subtitle)
    val prose = body.lineSequence().filterNot { it.isBlank() || it.trimStart().startsWith("#") }.take(12).joinToString("\n\n")
    return shorten(markdownToPlainText(prose))
}

/* ---------------- Arabic / translation / reference ---------------- */

/**
 * Labels each block. `Arabic`, `Translation` and `Reference` headings apply to
 * what follows and are not shown themselves; anywhere else the script decides.
 */
internal fun tagBlocks(blocks: List<MdBlock>): List<DocBlock> {
    var section: BlockKind? = null
    return blocks.mapNotNull { block ->
        if (block is MdBlock.Heading) {
            section = when (stripInlineMarkdown(block.text).trim().trimEnd(':').lowercase()) {
                "arabic" -> BlockKind.ARABIC
                "translation", "english" -> BlockKind.TEXT
                "reference", "source" -> BlockKind.REFERENCE
                else -> null
            }
            if (section != null) return@mapNotNull null
        }
        DocBlock(block, section ?: if (isMostlyArabic(blockPlainText(block))) BlockKind.ARABIC else BlockKind.TEXT)
    }
}

internal fun isMostlyArabic(text: String): Boolean {
    var arabic = 0
    var other = 0
    text.forEach { c ->
        if (c.isLetter()) {
            if (Character.UnicodeScript.of(c.code) == Character.UnicodeScript.ARABIC) arabic++ else other++
        }
    }
    return arabic > 0 && arabic >= other
}

/** Most files open with their own title as a heading; the page shows the title already. */
internal fun DocRow.repeatsTitle(title: String): Boolean {
    val heading = (this as? DocRow.Prose)?.block?.block as? MdBlock.Heading ?: return false
    return heading.level == 1 && searchText(stripInlineMarkdown(heading.text)) == searchText(title)
}

private fun DocRow.docBlocks(): List<DocBlock> = when (this) {
    is DocRow.Prose -> listOf(block)
    is DocRow.Item -> passage.blocks
}

/** True when switching language would change what is shown. An Arabic heading alone doesn't count. */
internal fun hasBothLanguages(rows: List<DocRow>): Boolean {
    val blocks = rows.flatMap { it.docBlocks() }.filter { it.block !is MdBlock.Heading }
    return blocks.any { it.kind == BlockKind.ARABIC } && blocks.any { it.kind == BlockKind.TEXT }
}

internal fun DocBlock.visibleIn(language: ReadingLanguage): Boolean = when {
    block is MdBlock.Heading || kind == BlockKind.REFERENCE -> true
    language == ReadingLanguage.ARABIC -> kind == BlockKind.ARABIC
    language == ReadingLanguage.ENGLISH -> kind == BlockKind.TEXT
    else -> true
}

/* ---------------- search text ---------------- */

private val MARKS_RE = Regex("[\\p{M}\\u0640]+")
private val APOSTROPHES_RE = Regex("['’‘ʿʾ`]")

/**
 * Text as the search index stores it: no case, accents, Arabic vowel marks or
 * punctuation, and one form of each alef, ya and kaf. Queries go through it too.
 */
internal fun searchText(text: String): String =
    java.text.Normalizer.normalize(text, java.text.Normalizer.Form.NFKD)
        .replace(MARKS_RE, "")
        .replace('\u0671', '\u0627')
        .replace('\u0649', '\u064A')
        .replace('\u06CC', '\u064A')
        .replace('\u06A9', '\u0643')
        .replace(APOSTROPHES_RE, "")
        .lowercase()
        .replace(NOT_WORD_RE, " ")
        .trim()

/** Search-index query matching every word as a prefix, or null when there is nothing to look for. */
internal fun ftsQuery(text: String): String? =
    searchText(text).split(' ').filter { it.isNotEmpty() }
        .joinToString(" ") { "$it*" }
        .ifEmpty { null }
