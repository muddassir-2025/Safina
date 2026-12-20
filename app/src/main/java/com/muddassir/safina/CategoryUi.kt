package com.muddassir.safina

import androidx.activity.compose.BackHandler
import androidx.compose.ui.unit.Dp
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/* ------------------------------------------------------------------ */
/* One category: its sub-cards, bookmarks and search                   */
/* ------------------------------------------------------------------ */

internal enum class CategoryTab(val label: String) { LIST("List"), BOOKMARKS("Bookmarks"), SEARCH("Search") }

/** Admin actions on a category's sub-cards; null for readers. */
internal class SubCardActions(
    val onUpload: () -> Unit,
    val onWrite: () -> Unit,
    val onEdit: (DisplayDoc) -> Unit,
    val onReplace: (DisplayDoc) -> Unit,
    val onMove: (DisplayDoc, Int) -> Unit,
    val onMoveTo: (DisplayDoc) -> Unit,
    val onDelete: (DisplayDoc) -> Unit
)

@Composable
internal fun CategoryScreen(
    collection: DisplayCollection,
    repo: ContentRepository,
    token: String?,
    admin: AdminContentState?,
    actions: SubCardActions?,
    home: HomeChoices,
    onBack: () -> Unit,
    onOpenDocument: (DisplayDoc) -> Unit,
    onOpenPassage: (StoredPassage) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by rememberSaveable(collection.id) { mutableStateOf(CategoryTab.LIST) }
    var query by rememberSaveable(collection.id) { mutableStateOf("") }
    var docBookmarks by remember { mutableStateOf(repo.localBookmarks()) }
    var passageBookmarks by remember { mutableStateOf<List<StoredPassage>?>(null) }
    var results by remember { mutableStateOf<SearchResults?>(null) }
    BackHandler { onBack() }

    val needle = query.trim()
    val documents = collection.documents
    fun List<DisplayDoc>.filtered() =
        if (needle.isEmpty()) this
        else filter { it.title.contains(needle, ignoreCase = true) || it.excerpt.contains(needle, ignoreCase = true) }

    LaunchedEffect(collection.slug, documents, tab) {
        if (tab == CategoryTab.BOOKMARKS) passageBookmarks = repo.bookmarkedPassages(collection.slug)
    }
    LaunchedEffect(collection.slug, documents, tab, needle) {
        if (tab != CategoryTab.SEARCH || needle.isEmpty()) {
            results = null
        } else {
            delay(150) // Wait for a pause in typing.
            results = repo.search(collection.slug, needle)
        }
    }

    fun toggle(doc: DisplayDoc) {
        repo.setBookmarked(doc.id, doc.id !in docBookmarks)
        docBookmarks = repo.localBookmarks()
        scope.launch { repo.syncBookmarks(token) }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(collection.title, onBack)
        SegmentedTabs(
            CategoryTab.entries, tab, { it.label },
            Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
        ) { tab = it; query = "" }
        if (admin != null) AdminDraftBar(admin)
        if (actions != null && tab == CategoryTab.LIST) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminActionButton("Upload .md files", actions.onUpload, Modifier.weight(1f))
                AdminActionButton("Write a page", actions.onWrite, Modifier.weight(1f))
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            SearchInput(
                query,
                when (tab) {
                    CategoryTab.LIST -> "Filter ${collection.title}"
                    CategoryTab.BOOKMARKS -> "Filter bookmarks"
                    CategoryTab.SEARCH -> "Search all of ${collection.title}"
                }
            ) { query = it }
        }

        when (tab) {
            CategoryTab.LIST -> {
                val visible = documents.filtered()
                if (visible.isEmpty()) {
                    EmptyNote(
                        when {
                            documents.isNotEmpty() -> "Nothing matches “$needle”."
                            actions != null -> "Upload Markdown files to fill this category."
                            else -> "Nothing has been published here yet."
                        }
                    )
                } else {
                    val ids = remember(visible) { visible.map { it.id } }
                    val listState = rememberLazyListState()
                    val reorder = rememberDragReorder(listState, ids)
                    CardList(listState) {
                        items(reorder.arrange(visible) { it.id }, key = { it.id }) { doc ->
                            SubCardRow(
                                number = documents.indexOf(doc) + 1,
                                doc = doc,
                                bookmarked = doc.id in docBookmarks,
                                onToggleBookmark = { toggle(doc) },
                                menu = {
                                    val pin = homeMenuEntry(home, pageCard(doc.id))
                                    if (actions != null) SubCardMenu(doc, actions, pin)
                                    else MoreMenu("More for ${doc.title}", listOf(pin))
                                },
                                // A filtered list hides pages, so its positions aren't the real ones.
                                modifier = draggableCard(
                                    reorder, doc.id, ids, enabled = actions != null && needle.isEmpty()
                                ) { from, to -> actions?.onMove?.invoke(doc, to - from) },
                                onClick = { onOpenDocument(doc) }
                            )
                        }
                    }
                }
            }

            CategoryTab.BOOKMARKS -> {
                val pages = documents.filter { it.id in docBookmarks }.filtered()
                val passages = passageBookmarks.orEmpty().filter {
                    needle.isEmpty() || it.plainText.contains(needle, true) ||
                        it.label.contains(needle, true) || it.docTitle.contains(needle, true)
                }
                if (pages.isEmpty() && passages.isEmpty()) {
                    if (passageBookmarks != null) {
                        EmptyNote(
                            if (needle.isEmpty()) "No bookmarks yet. Tap a star, or Bookmark while reading."
                            else "Nothing matches “$needle”."
                        )
                    }
                } else CardList {
                    if (pages.isNotEmpty()) item { ListHeading("Pages", pages.size) }
                    items(pages, key = { it.id }) { doc ->
                        ResultRow(doc.title, doc.excerpt, "", onRemove = { toggle(doc) }) { onOpenDocument(doc) }
                    }
                    if (passages.isNotEmpty()) item { ListHeading("Passages", passages.size) }
                    items(passages, key = { "${it.docId}/${it.key}" }) { passage ->
                        ResultRow(
                            passage.label, passage.excerpt, passage.docTitle,
                            onRemove = {
                                passageBookmarks = passageBookmarks?.minus(passage)
                                scope.launch { repo.setPassageBookmarked(passage.docId, passage.key, false) }
                                toast(context, "Bookmark removed")
                            }
                        ) { onOpenPassage(passage) }
                    }
                }
            }

            CategoryTab.SEARCH -> {
                val found = results
                when {
                    needle.isEmpty() -> EmptyNote("Search works offline. Try a word, a name or “Hadith 12”.")
                    found == null -> Unit
                    found.total == 0 -> EmptyNote("No results for “$needle”.")
                    else -> CardList {
                        item {
                            ListHeading(
                                if (found.total > found.items.size) "Results, first ${found.items.size} shown" else "Results",
                                found.total
                            )
                        }
                        items(found.items, key = { "${it.docId}/${it.key}" }) { passage ->
                            ResultRow(
                                passage.label,
                                snippetAround(passage.plainText, needle),
                                if (passage.isWholePage) "" else passage.docTitle
                            ) { onOpenPassage(passage) }
                        }
                    }
                }
            }
        }
    }
}

/** The part of [text] around the first searched word, so a result shows why it matched. */
internal fun snippetAround(text: String, query: String): String {
    val flat = text.replace(Regex("\\s+"), " ").trim()
    val at = query.trim().split(' ').filter { it.isNotBlank() }
        .map { flat.indexOf(it, ignoreCase = true) }.filter { it >= 0 }.minOrNull() ?: 0
    if (at < 80) return shorten(flat)
    val start = flat.indexOf(' ', at - 60) + 1
    return "…" + shorten(flat.substring(start))
}

/** Back arrow and title, as at the top of every list. */
@Composable
internal fun ScreenHeader(title: String, onBack: () -> Unit, trailing: @Composable () -> Unit = {}) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 4.dp, end = 20.dp, top = 12.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
        }
        Text(
            title,
            fontSize = 24.sp,
            color = SafinaInk,
            fontFamily = FontFamily.Serif,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        trailing()
    }
}

/** The floating button that starts something new. */
@Composable
internal fun BoxScope.CreateButton(label: String, onClick: () -> Unit) {
    Row(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 20.dp, bottom = LocalBottomBarSpace.current + 20.dp)
            .clip(RoundedCornerShape(50))
            .background(SafinaInk)
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 22.dp, top = 15.dp, bottom = 15.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Edit, contentDescription = null, tint = SafinaOnInk, modifier = Modifier.size(19.dp))
        Spacer(Modifier.width(9.dp))
        Text(label, fontSize = 14.5.sp, color = SafinaOnInk, fontWeight = FontWeight.SemiBold)
    }
}

/** The three dots on a card; each entry is a label and what it does. */
@Composable
internal fun MoreMenu(description: String, entries: List<Pair<String, () -> Unit>>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Filled.MoreVert, contentDescription = description, tint = SafinaInk)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = SafinaSurface) {
            entries.forEach { (label, action) ->
                DropdownMenuItem(
                    text = { Text(label, fontSize = 13.5.sp) },
                    onClick = { open = false; action() }
                )
            }
        }
    }
}

@Composable
internal fun CardList(
    state: LazyListState = rememberLazyListState(),
    /** Room for a floating button under the last card. */
    extraBottom: Dp = 0.dp,
    content: LazyListScope.() -> Unit
) {
    LazyColumn(
        Modifier.fillMaxSize(),
        state = state,
        contentPadding = PaddingValues(
            start = 20.dp, end = 20.dp, top = 4.dp, bottom = LocalBottomBarSpace.current + 16.dp + extraBottom
        ),
        verticalArrangement = Arrangement.spacedBy(10.dp),
        content = content
    )
}

@Composable
internal fun EmptyNote(text: String) {
    Box(
        Modifier.fillMaxSize().padding(start = 36.dp, end = 36.dp, bottom = LocalBottomBarSpace.current),
        contentAlignment = Alignment.Center
    ) { Text(text, fontSize = 13.5.sp, lineHeight = 20.sp, color = SafinaMuted, textAlign = TextAlign.Center) }
}

@Composable
internal fun ListHeading(label: String, count: Int) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 2.dp, vertical = 2.dp)) {
        Text(label, fontSize = 12.sp, color = SafinaMuted, modifier = Modifier.weight(1f))
        Text("$count", fontSize = 12.sp, color = SafinaMuted)
    }
}

@Composable
internal fun SubCardRow(
    number: Int,
    doc: DisplayDoc,
    bookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    menu: (@Composable () -> Unit)?,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(10.dp)).background(SafinaField),
            contentAlignment = Alignment.Center
        ) {
            Text(
                number.toString().padStart(2, '0'),
                fontSize = 12.sp,
                color = SafinaInk,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                doc.title,
                fontSize = 14.5.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val subtitle = listOfNotNull(
                doc.entryCount.takeIf { it > 0 }?.let { if (it == 1) "1 passage" else "$it passages" },
                doc.excerpt.ifBlank { null }
            ).joinToString(" · ")
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(subtitle, fontSize = 11.5.sp, color = SafinaMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        IconButton(onClick = onToggleBookmark) {
            Icon(
                if (bookmarked) Icons.Filled.Star else Icons.Filled.StarBorder,
                contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
                tint = if (bookmarked) SafinaAccent else SafinaMuted,
                modifier = Modifier.size(21.dp)
            )
        }
        menu?.invoke()
    }
}

@Composable
private fun SubCardMenu(doc: DisplayDoc, actions: SubCardActions, pin: Pair<String, () -> Unit>) {
    var confirmDelete by remember { mutableStateOf(false) }
    MoreMenu(
        "Manage ${doc.title}",
        listOf(
            pin,
            "Edit" to { actions.onEdit(doc) },
            "Replace with file" to { actions.onReplace(doc) },
            "Move to category" to { actions.onMoveTo(doc) },
            "Delete" to { confirmDelete = true }
        )
    )
    if (confirmDelete) {
        ConfirmDeleteDialog(
            title = "Delete “${doc.title}”?",
            message = "Readers lose this page when you publish.",
            onDismiss = { confirmDelete = false }
        ) { confirmDelete = false; actions.onDelete(doc) }
    }
}

@Composable
internal fun ResultRow(
    title: String,
    snippet: String,
    source: String,
    onRemove: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = if (onRemove != null) 4.dp else 16.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.5.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (snippet.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    snippet,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    color = SafinaMuted,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (source.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(source, fontSize = 11.sp, color = SafinaAccent, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        if (onRemove != null) {
            IconButton(onClick = onRemove) {
                Icon(Icons.Filled.DeleteOutline, contentDescription = "Remove bookmark", tint = SafinaMuted)
            }
        }
    }
}
