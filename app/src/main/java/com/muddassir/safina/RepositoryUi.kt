package com.muddassir.safina

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

private enum class RepoTab(val label: String) {
    ALL("All"), CHANNELS("Channels"), BOOKMARKS("Bookmarks"), REPORTS("Reports")
}

private sealed interface RepoPage {
    data object Files : RepoPage
    /** Keeps its own list, as one channel can be opened on top of another. */
    class Channel(val name: String, val feed: FileFeed) : RepoPage
    data class File(val id: String, val title: String) : RepoPage
    data class Review(val id: String) : RepoPage
    /** [file] and [content] are the published version, or null for a new file. */
    data class Editor(val id: String, val file: RepoFile?, val content: String) : RepoPage
}

/** What the rows and the reader can do with a file. */
private class FileActions(
    val open: (RepoFile) -> Unit,
    val channel: (String) -> Unit,
    val heart: (RepoFile) -> Unit,
    /** Null for an admin, whose Bookmarks tab is Reports. */
    val save: ((RepoFile) -> Unit)?,
    val menu: (RepoFile) -> List<Pair<String, () -> Unit>>
)

/**
 * Files published by users. Reading needs no account. With [manage], Bookmarks
 * becomes Reports and every file can be reviewed.
 */
@Composable
internal fun RepositoryScreen(
    manage: Boolean,
    repo: ContentRepository,
    onNeedChannel: () -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val token = CloudSession.token
    val pages = remember { mutableStateListOf<RepoPage>(RepoPage.Files) }
    val tabs = if (manage) listOf(RepoTab.ALL, RepoTab.CHANNELS, RepoTab.REPORTS)
    else listOf(RepoTab.ALL, RepoTab.CHANNELS, RepoTab.BOOKMARKS)
    var chosen by remember { mutableStateOf(RepoTab.ALL) }
    val tab = if (chosen in tabs) chosen else RepoTab.ALL
    var query by remember { mutableStateOf("") }
    val needle = query.trim()

    val all = remember { FileFeed(scope) }
    val saved = remember { FileFeed(scope, saved = true) }
    var channels by remember { mutableStateOf<Result<List<RepoChannel>>?>(null) }
    var reports by remember { mutableStateOf<Result<Pair<List<ReportedFile>, List<BlockedAuthor>>>?>(null) }
    /** Raised to load the visible tab again. */
    var reload by remember { mutableIntStateOf(0) }
    var opened by remember { mutableStateOf<RepoFile?>(null) }
    var reporting by remember { mutableStateOf<RepoFile?>(null) }
    var deleting by remember { mutableStateOf<RepoFile?>(null) }

    fun back() { if (pages.size > 1) pages.removeAt(pages.lastIndex) else onClose() }
    BackHandler { back() }

    /** Explains a failure and opens what fixes it. */
    fun failed(e: Throwable) {
        val code = (e as? ApiException)?.code
        when {
            code == "GOOGLE_REQUIRED" || (e as? ApiException)?.status == 401 -> CloudSession.signInSheetOpen = true
            code == "CHANNEL_REQUIRED" -> onNeedChannel()
        }
        toast(context, problemText(e))
    }

    fun attempt(work: suspend () -> Unit) = scope.launch {
        try {
            work()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            failed(e)
        }
    }

    fun signedIn(why: String): Boolean {
        if (CloudSession.token != null) return true
        toast(context, why)
        CloudSession.signInSheetOpen = true
        return false
    }

    fun feeds() = listOf(all, saved) + pages.filterIsInstance<RepoPage.Channel>().map { it.feed }

    fun show(file: RepoFile) {
        feeds().forEach { it.put(file) }
        if (opened?.id == file.id) opened = file
    }

    fun forget(id: String) = feeds().forEach { it.remove(id) }

    /** Shows [next] at once and takes it back if the server refuses. */
    fun react(file: RepoFile, next: RepoFile, send: suspend () -> RepoFile) {
        show(next)
        attempt {
            try {
                show(send())
            } catch (e: Exception) {
                show(file)
                throw e
            }
        }
    }

    fun edit(file: RepoFile) = attempt {
        val (current, content) = RepositoryApi.file(file.id)
        pages.add(RepoPage.Editor(file.id, current, content))
    }

    val actions = FileActions(
        open = { opened = it; pages.add(RepoPage.File(it.id, it.title)) },
        channel = { name ->
            if ((pages.last() as? RepoPage.Channel)?.name != name) {
                pages.add(RepoPage.Channel(name, FileFeed(scope, channel = name)))
            }
        },
        heart = { file ->
            if (signedIn("Sign in to like files")) {
                val on = !file.hearted
                react(file, file.copy(hearted = on, hearts = (file.hearts + if (on) 1 else -1).coerceAtLeast(0))) {
                    RepositoryApi.heart(file.id, on)
                }
            }
        },
        save = if (manage) null else { file ->
            if (signedIn("Sign in to bookmark files")) {
                react(file, file.copy(saved = !file.saved)) { RepositoryApi.save(file.id, !file.saved) }
            }
        },
        menu = { file ->
            buildList {
                if (file.own) {
                    add("Edit" to { edit(file); Unit })
                    add("Delete" to { deleting = file })
                } else {
                    add("Report" to { if (signedIn("Sign in with Google to report files")) reporting = file })
                }
                if (manage) add("Manage" to { pages.add(RepoPage.Review(file.id)); Unit })
            }
        }
    )

    // Here and not in the tabs, so coming back from a file keeps the list as it was.
    LaunchedEffect(tab, needle, token, reload) {
        if (needle.isNotEmpty()) delay(300) // Wait for a pause in typing.
        when (tab) {
            RepoTab.ALL -> all.load(needle)
            RepoTab.BOOKMARKS -> if (token == null) saved.clear() else saved.load(needle)
            RepoTab.CHANNELS -> channels = runCatching { RepositoryApi.channels(needle) }.alsoRethrow()
            RepoTab.REPORTS -> reports = runCatching { RepositoryApi.reports(needle) }.alsoRethrow()
        }
    }

    when (val page = pages.last()) {
        RepoPage.Files -> Box(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize()) {
                ScreenHeader("Public Repository", onClose)
                SegmentedTabs(tabs, tab, { it.label }, Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    chosen = it
                    query = ""
                }
                Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
                    SearchInput(
                        query,
                        when (tab) {
                            RepoTab.ALL -> "Search all files"
                            RepoTab.CHANNELS -> "Find a channel"
                            RepoTab.BOOKMARKS -> "Search your bookmarks"
                            RepoTab.REPORTS -> "Search reports"
                        }
                    ) { query = it }
                }
                when (tab) {
                    RepoTab.ALL -> FileList(
                        all, actions,
                        empty = if (needle.isEmpty()) "Nothing has been published yet. Tap Create to write the first file."
                        else "No files match “$needle”."
                    )
                    RepoTab.BOOKMARKS ->
                        if (token == null) SignInNote("Sign in to keep files you want to read again.")
                        else FileList(
                            saved, actions, onlySaved = true,
                            empty = if (needle.isEmpty()) "No bookmarks yet. Tap the three dots on a file, or Bookmark while reading."
                            else "No bookmarks match “$needle”."
                        )
                    RepoTab.CHANNELS -> ChannelList(channels, needle, onRetry = { channels = null; reload++ }) { actions.channel(it.name) }
                    RepoTab.REPORTS -> ReportList(
                        reports, needle,
                        onRetry = { reports = null; reload++ },
                        onOpen = { pages.add(RepoPage.Review(it.id)) },
                        onUnblock = { author ->
                            attempt {
                                RepositoryApi.block(author.userId, false)
                                toast(context, "${author.name} can publish again")
                                reload++
                            }
                        }
                    )
                }
            }
            CreateButton("Create") {
                when {
                    !signedIn("Sign in with Google to publish") -> Unit
                    CloudSession.profile != null && CloudSession.profile?.channelName.isNullOrBlank() -> {
                        toast(context, "Choose the name people will see on your files")
                        onNeedChannel()
                    }
                    else -> pages.add(RepoPage.Editor(UUID.randomUUID().toString(), null, ""))
                }
            }
        }

        is RepoPage.Channel -> ChannelScreen(
            page.name, page.feed, token, actions, ::back, ::failed, onChanged = { reload++ }
        ) { signedIn("Sign in to follow channels") }

        is RepoPage.File -> FileScreen(
            page, opened?.takeIf { it.id == page.id }, token, repo, actions,
            onLoaded = { opened = it; show(it) },
            onBack = ::back
        )

        is RepoPage.Review -> FileReviewScreen(
            page.id, repo,
            onBack = ::back,
            onChanged = { reload++; all.load(all.currentQuery) },
            onRemoved = { forget(page.id); reload++ },
            onFailed = ::failed
        )

        is RepoPage.Editor -> FileEditor(
            page, repo,
            onClose = ::back,
            onFailed = ::failed,
            onPublished = { file ->
                toast(context, if (page.file == null) "Published" else "Updated")
                back()
                opened = file
                show(file)
                if (pages.lastOrNull() != RepoPage.File(file.id, page.file?.title.orEmpty())) {
                    pages.removeAll { it is RepoPage.File && it.id == file.id }
                    pages.add(RepoPage.File(file.id, file.title))
                }
                reload++
            }
        )
    }

    reporting?.let { file ->
        ReportDialog(
            file.title,
            onDismiss = { reporting = null },
            heading = "Report file",
            presets = listOf("Wrong or misleading", "Inappropriate content", "Copied from someone else", "Spam")
        ) { reason ->
            reporting = null
            attempt {
                RepositoryApi.report(file.id, reason)
                toast(context, "Thank you. The file was reported.")
            }
        }
    }
    deleting?.let { file ->
        ConfirmDeleteDialog(
            "Delete “${file.title}”?", "It disappears for everyone, with its likes.",
            onDismiss = { deleting = null }
        ) {
            deleting = null
            attempt {
                RepositoryApi.delete(file.id)
                forget(file.id)
                pages.removeAll { it is RepoPage.File && it.id == file.id }
                toast(context, "Deleted")
            }
        }
    }
}

/** A cancelled request is not a failure to show. */
internal fun <T> Result<T>.alsoRethrow(): Result<T> {
    (exceptionOrNull() as? CancellationException)?.let { throw it }
    return this
}

/* ------------------------------------------------------------------ */
/* Lists                                                               */
/* ------------------------------------------------------------------ */

@Composable
private fun SignInNote(text: String) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text, fontSize = 13.5.sp, lineHeight = 20.sp, color = SafinaMuted)
        TextButton(onClick = { CloudSession.signInSheetOpen = true }) { Text("Sign in", color = SafinaAccent) }
    }
}

@Composable
internal fun RetryNote(text: String, onRetry: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 36.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(text, fontSize = 13.5.sp, lineHeight = 20.sp, color = SafinaMuted)
        TextButton(onClick = onRetry) { Text("Try again", color = SafinaAccent) }
    }
}

/** Files under their category headings. */
@Composable
private fun FileList(feed: FileFeed, actions: FileActions, empty: String, onlySaved: Boolean = false) {
    val files = feed.items?.filter { !onlySaved || it.saved }
    val error = feed.error
    when {
        files == null && error != null -> RetryNote(error) { feed.retry() }
        files == null -> EmptyNote("Loading…")
        files.isEmpty() && !feed.hasMore -> EmptyNote(empty)
        else -> {
            val groups = remember(files) { files.groupBy { it.category } }
            CardList(feed.list, extraBottom = 76.dp) {
                groups.forEach { (category, group) ->
                    item(key = "category $category") {
                        Text(
                            category,
                            fontSize = 15.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(start = 2.dp, top = 10.dp, bottom = 2.dp)
                        )
                    }
                    items(group, key = { it.id }) { FileCard(it, actions) }
                }
                if (feed.hasMore) item(key = "more") {
                    LaunchedEffect(feed) {
                        while (true) {
                            feed.more() // Does nothing while a page is on its way.
                            delay(300)
                        }
                    }
                    Text("Loading more…", fontSize = 12.5.sp, color = SafinaMuted, modifier = Modifier.padding(8.dp))
                } else if (error != null) item(key = "error") {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(error, fontSize = 12.5.sp, color = SafinaMuted, modifier = Modifier.weight(1f))
                        TextButton(onClick = { feed.retry() }) { Text("Try again", color = SafinaAccent) }
                    }
                }
            }
        }
    }
}

@Composable
private fun FileCard(file: RepoFile, actions: FileActions) {
    Row(
        Modifier
            .fillMaxWidth()
            .glassCard(RoundedCornerShape(20.dp))
            .clickable { actions.open(file) }
            .padding(start = 16.dp, end = 4.dp, top = 12.dp, bottom = 4.dp)
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                file.title,
                fontSize = 15.sp, lineHeight = 20.sp, color = SafinaInk, fontWeight = FontWeight.Medium,
                maxLines = 2, overflow = TextOverflow.Ellipsis
            )
            if (file.excerpt.isNotBlank()) {
                Spacer(Modifier.height(3.dp))
                Text(
                    file.excerpt,
                    fontSize = 12.sp, lineHeight = 17.sp, color = SafinaMuted,
                    maxLines = 2, overflow = TextOverflow.Ellipsis
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (file.own) "${file.author} (you)" else file.author,
                    fontSize = 12.5.sp, color = SafinaAccent, fontWeight = FontWeight.Medium,
                    maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .clip(RoundedCornerShape(8.dp))
                        .clickable { actions.channel(file.author) }
                        .padding(vertical = 12.dp)
                )
                Text("  ·  ${shortDate(file.createdAt)}", fontSize = 12.sp, color = SafinaMuted, maxLines = 1)
                HeartAction(file, actions)
            }
        }
        val bookmark = actions.save?.let { save -> (if (file.saved) "Remove bookmark" else "Bookmark") to { save(file) } }
        MoreMenu("More for ${file.title}", listOfNotNull(bookmark) + actions.menu(file))
    }
}

@Composable
private fun HeartAction(file: RepoFile, actions: FileActions) = ReaderAction(
    if (file.hearts == 0) "Like" else "${file.hearts}",
    if (file.hearted) Icons.Filled.Favorite else Icons.Filled.FavoriteBorder,
    active = file.hearted
) { actions.heart(file) }

private fun count(n: Int, one: String) = if (n == 1) "1 $one" else "$n ${one}s"

@Composable
private fun ChannelList(
    channels: Result<List<RepoChannel>>?,
    needle: String,
    onRetry: () -> Unit,
    onOpen: (RepoChannel) -> Unit
) {
    val found = channels?.getOrNull()
    when {
        channels == null -> EmptyNote("Loading…")
        found == null -> RetryNote(problemText(channels.exceptionOrNull()!!), onRetry)
        found.isEmpty() -> EmptyNote(
            if (needle.isEmpty()) "You don't follow any channels yet. Search for one, or tap an author's name on a file."
            else "No channels match “$needle”."
        )
        else -> CardList(extraBottom = 76.dp) {
            items(found, key = { it.name }) { channel ->
                Row(
                    Modifier
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(20.dp))
                        .clickable { onOpen(channel) }
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        Modifier.size(38.dp).clip(RoundedCornerShape(50)).background(SafinaField),
                        contentAlignment = Alignment.Center
                    ) { Icon(Icons.Filled.Person, contentDescription = null, tint = SafinaMuted, modifier = Modifier.size(20.dp)) }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            channel.name, fontSize = 14.5.sp, color = SafinaInk, fontWeight = FontWeight.Medium,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            "${count(channel.files, "file")} · ${count(channel.followers, "follower")}",
                            fontSize = 12.sp, color = SafinaMuted
                        )
                    }
                    val label = if (channel.own) "Your channel" else if (channel.following) "Following" else ""
                    Text(label, fontSize = 12.sp, color = SafinaAccent)
                }
            }
        }
    }
}

/* ------------------------------------------------------------------ */
/* One channel, one file                                               */
/* ------------------------------------------------------------------ */

@Composable
private fun ChannelScreen(
    name: String,
    feed: FileFeed,
    token: String?,
    actions: FileActions,
    onBack: () -> Unit,
    onFailed: (Throwable) -> Unit,
    onChanged: () -> Unit,
    signedIn: () -> Boolean
) {
    val scope = rememberCoroutineScope()
    var channel by remember(name) { mutableStateOf<RepoChannel?>(null) }
    var busy by remember { mutableStateOf(false) }
    // The feed remembers the search while one of its files is open.
    var query by remember(feed) { mutableStateOf(feed.currentQuery) }
    val needle = query.trim()
    LaunchedEffect(feed, needle) {
        if (needle != feed.currentQuery) {
            delay(300) // Wait for a pause in typing.
            feed.load(needle)
        } else if (feed.items == null) feed.load(needle)
    }
    LaunchedEffect(feed, token) {
        runCatching { RepositoryApi.channel(name) }.alsoRethrow().onSuccess { channel = it }
    }
    Column(Modifier.fillMaxSize()) {
        ScreenHeader(name, onBack) {
            val shown = channel
            if (shown != null && !shown.own) TextButton(
                enabled = !busy,
                onClick = {
                    if (signedIn()) {
                        busy = true
                        val on = !shown.following
                        scope.launch {
                            runCatching { RepositoryApi.follow(name, on) }.alsoRethrow()
                                .onSuccess {
                                    channel = shown.copy(following = on, followers = shown.followers + if (on) 1 else -1)
                                    onChanged()
                                }
                                .onFailure(onFailed)
                            busy = false
                        }
                    }
                }
            ) { Text(if (shown.following) "Following" else "Follow", color = SafinaAccent, fontWeight = FontWeight.SemiBold) }
        }
        channel?.let {
            Text(
                "${count(it.files, "file")} · ${count(it.followers, "follower")}",
                fontSize = 12.5.sp, color = SafinaMuted, modifier = Modifier.padding(start = 24.dp, bottom = 6.dp)
            )
        }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 6.dp)) {
            SearchInput(query, "Search this channel's files") { query = it }
        }
        FileList(
            feed, actions,
            empty = if (needle.isEmpty()) "This channel has no files." else "No files match “$needle”."
        )
    }
}

@Composable
private fun FileScreen(
    page: RepoPage.File,
    file: RepoFile?,
    token: String?,
    repo: ContentRepository,
    actions: FileActions,
    onLoaded: (RepoFile) -> Unit,
    onBack: () -> Unit
) {
    var content by remember(page.id) { mutableStateOf<List<DocRow>?>(null) }
    var error by remember(page.id) { mutableStateOf<String?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    LaunchedEffect(page.id, token, attempt) {
        error = null
        runCatching {
            val (loaded, text) = RepositoryApi.file(page.id)
            val rows = withContext(Dispatchers.Default) { parseDocument(text) }
            onLoaded(loaded)
            content = rows
        }.alsoRethrow().onFailure { error = problemText(it) }
    }
    val rows = content
    if (rows == null || file == null) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(page.title, onBack)
            error?.let { RetryNote(it) { attempt++ } } ?: EmptyNote("Loading…")
        }
        return
    }
    ReaderBody(
        title = file.title,
        caption = "${file.category} · ${shortDate(file.createdAt)}",
        rows = rows,
        repo = repo,
        listState = rememberLazyListState(),
        actions = null,
        header = {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    ReaderAction(file.author, Icons.Filled.Person) { actions.channel(file.author) }
                    Spacer(Modifier.weight(1f))
                    MoreMenu("More for ${file.title}", actions.menu(file))
                }
                Row {
                    HeartAction(file, actions)
                    actions.save?.let { save -> BookmarkAction(file.saved) { save(file) } }
                }
            }
        }
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
        }
    }
}

/* ------------------------------------------------------------------ */
/* Writing                                                             */
/* ------------------------------------------------------------------ */

@Composable
private fun FileEditor(
    page: RepoPage.Editor,
    repo: ContentRepository,
    onClose: () -> Unit,
    onFailed: (Throwable) -> Unit,
    onPublished: (RepoFile) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val published = page.file?.category.orEmpty()
    var category by remember { mutableStateOf(published) }
    var known by remember { mutableStateOf<List<String>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { runCatching { RepositoryApi.categories() }.alsoRethrow().onSuccess { known = it } }

    PageEditorScreen(
        initialTitle = page.file?.title.orEmpty(),
        initialContent = page.content,
        collectionTitle = category.ifBlank { "Public Repository" },
        repo = repo,
        onClose = onClose,
        options = EditorOptions(
            saveLabel = when {
                busy -> "Publishing…"
                page.file == null -> "Publish"
                else -> "Update"
            },
            saving = busy,
            maxBytes = MAX_FILE_BYTES,
            titleLimit = MAX_FILE_TITLE,
            otherChanges = category != published
        ) {
            EditorField(
                category, "Category", singleLine = true,
                TextStyle(fontSize = 14.5.sp, color = SafinaInk),
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp)
            ) { category = it.take(MAX_FILE_CATEGORY) }
            val offered = known.filter { it.contains(category.trim(), ignoreCase = true) && it != category }
            if (offered.isNotEmpty()) Row(
                Modifier.horizontalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, bottom = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                offered.forEach { name ->
                    Text(
                        name, fontSize = 13.sp, color = SafinaInk,
                        modifier = Modifier
                            .glass(RoundedCornerShape(50))
                            .clickable { category = name }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    )
                }
            }
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(SafinaBorder))
        }
    ) { title, content ->
        when {
            busy -> Unit
            category.isBlank() -> toast(context, "Add a category first")
            else -> {
                busy = true
                scope.launch {
                    runCatching { RepositoryApi.publish(page.id, page.file == null, title, category.trim(), content) }
                        .alsoRethrow()
                        .onSuccess(onPublished)
                        .onFailure { busy = false; onFailed(it) }
                }
            }
        }
    }
}
