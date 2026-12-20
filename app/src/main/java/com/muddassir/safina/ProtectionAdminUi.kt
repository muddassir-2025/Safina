package com.muddassir.safina

import android.content.Intent
import android.net.Uri
import android.text.format.DateUtils
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

internal enum class ChannelStatus(val key: String, val label: String) {
    Requested("requested", "Requested"),
    Blocked("blocked", "Blocked"),
    Allowed("allowed", "Rejected")
}

internal data class ReportedChannel(
    val key: String,
    val name: String,
    val status: ChannelStatus,
    /** Already left out for everyone. */
    val hidden: Boolean,
    val reason: String,
    val reports: Int,
    val videos: Int,
    val people: Int,
    val lastReportedAt: Long
)

internal data class ReportedVideo(
    val id: String, val title: String, val short: Boolean, val reports: Int, val lastReportedAt: Long
)

internal data class ReportedChannels(val limit: Int, val counts: Map<String, Int>, val items: List<ReportedChannel>)

private object ProtectionApi {
    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject {
        val token = AdminSession.authToken ?: throw ApiException(401, "Admin sign-in required")
        return Api.requestJson(method, path, adminToken = token, body = body) ?: throw ApiException(0, "Empty response")
    }

    private fun channel(key: String) = "/admin/media/channels/${Uri.encode(key)}"

    suspend fun channels(status: ChannelStatus, query: String): ReportedChannels {
        val root = call("GET", "/admin/media/channels?status=${status.key}&q=${Uri.encode(query.trim())}")
        val counts = root.optJSONObject("counts") ?: JSONObject()
        val items = root.getJSONArray("items")
        return ReportedChannels(
            root.getInt("limit"),
            ChannelStatus.entries.associate { it.key to counts.optInt(it.key) },
            List(items.length()) { i ->
                val o = items.getJSONObject(i)
                ReportedChannel(
                    o.getString("key"), o.optString("name"), status, o.optBoolean("hidden"), o.optString("reason"),
                    o.optInt("reports"), o.optInt("videos"), o.optInt("people"), o.optLong("lastReportedAt")
                )
            }
        )
    }

    suspend fun videos(key: String): List<ReportedVideo> {
        val items = call("GET", "${channel(key)}/videos").getJSONArray("items")
        return List(items.length()) { i ->
            val o = items.getJSONObject(i)
            ReportedVideo(
                o.getString("videoId"), o.optString("title"), o.optBoolean("short"),
                o.optInt("reports"), o.optLong("lastReportedAt")
            )
        }
    }

    suspend fun decide(key: String, status: ChannelStatus) {
        call("PUT", channel(key), JSONObject().put("status", status.key))
    }

    suspend fun reason(key: String, reason: String) {
        call("PUT", channel(key), JSONObject().put("reason", reason))
    }

    suspend fun limit(value: Int) {
        call("PUT", "/admin/media/settings", JSONObject().put("limit", value))
    }

    suspend fun export(): String = call("GET", "/admin/media/export").toString(2)
}

private fun plural(count: Int, one: String, many: String = one + "s") = "$count ${if (count == 1) one else many}"

private fun ago(time: Long): String =
    if (time <= 0) "" else DateUtils.getRelativeTimeSpanString(
        time, System.currentTimeMillis(), DateUtils.MINUTE_IN_MILLIS
    ).toString()

/** Admin: reported YouTube channels, with the decision to block them for everyone. */
@Composable
internal fun ProtectionAdminScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var status by remember { mutableStateOf(ChannelStatus.Requested) }
    var query by remember { mutableStateOf("") }
    var data by remember { mutableStateOf<ReportedChannels?>(null) }
    var shown by remember { mutableStateOf<ReportedChannel?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var reload by remember { mutableIntStateOf(0) }
    var limitOpen by remember { mutableStateOf(false) }
    var reasonFor by remember { mutableStateOf<ReportedChannel?>(null) }

    LaunchedEffect(status, query, reload) {
        if (query.isNotEmpty()) delay(250)
        try {
            data = ProtectionApi.channels(status, query)
            error = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load the channels"
        }
    }

    fun act(done: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { block() }
                .onSuccess { toast(context, done) }
                .onFailure { toast(context, it.message ?: "That didn't work") }
            busy = false
            reload++
        }
    }

    val save = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri != null) act("Exported") {
            val json = ProtectionApi.export()
            withContext(Dispatchers.IO) {
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("The file couldn't be opened")
                out.use { it.write(json.toByteArray()) }
            }
        }
    }

    fun back() {
        if (shown != null) shown = null else onClose()
    }
    BackHandler { back() }

    Box(
        Modifier
            .fillMaxSize()
            // Taps must not reach the screen underneath.
            .clickable(remember { MutableInteractionSource() }, null) {}
    ) {
        AppBackdrop {
            Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                val channel = shown
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 16.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier
                            .size(48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .clickable { back() }
                            .semantics { contentDescription = "Back" },
                        contentAlignment = Alignment.Center
                    ) { ChevronLeftGlyph(SafinaInk) }
                    Text(
                        channel?.let { it.name.ifBlank { it.key } } ?: "Global protection",
                        fontSize = 22.sp,
                        color = SafinaInk,
                        fontFamily = FontFamily.Serif,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (channel == null) {
                        AdminActionButton("Export", { save.launch("safina-channels.json") }, Modifier.padding(start = 8.dp))
                    }
                }
                if (channel != null) {
                    ChannelReports(
                        channel, busy,
                        onDecide = { next ->
                            act(if (next == ChannelStatus.Blocked) "Blocked for everyone" else "The channel stays visible") {
                                ProtectionApi.decide(channel.key, next)
                                shown = null
                                // The natural next step, but optional.
                                if (next == ChannelStatus.Blocked) reasonFor = channel.copy(status = next, reason = "")
                            }
                        },
                        onReason = { reasonFor = channel }
                    )
                } else {
                    Column(Modifier.padding(horizontal = 20.dp)) {
                        Spacer(Modifier.height(12.dp))
                        ChannelSearch(query) { query = it }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ChannelStatus.entries.forEach { item ->
                                ChoiceChip("${item.label} ${data?.counts?.get(item.key) ?: ""}".trim(), item == status) {
                                    status = item
                                    data = data?.copy(items = emptyList())
                                }
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .glassCard(RoundedCornerShape(16.dp))
                                .clickable(enabled = data != null) { limitOpen = true }
                                .padding(horizontal = 16.dp, vertical = 13.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                data?.let { "Hide a channel after more than ${plural(it.limit, "report")}" } ?: "Loading…",
                                fontSize = 14.sp, color = SafinaInk, modifier = Modifier.weight(1f)
                            )
                            Text("Change", fontSize = 13.5.sp, color = SafinaAccent, fontWeight = FontWeight.Medium)
                        }
                        error?.let {
                            Spacer(Modifier.height(10.dp))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(it, fontSize = 13.sp, color = DangerColor, modifier = Modifier.weight(1f))
                                TextButton(onClick = { reload++ }) { Text("Try again", color = SafinaAccent) }
                            }
                        }
                    }
                    val items = data?.items.orEmpty()
                    LazyColumn(
                        Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(20.dp, 14.dp, 20.dp, 32.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Empty because there is nothing, not because the answer is on its way.
                        if (items.isEmpty() && error == null && data?.counts != null &&
                            (query.isNotBlank() || data?.counts?.get(status.key) == 0)
                        ) item {
                            Text(
                                if (query.isNotBlank()) "No channel matches." else when (status) {
                                    ChannelStatus.Requested -> "No reported channels are waiting."
                                    ChannelStatus.Blocked -> "No channel is blocked yet."
                                    ChannelStatus.Allowed -> "No report was rejected yet."
                                },
                                fontSize = 14.sp, color = SafinaMuted, modifier = Modifier.padding(top = 24.dp)
                            )
                        }
                        items(items, key = { it.key }) { item -> ChannelCard(item) { shown = item } }
                    }
                }
            }
        }
    }

    if (limitOpen) LimitDialog(data?.limit ?: 5, { limitOpen = false }) { value ->
        limitOpen = false
        act("Saved") { ProtectionApi.limit(value) }
    }
    reasonFor?.let { channel ->
        ReasonDialog(channel, { reasonFor = null }) { text ->
            reasonFor = null
            act("Reason saved") {
                ProtectionApi.reason(channel.key, text)
                if (shown?.key == channel.key) shown = shown?.copy(reason = text)
            }
        }
    }
}

@Composable
private fun ChannelSearch(value: String, onChange: (String) -> Unit) {
    Row(
        Modifier.fillMaxWidth().glassCard(RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SearchGlyph(SafinaMuted)
        Spacer(Modifier.width(10.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("Search channels", fontSize = 15.sp, color = SafinaMuted)
            BasicTextField(
                value, onChange,
                singleLine = true,
                cursorBrush = SolidColor(SafinaAccent),
                textStyle = TextStyle(fontSize = 15.sp, color = SafinaInk),
                modifier = Modifier.fillMaxWidth()
            )
        }
        if (value.isNotEmpty()) Box(Modifier.clickable { onChange("") }.padding(4.dp)) { CloseGlyph(SafinaMuted) }
    }
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val shape = RoundedCornerShape(20.dp)
    Box(
        Modifier
            .then(if (selected) Modifier.clip(shape).background(SafinaInk) else Modifier.glass(shape))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Text(label, fontSize = 13.5.sp, color = if (selected) SafinaOnInk else SafinaInk, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun ChannelCard(channel: ReportedChannel, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                channel.key, fontSize = 16.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (channel.name.isNotBlank()) {
                Text(channel.name, fontSize = 13.sp, color = SafinaMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                listOf(plural(channel.videos, "video"), plural(channel.people, "person", "people"), ago(channel.lastReportedAt))
                    .filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 12.sp, color = SafinaMuted
            )
            if (channel.status == ChannelStatus.Requested && channel.hidden) {
                Spacer(Modifier.height(4.dp))
                Text("Hidden for everyone until you decide", fontSize = 12.sp, color = DangerColor, fontWeight = FontWeight.Medium)
            }
            if (channel.reason.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(channel.reason, fontSize = 12.5.sp, color = SafinaInk, maxLines = 2, overflow = TextOverflow.Ellipsis)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text("${channel.reports}", fontSize = 22.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold)
            Text(if (channel.reports == 1) "report" else "reports", fontSize = 11.5.sp, color = SafinaMuted)
        }
    }
}

@Composable
private fun ChannelReports(
    channel: ReportedChannel,
    busy: Boolean,
    onDecide: (ChannelStatus) -> Unit,
    onReason: () -> Unit
) {
    val context = LocalContext.current
    var videos by remember(channel.key) { mutableStateOf<List<ReportedVideo>?>(null) }
    var error by remember(channel.key) { mutableStateOf<String?>(null) }
    var attempt by remember(channel.key) { mutableIntStateOf(0) }
    LaunchedEffect(channel.key, attempt) {
        error = null
        try {
            videos = ProtectionApi.videos(channel.key)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.message ?: "Couldn't load the videos"
        }
    }
    Column(Modifier.fillMaxSize()) {
        LazyColumn(
            Modifier.weight(1f).fillMaxWidth(),
            contentPadding = PaddingValues(20.dp, 10.dp, 20.dp, 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            item {
                Text(
                    "${channel.key} · ${plural(channel.reports, "report")} from ${plural(channel.people, "person", "people")}",
                    fontSize = 13.5.sp, color = SafinaMuted
                )
                if (channel.status == ChannelStatus.Blocked) {
                    Spacer(Modifier.height(12.dp))
                    Column(
                        Modifier.fillMaxWidth().glassCard(RoundedCornerShape(16.dp)).clickable(onClick = onReason).padding(16.dp)
                    ) {
                        Text("Reason", fontSize = 12.sp, color = SafinaMuted)
                        Spacer(Modifier.height(3.dp))
                        Text(
                            channel.reason.ifBlank { "Add a reason" }, fontSize = 14.5.sp,
                            color = if (channel.reason.isBlank()) SafinaAccent else SafinaInk
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                error?.let {
                    Text(it, fontSize = 13.sp, color = DangerColor)
                    TextButton(onClick = { attempt++ }) { Text("Try again", color = SafinaAccent) }
                }
                if (videos == null && error == null) Text("Loading…", fontSize = 13.sp, color = SafinaMuted)
            }
            items(videos.orEmpty(), key = { it.id }) { video ->
                ReportedVideoRow(video) {
                    val path = if (video.short) "shorts/${video.id}" else "watch?v=${video.id}"
                    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.youtube.com/$path"))) }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(20.dp, 8.dp, 20.dp, 16.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val half = Modifier.weight(1f)
            when (channel.status) {
                ChannelStatus.Requested -> {
                    DecisionButton("Reject", null, !busy, half) { onDecide(ChannelStatus.Allowed) }
                    DecisionButton("Approve block", DangerColor, !busy, half) { onDecide(ChannelStatus.Blocked) }
                }
                ChannelStatus.Blocked -> DecisionButton("Unblock", null, !busy, half) { onDecide(ChannelStatus.Allowed) }
                ChannelStatus.Allowed -> DecisionButton("Block after all", DangerColor, !busy, half) { onDecide(ChannelStatus.Blocked) }
            }
        }
    }
}

@Composable
private fun ReportedVideoRow(video: ReportedVideo, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                video.title.ifBlank { video.id }, fontSize = 14.5.sp, lineHeight = 20.sp, color = SafinaInk,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(3.dp))
            Text(
                listOf(if (video.short) "Short" else "Video", ago(video.lastReportedAt))
                    .filter { it.isNotBlank() }.joinToString(" · "),
                fontSize = 12.sp, color = SafinaMuted
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(plural(video.reports, "report"), fontSize = 12.5.sp, color = SafinaInk, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun DecisionButton(label: String, color: Color?, enabled: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .then(if (color != null) Modifier.clip(shape).background(color) else Modifier.glass(shape))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 15.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(label, fontSize = 15.sp, color = if (color != null) Color.White else SafinaInk, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun LimitDialog(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember { mutableStateOf("$current") }
    val value = text.toIntOrNull()?.takeIf { it in 1..1000 }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Report limit", fontSize = 20.sp) },
        text = {
            Column {
                Text("A channel with more reports than this, over all its videos, is hidden for everyone until you decide.")
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 20).forEach { n -> ChoiceChip("$n", value == n) { text = "$n" } }
                }
                Spacer(Modifier.height(12.dp))
                DialogField(text, "Another number", numbers = true) { text = it.filter(Char::isDigit).take(4) }
            }
        },
        confirmButton = {
            TextButton(onClick = { value?.let(onSave) }, enabled = value != null) {
                Text("Save", color = if (value != null) SafinaAccent else SafinaMuted)
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SafinaMuted) } }
    )
}

@Composable
private fun ReasonDialog(channel: ReportedChannel, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember(channel.key) { mutableStateOf(channel.reason) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Why is ${channel.key} blocked?", fontSize = 20.sp) },
        text = {
            Column {
                Text("Only admins see this. It is included in the export.")
                Spacer(Modifier.height(14.dp))
                DialogField(text, "Reason", numbers = false) { text = it.take(500) }
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text.trim()) }) { Text("Save", color = SafinaAccent) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Not now", color = SafinaMuted) } }
    )
}

@Composable
private fun DialogField(value: String, hint: String, numbers: Boolean, onChange: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().glass(RoundedCornerShape(12.dp)).padding(12.dp)) {
        if (value.isEmpty()) Text(hint, fontSize = 15.sp, color = SafinaMuted)
        BasicTextField(
            value, onChange,
            singleLine = numbers,
            cursorBrush = SolidColor(SafinaAccent),
            textStyle = TextStyle(fontSize = 15.sp, color = SafinaInk),
            keyboardOptions = KeyboardOptions(keyboardType = if (numbers) KeyboardType.Number else KeyboardType.Text),
            modifier = Modifier.fillMaxWidth()
        )
    }
}
