package com.muddassir.safina

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DragHandle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val QURAN_CARD = "quran"
internal const val REPOSITORY_CARD = "repository"
internal const val DIARY_CARD = "diary"
internal const val DHIKR_CARD = "dhikr"
internal fun categoryCard(slug: String) = "category:$slug"
internal fun pageCard(docId: String) = "page:$docId"

/** Cards with a switch, listed even when they are off. The others are added from Read. */
private val SWITCH_CARDS = setOf(
    QURAN_CARD, categoryCard(BundledHadith.COLLECTION_SLUG), categoryCard("nothing_but_facts"), REPOSITORY_CARD, DIARY_CARD, DHIKR_CARD
)

/** A card as listed when arranging Home. */
internal data class HomeEntry(
    val key: String, val title: String, val subtitle: String,
    val on: Boolean = true, val hasSwitch: Boolean = false
)

/** The cards on Home, in order. */
internal fun homeEntries(tree: ContentTree?, chosen: Map<String, Boolean>, order: List<String>) =
    homeCardList(tree, chosen, order).filter { it.on }

/**
 * The cards on Home and those with a switch, in order. [chosen] is what the user added or removed; a
 * category they never touched follows the admin's setting. What is no longer
 * published is left out. Cards that aren't in [order] come last.
 */
internal fun homeCardList(tree: ContentTree?, chosen: Map<String, Boolean>, order: List<String>): List<HomeEntry> {
    val all = buildList {
        fun add(key: String, title: String, subtitle: String, byDefault: Boolean) {
            val on = chosen[key] ?: byDefault
            val hasSwitch = key in SWITCH_CARDS
            if (on || hasSwitch) add(HomeEntry(key, title, subtitle, on, hasSwitch))
        }
        add(QURAN_CARD, "Quran", "", true)
        tree?.collections.orEmpty().forEach { add(categoryCard(it.slug), it.title, "Category", it.showOnHome) }
        add(REPOSITORY_CARD, "Public Repository", "", false)
        add(DIARY_CARD, "Daily Diary", "", false)
        add(DHIKR_CARD, "Dhikr", "The dhikr you used last", true)
        tree?.collections.orEmpty().forEach { collection ->
            collection.categories.flatMap { it.documents }.forEach { add(pageCard(it.id), it.title, collection.title, false) }
        }
    }
    val places = order.withIndex().associate { (index, key) -> key to index }
    return all.sortedBy { places[it.key] ?: Int.MAX_VALUE }
}

/** What this user keeps on Home and in which order, stored on the device. */
internal class HomeChoices(context: Context) {
    private val prefs = context.getSharedPreferences("home_cards", Context.MODE_PRIVATE)

    var chosen by mutableStateOf(prefs.all.mapNotNull { (key, on) -> (on as? Boolean)?.let { key to it } }.toMap())
        private set
    var order by mutableStateOf(prefs.getString(ORDER, null)?.split('\n').orEmpty())
        private set

    fun set(key: String, on: Boolean) {
        chosen = chosen + (key to on)
        prefs.edit().putBoolean(key, on).apply()
        // Added again, it comes last like any new card. One with a switch keeps its place.
        if (key in order && key !in SWITCH_CARDS) arrange(order - key)
    }

    fun arrange(keys: List<String>) {
        order = keys
        prefs.edit().putString(ORDER, keys.joinToString("\n")).apply()
    }

    private companion object { const val ORDER = "order" }
}

/** The menu entry that puts a card of Read on Home or takes it off. */
@Composable
internal fun homeMenuEntry(choices: HomeChoices, key: String, byDefault: Boolean = false): Pair<String, () -> Unit> {
    val context = LocalContext.current
    val on = choices.chosen[key] ?: byDefault
    return (if (on) "Remove from Home" else "Add to Home") to {
        choices.set(key, !on)
        toast(context, if (on) "Removed from Home" else "Added to Home")
    }
}

/** The cards with a switch and what was added from Read, however much there is in Read. */
@Composable
internal fun HomeCardsScreen(tree: ContentTree?, choices: HomeChoices, onOpenRead: () -> Unit, onClose: () -> Unit) {
    BackHandler { onClose() }
    val entries = homeCardList(tree, choices.chosen, choices.order)
    val keys = entries.map { it.key }
    val listState = rememberLazyListState()
    val reorder = rememberDragReorder(listState, keys)
    var removing by remember { mutableStateOf<HomeEntry?>(null) }
    removing?.let { entry ->
        ConfirmDialog(
            "Remove “${entry.title}” from Home?",
            "It stays in Read, and you can add it back from there.",
            confirm = "Remove", danger = true, onDismiss = { removing = null }
        ) {
            removing = null
            choices.set(entry.key, false)
        }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Cards on Home", onClose)
        Text(
            "Hold and drag to change the order. To add another category or page, tap its three dots in Read and choose Add to Home.",
            fontSize = 13.sp, lineHeight = 19.sp, color = SafinaMuted,
            modifier = Modifier.padding(start = 22.dp, end = 22.dp, bottom = 10.dp)
        )
        CardList(listState) {
            items(reorder.arrange(entries) { it.key }, key = { it.key }) { entry ->
                Row(
                    draggableCard(reorder, entry.key, keys) { from, to ->
                        choices.arrange(keys.toMutableList().apply { add(to, removeAt(from)) })
                    }
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(16.dp))
                        .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.DragHandle, contentDescription = null, tint = SafinaMuted)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            entry.title, fontSize = 15.sp, color = if (entry.on) SafinaInk else SafinaMuted, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        if (entry.subtitle.isNotBlank()) Text(
                            entry.subtitle, fontSize = 12.sp, color = SafinaMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (entry.hasSwitch) Switch(
                        checked = entry.on,
                        onCheckedChange = { choices.set(entry.key, it) },
                        modifier = Modifier.padding(end = 8.dp).semantics { contentDescription = "${entry.title} on Home" }
                    ) else IconButton(onClick = { removing = entry }) {
                        Icon(Icons.Filled.Close, contentDescription = "Remove ${entry.title} from Home", tint = SafinaMuted)
                    }
                }
            }
            item(key = "add") {
                Column {
                    Spacer(Modifier.height(14.dp))
                    AdminActionButton("Add cards from Read", onOpenRead, Modifier.fillMaxWidth())
                }
            }
        }
    }
}
