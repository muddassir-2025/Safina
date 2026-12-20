package com.muddassir.safina

import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.CheckBoxOutlineBlank
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/* ------------------------------------------------------------------ */
/* Minimal Markdown parser + Compose renderer (no raw syntax shown)    */
/* ------------------------------------------------------------------ */

sealed interface MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock
    data class Paragraph(val text: String) : MdBlock
    data class ListBlock(val ordered: Boolean, val items: List<String>) : MdBlock
    data class Quote(val text: String) : MdBlock
    data class Code(val text: String) : MdBlock
    data object Divider : MdBlock

    /** A picture kept on this device, on a line of its own: `![Photo](diary:id)`. */
    data class Picture(val id: String) : MdBlock
}

private val PICTURE_RE = Regex("^!\\[[^\\]]*]\\(diary:([\\w-]{36})\\)$")

/** Finds the file of a [MdBlock.Picture]. Only the Diary has pictures. */
internal val LocalPictures = staticCompositionLocalOf<(String) -> File?> { { null } }

/** Links can be tapped in the Diary only: there, the user wrote them. */
internal val LocalOpenLinks = staticCompositionLocalOf { false }

private val WEB_ADDRESS_RE = Regex("^https?://\\S+$")

/** "```" starts a code block only when the line doesn't also close it, as "```this```" does. */
internal fun isCodeFence(trimmedLine: String): Boolean = trimmedLine.startsWith("```") && '`' !in trimmedLine.trimStart('`')

private val ONE_LINE_CODE_RE = Regex("^```+([^`]+)```+$")

private val CHECK_RE = Regex("^\\[([ xX])]\\s+")

/** A checklist item is ticked, not ticked, or (null) an ordinary item. */
private fun checkOf(item: String): Boolean? = CHECK_RE.find(item)?.let { it.groupValues[1] != " " }

private val HEADING_LINE_RE = Regex("^#{1,6}\\s+.*$")
private val DIVIDER_RE = Regex("^([-*_])(\\s*\\1){2,}$")
private val BULLET_LINE_RE = Regex("^\\s*[-*+]\\s+.*$")
private val NUMBERED_LINE_RE = Regex("^\\s*\\d+[.)]\\s+.*$")
private val BULLET_RE = Regex("^\\s*[-*+]\\s+")
private val NUMBER_RE = Regex("^\\s*\\d+[.)]\\s+")

fun parseMarkdown(markdown: String): List<MdBlock> {
    val lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split('\n')
    val blocks = mutableListOf<MdBlock>()
    val paragraph = mutableListOf<String>()
    val quote = mutableListOf<String>()
    val listItems = mutableListOf<String>()
    var listOrdered = false
    val code = mutableListOf<String>()
    var inCode = false

    fun flushParagraph() {
        if (paragraph.isNotEmpty()) {
            blocks.add(MdBlock.Paragraph(paragraph.joinToString("\n").trim()))
            paragraph.clear()
        }
    }
    fun flushQuote() {
        if (quote.isNotEmpty()) {
            blocks.add(MdBlock.Quote(quote.joinToString("\n").trim()))
            quote.clear()
        }
    }
    fun flushList() {
        if (listItems.isNotEmpty()) {
            blocks.add(MdBlock.ListBlock(listOrdered, listItems.toList()))
            listItems.clear()
        }
    }
    fun flushAll() {
        flushParagraph(); flushQuote(); flushList()
    }

    for (raw in lines) {
        val line = raw.trimEnd()
        if (inCode) {
            if (isCodeFence(line.trim())) {
                blocks.add(MdBlock.Code(code.joinToString("\n")))
                code.clear()
                inCode = false
            } else {
                code.add(raw)
            }
            continue
        }
        val trimmed = line.trim()
        when {
            isCodeFence(trimmed) -> {
                flushAll()
                inCode = true
            }
            trimmed.startsWith("```") && ONE_LINE_CODE_RE.matches(trimmed) -> {
                flushAll()
                blocks.add(MdBlock.Code(ONE_LINE_CODE_RE.matchEntire(trimmed)!!.groupValues[1].trim()))
            }
            trimmed.isEmpty() -> flushAll()
            trimmed.startsWith("![") && PICTURE_RE.matches(trimmed) -> {
                flushAll()
                blocks.add(MdBlock.Picture(PICTURE_RE.matchEntire(trimmed)!!.groupValues[1]))
            }
            trimmed.startsWith("#") && HEADING_LINE_RE.matches(trimmed) -> {
                flushAll()
                val level = trimmed.takeWhile { it == '#' }.length
                val text = trimmed.removePrefix("#".repeat(level)).trim().trimEnd('#').trim()
                blocks.add(MdBlock.Heading(level.coerceIn(1, 6), text))
            }
            DIVIDER_RE.matches(trimmed) -> {
                flushAll()
                blocks.add(MdBlock.Divider)
            }
            trimmed.startsWith(">") -> {
                flushParagraph(); flushList()
                quote.add(trimmed.removePrefix(">").trimStart())
            }
            BULLET_LINE_RE.matches(line) -> {
                flushParagraph(); flushQuote()
                if (listItems.isNotEmpty() && listOrdered) flushList()
                listOrdered = false
                listItems.add(line.replaceFirst(BULLET_RE, ""))
            }
            NUMBERED_LINE_RE.matches(line) -> {
                flushParagraph(); flushQuote()
                if (listItems.isNotEmpty() && !listOrdered) flushList()
                listOrdered = true
                listItems.add(line.replaceFirst(NUMBER_RE, ""))
            }
            else -> {
                flushQuote(); flushList()
                paragraph.add(line.trim())
            }
        }
    }
    if (inCode && code.isNotEmpty()) blocks.add(MdBlock.Code(code.joinToString("\n")))
    flushAll()
    return blocks
}

/** Removes inline Markdown syntax so copied text reads as plain prose. */
fun stripInlineMarkdown(text: String): String {
    if (text.none { it in "*_~`[=" }) return text
    return INLINE_SYNTAX.fold(text) { result, (pattern, replacement) -> result.replace(pattern, replacement) }
}

private val INLINE_SYNTAX = listOf(
    Regex("!?\\[([^\\]]*)\\]\\(([^)]+)\\)") to "$1",
    Regex("(\\*\\*|__)(.+?)\\1(?!\\*)") to "$2",
    Regex("(\\*|_)(.+?)\\1") to "$2",
    Regex("~~(.+?)~~") to "$1",
    Regex("==(\\S|\\S.*?\\S)==") to "$1",
    Regex("`+([^`]+)`+") to "$1"
)

/** Plain text version of markdown, used for clipboard copy and excerpts. */
fun markdownToPlainText(markdown: String): String = parseMarkdown(markdown).joinToString("\n\n") { block ->
    when (block) {
        is MdBlock.Heading -> stripInlineMarkdown(block.text)
        is MdBlock.Paragraph -> stripInlineMarkdown(block.text)
        is MdBlock.ListBlock -> block.items.joinToString("\n") { item ->
            val check = when (checkOf(item)) { true -> "☑ "; false -> "☐ "; null -> "" }
            "• $check${stripInlineMarkdown(item.replaceFirst(CHECK_RE, ""))}"
        }
        is MdBlock.Quote -> stripInlineMarkdown(block.text)
        is MdBlock.Code -> block.text
        MdBlock.Divider -> "———"
        is MdBlock.Picture -> ""
    }
}

private val INLINE_RE = Regex(
    "(\\*\\*|__)(.+?)\\1(?!\\*)|(\\*|_)(.+?)\\3|~~(.+?)~~|`+([^`]+)`+|!?\\[([^\\]]*)\\]\\(([^)]+)\\)|==(\\S|\\S.*?\\S)=="
)

/** Builds styled inline text with optional search-match highlighting. */
@Composable
private fun styledInline(
    text: String,
    query: String,
    baseColor: Color,
    accent: Color,
    warm: Color,
    fontWeight: FontWeight? = null,
    italic: Boolean = false
): AnnotatedString {
    val openLinks = LocalOpenLinks.current
    val highlight = query.trim().lowercase()
    fun appendWithHighlight(
        builder: androidx.compose.ui.text.AnnotatedString.Builder,
        piece: String,
        style: SpanStyle
    ) {
        if (piece.isEmpty()) return
        if (highlight.isEmpty()) {
            val start = builder.length
            builder.append(piece)
            builder.addStyle(style, start, builder.length)
            return
        }
        var from = 0
        val lower = piece.lowercase()
        while (from < piece.length) {
            val idx = lower.indexOf(highlight, from)
            if (idx < 0) {
                val rest = piece.substring(from)
                val start = builder.length
                builder.append(rest)
                builder.addStyle(style, start, builder.length)
                break
            }
            if (idx > from) {
                val before = piece.substring(from, idx)
                val start = builder.length
                builder.append(before)
                builder.addStyle(style, start, builder.length)
            }
            val match = piece.substring(idx, idx + highlight.length)
            val start = builder.length
            builder.append(match)
            builder.addStyle(style, start, builder.length)
            builder.addStyle(
                SpanStyle(background = warm.copy(alpha = 0.55f), color = Color(0xFF2A2117)),
                start,
                builder.length
            )
            from = idx + highlight.length
        }
    }

    /** Marks can be inside one another, as in `~~**both**~~`. */
    fun render(builder: AnnotatedString.Builder, part: String, style: SpanStyle) {
        var cursor = 0
        for (m in INLINE_RE.findAll(part)) {
            appendWithHighlight(builder, part.substring(cursor, m.range.first), style)
            cursor = m.range.last + 1
            val (_, bold, _, slanted, struck, code, label, address, marked) = m.destructured
            when {
                bold.isNotEmpty() -> render(builder, bold, style.merge(SpanStyle(fontWeight = FontWeight.Bold)))
                slanted.isNotEmpty() -> render(builder, slanted, style.merge(SpanStyle(fontStyle = FontStyle.Italic)))
                struck.isNotEmpty() -> render(builder, struck, style.merge(SpanStyle(textDecoration = TextDecoration.LineThrough)))
                marked.isNotEmpty() -> render(builder, marked, style.merge(SpanStyle(background = warm.copy(alpha = 0.35f))))
                code.isNotEmpty() -> appendWithHighlight(
                    builder, code,
                    style.merge(SpanStyle(fontFamily = FontFamily.Monospace, background = accent.copy(alpha = 0.12f)))
                )
                else -> {
                    val visible = when {
                        label.isNotBlank() -> label
                        m.value.startsWith("!") -> address.substringAfterLast('/').ifBlank { "Image" }
                        else -> "Link"
                    }
                    val start = builder.length
                    appendWithHighlight(
                        builder, visible,
                        style.merge(SpanStyle(color = accent, fontWeight = FontWeight.Medium, textDecoration = TextDecoration.Underline))
                    )
                    if (openLinks && WEB_ADDRESS_RE.matches(address)) {
                        builder.addLink(LinkAnnotation.Url(address), start, builder.length)
                    }
                }
            }
        }
        appendWithHighlight(builder, part.substring(cursor), style)
    }

    return buildAnnotatedString {
        render(this, text, SpanStyle(color = baseColor, fontWeight = fontWeight, fontStyle = if (italic) FontStyle.Italic else null))
    }
}

@Composable
fun MarkdownBlockView(
    block: MdBlock,
    query: String,
    fontSize: Float,
    color: Color = SafinaInk,
    /** Arabic script has no italics. */
    upright: Boolean = false
) {
    val ink = color
    val accent = SafinaAccent
    val warm = SafinaWarm
    when (block) {
        is MdBlock.Heading -> {
            val factor = when (block.level) {
                1 -> 1.55f
                2 -> 1.35f
                3 -> 1.18f
                4 -> 1.08f
                else -> 1.0f
            }
            Text(
                styledInline(
                    block.text, query, ink, accent, warm,
                    fontWeight = FontWeight.SemiBold,
                    italic = !upright && block.level >= 5
                ),
                fontSize = (fontSize * factor).sp,
                lineHeight = (fontSize * factor * 1.35f).sp,
                color = ink,
                modifier = Modifier.padding(top = if (block.level <= 2) 8.dp else 4.dp, bottom = 2.dp)
            )
        }
        is MdBlock.Paragraph -> Text(
            styledInline(block.text, query, ink, accent, warm),
            fontSize = fontSize.sp,
            lineHeight = (fontSize * 1.68f).sp,
            color = ink,
            modifier = Modifier.padding(vertical = 5.dp)
        )
        is MdBlock.ListBlock -> Column(Modifier.padding(vertical = 4.dp)) {
            block.items.forEachIndexed { index, item ->
                val done = checkOf(item)
                Row(Modifier.padding(vertical = 3.dp)) {
                    if (done != null) Icon(
                        if (done) Icons.Filled.CheckBox else Icons.Filled.CheckBoxOutlineBlank,
                        contentDescription = if (done) "Done" else "Not done",
                        tint = if (done) accent else SafinaMuted,
                        modifier = Modifier.padding(top = 3.dp, end = 8.dp).size((fontSize * 1.2f).dp)
                    ) else Text(
                        if (block.ordered) "${index + 1}." else "•",
                        fontSize = fontSize.sp,
                        color = accent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(24.dp)
                    )
                    Text(
                        styledInline(item.replaceFirst(CHECK_RE, ""), query, if (done == true) SafinaMuted else ink, accent, warm),
                        fontSize = fontSize.sp,
                        lineHeight = (fontSize * 1.62f).sp,
                        color = ink,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        is MdBlock.Quote -> Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
        ) {
            Box(
                Modifier
                    .width(3.dp)
                    .height(20.dp)
                    .padding(top = 4.dp)
                    .background(accent.copy(alpha = 0.7f), RoundedCornerShape(2.dp))
            )
            Spacer(Modifier.width(12.dp))
            Text(
                styledInline(block.text, query, SafinaMuted, accent, warm, italic = !upright),
                fontSize = (fontSize * 0.96f).sp,
                lineHeight = (fontSize * 1.6f).sp,
                color = SafinaMuted,
                modifier = Modifier.weight(1f)
            )
        }
        is MdBlock.Code -> Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 6.dp)
                .glass(RoundedCornerShape(12.dp))
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 14.dp, vertical = 12.dp)
        ) {
            Text(
                block.text,
                fontSize = (fontSize * 0.88f).sp,
                lineHeight = (fontSize * 1.45f).sp,
                color = ink,
                fontFamily = FontFamily.Monospace
            )
        }
        is MdBlock.Picture -> PictureView(block.id, fontSize)
        MdBlock.Divider -> Box(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp)
                .height(1.dp)
                .background(SafinaBorder)
        )
    }
}

@Composable
private fun PictureView(id: String, fontSize: Float) {
    val file = LocalPictures.current(id)
    // Its shape is known before it is decoded, so the page doesn't jump.
    val ratio = remember(file) {
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        file?.let { BitmapFactory.decodeFile(it.path, size) }
        if (size.outWidth > 0 && size.outHeight > 0) size.outWidth.toFloat() / size.outHeight else null
    }
    if (file == null || ratio == null) {
        Text("Picture not available", fontSize = (fontSize * 0.85f).sp, color = SafinaMuted)
        return
    }
    val image by produceState<ImageBitmap?>(null, file) {
        value = withContext(Dispatchers.IO) { BitmapFactory.decodeFile(file.path)?.asImageBitmap() }
    }
    Box(
        Modifier
            .padding(vertical = 8.dp)
            .fillMaxWidth()
            .aspectRatio(ratio)
            .clip(RoundedCornerShape(16.dp))
            .background(SafinaField)
    ) {
        image?.let {
            Image(it, contentDescription = "Picture", contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
        }
    }
}

fun blockPlainText(block: MdBlock): String = when (block) {
    is MdBlock.Heading -> block.text
    is MdBlock.Paragraph -> block.text
    is MdBlock.ListBlock -> block.items.joinToString(" ") { it.replaceFirst(CHECK_RE, "") }
    is MdBlock.Quote -> block.text
    is MdBlock.Code -> block.text
    MdBlock.Divider, is MdBlock.Picture -> ""
}
