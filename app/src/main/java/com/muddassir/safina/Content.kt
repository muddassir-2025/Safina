package com.muddassir.safina

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

/* ------------------------------------------------------------------ */
/* Reading library content: collections -> categories -> documents    */
/* ------------------------------------------------------------------ */

data class ContentDocMeta(
    val id: String,
    val title: String,
    val excerpt: String,
    val sortOrder: Int,
    val version: Int,
    val contentHash: String = "",
    val entryCount: Int = 0
)

data class ContentCategory(
    val id: String,
    val title: String,
    val description: String,
    val sortOrder: Int,
    val documents: List<ContentDocMeta>
)

data class ContentCollection(
    val id: String,
    val slug: String,
    val title: String,
    val description: String,
    val sortOrder: Int,
    val isSystem: Boolean,
    val categories: List<ContentCategory>,
    /** Icon key and #RRGGBB accent chosen by the admin; blank means the default look. */
    val icon: String = "",
    val accent: String = "",
    val showOnHome: Boolean = false,
    val showOnRead: Boolean = true
)

data class ContentTree(
    val version: Int,
    val collections: List<ContentCollection>
)

data class ContentDocument(
    val id: String,
    val title: String,
    val content: String,
    val excerpt: String,
    val version: Int,
    val sortOrder: Int,
    val categoryId: String,
    val categoryTitle: String,
    val collectionId: String,
    val collectionSlug: String,
    val collectionTitle: String
)

/* ---------------- admin draft snapshot models ---------------- */

data class DraftDoc(
    val id: String,
    val title: String,
    val content: String,
    val sortOrder: Int
)

data class DraftCategory(
    val id: String,
    val title: String,
    val description: String,
    val sortOrder: Int,
    val documents: List<DraftDoc>
)

data class DraftCollection(
    val id: String,
    val slug: String,
    val title: String,
    val description: String,
    val sortOrder: Int,
    val isSystem: Boolean,
    val categories: List<DraftCategory>,
    /** Icon key and #RRGGBB accent chosen by the admin; blank means the default look. */
    val icon: String = "",
    val accent: String = "",
    val showOnHome: Boolean = false,
    val showOnRead: Boolean = true
)

data class DraftSnapshot(
    val collections: List<DraftCollection>
)

data class AdminDraft(
    val baseVersion: Int,
    val revision: Int,
    val snapshot: DraftSnapshot,
    val updatedAt: Long
)

data class AdminWorkspace(
    val version: Int,
    val published: DraftSnapshot,
    val draft: AdminDraft?
)

data class LocalAdminDraft(
    val baseVersion: Int,
    val revision: Int?,
    val snapshot: DraftSnapshot
)

/** Shown on Home when a server predates the per-category setting. */
private val DEFAULT_HOME_SLUGS = setOf("hadith", "learn_islam")

/* ---------------- JSON helpers ---------------- */

internal fun JSONObject.str(key: String, fallback: String = ""): String {
    if (!has(key) || isNull(key)) return fallback
    return optString(key, fallback)
}

internal fun JSONObject.int(key: String, fallback: Int = 0): Int {
    if (!has(key) || isNull(key)) return fallback
    return optInt(key, fallback)
}

internal fun JSONObject.bool(key: String, fallback: Boolean = false): Boolean {
    if (!has(key) || isNull(key)) return fallback
    return optBoolean(key, fallback)
}

internal fun parseContentTree(root: JSONObject): ContentTree {
    val arr = root.optJSONArray("items") ?: JSONArray()
    val collections = (0 until arr.length()).map { parseCollection(arr.getJSONObject(it)) }
    return ContentTree(root.int("version", 1), collections)
}

private fun parseCollection(o: JSONObject): ContentCollection {
    val cats = o.optJSONArray("categories") ?: JSONArray()
    return ContentCollection(
        id = o.str("id"),
        slug = o.str("slug"),
        title = o.str("title"),
        description = o.str("description"),
        sortOrder = o.int("sortOrder"),
        isSystem = o.bool("isSystem"),
        icon = o.str("icon"),
        accent = o.str("accent"),
        showOnHome = o.bool("showOnHome", o.str("slug") in DEFAULT_HOME_SLUGS),
        showOnRead = o.bool("showOnRead", true),
        categories = (0 until cats.length()).map { parseCategory(cats.getJSONObject(it)) }
    )
}

private fun parseCategory(o: JSONObject): ContentCategory {
    val docs = o.optJSONArray("documents") ?: JSONArray()
    return ContentCategory(
        id = o.str("id"),
        title = o.str("title"),
        description = o.str("description"),
        sortOrder = o.int("sortOrder"),
        documents = (0 until docs.length()).map { d ->
            val o2 = docs.getJSONObject(d)
            ContentDocMeta(
                id = o2.str("id"),
                title = o2.str("title"),
                excerpt = o2.str("excerpt"),
                sortOrder = o2.int("sortOrder"),
                version = o2.int("version", 1),
                contentHash = o2.str("contentHash"),
                entryCount = o2.int("entryCount", 0)
            )
        }
    )
}

internal fun parseContentDocument(o: JSONObject): ContentDocument = ContentDocument(
    id = o.str("id"),
    title = o.str("title"),
    content = o.str("content"),
    excerpt = o.str("excerpt"),
    version = o.int("version", 1),
    sortOrder = o.int("sortOrder"),
    categoryId = o.str("categoryId"),
    categoryTitle = o.str("categoryTitle"),
    collectionId = o.str("collectionId"),
    collectionSlug = o.str("collectionSlug"),
    collectionTitle = o.str("collectionTitle")
)

internal fun parseDraftSnapshot(o: JSONObject): DraftSnapshot {
    val arr = o.optJSONArray("collections") ?: JSONArray()
    return DraftSnapshot(
        (0 until arr.length()).map { i ->
            val c = arr.getJSONObject(i)
            val cats = c.optJSONArray("categories") ?: JSONArray()
            DraftCollection(
                id = c.str("id"),
                slug = c.str("slug"),
                title = c.str("title"),
                description = c.str("description"),
                sortOrder = c.int("sortOrder"),
                isSystem = c.bool("isSystem"),
                icon = c.str("icon"),
                accent = c.str("accent"),
                showOnHome = c.bool("showOnHome", c.str("slug") in DEFAULT_HOME_SLUGS),
                showOnRead = c.bool("showOnRead", true),
                categories = (0 until cats.length()).map { j ->
                    val cat = cats.getJSONObject(j)
                    val docs = cat.optJSONArray("documents") ?: JSONArray()
                    DraftCategory(
                        id = cat.str("id"),
                        title = cat.str("title"),
                        description = cat.str("description"),
                        sortOrder = cat.int("sortOrder"),
                        documents = (0 until docs.length()).map { k ->
                            val d = docs.getJSONObject(k)
                            DraftDoc(
                                id = d.str("id"),
                                title = d.str("title"),
                                content = d.str("content"),
                                sortOrder = d.int("sortOrder")
                            )
                        }
                    )
                }
            )
        }
    )
}

internal fun draftSnapshotJson(snapshot: DraftSnapshot): JSONObject {
    val collections = JSONArray()
    snapshot.collections.forEach { c ->
        val cats = JSONArray()
        c.categories.forEach { cat ->
            val docs = JSONArray()
            cat.documents.forEach { d ->
                docs.put(
                    JSONObject()
                        .put("id", d.id)
                        .put("title", d.title)
                        .put("content", d.content)
                        .put("sortOrder", d.sortOrder)
                )
            }
            cats.put(
                JSONObject()
                    .put("id", cat.id)
                    .put("title", cat.title)
                    .put("description", cat.description)
                    .put("sortOrder", cat.sortOrder)
                    .put("documents", docs)
            )
        }
        collections.put(
            JSONObject()
                .put("id", c.id)
                .put("slug", c.slug)
                .put("title", c.title)
                .put("description", c.description)
                .put("sortOrder", c.sortOrder)
                .put("isSystem", c.isSystem)
                .put("icon", c.icon)
                .put("accent", c.accent)
                .put("showOnHome", c.showOnHome)
                .put("showOnRead", c.showOnRead)
                .put("categories", cats)
        )
    }
    return JSONObject().put("collections", collections)
}

internal fun newContentId(): String = UUID.randomUUID().toString()

/** Extracts a title from markdown (front matter, then first heading) or falls back to a filename. */
fun titleFromMarkdown(markdown: String, fileName: String): String {
    val (front, body) = splitFrontMatter(markdown)
    if (front.title.isNotBlank()) return front.title.take(200)
    val heading = Regex("^\\s*#\\s+(.+)$", RegexOption.MULTILINE)
        .find(body)?.groupValues?.getOrNull(1)?.trim()
    if (!heading.isNullOrBlank()) return heading.take(200)
    return fileName.substringBeforeLast('.').replace('_', ' ').trim().take(200)
        .ifBlank { "Untitled" }
}

/* ------------------------------------------------------------------ */
/* Repository: backend + local cache                                   */
/* ------------------------------------------------------------------ */

/** Server bookmarks with the device's unsent "+id" / "-id" changes applied on top. */
internal fun mergeBookmarks(server: Set<String>, unsent: Set<String>): Set<String> {
    val added = unsent.filter { it.startsWith("+") }.map { it.drop(1) }
    val removed = unsent.filter { it.startsWith("-") }.map { it.drop(1) }.toSet()
    return server + added - removed
}

/**
 * Reads always come from the device. The network only delivers changes, in
 * [sync]; nothing here makes a screen wait for it.
 */
internal class ContentRepository(private val context: Context) {

    private companion object {
        val syncMutex = Mutex()
        const val MAX_PARALLEL_DOWNLOADS = 4
        const val KEY_BOOKMARKS = "bookmark_ids"
        const val KEY_UNSENT = "bookmark_unsent"
    }

    private val prefs = context.getSharedPreferences("content_cache", Context.MODE_PRIVATE)
    private val database get() = ContentDatabase.get(context)
    private val treeFile = File(context.filesDir, "content_tree.json")

    /** JSON bodies written by versions before the database; read once, then removed. */
    private val legacyDocsDir = File(context.filesDir, "content_docs")

    val lastSyncAt: Long get() = prefs.getLong("last_sync_at", 0L)

    fun cachedContentVersion(): Int = cachedTree()?.version ?: 0

    private fun cachedTree(): ContentTree? = runCatching {
        if (!treeFile.exists()) null else parseContentTree(JSONObject(treeFile.readText()))
    }.getOrNull()

    private fun saveTreeString(json: String) {
        runCatching { treeFile.writeText(json, Charsets.UTF_8) }
    }

    /* ---------------- library ---------------- */

    /** The library as it is on this device, bundled Hadith included. Never touches the network. */
    suspend fun localTree(): ContentTree = withContext(Dispatchers.IO) {
        withBundledHadith(cachedTree() ?: ContentTree(1, emptyList()))
    }

    /**
     * Makes everything on the device searchable. Only the first run after an
     * install or update has real work to do; pages can be read meanwhile.
     */
    suspend fun indexLocal() = withContext(Dispatchers.IO) {
        syncMutex.withLock {
            val tree = localTree()
            storeMissing(tree)
            database.reconcile(tree)
        }
    }

    /**
     * Fetches what changed since the cached version. Throws when the server
     * can't be reached; the device then simply keeps what it has.
     */
    suspend fun sync(token: String?): ContentTree = withContext(Dispatchers.IO) {
        // Ask before taking the lock: a slow server must not hold up localTree().
        val since = cachedTree()?.version ?: 0
        val root = requestChanges(since, token)
        syncMutex.withLock {
            val cached = cachedTree()
            val published = when {
                root.bool("unchanged") && cached != null -> cached
                // A publish from this device may have landed while we were asking.
                cached != null && cached.version > root.int("version") && cached.version != since -> cached
                else -> parseContentTree(root).also { saveTreeString(root.toString()) }
            }
            val tree = withBundledHadith(published)
            storeMissing(tree)
            downloadChanged(published, token)
            database.reconcile(tree)
            legacyDocsDir.deleteRecursively()
            prefs.edit().putLong("last_sync_at", System.currentTimeMillis()).apply()
            tree
        }
    }

    private suspend fun requestChanges(since: Int, token: String?): JSONObject =
        try {
            Api.requestJson("GET", "/content/changes?since=$since", token = token)
        } catch (e: ApiException) {
            // A server without incremental sync still has the full listing.
            if (e.status != 404) throw e
            Api.requestJson("GET", "/content/collections", token = token)
        } ?: throw ApiException(0, "Empty response")

    /** Downloads new and edited documents. A failed one is retried by the next sync. */
    private suspend fun downloadChanged(tree: ContentTree, token: String?) {
        val local = database.documentMeta()
        val changed = tree.collections.flatMap { it.categories }.flatMap { it.documents }
            .filter { local[it.id] != it.contentHash to it.version }
        val slots = Semaphore(MAX_PARALLEL_DOWNLOADS)
        coroutineScope {
            changed.map { meta ->
                async { slots.withPermit { runCatching { download(meta.id, token) } } }
            }.awaitAll()
        }
    }

    private suspend fun download(id: String, token: String?): ContentDocument {
        val root = Api.requestJson("GET", "/content/documents/${android.net.Uri.encode(id)}", token = token)
            ?: throw ApiException(0, "Empty response")
        val json = root.getJSONObject("document")
        val doc = parseContentDocument(json)
        database.upsertDocument(doc, json.str("contentHash"))
        return doc
    }

    /** Stores documents that shipped with the app or were cached by an older version. */
    private fun storeMissing(tree: ContentTree) {
        val stored = database.documentMeta().keys
        tree.collections.flatMap { it.categories }.flatMap { it.documents }
            .filterNot { it.id in stored }
            .forEach { meta ->
                unindexedDocument(meta.id)?.let { database.upsertDocument(it, contentHash = "") }
            }
    }

    private fun unindexedDocument(id: String): ContentDocument? =
        legacyDocument(id) ?: BundledHadith.doc(context, id)?.toContentDocument()

    private fun legacyDocument(id: String): ContentDocument? = runCatching {
        val file = File(legacyDocsDir, "$id.json")
        if (!file.exists()) null else parseContentDocument(JSONObject(file.readText()))
    }.getOrNull()?.takeIf { it.content.isNotEmpty() }

    /** Adds the bundled Hadith chapters when the server has no published Hadith documents yet. */
    private fun withBundledHadith(tree: ContentTree): ContentTree {
        val hadith = tree.collections.firstOrNull { it.slug == BundledHadith.COLLECTION_SLUG }
        if (hadith?.categories?.any { it.documents.isNotEmpty() } == true) return tree
        val merged = (hadith ?: ContentCollection(
            id = BundledHadith.COLLECTION_ID,
            slug = BundledHadith.COLLECTION_SLUG,
            title = BundledHadith.COLLECTION_TITLE,
            description = BundledHadith.COLLECTION_DESCRIPTION,
            sortOrder = 1,
            isSystem = true,
            categories = emptyList(),
            showOnHome = true
        )).copy(categories = BundledHadith.categories(context))
        return tree.copy(
            collections = (tree.collections.filterNot { it.slug == merged.slug } + merged).sortedBy { it.sortOrder }
        )
    }

    suspend fun document(id: String): ContentDocument? = withContext(Dispatchers.IO) {
        database.document(id) ?: unindexedDocument(id)
    }

    /** Goes to the network only for a listed document whose download has not succeeded yet. */
    suspend fun documentOrDownload(id: String, token: String?): ContentDocument =
        document(id) ?: withContext(Dispatchers.IO) { download(id, token) }

    /* ---------------- passages ---------------- */

    suspend fun search(collectionSlug: String, query: String): SearchResults =
        withContext(Dispatchers.IO) { database.search(query, collectionSlug) }

    suspend fun randomPassage(collectionSlug: String, exceptDoc: String = "", exceptKey: String = ""): StoredPassage? =
        withContext(Dispatchers.IO) { database.randomPassage(collectionSlug, exceptDoc, exceptKey) }

    suspend fun bookmarkedPassages(collectionSlug: String): List<StoredPassage> =
        withContext(Dispatchers.IO) { database.bookmarkedPassages(collectionSlug) }

    suspend fun bookmarkedKeys(docId: String): Set<String> =
        withContext(Dispatchers.IO) { database.bookmarkedKeys(docId) }

    suspend fun setPassageBookmarked(docId: String, key: String, bookmarked: Boolean) =
        withContext(Dispatchers.IO) { database.setBookmarked(docId, key, bookmarked) }

    /* ---------------- document bookmarks (local first, merged when signed in) ---------------- */

    fun localBookmarks(): Set<String> = prefs.getStringSet(KEY_BOOKMARKS, emptySet())?.toSet() ?: emptySet()

    /**
     * Changes the server has not confirmed, as "+id" or "-id". Bookmarks made
     * before this list existed count as unsent, so signing in cannot drop them.
     */
    private fun unsentBookmarks(): Set<String> =
        prefs.getStringSet(KEY_UNSENT, null)?.toSet() ?: localBookmarks().mapTo(mutableSetOf()) { "+$it" }

    private fun saveBookmarks(ids: Set<String>, unsent: Set<String>) {
        prefs.edit().putStringSet(KEY_BOOKMARKS, ids).putStringSet(KEY_UNSENT, unsent).apply()
    }

    /** Takes effect on the device at once; call [syncBookmarks] to send it. */
    fun setBookmarked(id: String, bookmarked: Boolean) {
        val unsent = unsentBookmarks() - "+$id" - "-$id" + if (bookmarked) "+$id" else "-$id"
        saveBookmarks(if (bookmarked) localBookmarks() + id else localBookmarks() - id, unsent)
    }

    /** Sends unsent changes, then takes the server's list plus anything still unsent. */
    suspend fun syncBookmarks(token: String?) {
        if (token.isNullOrBlank()) return
        withContext(Dispatchers.IO) {
            runCatching {
                val sent = unsentBookmarks().filterTo(mutableSetOf()) { change ->
                    val path = "/content/documents/${android.net.Uri.encode(change.drop(1))}/bookmark"
                    try {
                        Api.requestJson(if (change.startsWith("+")) "POST" else "DELETE", path, token = token)
                        true
                    } catch (e: ApiException) {
                        // Not published there (yet): keep it on the device and try again later.
                        if (e.status != 404) throw e
                        false
                    }
                }
                val root = Api.requestJson("GET", "/content/bookmarks", token = token)
                    ?: throw ApiException(0, "Empty response")
                val items = root.optJSONArray("items") ?: JSONArray()
                val server = (0 until items.length()).mapTo(mutableSetOf()) { items.getJSONObject(it).str("id") }
                val unsent = unsentBookmarks() - sent
                saveBookmarks(mergeBookmarks(server, unsent), unsent)
            }
        }
    }

    /* ---------------- last read ---------------- */

    /** Id of the document opened last in a category. */
    fun lastRead(collectionSlug: String): String? = prefs.getString("last_read_$collectionSlug", null)

    /** List row the reader had reached in a document. */
    fun readingRow(docId: String): Int = prefs.getInt("reading_row_$docId", 0)

    fun saveReading(collectionSlug: String, docId: String, row: Int) {
        prefs.edit()
            .putString("last_read_$collectionSlug", docId)
            .putInt("reading_row_$docId", row)
            .apply()
    }

    /* ---------------- reader preferences ---------------- */

    var readerFontSize: Float
        get() = prefs.getFloat("reader_font_size", 17f)
        set(value) { prefs.edit().putFloat("reader_font_size", value.coerceIn(12f, 30f)).apply() }

    var readerLanguage: ReadingLanguage
        get() = ReadingLanguage.entries.firstOrNull { it.name == prefs.getString("reader_language", null) }
            ?: ReadingLanguage.BOTH
        set(value) { prefs.edit().putString("reader_language", value.name).apply() }

    var readerAutoScrollSpeed: Float
        get() = prefs.getFloat("reader_scroll_speed", 1f)
        set(value) { prefs.edit().putFloat("reader_scroll_speed", value.coerceIn(0.3f, 3f)).apply() }

    /* ---------------- admin workspace ---------------- */

    fun saveLocalAdminDraft(baseVersion: Int, revision: Int?, snapshot: DraftSnapshot) {
        runCatching {
            val obj = JSONObject()
                .put("baseVersion", baseVersion)
                .put("revision", revision ?: JSONObject.NULL)
                .put("snapshot", draftSnapshotJson(snapshot))
            prefs.edit().putString("admin_pending_draft", obj.toString()).apply()
        }
    }

    fun loadLocalAdminDraft(): LocalAdminDraft? {
        val raw = prefs.getString("admin_pending_draft", null) ?: return null
        return runCatching {
            val o = JSONObject(raw)
            LocalAdminDraft(
                baseVersion = o.int("baseVersion", 1),
                revision = if (o.isNull("revision")) null else o.int("revision", 1),
                snapshot = parseDraftSnapshot(o.getJSONObject("snapshot"))
            )
        }.getOrNull()
    }

    fun clearLocalAdminDraft() {
        prefs.edit().remove("admin_pending_draft").apply()
    }

    private fun adminToken(): String =
        AdminSession.authToken ?: throw ApiException(401, "Administrator sign-in required")

    suspend fun adminWorkspace(): AdminWorkspace = withContext(Dispatchers.IO) {
        val root = Api.requestJson("GET", "/admin/content/workspace", adminToken = adminToken())
            ?: throw ApiException(0, "Empty response")
        val published = parseDraftSnapshot(root.getJSONObject("published"))
        val draftObj = root.optJSONObject("draft")
        val draft = draftObj?.let {
            AdminDraft(
                baseVersion = it.int("baseVersion"),
                revision = it.int("revision", 1),
                snapshot = parseDraftSnapshot(it.getJSONObject("snapshot")),
                updatedAt = it.optLong("updatedAt", 0L)
            )
        }
        AdminWorkspace(root.int("version", 1), published, draft)
    }

    suspend fun adminSaveDraft(
        baseVersion: Int,
        revision: Int?,
        snapshot: DraftSnapshot
    ): AdminDraft = withContext(Dispatchers.IO) {
        val body = JSONObject()
            .put("baseVersion", baseVersion)
            .put("revision", revision ?: JSONObject.NULL)
            .put("snapshot", draftSnapshotJson(snapshot))
        val root = Api.requestJson("PUT", "/admin/content/draft", adminToken = adminToken(), body = body)
            ?: throw ApiException(0, "Empty response")
        val d = root.getJSONObject("draft")
        AdminDraft(
            baseVersion = d.int("baseVersion"),
            revision = d.int("revision", 1),
            snapshot = parseDraftSnapshot(d.getJSONObject("snapshot")),
            updatedAt = d.optLong("updatedAt", 0L)
        )
    }

    suspend fun adminDiscardDraft() = withContext(Dispatchers.IO) {
        Api.requestJson("DELETE", "/admin/content/draft", adminToken = adminToken())
        Unit
    }

    suspend fun adminPublish(baseVersion: Int, revision: Int?, snapshot: DraftSnapshot): ContentTree =
        withContext(Dispatchers.IO) {
            val body = JSONObject()
                .put("baseVersion", baseVersion)
                .put("revision", revision ?: JSONObject.NULL)
                .put("snapshot", draftSnapshotJson(snapshot))
            val root = Api.requestJson("POST", "/admin/content/publish", adminToken = adminToken(), body = body)
                ?: throw ApiException(0, "Empty response")
            val tree = parseContentTree(root)
            saveTreeString(root.toString())
            tree
        }
}
