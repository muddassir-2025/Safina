package com.muddassir.safina

import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

/* Formatting for the page editor. Every function returns the new text and selection. */

internal const val BOLD = "**"
internal const val ITALIC = "*"
internal const val STRIKE = "~~"
internal const val HIGHLIGHT = "=="
internal const val MONOSPACE = "`"
private val MARKS = listOf(BOLD, ITALIC, STRIKE, HIGHLIGHT, MONOSPACE)

/** What a line starts with. Headings and checklists step through their forms. */
internal enum class LineStyle { HEADING, BULLET, NUMBER, CHECK, QUOTE }

private val LINE_PREFIX_RE = Regex("^\\s*(#{1,6}\\s+|[-*+]\\s+\\[[ xX]]\\s+|[-*+]\\s+|\\d+[.)]\\s+|>\\s?)")
private val LIST_LINE_RE = Regex("^(\\s*)(?:([-*+])\\s+(\\[[ xX]]\\s+)?|(\\d+)([.)])\\s+|(>)\\s?)(.*)$")
private const val FENCE = "```"

/** [start] to [end] is the bare text; [layers] are the marks around it, from the inside out. */
private class Marked(val start: Int, val end: Int, val layers: List<String>) {
    val outerStart get() = start - layers.sumOf { it.length }
    val outerEnd get() = end + layers.sumOf { it.length }
}

private fun marksAround(text: String, from: Int, to: Int): Marked {
    var start = from
    var end = to
    while (start < end && text[start].isWhitespace()) start++
    while (end > start && text[end - 1].isWhitespace()) end--
    // Marks selected along with the text count as around it.
    while (true) {
        val inner = text.substring(start, end)
        val mark = MARKS.firstOrNull {
            inner.length > 2 * it.length && inner.startsWith(it) && inner.endsWith(it) &&
                it !in inner.substring(it.length, inner.length - it.length)
        } ?: break
        start += mark.length
        end -= mark.length
    }
    // So does a mark selected at one end only.
    while (true) {
        val inner = text.substring(start, end)
        val last = MARKS.firstOrNull {
            inner.length > it.length && inner.endsWith(it) && it !in inner.dropLast(it.length) && text.startsWith(it, start - it.length)
        }
        val first = MARKS.firstOrNull {
            inner.length > it.length && inner.startsWith(it) && it !in inner.drop(it.length) && text.startsWith(it, end)
        }
        if (last != null) end -= last.length else if (first != null) start += first.length else break
    }
    val layers = mutableListOf<String>()
    var left = start
    var right = end
    while (true) {
        val mark = MARKS.firstOrNull { it !in layers && text.startsWith(it, left - it.length) && text.startsWith(it, right) } ?: break
        layers += mark
        left -= mark.length
        right += mark.length
    }
    return Marked(start, end, layers)
}

/** The word the cursor is in, or the cursor itself. */
private fun TextFieldValue.target(): TextRange {
    if (!selection.collapsed) return TextRange(selection.min, selection.max)
    var start = selection.min
    var end = start
    fun inWord(c: Char) = c.isLetterOrDigit() || c == '\'' || c == '’' || c.category == CharCategory.NON_SPACING_MARK
    while (start > 0 && inWord(text[start - 1])) start--
    while (end < text.length && inWord(text[end])) end++
    return if (start < selection.min && end > selection.min) TextRange(start, end) else selection
}

/** The marks on the selected text, to show which buttons are on. */
internal fun activeMarks(value: TextFieldValue): List<String> {
    val target = value.target()
    if (value.text.indexOf('\n', target.min) in 0 until target.max) return emptyList()
    return marksAround(value.text, target.min, target.max).layers
}

/** Adds [mark] around the selection or takes it off. A selection over several lines is marked line by line. */
internal fun toggleMark(value: TextFieldValue, mark: String): TextFieldValue {
    val target = value.target()
    var text = value.text
    if (target.collapsed) {
        val at = target.min
        val around = marksAround(text, at, at)
        if (mark in around.layers) return rebuild(text, around, around.layers - mark)
        return TextFieldValue(text.substring(0, at) + mark + mark + text.substring(at), TextRange(at + mark.length))
    }
    if (mark == MONOSPACE && '\n' in text.substring(target.min, target.max).trim('\n')) return toggleCodeBlock(value)

    val pieces = mutableListOf<Marked>()
    var lineStart = text.lastIndexOf('\n', target.min - 1) + 1
    while (lineStart <= target.max && lineStart <= text.length) {
        val lineEnd = text.indexOf('\n', lineStart).let { if (it < 0) text.length else it }
        val prefix = LINE_PREFIX_RE.find(text.substring(lineStart, lineEnd))?.value?.length ?: 0
        val from = maxOf(target.min, lineStart + prefix)
        val to = minOf(target.max, lineEnd)
        if (from < to && text.substring(from, to).isNotBlank()) pieces += marksAround(text, from, to)
        lineStart = lineEnd + 1
    }
    if (pieces.isEmpty()) return value
    val remove = pieces.all { mark in it.layers }
    var start = 0
    var end = 0
    // From the last line up, so earlier positions stay right.
    pieces.asReversed().forEachIndexed { index, piece ->
        val layers = when {
            remove -> piece.layers - mark
            mark in piece.layers -> piece.layers
            // Text inside code is shown as written, so code stays innermost.
            mark == MONOSPACE -> listOf(mark) + piece.layers
            else -> piece.layers + mark
        }
        val before = text.length
        // Parts that already had the mark are joined into one.
        val new = rebuild(text, piece, layers, drop = mark.takeIf { !remove && it != ITALIC })
        text = new.text
        if (index == 0) end = new.selection.max else end += text.length - before
        start = new.selection.min
    }
    return TextFieldValue(text, TextRange(start, end))
}

private fun rebuild(text: String, piece: Marked, layers: List<String>, drop: String? = null): TextFieldValue {
    val core = text.substring(piece.start, piece.end).let { if (drop == null) it else it.replace(drop, "") }
    val open = layers.asReversed().joinToString("")
    val new = text.substring(0, piece.outerStart) + open + core + layers.joinToString("") + text.substring(piece.outerEnd)
    val start = piece.outerStart + open.length
    return TextFieldValue(new, TextRange(start, start + core.length))
}

/** The whole lines the selection touches. */
private fun TextFieldValue.lines(): TextRange {
    val start = text.lastIndexOf('\n', selection.min - 1) + 1
    // A selection ending right after a line break doesn't include the next line.
    val last = if (!selection.collapsed && selection.max > start && text[selection.max - 1] == '\n') selection.max - 1 else selection.max
    return TextRange(start, text.indexOf('\n', last).let { if (it < 0) text.length else it })
}

/** Gives the selected lines a [style], replacing the one they have, or takes it off. */
internal fun toggleLines(value: TextFieldValue, style: LineStyle): TextFieldValue {
    val range = value.lines()
    val lines = value.text.substring(range.min, range.max).split('\n')
    val single = lines.size == 1
    fun prefix(line: String) = LINE_PREFIX_RE.find(line)?.value.orEmpty()
    val first = prefix(lines.firstOrNull { it.isNotBlank() } ?: lines.first()).trim()
    val next: String? = when (style) {
        LineStyle.HEADING -> when (first) { "#" -> "## "; "##" -> "### "; "###" -> null; else -> "# " }
        LineStyle.CHECK -> when {
            !first.endsWith("]") -> "- [ ] "
            first.endsWith("[ ]") -> "- [x] "
            else -> null
        }
        LineStyle.BULLET -> if (first in listOf("-", "*", "+")) null else "- "
        LineStyle.NUMBER -> if (first.firstOrNull()?.isDigit() == true) null else "1. "
        LineStyle.QUOTE -> if (first == ">") null else "> "
    }
    var number = 0
    val changed = lines.map { line ->
        if (line.isBlank() && !single) line
        else (if (style == LineStyle.NUMBER && next != null) "${++number}. " else next.orEmpty()) + line.drop(prefix(line).length)
    }
    val block = changed.joinToString("\n")
    val text = value.text.replaceRange(range.min, range.max, block)
    if (!value.selection.collapsed) return TextFieldValue(text, TextRange(range.min, range.min + block.length))
    val cursor = value.selection.min + block.length - (range.max - range.min)
    return TextFieldValue(text, TextRange(cursor.coerceIn(range.min + prefix(block).length, range.min + block.length)))
}

/** Puts the selected lines in a code block or takes them out of it. */
internal fun toggleCodeBlock(value: TextFieldValue): TextFieldValue {
    val range = value.lines()
    val before = value.text.substring(0, range.min)
    val after = value.text.substring(range.max)
    val block = value.text.substring(range.min, range.max)
    if ((before == "$FENCE\n" || before.endsWith("\n$FENCE\n")) && (after == "\n$FENCE" || after.startsWith("\n$FENCE\n"))) {
        val start = range.min - FENCE.length - 1
        return TextFieldValue(
            before.dropLast(FENCE.length + 1) + block + after.drop(FENCE.length + 1),
            TextRange(start, start + block.length)
        )
    }
    val start = range.min + FENCE.length + 1
    return TextFieldValue("$before$FENCE\n$block\n$FENCE${after.ifEmpty { "\n" }}", TextRange(start, start + block.length))
}

/** Makes the selection a link and selects the part still to be filled in. */
internal fun insertLink(value: TextFieldValue): TextFieldValue {
    val start = value.selection.min
    val picked = value.text.substring(start, value.selection.max).trim().replace('\n', ' ')
    val isAddress = picked.startsWith("http://") || picked.startsWith("https://")
    val needsLabel = isAddress || picked.isEmpty()
    val label = if (needsLabel) "text" else picked
    val address = if (isAddress) picked else "https://"
    val text = value.text.replaceRange(start, value.selection.max, "[$label]($address)")
    val labelEnd = start + 1 + label.length
    return TextFieldValue(
        text,
        if (needsLabel) TextRange(start + 1, labelEnd) else TextRange(labelEnd + 2, labelEnd + 2 + address.length)
    )
}

/** Puts [block] on lines of its own at the cursor. */
internal fun insertBlock(value: TextFieldValue, block: String): TextFieldValue {
    val before = value.text.take(value.selection.max).trimEnd('\n')
    val after = value.text.drop(value.selection.max).trimStart('\n')
    val start = if (before.isEmpty()) block else "$before\n\n$block"
    return TextFieldValue("$start\n\n$after", TextRange(start.length + 2))
}

/** After Enter in a list or quote, starts the next item; Enter on an empty item ends the list. */
internal fun continueList(old: TextFieldValue, new: TextFieldValue): TextFieldValue {
    val at = new.selection.min - 1
    if (!new.selection.collapsed || at < 0 || new.text.length != old.text.length + 1 || new.text[at] != '\n') return new
    if (!new.text.regionMatches(0, old.text, 0, at) || !new.text.regionMatches(at + 1, old.text, at, old.text.length - at)) return new
    val lineStart = new.text.lastIndexOf('\n', at - 1) + 1
    // At the very start of a line, Enter only makes room above it.
    if (lineStart >= at) return new
    val match = LIST_LINE_RE.matchEntire(new.text.substring(lineStart, at)) ?: return new
    val (indent, bullet, check, number, dot, _, rest) = match.destructured
    if (rest.isBlank()) return TextFieldValue(new.text.removeRange(lineStart, at + 1), TextRange(lineStart))
    val prefix = indent + when {
        bullet.isNotEmpty() -> "$bullet " + if (check.isNotEmpty()) "[ ] " else ""
        number.isNotEmpty() -> "${(number.toLongOrNull() ?: return new) + 1}$dot "
        else -> "> "
    }
    return TextFieldValue(new.text.replaceRange(at + 1, at + 1, prefix), TextRange(at + 1 + prefix.length))
}

/** Undo and redo. Typing is undone a word at a time, or after a pause. */
internal class EditHistory {
    private val undo = ArrayDeque<TextFieldValue>()
    private val redo = ArrayDeque<TextFieldValue>()
    private var lastEdit = 0L
    val canUndo get() = undo.isNotEmpty()
    val canRedo get() = redo.isNotEmpty()

    fun record(old: TextFieldValue, new: TextFieldValue, now: Long) {
        if (old.text == new.text) return
        val typed = kotlin.math.abs(new.text.length - old.text.length) <= 1
        val wordEnded = new.selection.collapsed && new.text.getOrNull(new.selection.min - 1)?.isWhitespace() == true
        if (undo.isEmpty() || !typed || wordEnded || redo.isNotEmpty() || now - lastEdit > 1000) {
            undo.addLast(old)
            // Every step is a whole copy, so long pages keep fewer of them.
            var kept = undo.sumOf { it.text.length }
            while (undo.size > 1 && (undo.size > 200 || kept > 2_000_000)) kept -= undo.removeFirst().text.length
        }
        redo.clear()
        lastEdit = if (typed) now else 0L
    }

    fun undo(current: TextFieldValue) = step(undo, redo, current)
    fun redo(current: TextFieldValue) = step(redo, undo, current)

    private fun step(from: ArrayDeque<TextFieldValue>, to: ArrayDeque<TextFieldValue>, current: TextFieldValue): TextFieldValue {
        val target = from.removeLastOrNull() ?: return current
        to.addLast(current)
        lastEdit = 0L
        return TextFieldValue(target.text, target.selection)
    }
}
