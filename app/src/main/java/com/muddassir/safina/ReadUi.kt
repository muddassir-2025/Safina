package com.muddassir.safina

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muddassir.safina.quran.ui.QuranHubState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/* ------------------------------------------------------------------ */
/* Display models                                                      */
/* ------------------------------------------------------------------ */

data class DisplayDoc(
    val id: String,
    val title: String,
    val excerpt: String,
    val sortOrder: Int,
    val categoryId: String,
    val categoryTitle: String,
    val collectionId: String,
    val collectionTitle: String,
    val entryCount: Int = 0
)

data class DisplayCategory(
    val id: String,
    val title: String,
    val description: String,
    val sortOrder: Int,
    val documents: List<DisplayDoc>
)

data class DisplayCollection(
    val id: String,
    val slug: String,
    val title: String,
    val description: String,
    val sortOrder: Int,
    val isSystem: Boolean,
    val categories: List<DisplayCategory>
)

private fun excerptOf(markdown: String): String {
    val plain = markdownToPlainText(markdown).replace(Regex("\\s+"), " ").trim()
    return if (plain.length <= 160) plain else plain.take(159).trimEnd() + "…"
}

fun displayCollectionsFromTree(tree: ContentTree?): List<DisplayCollection> {
    val mapped = tree?.collections?.map { c ->
        DisplayCollection(
            id = c.id, slug = c.slug, title = c.title, description = c.description,
            sortOrder = c.sortOrder, isSystem = c.isSystem,
            categories = c.categories.map { cat ->
                DisplayCategory(
                    cat.id, cat.title, cat.description, cat.sortOrder,
                    cat.documents.map { d ->
                        DisplayDoc(
                            d.id, d.title, d.excerpt, d.sortOrder,
                            cat.id, cat.title, c.id, c.title, d.entryCount
                        )
                    }
                )
            }
        )
    } ?: emptyList()
    return withFoundational(mapped)
}

fun displayCollectionsFromDraft(snapshot: DraftSnapshot?): List<DisplayCollection> =
    ensureFoundational(snapshot)?.collections?.map { c ->
        DisplayCollection(
            id = c.id, slug = c.slug, title = c.title, description = c.description,
            sortOrder = c.sortOrder, isSystem = c.isSystem,
            categories = c.categories.map { cat ->
                DisplayCategory(
                    cat.id, cat.title, cat.description, cat.sortOrder,
                    cat.documents.map { d ->
                        DisplayDoc(
                            d.id, d.title, excerptOf(d.content), d.sortOrder,
                            cat.id, cat.title, c.id, c.title
                        )
                    }
                )
            }
        )
    } ?: emptyList()

/** Hadith and Learn Islam are foundational collections and always exist in Read. */
private fun withFoundational(collections: List<DisplayCollection>): List<DisplayCollection> {
    val list = collections.toMutableList()
    if (list.none { it.slug == "hadith" }) {
        list.add(
            0,
            DisplayCollection(
                id = "system:hadith", slug = "hadith", title = "Hadith",
                description = "Prophetic traditions and collections", sortOrder = 1,
                isSystem = true, categories = emptyList()
            )
        )
    }
    if (list.none { it.slug == "learn_islam" }) {
        val index = (list.indexOfFirst { it.slug == "hadith" } + 1).coerceIn(0, list.size)
        list.add(
            index,
            DisplayCollection(
                id = "system:learn_islam", slug = "learn_islam", title = "Learn Islam",
                description = "Foundations, practice and understanding", sortOrder = 2,
                isSystem = true, categories = emptyList()
            )
        )
    }
    return list
}

private fun ensureFoundational(snapshot: DraftSnapshot?): DraftSnapshot? {
    if (snapshot == null) return null
    var cols = snapshot.collections
    if (cols.none { it.slug == "hadith" }) {
        cols = listOf(
            DraftCollection(
                id = newContentId(), slug = "hadith", title = "Hadith", description = "",
                sortOrder = 0, isSystem = true, categories = emptyList()
            )
        ) + cols
    }
    if (cols.none { it.slug == "learn_islam" }) {
        val mutable = cols.toMutableList()
        val index = (mutable.indexOfFirst { it.slug == "hadith" } + 1).coerceIn(0, mutable.size)
        mutable.add(
            index,
            DraftCollection(
                id = newContentId(), slug = "learn_islam", title = "Learn Islam", description = "",
                sortOrder = 0, isSystem = true, categories = emptyList()
            )
        )
        cols = mutable
    }
    return snapshot.copy(collections = cols)
}

private fun List<DisplayCollection>.findForRoute(collectionId: String): DisplayCollection? =
    firstOrNull { it.id == collectionId }
        ?: if (collectionId.startsWith("system:")) firstOrNull { it.slug == collectionId.removePrefix("system:") } else null

/* ------------------------------------------------------------------ */
/* Admin draft workspace controller                                    */
/* ------------------------------------------------------------------ */

private fun normalizeSnapshot(snapshot: DraftSnapshot): DraftSnapshot = snapshot.copy(
    collections = snapshot.collections.mapIndexed { ci, col ->
        col.copy(
            sortOrder = ci,
            categories = col.categories.mapIndexed { ki, cat ->
                cat.copy(
                    sortOrder = ki,
                    documents = cat.documents.mapIndexed { di, doc -> doc.copy(sortOrder = di) }
                )
            }
        )
    }
)

private fun slugifyTitle(title: String): String {
    val slug = title.lowercase()
        .replace(Regex("[^a-z0-9]+"), "_")
        .trim('_')
        .take(40)
    return if (slug.length >= 2) slug else "collection_${newContentId().take(6)}"
}

class AdminContentState(
    private val repo: ContentRepository,
    private val scope: CoroutineScope,
    private val onPublished: (ContentTree) -> Unit
) {
    var published by mutableStateOf<DraftSnapshot?>(null)
    var working by mutableStateOf<DraftSnapshot?>(null)
    var baseVersion by mutableIntStateOf(1)
    var revision by mutableStateOf<Int?>(null)
    var dirty by mutableStateOf(false)
    var loading by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var message by mutableStateOf<String?>(null)
    var error by mutableStateOf<String?>(null)
    var unavailable by mutableStateOf(false)

    fun reset() {
        published = null
        working = null
        revision = null
        dirty = false
        loading = false
        busy = false
        message = null
        error = null
        unavailable = false
    }

    fun load() {
        scope.launch {
            loading = true
            error = null
            message = null
            unavailable = false
            try {
                val ws = repo.adminWorkspace()
                val publishedSafe = ensureFoundational(ws.published)!!
                published = publishedSafe
                val d = ws.draft
                val local = repo.loadLocalAdminDraft()
                val localMatches = local != null && local.baseVersion == ws.version && local.revision == d?.revision
                if (local != null && localMatches) {
                    working = normalizeSnapshot(ensureFoundational(local.snapshot)!!)
                    baseVersion = local.baseVersion
                    revision = d?.revision
                    dirty = true
                    message = "Unsaved changes restored"
                } else {
                    if (local != null) repo.clearLocalAdminDraft()
                    if (d != null) {
                        working = normalizeSnapshot(ensureFoundational(d.snapshot)!!)
                        baseVersion = d.baseVersion
                        revision = d.revision
                        dirty = false
                        message = "Draft loaded"
                    } else {
                        working = normalizeSnapshot(publishedSafe)
                        baseVersion = ws.version
                        revision = null
                        dirty = false
                    }
                }
            } catch (e: Exception) {
                if ((e as? ApiException)?.status == 404) {
                    unavailable = true
                    error = null
                } else {
                    error = e.message ?: "Couldn't load admin workspace"
                }
            } finally {
                loading = false
            }
        }
    }

    fun saveDraft() {
        val snapshot = working ?: return
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                val d = repo.adminSaveDraft(baseVersion, revision, snapshot)
                revision = d.revision
                baseVersion = d.baseVersion
                dirty = false
                repo.clearLocalAdminDraft()
                message = "Draft saved"
            } catch (e: Exception) {
                error = e.message ?: "Couldn't save draft — your changes are kept locally"
            } finally {
                busy = false
            }
        }
    }

    fun publish() {
        val snapshot = working ?: return
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                val tree = repo.adminPublish(baseVersion, revision, snapshot)
                published = snapshot
                baseVersion = tree.version
                revision = null
                dirty = false
                repo.clearLocalAdminDraft()
                message = "Published"
                onPublished(tree)
            } catch (e: Exception) {
                error = e.message ?: "Publish failed — your changes are kept locally"
            } finally {
                busy = false
            }
        }
    }

    fun discard() {
        if (busy) return
        scope.launch {
            busy = true
            error = null
            try {
                repo.clearLocalAdminDraft()
                runCatching { repo.adminDiscardDraft() }
                dirty = false
                revision = null
                load()
                message = "Draft discarded"
            } finally {
                busy = false
            }
        }
    }

    private fun mutate(block: (DraftSnapshot) -> DraftSnapshot) {
        val current = working ?: return
        val next = normalizeSnapshot(block(current))
        working = next
        dirty = true
        message = null
        error = null
        repo.saveLocalAdminDraft(baseVersion, revision, next)
    }

    fun addCollection(title: String, description: String) {
        mutate { snap ->
            val slug = slugifyTitle(title)
            val uniqueSlug = if (snap.collections.any { it.slug == slug }) "${slug}_${newContentId().take(4)}" else slug
            snap.copy(
                collections = snap.collections + DraftCollection(
                    id = newContentId(), slug = uniqueSlug, title = title, description = description,
                    sortOrder = snap.collections.size, isSystem = false, categories = emptyList()
                )
            )
        }
    }

    fun renameCollection(collectionId: String, title: String, description: String) {
        mutate { snap ->
            snap.copy(collections = snap.collections.map {
                if (it.id == collectionId) it.copy(title = title, description = description) else it
            })
        }
    }

    fun deleteCollection(collectionId: String) {
        mutate { snap -> snap.copy(collections = snap.collections.filterNot { it.id == collectionId && !it.isSystem }) }
    }

    fun moveCollection(collectionId: String, delta: Int) {
        mutate { snap ->
            val list = snap.collections.toMutableList()
            val from = list.indexOfFirst { it.id == collectionId }
            val to = from + delta
            if (from < 0 || to !in list.indices) snap
            else {
                val item = list.removeAt(from)
                list.add(to, item)
                snap.copy(collections = list)
            }
        }
    }

    fun addCategory(collectionId: String, title: String, description: String) {
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                if (c.id != collectionId) c
                else c.copy(categories = c.categories + DraftCategory(
                    id = newContentId(), title = title, description = description,
                    sortOrder = c.categories.size, documents = emptyList()
                ))
            })
        }
    }

    fun updateCategory(collectionId: String, categoryId: String, title: String, description: String) {
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                if (c.id != collectionId) c
                else c.copy(categories = c.categories.map {
                    if (it.id == categoryId) it.copy(title = title, description = description) else it
                })
            })
        }
    }

    fun deleteCategory(collectionId: String, categoryId: String) {
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                if (c.id != collectionId) c
                else c.copy(categories = c.categories.filterNot { it.id == categoryId })
            })
        }
    }

    fun moveCategory(collectionId: String, categoryId: String, delta: Int) {
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                if (c.id != collectionId) c
                else {
                    val list = c.categories.toMutableList()
                    val from = list.indexOfFirst { it.id == categoryId }
                    val to = from + delta
                    if (from < 0 || to !in list.indices) c
                    else {
                        val item = list.removeAt(from)
                        list.add(to, item)
                        c.copy(categories = list)
                    }
                }
            })
        }
    }

    fun addDocument(collectionId: String, categoryId: String, title: String, content: String): String {
        val id = newContentId()
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                if (c.id != collectionId) c
                else c.copy(categories = c.categories.map { cat ->
                    if (cat.id != categoryId) cat
                    else cat.copy(documents = cat.documents + DraftDoc(id, title, content, cat.documents.size))
                })
            })
        }
        return id
    }

    fun updateDocument(collectionId: String, categoryId: String, docId: String, title: String, content: String) {
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                if (c.id != collectionId) c
                else c.copy(categories = c.categories.map { cat ->
                    if (cat.id != categoryId) cat
                    else cat.copy(documents = cat.documents.map {
                        if (it.id == docId) it.copy(title = title, content = content) else it
                    })
                })
            })
        }
    }

    fun deleteDocuments(docIds: Set<String>) {
        if (docIds.isEmpty()) return
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                c.copy(categories = c.categories.map { cat ->
                    cat.copy(documents = cat.documents.filterNot { it.id in docIds })
                })
            })
        }
    }

    fun moveDocuments(docIds: Set<String>, toCollectionId: String, toCategoryId: String) {
        if (docIds.isEmpty()) return
        mutate { snap ->
            val moved = mutableListOf<DraftDoc>()
            val stripped = snap.collections.map { c ->
                c.copy(categories = c.categories.map { cat ->
                    val keep = cat.documents.filterNot { doc ->
                        if (doc.id in docIds) { moved.add(doc); true } else false
                    }
                    cat.copy(documents = keep)
                })
            }
            stripped.map { c ->
                if (c.id != toCollectionId) c
                else c.copy(categories = c.categories.map { cat ->
                    if (cat.id != toCategoryId) cat
                    else cat.copy(documents = cat.documents + moved.map { it.copy(sortOrder = cat.documents.size) }.let { additions ->
                        additions.mapIndexed { i, d -> d.copy(sortOrder = cat.documents.size + i) }
                    })
                })
            }.let { snap.copy(collections = it) }
        }
    }

    fun moveDocumentInCategory(collectionId: String, categoryId: String, docId: String, delta: Int) {
        mutate { snap ->
            snap.copy(collections = snap.collections.map { c ->
                if (c.id != collectionId) c
                else c.copy(categories = c.categories.map { cat ->
                    if (cat.id != categoryId) cat
                    else {
                        val list = cat.documents.toMutableList()
                        val from = list.indexOfFirst { it.id == docId }
                        val to = from + delta
                        if (from < 0 || to !in list.indices) cat
                        else {
                            val item = list.removeAt(from)
                            list.add(to, item)
                            cat.copy(documents = list)
                        }
                    }
                })
            })
        }
    }
}

/* ------------------------------------------------------------------ */
/* Read host (library -> categories -> documents -> reader/editor)     */
/* ------------------------------------------------------------------ */

private sealed interface ReadRoute {
    data object Library : ReadRoute
    data class Categories(val collectionId: String) : ReadRoute
    data class Documents(val collectionId: String, val categoryId: String) : ReadRoute
    data class Reader(val docId: String, val title: String, val collectionId: String, val categoryId: String) : ReadRoute
    data class HadithDetail(
        val collectionId: String,
        val categoryId: String,
        val docId: String,
        val chapterTitle: String,
        val hadithNumber: Int,
        val fromBrowse: Boolean
    ) : ReadRoute
    data class EditorDoc(val collectionId: String, val categoryId: String, val docId: String?) : ReadRoute
}

@Composable
fun ReadHost(
    time: Float,
    quranState: QuranHubState,
    tree: ContentTree?,
    treeLoading: Boolean,
    developerMode: Boolean,
    onRefreshTree: () -> Unit,
    onOpenQuran: () -> Unit,
    initialCollectionSlug: String?,
    onInitialHandled: () -> Unit,
    onPublished: (ContentTree) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repo = remember { ContentRepository(context) }
    val token = CloudSession.token
    var route by remember { mutableStateOf<ReadRoute>(ReadRoute.Library) }
    val admin = remember { AdminContentState(repo, scope) { tree -> onPublished(tree) } }
    var pendingUploadTarget by remember { mutableStateOf<Pair<String, String>?>(null) }
    var moveTarget by remember { mutableStateOf<Pair<Set<String>, String>?>(null) } // docIds + from collection

    val adminAuthToken = AdminSession.authToken
    val manageMode = developerMode && !admin.unavailable
    LaunchedEffect(developerMode, adminAuthToken, token) {
        if (developerMode) admin.load() else admin.reset()
    }

    // Sync server bookmarks when signed in (local bookmarks still work offline).
    LaunchedEffect(token) {
        if (!token.isNullOrBlank()) {
            withContext(Dispatchers.IO) { repo.fetchBookmarks(token) }
        }
    }

    // Home / Read card deep link into a collection.
    LaunchedEffect(initialCollectionSlug, tree, admin.working, manageMode) {
        val slug = initialCollectionSlug ?: return@LaunchedEffect
        if (slug == "hadith:random") {
            val entry = withContext(Dispatchers.IO) { repo.randomLocalHadith(BundledHadith.COLLECTION_SLUG) }
            if (entry != null) {
                route = ReadRoute.HadithDetail(
                    collectionId = "system:hadith",
                    categoryId = entry.categoryId,
                    docId = entry.docId,
                    chapterTitle = entry.chapterTitle,
                    hadithNumber = entry.number,
                    fromBrowse = true
                )
                onInitialHandled()
                return@LaunchedEffect
            }
        }
        val collections = if (manageMode && admin.working != null) {
            displayCollectionsFromDraft(admin.working)
        } else {
            displayCollectionsFromTree(tree)
        }
        val found = collections.firstOrNull { it.slug == slug }
        if (found != null) {
            route = ReadRoute.Categories(found.id)
            onInitialHandled()
        } else if (!treeLoading) {
            onInitialHandled()
        }
    }

    val mdPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        val target = pendingUploadTarget
        pendingUploadTarget = null
        if (uri == null || target == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) { readMarkdownFile(context, uri) }
            when {
                result == null -> toast(context, "Couldn't read that file")
                result.second.isBlank() -> toast(context, "That file is empty")
                result.second.length > 1024 * 1024 -> toast(context, "Please choose a Markdown file under 1 MB")
                else -> {
                    val (fileName, content) = result
                    val title = titleFromMarkdown(content, fileName)
                    admin.addDocument(target.first, target.second, title, content)
                    toast(context, "Added to draft · Save or Publish to apply")
                }
            }
        }
    }

    fun startUpload(collectionId: String, categoryId: String) {
        if (!manageMode || admin.working == null) {
            toast(context, "Enable Developer Mode to upload content")
            return
        }
        pendingUploadTarget = collectionId to categoryId
        mdPicker.launch(arrayOf("*/*"))
    }

    val collections = if (manageMode && admin.working != null) {
        displayCollectionsFromDraft(admin.working)
    } else {
        displayCollectionsFromTree(tree)
    }

    val content: @Composable () -> Unit = {
        AppBackdrop(time) {
            when (val current = route) {
                ReadRoute.Library -> LibraryScreen(
                    collections = collections,
                    loading = treeLoading && tree == null,
                    developerMode = manageMode,
                    admin = admin,
                    onOpenQuran = onOpenQuran,
                    onOpenCollection = { id -> route = ReadRoute.Categories(id) }
                )

                is ReadRoute.Categories -> {
                    val collection = collections.findForRoute(current.collectionId)
                    if (collection == null) {
                        LaunchedEffect(current.collectionId) { route = ReadRoute.Library }
                    } else {
                        LaunchedEffect(collection.id, current.collectionId) {
                            if (collection.id != current.collectionId) route = ReadRoute.Categories(collection.id)
                        }
                        if ((collection.slug == BundledHadith.COLLECTION_SLUG || collection.slug == "learn_islam") && !manageMode) {
                            HadithBrowseScreen(
                                collection = collection,
                                isHadith = collection.slug == BundledHadith.COLLECTION_SLUG,
                                repo = repo,
                                token = token,
                                onBack = { route = ReadRoute.Library },
                                onOpenChapter = { catId ->
                                    val category = collection.categories.firstOrNull { it.id == catId }
                                    val doc = category?.documents?.firstOrNull()
                                    if (category != null && doc != null) {
                                        route = ReadRoute.Reader(doc.id, doc.title, collection.id, category.id)
                                    }
                                },
                                onOpenHadith = { docId, categoryId, chapterTitle, number ->
                                    route = ReadRoute.HadithDetail(
                                        collectionId = collection.id,
                                        categoryId = categoryId,
                                        docId = docId,
                                        chapterTitle = chapterTitle,
                                        hadithNumber = number,
                                        fromBrowse = true
                                    )
                                }
                            )
                        } else {
                            CategoriesScreen(
                                collection = collection,
                                developerMode = manageMode,
                                admin = admin,
                                onBack = { route = ReadRoute.Library },
                                onOpenCategory = { catId ->
                                     val category = collection.categories.firstOrNull { it.id == catId }
                                     val doc = category?.documents?.firstOrNull()
                                     if (!manageMode && (collection.slug == BundledHadith.COLLECTION_SLUG || collection.slug == "learn_islam") && category != null && doc != null) {
                                         route = ReadRoute.Reader(doc.id, doc.title, collection.id, category.id)
                                     } else {
                                         route = ReadRoute.Documents(collection.id, catId)
                                     }
                                 },
                                onUpload = { catId -> startUpload(collection.id, catId) },
                                onAddDocument = { catId -> route = ReadRoute.EditorDoc(collection.id, catId, null) }
                            )
                        }
                    }
                }

                is ReadRoute.Documents -> {
                    val collection = collections.findForRoute(current.collectionId)
                    val category = collection?.categories?.firstOrNull { it.id == current.categoryId }
                    if (collection == null || category == null) {
                        LaunchedEffect(current.collectionId, current.categoryId) {
                            route = if (collection != null) ReadRoute.Categories(collection.id) else ReadRoute.Library
                        }
                    } else {
                        LaunchedEffect(collection.id, current.collectionId) {
                            if (collection.id != current.collectionId) {
                                route = ReadRoute.Documents(collection.id, category.id)
                            }
                        }
                        DocumentsScreen(
                            collection = collection,
                            category = category,
                            allCollections = collections,
                            repo = repo,
                            token = token,
                            developerMode = manageMode,
                            admin = admin,
                            onBack = { route = ReadRoute.Categories(collection.id) },
                            onOpenDocument = { doc ->
                                route = ReadRoute.Reader(doc.id, doc.title, collection.id, category.id)
                            },
                            onOpenHadith = { docId, number ->
                                route = ReadRoute.HadithDetail(
                                    collectionId = collection.id,
                                    categoryId = category.id,
                                    docId = docId,
                                    chapterTitle = category.title,
                                    hadithNumber = number,
                                    fromBrowse = false
                                )
                            },
                            onEditDocument = { doc ->
                                route = ReadRoute.EditorDoc(collection.id, category.id, doc.id)
                            },
                            onUpload = { startUpload(collection.id, category.id) },
                            onRequestMove = { docIds -> moveTarget = docIds to collection.id }
                        )
                    }
                }

                is ReadRoute.Reader -> {
                    val routeCollection = collections.findForRoute(current.collectionId)
                    val draftDoc = if (manageMode) {
                        admin.working?.collections?.find { it.id == current.collectionId }
                            ?.categories?.find { it.id == current.categoryId }
                            ?.documents?.find { it.id == current.docId }
                    } else null
                    MarkdownReaderScreen(
                        docId = current.docId,
                        initialTitle = draftDoc?.title ?: current.title,
                        repo = repo,
                        token = token,
                        onBack = {
                            val slug = routeCollection?.slug
                            route = if (slug == BundledHadith.COLLECTION_SLUG || slug == "learn_islam") {
                                ReadRoute.Categories(current.collectionId)
                            } else {
                                ReadRoute.Documents(current.collectionId, current.categoryId)
                            }
                        },
                        initialContent = if (manageMode && admin.working != null) draftDoc?.content else null,
                        draftCategoryTitle = routeCollection?.categories?.firstOrNull { it.id == current.categoryId }?.title ?: "",
                        draftCollectionTitle = routeCollection?.title ?: ""
                    )
                }

                is ReadRoute.HadithDetail -> {
                    val chapterTitle = collections.findForRoute(current.collectionId)
                        ?.categories?.firstOrNull { it.id == current.categoryId }?.title
                        ?: current.chapterTitle
                    HadithDetailScreen(
                        docId = current.docId,
                        chapterTitle = chapterTitle,
                        hadithNumber = current.hadithNumber,
                        repo = repo,
                        token = token,
                        onBack = {
                            route = if (current.fromBrowse) ReadRoute.Categories(current.collectionId)
                            else ReadRoute.Documents(current.collectionId, current.categoryId)
                        },
                        onOpenHadith = { nextDocId, nextNumber, nextCategoryId, nextChapterTitle ->
                            route = ReadRoute.HadithDetail(
                                collectionId = current.collectionId,
                                categoryId = nextCategoryId.ifBlank { current.categoryId },
                                docId = nextDocId,
                                chapterTitle = nextChapterTitle,
                                hadithNumber = nextNumber,
                                fromBrowse = true
                            )
                        },
                    )
                }

                is ReadRoute.EditorDoc -> {
                    val working = admin.working
                    val existingDoc = working?.collections?.find { it.id == current.collectionId }
                        ?.categories?.find { it.id == current.categoryId }
                        ?.documents?.find { it.id == current.docId }
                    MarkdownEditorScreen(
                        initialTitle = existingDoc?.title ?: "",
                        initialContent = existingDoc?.content ?: "",
                        onCancel = { route = ReadRoute.Documents(current.collectionId, current.categoryId) },
                        onSave = { title, content ->
                            if (current.docId == null) {
                                admin.addDocument(current.collectionId, current.categoryId, title, content)
                            } else {
                                admin.updateDocument(current.collectionId, current.categoryId, current.docId, title, content)
                            }
                            toast(context, "Saved to draft · Publish to apply")
                            route = ReadRoute.Documents(current.collectionId, current.categoryId)
                        }
                    )
                }
            }

            // Destination picker for moving selected documents within the pending draft.
            moveTarget?.let { (docIds, fromCollectionId) ->
                val snapshot = admin.working
                if (snapshot == null) {
                    moveTarget = null
                } else {
                    MoveTargetDialog(
                        snapshot = snapshot,
                        count = docIds.size,
                        onDismiss = { moveTarget = null },
                        onConfirm = { toCollectionId, toCategoryId ->
                            admin.moveDocuments(docIds, toCollectionId, toCategoryId)
                            moveTarget = null
                            val targetName = snapshot.collections.firstOrNull { it.id == toCollectionId }
                                ?.categories?.firstOrNull { it.id == toCategoryId }?.title
                            toast(context, "Moved to ${targetName ?: "category"} · pending publish")
                            if (route is ReadRoute.Documents && (route as ReadRoute.Documents).collectionId == fromCollectionId) {
                                // Stay in the current category; moved docs disappear there.
                            }
                        }
                    )
                }
            }
        }
    }
    content()
}

private fun readMarkdownFile(context: Context, uri: Uri): Pair<String, String>? = runCatching {
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: return null
    val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.ifBlank { "document.md" } ?: "document.md"
    name to bytes.decodeToString()
}.getOrNull()

/* ------------------------------------------------------------------ */
/* Shared header + admin bar                                           */
/* ------------------------------------------------------------------ */

@Composable
private fun ScreenHeader(
    title: String,
    onBack: (() -> Unit)? = null,
    actions: @Composable () -> Unit = {}
) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = if (onBack != null) 4.dp else 22.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
            }
        }
        Text(
            title,
            fontSize = 24.sp,
            color = SafinaInk,
            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        actions()
    }
}

@Composable
private fun AdminDraftBar(admin: AdminContentState) {
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SafinaField)
            .border(1.dp, SafinaBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 10.dp)
    ) {
        if (admin.working == null) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    when {
                        admin.loading -> "Loading admin workspace…"
                        admin.error != null -> admin.error ?: "Couldn't load admin workspace"
                        else -> "Preparing admin workspace…"
                    },
                    fontSize = 12.5.sp,
                    lineHeight = 17.sp,
                    color = if (admin.error != null) Color(0xFFB06A5C) else SafinaMuted,
                    modifier = Modifier.weight(1f)
                )
                if (admin.error != null) {
                    TextButton(onClick = { admin.load() }, enabled = !admin.loading) {
                        Text("Reload", fontSize = 12.5.sp, color = SafinaAccent, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            return@Column
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            val status = when {
                admin.busy -> "Working…"
                admin.dirty -> "Unsaved changes"
                admin.revision != null -> "Draft saved (not published)"
                else -> "Published content"
            }
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            admin.dirty -> SafinaWarm
                            admin.revision != null -> SafinaAccent
                            else -> SafinaMuted.copy(alpha = 0.5f)
                        }
                    )
            )
            Spacer(Modifier.width(8.dp))
            Text(status, fontSize = 12.5.sp, color = SafinaInk, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
            if (admin.loading) Text("Loading…", fontSize = 12.sp, color = SafinaMuted)
            else {
                TextButton(onClick = { admin.saveDraft() }, enabled = !admin.busy) {
                    Text("Save", fontSize = 13.sp, color = SafinaAccent, fontWeight = FontWeight.Medium)
                }
                TextButton(onClick = { admin.publish() }, enabled = !admin.busy) {
                    Text("Publish", fontSize = 13.sp, color = SafinaAccent, fontWeight = FontWeight.SemiBold)
                }
                TextButton(onClick = { admin.discard() }, enabled = !admin.busy) {
                    Text("Discard", fontSize = 12.5.sp, color = SafinaMuted)
                }
            }
        }
        admin.message?.let { Text(it, fontSize = 12.sp, color = SafinaAccent, modifier = Modifier.padding(top = 2.dp)) }
        admin.error?.let { err ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(err, fontSize = 12.sp, color = Color(0xFFB06A5C), modifier = Modifier.weight(1f))
                TextButton(onClick = { admin.load() }) { Text("Reload", fontSize = 12.sp, color = SafinaAccent) }
            }
        }
    }
}

/** Plain rectangular collection/category card (no gradient or decorative art). */
@Composable
private fun RectCollectionCard(
    title: String,
    subtitle: String,
    onClick: () -> Unit
) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(SafinaSurface)
            .border(1.dp, SafinaBorder, RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                title,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                color = SafinaInk,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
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
    }
}

@Composable
private fun AdminActionButton(
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    danger: Boolean = false
) {
    Box(
        modifier
            .heightIn(min = 42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SafinaField)
            .border(1.dp, SafinaBorder, RoundedCornerShape(12.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            color = when {
                !enabled -> SafinaMuted.copy(alpha = 0.5f)
                danger -> Color(0xFFB06A5C)
                else -> SafinaInk
            },
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SearchInput(query: String, placeholder: String, onQuery: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(SafinaField)
            .border(1.dp, SafinaBorder, RoundedCornerShape(16.dp))
            .padding(horizontal = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = SafinaMuted, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(9.dp))
        Box(Modifier.weight(1f)) {
            if (query.isEmpty()) Text(placeholder, fontSize = 13.sp, color = SafinaMuted.copy(alpha = 0.75f))
            BasicTextField(
                value = query,
                onValueChange = onQuery,
                singleLine = true,
                cursorBrush = SolidColor(SafinaAccent),
                textStyle = TextStyle(fontSize = 13.5.sp, color = SafinaInk),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (query.isNotEmpty()) {
            Text(
                "Clear",
                fontSize = 11.sp,
                color = SafinaAccent,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .clickable { onQuery("") }
                    .padding(horizontal = 5.dp, vertical = 4.dp)
            )
        }
    }
}

/* ------------------------------------------------------------------ */
/* Library                                                             */
/* ------------------------------------------------------------------ */

@Composable
private fun LibraryScreen(
    collections: List<DisplayCollection>,
    loading: Boolean,
    developerMode: Boolean,
    admin: AdminContentState,
    onOpenQuran: () -> Unit,
    onOpenCollection: (String) -> Unit
) {
    var newCollectionOpen by remember { mutableStateOf(false) }
    var editCollection by remember { mutableStateOf<DisplayCollection?>(null) }
    var deleteCollection by remember { mutableStateOf<DisplayCollection?>(null) }
    val isAdmin = developerMode && admin.working != null
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = "Read") {
            if (developerMode) {
                TextButton(
                    onClick = { newCollectionOpen = true },
                    enabled = isAdmin
                ) {
                    Icon(
                        Icons.Filled.Add,
                        contentDescription = null,
                        tint = if (isAdmin) SafinaAccent else SafinaMuted.copy(alpha = 0.5f),
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(4.dp))
                    Text(
                        "New collection",
                        fontSize = 13.sp,
                        color = if (isAdmin) SafinaAccent else SafinaMuted.copy(alpha = 0.5f),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
        if (developerMode) AdminDraftBar(admin)
        if (loading) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading library…", fontSize = 13.sp, color = SafinaMuted)
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 20.dp, end = 20.dp, top = 8.dp, bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                item(key = "quran") {
                    RectCollectionCard(
                        title = "Quran",
                        subtitle = "The Noble Quran"
                    ) { onOpenQuran() }
                }
                items(collections, key = { it.id }) { collection ->
                    Column {
                        RectCollectionCard(
                            title = collection.title,
                            subtitle = collection.description.ifBlank {
                                if (collection.categories.isEmpty()) "No categories yet"
                                else "${collection.categories.size} categor${if (collection.categories.size == 1) "y" else "ies"}"
                            }
                        ) { onOpenCollection(collection.id) }
                        if (isAdmin) {
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                AdminActionButton("Edit", onClick = { editCollection = collection }, modifier = Modifier.weight(1f))
                                AdminActionButton("Move up", onClick = { admin.moveCollection(collection.id, -1) }, modifier = Modifier.weight(1f))
                                AdminActionButton("Move down", onClick = { admin.moveCollection(collection.id, 1) }, modifier = Modifier.weight(1f))
                                if (!collection.isSystem) {
                                    AdminActionButton("Delete", onClick = { deleteCollection = collection }, modifier = Modifier.weight(1f), danger = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (newCollectionOpen) {
        TextEntryDialog(
            title = "New collection",
            fields = listOf("Title" to "", "Description (optional)" to ""),
            confirmLabel = "Create",
            onDismiss = { newCollectionOpen = false },
            onConfirm = { values ->
                if (values[0].isNotBlank()) {
                    admin.addCollection(values[0].trim(), values[1].trim())
                    newCollectionOpen = false
                }
            }
        )
    }
    editCollection?.let { col ->
        TextEntryDialog(
            title = "Edit collection",
            fields = listOf("Title" to col.title, "Description (optional)" to col.description),
            confirmLabel = "Save",
            onDismiss = { editCollection = null },
            onConfirm = { values ->
                if (values[0].isNotBlank()) {
                    admin.renameCollection(col.id, values[0].trim(), values[1].trim())
                    editCollection = null
                }
            }
        )
    }
    deleteCollection?.let { col ->
        AlertDialog(
            onDismissRequest = { deleteCollection = null },
            title = { Text("Delete this collection?") },
            text = { Text("“${col.title}” and all its categories and documents will be removed from the draft.") },
            confirmButton = {
                TextButton(onClick = {
                    admin.deleteCollection(col.id)
                    deleteCollection = null
                }) { Text("Delete", color = Color(0xFFB06A5C)) }
            },
            dismissButton = { TextButton(onClick = { deleteCollection = null }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun CollectionMenuButton(
    collection: DisplayCollection,
    onEdit: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit,
    onDelete: () -> Unit
) {
    var open by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    Box {
        Box(
            Modifier
                .padding(10.dp)
                .size(34.dp)
                .clip(CircleShape)
                .background(Color(0xFF0B100C).copy(alpha = 0.35f))
                .border(1.dp, Color.White.copy(alpha = 0.28f), CircleShape)
                .clickable { open = true },
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.MoreVert, contentDescription = "Manage", tint = Color(0xFFFDFBF3), modifier = Modifier.size(18.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }, containerColor = SafinaSurface) {
            DropdownMenuItem(text = { Text("Edit", fontSize = 13.sp) }, onClick = { open = false; onEdit() })
            DropdownMenuItem(text = { Text("Move up", fontSize = 13.sp) }, onClick = { open = false; onMoveUp() })
            DropdownMenuItem(text = { Text("Move down", fontSize = 13.sp) }, onClick = { open = false; onMoveDown() })
            if (!collection.isSystem) {
                DropdownMenuItem(
                    text = { Text("Delete", fontSize = 13.sp, color = Color(0xFFB06A5C)) },
                    onClick = { open = false; confirmDelete = true }
                )
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this collection?") },
            text = { Text("“${collection.title}” and all its categories and documents will be removed from the draft.") },
            confirmButton = {
                TextButton(onClick = { confirmDelete = false; onDelete() }) {
                    Text("Delete", color = Color(0xFFB06A5C))
                }
            },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("Cancel") } }
        )
    }
}

/* ------------------------------------------------------------------ */
/* Categories                                                          */
/* ------------------------------------------------------------------ */

@Composable
private fun CategoriesScreen(
    collection: DisplayCollection,
    developerMode: Boolean,
    admin: AdminContentState,
    onBack: () -> Unit,
    onOpenCategory: (String) -> Unit,
    onUpload: (categoryId: String) -> Unit,
    onAddDocument: (categoryId: String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var newCategoryOpen by remember { mutableStateOf(false) }
    var editCategory by remember { mutableStateOf<DisplayCategory?>(null) }
    var deleteCategory by remember { mutableStateOf<DisplayCategory?>(null) }
    val isAdmin = developerMode && admin.working != null
    BackHandler { onBack() }

    val visible = remember(collection.categories, query) {
        val needle = query.trim()
        if (needle.isEmpty()) collection.categories
        else collection.categories.filter {
            it.title.contains(needle, ignoreCase = true) || it.description.contains(needle, ignoreCase = true)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = collection.title, onBack = onBack)
        if (developerMode) AdminDraftBar(admin)
        if (developerMode) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AdminActionButton(
                    label = "Create category",
                    onClick = { newCategoryOpen = true },
                    modifier = Modifier.weight(1f),
                    enabled = isAdmin
                )
            }
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            SearchInput(query, "Search ${collection.title} categories", onQuery = { query = it })
        }
        if (visible.isEmpty()) {
            Column(
                Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    if (collection.categories.isEmpty()) "No categories yet" else "Nothing matches",
                    fontSize = 18.sp, color = SafinaInk, fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (isAdmin && collection.categories.isEmpty()) {
                        "Create the first category to begin adding Markdown documents."
                    } else if (isAdmin) {
                        "Try another word, or create a new category above."
                    } else if (collection.categories.isEmpty()) {
                        "Categories will appear here once they are published."
                    } else {
                        "Try a different search word."
                    },
                    fontSize = 13.sp, color = SafinaMuted,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 19.sp
                )
                if (isAdmin && collection.categories.isEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    AdminActionButton("Create first category", onClick = { newCategoryOpen = true })
                }
            }
        } else {
            LazyColumn(
                Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 20.dp, end = 20.dp, top = 6.dp, bottom = 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(visible, key = { it.id }) { category ->
                    Column {
                        RectCollectionCard(
                            title = category.title,
                            subtitle = category.description.ifBlank {
                                if (category.documents.isEmpty()) "No documents yet"
                                else "${category.documents.size} document${if (category.documents.size == 1) "" else "s"}"
                            }
                        ) { onOpenCategory(category.id) }
                        if (isAdmin) {
                            Column(
                                Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AdminActionButton("Upload .md", onClick = { onUpload(category.id) }, modifier = Modifier.weight(1f))
                                    AdminActionButton("Add empty", onClick = { onAddDocument(category.id) }, modifier = Modifier.weight(1f))
                                    AdminActionButton("Edit", onClick = { editCategory = category }, modifier = Modifier.weight(1f))
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    AdminActionButton("Move up", onClick = { admin.moveCategory(collection.id, category.id, -1) }, modifier = Modifier.weight(1f))
                                    AdminActionButton("Move down", onClick = { admin.moveCategory(collection.id, category.id, 1) }, modifier = Modifier.weight(1f))
                                    AdminActionButton("Delete", onClick = { deleteCategory = category }, modifier = Modifier.weight(1f), danger = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (newCategoryOpen) {
        TextEntryDialog(
            title = "New category",
            fields = listOf("Title" to "", "Description (optional)" to ""),
            confirmLabel = "Create",
            onDismiss = { newCategoryOpen = false },
            onConfirm = { values ->
                if (values[0].isNotBlank()) {
                    admin.addCategory(collection.id, values[0].trim(), values[1].trim())
                    newCategoryOpen = false
                }
            }
        )
    }
    editCategory?.let { cat ->
        TextEntryDialog(
            title = "Edit category",
            fields = listOf("Title" to cat.title, "Description (optional)" to cat.description),
            confirmLabel = "Save",
            onDismiss = { editCategory = null },
            onConfirm = { values ->
                if (values[0].isNotBlank()) {
                    admin.updateCategory(collection.id, cat.id, values[0].trim(), values[1].trim())
                    editCategory = null
                }
            }
        )
    }
    deleteCategory?.let { cat ->
        AlertDialog(
            onDismissRequest = { deleteCategory = null },
            title = { Text("Delete this category?") },
            text = { Text("“${cat.title}” and its ${cat.documents.size} document(s) will be removed from the draft.") },
            confirmButton = {
                TextButton(onClick = {
                    admin.deleteCategory(collection.id, cat.id)
                    deleteCategory = null
                }) { Text("Delete", color = Color(0xFFB06A5C)) }
            },
            dismissButton = { TextButton(onClick = { deleteCategory = null }) { Text("Cancel") } }
        )
    }
}

/* ------------------------------------------------------------------ */
/* Hadith browse: small chapter cards + global search/bookmarks        */
/* ------------------------------------------------------------------ */

private enum class HadithBrowseTab(val label: String) {
    CHAPTERS("Chapters"),
    BOOKMARKS("Bookmarks"),
    SEARCH("Search")
}

private fun HadithCatalogItem.matches(query: String): Boolean =
    chapterTitle.contains(query, ignoreCase = true) ||
        "Hadith $number".contains(query, ignoreCase = true) ||
        excerpt.contains(query, ignoreCase = true) ||
        plainText.contains(query, ignoreCase = true)

@Composable
private fun HadithBrowseScreen(
    collection: DisplayCollection,
    isHadith: Boolean,
    repo: ContentRepository,
    token: String?,
    onBack: () -> Unit,
    onOpenChapter: (String) -> Unit,
    onOpenHadith: (docId: String, categoryId: String, chapterTitle: String, number: Int) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember { mutableStateOf(HadithBrowseTab.CHAPTERS) }
    var query by remember { mutableStateOf("") }
    var catalog by remember { mutableStateOf<List<HadithCatalogItem>?>(null) }
    var loading by remember { mutableStateOf(false) }
    var bookmarksRefresh by remember { mutableIntStateOf(0) }
    BackHandler { onBack() }

    LaunchedEffect(collection.id, collection.categories, tab) {
        if (tab == HadithBrowseTab.CHAPTERS) {
            loading = false
            return@LaunchedEffect
        }
        loading = true
        catalog = withContext(Dispatchers.IO) { loadHadithCatalog(collection, repo, token) }
        loading = false
    }

    val needle = query.trim()
    val chapters = remember(collection.categories, needle) {
        if (needle.isEmpty()) collection.categories
        else collection.categories.filter {
            it.title.contains(needle, ignoreCase = true) ||
                it.description.contains(needle, ignoreCase = true)
        }
    }
    val counts = remember(catalog, collection.categories) {
        val metadataCounts: Map<String, Int> = collection.categories.associate { category: DisplayCategory ->
            category.id to category.documents.sumOf { doc: DisplayDoc -> doc.entryCount }
        }
        if (metadataCounts.values.any { it > 0 }) metadataCounts
        else catalog?.groupingBy { it.categoryId }?.eachCount() ?: emptyMap()
    }
    val bookmarkedItems = remember(catalog, bookmarksRefresh, needle) {
        (catalog ?: emptyList())
            .filter { repo.isHadithBookmarked(it.docId, it.number) }
            .filter { needle.isEmpty() || it.matches(needle) }
    }
    val searchItems = remember(catalog, needle) {
        if (needle.isEmpty()) emptyList()
        else (catalog ?: emptyList()).filter { it.matches(needle) }
    }

    Column(Modifier.fillMaxSize()) {
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(start = 4.dp, end = 14.dp, top = 12.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
            }
            Row(
                Modifier.weight(1f),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                HadithBrowseTab.entries.forEach { t ->
                    val active = t == tab
                    Box(
                        Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(50))
                            .background(if (active) SafinaAccent.copy(alpha = 0.16f) else SafinaField)
                            .border(1.dp, if (active) SafinaAccent.copy(alpha = 0.45f) else SafinaBorder, RoundedCornerShape(50))
                            .clickable {
                                tab = t
                                query = ""
                            }
                            .padding(vertical = 9.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            t.label,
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

        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            SearchInput(
                query = query,
                placeholder = when (tab) {
                    HadithBrowseTab.CHAPTERS -> "Search chapters"
                    HadithBrowseTab.BOOKMARKS -> "Filter bookmarks"
                    HadithBrowseTab.SEARCH -> "Search all Ahadith"
                },
                onQuery = { query = it }
            )
        }

        SmalledInfoLine(
            when (tab) {
                HadithBrowseTab.CHAPTERS -> "${chapters.size} chapter${if (chapters.size == 1) "" else "s"}"
                HadithBrowseTab.BOOKMARKS -> when {
                    loading -> "Loading Ahadith…"
                    bookmarkedItems.isEmpty() && needle.isEmpty() -> "No bookmarked Ahadith yet. Tap Bookmark in a Hadith to save it here."
                    bookmarkedItems.isEmpty() -> "No bookmarks match"
                    else -> "${bookmarkedItems.size} bookmarked Hadith${if (bookmarkedItems.size == 1) "" else "s"}"
                }
                HadithBrowseTab.SEARCH -> when {
                    loading -> "Loading Ahadith…"
                    needle.isEmpty() -> "Type above to search all Ahadith"
                    searchItems.isEmpty() -> "No results found"
                    else -> "${searchItems.size} result${if (searchItems.size == 1) "" else "s"}"
                }
            }
        )

        when (tab) {
            HadithBrowseTab.CHAPTERS -> {
                if (chapters.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No chapters match", fontSize = 13.sp, color = SafinaMuted)
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp, end = 20.dp, top = 2.dp, bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        itemsIndexed(chapters, key = { _, category -> category.id }) { index, category ->
                            val chapterDoc = category.documents.firstOrNull()
                            HadithChapterRow(
                                number = index + 1,
                                title = category.title,
                                subtitle = if (isHadith) {
                                    counts[category.id]?.let { "$it Ahadith" }
                                        ?: if (category.documents.isEmpty()) "No documents yet" else "Ahadith"
                                } else {
                                    when (category.documents.size) {
                                        0 -> "No articles yet"
                                        1 -> category.documents.first().excerpt.ifBlank { "Article" }
                                        else -> "${category.documents.size} articles"
                                    }
                                },
                                bookmarked = chapterDoc?.let { repo.isBookmarked(it.id) } == true,
                                onToggleBookmark = {
                                    if (chapterDoc != null) {
                                        scope.launch {
                                            repo.setBookmarked(chapterDoc.id, !repo.isBookmarked(chapterDoc.id), token)
                                            bookmarksRefresh++
                                        }
                                    }
                                }
                            ) { onOpenChapter(category.id) }
                        }
                    }
                }
            }
            HadithBrowseTab.BOOKMARKS -> {
                if (loading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Loading Ahadith…", fontSize = 13.sp, color = SafinaMuted)
                    }
                } else {
                    LazyColumn(
                        Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp, end = 20.dp, top = 2.dp, bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(bookmarkedItems) { item ->
                            HadithResultRow(
                                item = item,
                                bookmarked = true,
                                onClick = { onOpenHadith(item.docId, item.categoryId, item.chapterTitle, item.number) },
                                onToggleBookmark = {
                                    repo.setHadithBookmarked(item.docId, item.number, false)
                                    bookmarksRefresh++
                                    toast(context, "Bookmark removed")
                                }
                            )
                        }
                    }
                }
            }
            HadithBrowseTab.SEARCH -> {
                when {
                    loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Loading Ahadith…", fontSize = 13.sp, color = SafinaMuted)
                    }
                    needle.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("Search all Ahadith by text, chapter or number", fontSize = 13.sp, color = SafinaMuted)
                    }
                    searchItems.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No results found", fontSize = 13.sp, color = SafinaMuted)
                    }
                    else -> LazyColumn(
                        Modifier.fillMaxSize().navigationBarsPadding(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 20.dp, end = 20.dp, top = 2.dp, bottom = 24.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        items(searchItems) { item ->
                            var marked by remember(item.docId, item.number) {
                                mutableStateOf(repo.isHadithBookmarked(item.docId, item.number))
                            }
                            HadithResultRow(
                                item = item,
                                bookmarked = marked,
                                onClick = { onOpenHadith(item.docId, item.categoryId, item.chapterTitle, item.number) },
                                onToggleBookmark = {
                                    val next = !marked
                                    repo.setHadithBookmarked(item.docId, item.number, next)
                                    marked = next
                                    toast(context, if (next) "Hadith bookmarked" else "Bookmark removed")
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HadithChapterRow(
    number: Int,
    title: String,
    subtitle: String,
    bookmarked: Boolean,
    onToggleBookmark: () -> Unit,
    onClick: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SafinaSurface.copy(alpha = 0.82f))
            .border(1.dp, SafinaBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SafinaField),
            contentAlignment = Alignment.Center
        ) {
            Text(
                number.toString().padStart(2, '0'),
                fontSize = 12.sp,
                color = SafinaInk,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 14.5.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    fontSize = 11.5.sp,
                    color = SafinaMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        IconButton(onClick = onToggleBookmark) {
            Icon(
                if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark chapter",
                tint = if (bookmarked) SafinaAccent else SafinaMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

@Composable
private fun HadithResultRow(
    item: HadithCatalogItem,
    bookmarked: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(SafinaSurface.copy(alpha = 0.82f))
            .border(1.dp, SafinaBorder, RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 4.dp, top = 11.dp, bottom = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                "Hadith ${item.number}",
                fontSize = 14.5.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium
            )
            Spacer(Modifier.height(3.dp))
            Text(
                item.excerpt,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = SafinaMuted,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(4.dp))
            Text(
                item.chapterTitle.uppercase(),
                fontSize = 8.5.sp,
                color = SafinaMuted,
                letterSpacing = 1.4.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(onClick = onToggleBookmark) {
            Icon(
                if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
                tint = if (bookmarked) SafinaAccent else SafinaMuted,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}

/* ------------------------------------------------------------------ */
/* Documents (category documents / bookmarks / search)                 */
/* ------------------------------------------------------------------ */

private enum class DocTab(val label: String) { Documents("Documents"), Bookmarks("Bookmarks"), Search("Search") }

@Composable
private fun DocumentsScreen(
    collection: DisplayCollection,
    category: DisplayCategory,
    allCollections: List<DisplayCollection>,
    repo: ContentRepository,
    token: String?,
    developerMode: Boolean,
    admin: AdminContentState,
    onBack: () -> Unit,
    onOpenDocument: (DisplayDoc) -> Unit,
    onOpenHadith: (docId: String, number: Int) -> Unit,
    onEditDocument: (DisplayDoc) -> Unit,
    onUpload: () -> Unit,
    onRequestMove: (Set<String>) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var tab by remember(category.id) { mutableStateOf(DocTab.Documents) }
    var query by remember(category.id) { mutableStateOf("") }
    var selectionMode by remember(category.id) { mutableStateOf(false) }
    var selected by remember(category.id) { mutableStateOf<Set<String>>(emptySet()) }
    var deleteTarget by remember { mutableStateOf<DisplayDoc?>(null) }
    var bookmarksRefresh by remember { mutableIntStateOf(0) }
    var confirmBulkDelete by remember { mutableStateOf(false) }
    BackHandler {
        if (selectionMode) {
            selectionMode = false
            selected = emptySet()
        } else onBack()
    }

    val isAdmin = developerMode && admin.working != null
    val virtualSource = if (collection.slug == BundledHadith.COLLECTION_SLUG) category.documents.singleOrNull() else null
    val virtualMode = virtualSource != null
    var hadithDocs by remember(category.id, collection.id) { mutableStateOf<List<DisplayDoc>?>(null) }
    var hadithLoading by remember(category.id, collection.id) { mutableStateOf(false) }

    fun virtualTarget(doc: DisplayDoc): Pair<String, Int>? {
        val marker = "#hadith-"
        val idx = doc.id.indexOf(marker)
        if (idx <= 0) return null
        val number = doc.id.substring(idx + marker.length).toIntOrNull() ?: return null
        return doc.id.substring(0, idx) to number
    }

    LaunchedEffect(virtualSource?.id, category.id, collection.id) {
        val source = virtualSource
        if (source == null) {
            hadithDocs = null
            hadithLoading = false
            return@LaunchedEffect
        }
        hadithLoading = true
        try {
            val content = withContext(Dispatchers.IO) { repo.fetchDocument(source.id, token).content }
            val items = withContext(Dispatchers.Default) { parseHadithItems(content) }
            hadithDocs = items.map { hadith ->
                DisplayDoc(
                    id = "${source.id}#hadith-${hadith.number}",
                    title = "Hadith ${hadith.number}",
                    excerpt = hadith.excerpt,
                    sortOrder = hadith.number,
                    categoryId = category.id,
                    categoryTitle = category.title,
                    collectionId = collection.id,
                    collectionTitle = collection.title
                )
            }
        } catch (_: Exception) {
            hadithDocs = emptyList()
        } finally {
            hadithLoading = false
        }
    }

    val allNormalDocs = remember(collection.categories) { collection.categories.flatMap { it.documents } }
    val allInCollection = if (virtualMode) hadithDocs ?: emptyList() else allNormalDocs
    val baseDocs: List<DisplayDoc> = when (tab) {
        DocTab.Documents -> if (virtualMode) hadithDocs ?: emptyList() else category.documents
        DocTab.Bookmarks -> {
            // recompute when local bookmark set changes
            @Suppress("UNUSED_EXPRESSION") bookmarksRefresh
            if (virtualMode) {
                (hadithDocs ?: emptyList()).filter { doc ->
                    virtualTarget(doc)?.let { (src, number) -> repo.isHadithBookmarked(src, number) } == true
                }
            } else allInCollection.filter { repo.isBookmarked(it.id) }
        }
        DocTab.Search -> allInCollection
    }
    val visible = remember(baseDocs, query, tab, bookmarksRefresh) {
        val needle = query.trim()
        when {
            tab == DocTab.Search && needle.isEmpty() -> emptyList()
            needle.isEmpty() -> baseDocs
            else -> baseDocs.filter {
                it.title.contains(needle, ignoreCase = true) ||
                    it.excerpt.contains(needle, ignoreCase = true) ||
                    it.categoryTitle.contains(needle, ignoreCase = true)
            }
        }
    }

    Box(Modifier.fillMaxSize()) {
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(title = category.title, onBack = onBack) {
            if (isAdmin) {
                if (!virtualMode && !selectionMode && tab == DocTab.Documents) {
                    TextButton(onClick = { selectionMode = true; selected = emptySet() }) {
                        Text("Select", fontSize = 12.5.sp, color = SafinaInk)
                    }
                }
                TextButton(onClick = onUpload) {
                    Text("Upload .md", fontSize = 13.sp, color = SafinaAccent, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        if (developerMode) AdminDraftBar(admin)

        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DocTab.entries.forEach { t ->
                val label = if (t == DocTab.Documents) collection.title else t.label
                val active = t == tab
                Box(
                    Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(50))
                        .background(if (active) SafinaAccent.copy(alpha = 0.16f) else SafinaField)
                        .border(1.dp, if (active) SafinaAccent.copy(alpha = 0.45f) else SafinaBorder, RoundedCornerShape(50))
                        .clickable {
                            tab = t
                            query = ""
                            selectionMode = false
                            selected = emptySet()
                        }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        label,
                        fontSize = 12.sp,
                        color = if (active) SafinaAccent else SafinaMuted,
                        fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            SearchInput(
                query = query,
                placeholder = when (tab) {
                    DocTab.Documents -> if (virtualMode) "Search Ahadith" else "Search ${category.title}"
                    DocTab.Bookmarks -> "Filter bookmarks"
                    DocTab.Search -> if (virtualMode) "Search Ahadith" else "Search ${collection.title}"
                },
                onQuery = { query = it }
            )
        }

        SmalledInfoLine(
            when {
                hadithLoading -> "Loading Ahadith…"
                tab == DocTab.Search && query.isBlank() -> if (virtualMode) "Type above to search Ahadith" else "Type above to search ${collection.title}"
                visible.isEmpty() && tab == DocTab.Bookmarks -> if (virtualMode) "No bookmarked Ahadith yet. Tap Bookmark in a Hadith to save it here." else "No bookmarks yet. Tap the star on a document to save it here."
                visible.isEmpty() && tab == DocTab.Search -> "No results found"
                visible.isEmpty() && query.isNotBlank() -> if (virtualMode) "No Ahadith match" else "No documents match"
                visible.isEmpty() -> if (virtualMode) "No Ahadith found in this chapter." else if (isAdmin) "No documents yet · tap Upload .md to add Markdown" else "No documents published in this category yet."
                else -> if (virtualMode) "${visible.size} Hadith${if (visible.size == 1) "" else "s"}" else "${visible.size} document${if (visible.size == 1) "" else "s"}"
            }
        )

        LazyColumn(
            Modifier.fillMaxSize().weight(1f),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                start = 20.dp, end = 20.dp, top = 2.dp, bottom = if (selectionMode) 96.dp else 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(visible, key = { _, doc -> doc.id }) { index, doc ->
                val virtual = virtualTarget(doc)
                val sourceId = virtual?.first
                val hadithNumber = virtual?.second
                val bookmarked = if (virtual != null) repo.isHadithBookmarked(sourceId!!, hadithNumber!!) else repo.isBookmarked(doc.id)
                val isSelected = doc.id in selected
                DocumentCard(
                    index = hadithNumber ?: (index + 1),
                    doc = doc,
                    showCategory = if (virtual != null) tab != DocTab.Documents else tab != DocTab.Documents && doc.categoryId != category.id,
                    bookmarked = bookmarked,
                    isAdmin = isAdmin && virtual == null,
                    selectionMode = selectionMode && tab == DocTab.Documents && virtual == null,
                    selected = isSelected,
                    onClick = {
                        if (selectionMode && virtual == null) {
                            selected = if (isSelected) selected - doc.id else selected + doc.id
                        } else if (virtual != null) {
                            onOpenHadith(sourceId!!, hadithNumber!!)
                        } else {
                            onOpenDocument(doc)
                        }
                    },
                    onToggleBookmark = {
                        if (virtual != null) {
                            val next = !repo.isHadithBookmarked(sourceId!!, hadithNumber!!)
                            repo.setHadithBookmarked(sourceId!!, hadithNumber!!, next)
                            bookmarksRefresh++
                            toast(context, if (next) "Hadith bookmarked" else "Bookmark removed")
                        } else {
                            scope.launch {
                                val next = !repo.isBookmarked(doc.id)
                                repo.setBookmarked(doc.id, next, token)
                                bookmarksRefresh++
                                toast(context, if (next) "Bookmarked" else "Bookmark removed")
                            }
                        }
                    },
                    onEdit = { onEditDocument(doc) },
                    onDelete = { deleteTarget = doc },
                    onMove = { onRequestMove(setOf(doc.id)) },
                    onMoveUp = {
                        // reorder within the currently displayed category in the draft
                        val working = admin.working
                        if (working != null) {
                            admin.moveDocumentInCategory(collection.id, category.id, doc.id, -1)
                        }
                    },
                    onMoveDown = {
                        if (admin.working != null) {
                            admin.moveDocumentInCategory(collection.id, category.id, doc.id, 1)
                        }
                    }
                )
            }
        }
    }

    // Admin multi-select batch move/delete bar.
    if (selectionMode) {
        Row(
            Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(SafinaSurface)
                .border(1.dp, SafinaBorder, RoundedCornerShape(0.dp))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text("${selected.size} selected", fontSize = 12.sp, color = SafinaInk, modifier = Modifier.weight(1f))
            TextButton(onClick = {
                if (selected.isNotEmpty()) onRequestMove(selected)
            }, enabled = selected.isNotEmpty()) { Text("Move", fontSize = 12.sp, color = SafinaAccent) }
            TextButton(onClick = {
                if (selected.isNotEmpty()) confirmBulkDelete = true
            }, enabled = selected.isNotEmpty()) { Text("Delete", fontSize = 12.sp, color = Color(0xFFB06A5C)) }
            TextButton(onClick = { selectionMode = false; selected = emptySet() }) {
                Text("Cancel", fontSize = 12.sp, color = SafinaMuted)
            }
        }
    }

    }

    deleteTarget?.let { doc ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete this document?") },
            text = { Text("“${doc.title}” will be removed from the draft. Publish to apply.") },
            confirmButton = {
                TextButton(onClick = {
                    admin.deleteDocuments(setOf(doc.id))
                    deleteTarget = null
                }) { Text("Delete", color = Color(0xFFB06A5C)) }
            },
            dismissButton = { TextButton(onClick = { deleteTarget = null }) { Text("Cancel") } }
        )
    }
    if (confirmBulkDelete) {
        AlertDialog(
            onDismissRequest = { confirmBulkDelete = false },
            title = { Text("Delete ${selected.size} document(s)?") },
            text = { Text("They will be removed from the draft. Publish to apply.") },
            confirmButton = {
                TextButton(onClick = {
                    admin.deleteDocuments(selected)
                    selected = emptySet()
                    selectionMode = false
                    confirmBulkDelete = false
                }) { Text("Delete", color = Color(0xFFB06A5C)) }
            },
            dismissButton = { TextButton(onClick = { confirmBulkDelete = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun SmalledInfoLine(text: String) {
    Text(
        text,
        fontSize = 11.sp,
        color = SafinaMuted,
        modifier = Modifier.padding(horizontal = 22.dp, vertical = 2.dp)
    )
}

@Composable
private fun DocumentCard(
    index: Int,
    doc: DisplayDoc,
    showCategory: Boolean,
    bookmarked: Boolean,
    isAdmin: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onToggleBookmark: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onMove: () -> Unit,
    onMoveUp: () -> Unit,
    onMoveDown: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (selected) SafinaAccent.copy(alpha = 0.12f) else SafinaSurface.copy(alpha = 0.82f))
            .border(
                1.dp,
                if (selected) SafinaAccent.copy(alpha = 0.6f) else SafinaBorder,
                RoundedCornerShape(16.dp)
            )
            .clickable(onClick = onClick)
            .padding(start = 12.dp, end = 6.dp, top = 12.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(SafinaField),
            contentAlignment = Alignment.Center
        ) {
            Text(
                index.toString().padStart(2, '0'),
                fontSize = 12.sp,
                color = SafinaInk,
                fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace,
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
            if (doc.excerpt.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    doc.excerpt,
                    fontSize = 11.5.sp,
                    lineHeight = 16.sp,
                    color = SafinaMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (showCategory && doc.categoryTitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(doc.categoryTitle.uppercase(), fontSize = 8.5.sp, color = SafinaMuted, letterSpacing = 1.4.sp)
            }
        }
        if (selectionMode) {
            Box(
                Modifier
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(if (selected) SafinaAccent else SafinaField)
                    .border(1.dp, if (selected) SafinaAccent else SafinaBorder, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (selected) Text("✓", fontSize = 12.sp, color = SafinaOnInk)
            }
            Spacer(Modifier.width(8.dp))
        } else {
            IconButton(onClick = onToggleBookmark) {
                Icon(
                    if (bookmarked) Icons.Filled.Star else Icons.Filled.StarBorder,
                    contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
                    tint = if (bookmarked) SafinaWarm else SafinaMuted,
                    modifier = Modifier.size(21.dp)
                )
            }
            if (isAdmin) {
                Box {
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, contentDescription = "Manage document", tint = SafinaInk, modifier = Modifier.size(20.dp))
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }, containerColor = SafinaSurface) {
                        DropdownMenuItem(text = { Text("Edit", fontSize = 13.sp) }, onClick = { menuOpen = false; onEdit() })
                        DropdownMenuItem(text = { Text("Move", fontSize = 13.sp) }, onClick = { menuOpen = false; onMove() })
                        DropdownMenuItem(text = { Text("Move up", fontSize = 13.sp) }, onClick = { menuOpen = false; onMoveUp() })
                        DropdownMenuItem(text = { Text("Move down", fontSize = 13.sp) }, onClick = { menuOpen = false; onMoveDown() })
                        DropdownMenuItem(
                            text = { Text("Delete", fontSize = 13.sp, color = Color(0xFFB06A5C)) },
                            onClick = { menuOpen = false; onDelete() }
                        )
                    }
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* Dialogs                                                             */
/* ------------------------------------------------------------------ */

@Composable
private fun TextEntryDialog(
    title: String,
    fields: List<Pair<String, String>>,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (List<String>) -> Unit
) {
    val values = remember { fields.map { it.second }.toMutableStateList() }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                fields.forEachIndexed { index, (label, _) ->
                    Column {
                        Text(label, fontSize = 11.sp, color = SafinaMuted)
                        Spacer(Modifier.height(4.dp))
                        Box(
                            Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SafinaField)
                                .border(1.dp, SafinaBorder, RoundedCornerShape(12.dp))
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            if (values[index].isEmpty()) {
                                Text(label, fontSize = 13.sp, color = SafinaMuted.copy(alpha = 0.6f))
                            }
                            BasicTextField(
                                value = values[index],
                                onValueChange = { values[index] = it },
                                singleLine = index == 0,
                                cursorBrush = SolidColor(SafinaAccent),
                                textStyle = TextStyle(fontSize = 13.5.sp, color = SafinaInk),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(values.toList()) }) {
                Text(confirmLabel, color = SafinaAccent, fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun MoveTargetDialog(
    snapshot: DraftSnapshot,
    count: Int,
    onDismiss: () -> Unit,
    onConfirm: (collectionId: String, categoryId: String) -> Unit
) {
    val options = snapshot.collections.flatMap { c ->
        c.categories.map { cat -> Triple(c.id, cat.id, "${c.title} · ${cat.title}") }
    }
    var selectedIndex by remember { mutableStateOf(if (options.isEmpty()) -1 else 0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move $count document${if (count == 1) "" else "s"}") },
        text = {
            if (options.isEmpty()) {
                Text("Create a destination category first.", fontSize = 13.sp, color = SafinaMuted)
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .height(if (options.size > 5) 280.dp else 200.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .border(1.dp, SafinaBorder, RoundedCornerShape(12.dp))
                ) {
                    LazyColumn {
                        items(options.size) { i ->
                            val (_, _, label) = options[i]
                            val active = i == selectedIndex
                            Row(
                                Modifier
                                    .fillMaxWidth()
                                    .background(if (active) SafinaAccent.copy(alpha = 0.14f) else Color.Transparent)
                                    .clickable { selectedIndex = i }
                                    .padding(horizontal = 14.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    label,
                                    fontSize = 13.sp,
                                    color = if (active) SafinaInk else SafinaMuted,
                                    fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                                if (active) Text("✓", fontSize = 12.sp, color = SafinaAccent)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val chosen = options.getOrNull(selectedIndex)
                    if (chosen != null) onConfirm(chosen.first, chosen.second)
                },
                enabled = selectedIndex in options.indices
            ) { Text("Move", color = SafinaAccent, fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
