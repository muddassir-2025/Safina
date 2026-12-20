package com.muddassir.safina

import android.net.Uri
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject

/* ------------------------------------------------------------------ */
/* Public Repository: what the server sends and how it is asked        */
/* ------------------------------------------------------------------ */

internal const val MAX_FILE_BYTES = 200 * 1024
internal const val MAX_FILE_TITLE = 120
internal const val MAX_FILE_CATEGORY = 40

internal data class RepoFile(
    val id: String,
    val title: String,
    val category: String,
    val excerpt: String,
    val author: String,
    val createdAt: Long,
    val hearts: Int,
    val hearted: Boolean,
    val saved: Boolean,
    val own: Boolean
)

internal data class RepoChannel(
    val name: String,
    val files: Int,
    val followers: Int,
    val following: Boolean,
    val own: Boolean
)

internal data class ReportedFile(
    val id: String,
    val title: String,
    val category: String,
    val author: String,
    val reports: Int
)

internal data class BlockedAuthor(val userId: String, val name: String, val email: String?)

internal data class FileReporter(val name: String?, val email: String?, val reason: String, val createdAt: Long)

/** A file as an admin sees it. */
internal data class FileReview(
    val id: String,
    val title: String,
    val category: String,
    val content: String,
    val authorId: String,
    val author: String,
    val email: String?,
    val blocked: Boolean,
    val reporters: List<FileReporter>
)

private fun JSONObject.text(name: String): String? = if (isNull(name)) null else optString(name).ifBlank { null }

private fun <T> JSONArray?.mapObjects(read: (JSONObject) -> T): List<T> =
    if (this == null) emptyList() else List(length()) { read(getJSONObject(it)) }

private fun repoFile(o: JSONObject) = RepoFile(
    id = o.getString("id"),
    title = o.getString("title"),
    category = o.getString("category"),
    excerpt = o.optString("excerpt"),
    author = o.getString("author"),
    createdAt = o.optLong("createdAt"),
    hearts = o.optInt("hearts"),
    hearted = o.optBoolean("hearted"),
    saved = o.optBoolean("saved"),
    own = o.optBoolean("own")
)

internal object RepositoryApi {
    private const val FILES = "/repository/documents"
    private const val ADMIN = "/admin/repository"

    private suspend fun call(method: String, path: String, body: JSONObject? = null): JSONObject =
        Api.requestJson(method, path, token = CloudSession.token, body = body) ?: JSONObject()

    private suspend fun admin(method: String, path: String, body: JSONObject? = null): JSONObject =
        Api.requestJson(
            method, path, body = body,
            adminToken = AdminSession.authToken ?: throw ApiException(401, "Admin sign-in required")
        ) ?: JSONObject()

    /** One page, grouped by category, and whether there are more. */
    suspend fun files(query: String, page: Int, saved: Boolean, channel: String?): Pair<List<RepoFile>, Boolean> {
        val path = buildString {
            append("$FILES?page=$page&q=${Uri.encode(query)}")
            if (saved) append("&saved=true")
            if (channel != null) append("&channel=${Uri.encode(channel)}")
        }
        val answer = call("GET", path)
        return answer.optJSONArray("items").mapObjects(::repoFile) to answer.optBoolean("hasMore")
    }

    suspend fun file(id: String): Pair<RepoFile, String> =
        call("GET", "$FILES/$id").getJSONObject("document").let { repoFile(it) to it.optString("content") }

    suspend fun categories(): List<String> =
        call("GET", "/repository/categories").optJSONArray("items").let { a -> List(a?.length() ?: 0) { a!!.getString(it) } }

    /** [id] is chosen here, so a repeated attempt can't publish the file twice. */
    suspend fun publish(id: String, isNew: Boolean, title: String, category: String, content: String): RepoFile {
        val body = JSONObject().put("id", id).put("title", title).put("category", category).put("content", content)
        val answer = if (isNew) call("POST", FILES, body) else call("PUT", "$FILES/$id", body)
        return repoFile(answer.getJSONObject("document"))
    }

    suspend fun delete(id: String) { call("DELETE", "$FILES/$id") }

    suspend fun heart(id: String, on: Boolean): RepoFile = react(id, "heart", on)
    suspend fun save(id: String, on: Boolean): RepoFile = react(id, "bookmark", on)

    private suspend fun react(id: String, what: String, on: Boolean): RepoFile =
        repoFile(call(if (on) "PUT" else "DELETE", "$FILES/$id/$what").getJSONObject("document"))

    suspend fun report(id: String, reason: String) { call("POST", "$FILES/$id/report", JSONObject().put("reason", reason)) }

    private fun channels(answer: JSONObject): List<RepoChannel> = answer.optJSONArray("items").mapObjects { o ->
        RepoChannel(
            o.getString("name"), o.optInt("files"), o.optInt("followers"), o.optBoolean("following"), o.optBoolean("own")
        )
    }

    suspend fun channels(query: String): List<RepoChannel> =
        channels(call("GET", "/repository/channels?q=${Uri.encode(query)}"))

    suspend fun channel(name: String): RepoChannel? =
        channels(call("GET", "/repository/channels?name=${Uri.encode(name)}")).firstOrNull()

    suspend fun follow(name: String, on: Boolean) {
        call(if (on) "PUT" else "DELETE", "/repository/channels/${Uri.encode(name)}/follow")
    }

    /* ---------------- admin ---------------- */

    suspend fun reports(query: String): Pair<List<ReportedFile>, List<BlockedAuthor>> {
        val answer = admin("GET", "$ADMIN/reports?q=${Uri.encode(query)}")
        return answer.optJSONArray("items").mapObjects { o ->
            ReportedFile(
                o.getString("id"), o.getString("title"), o.getString("category"), o.getString("author"), o.optInt("reports")
            )
        } to answer.optJSONArray("blocked").mapObjects { o ->
            BlockedAuthor(o.getString("userId"), o.getString("name"), o.text("email"))
        }
    }

    suspend fun review(id: String): FileReview {
        val o = admin("GET", "$ADMIN/documents/$id")
        val author = o.getJSONObject("author")
        return FileReview(
            id = o.getString("id"),
            title = o.getString("title"),
            category = o.getString("category"),
            content = o.optString("content"),
            authorId = author.getString("userId"),
            author = author.getString("name"),
            email = author.text("email"),
            blocked = author.optBoolean("blocked"),
            reporters = o.optJSONArray("reporters").mapObjects { r ->
                FileReporter(r.text("name"), r.text("email"), r.optString("reason"), r.optLong("createdAt"))
            }
        )
    }

    suspend fun remove(id: String) { admin("DELETE", "$ADMIN/documents/$id") }

    suspend fun clearReports(id: String) { admin("DELETE", "$ADMIN/documents/$id/reports") }

    suspend fun block(userId: String, blocked: Boolean) {
        admin("POST", "/admin/users/${Uri.encode(userId)}/block", JSONObject().put("blocked", blocked))
    }
}

/** What to tell the user when a request fails. */
internal fun problemText(e: Throwable): String =
    if (e is ApiException && e.status != 0) e.message.orEmpty() else "No connection. Check your internet and try again."

/** A list of files that grows as it is scrolled. The last answer stays while a new one loads. */
internal class FileFeed(
    private val scope: CoroutineScope,
    private val saved: Boolean = false,
    private val channel: String? = null
) {
    var items by mutableStateOf<List<RepoFile>?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    var hasMore by mutableStateOf(false)
        private set
    val list = LazyListState()

    private var query = ""
    val currentQuery get() = query
    private var page = 1
    private var job: Job? = null

    fun load(query: String) {
        if (query != this.query) list.requestScrollToItem(0)
        this.query = query
        fetch(1)
    }

    fun more() {
        if (hasMore && job?.isActive != true) fetch(page + 1)
    }

    fun retry() = fetch(if (items == null) 1 else page + 1)

    private fun fetch(next: Int) {
        job?.cancel()
        error = null
        job = scope.launch {
            try {
                val (found, more) = RepositoryApi.files(query, next, saved, channel)
                // A file published meanwhile shifts the pages, so one can come twice.
                items = if (next == 1) found else (items.orEmpty() + found).distinctBy { it.id }
                page = next
                hasMore = more
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                error = problemText(e)
                hasMore = false
                if (next == 1) items = null
            }
        }
    }

    fun clear() {
        job?.cancel()
        items = null
        error = null
        hasMore = false
    }

    fun put(file: RepoFile) {
        items = items?.map { if (it.id == file.id) file else it }
    }

    fun remove(id: String) {
        items = items?.filterNot { it.id == id }
    }
}
