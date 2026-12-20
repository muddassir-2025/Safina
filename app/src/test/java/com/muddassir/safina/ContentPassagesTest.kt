package com.muddassir.safina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class ContentPassagesTest {

    private fun items(markdown: String) =
        parseDocument(markdown).filterIsInstance<DocRow.Item>().map { it.passage }

    @Test
    fun hadithHeadingsBecomePassages() {
        val found = items("# 1. Fasting\n\nIntro\n\n## Hadith 4\n\nFirst.\n\n## Hadith 5\n\nSecond.\n")
        assertEquals(listOf("hadith-4", "hadith-5"), found.map { it.key })
        assertEquals(listOf("Hadith 4", "Hadith 5"), found.map { it.label })
        assertEquals("First.", found[0].plainText)
    }

    @Test
    fun repeatedNumbersAreAllKept() {
        val found = items("## A\n\n### Hadith 1\n\nOne\n\n## B\n\n### Hadith 1\n\nTwo\n")
        assertEquals(listOf("hadith-1", "hadith-1-2"), found.map { it.key })
        assertEquals(listOf("One", "Two"), found.map { it.plainText })
    }

    @Test
    fun numberedTitleKeysSurviveReordering() {
        val before = items("## 1. Intention\n\na\n\n## 2. Wudu\n\nb\n")
        val after = items("## 1. Purity\n\nc\n\n## 2. Intention\n\na\n\n## 3. Wudu\n\nb\n")
        assertEquals(listOf("s-intention", "s-wudu"), before.map { it.key })
        assertTrue(after.map { it.key }.containsAll(before.map { it.key }))
    }

    @Test
    fun numberedChapterTitleIsNotAPassageNextToHadith() {
        assertEquals(listOf("hadith-1"), items("## 3. Prayer\n\n### Hadith 1\n\nText\n").map { it.key })
    }

    @Test
    fun passageEndsAtTheNextSection() {
        val rows = parseDocument("### Hadith 1\n\nText\n\n## Next section\n\nProse\n")
        assertEquals("Text", (rows[0] as DocRow.Item).passage.plainText)
        assertTrue(rows.drop(1).all { it is DocRow.Prose })
    }

    @Test
    fun headingsInCodeAreIgnored() {
        assertTrue(items("```\n## Hadith 1\n```\n").isEmpty())
    }

    @Test
    fun pageWithoutPassagesIsOnePassage() {
        val one = passagesOf(parseDocument("# Title\n\nJust prose."), "Title").single()
        assertEquals(WHOLE_PAGE_KEY, one.key)
        assertTrue(passagesOf(parseDocument(""), "Empty").isEmpty())
    }

    @Test
    fun frontMatterIsReadAndHidden() {
        val source = "---\r\ntitle: \"My page\"\r\nsubtitle: A short line\r\n---\r\n\r\nBody\r\n"
        val (front, body) = splitFrontMatter(source)
        assertEquals(FrontMatter("My page", "A short line"), front)
        assertEquals("Body", body.trim())
        assertEquals("A short line", documentExcerpt(source))
        assertEquals("My page", titleFromMarkdown(source, "x.md"))
    }

    @Test
    fun leadingDividerIsNotFrontMatter() {
        val source = "---\nNote: this matters\n---\nBody"
        assertEquals(source, splitFrontMatter(source).second)
    }

    @Test
    fun arabicTranslationAndReferenceAreSeparated() {
        val passage = items(
            "## Hadith 1\n\n### Arabic\n\nإِنَّمَا الأَعْمَالُ\n\n### Translation\n\nActions are by intentions.\n\n### Reference\n\nBukhari 1\n"
        ).single()
        assertEquals(
            listOf(BlockKind.ARABIC, BlockKind.TEXT, BlockKind.REFERENCE), passage.blocks.map { it.kind }
        )
        assertEquals("Actions are by intentions.", passage.excerpt)
        val rows = listOf(DocRow.Item(passage))
        assertTrue(hasBothLanguages(rows))
        assertEquals(2, passage.blocks.count { it.visibleIn(ReadingLanguage.ENGLISH) })
        assertEquals(2, passage.blocks.count { it.visibleIn(ReadingLanguage.ARABIC) })
    }

    @Test
    fun arabicIsRecognisedWithoutHeadings() {
        val rows = parseDocument("بسم الله الرحمن الرحيم\n\nIn the name of God (بسم الله).\n")
        assertEquals(
            listOf(BlockKind.ARABIC, BlockKind.TEXT), rows.map { (it as DocRow.Prose).block.kind }
        )
        assertFalse(hasBothLanguages(parseDocument("# العنوان\n\nOnly English prose.")))
    }

    @Test
    fun onlyARepeatedTitleIsHidden() {
        val first = parseDocument("# My *Page*\n\nText").first()
        assertTrue(first.repeatsTitle("My Page"))
        assertFalse(first.repeatsTitle("Other"))
    }

    @Test
    fun searchIgnoresMarksCaseAndPunctuation() {
        assertEquals("انما الاعمال", searchText("إِنَّمَا الأَعْمَالُ"))
        assertEquals("quran is recited", searchText("Qur’ān, is RECITED!"))
        assertEquals("hadith* 12*", ftsQuery(" Hadith 12 "))
        assertEquals("a* or* b*", ftsQuery("a\" OR -b*"))
        assertNull(ftsQuery(" ?! "))
    }

    @Test
    fun snippetShowsTheMatch() {
        val text = "filler ".repeat(60) + "the needle is here"
        assertTrue("needle" in snippetAround(text, "needle"))
        assertFalse(snippetAround("Short text", "text").startsWith("…"))
    }

    @Test
    fun everyBundledHadithIsFoundWithAUniqueKey() {
        val files = File("src/main/assets").walk().filter { it.extension == "md" && "hadith" in it.path.lowercase() }.toList()
        assertEquals(6, files.size)
        val perFile = files.map { items(it.readText()) }
        assertEquals(1507, perFile.sumOf { it.size })
        assertEquals(1507, files.sumOf { countPassages(it.readText()) })
        perFile.forEach { found -> assertEquals(found.size, found.map { it.key }.toSet().size) }
    }
}
