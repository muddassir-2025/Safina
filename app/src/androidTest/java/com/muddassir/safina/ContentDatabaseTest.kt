package com.muddassir.safina

import android.content.Context
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Uses its own database file, so the app's library is left alone. */
@RunWith(AndroidJUnit4::class)
class ContentDatabaseTest {
    private val context: Context = InstrumentationRegistry.getInstrumentation().targetContext
    private val name = "content_database_test.db"

    @Before
    @After
    fun clean() {
        context.deleteDatabase(name)
    }

    private fun document(id: String, content: String, collection: String = "hadith") = ContentDocument(
        id = id, title = "Doc $id", content = content, excerpt = "", version = 1, sortOrder = 0,
        categoryId = "cat", categoryTitle = "Cat",
        collectionId = collection, collectionSlug = collection, collectionTitle = collection
    )

    private fun tree(vararg ids: String) = ContentTree(
        2,
        listOf(
            ContentCollection(
                "hadith", "hadith", "Hadith", "", 0, true,
                listOf(ContentCategory("cat", "Cat", "", 0, ids.mapIndexed { i, id ->
                    ContentDocMeta(id = id, title = "Renamed $id", excerpt = "", version = 1, sortOrder = i, contentHash = "", entryCount = 1)
                }))
            )
        )
    )

    @Test
    fun upgradeKeepsHadithBookmarks() {
        context.openOrCreateDatabase(name, Context.MODE_PRIVATE, null).use { db ->
            db.execSQL(
                """CREATE TABLE content_documents (id TEXT PRIMARY KEY NOT NULL, title TEXT NOT NULL, content TEXT NOT NULL,
                   excerpt TEXT NOT NULL, version INTEGER NOT NULL, sort_order INTEGER NOT NULL, category_id TEXT NOT NULL,
                   category_title TEXT NOT NULL, collection_id TEXT NOT NULL, collection_slug TEXT NOT NULL,
                   collection_title TEXT NOT NULL, content_hash TEXT NOT NULL DEFAULT '')"""
            )
            db.execSQL("CREATE TABLE content_entries (doc_id TEXT, number INTEGER)")
            db.execSQL("CREATE VIRTUAL TABLE content_entries_fts USING fts4(body)")
            db.execSQL("CREATE TABLE hadith_bookmarks (doc_id TEXT NOT NULL, number INTEGER NOT NULL, PRIMARY KEY(doc_id, number))")
            db.execSQL(
                "INSERT INTO content_documents VALUES ('d', 'Doc', ?, '', 1, 0, 'c', 'C', 'hadith', 'hadith', 'Hadith', '')",
                arrayOf("## Hadith 1\n\nOne\n\n## Hadith 2\n\nTwo\n")
            )
            db.execSQL("INSERT INTO hadith_bookmarks VALUES ('d', 2)")
            db.version = 1
        }
        ContentDatabase(context, name).use { db ->
            val kept = db.bookmarkedPassages("hadith").single()
            assertEquals("hadith-2", kept.key)
            assertEquals("Two", kept.plainText)
            assertEquals(1, db.search("one", "hadith").total)
        }
    }

    @Test
    fun unpublishedDocumentsDisappearEverywhere() {
        ContentDatabase(context, name).use { db ->
            db.upsertDocument(document("a", "## Hadith 1\n\nPatience\n"), "h")
            db.upsertDocument(document("b", "## Hadith 1\n\nPatience\n"), "h")
            db.setBookmarked("b", "hadith-1", true)
            db.reconcile(tree("a"))
            assertNull(db.document("b"))
            assertEquals(listOf("a"), db.search("patience", "hadith").items.map { it.docId })
            assertEquals(emptyList<StoredPassage>(), db.bookmarkedPassages("hadith"))
            assertNull(db.randomPassage("hadith", "a", "hadith-1"))
            assertEquals("Renamed a", db.document("a")?.title)
            // Published again: the reader's bookmark is still there.
            db.upsertDocument(document("b", "## Hadith 1\n\nPatience\n"), "h")
            assertEquals(1, db.bookmarkedPassages("hadith").size)
        }
    }

    @Test
    fun editingReplacesTheIndexAndKeepsBookmarks() {
        ContentDatabase(context, name).use { db ->
            db.upsertDocument(document("a", "## Hadith 5\n\nOld words\n"), "1")
            db.setBookmarked("a", "hadith-5", true)
            db.upsertDocument(document("a", "## Hadith 4\n\nAdded\n\n## Hadith 5\n\nNew words\n"), "2")
            assertEquals(0, db.search("old", "hadith").total)
            assertEquals("New words", db.bookmarkedPassages("hadith").single().plainText)
        }
    }

    @Test
    fun searchStaysInItsCategoryAndIgnoresArabicMarks() {
        ContentDatabase(context, name).use { db ->
            db.upsertDocument(document("a", "إِنَّمَا الأَعْمَالُ بِالنِّيَّاتِ"), "h")
            db.upsertDocument(document("b", "الأعمال", collection = "other"), "h")
            assertEquals(listOf("a"), db.search("الاعمال", "hadith").items.map { it.docId })
        }
    }
}
