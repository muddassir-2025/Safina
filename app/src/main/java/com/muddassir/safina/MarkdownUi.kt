package com.muddassir.safina

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
}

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
            Regex("^#{1,6}\\s+.*$").matches(trimmed) -> {
                flushAll()
                val level = trimmed.takeWhile { it == '#' }.length
                val text = trimmed.removePrefix("#".repeat(level)).trim().trimEnd('#').trim()
                blocks.add(MdBlock.Heading(level.coerceIn(1, 6), text))
            }
            Regex("^([-*_])(\\s*\\1){2,}$").matches(trimmed) -> {
                flushAll()
                blocks.add(MdBlock.Divider)
            }
            trimmed.startsWith(">") -> {
                flushParagraph(); flushList()
                quote.add(trimmed.removePrefix(">").trimStart())
            }
            Regex("^\\s*[-*+]\\s+.*$").matches(line) -> {
                flushParagraph(); flushQuote()
                if (listItems.isNotEmpty() && listOrdered) flushList()
                listOrdered = false
                listItems.add(line.replaceFirst(Regex("^\\s*[-*+]\\s+"), ""))
            }
            Regex("^\\s*\\d+[.)]\\s+.*$").matches(line) -> {
                flushParagraph(); flushQuote()
                if (listItems.isNotEmpty() && !listOrdered) flushList()
                listOrdered = true
                listItems.add(line.replaceFirst(Regex("^\\s*\\d+[.)]\\s+"), ""))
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
fun stripInlineMarkdown(text: String): String = text
    .replace(Regex("!\\[([^\\]]*)\\]\\(([^)]+)\\)"), "$1")
    .replace(Regex("\\[([^\\]]*)\\]\\(([^)]+)\\)"), "$1")
    .replace(Regex("(\\*\\*|__)(.+?)\\1"), "$2")
    .replace(Regex("(\\*|_)(.+?)\\1"), "$2")
    .replace(Regex("~~(.+?)~~"), "$1")
    .replace(Regex("`([^`]+)`"), "$1")

/** Plain text version of markdown, used for clipboard copy and excerpts. */
fun markdownToPlainText(markdown: String): String = parseMarkdown(markdown).joinToString("\n\n") { block ->
    when (block) {
        is MdBlock.Heading -> stripInlineMarkdown(block.text)
        is MdBlock.Paragraph -> stripInlineMarkdown(block.text)
        is MdBlock.ListBlock -> block.items.joinToString("\n") { "• ${stripInlineMarkdown(it)}" }
        is MdBlock.Quote -> stripInlineMarkdown(block.text)
        is MdBlock.Code -> block.text
        MdBlock.Divider -> "———"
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
    fontSize: Float
) {
    val ink = SafinaInk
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
                    italic = block.level >= 5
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
                styledInline(block.text, query, SafinaMuted, accent, warm, italic = true),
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
                .clip(RoundedCornerShape(12.dp))
                .background(SafinaField)
                .border(1.dp, SafinaBorder, RoundedCornerShape(12.dp))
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
fun MarkdownDocumentView(
    markdown: String,
    fontSize: Float,
    query: String,
    modifier: Modifier = Modifier
) {
    val blocks = remember(markdown) { parseMarkdown(markdown) }
    Column(
        modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        blocks.forEach { block -> MarkdownBlockView(block, query, fontSize) }
        Spacer(Modifier.height(40.dp))
    }
}

/* ------------------------------------------------------------------ */
/* Reader                                                              */
/* ------------------------------------------------------------------ */

@Composable
fun MarkdownReaderScreen(
    docId: String,
    initialTitle: String,
    repo: ContentRepository,
    token: String?,
    onBack: () -> Unit,
    initialContent: String? = null,
    draftCategoryTitle: String = "",
    draftCollectionTitle: String = ""
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var doc by remember(docId, initialContent) {
        mutableStateOf(
            if (initialContent != null) ContentDocument(
                id = docId, title = initialTitle, content = initialContent, excerpt = "",
                version = 1, sortOrder = 0, categoryId = "", categoryTitle = draftCategoryTitle,
                collectionId = "", collectionSlug = "", collectionTitle = draftCollectionTitle
            ) else repo.cachedDocument(docId)
        )
    }
    var loading by remember { mutableStateOf(doc == null) }
    var error by remember { mutableStateOf<String?>(null) }
    var bookmarked by remember { mutableStateOf(repo.isBookmarked(docId)) }
    var showSearch by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showTextSettings by remember { mutableStateOf(false) }
    var fontSize by remember { mutableFloatStateOf(repo.readerFontSize) }
    var showScrollPanel by remember { mutableStateOf(false) }
    var scrollSpeed by remember { mutableFloatStateOf(repo.readerAutoScrollSpeed) }
    var scrollState by remember { mutableStateOf(AutoScrollState.STOPPED) }
    val listState = rememberLazyListState()

    fun load(force: Boolean = false) {
        scope.launch {
            loading = doc == null
            error = null
            try {
                val loaded = withContext(Dispatchers.IO) { repo.fetchDocument(docId, token, force) }
                doc = loaded
            } catch (e: Exception) {
                if (doc == null) error = e.message ?: "Couldn't load this document"
            } finally {
                loading = false
            }
        }
    }
    LaunchedEffect(docId, initialContent) {
        if (initialContent == null) load(true) else { loading = false; error = null }
    }
    BackHandler { onBack() }

    val rows = remember(doc?.content) { buildReaderRows(doc?.content ?: "") }
    val matchingRows = remember(rows, query) {
        if (query.isBlank()) emptyList()
        else rows.indices.filter { i -> readerRowPlainText(rows[i]).contains(query.trim(), ignoreCase = true) }
    }
    var matchCursor by remember { mutableIntStateOf(0) }

    // Auto-scroll loop.
    LaunchedEffect(scrollState, scrollSpeed, doc) {
        if (scrollState == AutoScrollState.SCROLLING) {
            while (true) {
                val consumed = listState.scrollBy(scrollSpeed * 1.4f * 16f / 16f)
                if (!listState.canScrollForward) {
                    scrollState = AutoScrollState.STOPPED
                    break
                }
                delay(16)
                if (consumed == 0f) break
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
    ) {
        // Toolbar contains only: back, title, search, text settings, auto-scroll.
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
            }
            Text(
                doc?.title ?: initialTitle,
                fontSize = 16.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
            )
            IconButton(onClick = { showSearch = !showSearch; if (!showSearch) query = "" }) {
                Icon(Icons.Filled.Search, contentDescription = "Search in document", tint = SafinaInk)
            }
            IconButton(onClick = { showTextSettings = !showTextSettings }) {
                Icon(Icons.Filled.TextFields, contentDescription = "Text settings", tint = SafinaInk)
            }
            IconButton(onClick = { showScrollPanel = !showScrollPanel }) {
                Icon(
                    if (scrollState == AutoScrollState.SCROLLING) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                    contentDescription = "Auto-scroll",
                    tint = if (scrollState == AutoScrollState.SCROLLING) SafinaAccent else SafinaInk
                )
            }
        }

        if (showSearch) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SafinaField)
                    .border(1.dp, SafinaBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, contentDescription = null, tint = SafinaMuted, modifier = Modifier.size(17.dp))
                Spacer(Modifier.width(8.dp))
                Box(Modifier.weight(1f).padding(vertical = 11.dp)) {
                    if (query.isEmpty()) {
                        Text("Search in document", fontSize = 13.sp, color = SafinaMuted.copy(alpha = 0.75f))
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it; matchCursor = 0 },
                        singleLine = true,
                        cursorBrush = SolidColor(SafinaAccent),
                        textStyle = TextStyle(fontSize = 13.sp, color = SafinaInk),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                if (query.isNotBlank()) {
                    Text(
                        "${if (matchingRows.isEmpty()) 0 else matchCursor + 1}/${matchingRows.size}",
                        fontSize = 11.sp,
                        color = SafinaMuted
                    )
                    TextButton(onClick = {
                        if (matchingRows.isNotEmpty()) {
                            matchCursor = (matchCursor + 1) % matchingRows.size
                            scope.launch { listState.animateScrollToItem(matchingRows[matchCursor] + 1) }
                        }
                    }) { Text("Next", fontSize = 12.sp) }
                }
            }
        }
        if (showTextSettings) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SafinaField)
                    .border(1.dp, SafinaBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Text size", fontSize = 12.sp, color = SafinaInk, modifier = Modifier.weight(1f))
                    Text("${fontSize.toInt()} sp", fontSize = 12.sp, color = SafinaAccent)
                }
                Slider(
                    value = fontSize,
                    onValueChange = { fontSize = it; repo.readerFontSize = it },
                    valueRange = 12f..30f
                )
            }
        }
        if (showScrollPanel) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(SafinaField)
                    .border(1.dp, SafinaBorder, RoundedCornerShape(14.dp))
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            ) {
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("Auto-scroll", fontSize = 12.sp, color = SafinaInk, modifier = Modifier.weight(1f))
                    if (scrollState != AutoScrollState.SCROLLING) {
                        TextButton(onClick = { scrollState = AutoScrollState.SCROLLING }) {
                            Icon(Icons.Filled.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (scrollState == AutoScrollState.PAUSED) "Resume" else "Start", fontSize = 12.sp)
                        }
                    }
                    if (scrollState == AutoScrollState.SCROLLING) {
                        TextButton(onClick = { scrollState = AutoScrollState.PAUSED }) {
                            Icon(Icons.Filled.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pause", fontSize = 12.sp)
                        }
                    }
                    if (scrollState != AutoScrollState.STOPPED) {
                        TextButton(onClick = { scrollState = AutoScrollState.STOPPED }) {
                            Icon(Icons.Filled.Stop, contentDescription = null, modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Stop", fontSize = 12.sp)
                        }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Speed", fontSize = 11.sp, color = SafinaMuted, modifier = Modifier.width(46.dp))
                    Slider(
                        value = scrollSpeed,
                        onValueChange = { scrollSpeed = it; repo.readerAutoScrollSpeed = it },
                        valueRange = 0.3f..3f,
                        modifier = Modifier.weight(1f)
                    )
                    Text("%.1fx".format(scrollSpeed), fontSize = 11.sp, color = SafinaAccent, modifier = Modifier.width(36.dp))
                }
            }
        }

        when {
            loading && doc == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading…", color = SafinaMuted, fontSize = 13.sp)
            }
            doc == null -> Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(error ?: "Couldn't load this document", color = SafinaInk, fontSize = 15.sp)
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = { load(true) }) { Text("Retry") }
            }
            else -> {
                val current = doc!!
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                            Text(
                                current.title,
                                fontSize = 26.sp,
                                lineHeight = 33.sp,
                                color = SafinaInk,
                                fontFamily = FontFamily.Serif,
                                fontWeight = FontWeight.SemiBold
                            )
                            val meta = listOfNotNull(
                                current.collectionTitle.ifBlank { null },
                                current.categoryTitle.ifBlank { null }
                            ).joinToString(" · ")
                            if (meta.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Text(meta, fontSize = 11.sp, color = SafinaMuted, letterSpacing = 0.6.sp)
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                TextButton(onClick = {
                                    scope.launch {
                                        val next = !bookmarked
                                        bookmarked = repo.setBookmarked(docId, next, token)
                                        toast(context, if (bookmarked) "Bookmarked" else "Bookmark removed")
                                    }
                                }) {
                                    Icon(
                                        if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                                        contentDescription = null,
                                        tint = if (bookmarked) SafinaAccent else SafinaInk,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        if (bookmarked) "Bookmarked" else "Bookmark",
                                        fontSize = 13.sp,
                                        color = if (bookmarked) SafinaAccent else SafinaInk
                                    )
                                }
                                TextButton(onClick = {
                                    clipboard.setText(AnnotatedString(markdownToPlainText(current.content)))
                                    toast(context, "Copied to clipboard")
                                }) {
                                    Icon(
                                        Icons.Filled.ContentCopy,
                                        contentDescription = null,
                                        tint = SafinaInk,
                                        modifier = Modifier.size(17.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Copy", fontSize = 13.sp, color = SafinaInk)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Box(Modifier.fillMaxWidth().height(1.dp).background(SafinaBorder))
                        }
                    }
                    itemsIndexed(rows) { _, row ->
                        when (row) {
                            is ReaderRow.Block -> Box(Modifier.padding(horizontal = 24.dp)) {
                                MarkdownBlockView(row.block, query, fontSize)
                            }
                            is ReaderRow.Hadith -> HadithReaderRow(
                                docId = docId,
                                row = row,
                                query = query,
                                fontSize = fontSize,
                                repo = repo
                            )
                        }
                    }
                    item { Spacer(Modifier.height(60.dp)) }
                }
            }
        }
    }
}

private sealed interface ReaderRow {
    data class Block(val block: MdBlock) : ReaderRow
    data class Hadith(
        val number: Int,
        val blocks: List<MdBlock>,
        val plainText: String
    ) : ReaderRow
}

private val HADITH_HEADING_RE = Regex("^#{2,6}\\s+Hadith\\s+(\\d+)\\s*$", RegexOption.IGNORE_CASE)
private val READER_SECTION_HEADING_RE = Regex("^#{1,5}\\s+.*$")

private fun buildReaderRows(markdown: String): List<ReaderRow> {
    if (markdown.lineSequence().none { HADITH_HEADING_RE.matches(it.trim()) }) {
        return parseMarkdown(markdown).map { ReaderRow.Block(it) }
    }
    val rows = mutableListOf<ReaderRow>()
    val prose = StringBuilder()
    var currentNumber: Int? = null
    val currentBody = StringBuilder()

    fun flushProse() {
        if (prose.isNotBlank()) {
            parseMarkdown(prose.toString()).forEach { rows.add(ReaderRow.Block(it)) }
            prose.clear()
        }
    }
    fun flushHadith() {
        val number = currentNumber ?: return
        val body = currentBody.toString().trim()
        if (body.isNotBlank()) {
            rows.add(
                ReaderRow.Hadith(
                    number = number,
                    blocks = parseMarkdown(body),
                    plainText = markdownToPlainText(body).trim()
                )
            )
        }
        currentNumber = null
        currentBody.clear()
    }

    for (raw in markdown.replace("\r\n", "\n").split('\n')) {
        val trimmed = raw.trim()
        val match = HADITH_HEADING_RE.matchEntire(trimmed)
        if (match != null) {
            if (currentNumber != null) flushHadith() else flushProse()
            currentNumber = match.groupValues[1].toIntOrNull()
            currentBody.clear()
        } else if (currentNumber != null && READER_SECTION_HEADING_RE.matches(trimmed)) {
            flushHadith()
            prose.appendLine(raw)
        } else if (currentNumber != null) {
            currentBody.appendLine(raw)
        } else {
            prose.appendLine(raw)
        }
    }
    if (currentNumber != null) flushHadith() else flushProse()
    return rows
}

private fun readerRowPlainText(row: ReaderRow): String = when (row) {
    is ReaderRow.Block -> blockPlainText(row.block)
    is ReaderRow.Hadith -> "Hadith ${row.number} ${row.plainText}"
}

internal data class HadithItem(
    val number: Int,
    val blocks: List<MdBlock>,
    val plainText: String,
    val excerpt: String
)

/** Splits a Hadith chapter document into its individual `## Hadith N` entries. */
internal fun parseHadithItems(markdown: String): List<HadithItem> =
    buildReaderRows(markdown).filterIsInstance<ReaderRow.Hadith>().map { row ->
        val flat = row.plainText.replace(Regex("\\s+"), " ").trim()
        val excerpt = if (flat.length <= 160) flat else flat.take(159).trimEnd() + "…"
        HadithItem(
            number = row.number,
            blocks = row.blocks,
            plainText = row.plainText,
            excerpt = excerpt
        )
    }

@Composable
private fun HadithReaderRow(
    docId: String,
    row: ReaderRow.Hadith,
    query: String,
    fontSize: Float,
    repo: ContentRepository
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var bookmarked by remember(docId, row.number) {
        mutableStateOf(repo.isHadithBookmarked(docId, row.number))
    }
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Text(
            "HADITH ${row.number}",
            fontSize = 11.sp,
            color = SafinaAccent,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp
        )
        Spacer(Modifier.height(4.dp))
        row.blocks.forEach { block -> MarkdownBlockView(block, query, fontSize) }
        Row(
            Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            TextButton(onClick = {
                clipboard.setText(AnnotatedString("Hadith ${row.number}\n\n${row.plainText}"))
                toast(context, "Hadith copied")
            }) {
                Icon(
                    Icons.Filled.ContentCopy,
                    contentDescription = null,
                    tint = SafinaInk,
                    modifier = Modifier.size(17.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text("Copy", fontSize = 13.sp, color = SafinaInk)
            }
            TextButton(onClick = {
                val next = !bookmarked
                repo.setHadithBookmarked(docId, row.number, next)
                bookmarked = next
                toast(context, if (next) "Hadith bookmarked" else "Bookmark removed")
            }) {
                Icon(
                    if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                    contentDescription = null,
                    tint = if (bookmarked) SafinaAccent else SafinaInk,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(6.dp))
                Text(
                    if (bookmarked) "Bookmarked" else "Bookmark",
                    fontSize = 13.sp,
                    color = if (bookmarked) SafinaAccent else SafinaInk
                )
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .padding(top = 4.dp)
                .height(1.dp)
                .background(SafinaBorder)
        )
    }
}

enum class AutoScrollState { STOPPED, SCROLLING, PAUSED }

fun blockPlainText(block: MdBlock): String = when (block) {
    is MdBlock.Heading -> block.text
    is MdBlock.Paragraph -> block.text
    is MdBlock.ListBlock -> block.items.joinToString(" ")
    is MdBlock.Quote -> block.text
    is MdBlock.Code -> block.text
    MdBlock.Divider -> ""
}

/* ------------------------------------------------------------------ */
/* Markdown editor with preview (draft changes only save on Save)      */
/* ------------------------------------------------------------------ */

@Composable
fun MarkdownEditorScreen(
    initialTitle: String,
    initialContent: String,
    onCancel: () -> Unit,
    onSave: (title: String, content: String) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(initialTitle) }
    var content by remember { mutableStateOf(initialContent) }
    var preview by remember { mutableStateOf(false) }
    var fontSize by remember { mutableFloatStateOf(17f) }
    var showSearch by remember { mutableStateOf(false) }
    var showTextSettings by remember { mutableStateOf(false) }
    var showScrollPanel by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var scrollSpeed by remember { mutableFloatStateOf(1f) }
    var scrollState by remember { mutableStateOf(AutoScrollState.STOPPED) }
    val listState = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val blocks = remember(content) { parseMarkdown(content) }

    LaunchedEffect(scrollState, scrollSpeed, preview) {
        if (preview && scrollState == AutoScrollState.SCROLLING) {
            while (true) {
                listState.scrollBy(scrollSpeed * 1.4f)
                if (!listState.canScrollForward) {
                    scrollState = AutoScrollState.STOPPED
                    break
                }
                delay(16)
            }
        }
    }
    BackHandler { onCancel() }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Cancel", tint = SafinaInk)
            }
            Text(
                if (preview) "Preview" else "Edit Markdown",
                fontSize = 15.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onCancel) {
                Text("Cancel", fontSize = 13.sp, color = SafinaMuted)
            }
            TextButton(onClick = {
                if (title.isBlank()) {
                    toast(context, "Add a title first")
                } else {
                    onSave(title.trim(), content)
                }
            }) { Text("Save", fontSize = 13.sp, color = SafinaAccent, fontWeight = FontWeight.SemiBold) }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            EditorToggle("Edit", selected = !preview) { preview = false }
            Spacer(Modifier.width(8.dp))
            EditorToggle("Preview", selected = preview) { preview = true }
            Spacer(Modifier.weight(1f))
            if (preview) {
                IconButton(onClick = { showSearch = !showSearch; if (!showSearch) query = "" }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search preview", tint = SafinaInk, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { showTextSettings = !showTextSettings }) {
                    Icon(Icons.Filled.TextFields, contentDescription = "Text settings", tint = SafinaInk, modifier = Modifier.size(19.dp))
                }
                IconButton(onClick = { showScrollPanel = !showScrollPanel }) {
                    Icon(Icons.Filled.PlayArrow, contentDescription = "Auto-scroll", tint = SafinaInk, modifier = Modifier.size(19.dp))
                }
            }
        }

        if (preview) {
            if (showSearch) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(SafinaField)
                        .border(1.dp, SafinaBorder, RoundedCornerShape(14.dp))
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Search, contentDescription = null, tint = SafinaMuted, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Box(Modifier.weight(1f).padding(vertical = 10.dp)) {
                        if (query.isEmpty()) Text("Search in preview", fontSize = 12.sp, color = SafinaMuted)
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            cursorBrush = SolidColor(SafinaAccent),
                            textStyle = TextStyle(fontSize = 13.sp, color = SafinaInk),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
            if (showTextSettings) {
                Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                    Slider(value = fontSize, onValueChange = { fontSize = it }, valueRange = 12f..30f)
                }
            }
            if (showScrollPanel) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = {
                        scrollState = if (scrollState == AutoScrollState.SCROLLING) AutoScrollState.PAUSED
                        else AutoScrollState.SCROLLING
                    }) { Text(if (scrollState == AutoScrollState.SCROLLING) "Pause" else "Start", fontSize = 12.sp) }
                    TextButton(onClick = { scrollState = AutoScrollState.STOPPED }) { Text("Stop", fontSize = 12.sp) }
                    Slider(value = scrollSpeed, onValueChange = { scrollSpeed = it }, valueRange = 0.3f..3f, modifier = Modifier.weight(1f))
                }
            }
            LazyColumn(state = listState, modifier = Modifier.fillMaxSize()) {
                itemsIndexed(blocks) { _, block ->
                    Box(Modifier.padding(horizontal = 24.dp)) {
                        MarkdownBlockView(block, query, fontSize)
                    }
                }
                item { Spacer(Modifier.height(60.dp)) }
            }
        } else {
            BasicTextField(
                value = title,
                onValueChange = { title = it },
                singleLine = true,
                cursorBrush = SolidColor(SafinaAccent),
                textStyle = TextStyle(fontSize = 17.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
            )
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(SafinaBorder))
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp, vertical = 8.dp)) {
                if (content.isEmpty()) {
                    Text("Write Markdown here…", fontSize = 14.sp, color = SafinaMuted)
                }
                BasicTextField(
                    value = content,
                    onValueChange = { content = it },
                    cursorBrush = SolidColor(SafinaAccent),
                    textStyle = TextStyle(
                        fontSize = 14.sp,
                        lineHeight = 21.sp,
                        color = SafinaInk,
                        fontFamily = FontFamily.Monospace
                    ),
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun EditorToggle(label: String, selected: Boolean, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 12.sp,
        color = if (selected) SafinaOnInk else SafinaInk,
        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
        modifier = Modifier
            .clip(RoundedCornerShape(12.dp))
            .background(if (selected) SafinaInk else SafinaField)
            .border(1.dp, if (selected) Color.Transparent else SafinaBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 7.dp)
    )
}
