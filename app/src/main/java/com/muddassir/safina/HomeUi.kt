package com.muddassir.safina

import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.TextButton
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PlayCircle
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.muddassir.safina.quran.ui.QuranHubState

enum class AppTab(val label: String, val icon: ImageVector) {
    Home("Home", Icons.Filled.Home),
    Read("Read", Icons.AutoMirrored.Filled.MenuBook),
    Dhikr("Dhikr", Icons.Filled.Spa),
    Media("Media", Icons.Filled.PlayCircle)
}

/** A card on Home and what tapping it opens. */
internal data class HomeCard(
    val title: String,
    val text: String,
    val source: String = "",
    val icon: String = "",
    val accent: String = "",
    val target: ReadRequest? = null
)

/** Read in order, so Home offers the last open page. Every other category shows a random passage. */
private const val CONTINUE_READING_SLUG = "learn_islam"

/**
 * The card for one category. [pick] is the passage chosen for it earlier, kept
 * so the card does not change while the library stays the same.
 */
internal fun homeCard(collection: DisplayCollection, pick: StoredPassage?, lastReadId: String?): HomeCard {
    val base = HomeCard(
        collection.title, collection.description, "", collection.icon, collection.accent,
        ReadRequest.Category(collection.slug)
    )
    if (collection.documents.isEmpty()) return base
    if (collection.slug == CONTINUE_READING_SLUG || collection.documents.none { it.entryCount > 0 }) {
        val lastRead = collection.documents.firstOrNull { it.id == lastReadId }
        val page = lastRead ?: collection.documents.first()
        return base.copy(
            text = page.title,
            source = if (lastRead != null) "Continue reading" else "Start reading",
            target = ReadRequest.Page(collection.slug, page.id)
        )
    }
    // Nothing to pick from until the first-run indexing is done.
    if (pick == null) return base
    return base.copy(
        text = pick.excerpt,
        source = "${pick.docTitle} · ${pick.label}",
        target = ReadRequest.Passage(collection.slug, pick.docId, pick.key)
    )
}

internal const val REPOSITORY_TEXT = "Read what others have written, and publish your own."
internal const val REPOSITORY_ICON = "world"
internal const val REPOSITORY_ACCENT = "#4F8A8B"
internal const val DIARY_TEXT = "Write privately. Everything stays on this phone."
internal const val DIARY_ICON = "history"
internal const val DIARY_ACCENT = "#B5654A"

/** Widget-sized card: title, what it would open, and where that comes from. */
@Composable
private fun HomeDestination(card: HomeCard, onClick: () -> Unit) {
    val palette = LocalSafinaPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .height(180.dp)
            .glass(RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    card.title,
                    fontSize = 14.sp,
                    lineHeight = 18.sp,
                    color = palette.muted,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (card.text.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        card.text,
                        fontSize = 16.sp,
                        lineHeight = 22.sp,
                        color = SafinaInk,
                        fontFamily = FontFamily.Serif,
                        maxLines = if (card.source.isBlank()) 4 else 3,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (card.source.isNotBlank()) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        card.source,
                        fontSize = 12.sp,
                        lineHeight = 16.sp,
                        color = SafinaAccent,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            CategoryBadge(card.icon, card.accent, 44)
        }
    }
}

@Composable
internal fun HomeScreen(
    quranState: QuranHubState,
    cards: List<HomeCard>,
    /** Whether the user keeps a card here. */
    shows: (String) -> Boolean,
    onChooseCards: () -> Unit,
    recentZikr: Zikr?,
    recentCount: Int,
    uploaded: List<HtmlSceneMeta>,
    thumbVersion: Int,
    onOpenQuran: () -> Unit,
    onOpenCard: (HomeCard) -> Unit,
    onOpenRepository: () -> Unit,
    onOpenDiary: () -> Unit,
    onOpenZikr: (Zikr) -> Unit,
    onOpenDhikr: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Column(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .padding(horizontal = 26.dp)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(top = 16.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "Safina",
                fontSize = 34.sp,
                color = SafinaInk,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.34).sp,
                modifier = Modifier.weight(1f)
            )
            Box(
                Modifier
                    .size(48.dp)
                    .clickable(onClick = onOpenSettings),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(SafinaInk),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Filled.Favorite,
                        contentDescription = "Settings",
                        tint = SafinaOnInk,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        }
        val quranCard = quranState.verse.let { verse ->
            HomeCard(
                title = "Quran",
                text = verse?.text.orEmpty(),
                source = verse?.let { "${it.surahName} ${it.surahNumber}:${it.ayahNumber}" }.orEmpty()
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(top = 12.dp, bottom = LocalBottomBarSpace.current + 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (shows(QURAN_CARD)) HomeDestination(quranCard) { onOpenQuran() }
            cards.forEach { card -> HomeDestination(card) { onOpenCard(card) } }
            if (shows(REPOSITORY_CARD)) HomeDestination(
                HomeCard("Public Repository", REPOSITORY_TEXT, icon = REPOSITORY_ICON, accent = REPOSITORY_ACCENT)
            ) { onOpenRepository() }
            if (shows(DIARY_CARD)) HomeDestination(
                HomeCard("Daily Diary", DIARY_TEXT, icon = DIARY_ICON, accent = DIARY_ACCENT)
            ) { onOpenDiary() }
            if (shows(DHIKR_CARD)) { if (recentZikr != null) {
                val progress = if (recentZikr.target <= 0) 0f
                else (recentCount.toFloat() / recentZikr.target).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .border(1.dp, glassRim(), RoundedCornerShape(28.dp))
                        .clickable { onOpenZikr(recentZikr) }
                ) {
                    SceneThumb(
                        sceneId = recentZikr.sceneId,
                        version = thumbVersion,
                        modifier = Modifier.fillMaxSize(),
                        corner = 28.dp
                    )
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        Color(0xFF0A0F0B).copy(alpha = 0.30f),
                                        Color(0xFF0A0F0B).copy(alpha = 0.48f),
                                        Color(0xFF0A0F0B).copy(alpha = 0.66f)
                                    )
                                )
                            )
                    )
                    Column(
                        Modifier
                            .fillMaxSize()
                            .padding(horizontal = 22.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            sceneTitle(recentZikr.sceneId, uploaded).uppercase(),
                            fontSize = 9.sp,
                            color = Color(0xFFFDFBF3).copy(alpha = 0.76f),
                            letterSpacing = 2.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            recentZikr.arabic,
                            fontSize = 27.sp,
                            lineHeight = 36.sp,
                            color = Color(0xFFFDFBF3),
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            recentZikr.translation,
                            fontSize = 11.sp,
                            color = Color(0xFFFDFBF3).copy(alpha = 0.84f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            MiniProgress(
                                progress = progress,
                                tint = Color(0xFFFDFBF3).copy(alpha = 0.9f),
                                modifier = Modifier.width(96.dp).height(3.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                if (progress >= 1f) "$recentCount" else "$recentCount / ${recentZikr.target}",
                                fontSize = 10.5.sp,
                                color = Color(0xFFFDFBF3).copy(alpha = 0.92f),
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }
            } else {
                HomeDestination(
                    HomeCard("Dhikr", "Open the Dhikr tab to choose your first dhikr.")
                ) { onOpenDhikr() }
            } }
            TextButton(onClick = onChooseCards, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                Icon(Icons.Filled.Tune, contentDescription = null, tint = SafinaMuted, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Choose cards", fontSize = 14.sp, color = SafinaMuted, fontWeight = FontWeight.Medium)
            }
        }
    }
}
