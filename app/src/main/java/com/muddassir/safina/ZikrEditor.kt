package com.muddassir.safina

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.UUID

private class DhikrPreset(val name: String, val arabic: String, val translation: String)

/** Common dhikr that fill in the form with one tap. */
private val DhikrPresets = listOf(
    DhikrPreset("SubhanAllah", "سُبْحَانَ اللَّهِ", "SubhanAllah · Glory be to Allah"),
    DhikrPreset("Alhamdulillah", "الْحَمْدُ لِلَّهِ", "Alhamdulillah · All praise is for Allah"),
    DhikrPreset("Allahu Akbar", "اللَّهُ أَكْبَرُ", "Allahu Akbar · Allah is the Greatest"),
    DhikrPreset("La ilaha illallah", "لَا إِلَٰهَ إِلَّا اللَّهُ", "La ilaha illallah · There is no god but Allah"),
    DhikrPreset("Astaghfirullah", "أَسْتَغْفِرُ اللَّهَ", "Astaghfirullah · I seek Allah's forgiveness")
)

private val Danger = Color(0xFFB06A5C)

/** Full page for creating or editing one dhikr card. */
@Composable
fun ZikrEditorScreen(
    existing: Zikr?,
    cards: List<Zikr>,
    uploaded: List<HtmlSceneMeta>,
    thumbVersion: Int,
    onDismiss: () -> Unit,
    onSave: (Zikr) -> Unit,
    onDelete: (Zikr) -> Unit
) {
    val firstScene = remember { existing?.sceneId ?: Scenes.all.first().id }
    var arabic by remember { mutableStateOf(existing?.arabic.orEmpty()) }
    var translation by remember { mutableStateOf(existing?.translation.orEmpty()) }
    var targetText by remember { mutableStateOf((existing?.target ?: 100).toString()) }
    var sceneId by remember { mutableStateOf(firstScene) }
    var confirmDelete by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }

    val target = targetText.toIntOrNull()?.takeIf { it in 1..100_000 }
    val valid = arabic.isNotBlank() && target != null
    val changed = arabic != existing?.arabic.orEmpty() || translation != existing?.translation.orEmpty() ||
        targetText != (existing?.target ?: 100).toString() || sceneId != firstScene
    fun close() {
        if (changed) confirmDiscard = true else onDismiss()
    }
    BackHandler { close() }

    val choices = remember(uploaded) {
        uploaded.map { "$HTML_SCENE_PREFIX${it.id}" } + Scenes.all.map { it.id }
    }
    // Opens on the scene already in use, so the selected picture is always in view.
    val sceneRow = rememberLazyListState((choices.indexOf(firstScene)).coerceAtLeast(0))

    Column(
        Modifier
            .fillMaxSize()
            .background(LocalSafinaPalette.current.backdropBottom)
            // Keeps taps from reaching the screen underneath.
            .pointerInput(Unit) { detectTapGestures { } }
            .statusBarsPadding()
            .imePadding()
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 6.dp, end = 10.dp, top = 6.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { close() }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
            }
            Text(
                if (existing == null) "New dhikr" else "Edit dhikr",
                fontSize = 24.sp,
                color = SafinaInk,
                fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f).padding(start = 4.dp)
            )
            if (existing != null) {
                TextButton(onClick = { confirmDelete = true }) {
                    Text("Delete", fontSize = 14.sp, color = Danger)
                }
            }
        }

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(top = 6.dp, bottom = 24.dp)
        ) {
            DhikrPreview(
                arabic = arabic,
                translation = translation,
                target = target,
                sceneId = sceneId,
                sceneName = sceneTitle(sceneId, uploaded),
                thumbVersion = thumbVersion
            )

            if (existing == null) {
                Spacer(Modifier.height(16.dp))
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(DhikrPresets, key = { it.name }) { preset ->
                        EditorChip(preset.name, selected = arabic == preset.arabic) {
                            arabic = preset.arabic
                            translation = preset.translation
                        }
                    }
                }
            }

            Spacer(Modifier.height(22.dp))
            EditorLabel("Scene")
            LazyRow(
                state = sceneRow,
                contentPadding = PaddingValues(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(choices, key = { it }) { id ->
                    SceneChoice(
                        sceneId = id,
                        title = sceneTitle(id, uploaded),
                        selected = sceneId == id,
                        thumbVersion = thumbVersion,
                        onClick = { sceneId = id }
                    )
                }
            }

            Spacer(Modifier.height(22.dp))
            EditorLabel("Arabic")
            EditorField(
                value = arabic,
                onChange = { arabic = it.take(240) },
                placeholder = "أَسْتَغْفِرُ اللَّهَ",
                fontSize = 25,
                lineHeight = 40,
                minHeight = 70.dp,
                rtl = true
            )

            Spacer(Modifier.height(18.dp))
            EditorLabel("Meaning (optional)")
            EditorField(
                value = translation,
                onChange = { translation = it.take(160) },
                placeholder = "Astaghfirullah · I seek Allah's forgiveness",
                fontSize = 15,
                lineHeight = 22,
                minHeight = 52.dp
            )

            Spacer(Modifier.height(18.dp))
            EditorLabel("Target")
            Row(
                Modifier
                    .padding(horizontal = 20.dp)
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(SafinaSurface)
                    .border(1.dp, SafinaBorder, RoundedCornerShape(18.dp))
                    .padding(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StepButton("\u2212", "One less") {
                    targetText = ((target ?: 2) - 1).coerceAtLeast(1).toString()
                }
                BasicTextField(
                    value = targetText,
                    onValueChange = { new -> targetText = new.filter { it.isDigit() }.take(6) },
                    singleLine = true,
                    cursorBrush = SolidColor(SafinaAccent),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    textStyle = TextStyle(
                        fontSize = 26.sp,
                        fontFamily = FontFamily.Serif,
                        color = if (target != null) SafinaInk else Danger,
                        textAlign = TextAlign.Center
                    ),
                    modifier = Modifier.weight(1f)
                )
                StepButton("+", "One more") {
                    targetText = ((target ?: 0) + 1).coerceAtMost(100_000).toString()
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(33, 99, 100, 1000).forEach { preset ->
                    EditorChip("$preset", selected = target == preset, modifier = Modifier.weight(1f)) {
                        targetText = "$preset"
                    }
                }
            }
        }

        Box(Modifier.fillMaxWidth().height(1.dp).background(SafinaBorder))
        Button(
            enabled = valid,
            onClick = {
                onSave(
                    Zikr(
                        id = existing?.id ?: "card_${UUID.randomUUID().toString().replace("-", "").take(12)}",
                        arabic = arabic.trim(),
                        translation = translation.trim(),
                        target = target ?: return@Button,
                        sceneId = sceneId,
                        count = existing?.let { z -> cards.firstOrNull { it.id == z.id }?.count } ?: 0
                    )
                )
            },
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = SafinaInk, contentColor = SafinaOnInk,
                disabledContainerColor = SafinaInk.copy(alpha = 0.08f), disabledContentColor = SafinaMuted
            ),
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .height(52.dp)
        ) {
            Text(
                when {
                    arabic.isBlank() -> "Add the Arabic text to save"
                    target == null -> "Choose a target from 1 to 100,000"
                    existing == null -> "Create dhikr"
                    else -> "Save changes"
                },
                fontSize = 15.sp,
                fontWeight = FontWeight.Medium
            )
        }
    }

    if (confirmDiscard) {
        AlertDialog(
            onDismissRequest = { confirmDiscard = false },
            confirmButton = { TextButton(onClick = onDismiss) { Text("Discard", color = Danger) } },
            dismissButton = { TextButton(onClick = { confirmDiscard = false }) { Text("Keep editing") } },
            title = { Text("Discard your changes?") }
        )
    }
    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    onDelete(existing)
                }) { Text("Delete", color = Danger) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            },
            title = { Text("Delete this dhikr?") },
            text = { Text("It will be removed, along with its saved count.") }
        )
    }
}

/** The dhikr as it will look, over the picture of the chosen scene. */
@Composable
private fun DhikrPreview(
    arabic: String,
    translation: String,
    target: Int?,
    sceneId: String,
    sceneName: String,
    thumbVersion: Int
) {
    Box(
        Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .height(190.dp)
            .clip(RoundedCornerShape(24.dp)),
        contentAlignment = Alignment.Center
    ) {
        SceneThumb(sceneId = sceneId, version = thumbVersion, modifier = Modifier.fillMaxSize(), corner = 24.dp)
        Box(Modifier.fillMaxSize().background(Color(0xFF0E1311).copy(alpha = 0.42f)))
        Column(
            Modifier.padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                arabic.ifBlank { "Your dhikr" },
                fontSize = if (arabic.length > 60) 20.sp else 30.sp,
                lineHeight = if (arabic.length > 60) 32.sp else 46.sp,
                color = Color.White.copy(alpha = if (arabic.isBlank()) 0.7f else 1f),
                textAlign = TextAlign.Center,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (translation.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    translation, fontSize = 13.sp, lineHeight = 18.sp, color = Color.White.copy(alpha = 0.88f),
                    textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
        }
        Text(
            if (target == null) sceneName else "$sceneName · $target times",
            fontSize = 12.sp,
            color = Color.White.copy(alpha = 0.88f),
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 12.dp)
        )
    }
}

@Composable
private fun EditorLabel(label: String) {
    Text(
        label,
        fontSize = 14.sp,
        color = SafinaInk,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 8.dp)
    )
}

@Composable
private fun EditorChip(label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(40.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) SafinaInk else SafinaSurface)
            .border(1.dp, if (selected) Color.Transparent else SafinaBorder, RoundedCornerShape(20.dp))
            .selectable(selected = selected, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 13.5.sp, maxLines = 1, color = if (selected) SafinaOnInk else SafinaInk)
    }
}

@Composable
private fun EditorField(
    value: String,
    onChange: (String) -> Unit,
    placeholder: String,
    fontSize: Int,
    lineHeight: Int,
    minHeight: Dp,
    rtl: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val style = TextStyle(
        fontSize = fontSize.sp,
        lineHeight = lineHeight.sp,
        color = SafinaInk,
        textAlign = if (rtl) TextAlign.Right else TextAlign.Left,
        textDirection = if (rtl) TextDirection.Rtl else TextDirection.Content
    )
    BasicTextField(
        value = value,
        onValueChange = onChange,
        textStyle = style,
        cursorBrush = SolidColor(SafinaAccent),
        modifier = Modifier
            .padding(horizontal = 20.dp)
            .fillMaxWidth()
            .onFocusChanged { focused = it.isFocused },
        decorationBox = { field ->
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = minHeight)
                    .clip(RoundedCornerShape(18.dp))
                    .background(SafinaSurface)
                    .border(
                        if (focused) 1.5.dp else 1.dp,
                        if (focused) SafinaAccent else SafinaBorder,
                        RoundedCornerShape(18.dp)
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                propagateMinConstraints = true
            ) {
                if (value.isEmpty()) {
                    Text(
                        placeholder,
                        style = style.copy(color = SafinaMuted.copy(alpha = 0.55f)),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                field()
            }
        }
    )
}

@Composable
private fun StepButton(label: String, description: String, onClick: () -> Unit) {
    Box(
        Modifier
            .size(48.dp)
            .clip(CircleShape)
            .background(SafinaField)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 21.sp, color = SafinaInk)
    }
}

@Composable
private fun SceneChoice(
    sceneId: String,
    title: String,
    selected: Boolean,
    thumbVersion: Int,
    onClick: () -> Unit
) {
    val borderColor by animateColorAsState(if (selected) SafinaAccent else SafinaBorder, label = "sceneBorder")
    Column(
        Modifier
            .width(104.dp)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(138.dp)
                .clip(RoundedCornerShape(20.dp))
                .border(if (selected) 2.5.dp else 1.dp, borderColor, RoundedCornerShape(20.dp))
                .padding(if (selected) 4.dp else 0.dp)
        ) {
            SceneThumb(
                sceneId = sceneId,
                version = thumbVersion,
                modifier = Modifier.fillMaxSize(),
                corner = if (selected) 16.dp else 20.dp
            )
            if (selected) {
                Box(
                    Modifier.align(Alignment.TopEnd).padding(6.dp).size(22.dp).clip(CircleShape).background(SafinaAccent),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Filled.Check, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            fontSize = 12.5.sp,
            color = if (selected) SafinaInk else SafinaMuted,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            textAlign = TextAlign.Center
        )
    }
}
