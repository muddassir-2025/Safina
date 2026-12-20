package com.muddassir.safina

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.BorderColor
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DataObject
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.HorizontalRule
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp

/** Formatting buttons above the keyboard. They work on the selected text, or on the word or line at the cursor. */
@Composable
internal fun FormatBar(
    field: TextFieldValue,
    canUndo: Boolean,
    canRedo: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onEdit: (TextFieldValue) -> Unit
) {
    val active = remember(field.text, field.selection) { activeMarks(field) }

    @Composable
    fun Mark(icon: ImageVector, label: String, mark: String) =
        FormatButton(icon, label, on = mark in active) { onEdit(toggleMark(field, mark)) }

    @Composable
    fun Line(icon: ImageVector, label: String, style: LineStyle) =
        FormatButton(icon, label) { onEdit(toggleLines(field, style)) }

    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 6.dp)
            .glass(RoundedCornerShape(18.dp))
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Mark(Icons.Filled.FormatBold, "Bold", BOLD)
        Mark(Icons.Filled.FormatItalic, "Italic", ITALIC)
        Mark(Icons.Filled.FormatStrikethrough, "Strikethrough", STRIKE)
        Mark(Icons.Filled.Code, "Monospace", MONOSPACE)
        Mark(Icons.Filled.BorderColor, "Highlight", HIGHLIGHT)
        Separator()
        FormatButton(Icons.AutoMirrored.Filled.Undo, "Undo", enabled = canUndo, onClick = onUndo)
        FormatButton(Icons.AutoMirrored.Filled.Redo, "Redo", enabled = canRedo, onClick = onRedo)
        Separator()
        Line(Icons.Filled.Title, "Heading", LineStyle.HEADING)
        Line(Icons.AutoMirrored.Filled.FormatListBulleted, "Bulleted list", LineStyle.BULLET)
        Line(Icons.Filled.FormatListNumbered, "Numbered list", LineStyle.NUMBER)
        Line(Icons.Filled.Checklist, "Checklist", LineStyle.CHECK)
        Line(Icons.Filled.FormatQuote, "Quote", LineStyle.QUOTE)
        Separator()
        FormatButton(Icons.Filled.Link, "Link") { onEdit(insertLink(field)) }
        FormatButton(Icons.Filled.DataObject, "Code block") { onEdit(toggleCodeBlock(field)) }
        FormatButton(Icons.Filled.HorizontalRule, "Divider") { onEdit(insertBlock(field, "---")) }
    }
}

@Composable
private fun Separator() {
    Box(Modifier.padding(horizontal = 4.dp).width(1.dp).height(22.dp).background(SafinaBorder))
}

@Composable
private fun FormatButton(icon: ImageVector, label: String, on: Boolean = false, enabled: Boolean = true, onClick: () -> Unit) {
    Box(
        Modifier
            .size(44.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (on) SafinaAccent.copy(alpha = 0.18f) else Color.Transparent)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            icon, contentDescription = label, modifier = Modifier.size(21.dp),
            tint = if (on) SafinaAccent else SafinaInk.copy(alpha = if (enabled) 1f else 0.3f)
        )
    }
}
