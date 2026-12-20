package com.muddassir.safina

import java.time.LocalDate
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private sealed interface DiaryRoute {
    data object Entries : DiaryRoute
    data class Entry(val id: String) : DiaryRoute
    data class Editor(val id: String?, val draft: DiaryDraft? = null) : DiaryRoute
}

/** The private diary. It never signs in and never talks to a server. */
@Composable
internal fun DiaryScreen(repo: ContentRepository, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val store = remember { DiaryStore(context) }
    var entries by remember { mutableStateOf<List<DiaryEntry>?>(null) }
    var route by remember { mutableStateOf<DiaryRoute>(DiaryRoute.Entries) }
    var deleting by remember { mutableStateOf<DiaryEntry?>(null) }

    LaunchedEffect(Unit) {
        val draft = withContext(Dispatchers.IO) { store.removeUnusedPictures(); store.draft }
        entries = withContext(Dispatchers.IO) { store.load() }
        if (draft != null) {
            route = DiaryRoute.Editor(draft.entryId, draft)
            toast(context, "Your unsaved writing is back")
        }
    }

    /** Runs [work] on the stored files and shows the result; true if it went well. */
    suspend fun change(work: () -> Unit): Boolean = withContext(NonCancellable) {
        runCatching {
            entries = withContext(Dispatchers.IO) { work(); store.load() }
        }.onFailure { toast(context, "Couldn't save. Is the phone's storage full?") }.isSuccess
    }

    fun toggleBookmark(entry: DiaryEntry) {
        scope.launch { change { store.save(entry.copy(bookmarked = !entry.bookmarked)) } }
    }

    val states = rememberSaveableStateHolder()
    CompositionLocalProvider(LocalPictures provides store::picture, LocalOpenLinks provides true) {
        val current = route
        states.SaveableStateProvider(if (current is DiaryRoute.Editor) "editor" else current.toString()) {
            val loaded = entries ?: emptyList()
            when (current) {
                DiaryRoute.Entries -> DiaryList(
                    entries = entries,
                    onBack = onClose,
                    onOpen = { route = DiaryRoute.Entry(it.id) },
                    onCreate = { route = DiaryRoute.Editor(null) },
                    onToggleBookmark = ::toggleBookmark,
                    onEdit = { route = DiaryRoute.Editor(it.id) },
                    onDelete = { deleting = it }
                )

                is DiaryRoute.Entry -> {
                    val entry = loaded.firstOrNull { it.id == current.id }
                    if (entry == null) LaunchedEffect(Unit) { route = DiaryRoute.Entries }
                    else DiaryReader(
                        entry, repo,
                        onBack = { route = DiaryRoute.Entries },
                        onToggleBookmark = { toggleBookmark(entry) },
                        onEdit = { route = DiaryRoute.Editor(entry.id) },
                        onDelete = { deleting = entry }
                    )
                }

                is DiaryRoute.Editor -> DiaryEditor(
                    entry = loaded.firstOrNull { it.id == current.id },
                    draft = current.draft,
                    store = store,
                    repo = repo,
                    onClose = {
                        scope.launch(Dispatchers.IO) { store.draft = null }
                        route = current.id?.let { DiaryRoute.Entry(it) } ?: DiaryRoute.Entries
                    },
                    onSave = { entry ->
                        change { store.save(entry); store.draft = null }.also {
                            if (it) route = DiaryRoute.Entry(entry.id)
                        }
                    }
                )
            }
        }
    }

    deleting?.let { entry ->
        ConfirmDeleteDialog(
            "Delete “${entry.title}”?", "The entry and its pictures are removed from this phone for good.",
            onDismiss = { deleting = null }
        ) {
            deleting = null
            scope.launch { change { store.delete(entry.id) } }
        }
    }
}

@Composable
private fun DiaryList(
    entries: List<DiaryEntry>?,
    onBack: () -> Unit,
    onOpen: (DiaryEntry) -> Unit,
    onCreate: () -> Unit,
    onToggleBookmark: (DiaryEntry) -> Unit,
    onEdit: (DiaryEntry) -> Unit,
    onDelete: (DiaryEntry) -> Unit
) {
    var tab by rememberSaveable { mutableStateOf(CategoryTab.LIST) }
    var query by rememberSaveable { mutableStateOf("") }
    val needle = query.trim()
    BackHandler { onBack() }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Daily Diary", onBack)
            SegmentedTabs(
                CategoryTab.entries, tab, { it.label }, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)
            ) { tab = it; query = "" }
            Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                SearchInput(
                    query,
                    when (tab) {
                        CategoryTab.LIST -> "Filter by title"
                        CategoryTab.BOOKMARKS -> "Filter bookmarks"
                        CategoryTab.SEARCH -> "Search everything you wrote"
                    }
                ) { query = it }
            }
            // Searching reads every entry, so it waits for a pause in typing and stays off the main thread.
            val shown by produceState<List<DiaryEntry>?>(null, entries, tab, needle) {
                val all = entries ?: return@produceState
                if (tab == CategoryTab.SEARCH && needle.isNotEmpty()) delay(150)
                value = withContext(Dispatchers.Default) {
                    when (tab) {
                        CategoryTab.LIST -> all.filter { searchText(needle) in searchText(it.title) }
                        CategoryTab.BOOKMARKS -> all.filter { it.bookmarked && it.matches(needle) }
                        CategoryTab.SEARCH -> if (needle.isEmpty()) emptyList() else all.filter { it.matches(needle) }
                    }
                }
            }
            val visible = shown ?: return@Column
            if (visible.isEmpty()) {
                EmptyNote(
                    when {
                        tab == CategoryTab.SEARCH && needle.isEmpty() -> "Search titles and text. It works offline."
                        needle.isNotEmpty() -> "Nothing matches “$needle”."
                        tab == CategoryTab.BOOKMARKS -> "No bookmarks yet. Tap a star to keep an entry here."
                        else -> "Nothing here yet. Tap New entry to write your first page."
                    }
                )
            } else CardList(extraBottom = 76.dp) {
                if (tab == CategoryTab.LIST && needle.isEmpty()) {
                    val all = entries.orEmpty()
                    val today = LocalDate.now()
                    item(key = "week") {
                        val week = remember(all, today) { diaryWeek(all, today) }
                        WeekCard(
                            headline = if (week.streak > 0) streakText(week.streak) else "Write today",
                            detail = if (week.amounts.last() > 0) "You wrote today" else "Nothing written yet today",
                            amounts = week.amounts,
                            spoken = "Written on ${week.amounts.count { it > 0 }} of the last 7 days",
                            yesNo = true,
                            today = today
                        )
                    }
                    diaryMemory(all, today)?.let { (label, entry) ->
                        item(key = "memory") {
                            ResultRow(entry.title, shorten(entry.plainText), label) { onOpen(entry) }
                        }
                    }
                }
                items(visible, key = { it.id }) { entry ->
                    if (tab == CategoryTab.SEARCH) {
                        ResultRow(entry.title, snippetAround(entry.plainText, needle), shortDate(entry.createdAt)) { onOpen(entry) }
                    } else {
                        // The first page ever written stays number 1.
                        SubCardRow(
                            number = entries.orEmpty().let { it.size - it.indexOf(entry) },
                            doc = DisplayDoc(
                                entry.id, entry.title,
                                listOf(shortDate(entry.createdAt), shorten(entry.plainText)).filter { it.isNotBlank() }.joinToString(" · "),
                                entryCount = 0
                            ),
                            bookmarked = entry.bookmarked,
                            onToggleBookmark = { onToggleBookmark(entry) },
                            menu = {
                                MoreMenu(
                                    "Manage ${entry.title}",
                                    listOf("Edit" to { onEdit(entry) }, "Delete" to { onDelete(entry) })
                                )
                            }
                        ) { onOpen(entry) }
                    }
                }
            }
        }
        if (entries != null) CreateButton("New entry", onCreate)
    }
}

@Composable
private fun DiaryReader(
    entry: DiaryEntry,
    repo: ContentRepository,
    onBack: () -> Unit,
    onToggleBookmark: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    BackHandler { onBack() }
    val rows by produceState<List<DocRow>?>(null, entry.content) {
        value = withContext(Dispatchers.Default) { parseDocument(entry.content) }
    }
    ReaderBody(
        title = entry.title,
        caption = shortDate(entry.createdAt),
        rows = rows ?: emptyList(),
        repo = repo,
        listState = rememberLazyListState(),
        actions = null,
        header = {
            Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                BookmarkAction(entry.bookmarked, onToggleBookmark)
                ReaderAction("Edit", Icons.Filled.Edit, onClick = onEdit)
                ReaderAction("Delete", Icons.Filled.DeleteOutline, onClick = onDelete)
            }
        }
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
        }
    }
}

@Composable
private fun DiaryEditor(
    entry: DiaryEntry?,
    draft: DiaryDraft?,
    store: DiaryStore,
    repo: ContentRepository,
    onClose: () -> Unit,
    onSave: suspend (DiaryEntry) -> Boolean
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    var insert by remember { mutableStateOf<((String) -> Unit)?>(null) }
    val started = remember { entry?.createdAt ?: System.currentTimeMillis() }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia(10)) { uris ->
        val target = insert
        insert = null
        if (target == null || uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            saving = true
            val ids = withContext(Dispatchers.IO) {
                uris.mapNotNull { uri ->
                    try {
                        store.addPicture(context, uri)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    } catch (_: OutOfMemoryError) {
                        null
                    }
                }
            }
            saving = false
            if (ids.isNotEmpty()) target(ids.joinToString("\n\n") { "![Photo](diary:$it)" })
            if (ids.size < uris.size) toast(context, "${uris.size - ids.size} of ${uris.size} pictures couldn't be added")
        }
    }

    PageEditorScreen(
        initialTitle = entry?.title.orEmpty(),
        initialContent = entry?.content.orEmpty(),
        collectionTitle = shortDate(started),
        repo = repo,
        onClose = onClose,
        options = EditorOptions(
            saveLabel = "Save",
            saving = saving,
            unsaved = draft?.let { it.title to it.content },
            onPause = { title, content, changed ->
                // Written at once: the app may be closed right after this.
                if (!saving) runCatching {
                    store.draft = if (changed) DiaryDraft(entry?.id, title, content) else null
                }
            },
            onAddPicture = { target ->
                insert = target
                picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
        )
    ) { title, content ->
        if (saving) return@PageEditorScreen
        saving = true
        scope.launch {
            val now = System.currentTimeMillis()
            val saved = entry?.copy(title = title, content = content, updatedAt = now)
                ?: DiaryEntry(UUID.randomUUID().toString(), title, content, started, now)
            if (!onSave(saved)) saving = false
        }
    }
}
