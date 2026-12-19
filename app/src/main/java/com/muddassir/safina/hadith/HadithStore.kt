package com.muddassir.safina.hadith

import android.content.Context

/** Persisted state for Hadith reminders, mirroring the Quran reminder prefs. */
class HadithStore(context: Context) {
    private val prefs = context.applicationContext
        .getSharedPreferences("safina_hadith_reminder", Context.MODE_PRIVATE)

    var enabled: Boolean
        get() = prefs.getBoolean("enabled", true)
        set(value) { prefs.edit().putBoolean("enabled", value).apply() }

    /** Hours between refreshes (default 6, matching the Quran reminder). */
    var intervalHours: Int
        get() = prefs.getInt("interval_hours", DEFAULT_INTERVAL_HOURS).coerceIn(MIN_INTERVAL_HOURS, MAX_INTERVAL_HOURS)
        set(value) {
            prefs.edit().putInt("interval_hours", value.coerceIn(MIN_INTERVAL_HOURS, MAX_INTERVAL_HOURS)).apply()
        }

    var currentDocId: String?
        get() = prefs.getString("current_doc_id", null)
        set(value) { prefs.edit().putString("current_doc_id", value).apply() }

    var currentTitle: String?
        get() = prefs.getString("current_title", null)
        set(value) { prefs.edit().putString("current_title", value).apply() }

    var currentBody: String?
        get() = prefs.getString("current_body", null)
        set(value) { prefs.edit().putString("current_body", value).apply() }

    fun saveCurrent(id: String, title: String, body: String) {
        prefs.edit()
            .putString("current_doc_id", id)
            .putString("current_title", title)
            .putString("current_body", body)
            .apply()
    }

    companion object {
        const val DEFAULT_INTERVAL_HOURS = 6
        const val MIN_INTERVAL_HOURS = 1
        const val MAX_INTERVAL_HOURS = 24
        val INTERVALS = listOf(1, 3, 6, 12, 24)
    }
}
