package com.muddassir.safina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MarkdownLogicTest {

    @Test
    fun parsesHeadingsParagraphsListsQuotesAndCode() {
        val md = """
            # Title of Document

            A paragraph with **bold** and *italic* and [a link](https://example.com).

            - first item
            - second item

            1. ordered one
            2. ordered two

            > A quoted line

            ```kotlin
            val x = 1
            ```
        """.trimIndent()
        val blocks = parseMarkdown(md)
        assertTrue(blocks.any { it is MdBlock.Heading && it.level == 1 && it.text == "Title of Document" })
        assertTrue(blocks.any { it is MdBlock.Paragraph && it.text.startsWith("A paragraph") })
        val unordered = blocks.filterIsInstance<MdBlock.ListBlock>().firstOrNull { !it.ordered }
        assertEquals(listOf("first item", "second item"), unordered?.items)
        val ordered = blocks.filterIsInstance<MdBlock.ListBlock>().firstOrNull { it.ordered }
        assertEquals(listOf("ordered one", "ordered two"), ordered?.items)
        assertTrue(blocks.any { it is MdBlock.Quote && it.text == "A quoted line" })
        assertTrue(blocks.any { it is MdBlock.Code && it.text.contains("val x = 1") })
    }

    @Test
    fun plainTextDoesNotLeakMarkdownSyntax() {
        val md = "# Heading\n\nSome **bold** and *italic* text with [label](https://example.com)."
        val plain = markdownToPlainText(md)
        assertTrue(plain.contains("Heading"))
        assertTrue(plain.contains("Some bold and italic text with label."))
        assertFalse(plain.contains("**"))
        assertFalse(plain.contains("https://example.com"))
    }

    @Test
    fun titlePrefersFirstH1ThenFilename() {
        assertEquals(
            "Forty Hadith",
            titleFromMarkdown("# Forty Hadith\n\nSome body", "forty_hadith.md")
        )
        assertEquals(
            "daily reminder",
            titleFromMarkdown("No heading here", "daily_reminder.md")
        )
        assertEquals("Untitled", titleFromMarkdown("", ".md"))
    }

    @org.junit.Test
    fun channelNamesAllowEveryLanguage() {
        listOf("Umm Yusuf", "نور القرآن", "M. Ali-Khan's", "हिन्दी", "a1", "old_name")
            .forEach { org.junit.Assert.assertTrue(it, CHANNEL_NAME_RE.matches(it)) }
        listOf("", "a", "...", "a/b", "<b>", "x".repeat(31))
            .forEach { org.junit.Assert.assertFalse(it, CHANNEL_NAME_RE.matches(it)) }
    }
}
