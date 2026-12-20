package com.muddassir.safina

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

data class LocalContentEntry(
    val docId: String,
    val categoryId: String,
    val chapterTitle: String,
    val number: Int,
    val excerpt: String,
    val plainText: String
)

class ContentDatabase(context: Context) : SQLiteOpenHelper(
    context.applicationContext,
    "safina_content.db",
    null,
    1
) {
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
        db.execSQL(
            """CREATE TABLE content_entries (
                doc_id TEXT NOT NULL,
                number INTEGER NOT NULL,
                markdown TEXT NOT NULL,
                plain_text TEXT NOT NULL,
                excerpt TEXT NOT NULL,
                narrator TEXT NOT NULL DEFAULT '',
                reference TEXT NOT NULL DEFAULT '',
                PRIMARY KEY (doc_id, number)
            )"""
        )
        db.execSQL(
            """CREATE VIRTUAL TABLE content_entries_fts USING fts4(
                doc_id, category_id, chapter_title, number, plain_text, excerpt, collection_slug
            )"""
        )
        db.execSQL(
            """CREATE TABLE hadith_bookmarks (
                doc_id TEXT NOT NULL,
                number INTEGER NOT NULL,
                PRIMARY KEY (doc_id, number)
            )"""
        )
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    fun documentMeta(id: String): Pair<String, Int>? =
        readableDatabase.rawQuery(
            "SELECT content_hash, version FROM content_documents WHERE id = ?",
            arrayOf(id)
        ).use { cursor ->
            if (!cursor.moveToFirst()) null
            else cursor.getString(0) to cursor.getInt(1)
        }

    fun document(id: String): ContentDocument? =
        readableDatabase.rawQuery(
            "SELECT id,title,content,excerpt,version,sort_order,category_id,category_title,collection_id,collection_slug,collection_title FROM content_documents WHERE id = ?",
            arrayOf(id)
        ).use { cursor ->
            if (!cursor.moveToFirst()) null
            else ContentDocument(
                id = cursor.getString(0),
                title = cursor.getString(1),
                content = cursor.getString(2),
                excerpt = cursor.getString(3),
                version = cursor.getInt(4),
                sortOrder = cursor.getInt(5),
                categoryId = cursor.getString(6),
                categoryTitle = cursor.getString(7),
                collectionId = cursor.getString(8),
                collectionSlug = cursor.getString(9),
                collectionTitle = cursor.getString(10)
            )
        }

    internal fun upsertDocument(doc: ContentDocument, entries: List<HadithItem>, contentHash: String = "") {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply {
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
            }
            db.insertWithOnConflict("content_documents", null, values, SQLiteDatabase.CONFLICT_REPLACE)
            db.delete("content_entries", "doc_id = ?", arrayOf(doc.id))
            db.delete("content_entries_fts", "doc_id = ?", arrayOf(doc.id))
            entries.forEach { entry ->
                val entryValues = ContentValues().apply {
                    put("doc_id", doc.id)
                    put("number", entry.number)
                    put("markdown", entry.plainText)
                    put("plain_text", entry.plainText)
                    put("excerpt", entry.excerpt)
                }
                db.insertWithOnConflict("content_entries", null, entryValues, SQLiteDatabase.CONFLICT_REPLACE)
                val ftsValues = ContentValues().apply {
                    put("doc_id", doc.id)
                    put("category_id", doc.categoryId)
                    put("chapter_title", doc.categoryTitle)
                    put("number", entry.number.toString())
                    put("plain_text", entry.plainText)
                    put("excerpt", entry.excerpt)
                    put("collection_slug", doc.collectionSlug)
                }
                db.insert("content_entries_fts", null, ftsValues)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    fun entries(collectionSlug: String? = null): List<LocalContentEntry> {
        val where = if (collectionSlug.isNullOrBlank()) "" else " WHERE d.collection_slug = ?"
        val args = if (collectionSlug.isNullOrBlank()) emptyArray() else arrayOf(collectionSlug)
        val result = mutableListOf<LocalContentEntry>()
        readableDatabase.rawQuery(
            "SELECT e.doc_id,d.category_id,d.category_title,e.number,e.excerpt,e.plain_text FROM content_entries e JOIN content_documents d ON d.id=e.doc_id$where ORDER BY d.sort_order,e.number",
            args
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += LocalContentEntry(
                    docId = cursor.getString(0),
                    categoryId = cursor.getString(1),
                    chapterTitle = cursor.getString(2),
                    number = cursor.getInt(3),
                    excerpt = cursor.getString(4),
                    plainText = cursor.getString(5)
                )
            }
        }
        return result
    }

    fun searchEntries(query: String, collectionSlug: String): List<LocalContentEntry> {
        val result = mutableListOf<LocalContentEntry>()
        val match = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            .joinToString(" AND ") { "${it.replace("\"", "") }*" }
        if (match.isBlank()) return result
        readableDatabase.rawQuery(
            "SELECT f.doc_id,f.category_id,f.chapter_title,CAST(f.number AS INTEGER),f.excerpt,f.plain_text FROM content_entries_fts f WHERE f.collection_slug = ? AND f.content_entries_fts MATCH ? ORDER BY f.chapter_title,CAST(f.number AS INTEGER)",
            arrayOf(collectionSlug, match)
        ).use { cursor ->
            while (cursor.moveToNext()) {
                result += LocalContentEntry(
                    docId = cursor.getString(0),
                    categoryId = cursor.getString(1),
                    chapterTitle = cursor.getString(2),
                    number = cursor.getInt(3),
                    excerpt = cursor.getString(4),
                    plainText = cursor.getString(5)
                )
            }
        }
        return result
    }

    fun randomDocument(collectionSlug: String): ContentDocument? =
        readableDatabase.rawQuery(
            "SELECT id FROM content_documents WHERE collection_slug = ? ORDER BY RANDOM() LIMIT 1",
            arrayOf(collectionSlug)
        ).use { cursor ->
            if (!cursor.moveToFirst()) null else document(cursor.getString(0))
        }

    fun randomEntry(collectionSlug: String): LocalContentEntry? =
        readableDatabase.rawQuery(
            "SELECT e.doc_id,d.category_id,d.category_title,e.number,e.excerpt,e.plain_text FROM content_entries e JOIN content_documents d ON d.id=e.doc_id WHERE d.collection_slug = ? ORDER BY RANDOM() LIMIT 1",
            arrayOf(collectionSlug)
        ).use { cursor ->
            if (!cursor.moveToFirst()) null
            else LocalContentEntry(
                docId = cursor.getString(0),
                categoryId = cursor.getString(1),
                chapterTitle = cursor.getString(2),
                number = cursor.getInt(3),
                excerpt = cursor.getString(4),
                plainText = cursor.getString(5)
            )
        }

    fun isBookmarked(docId: String, number: Int): Boolean =
        readableDatabase.rawQuery(
            "SELECT 1 FROM hadith_bookmarks WHERE doc_id = ? AND number = ?",
            arrayOf(docId, number.toString())
        ).use { it.moveToFirst() }

    fun setBookmarked(docId: String, number: Int, bookmarked: Boolean) {
        if (bookmarked) {
            writableDatabase.insertWithOnConflict(
                "hadith_bookmarks",
                null,
                ContentValues().apply {
                    put("doc_id", docId)
                    put("number", number)
                },
                SQLiteDatabase.CONFLICT_IGNORE
            )
        } else {
            writableDatabase.delete(
                "hadith_bookmarks",
                "doc_id = ? AND number = ?",
                arrayOf(docId, number.toString())
            )
        }
    }
}
