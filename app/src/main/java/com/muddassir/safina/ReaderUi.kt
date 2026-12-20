package com.muddassir.safina

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.TextFields
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ------------------------------------------------------------------ */
/* Blocks and rows, shared by the reader, passage page and preview     */
/* ------------------------------------------------------------------ */

private val ArabicFont = FontFamily(Font(R.font.scheherazade_new))

@Composable
internal fun DocBlockView(item: DocBlock, query: String, fontSize: Float) {
    when (item.kind) {
        BlockKind.TEXT -> MarkdownBlockView(item.block, query, fontSize)
        BlockKind.REFERENCE -> MarkdownBlockView(item.block, query, fontSize * 0.82f, color = SafinaMuted)
        // Right-to-left layout also mirrors list bullets and the quote bar.
        BlockKind.ARABIC -> CompositionLocalProvider(
            LocalLayoutDirection provides LayoutDirection.Rtl,
            LocalTextStyle provides LocalTextStyle.current.copy(
                fontFamily = ArabicFont,
                textDirection = TextDirection.Rtl
            )
        ) { MarkdownBlockView(item.block, query, fontSize * 1.4f, upright = true) }
    }
}

/** What a passage row in the reader can do; null in the admin preview. */
internal class PassageActions(
    val isBookmarked: (Passage) -> Boolean,
    val onToggleBookmark: (Passage) -> Unit,
    val onCopy: (Passage) -> Unit
)

/** A whole document as a scrolling list. Row 0 is the title; document row n is item n + 1. */
@Composable
internal fun DocumentList(
    state: LazyListState,
    title: String,
    caption: String,
    rows: List<DocRow>,
    query: String,
    fontSize: Float,
    language: ReadingLanguage,
    actions: PassageActions?,
    header: @Composable () -> Unit = {}
) {
    LazyColumn(
        state = state,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = LocalBottomBarSpace.current + 24.dp)
    ) {
        item {
            Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp)) {
                Text(
                    title,
                    fontSize = 26.sp,
                    lineHeight = 33.sp,
                    color = SafinaInk,
                    fontFamily = FontFamily.Serif,
                    fontWeight = FontWeight.SemiBold
                )
                if (caption.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(caption, fontSize = 11.sp, color = SafinaMuted, letterSpacing = 0.6.sp)
                }
                header()
                Spacer(Modifier.height(10.dp))
                Box(Modifier.fillMaxWidth().height(1.dp).background(SafinaBorder))
            }
        }
        itemsIndexed(rows) { index, row ->
            when (row) {
                is DocRow.Prose -> if (row.block.visibleIn(language) && !(index == 0 && row.repeatsTitle(title))) {
                    Box(Modifier.fillMaxWidth().padding(horizontal = 24.dp)) { DocBlockView(row.block, query, fontSize) }
                }
                is DocRow.Item -> PassageRow(row.passage, query, fontSize, language, actions)
            }
        }
    }
}

@Composable
private fun PassageRow(
    passage: Passage,
    query: String,
    fontSize: Float,
    language: ReadingLanguage,
    actions: PassageActions?
) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 10.dp)
    ) {
        Text(
            passage.label.uppercase(),
            fontSize = 11.sp,
            lineHeight = 15.sp,
            color = SafinaAccent,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 1.2.sp
        )
        Spacer(Modifier.height(4.dp))
        passage.blocks.forEach { if (it.visibleIn(language)) DocBlockView(it, query, fontSize) }
        if (actions != null) {
            val bookmarked = actions.isBookmarked(passage)
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                ReaderAction("Copy", Icons.Filled.ContentCopy) { actions.onCopy(passage) }
                BookmarkAction(bookmarked) { actions.onToggleBookmark(passage) }
            }
        }
        Box(Modifier.fillMaxWidth().padding(top = 4.dp).height(1.dp).background(SafinaBorder))
    }
}

@Composable
private fun ReaderAction(label: String, icon: ImageVector, active: Boolean = false, onClick: () -> Unit) {
    val tint = if (active) SafinaAccent else SafinaInk
    TextButton(onClick = onClick) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(6.dp))
        Text(label, fontSize = 13.sp, color = tint)
    }
}

@Composable
private fun BookmarkAction(bookmarked: Boolean, onClick: () -> Unit) = ReaderAction(
    if (bookmarked) "Bookmarked" else "Bookmark",
    if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
    active = bookmarked,
    onClick = onClick
)

/** Equal-width pill tabs, as in the Quran screens. */
@Composable
internal fun <T> SegmentedTabs(
    options: List<T>,
    selected: T,
    label: (T) -> String,
    modifier: Modifier = Modifier,
    onSelect: (T) -> Unit
) {
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { option ->
            val active = option == selected
            Box(
                Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(50))
                    .background(if (active) SafinaAccent.copy(alpha = 0.16f) else SafinaField)
                    .border(1.dp, if (active) SafinaAccent.copy(alpha = 0.45f) else SafinaBorder, RoundedCornerShape(50))
                    .clickable { onSelect(option) }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    label(option),
                    fontSize = 12.sp,
                    color = if (active) SafinaAccent else SafinaMuted,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun ReaderPanel(content: @Composable () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(SafinaField)
            .border(1.dp, SafinaBorder, RoundedCornerShape(14.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) { content() }
}

/* ------------------------------------------------------------------ */
/* Reader tools: search, text size, jump, auto-scroll                  */
/* ------------------------------------------------------------------ */

private enum class ReaderTool { SEARCH, TEXT, JUMP, SCROLL }

/** The reader's toolbar, panels and text. The admin preview uses it too, so both look the same. */
@Composable
internal fun ReaderBody(
    title: String,
    caption: String,
    rows: List<DocRow>,
    repo: ContentRepository,
    listState: LazyListState,
    actions: PassageActions?,
    toolbarStart: @Composable () -> Unit,
    header: @Composable () -> Unit = {}
) {
    val scope = rememberCoroutineScope()
    var tool by remember { mutableStateOf<ReaderTool?>(null) }
    var query by remember { mutableStateOf("") }
    var matchCursor by remember { mutableIntStateOf(0) }
    var fontSize by remember { mutableFloatStateOf(repo.readerFontSize) }
    var language by remember { mutableStateOf(repo.readerLanguage) }
    var scrolling by remember { mutableStateOf(false) }
    var speed by remember { mutableFloatStateOf(repo.readerAutoScrollSpeed) }

    val bilingual = remember(rows) { hasBothLanguages(rows) }
    val shownLanguage = if (bilingual) language else ReadingLanguage.BOTH
    val searchable = remember(rows) {
        rows.map { row ->
            searchText(
                when (row) {
                    is DocRow.Prose -> stripInlineMarkdown(blockPlainText(row.block.block))
                    is DocRow.Item -> "${row.passage.label} ${row.passage.plainText}"
                }
            )
        }
    }
    val matches = remember(searchable, query) {
        val needle = searchText(query)
        if (needle.isEmpty()) emptyList() else searchable.indices.filter { needle in searchable[it] }
    }
    /** Rows the jump control steps through: the passages, or every row of a plain page. */
    val stops = remember(rows) {
        rows.indices.filter { rows[it] is DocRow.Item }.ifEmpty { rows.indices.toList() }
    }

    fun goToMatch(index: Int) {
        if (matches.isEmpty()) return
        matchCursor = index.mod(matches.size)
        scope.launch { listState.scrollToItem(matches[matchCursor] + 1) }
    }

    LaunchedEffect(scrolling, speed) {
        while (scrolling) {
            listState.scrollBy(speed * 1.4f)
            if (!listState.canScrollForward) scrolling = false
            delay(16)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .imePadding()
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 6.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            toolbarStart()
            Text(
                title,
                fontSize = 15.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 4.dp)
            )
            @Composable
            fun ToolButton(which: ReaderTool, icon: ImageVector, description: String) {
                IconButton(onClick = {
                    tool = if (tool == which) null else which
                    if (tool != ReaderTool.SEARCH) query = ""
                }) {
                    Icon(icon, contentDescription = description, tint = if (tool == which) SafinaAccent else SafinaInk)
                }
            }
            ToolButton(ReaderTool.SEARCH, Icons.Filled.Search, "Search in page")
            ToolButton(ReaderTool.TEXT, Icons.Filled.TextFields, "Text size")
            ToolButton(ReaderTool.JUMP, Icons.Filled.FormatListNumbered, "Jump to")
            ToolButton(
                ReaderTool.SCROLL,
                if (scrolling) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                "Auto-scroll"
            )
        }

        when (tool) {
            ReaderTool.SEARCH -> Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                SearchInput(query, "Search in page") { query = it; goToMatch(0) }
                if (query.isNotBlank()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (matches.isEmpty()) "No matches" else "${matchCursor.coerceAtMost(matches.lastIndex) + 1} of ${matches.size}",
                            fontSize = 12.sp,
                            color = SafinaMuted,
                            modifier = Modifier.weight(1f).padding(start = 6.dp)
                        )
                        TextButton(enabled = matches.isNotEmpty(), onClick = { goToMatch(matchCursor - 1) }) {
                            Text("Previous", fontSize = 12.sp)
                        }
                        TextButton(enabled = matches.isNotEmpty(), onClick = { goToMatch(matchCursor + 1) }) {
                            Text("Next", fontSize = 12.sp)
                        }
                    }
                }
            }
            ReaderTool.TEXT -> ReaderPanel {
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
            ReaderTool.JUMP -> if (stops.isNotEmpty()) ReaderPanel {
                val first = listState.firstVisibleItemIndex - 1
                val position = stops.indexOfLast { it <= first }.coerceAtLeast(0)
                val label = (rows[stops[position]] as? DocRow.Item)?.passage?.label
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        label ?: "Jump to",
                        fontSize = 12.sp,
                        color = SafinaInk,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text("${position + 1} / ${stops.size}", fontSize = 12.sp, color = SafinaAccent)
                }
                if (stops.size > 1) {
                    Slider(
                        value = position.toFloat(),
                        onValueChange = { value ->
                            scope.launch { listState.scrollToItem(stops[value.toInt().coerceIn(stops.indices)] + 1) }
                        },
                        valueRange = 0f..stops.lastIndex.toFloat()
                    )
                }
            }
            ReaderTool.SCROLL -> ReaderPanel {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { scrolling = !scrolling }) {
                        Text(if (scrolling) "Pause" else "Start", fontSize = 12.5.sp, color = SafinaAccent)
                    }
                    Slider(
                        value = speed,
                        onValueChange = { speed = it; repo.readerAutoScrollSpeed = it },
                        valueRange = 0.3f..3f,
                        modifier = Modifier.weight(1f)
                    )
                    Text("%.1fx".format(speed), fontSize = 11.sp, color = SafinaAccent, modifier = Modifier.width(36.dp))
                }
            }
            null -> Unit
        }

        if (bilingual) {
            SegmentedTabs(
                ReadingLanguage.entries,
                language,
                { it.label },
                Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            ) { language = it; repo.readerLanguage = it }
        }

        DocumentList(listState, title, caption, rows, query, fontSize, shownLanguage, actions, header)
    }
}

/* ------------------------------------------------------------------ */
/* Reading page                                                        */
/* ------------------------------------------------------------------ */

/**
 * Reads one sub-card. [draftContent] shows an unpublished draft instead of the
 * stored document; drafts have no bookmarks and leave no reading position.
 */
@OptIn(FlowPreview::class)
@Composable
internal fun ReaderScreen(
    docId: String,
    initialTitle: String,
    collectionTitle: String,
    collectionSlug: String,
    repo: ContentRepository,
    token: String?,
    startAtKey: String?,
    draftContent: String?,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var title by remember(docId) { mutableStateOf(initialTitle) }
    var rows by remember(docId) { mutableStateOf<List<DocRow>?>(null) }
    var error by remember(docId) { mutableStateOf<String?>(null) }
    var attempt by remember(docId) { mutableIntStateOf(0) }
    var docBookmarked by remember(docId) { mutableStateOf(docId in repo.localBookmarks()) }
    var passageBookmarks by remember(docId) { mutableStateOf(emptySet<String>()) }
    val listState = rememberLazyListState()
    BackHandler { onBack() }

    LaunchedEffect(docId, draftContent, attempt) {
        error = null
        try {
            val content = draftContent ?: repo.documentOrDownload(docId, token).also { title = it.title }.content
            passageBookmarks = repo.bookmarkedKeys(docId)
            rows = withContext(Dispatchers.Default) { parseDocument(content) }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (_: Exception) {
            error = "This page hasn't been downloaded yet. Connect to the internet and try again."
        }
    }

    val loaded = rows
    if (loaded == null) {
        Column(
            Modifier.fillMaxSize().statusBarsPadding().padding(6.dp)
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
            }
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(error ?: "Loading…", fontSize = 14.sp, color = SafinaMuted, textAlign = TextAlign.Center)
                if (error != null) TextButton(onClick = { attempt++ }) { Text("Try again", color = SafinaAccent) }
            }
        }
        return
    }

    if (draftContent == null) {
        LaunchedEffect(docId) {
            val start = if (startAtKey != null) {
                loaded.indexOfFirst { it is DocRow.Item && it.passage.key == startAtKey } + 1
            } else repo.readingRow(docId)
            if (start > 0) listState.scrollToItem(start)
            snapshotFlow { listState.firstVisibleItemIndex }
                .debounce(400)
                .collect { repo.saveReading(collectionSlug, docId, it) }
        }
    }

    fun copy(text: String) {
        clipboard.setText(AnnotatedString(text))
        toast(context, "Copied")
    }
    ReaderBody(
        title = title,
        caption = collectionTitle,
        rows = loaded,
        repo = repo,
        listState = listState,
        actions = if (draftContent != null) null else PassageActions(
            isBookmarked = { it.key in passageBookmarks },
            onToggleBookmark = { passage ->
                val next = passage.key !in passageBookmarks
                passageBookmarks = if (next) passageBookmarks + passage.key else passageBookmarks - passage.key
                scope.launch { repo.setPassageBookmarked(docId, passage.key, next) }
                toast(context, if (next) "Bookmarked" else "Bookmark removed")
            },
            onCopy = { copy("$title · ${it.label}\n\n${it.plainText}") }
        ),
        toolbarStart = {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
            }
        },
        header = {
            if (draftContent == null) {
                Spacer(Modifier.height(4.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    BookmarkAction(docBookmarked) {
                        docBookmarked = !docBookmarked
                        repo.setBookmarked(docId, docBookmarked)
                        scope.launch { repo.syncBookmarks(token) }
                        toast(context, if (docBookmarked) "Bookmarked" else "Bookmark removed")
                    }
                    ReaderAction("Copy page", Icons.Filled.ContentCopy) {
                        copy(title + "\n\n" + passagesOrProse(loaded))
                    }
                }
            }
        }
    )
}

private fun passagesOrProse(rows: List<DocRow>): String = rows.joinToString("\n\n") { row ->
    when (row) {
        is DocRow.Prose -> stripInlineMarkdown(blockPlainText(row.block.block))
        is DocRow.Item -> "${row.passage.label}\n${row.passage.plainText}"
    }
}

/* ------------------------------------------------------------------ */
/* Single passage                                                      */
/* ------------------------------------------------------------------ */

private class LoadedPage(val docId: String, val title: String, val passages: List<Passage>)

/** One passage on its own, laid out like Quran's single-verse page. */
@Composable
internal fun PassageScreen(
    docId: String,
    passageKey: String,
    collectionTitle: String,
    collectionSlug: String,
    repo: ContentRepository,
    token: String?,
    onBack: () -> Unit,
    onOpen: (docId: String, key: String) -> Unit,
    onReadInPage: (docTitle: String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    // What is on screen. It stays there until the next passage's document has been read.
    var page by remember { mutableStateOf<LoadedPage?>(null) }
    var shownKey by remember { mutableStateOf(passageKey) }
    var failed by remember { mutableStateOf(false) }
    var bookmarks by remember { mutableStateOf(emptySet<String>()) }
    var language by remember { mutableStateOf(repo.readerLanguage) }
    BackHandler { onBack() }

    LaunchedEffect(docId, passageKey) {
        if (page?.docId != docId) {
            try {
                val doc = repo.documentOrDownload(docId, token)
                val parsed = withContext(Dispatchers.Default) { passagesOf(parseDocument(doc.content), doc.title) }
                bookmarks = repo.bookmarkedKeys(docId)
                page = LoadedPage(docId, doc.title, parsed)
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (_: Exception) {
                failed = true
                page = null
            }
        }
        shownKey = passageKey
    }
    val title = page?.title.orEmpty()
    val passages = page?.passages
    val position = passages?.indexOfFirst { it.key == shownKey } ?: -1
    val passage = passages?.getOrNull(position)
    val bookmarked = shownKey in bookmarks

    fun toggleBookmark() {
        bookmarks = if (bookmarked) bookmarks - shownKey else bookmarks + shownKey
        scope.launch { repo.setPassageBookmarked(page?.docId ?: docId, shownKey, !bookmarked) }
        toast(context, if (bookmarked) "Bookmark removed" else "Bookmarked")
    }

    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = LocalBottomBarSpace.current)
            .clip(RoundedCornerShape(28.dp))
            .background(SafinaSurface)
            .border(1.dp, SafinaBorder, RoundedCornerShape(28.dp))
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                collectionTitle,
                fontFamily = FontFamily.Serif,
                fontSize = 25.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (passage != null) {
                IconButton(onClick = { onReadInPage(title) }) {
                    Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = "Read in page", tint = SafinaMuted)
                }
                IconButton(onClick = { toggleBookmark() }) {
                    Icon(
                        if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
                        tint = if (bookmarked) SafinaAccent else SafinaMuted
                    )
                }
            }
            Box(
                Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(SafinaField)
                    .border(1.dp, SafinaBorder, CircleShape)
                    .clickable(onClick = onBack),
                contentAlignment = Alignment.Center
            ) { Icon(Icons.Filled.Close, contentDescription = "Close", tint = SafinaInk) }
        }

        if (passage == null) {
            Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                Text(
                    if (failed || passages != null) "This passage is no longer available." else "Loading…",
                    fontSize = 14.sp,
                    color = SafinaMuted,
                    textAlign = TextAlign.Center
                )
            }
            return@Column
        }

        val bilingual = remember(passage) { hasBothLanguages(listOf(DocRow.Item(passage))) }
        val shownLanguage = if (bilingual) language else ReadingLanguage.BOTH
        val scroll = remember(page, shownKey) { androidx.compose.foundation.ScrollState(0) }
        Column(
            Modifier
                .weight(1f)
                .verticalScroll(scroll)
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(18.dp))
            Text(
                title,
                fontSize = 24.sp,
                lineHeight = 30.sp,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                color = SafinaInk,
                textAlign = TextAlign.Center
            )
            if (passage.key != WHOLE_PAGE_KEY) {
                Spacer(Modifier.height(4.dp))
                Text(
                    "${passage.label}  ·  ${position + 1} of ${passages.size}",
                    fontSize = 12.sp,
                    color = SafinaAccent,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.8.sp,
                    textAlign = TextAlign.Center
                )
            }
            Spacer(Modifier.height(18.dp))
            if (bilingual) {
                SegmentedTabs(ReadingLanguage.entries, language, { it.label }) { language = it; repo.readerLanguage = it }
                Spacer(Modifier.height(14.dp))
            }
            Box(Modifier.fillMaxWidth().height(1.dp).background(SafinaBorder))
            Spacer(Modifier.height(14.dp))
            Column(Modifier.fillMaxWidth()) {
                passage.blocks.forEach {
                    if (it.visibleIn(shownLanguage)) DocBlockView(it, "", repo.readerFontSize)
                }
            }
            Spacer(Modifier.height(18.dp))
        }
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 14.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val previous = passages.getOrNull(position - 1)
                val next = passages.getOrNull(position + 1)
                TextButton(enabled = previous != null, onClick = { previous?.let { onOpen(docId, it.key) } }) {
                    Text("Previous", color = if (previous != null) SafinaAccent else SafinaMuted)
                }
                TextButton(enabled = next != null, onClick = { next?.let { onOpen(docId, it.key) } }) {
                    Text("Next", color = if (next != null) SafinaAccent else SafinaMuted)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                PillButton("New $collectionTitle", Icons.Filled.Shuffle, active = true, modifier = Modifier.weight(1f)) {
                    scope.launch {
                        repo.randomPassage(collectionSlug, docId, passageKey)?.let { onOpen(it.docId, it.key) }
                    }
                }
                PillButton("Copy", Icons.Filled.ContentCopy, active = false, modifier = Modifier.weight(1f)) {
                    clipboard.setText(AnnotatedString("$title · ${passage.label}\n\n${passage.plainText}"))
                    toast(context, "Copied")
                }
            }
        }
    }
}

@Composable
private fun PillButton(
    label: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tint = if (active) SafinaAccent else SafinaInk
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(SafinaField)
            .border(1.dp, if (active) SafinaAccent.copy(alpha = 0.5f) else SafinaBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        Text(
            label,
            fontSize = 13.sp,
            color = tint,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
