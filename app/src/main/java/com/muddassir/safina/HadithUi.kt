package com.muddassir.safina

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal data class HadithCatalogItem(
    val docId: String,
    val categoryId: String,
    val chapterTitle: String,
    val number: Int,
    val excerpt: String,
    val plainText: String
)

/** Loads and parses every Hadith in a collection for search and bookmarks. */
internal suspend fun loadHadithCatalog(
    collection: DisplayCollection,
    repo: ContentRepository,
    token: String?
 ): List<HadithCatalogItem> = withContext(Dispatchers.IO) {
    val local = repo.localHadithEntries(collection.slug)
    if (local.isNotEmpty()) {
        return@withContext local.map { entry ->
            HadithCatalogItem(
                docId = entry.docId,
                categoryId = entry.categoryId,
                chapterTitle = entry.chapterTitle,
                number = entry.number,
                excerpt = entry.excerpt,
                plainText = entry.plainText
            )
        }
    }
    // Never turn opening the screen into a network fan-out. fetchTree() syncs
    // changed documents in the background; search/bookmarks use this local
    // catalog while offline and immediately after the sync completes.
    val items = mutableListOf<HadithCatalogItem>()
    for (category in collection.categories) {
        for (doc in category.documents) {
            val content = repo.cachedDocument(doc.id)?.content ?: continue
            val parsed = withContext(Dispatchers.Default) { parseHadithItems(content) }
            parsed.forEach { hadith ->
                items.add(
                    HadithCatalogItem(
                        docId = doc.id,
                        categoryId = category.id,
                        chapterTitle = category.title,
                        number = hadith.number,
                        excerpt = hadith.excerpt,
                        plainText = hadith.plainText
                    )
                )
            }
        }
    }
    items
}
/**
 * A single Hadith, presented like Quran's single-verse detail: back arrow,
 * bookmark icon in the header, chapter/number heading, the Hadith text, and
 * Copy / Bookmark buttons underneath.
 */
@Composable
fun HadithDetailScreen(
    docId: String,
    chapterTitle: String,
    hadithNumber: Int,
    repo: ContentRepository,
    token: String?,
    onBack: () -> Unit,
    onOpenHadith: (docId: String, number: Int, categoryId: String, chapterTitle: String) -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    var item by remember(docId, hadithNumber) { mutableStateOf<HadithItem?>(null) }
    var items by remember(docId, hadithNumber) { mutableStateOf<List<HadithItem>>(emptyList()) }
    var loading by remember(docId, hadithNumber) { mutableStateOf(true) }
    var error by remember(docId, hadithNumber) { mutableStateOf<String?>(null) }
    var retry by remember(docId, hadithNumber) { mutableIntStateOf(0) }
    var bookmarked by remember(docId, hadithNumber) {
        mutableStateOf(repo.isHadithBookmarked(docId, hadithNumber))
    }

    LaunchedEffect(docId, hadithNumber, retry) {
        loading = true
        error = null
        try {
            val doc = withContext(Dispatchers.IO) { repo.fetchDocument(docId, token) }
            val parsed = withContext(Dispatchers.Default) { parseHadithItems(doc.content) }
            items = parsed
            val found = parsed.firstOrNull { it.number == hadithNumber }
            if (found == null) {
                error = "This Hadith could not be found."
            } else {
                item = found
            }
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load this Hadith"
        } finally {
            loading = false
        }
    }

    fun toggleBookmark() {
        val next = !bookmarked
        repo.setHadithBookmarked(docId, hadithNumber, next)
        bookmarked = next
        toast(context, if (next) "Hadith bookmarked" else "Bookmark removed")
    }

    BackHandler { onBack() }

    Box(
        Modifier
            .fillMaxSize()
            .background(androidx.compose.ui.graphics.Color.Black.copy(alpha = 0.30f))
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .padding(start = 12.dp, end = 12.dp, top = 10.dp, bottom = 6.dp)
                .clip(RoundedCornerShape(28.dp))
                .background(SafinaSurface)
                .border(1.dp, SafinaBorder, RoundedCornerShape(28.dp))
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 20.dp, end = 12.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Hadith",
                    fontFamily = FontFamily.Serif,
                    fontSize = 25.sp,
                    color = SafinaInk,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { toggleBookmark() }) {
                    Icon(
                        if (bookmarked) Icons.Filled.Bookmark else Icons.Filled.BookmarkBorder,
                        contentDescription = if (bookmarked) "Remove bookmark" else "Bookmark",
                        tint = if (bookmarked) SafinaAccent else SafinaMuted
                    )
                }
                Box(
                    Modifier
                        .size(44.dp)
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(SafinaField)
                        .border(1.dp, SafinaBorder, androidx.compose.foundation.shape.CircleShape)
                        .clickable(onClick = onBack),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Close, contentDescription = "Close", tint = SafinaInk)
                }
            }

            when {
            loading && item == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Loading…", fontSize = 13.sp, color = SafinaMuted)
            }
            item == null -> Column(
                Modifier
                    .fillMaxSize()
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                Text(
                    error ?: "Couldn't load this Hadith",
                    fontSize = 15.sp,
                    color = SafinaInk,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(10.dp))
                TextButton(onClick = { retry++ }) {
                    Text("Retry", fontSize = 13.sp, color = SafinaAccent)
                }
            }
            else -> {
                val current = item!!
                Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(18.dp))
                    Text(
                        chapterTitle,
                        fontSize = 24.sp,
                        lineHeight = 30.sp,
                        fontFamily = FontFamily.Serif,
                        fontWeight = FontWeight.Medium,
                        color = SafinaInk,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Hadith ${current.number} of ${items.size}",
                        fontSize = 12.sp,
                        color = SafinaAccent,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.2.sp
                    )
                    Spacer(Modifier.height(20.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(1.dp)
                            .background(SafinaBorder)
                    )
                    Spacer(Modifier.height(16.dp))
                    Column(Modifier.fillMaxWidth()) {
                        current.blocks.forEach { block ->
                            MarkdownBlockView(block, "", repo.readerFontSize)
                        }
                    }
                    Spacer(Modifier.height(18.dp))
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val position = items.indexOfFirst { it.number == current.number }
                        TextButton(
                            enabled = position > 0,
                            onClick = { if (position > 0) onOpenHadith(docId, items[position - 1].number, "", chapterTitle) }
                        ) { Text("Previous", color = if (position > 0) SafinaAccent else SafinaMuted) }
                        TextButton(
                            enabled = position >= 0 && position < items.lastIndex,
                            onClick = { if (position >= 0 && position < items.lastIndex) onOpenHadith(docId, items[position + 1].number, "", chapterTitle) }
                        ) { Text("Next", color = if (position >= 0 && position < items.lastIndex) SafinaAccent else SafinaMuted) }
                    }
                     Row(
                         Modifier.fillMaxWidth(),
                         horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)
                     ) {
                         HadithPillButton(
                             label = "New Words",
                             icon = Icons.Filled.Shuffle,
                             active = true,
                             modifier = Modifier.weight(1f),
                             onClick = {
                                 repo.randomLocalHadith(BundledHadith.COLLECTION_SLUG)?.let { next ->
                                     onOpenHadith(next.docId, next.number, next.categoryId, next.chapterTitle)
                                 }
                             }
                         )
                         HadithPillButton(
                             label = "Copy",
                            icon = Icons.Filled.ContentCopy,
                            active = false,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                clipboard.setText(AnnotatedString("Hadith ${current.number}\n\n${current.plainText}"))
                                toast(context, "Hadith copied")
                            }
                        )
                    }
                }
            }
            }
        }
    }
}

@Composable
private fun HadithPillButton(
    label: String,
    icon: ImageVector,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val tint = if (active) SafinaAccent else SafinaInk
    Box(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(50))
            .background(SafinaField)
            .border(1.dp, if (active) SafinaAccent.copy(alpha = 0.5f) else SafinaBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                fontSize = 13.sp,
                color = tint,
                fontWeight = FontWeight.Medium,
                maxLines = 1
            )
        }
    }
}
