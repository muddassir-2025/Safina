package com.muddassir.safina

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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun DhikrScreen(
    cards: List<Zikr>,
    counts: Map<String, Int>,
    uploaded: List<HtmlSceneMeta>,
    thumbVersion: Int,
    time: Float,
    onOpen: (Zikr) -> Unit,
    onNew: () -> Unit,
    onEdit: (Zikr) -> Unit,
    onDelete: (Zikr) -> Unit,
    onOpenStudio: () -> Unit,
    onUpload: () -> Unit,
    onReorder: (Int, Int) -> Unit
) {
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val visible = remember(cards, query, uploaded) {
        val needle = query.trim()
        if (needle.isEmpty()) cards
        else cards.filter { z ->
            z.arabic.contains(needle, ignoreCase = true) ||
                z.translation.contains(needle, ignoreCase = true) ||
                sceneTitle(z.sceneId, uploaded).contains(needle, ignoreCase = true)
        }
    }
    AppBackdrop(time) {
        Column(
            Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .statusBarsPadding()
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(start = 24.dp, end = 14.dp, top = 14.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Dhikr",
                    fontSize = 30.sp,
                    color = SafinaInk,
                    fontFamily = FontFamily.Serif,
                    letterSpacing = 0.3.sp,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    searching = !searching
                    if (!searching) query = ""
                }) {
                    Icon(Icons.Filled.Search, contentDescription = "Search dhikr", tint = SafinaInk.copy(alpha = 0.85f))
                }
                IconButton(onClick = onNew) {
                    Icon(Icons.Filled.Add, contentDescription = "New dhikr", tint = SafinaInk.copy(alpha = 0.9f))
                }
            }
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DhikrPill("Scene Studio", onClick = onOpenStudio, modifier = Modifier.weight(1f))
                DhikrPill("Upload HTML", onClick = onUpload, modifier = Modifier.weight(1f))
                DhikrPill("New Dhikr", primary = true, onClick = onNew, modifier = Modifier.weight(1f))
            }
            if (searching) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 10.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(SafinaField)
                        .border(1.dp, SafinaBorder, RoundedCornerShape(16.dp))
                        .padding(horizontal = 13.dp, vertical = 11.dp)
                ) {
                    if (query.isEmpty()) {
                        Text("Search dhikr", fontSize = 13.sp, color = SafinaMuted.copy(alpha = 0.75f))
                    }
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        cursorBrush = SolidColor(SafinaAccent),
                        textStyle = TextStyle(fontSize = 13.5.sp, color = SafinaInk),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (query.isBlank()) "YOUR DHIKR" else "RESULTS",
                    fontSize = 8.5.sp,
                    color = SafinaMuted.copy(alpha = 0.85f),
                    letterSpacing = 2.2.sp,
                    fontWeight = FontWeight.Medium
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "${if (query.isBlank()) cards.size else visible.size}",
                    fontSize = 10.sp,
                    color = SafinaMuted.copy(alpha = 0.7f)
                )
            }
            Spacer(Modifier.height(8.dp))
            if (cards.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No dhikr yet", fontSize = 18.sp, color = SafinaInk)
                        Spacer(Modifier.height(6.dp))
                        Text("Create your first dhikr card to begin.", fontSize = 12.sp, color = SafinaMuted)
                        Spacer(Modifier.height(14.dp))
                        DhikrPill("New Dhikr", primary = true, onClick = onNew)
                    }
                }
            } else if (visible.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("Nothing matches", fontSize = 18.sp, color = SafinaInk)
                        Spacer(Modifier.height(6.dp))
                        Text("Try another word, or search by scene name.", fontSize = 12.sp, color = SafinaMuted)
                    }
                }
            } else {
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    ReorderableCardList(
                        cards = visible,
                        counts = counts,
                        uploaded = uploaded,
                        thumbVersion = thumbVersion,
                        draggable = query.isBlank(),
                        onOpen = onOpen,
                        onEdit = onEdit,
                        onDelete = onDelete,
                        onReorder = onReorder
                    )
                }
            }
        }
    }
}

@Composable
private fun DhikrPill(
    label: String,
    primary: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier
            .clip(RoundedCornerShape(50))
            .background(if (primary) SafinaInk else SafinaField)
            .border(1.dp, if (primary) SafinaInk else SafinaBorder, RoundedCornerShape(50))
            .clickable(onClick = onClick)
            .padding(vertical = 9.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 11.sp,
            color = if (primary) SafinaOnInk else SafinaInk,
            fontWeight = FontWeight.Medium,
            maxLines = 1
        )
    }
}
