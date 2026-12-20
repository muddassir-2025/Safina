package com.muddassir.safina

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    val categories: List<ContentCategory>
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

/** A bookmarked document shown in the Bookmarks tab. */
data class BookmarkedDocument(
    val id: String,
    val title: String,
    val excerpt: String,
    val version: Int,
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
    val categories: List<DraftCategory>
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
                .put("categories", cats)
        )
    }
    return JSONObject().put("collections", collections)
}

internal fun newContentId(): String = UUID.randomUUID().toString()

/** Extracts a title from markdown (first heading) or falls back to a filename. */
fun titleFromMarkdown(markdown: String, fileName: String): String {
    val heading = Regex("^\\s*#\\s+(.+)$", RegexOption.MULTILINE)
        .find(markdown)?.groupValues?.getOrNull(1)?.trim()
    if (!heading.isNullOrBlank()) return heading.take(200)
    return fileName.substringBeforeLast('.').replace('_', ' ').trim().take(200)
        .ifBlank { "Untitled" }
}

/* ------------------------------------------------------------------ */
/* Repository: backend + local cache                                   */
/* ------------------------------------------------------------------ */

class ContentRepository(private val context: Context) {

    private companion object {
        val syncMutex = Mutex()
    }

    private val prefs = context.getSharedPreferences("content_cache", Context.MODE_PRIVATE)
    private val database = ContentDatabase(context)
    private val treeFile = File(context.filesDir, "content_tree.json")
    private val docsDir = File(context.filesDir, "content_docs").apply { mkdirs() }

    val lastSyncAt: Long get() = prefs.getLong("last_sync_at", 0L)

    fun cachedContentVersion(): Int = cachedTree()?.version ?: 0

    fun cachedTree(): ContentTree? = runCatching {
        if (!treeFile.exists()) null else parseContentTree(JSONObject(treeFile.readText()))
    }.getOrNull()

    private fun saveTreeString(json: String) {
        runCatching { treeFile.writeText(json, Charsets.UTF_8) }
    }

    suspend fun fetchTree(token: String?): ContentTree = withContext(Dispatchers.IO) {
        val base = syncMutex.withLock {
            try {
                val root = Api.requestJson("GET", "/content/manifest", token = token)
                    ?: throw ApiException(0, "Empty response")
                val tree = parseContentTree(root)
                saveTreeString(root.toString())
                syncDocuments(tree, token)
                prefs.edit().putLong("last_sync_at", System.currentTimeMillis()).apply()
                tree
            } catch (_: Exception) {
                cachedTree() ?: ContentTree(1, emptyList())
            }
        }
        val merged = withBundledHadith(base)
        BundledHadith.docs(context).forEach { bundled ->
            if (database.documentMeta(bundled.id) == null) {
                val doc = bundled.toContentDocument()
                database.upsertDocument(doc, parseHadithItems(doc.content))
            }
        }
        merged
    }

    private suspend fun syncDocuments(tree: ContentTree, token: String?) {
        val changed = tree.collections
            .flatMap { it.categories }
            .flatMap { it.documents }
            .filter { meta ->
                val local = database.documentMeta(meta.id)
                local == null || local.first != meta.contentHash || local.second != meta.version
            }
        coroutineScope {
            changed.map { meta ->
                async { runCatching { fetchDocument(meta.id, token, force = true) } }
            }.awaitAll()
        }
    }

    /** Adds the bundled Hadith chapters when the server has no published Hadith docs yet. */
    private fun withBundledHadith(tree: ContentTree): ContentTree {
        val hadith = tree.collections.firstOrNull { it.slug == BundledHadith.COLLECTION_SLUG }
        if (hadith?.categories?.any { it.documents.isNotEmpty() } == true) return tree
        val categories = BundledHadith.categories(context)
        val merged = if (hadith != null) {
            hadith.copy(categories = categories)
        } else {
            ContentCollection(
                id = BundledHadith.COLLECTION_ID,
                slug = BundledHadith.COLLECTION_SLUG,
                title = BundledHadith.COLLECTION_TITLE,
                description = BundledHadith.COLLECTION_DESCRIPTION,
                sortOrder = 1,
                isSystem = true,
                categories = categories
            )
        }
        val updated = if (hadith != null) {
            tree.collections.map { if (it.slug == BundledHadith.COLLECTION_SLUG) merged else it }
        } else {
            (tree.collections + merged).sortedBy { it.sortOrder }
        }
        return tree.copy(collections = updated)
    }

    private fun docFile(id: String) = File(docsDir, "$id.json")

    fun cachedDocument(id: String): ContentDocument? = runCatching {
        val file = docFile(id)
        if (!file.exists()) null else parseContentDocument(JSONObject(file.readText()))
    }.getOrNull()

    suspend fun fetchDocument(id: String, token: String?, force: Boolean = false): ContentDocument =
        withContext(Dispatchers.IO) {
            if (!force) {
                database.document(id)?.let { return@withContext it }
                cachedDocument(id)?.let { if (it.content.isNotEmpty()) return@withContext it }
            }
            try {
                val root = Api.requestJson("GET", "/content/documents/${android.net.Uri.encode(id)}", token = token)
                    ?: throw ApiException(0, "Empty response")
                val documentJson = root.getJSONObject("document")
                val doc = parseContentDocument(documentJson)
                database.upsertDocument(doc, parseHadithItems(doc.content), documentJson.str("contentHash"))
                runCatching { docFile(id).writeText(JSONObject().apply {
                    put("id", doc.id)
                    put("title", doc.title)
                    put("content", doc.content)
                    put("excerpt", doc.excerpt)
                    put("version", doc.version)
                    put("sortOrder", doc.sortOrder)
                    put("categoryId", doc.categoryId)
                    put("categoryTitle", doc.categoryTitle)
                    put("collectionId", doc.collectionId)
                    put("collectionSlug", doc.collectionSlug)
                    put("collectionTitle", doc.collectionTitle)
                }.toString()) }
                doc
            } catch (e: Exception) {
                database.document(id) ?: cachedDocument(id) ?: BundledHadith.doc(context, id)?.toContentDocument() ?: throw e
            }
        }

    /* ---------------- per-Hadith bookmarks (local) ---------------- */

    fun isHadithBookmarked(docId: String, number: Int): Boolean =
        database.isBookmarked(docId, number)

    fun setHadithBookmarked(docId: String, number: Int, bookmarked: Boolean) {
        database.setBookmarked(docId, number, bookmarked)
    }

    fun localHadithEntries(collectionSlug: String): List<LocalContentEntry> =
        database.entries(collectionSlug)


    fun randomLocalHadith(collectionSlug: String): LocalContentEntry? {
        database.randomEntry(collectionSlug)?.let { return it }
        if (collectionSlug != BundledHadith.COLLECTION_SLUG) return null
        val doc = BundledHadith.random(context) ?: return null
        val item = parseHadithItems(doc.content).randomOrNull() ?: return null
        return LocalContentEntry(
            docId = doc.id,
            categoryId = doc.categoryId,
            chapterTitle = doc.categoryTitle,
            number = item.number,
            excerpt = item.excerpt,
            plainText = item.plainText
        )
    }
    fun searchLocalEntries(collectionSlug: String, query: String): List<LocalContentEntry> =
        database.searchEntries(query, collectionSlug)

    /* ---------------- bookmarks (local-first, synced when signed in) ---------------- */

    fun localBookmarks(): Set<String> =
        prefs.getStringSet("bookmark_ids", emptySet())?.toSet() ?: emptySet()

    private fun saveLocalBookmarks(ids: Set<String>) {
        prefs.edit().putStringSet("bookmark_ids", ids).apply()
    }

    fun isBookmarked(id: String): Boolean = id in localBookmarks()

    suspend fun setBookmarked(id: String, bookmarked: Boolean, token: String?): Boolean {
        val ids = localBookmarks().toMutableSet()
        if (bookmarked) ids.add(id) else ids.remove(id)
        saveLocalBookmarks(ids)
        if (!token.isNullOrBlank()) {
            runCatching {
                if (bookmarked) {
                    Api.requestJson("POST", "/content/documents/${android.net.Uri.encode(id)}/bookmark", token = token)
                } else {
                    Api.requestJson("DELETE", "/content/documents/${android.net.Uri.encode(id)}/bookmark", token = token)
                }
            }
        }
        return bookmarked
    }

    suspend fun fetchBookmarks(token: String?): List<BookmarkedDocument> = withContext(Dispatchers.IO) {
        if (token.isNullOrBlank()) return@withContext emptyList()
        try {
            val root = Api.requestJson("GET", "/content/bookmarks", token = token)
                ?: throw ApiException(0, "Empty response")
            val arr = root.optJSONArray("items") ?: JSONArray()
            val items = (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                BookmarkedDocument(
                    id = o.str("id"),
                    title = o.str("title"),
                    excerpt = o.str("excerpt"),
                    version = o.int("version", 1),
                    categoryId = o.str("categoryId"),
                    categoryTitle = o.str("categoryTitle"),
                    collectionId = o.str("collectionId"),
                    collectionSlug = o.str("collectionSlug"),
                    collectionTitle = o.str("collectionTitle")
                )
            }
            // Keep the local bookmark set in sync with the server list.
            val cached = cachedTree()
            val validIds = cached?.let { tree ->
                tree.collections.flatMap { c -> c.categories.flatMap { cat -> cat.documents.map { it.id } } }
            }
            if (validIds != null) {
                val serverIds = items.map { it.id }.toSet()
                val localUnknown = localBookmarks().filter { it !in serverIds }
                // Preserve local-only bookmarks for documents not present in cache (offline additions).
                val keep = localUnknown.filter { id -> id !in validIds }.toSet()
                saveLocalBookmarks(serverIds + keep)
            }
            items
        } catch (e: Exception) {
            emptyList()
        }
    }

    /* ---------------- random content (reminders / widget) ---------------- */

    suspend fun randomContent(collectionSlug: String): ContentDocument? = withContext(Dispatchers.IO) {
        database.randomDocument(collectionSlug)?.let { return@withContext it }
        try {
            val root = Api.requestJson("GET", "/content/random?collection=" + android.net.Uri.encode(collectionSlug))
                ?: return@withContext null
            val documentJson = root.getJSONObject("document")
            val doc = parseContentDocument(documentJson)
            database.upsertDocument(doc, parseHadithItems(doc.content), documentJson.str("contentHash"))
            doc
        } catch (_: Exception) {
            if (collectionSlug == BundledHadith.COLLECTION_SLUG) {
                BundledHadith.random(context)?.toContentDocument()
            } else null
        }
    }

    /* ---------------- reader preferences ---------------- */

    var readerFontSize: Float
        get() = prefs.getFloat("reader_font_size", 17f)
        set(value) { prefs.edit().putFloat("reader_font_size", value.coerceIn(12f, 30f)).apply() }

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
