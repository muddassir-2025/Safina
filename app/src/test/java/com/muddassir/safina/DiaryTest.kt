package com.muddassir.safina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class DiaryTest {
    @get:Rule
    val folder = TemporaryFolder()
    private val store by lazy { DiaryStore(folder.root) }
    private val picture = "0f8fad5b-d9cb-469f-a165-70867728950e"
    private val other = "7c9e6679-7425-40de-944b-e07fc1f90ae7"

    private fun entry(id: String, title: String = "Title", content: String = "Text", created: Long = 1) =
        DiaryEntry(id, title, content, created, created)

    @Test
    fun entriesComeBackExactly() {
        val tricky = entry("a", "Day: one — يوم", "\n\ntitle: not a field\n\n---\n\nnaïve\n\n").copy(bookmarked = true)
        store.save(tricky)
        store.save(entry("b", created = 5))
        assertEquals(listOf(entry("b", created = 5), tricky), store.load())
        store.save(tricky.copy(title = "two\nlines"))
        assertEquals("two lines", store.load().last().title)
    }

    @Test
    fun draftIsKeptUntilCleared() {
        assertNull(store.draft)
        store.draft = DiaryDraft(null, "", "half a thought")
        assertEquals(DiaryDraft(null, "", "half a thought"), store.draft)
        store.draft = DiaryDraft("a", "T", "")
        assertEquals(DiaryDraft("a", "T", ""), store.draft)
        store.draft = null
        assertNull(store.draft)
    }

    @Test
    fun onlyUnusedPicturesAreDeleted() {
        val files = listOf(picture, other).map(store::picture)
        files.forEach { it.parentFile!!.mkdirs(); it.writeText("x") }
        store.save(entry("a", content = "Hi\n\n![Photo](diary:$picture)"))
        store.draft = DiaryDraft(null, "", "![Photo](diary:$other)")
        store.removeUnusedPictures()
        assertTrue(files.all { it.exists() })
        store.draft = null
        store.removeUnusedPictures()
        assertEquals(listOf(true, false), files.map { it.exists() })
        // A damaged entry may be the one that shows the picture.
        File(folder.root, "entries/b.md").writeText("damaged")
        store.delete("a")
        assertTrue(files[0].exists())
        assertTrue(store.load().isEmpty())
    }

    @Test
    fun picturesAreBlocksOnlyInTheirOwnForm() {
        assertEquals(
            listOf(MdBlock.Paragraph("Before"), MdBlock.Picture(picture), MdBlock.Paragraph("After")),
            parseMarkdown("Before\n![Photo](diary:$picture)\nAfter")
        )
        assertTrue(parseMarkdown("![Photo](https://example.com/a.jpg)").single() is MdBlock.Paragraph)
        assertEquals("Before\nAfter", entry("a", content = "Before\n\n![Photo](diary:$picture)\n\nAfter").plainText.replace(Regex("\n+"), "\n"))
    }

    @Test
    fun searchFindsAllWords() {
        val found = entry("a", "Friday", "Prayed **Fajr** in the mosque")
        assertTrue(found.matches("fajr friday"))
        assertTrue(found.matches(" "))
        assertFalse(found.matches("fajr monday"))
    }
}
