package com.muddassir.safina

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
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

@Composable
fun SafinaBottomBar(current: AppTab, onSelect: (AppTab) -> Unit) {
    val palette = LocalSafinaPalette.current
    Row(
        Modifier
            .fillMaxWidth()
            .background(palette.backdropBottom)
            .navigationBarsPadding()
            .height(64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AppTab.entries.forEach { tab ->
            val selected = tab == current
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clickable { onSelect(tab) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Box(
                    Modifier
                        .width(48.dp)
                        .height(28.dp)
                        .clip(CircleShape)
                        .background(if (selected) palette.field else Color.Transparent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        tab.icon,
                        contentDescription = tab.label,
                        tint = if (selected) palette.ink else palette.muted,
                        modifier = Modifier.size(21.dp)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Text(
                    tab.label,
                    fontSize = 11.sp,
                    color = if (selected) palette.ink else palette.muted,
                    fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                    maxLines = 1
                )
            }
        }
    }
}

data class HomeWidget(val text: String, val source: String)

/** Rectangular, widget-sized destination card with a random content widget beneath its title. */
@Composable
private fun HomeDestination(title: String, widget: HomeWidget?, onClick: () -> Unit) {
    val palette = LocalSafinaPalette.current
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 112.dp)
            .clip(RoundedCornerShape(28.dp))
            .background(SafinaSurface)
            .border(1.dp, SafinaBorder, RoundedCornerShape(28.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 24.dp, vertical = 18.dp),
        contentAlignment = Alignment.CenterStart
    ) {
        Column(Modifier.fillMaxWidth()) {
            Text(
                title,
                fontSize = 30.sp,
                lineHeight = 36.sp,
                color = SafinaInk,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.3).sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (widget != null && widget.text.isNotBlank()) {
                Spacer(Modifier.height(8.dp))
                Text(
                    widget.text,
                    fontSize = 14.sp,
                    lineHeight = 20.sp,
                    color = palette.muted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                if (widget.source.isNotBlank()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        widget.source,
                        fontSize = 10.sp,
                        lineHeight = 13.sp,
                        color = palette.accent,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 1.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

@Composable
fun HomeScreen(
    quranState: QuranHubState,
    hadithWidget: HomeWidget?,
    learnWidget: HomeWidget?,
    recentZikr: Zikr?,
    recentCount: Int,
    uploaded: List<HtmlSceneMeta>,
    thumbVersion: Int,
    onOpenQuran: () -> Unit,
    onOpenCollection: (String) -> Unit,
    onOpenZikr: (Zikr) -> Unit,
    onOpenDhikr: () -> Unit,
    onOpenSettings: () -> Unit
) {
    val palette = LocalSafinaPalette.current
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
        val quranWidget = quranState.verse?.let { verse ->
            HomeWidget(
                text = verse.text,
                source = "${verse.surahName} ${verse.surahNumber}:${verse.ayahNumber}"
            )
        }
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(bottom = 28.dp)
        ) {
            Spacer(Modifier.height(12.dp))
            HomeDestination("Quran", quranWidget) { onOpenQuran() }
            Spacer(Modifier.height(16.dp))
            HomeDestination("Hadith", hadithWidget) { onOpenCollection("hadith") }
            Spacer(Modifier.height(16.dp))
            HomeDestination("Learn Islam", learnWidget) { onOpenCollection("learn_islam") }

            Spacer(Modifier.height(32.dp))
            Text(
                "RECENTLY USED DHIKR",
                fontSize = 11.sp,
                color = palette.muted,
                letterSpacing = 1.4.sp,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(12.dp))

            if (recentZikr != null) {
                val progress = if (recentZikr.target <= 0) 0f
                else (recentCount.toFloat() / recentZikr.target).coerceIn(0f, 1f)
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(148.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .border(1.dp, SafinaBorder, RoundedCornerShape(28.dp))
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
                Box(
                    Modifier
                        .fillMaxWidth()
                        .clickable { onOpenDhikr() }
                        .padding(vertical = 18.dp),
                    contentAlignment = Alignment.CenterStart
                ) {
                    Text(
                        "Open the Dhikr tab to choose your first dhikr.",
                        fontSize = 13.sp,
                        color = palette.muted
                    )
                }
            }
        }
    }
}
