package com.muddassir.safina

import androidx.compose.foundation.lazy.LazyListState
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ------------------------------------------------------------------ */
/* What the Read screens show: category -> sub-cards                   */
/* ------------------------------------------------------------------ */

internal data class DisplayDoc(
    val id: String,
    val title: String,
    val excerpt: String,
    /** Passages inside, or 0 when the sub-card is a single page. */
    val entryCount: Int
)

/** A category as readers see it. The storage level between category and document is flattened away. */
internal data class DisplayCollection(
    val id: String,
    val slug: String,
    val title: String,
    val description: String,
    val icon: String,
    val accent: String,
    val showOnHome: Boolean,
    val showOnRead: Boolean,
    val isSystem: Boolean,
    val documents: List<DisplayDoc>
)

internal fun ContentCollection.display() = DisplayCollection(
    id, slug, title, description, icon, accent, showOnHome, showOnRead, isSystem,
    documents = categories.flatMap { it.documents }.map { DisplayDoc(it.id, it.title, it.excerpt, it.entryCount) }
)

private fun DraftCollection.display() = DisplayCollection(
    id, slug, title, description, icon, accent, showOnHome, showOnRead, isSystem,
    documents = documents().map { doc ->
        DisplayDoc(doc.id, doc.title, documentExcerpt(doc.content), countPassages(doc.content))
    }
)

/* ------------------------------------------------------------------ */
/* Read host: library -> category -> page / single passage             */
/* ------------------------------------------------------------------ */

/** Something to open straight away when Read is entered from another tab. */
internal sealed interface ReadRequest {
    data class Category(val slug: String) : ReadRequest
    data class Page(val slug: String, val docId: String) : ReadRequest
    data class Passage(val slug: String, val docId: String, val key: String) : ReadRequest
}

private sealed interface ReadRoute {
    data object Library : ReadRoute
    data class Category(val slug: String) : ReadRoute
    data class Reader(val slug: String, val docId: String, val title: String, val atKey: String?, val from: ReadRoute?) : ReadRoute
    data class Passage(val slug: String, val docId: String, val key: String, val from: ReadRoute?) : ReadRoute
    data class Editor(val slug: String, val docId: String?) : ReadRoute
}

private fun ReadRequest.route(): ReadRoute = when (this) {
    is ReadRequest.Category -> ReadRoute.Category(slug)
    is ReadRequest.Page -> ReadRoute.Reader(slug, docId, "", null, from = null)
    is ReadRequest.Passage -> ReadRoute.Passage(slug, docId, key, from = null)
}

/** [onReturn] goes back to the tab whose [request] opened a page. */
@Composable
internal fun ReadHost(
    tree: ContentTree?,
    repo: ContentRepository,
    manageMode: Boolean,
    onOpenQuran: () -> Unit,
    onOpenRepository: () -> Unit,
    onOpenDiary: () -> Unit,
    /** Kept outside, so coming back from a page that isn't in Read finds the same place. */
    libraryState: LazyListState,
    request: ReadRequest?,
    onRequestHandled: () -> Unit,
    onReturn: () -> Unit,
    onPublished: (ContentTree) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = CloudSession.token
    // Starts where it was asked to, without showing the library first.
    var route by remember { mutableStateOf(request?.route() ?: ReadRoute.Library) }
    val admin = remember { AdminContentState(repo, scope, onPublished) }
    var movingDoc by remember { mutableStateOf<DisplayDoc?>(null) }
    var pickingFor by remember { mutableStateOf<Pair<String, String?>?>(null) } // category id, document to replace

    val adminToken = AdminSession.authToken
    LaunchedEffect(manageMode, adminToken) { if (manageMode) admin.load() else admin.reset() }
    LaunchedEffect(token) { repo.syncBookmarks(token) }

    LaunchedEffect(request) {
        route = request?.route() ?: return@LaunchedEffect
        onRequestHandled()
    }

    // Counting passages reads every page, so a draft is prepared off the main thread.
    val draft by produceState<List<DisplayCollection>?>(null, admin.working) {
        value = admin.working?.let { withContext(Dispatchers.Default) { it.collections.map { c -> c.display() } } }
    }
    val published = remember(tree) { tree?.collections?.map { it.display() } }
    // The published library stays on screen until the draft is ready, so nothing is drawn twice.
    val collections = if (manageMode && admin.working != null) draft ?: published else published

    fun startPicking(collectionId: String, replaceId: String?, launch: () -> Unit) {
        pickingFor = collectionId to replaceId
        launch()
    }
    val uploadPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        val target = pickingFor ?: return@rememberLauncherForActivityResult
        pickingFor = null
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        scope.launch {
            val results = withContext(Dispatchers.IO) { uris.map { readMarkdownFile(context, it) } }
            val pages = results.mapNotNull { it.getOrNull() }.map { (name, text) -> titleFromMarkdown(text, name) to text }
            if (pages.isNotEmpty()) admin.addDocuments(target.first, pages)
            val problem = results.firstNotNullOfOrNull { it.exceptionOrNull()?.message }
            toast(
                context,
                when {
                    problem == null -> if (pages.size == 1) "Added to the draft" else "${pages.size} pages added to the draft"
                    pages.isEmpty() -> problem
                    else -> "${pages.size} added. $problem"
                }
            )
        }
    }
    val replacePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val (collectionId, docId) = pickingFor ?: return@rememberLauncherForActivityResult
        pickingFor = null
        if (uri == null || docId == null) return@rememberLauncherForActivityResult
        scope.launch {
            withContext(Dispatchers.IO) { readMarkdownFile(context, uri) }
                .onSuccess { (_, text) ->
                    // The page keeps its name unless the file states one.
                    val title = splitFrontMatter(text).first.title.ifBlank { admin.document(docId)?.title ?: "Untitled" }
                    admin.updateDocument(collectionId, docId, title, text)
                    toast(context, "Replaced in the draft")
                }
                .onFailure { toast(context, it.message ?: "Couldn't read that file") }
        }
    }

    // Keeps each screen's scroll position while a page opened from it is on top.
    val states = rememberSaveableStateHolder()
    AppBackdrop {
        // Stepping through passages stays on one screen, so it keeps what it has loaded.
        states.SaveableStateProvider(if (route is ReadRoute.Passage) "passage" else route.toString()) {
            val current = route
            val collection = when (current) {
                ReadRoute.Library -> null
                is ReadRoute.Category -> current.slug
                is ReadRoute.Reader -> current.slug
                is ReadRoute.Passage -> current.slug
                is ReadRoute.Editor -> current.slug
            }?.let { slug -> collections?.firstOrNull { it.slug == slug } }

            fun leave(from: ReadRoute?) {
                route = if (from == null) ReadRoute.Library else from
                if (from == null) onReturn()
            }

            when {
                current == ReadRoute.Library -> LibraryScreen(
                    collections = collections,
                    admin = admin.takeIf { manageMode },
                    onOpenQuran = onOpenQuran,
                    onOpenRepository = onOpenRepository,
                    onOpenDiary = onOpenDiary,
                    listState = libraryState,
                    onOpenCategory = { route = ReadRoute.Category(it.slug) }
                )

                // Still loading, or the category was removed by a sync or an edit.
                collection == null -> if (collections != null) LaunchedEffect(current) { route = ReadRoute.Library }

                current is ReadRoute.Category -> CategoryScreen(
                    collection = collection,
                    repo = repo,
                    token = token,
                    admin = admin.takeIf { manageMode },
                    actions = if (!manageMode || admin.working == null) null else SubCardActions(
                        onUpload = { startPicking(collection.id, null) { uploadPicker.launch(arrayOf("*/*")) } },
                        onWrite = { route = ReadRoute.Editor(collection.slug, null) },
                        onEdit = { route = ReadRoute.Editor(collection.slug, it.id) },
                        onReplace = { doc -> startPicking(collection.id, doc.id) { replacePicker.launch(arrayOf("*/*")) } },
                        onMove = { doc, delta -> admin.moveDocument(collection.id, doc.id, delta) },
                        onMoveTo = { movingDoc = it },
                        onDelete = { admin.deleteDocument(collection.id, it.id) }
                    ),
                    onBack = { leave(null) },
                    onOpenDocument = { route = ReadRoute.Reader(collection.slug, it.id, it.title, null, current) },
                    onOpenPassage = {
                        route = if (it.isWholePage) ReadRoute.Reader(collection.slug, it.docId, it.docTitle, null, current)
                        else ReadRoute.Passage(collection.slug, it.docId, it.key, current)
                    }
                )

                current is ReadRoute.Reader -> ReaderScreen(
                    docId = current.docId,
                    initialTitle = current.title.ifBlank {
                        collection.documents.firstOrNull { it.id == current.docId }?.title.orEmpty()
                    },
                    collectionTitle = collection.title,
                    collectionSlug = collection.slug,
                    repo = repo,
                    token = token,
                    startAtKey = current.atKey,
                    draftContent = if (manageMode) admin.document(current.docId)?.content else null,
                    onBack = { leave(current.from) }
                )

                current is ReadRoute.Passage -> PassageScreen(
                    docId = current.docId,
                    passageKey = current.key,
                    collectionTitle = collection.title,
                    collectionSlug = collection.slug,
                    repo = repo,
                    token = token,
                    onBack = { leave(current.from) },
                    onOpen = { docId, key -> route = current.copy(docId = docId, key = key) },
                    onReadInPage = { title ->
                        route = ReadRoute.Reader(collection.slug, current.docId, title, current.key, current)
                    }
                )

                current is ReadRoute.Editor -> {
                    val doc = remember(current) { current.docId?.let(admin::document) }
                    if (!manageMode) LaunchedEffect(Unit) { route = ReadRoute.Category(collection.slug) }
                    else PageEditorScreen(
                        initialTitle = doc?.title.orEmpty(),
                        initialContent = doc?.content.orEmpty(),
                        collectionTitle = collection.title,
                        repo = repo,
                        onClose = { route = ReadRoute.Category(collection.slug) },
                        onSave = { title, content ->
                            if (current.docId == null) admin.addDocuments(collection.id, listOf(title to content))
                            else admin.updateDocument(collection.id, current.docId, title, content)
                            toast(context, "Saved to the draft")
                            route = ReadRoute.Category(collection.slug)
                        }
                    )
                }
            }

            movingDoc?.let { doc ->
                MoveTargetDialog(
                    docTitle = doc.title,
                    targets = collections.orEmpty().filter { it.id != collection?.id },
                    onDismiss = { movingDoc = null },
                    onMove = { target ->
                        admin.moveDocumentTo(doc.id, target.id)
                        movingDoc = null
                        toast(context, "Moved to ${target.title}")
                    }
                )
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Library                                                             */
/* ------------------------------------------------------------------ */

@Composable
private fun LibraryScreen(
    collections: List<DisplayCollection>?,
    admin: AdminContentState?,
    onOpenQuran: () -> Unit,
    onOpenRepository: () -> Unit,
    onOpenDiary: () -> Unit,
    listState: LazyListState,
    onOpenCategory: (DisplayCollection) -> Unit
) {
    var creating by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<DisplayCollection?>(null) }
    var deleting by remember { mutableStateOf<DisplayCollection?>(null) }
    val canEdit = admin?.working != null
    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 22.dp, end = 10.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Read",
                fontSize = 30.sp,
                color = SafinaInk,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (admin != null) {
                TextButton(onClick = { creating = true }, enabled = canEdit) {
                    Icon(
                        Icons.Filled.Add, contentDescription = null,
                        tint = if (canEdit) SafinaAccent else SafinaMuted, modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text("Category", fontSize = 13.sp, color = if (canEdit) SafinaAccent else SafinaMuted)
                }
            }
        }
        if (admin != null) AdminDraftBar(admin)
        val shown = remember(collections, canEdit) { collections.orEmpty().filter { canEdit || it.showOnRead } }
        val ids = remember(shown) { shown.map { it.id } }
        val reorder = rememberDragReorder(listState, ids)
        LazyColumn(
            Modifier.fillMaxSize(),
            state = listState,
            contentPadding = PaddingValues(
                start = 20.dp, end = 20.dp, top = 8.dp, bottom = LocalBottomBarSpace.current + 16.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "quran") { CategoryCard("Quran", "The Noble Quran", "", "", onClick = onOpenQuran) }
            items(reorder.arrange(shown) { it.id }, key = { it.id }) { collection ->
                Column(
                    draggableCard(reorder, collection.id, ids, enabled = canEdit) { from, to ->
                        admin?.moveCategory(collection.id, to - from)
                    }
                ) {
                    CategoryCard(
                        collection.title,
                        collection.description.ifBlank {
                            when (val count = collection.documents.size) {
                                0 -> "Nothing here yet"
                                1 -> "1 page"
                                else -> "$count pages"
                            }
                        },
                        collection.icon,
                        collection.accent,
                        onClick = { onOpenCategory(collection) },
                        onEdit = if (canEdit) ({ editing = collection }) else null,
                        onDelete = if (canEdit && !collection.isSystem) ({ deleting = collection }) else null
                    )
                    if (canEdit) {
                        if (!collection.showOnRead) {
                            Text(
                                "Hidden from readers here",
                                fontSize = 11.5.sp,
                                color = SafinaMuted,
                                modifier = Modifier.padding(start = 6.dp, top = 6.dp)
                            )
                        }
                    }
                }
            }
            item(key = "repository") {
                CategoryCard("Public Repository", REPOSITORY_TEXT, REPOSITORY_ICON, REPOSITORY_ACCENT, onClick = onOpenRepository)
            }
            item(key = "diary") { CategoryCard("Daily Diary", DIARY_TEXT, DIARY_ICON, DIARY_ACCENT, onClick = onOpenDiary) }
        }
    }

    if (creating) {
        CategoryDialog("New category", CategoryForm(), onDismiss = { creating = false }) {
            admin?.addCategory(it)
            creating = false
        }
    }
    editing?.let { c ->
        key(c.id) {
            CategoryDialog(
                "Edit category",
                CategoryForm(c.title, c.description, c.icon, c.accent, c.showOnHome, c.showOnRead),
                onDismiss = { editing = null }
            ) {
                admin?.updateCategory(c.id, it)
                editing = null
            }
        }
    }
    deleting?.let { c ->
        ConfirmDeleteDialog(
            title = "Delete “${c.title}”?",
            message = when (c.documents.size) {
                0 -> "Readers lose this category when you publish."
                1 -> "Its page goes with it. Readers lose both when you publish."
                else -> "Its ${c.documents.size} pages go with it. Readers lose them when you publish."
            },
            onDismiss = { deleting = null }
        ) { admin?.deleteCategory(c.id); deleting = null }
    }
}

@Composable
private fun CategoryCard(
    title: String,
    subtitle: String,
    icon: String,
    accent: String,
    onClick: () -> Unit,
    onEdit: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .glass(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(start = 24.dp, end = if (onEdit != null) 12.dp else 24.dp, top = 18.dp, bottom = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                color = SafinaInk,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    subtitle,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = SafinaMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        CategoryBadge(icon, accent, 56)
        if (onEdit != null) {
            Spacer(Modifier.width(8.dp))
            var open by remember { mutableStateOf(false) }
            Box {
                IconButton(onClick = { open = true }) {
                    Icon(Icons.Filled.MoreVert, contentDescription = "Manage $title", tint = SafinaInk)
                }
                DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = SafinaSurface) {
                    DropdownMenuItem(
                        text = { Text("Edit", fontSize = 13.5.sp) },
                        onClick = { open = false; onEdit() }
                    )
                    if (onDelete != null) DropdownMenuItem(
                        text = { Text("Delete", fontSize = 13.5.sp, color = Color(0xFFB06A5C)) },
                        onClick = { open = false; onDelete() }
                    )
                }
            }
        }
    }
}

/** The icon and colour an admin gave a category; nothing when they chose neither. */
@Composable
internal fun CategoryBadge(icon: String, accent: String, size: Int) {
    val image: ImageVector? = CATEGORY_ICONS[icon]
    val color = accentColor(accent)
    if (image == null && color == null) return
    val tint = color ?: SafinaAccent
    Spacer(Modifier.width(16.dp))
    Box(
        Modifier.size(size.dp).clip(RoundedCornerShape((size / 3).dp)).background(tint.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        if (image != null) Icon(image, contentDescription = null, tint = tint, modifier = Modifier.size((size / 2).dp))
        else Box(Modifier.size((size / 4).dp).clip(RoundedCornerShape(50)).background(tint))
    }
}

@Composable
internal fun SearchInput(query: String, placeholder: String, onQuery: (String) -> Unit) {
    val keyboard = LocalSoftwareKeyboardController.current
    // The same field as the Quran search.
    OutlinedTextField(
        value = query,
        onValueChange = onQuery,
        modifier = Modifier.fillMaxWidth(),
        placeholder = { Text(placeholder, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
        trailingIcon = {
            if (query.isNotEmpty()) {
                IconButton(onClick = { onQuery("") }) { Icon(Icons.Filled.Close, contentDescription = "Clear search") }
            }
        },
        singleLine = true,
        shape = RoundedCornerShape(28.dp),
        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
        keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() })
    )
}
