package com.muddassir.safina

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

/** A passage as stored on the device, with where it belongs. */
internal data class StoredPassage(
    val docId: String,
    val docTitle: String,
    val collectionSlug: String,
    val key: String,
    val label: String,
    val excerpt: String,
    val plainText: String
) {
    val isWholePage: Boolean get() = key == WHOLE_PAGE_KEY
}

internal data class SearchResults(val total: Int, val items: List<StoredPassage>)

/**
 * Everything the reader needs offline. One instance per process: several open
 * helpers on the same file would lock each other out during a sync.
 */
internal class ContentDatabase(context: Context, name: String = NAME) : SQLiteOpenHelper(
    context.applicationContext,
    name,
    null,
    VERSION
) {
    companion object {
        const val NAME = "safina_content.db"
        private const val VERSION = 2
        private const val MAX_RESULTS = 300

        @Volatile
        private var instance: ContentDatabase? = null

        fun get(context: Context): ContentDatabase = instance ?: synchronized(this) {
            instance ?: ContentDatabase(context).also { instance = it }
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        db.enableWriteAheadLogging()
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE content_documents (
                id TEXT PRIMARY KEY NOT NULL,
                title TEXT NOT NULL,
                content TEXT NOT NULL,
                excerpt TEXT NOT NULL,
                version INTEGER NOT NULL,
                sort_order INTEGER NOT NULL,
                category_id TEXT NOT NULL,
                category_title TEXT NOT NULL,
                collection_id TEXT NOT NULL,
                collection_slug TEXT NOT NULL,
                collection_title TEXT NOT NULL,
                content_hash TEXT NOT NULL DEFAULT ''
            )"""
        )
        createPassageTables(db)
    }

    private fun createPassageTables(db: SQLiteDatabase) {
        db.execSQL(
            """CREATE TABLE content_passages (
                id INTEGER PRIMARY KEY,
                doc_id TEXT NOT NULL,
                passage_key TEXT NOT NULL,
                position INTEGER NOT NULL,
                label TEXT NOT NULL,
                excerpt TEXT NOT NULL,
                plain_text TEXT NOT NULL,
                UNIQUE (doc_id, passage_key)
            )"""
        )
        // docid is content_passages.id, so only the searchable text is indexed.
        db.execSQL("CREATE VIRTUAL TABLE content_search USING fts4(body)")
        // Kept when a document disappears: if it is published again, so are its bookmarks.
        db.execSQL(
            """CREATE TABLE passage_bookmarks (
                doc_id TEXT NOT NULL,
                passage_key TEXT NOT NULL,
                created_at INTEGER NOT NULL,
                PRIMARY KEY (doc_id, passage_key)
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2) {
            createPassageTables(db)
            db.execSQL(
                """INSERT OR IGNORE INTO passage_bookmarks (doc_id, passage_key, created_at)
                   SELECT doc_id, 'hadith-' || number, 0 FROM hadith_bookmarks"""
            )
            db.execSQL("DROP TABLE hadith_bookmarks")
            db.execSQL("DROP TABLE content_entries")
            db.execSQL("DROP TABLE content_entries_fts")
            val ids = db.rawQuery("SELECT id FROM content_documents", null).use { c ->
                buildList { while (c.moveToNext()) add(c.getString(0)) }
            }
            ids.forEach { id ->
                db.rawQuery("SELECT title, content FROM content_documents WHERE id = ?", arrayOf(id)).use { c ->
                    if (c.moveToFirst()) {
                        val title = c.getString(0)
                        index(db, id, title, passagesOf(parseDocument(c.getString(1)), title))
                    }
                }
            }
        }
    }

    /* ---------------- documents ---------------- */

    /** Hash and version of every stored document, to find what a sync must fetch. */
    fun documentMeta(): Map<String, Pair<String, Int>> =
        readableDatabase.rawQuery("SELECT id, content_hash, version FROM content_documents", null).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getString(1) to c.getInt(2)) }
        }

    fun document(id: String): ContentDocument? =
        readableDatabase.rawQuery(
            """SELECT id, title, content, excerpt, version, sort_order, category_id, category_title,
                      collection_id, collection_slug, collection_title
               FROM content_documents WHERE id = ?""",
            arrayOf(id)
        ).use { c ->
            if (!c.moveToFirst()) null
            else ContentDocument(
                id = c.getString(0),
                title = c.getString(1),
                content = c.getString(2),
                excerpt = c.getString(3),
                version = c.getInt(4),
                sortOrder = c.getInt(5),
                categoryId = c.getString(6),
                categoryTitle = c.getString(7),
                collectionId = c.getString(8),
                collectionSlug = c.getString(9),
                collectionTitle = c.getString(10)
            )
        }

    fun upsertDocument(doc: ContentDocument, contentHash: String) {
        // Parse before the transaction so readers are not blocked by it.
        val passages = passagesOf(parseDocument(doc.content), doc.title)
        inTransaction { db ->
            db.insertWithOnConflict(
                "content_documents",
                null,
                ContentValues().apply {
                    put("id", doc.id)
                    put("title", doc.title)
                    put("content", doc.content)
                    put("excerpt", doc.excerpt)
                    put("version", doc.version)
                    put("sort_order", doc.sortOrder)
                    put("category_id", doc.categoryId)
                    put("category_title", doc.categoryTitle)
                    put("collection_id", doc.collectionId)
                    put("collection_slug", doc.collectionSlug)
                    put("collection_title", doc.collectionTitle)
                    put("content_hash", contentHash)
                },
                SQLiteDatabase.CONFLICT_REPLACE
            )
            index(db, doc.id, doc.title, passages)
        }
    }

    private fun unindex(db: SQLiteDatabase, docId: String) {
        db.execSQL(
            "DELETE FROM content_search WHERE docid IN (SELECT id FROM content_passages WHERE doc_id = ?)",
            arrayOf(docId)
        )
        db.delete("content_passages", "doc_id = ?", arrayOf(docId))
    }

    private fun index(db: SQLiteDatabase, docId: String, title: String, passages: List<Passage>) {
        unindex(db, docId)
        passages.forEachIndexed { position, passage ->
            val rowId = db.insertOrThrow(
                "content_passages",
                null,
                ContentValues().apply {
                    put("doc_id", docId)
                    put("passage_key", passage.key)
                    put("position", position)
                    put("label", passage.label)
                    put("excerpt", passage.excerpt)
                    put("plain_text", passage.plainText)
                }
            )
            db.insertOrThrow(
                "content_search",
                null,
                ContentValues().apply {
                    put("docid", rowId)
                    put("body", searchText("$title ${passage.label} ${passage.plainText}"))
                }
            )
        }
    }

    /**
     * Makes the stored library match [tree]: drops documents that are no longer
     * published and refreshes titles and order, which can change on their own.
     */
    fun reconcile(tree: ContentTree) = inTransaction { db ->
        val keep = mutableSetOf<String>()
        tree.collections.forEach { collection ->
            collection.categories.forEach { category ->
                category.documents.forEach { doc ->
                    db.update(
                        "content_documents",
                        ContentValues().apply {
                            put("title", doc.title)
                            put("sort_order", keep.size)
                            put("category_id", category.id)
                            put("category_title", category.title)
                            put("collection_id", collection.id)
                            put("collection_slug", collection.slug)
                            put("collection_title", collection.title)
                        },
                        "id = ?",
                        arrayOf(doc.id)
                    )
                    keep += doc.id
                }
            }
        }
        val stored = db.rawQuery("SELECT id FROM content_documents", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        stored.filterNot { it in keep }.forEach { id ->
            unindex(db, id)
            db.delete("content_documents", "id = ?", arrayOf(id))
        }
    }

    /* ---------------- passages ---------------- */

    private fun passages(where: String, args: Array<String>, tail: String): List<StoredPassage> =
        readableDatabase.rawQuery(
            """SELECT p.doc_id, d.title, d.collection_slug, p.passage_key, p.label, p.excerpt, p.plain_text
               FROM content_passages p JOIN content_documents d ON d.id = p.doc_id
               WHERE $where $tail""",
            args
        ).use { c -> buildList { while (c.moveToNext()) add(c.passage()) } }

    private fun Cursor.passage() = StoredPassage(
        docId = getString(0),
        docTitle = getString(1),
        collectionSlug = getString(2),
        key = getString(3),
        label = getString(4),
        excerpt = getString(5),
        plainText = getString(6)
    )

    fun search(query: String, collectionSlug: String): SearchResults {
        val match = ftsQuery(query) ?: return SearchResults(0, emptyList())
        val where = "d.collection_slug = ? AND p.id IN (SELECT docid FROM content_search WHERE content_search MATCH ?)"
        val args = arrayOf(collectionSlug, match)
        val total = readableDatabase.rawQuery(
            "SELECT COUNT(*) FROM content_passages p JOIN content_documents d ON d.id = p.doc_id WHERE $where",
            args
        ).use { c -> if (c.moveToFirst()) c.getInt(0) else 0 }
        return SearchResults(total, passages(where, args, "ORDER BY d.sort_order, p.position LIMIT $MAX_RESULTS"))
    }

    /** A random passage other than the given one, so "New" changes the page whenever it can. */
    fun randomPassage(collectionSlug: String, exceptDoc: String = "", exceptKey: String = ""): StoredPassage? =
        passages(
            "d.collection_slug = ? AND NOT (p.doc_id = ? AND p.passage_key = ?)",
            arrayOf(collectionSlug, exceptDoc, exceptKey),
            "ORDER BY RANDOM() LIMIT 1"
        ).firstOrNull()

    /* ---------------- passage bookmarks ---------------- */

    fun bookmarkedPassages(collectionSlug: String): List<StoredPassage> =
        passages(
            """d.collection_slug = ? AND EXISTS (SELECT 1 FROM passage_bookmarks b
               WHERE b.doc_id = p.doc_id AND b.passage_key = p.passage_key)""",
            arrayOf(collectionSlug),
            "ORDER BY d.sort_order, p.position"
        )

    fun bookmarkedKeys(docId: String): Set<String> =
        readableDatabase.rawQuery("SELECT passage_key FROM passage_bookmarks WHERE doc_id = ?", arrayOf(docId))
            .use { c -> buildSet { while (c.moveToNext()) add(c.getString(0)) } }

    fun setBookmarked(docId: String, key: String, bookmarked: Boolean) {
        if (bookmarked) {
            writableDatabase.insertWithOnConflict(
                "passage_bookmarks",
                null,
                ContentValues().apply {
                    put("doc_id", docId)
                    put("passage_key", key)
                    put("created_at", System.currentTimeMillis())
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
        } else {
            writableDatabase.delete("passage_bookmarks", "doc_id = ? AND passage_key = ?", arrayOf(docId, key))
        }
    }

    private inline fun inTransaction(block: (SQLiteDatabase) -> Unit) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            block(db)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }
}
