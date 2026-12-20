package com.muddassir.safina

import org.junit.Assert.assertEquals
import org.junit.Test

class HomeCardsTest {
    private fun collection(slug: String, onHome: Boolean) = ContentCollection(
        id = slug, slug = slug, title = slug, description = "", sortOrder = 0, isSystem = false,
        categories = emptyList(), showOnHome = onHome
    )

    private val tree = ContentTree(version = 1, collections = listOf(collection("hadith", true), collection("facts", false)))

    private fun keys(chosen: Map<String, Boolean> = emptyMap(), order: List<String> = emptyList()) =
        homeEntries(tree, chosen, order).map { it.key }

    @Test
    fun startsWithTheAdminsChoice() = assertEquals(listOf("quran", "category:hadith", "dhikr"), keys())

    @Test
    fun theUserDecides() = assertEquals(
        listOf("category:hadith", "category:facts", "diary", "dhikr"),
        keys(mapOf("quran" to false, "category:facts" to true, "diary" to true))
    )

    @Test
    fun newCardsComeLastAndMissingOnesAreLeftOut() = assertEquals(
        listOf("dhikr", "quran", "category:hadith", "diary"),
        keys(mapOf("diary" to true, "page:gone" to true), listOf("dhikr", "category:removed", "quran"))
    )
}
