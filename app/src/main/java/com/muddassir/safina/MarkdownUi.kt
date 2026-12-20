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
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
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
            if (line.trim().startsWith("```")) {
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
            trimmed.startsWith("```") -> {
                flushAll()
                inCode = true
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
    if (text.none { it in "*_~`[" }) return text
    return INLINE_SYNTAX.fold(text) { result, (pattern, replacement) -> result.replace(pattern, replacement) }
}

private val INLINE_SYNTAX = listOf(
    Regex("!?\\[([^\\]]*)\\]\\(([^)]+)\\)") to "$1",
    Regex("(\\*\\*|__)(.+?)\\1") to "$2",
    Regex("(\\*|_)(.+?)\\1") to "$2",
    Regex("~~(.+?)~~") to "$1",
    Regex("`([^`]+)`") to "$1"
)

/** Plain text version of markdown, used for clipboard copy and excerpts. */
fun markdownToPlainText(markdown: String): String = parseMarkdown(markdown).joinToString("\n\n") { block ->
    when (block) {
        is MdBlock.Heading -> stripInlineMarkdown(block.text)
        is MdBlock.Paragraph -> stripInlineMarkdown(block.text)
        is MdBlock.ListBlock -> block.items.joinToString("\n") { "• ${stripInlineMarkdown(it)}" }
        is MdBlock.Quote -> stripInlineMarkdown(block.text)
        is MdBlock.Code -> block.text
        MdBlock.Divider -> "———"
        is MdBlock.Picture -> ""
    }
}

private val INLINE_RE = Regex(
    "(\\*\\*|__)(.+?)\\1|(\\*|_)(.+?)\\3|~~(.+?)~~|`([^`]+)`|!?\\[([^\\]]*)\\]\\(([^)]+)\\)"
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

    return buildAnnotatedString {
        val base = SpanStyle(color = baseColor, fontWeight = fontWeight, fontStyle = if (italic) FontStyle.Italic else null)
        var cursor = 0
        for (m in INLINE_RE.findAll(text)) {
            if (m.range.first > cursor) {
                appendWithHighlight(this, text.substring(cursor, m.range.first), base)
            }
            val style = when {
                m.groups[2] != null -> SpanStyle(
                    color = baseColor,
                    fontWeight = FontWeight.Bold,
                    fontStyle = if (italic) FontStyle.Italic else null
                )
                m.groups[4] != null -> SpanStyle(
                    color = baseColor,
                    fontWeight = fontWeight,
                    fontStyle = FontStyle.Italic
                )
                m.groups[5] != null -> SpanStyle(
                    color = baseColor,
                    fontWeight = fontWeight,
                    fontStyle = if (italic) FontStyle.Italic else null,
                    textDecoration = TextDecoration.LineThrough
                )
                m.groups[6] != null -> SpanStyle(
                    color = baseColor,
                    fontFamily = FontFamily.Monospace,
                    background = accent.copy(alpha = 0.12f)
                )
                else -> SpanStyle(
                    color = accent,
                    fontWeight = FontWeight.Medium,
                    textDecoration = TextDecoration.Underline
                )
            }
            val isImage = m.groups[7] != null && m.groups[7]!!.value.isBlank()
            val visible = when {
                m.groups[2] != null -> m.groups[2]!!.value
                m.groups[4] != null -> m.groups[4]!!.value
                m.groups[5] != null -> m.groups[5]!!.value
                m.groups[6] != null -> m.groups[6]!!.value
                isImage -> m.groups[8]?.value?.substringAfterLast('/')?.ifBlank { "Image" } ?: "Image"
                else -> (m.groups[7]?.value ?: "").ifBlank { "Link" }
            }
            appendWithHighlight(this, visible, style)
            cursor = m.range.last + 1
        }
        if (cursor < text.length) {
            appendWithHighlight(this, text.substring(cursor), base)
        }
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
                Row(Modifier.padding(vertical = 3.dp)) {
                    Text(
                        if (block.ordered) "${index + 1}." else "•",
                        fontSize = fontSize.sp,
                        color = accent,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.width(24.dp)
                    )
                    Text(
                        styledInline(item, query, ink, accent, warm),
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
    is MdBlock.ListBlock -> block.items.joinToString(" ")
    is MdBlock.Quote -> block.text
    is MdBlock.Code -> block.text
    MdBlock.Divider, is MdBlock.Picture -> ""
}
