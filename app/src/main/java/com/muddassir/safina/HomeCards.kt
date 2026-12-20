package com.muddassir.safina

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val QURAN_CARD = "quran"
internal const val REPOSITORY_CARD = "repository"
internal const val DIARY_CARD = "diary"
internal const val DHIKR_CARD = "dhikr"

/** A card that can be on Home. [byDefault] counts until the user decides. */
internal data class HomeOption(val key: String, val title: String, val subtitle: String, val byDefault: Boolean)

/** Everything that can be on Home, in the order it is shown there. */
internal fun homeOptions(tree: ContentTree?): List<HomeOption> = buildList {
    add(HomeOption(QURAN_CARD, "Quran", "A verse to open the Quran with", true))
    tree?.collections.orEmpty().filter { it.showOnHome || it.showOnRead }.forEach {
        add(HomeOption(categoryCard(it.slug), it.title, it.description, it.showOnHome))
    }
    add(HomeOption(REPOSITORY_CARD, "Public Repository", "Files people have published", false))
    add(HomeOption(DIARY_CARD, "Daily Diary", "Your private diary", false))
    add(HomeOption(DHIKR_CARD, "Dhikr", "The dhikr you used last", true))
}

internal fun categoryCard(slug: String) = "category:$slug"

/** The cards this user switched on or off, kept on the device. */
internal class HomeChoices(context: Context) {
    private val prefs = context.getSharedPreferences("home_cards", Context.MODE_PRIVATE)

    var chosen by mutableStateOf(prefs.all.mapNotNull { (key, on) -> (on as? Boolean)?.let { key to it } }.toMap())
        private set

    fun shows(key: String, byDefault: Boolean): Boolean = chosen[key] ?: byDefault

    fun set(key: String, on: Boolean) {
        chosen = chosen + (key to on)
        prefs.edit().putBoolean(key, on).apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HomeCardsSheet(options: List<HomeOption>, choices: HomeChoices, onDismiss: () -> Unit) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SafinaSurface
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 16.dp)) {
            Text(
                "Cards on Home",
                fontSize = 20.sp, color = SafinaInk, fontFamily = FontFamily.Serif,
                modifier = Modifier.padding(horizontal = 20.dp)
            )
            Text(
                "Cards you switch off stay in Read and Dhikr.",
                fontSize = 13.sp, lineHeight = 18.sp, color = SafinaMuted,
                modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 8.dp)
            )
            options.forEach { option ->
                val on = choices.shows(option.key, option.byDefault)
                SettingsToggleRow(option.title, option.subtitle, on) { choices.set(option.key, !on) }
            }
        }
    }
}
