package com.muddassir.safina

import android.content.Context

/** Plain-text excerpt for Home widgets, skipping Markdown headings. */
internal fun homeWidgetExcerpt(markdown: String, fallback: String = ""): String {
    val body = markdown.lineSequence()
        .filterNot { it.trimStart().startsWith("#") }
        .joinToString("\n")
    val plain = markdownToPlainText(body).replace(Regex("\\s+"), " ").trim()
        .ifBlank { fallback.trim() }
    return if (plain.length <= 180) plain else plain.take(179).trimEnd() + "…"
}

/**
 * Offline fallback for the six bundled Hadith chapters. Used when the deployed
 * backend has no published Hadith documents yet, so the device still shows the
 * category cards, chapter subcards and readers.
 */
internal object BundledHadith {
    const val COLLECTION_ID = "system:hadith"
    const val COLLECTION_SLUG = "hadith"
    const val COLLECTION_TITLE = "Hadith"
    const val COLLECTION_DESCRIPTION = "Prophetic traditions and collections"

    private data class Chapter(
        val categoryId: String,
        val docId: String,
        val title: String,
        val asset: String
    )

    data class Doc(
        val id: String,
        val title: String,
        val content: String,
        val excerpt: String,
        val sortOrder: Int,
        val categoryId: String,
        val categoryTitle: String
    ) {
        fun toContentDocument(): ContentDocument = ContentDocument(
            id = id,
            title = title,
            content = content,
            excerpt = excerpt,
            version = 1,
            sortOrder = 0,
            categoryId = categoryId,
            categoryTitle = categoryTitle,
            collectionId = COLLECTION_ID,
            collectionSlug = COLLECTION_SLUG,
            collectionTitle = COLLECTION_TITLE
        )
    }

    private val chapters = listOf(
        Chapter(
            "11111111-1111-4111-8111-111111111201",
            "11111111-1111-4111-8111-111111111101",
            "Introduction – Iman",
            "hadith/01-introduction-iman.md"
        ),
        Chapter(
            "11111111-1111-4111-8111-111111111202",
            "11111111-1111-4111-8111-111111111102",
            "Salat – Prayers",
            "hadith/02-salat-prayers.md"
        ),
        Chapter(
            "11111111-1111-4111-8111-111111111203",
            "11111111-1111-4111-8111-111111111103",
            "Ilm and Dhikr",
            "hadith/03-ilm-and-dhikr.md"
        ),
        Chapter(
            "11111111-1111-4111-8111-111111111204",
            "11111111-1111-4111-8111-111111111104",
            "Ikram-ul-Muslim",
            "hadith/04-ikram-ul-muslim.md"
        ),
        Chapter(
            "11111111-1111-4111-8111-111111111205",
            "11111111-1111-4111-8111-111111111105",
            "Sincerity of Intention",
            "hadith/05-sincerity-of-intention.md"
        ),
        Chapter(
            "11111111-1111-4111-8111-111111111206",
            "11111111-1111-4111-8111-111111111106",
            "Dawat and Tabligh",
            "hadith/06-dawat-and-tabligh.md"
        )
    )

    @Volatile
    private var cached: List<Doc>? = null

    fun docs(context: Context): List<Doc> {
        cached?.let { return it }
        return synchronized(this) {
            cached ?: chapters.mapIndexed { index, chapter ->
                val content = context.assets
                    .open(chapter.asset)
                    .bufferedReader(Charsets.UTF_8)
                    .use { it.readText() }
                val excerpt = homeWidgetExcerpt(content)
                Doc(
                    id = chapter.docId,
                    title = chapter.title,
                    content = content,
                    excerpt = excerpt,
                    sortOrder = index,
                    categoryId = chapter.categoryId,
                    categoryTitle = chapter.title
                )
            }.also { cached = it }
        }
    }

    fun categories(context: Context): List<ContentCategory> = docs(context).map { doc ->
        ContentCategory(
            id = doc.categoryId,
            title = doc.categoryTitle,
            description = "",
            sortOrder = doc.sortOrder,
            documents = listOf(
                ContentDocMeta(
                    id = doc.id,
                    title = doc.title,
                    excerpt = doc.excerpt,
                    sortOrder = 0,
                    version = 1
                )
            )
        )
    }

    fun doc(context: Context, id: String): Doc? = docs(context).firstOrNull { it.id == id }

    fun random(context: Context): Doc? = docs(context).randomOrNull()
}
