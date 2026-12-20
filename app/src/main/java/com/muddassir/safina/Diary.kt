package com.muddassir.safina

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import java.io.File
import java.io.FileOutputStream
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID

/* ------------------------------------------------------------------ */
/* Daily Diary: entries and pictures, kept only in this app's storage  */
/* ------------------------------------------------------------------ */

internal data class DiaryEntry(
    val id: String,
    val title: String,
    val content: String,
    val createdAt: Long,
    val updatedAt: Long,
    val bookmarked: Boolean = false
) {
    val plainText: String by lazy { markdownToPlainText(content) }

    /** Title and text, prepared for searching. */
    val searchable: String by lazy { searchText("$title\n$plainText") }

    fun matches(query: String): Boolean =
        searchText(query).split(' ').filter { it.isNotBlank() }.all { it in searchable }
}

/** Writing that wasn't saved when the app was left. [entryId] is null for a new entry. */
internal data class DiaryDraft(val entryId: String?, val title: String, val content: String)

/** Seven days ending today, and the days in a row that led here. */
internal data class WeekStats(val amounts: List<Int>, val streak: Int)

private fun dayOf(time: Long): LocalDate = Instant.ofEpochMilli(time).atZone(ZoneId.systemDefault()).toLocalDate()

internal fun diaryWeek(entries: List<DiaryEntry>, today: LocalDate): WeekStats {
    val days = entries.groupingBy { dayOf(it.createdAt).toEpochDay() }.eachCount()
    val now = today.toEpochDay()
    return WeekStats((6L downTo 0L).map { days[now - it] ?: 0 }, dayStreak(now) { it in days })
}

/** Something written on this day in an earlier year, or else a month ago. */
internal fun diaryMemory(entries: List<DiaryEntry>, today: LocalDate): Pair<String, DiaryEntry>? {
    entries.forEach { entry ->
        val day = dayOf(entry.createdAt)
        if (day.year < today.year && day.month == today.month && day.dayOfMonth == today.dayOfMonth) {
            val years = today.year - day.year
            return (if (years == 1) "On this day a year ago" else "On this day $years years ago") to entry
        }
    }
    val monthAgo = today.minusMonths(1)
    return entries.firstOrNull { dayOf(it.createdAt) == monthAgo }?.let { "A month ago today" to it }
}

private val PICTURE_LINK_RE = Regex("\\(diary:([\\w-]{36})\\)")

/**
 * One file per entry: a few "name: value" lines, an empty line, then the
 * Markdown. [root] is left out of cloud backups by the rules in res/xml.
 */
internal class DiaryStore(private val root: File) {
    constructor(context: Context) : this(File(context.filesDir, "diary"))

    private val entries get() = File(root, "entries")
    private val pictures get() = File(root, "pictures")
    private val draftFile get() = File(root, "draft.md")

    /** A file couldn't be read, so pictures that look unused may still belong to it. */
    private var unreadable = false

    /** Newest first. */
    fun load(): List<DiaryEntry> {
        unreadable = false
        return entries.listFiles { file -> file.name.endsWith(".md") }.orEmpty().mapNotNull { file ->
            val entry = runCatching {
                val (fields, content) = decode(file.readText())
                DiaryEntry(
                    id = file.name.removeSuffix(".md"),
                    title = fields.getValue("title"),
                    content = content,
                    createdAt = fields.getValue("created").toLong(),
                    updatedAt = fields.getValue("updated").toLong(),
                    bookmarked = fields["bookmarked"] == "true"
                )
            }.getOrNull()
            if (entry == null) unreadable = true
            entry
        }.sortedByDescending { it.createdAt }
    }

    fun save(entry: DiaryEntry) = write(
        File(entries, "${entry.id}.md"),
        encode(
            listOf(
                "title" to entry.title,
                "created" to "${entry.createdAt}",
                "updated" to "${entry.updatedAt}",
                "bookmarked" to "${entry.bookmarked}"
            ),
            entry.content
        )
    )

    fun delete(id: String) {
        File(entries, "$id.md").delete()
        removeUnusedPictures()
    }

    var draft: DiaryDraft?
        get() = runCatching {
            val (fields, content) = decode(draftFile.readText())
            DiaryDraft(fields["entry"]?.ifBlank { null }, fields["title"].orEmpty(), content)
        }.getOrNull()
        set(value) {
            if (value == null) draftFile.delete()
            else write(draftFile, encode(listOf("entry" to value.entryId.orEmpty(), "title" to value.title), value.content))
        }

    fun picture(id: String): File = File(pictures, "$id.jpg")

    /** Deletes pictures no entry or draft shows any more. */
    fun removeUnusedPictures() {
        val texts = load().map { it.content } + listOfNotNull(draft?.content)
        if (unreadable) return
        val used = texts.flatMap { text -> PICTURE_LINK_RE.findAll(text).map { it.groupValues[1] } }.toSet()
        pictures.listFiles().orEmpty().forEach { if (it.name.removeSuffix(".jpg") !in used) it.delete() }
    }

    /** Keeps a smaller copy of a picked picture, without its location and other camera details. */
    fun addPicture(context: Context, uri: Uri): String {
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: error("No picture")
        val size = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, size)
        val longest = maxOf(size.outWidth, size.outHeight)
        check(longest > 0) { "Not a picture" }
        var sample = 1
        while (longest / (sample * 2) >= MAX_SIDE) sample *= 2
        val decoded = BitmapFactory.decodeByteArray(
            bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample }
        ) ?: error("Not a picture")

        val turn = when (
            runCatching {
                ExifInterface(bytes.inputStream()).getAttributeInt(ExifInterface.TAG_ORIENTATION, 0)
            }.getOrDefault(0)
        ) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        val scale = minOf(1f, MAX_SIDE.toFloat() / maxOf(decoded.width, decoded.height))
        val upright = Bitmap.createBitmap(
            decoded, 0, 0, decoded.width, decoded.height,
            Matrix().apply { postScale(scale, scale); postRotate(turn) }, true
        )
        // JPEG has no transparency; without this it would turn black.
        val flat = Bitmap.createBitmap(upright.width, upright.height, Bitmap.Config.ARGB_8888)
        Canvas(flat).apply { drawColor(Color.WHITE); drawBitmap(upright, 0f, 0f, null) }

        val id = UUID.randomUUID().toString()
        replace(picture(id)) { check(flat.compress(Bitmap.CompressFormat.JPEG, 85, it)) { "Couldn't save" } }
        return id
    }

    private fun write(file: File, text: String) = replace(file) { it.write(text.encodeToByteArray()) }

    /** The old file stays whole until the new one is safely written. */
    private fun replace(file: File, write: (FileOutputStream) -> Unit) {
        file.parentFile?.mkdirs()
        val next = File(file.path + ".new")
        FileOutputStream(next).use { write(it); it.fd.sync() }
        if (!next.renameTo(file)) {
            // Renaming over an existing file works on Android, but not on every system.
            file.delete()
            check(next.renameTo(file)) { "Couldn't save" }
        }
    }

    private fun encode(fields: List<Pair<String, String>>, content: String): String =
        fields.joinToString("") { (name, value) -> "$name: ${value.replace(LINE_BREAKS, " ")}\n" } + "\n" + content

    private fun decode(text: String): Pair<Map<String, String>, String> {
        val end = text.indexOf("\n\n")
        check(end >= 0)
        val fields = text.take(end).split('\n').associate { it.substringBefore(": ") to it.substringAfter(": ", "") }
        return fields to text.substring(end + 2)
    }

    private companion object {
        const val MAX_SIDE = 1600
        val LINE_BREAKS = Regex("[\\r\\n]+")
    }
}
