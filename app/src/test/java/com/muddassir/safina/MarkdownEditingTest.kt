package com.muddassir.safina

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class MarkdownEditingTest {
    /** `|` marks the cursor, or both ends of the selection. */
    private fun at(text: String): TextFieldValue {
        val start = text.indexOf('|')
        val end = text.lastIndexOf('|')
        return TextFieldValue(text.replace("|", ""), if (start == end) TextRange(start) else TextRange(start, end - 1))
    }

    private fun show(value: TextFieldValue): String {
        val text = StringBuilder(value.text).insert(value.selection.max, "|")
        return (if (value.selection.collapsed) text else text.insert(value.selection.min, "|")).toString()
    }

    private fun mark(text: String, mark: String) = show(toggleMark(at(text), mark))

    @Test
    fun marksGoOnAndOff() {
        for (m in listOf(BOLD, ITALIC, STRIKE, HIGHLIGHT, MONOSPACE)) {
            assertEquals("a $m|word|$m b", mark("a |word| b", m))
            assertEquals("a |word| b", mark("a $m|word|$m b", m))
            assertEquals("a |word| b", mark("a |${m}word$m| b", m))
        }
        assertEquals("a **|word|** b", mark("a| word |b", BOLD))
        assertEquals("a |word| b", mark("a **|word**| b", BOLD))
        assertEquals("a |word| b", mark("a |**word|** b", BOLD))
        assertEquals("**|word|**", mark("wo|rd", BOLD))
    }

    @Test
    fun marksCombine() {
        assertEquals("***|word|***", mark("**|word|**", ITALIC))
        assertEquals("**|word|**", mark("***|word|***", ITALIC))
        assertEquals("*|word|*", mark("***|word|***", BOLD))
        assertEquals("**|word|**", mark("~~**|word|**~~", STRIKE))
        assertEquals("**`|word|`**", mark("**|word|**", MONOSPACE))
        assertEquals("**|a and b|**", mark("|**a** and **b**|", BOLD))
        assertEquals(listOf(BOLD, STRIKE), activeMarks(at("~~**|word|**~~")))
    }

    @Test
    fun emptyMarksGoAtTheCursor() {
        assertEquals("a **|**", mark("a |", BOLD))
        assertEquals("a |", mark("a **|**", BOLD))
        assertEquals("**|**", mark("|", BOLD))
    }

    @Test
    fun severalLinesAreMarkedOneByOne() {
        assertEquals("- **|one**\n\n- **two|**", mark("|- one\n\n- two|", BOLD))
        assertEquals("- |one\n\n- two|", mark("- **|one**\n\n- **two|**", BOLD))
        assertEquals("```\n|one\ntwo|\n```\n", mark("|one\ntwo|", MONOSPACE))
        assertEquals("|one\ntwo|\n", mark("```\n|one\ntwo|\n```\n", MONOSPACE))
    }

    @Test
    fun linesChangeStyle() {
        fun line(text: String, style: LineStyle) = show(toggleLines(at(text), style))
        assertEquals("# ti|tle", line("ti|tle", LineStyle.HEADING))
        assertEquals("### ti|tle", line("## ti|tle", LineStyle.HEADING))
        assertEquals("ti|tle", line("### ti|tle", LineStyle.HEADING))
        assertEquals("- |", line("|", LineStyle.BULLET))
        assertEquals("|1. a\n2. b|\nc", line("|- a\n- b|\nc", LineStyle.NUMBER))
        assertEquals("- [ ] m|ilk", line("m|ilk", LineStyle.CHECK))
        assertEquals("- [x] m|ilk", line("- [ ] m|ilk", LineStyle.CHECK))
        assertEquals("m|ilk", line("- [x] m|ilk", LineStyle.CHECK))
        assertEquals("a\n> b|", line("a\nb|", LineStyle.QUOTE))
    }

    @Test
    fun enterContinuesLists() {
        fun enter(text: String): String {
            val old = at(text)
            val cursor = old.selection.min
            return show(continueList(old, TextFieldValue(old.text.replaceRange(cursor, cursor, "\n"), TextRange(cursor + 1))))
        }
        assertEquals("- a\n- |", enter("- a|"))
        assertEquals("9. a\n10. |", enter("9. a|"))
        assertEquals("- [x] a\n- [ ] |", enter("- [x] a|"))
        assertEquals("- a\n|", enter("- a\n- |"))
        assertEquals("plain\n|", enter("plain|"))
        assertEquals("\n|", enter("|"))
    }

    @Test
    fun linksAskForWhatIsMissing() {
        assertEquals("[site](|https://|)", show(insertLink(at("|site|"))))
        assertEquals("[|text|](https://a.b)", show(insertLink(at("|https://a.b|"))))
    }

    @Test
    fun undoAndRedo() {
        val history = EditHistory()
        val a = at("a|")
        val b = at("ab|")
        val c = at("**|ab|**")
        history.record(a, b, 10_000)
        history.record(b, c, 10_100)
        assertEquals(b, history.undo(c))
        assertEquals(a, history.undo(b))
        assertFalse(history.canUndo)
        assertEquals(b, history.redo(a))
        assertEquals(c, history.redo(b))
    }

    @Test
    fun codeOnOneLineDoesNotSwallowTheRest() {
        val id = "0f8fad5b-d9cb-469f-a165-70867728950e"
        val text = "```a note```\n\n![Photo](diary:$id)\n\nmore"
        assertEquals(listOf(MdBlock.Code("a note"), MdBlock.Picture(id), MdBlock.Paragraph("more")), parseMarkdown(text))
        assertEquals(listOf(MdBlock.Code("x = 1")), parseMarkdown("```kotlin\nx = 1\n```"))
        assertEquals(1, countPassages("```a note```\n\n## Hadith 1\n\ntext"))
    }

    @Test
    fun plainTextHasNoMarks() {
        assertEquals("bold italic, both, mark", stripInlineMarkdown("**bold** *italic*, ***both***, ==mark=="))
        assertEquals("• ☐ milk\n• ☑ tea", markdownToPlainText("- [ ] milk\n- [x] tea"))
    }
}
