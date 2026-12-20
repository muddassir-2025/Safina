package com.muddassir.safina

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class MediaUrlTest {

    /** Any rewrite of an allowed URL can fight YouTube's own redirect and loop. */
    @Test
    fun allowedPagesAreNeverRewritten() {
        listOf(
            "https://m.youtube.com/feed/subscriptions",
            "https://www.youtube.com/feed/subscriptions?app=desktop",
            "https://m.youtube.com/watch?v=abc123&pp=xyz",
            "https://m.youtube.com/@channel/videos",
            "https://m.youtube.com/feed/subscriptions#dialog",
            "https://m.youtube.com/feed/you",
            "https://m.youtube.com/select_site",
            "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fm.youtube.com"
        ).forEach { assertEquals(it, safeMediaUrl(it)) }
    }

    @Test
    fun togglesDecideWhatOpens() {
        val none = MediaRules(search = false, home = false, shorts = false, posts = false, library = false)
        mapOf(
            "https://m.youtube.com/results?search_query=a" to none.copy(search = true),
            "https://m.youtube.com/" to none.copy(home = true),
            "https://m.youtube.com/shorts/abc?feature=x" to none.copy(shorts = true),
            "https://m.youtube.com/post/abc" to none.copy(posts = true),
            "https://m.youtube.com/@channel/posts" to none.copy(posts = true),
            "https://m.youtube.com/feed/library" to none.copy(library = true),
            "https://m.youtube.com/playlist?list=WL" to none.copy(library = true)
        ).forEach { (url, on) ->
            assertNull(url, safeMediaUrl(url, none))
            assertEquals(url, safeMediaUrl(url, on))
        }
        // The endless Shorts feed itself stays blocked.
        assertNull(safeMediaUrl("https://m.youtube.com/shorts", MediaRules()))
        assertNull(safeMediaUrl("https://m.youtube.com/shorts/", MediaRules()))
    }

    @Test
    fun everythingElseIsBlocked() {
        listOf(
            null, "", "https://m.youtube.com/", "https://m.youtube.com/results?search_query=a",
            "https://m.youtube.com/watch", "https://m.youtube.com/feed/trending",
            "https://example.com/watch?v=1", "https://youtube.com.example.com/watch?v=1", "intent://x"
        ).forEach { assertNull(it, safeMediaUrl(it)) }
    }

    @Test
    fun restrictedModeChangesOnlyItsOwnFlag() {
        val pref = "tz=Asia.Calcutta&f5=30000"
        assertEquals("$pref&f2=8000000", restrictedPref(pref, true))
        assertEquals(pref, restrictedPref("$pref&f2=8000000", false))
        assertEquals("$pref&f2=8000010", restrictedPref("f2=10&$pref", true))
        assertEquals("$pref&f2=10", restrictedPref("$pref&f2=8000010", false))
        assertEquals("f2=8000000", restrictedPref("", true))
    }
}
