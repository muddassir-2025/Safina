package com.muddassir.safina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ContentEditsTest {

    private fun doc(id: String) = DraftDoc(id, "Title $id", "Text $id", 0)
    private fun holder(id: String, vararg docs: String) = DraftCategory(id, "Holder $id", "", 0, docs.map(::doc))
    private fun collection(vararg holders: DraftCategory, id: String = "c") =
        DraftCollection(id, id, id, "", 0, false, holders.toList())

    private fun DraftCollection.order() = documents().map { it.id }

    @Test
    fun movingWithinAHolderKeepsIt() {
        val moved = collection(holder("h", "a", "b", "c")).moveDocument("c", -1)
        assertEquals(listOf("a", "c", "b"), moved.order())
        assertEquals(listOf("h"), moved.categories.map { it.id })
    }

    @Test
    fun movingAcrossHoldersKeepsEveryDocumentAndUniqueIds() {
        val moved = collection(holder("h1", "a", "b"), holder("h2", "c")).moveDocument("c", -1)
        assertEquals(listOf("a", "c", "b"), moved.order())
        val ids = moved.categories.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertTrue(ids.containsAll(listOf("h1", "h2")))
    }

    @Test
    fun movingPastTheEndsChangesNothing() {
        val start = collection(holder("h", "a", "b"))
        assertEquals(start, start.moveDocument("a", -1))
        assertEquals(start, start.moveDocument("b", 1))
    }

    @Test
    fun addedDocumentsGoLast() {
        val added = collection(holder("h", "a")).addDocuments(listOf(doc("b"), doc("c")))
        assertEquals(listOf("a", "b", "c"), added.order())
    }

    @Test
    fun removingTheLastDocumentRemovesItsHolder() {
        val left = collection(holder("h1", "a"), holder("h2", "b")).removeDocument("a")
        assertEquals(listOf("h2"), left.categories.map { it.id })
    }

    @Test
    fun renamingFollowsOnlyAHolderMadeForThatDocument() {
        val own = collection().addDocuments(listOf(doc("a"))).updateDocument("a", "New", "x")
        assertEquals("New", own.categories.single().title)
        val chapter = collection(holder("h", "a")).updateDocument("a", "New", "x")
        assertEquals("Holder h", chapter.categories.single().title)
        assertEquals("New", chapter.documents().single().title)
    }

    @Test
    fun movingToAnotherCategory() {
        val snapshot = DraftSnapshot(listOf(collection(holder("h", "a", "b"), id = "one"), collection(id = "two")))
        val moved = snapshot.moveDocumentTo("a", "two")
        assertEquals(listOf("b"), moved.collections[0].order())
        assertEquals(listOf("a"), moved.collections[1].order())
    }

    @Test
    fun offlineBookmarksSurviveSigningIn() {
        assertEquals(setOf("server", "offline"), mergeBookmarks(setOf("server"), setOf("+offline")))
        assertEquals(setOf("kept"), mergeBookmarks(setOf("kept", "removed"), setOf("-removed")))
    }
}
