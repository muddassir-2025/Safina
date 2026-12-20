package com.muddassir.safina

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/* The numbered card of every list: surahs, pages of a category and diary entries. */

@Composable
internal fun ListCard(
    number: Int,
    title: String,
    subtitle: String,
    starred: Boolean,
    onStar: () -> Unit,
    modifier: Modifier = Modifier,
    starLabel: String = if (starred) "Remove bookmark" else "Bookmark",
    /** Opened before: the number is filled in. */
    opened: Boolean = false,
    /** How far the reader got, 0 to 1. Nothing is drawn at 0. */
    progress: Float = 0f,
    menu: (@Composable () -> Unit)? = null,
    onClick: () -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(start = 14.dp, end = 4.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .heightIn(min = 40.dp)
                .widthIn(min = 40.dp)
                .clip(RoundedCornerShape(13.dp))
                .background(SafinaAccent.copy(alpha = if (opened) 0.34f else 0.14f))
                .padding(horizontal = 6.dp)
                .then(if (opened) Modifier.semantics { contentDescription = "Opened before" } else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Text(
                number.toString().padStart(2, '0'),
                fontSize = 13.sp,
                color = SafinaInk,
                fontFamily = FontFamily.Monospace,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(
                title,
                fontSize = 16.sp,
                lineHeight = 21.sp,
                color = SafinaInk,
                fontWeight = FontWeight.SemiBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle, fontSize = 13.sp, lineHeight = 18.sp, color = SafinaMuted,
                    maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
            if (progress > 0f) {
                Spacer(Modifier.height(7.dp))
                ProgressLine(progress)
            }
        }
        IconButton(onClick = onStar) {
            Icon(
                if (starred) Icons.Filled.Star else Icons.Filled.StarBorder,
                contentDescription = starLabel,
                tint = if (starred) SafinaAccent else SafinaMuted,
                modifier = Modifier.size(22.dp)
            )
        }
        menu?.invoke()
    }
}

@Composable
internal fun ProgressLine(progress: Float, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxWidth().height(3.dp).clip(CircleShape).background(SafinaInk.copy(alpha = 0.10f))) {
        Box(
            Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).fillMaxHeight().clip(CircleShape).background(SafinaAccent)
        )
    }
}

/** On top of a list: the page to go on with, and a button for a surprise. */
@Composable
internal fun ContinueCard(
    label: String,
    title: String,
    detail: String,
    progress: Float,
    surpriseLabel: String,
    onSurprise: () -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Row(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick)
            .padding(start = 18.dp, end = 14.dp, top = 15.dp, bottom = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, fontSize = 12.sp, color = SafinaAccent, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(3.dp))
            Text(
                title, fontSize = 20.sp, lineHeight = 25.sp, color = SafinaInk, fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(detail, fontSize = 12.5.sp, color = SafinaMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (progress > 0f) {
                Spacer(Modifier.height(9.dp))
                ProgressLine(progress)
            }
        }
        Spacer(Modifier.width(14.dp))
        Box(
            Modifier.size(48.dp).glass(CircleShape).clickable(onClick = onSurprise),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Filled.Shuffle, contentDescription = surpriseLabel, tint = SafinaInk, modifier = Modifier.size(21.dp))
        }
    }
}

/**
 * The last seven days as bars, today on the right. [amounts] holds one number a day;
 * with [yesNo] a day is only full or empty.
 */
@Composable
internal fun WeekCard(
    headline: String,
    detail: String,
    amounts: List<Int>,
    spoken: String,
    modifier: Modifier = Modifier,
    yesNo: Boolean = false,
    today: LocalDate = LocalDate.now()
) {
    Row(
        modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(24.dp))
            .padding(horizontal = 18.dp, vertical = 14.dp)
            .clearAndSetSemantics { contentDescription = spoken },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                headline, fontSize = 20.sp, lineHeight = 25.sp, color = SafinaInk, fontFamily = FontFamily.Serif,
                fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(detail, fontSize = 12.5.sp, lineHeight = 17.sp, color = SafinaMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.width(14.dp))
        val most = amounts.maxOrNull()?.coerceAtLeast(1) ?: 1
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.Bottom) {
            amounts.forEachIndexed { index, amount ->
                val day = today.minusDays((amounts.lastIndex - index).toLong())
                val share = if (amount <= 0) 0f else if (yesNo) 1f else (amount.toFloat() / most).coerceAtLeast(0.2f)
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Box(
                        Modifier.width(12.dp).height(if (yesNo) 12.dp else 34.dp).clip(CircleShape)
                            .background(SafinaInk.copy(alpha = 0.09f)),
                        contentAlignment = Alignment.BottomCenter
                    ) {
                        if (share > 0f) {
                            Box(Modifier.fillMaxWidth().fillMaxHeight(share).clip(CircleShape).background(SafinaAccent))
                        }
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        day.dayOfWeek.getDisplayName(TextStyle.NARROW, Locale.getDefault()),
                        fontSize = 10.sp,
                        color = if (index == amounts.lastIndex) SafinaInk else SafinaMuted,
                        fontWeight = if (index == amounts.lastIndex) FontWeight.Bold else FontWeight.Normal
                    )
                }
            }
        }
    }
}

/** Days in a row up to [today]. Today may still be empty without breaking it. */
internal fun dayStreak(today: Long, active: (Long) -> Boolean): Int {
    var day = if (active(today)) today else today - 1
    var days = 0
    while (active(day)) { days++; day-- }
    return days
}

internal fun streakText(days: Int): String = if (days == 1) "1 day in a row" else "$days days in a row"
