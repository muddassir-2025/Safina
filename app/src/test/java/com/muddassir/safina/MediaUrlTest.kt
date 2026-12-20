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
            "https://accounts.google.com/ServiceLogin?continue=https%3A%2F%2Fm.youtube.com"
        ).forEach { assertEquals(it, safeMediaUrl(it)) }
    }

    @Test
    fun shortsOpenAsASingleVideoOnTheSameHost() {
        assertEquals("https://m.youtube.com/watch?v=abc", safeMediaUrl("https://m.youtube.com/shorts/abc?feature=x"))
    }

    @Test
    fun everythingElseIsBlocked() {
        listOf(
            null, "", "https://m.youtube.com/", "https://m.youtube.com/results?search_query=a",
            "https://m.youtube.com/watch", "https://m.youtube.com/feed/trending",
            "https://example.com/watch?v=1", "https://youtube.com.example.com/watch?v=1", "intent://x"
        ).forEach { assertNull(it, safeMediaUrl(it)) }
    }
}
