package com.muddassir.safina

import android.content.Context
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

/** A video the user reported from its three-dot menu. */
internal data class VideoReport(
    val videoId: String,
    val title: String,
    val short: Boolean,
    val channel: String,
    val channelName: String
) {
    companion object {
        private val VIDEO_ID = Regex("[\\w-]{11}")

        fun from(json: JSONObject): VideoReport? {
            val id = json.optString("videoId").takeIf { VIDEO_ID.matches(it) } ?: return null
            fun text(name: String) = if (json.isNull(name)) "" else json.optString(name).take(200)
            return VideoReport(id, text("title"), json.optBoolean("short"), text("channel"), text("channelName"))
        }
    }
}

/**
 * What must not appear in Media: the channels hidden for everyone, kept from the
 * last time the server was reached, and the videos this user reported.
 */
internal class MediaProtection(context: Context) {
    private val prefs = context.getSharedPreferences("media_protection", Context.MODE_PRIVATE)
    private var channels = list("channels")
    private var videos = list("videos")
    private val titles = runCatching { JSONObject(prefs.getString("titles", "{}").orEmpty()) }.getOrDefault(JSONObject())

    private fun list(name: String): List<String> = runCatching {
        JSONArray(prefs.getString(name, "[]")).let { a -> List(a.length()) { a.getString(it) } }
    }.getOrDefault(emptyList())

    /** The value of window.__safinaGone. */
    fun script(global: Boolean): String = JSONObject()
        .put("channels", JSONArray(if (global) channels else emptyList<String>()))
        .put("videos", JSONArray(videos))
        .toString()

    /** The videos this user reported, newest first, with their titles. */
    fun hiddenVideos(): List<Pair<String, String>> = videos.asReversed().map { it to titles.optString(it) }

    fun hideVideo(id: String, title: String) {
        videos = (videos - id + id).takeLast(MAX_VIDEOS)
        titles.put(id, title)
        (titles.keys().asSequence().toSet() - videos.toSet()).forEach { titles.remove(it) }
        saveVideos()
    }

    fun showVideo(id: String) {
        videos = videos - id
        titles.remove(id)
        saveVideos()
    }

    private fun saveVideos() {
        prefs.edit().putString("videos", JSONArray(videos).toString()).putString("titles", titles.toString()).apply()
    }

    /** Asks the server for the hidden channels, at most every [REFRESH_MS]. True if they changed. */
    suspend fun refresh(): Boolean {
        val now = System.currentTimeMillis()
        if (now - prefs.getLong("checked", 0) in 0 until REFRESH_MS) return false
        val answer = Api.requestJson("GET", "/media/blocked")?.optJSONArray("channels") ?: return false
        val next = List(answer.length()) { answer.getString(it) }
        val changed = next != channels
        channels = next
        prefs.edit().putString("channels", answer.toString()).putLong("checked", now).apply()
        return changed
    }

    /** Sends a report with a random number made for this purpose, never with an account. */
    suspend fun send(report: VideoReport) {
        val device = prefs.getString("device", null)
            ?: UUID.randomUUID().toString().also { prefs.edit().putString("device", it).apply() }
        Api.requestJson(
            "POST", "/media/reports",
            body = JSONObject().put("videoId", report.videoId).put("title", report.title).put("short", report.short)
                .put("channel", report.channel).put("channelName", report.channelName).put("device", device)
        )
    }

    private companion object {
        const val REFRESH_MS = 30 * 60 * 1000L
        const val MAX_VIDEOS = 2000
    }
}
