package com.muddassir.safina

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch

/* ------------------------------------------------------------------ */
/* Public Repository, for admins: reported files and blocked authors   */
/* ------------------------------------------------------------------ */

private fun reportCount(n: Int) = if (n == 1) "1 report" else "$n reports"

@Composable
internal fun ReportList(
    reports: Result<Pair<List<ReportedFile>, List<BlockedAuthor>>>?,
    needle: String,
    onRetry: () -> Unit,
    onOpen: (ReportedFile) -> Unit,
    onUnblock: (BlockedAuthor) -> Unit
) {
    if (reports == null) return EmptyNote("Loading…")
    val (files, blocked) = reports.getOrElse { return RetryNote(problemText(it), onRetry) }
    if (files.isEmpty() && blocked.isEmpty()) {
        return EmptyNote(if (needle.isEmpty()) "No reported files." else "No reports match “$needle”.")
    }
    CardList(extraBottom = 76.dp) {
        if (files.isNotEmpty()) item { ListHeading("Reported files", files.size) }
        items(files, key = { it.id }) { file ->
            ResultRow(file.title, "${file.author} · ${file.category}", reportCount(file.reports)) { onOpen(file) }
        }
        if (blocked.isNotEmpty()) item { ListHeading("Blocked authors", blocked.size) }
        items(blocked, key = { it.userId }) { author ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .glassCard(RoundedCornerShape(16.dp))
                    .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text(author.name, fontSize = 14.5.sp, color = SafinaInk, fontWeight = FontWeight.Medium)
                    author.email?.let {
                        Text(it, fontSize = 12.sp, color = SafinaMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                }
                TextButton(onClick = { onUnblock(author) }) { Text("Unblock", color = SafinaAccent) }
            }
        }
    }
}

/** Opens the admin's own email app with a message ready to edit; nothing is sent by Safina. */
private fun writeEmail(context: Context, review: FileReview, removed: Boolean) {
    val address = review.email ?: return toast(context, "This author has no email address")
    val subject = if (removed) "Your file was removed from Safina" else "About your file on Safina"
    val text = if (removed) "Hello ${review.author},\n\nYour file “${review.title}” was removed from the Public Repository.\n\nReason: "
    else "Hello ${review.author},\n\nReaders reported your file “${review.title}” in the Public Repository.\n\n"
    val intent = Intent(
        Intent.ACTION_SENDTO,
        Uri.parse("mailto:${Uri.encode(address)}?subject=${Uri.encode(subject)}&body=${Uri.encode(text)}")
    )
    try {
        context.startActivity(intent)
    } catch (_: ActivityNotFoundException) {
        toast(context, "No email app found. The address is $address")
    }
}

private enum class ReviewStep { DELETE, BLOCK, TELL }

/** Who wrote a file, who reported it and why, and what to do about it. */
@Composable
internal fun FileReviewScreen(
    id: String,
    repo: ContentRepository,
    onBack: () -> Unit,
    onChanged: () -> Unit,
    onRemoved: () -> Unit,
    onFailed: (Throwable) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var loaded by remember { mutableStateOf<Result<FileReview>?>(null) }
    var attempt by remember { mutableIntStateOf(0) }
    var reading by remember { mutableStateOf(false) }
    var step by remember { mutableStateOf<ReviewStep?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(attempt) { loaded = runCatching { RepositoryApi.review(id) }.alsoRethrow() }

    fun act(work: suspend () -> Unit, then: () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            runCatching { work() }.alsoRethrow().onSuccess { then() }.onFailure(onFailed)
            busy = false
        }
    }

    val review = loaded?.getOrNull()
    if (reading && review != null) {
        BackHandler { reading = false }
        val rows = remember(review) { parseDocument(review.content) }
        ReaderBody(review.title, "${review.category} · ${review.author}", rows, repo, rememberLazyListState(), actions = null) {
            TextButton(onClick = { reading = false }) { Text("Back", color = SafinaAccent) }
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Reported file", onBack)
        if (review == null) {
            val error = loaded?.exceptionOrNull()
            if (error == null) EmptyNote("Loading…") else RetryNote(problemText(error)) { loaded = null; attempt++ }
            return@Column
        }
        CardList {
            item {
                Column(
                    Modifier.fillMaxWidth().glassCard(RoundedCornerShape(16.dp)).padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(review.title, fontSize = 17.sp, lineHeight = 23.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold)
                    Text(review.category, fontSize = 12.5.sp, color = SafinaMuted)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        if (review.blocked) "${review.author} (blocked)" else review.author,
                        fontSize = 14.5.sp, color = SafinaInk, fontWeight = FontWeight.Medium
                    )
                    Text(review.email ?: "No email address", fontSize = 13.sp, color = SafinaMuted)
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminActionButton("Read the file", { reading = true }, Modifier.weight(1f))
                        AdminActionButton("Email the author", { writeEmail(context, review, removed = false) }, Modifier.weight(1f))
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AdminActionButton("Delete file", { step = ReviewStep.DELETE }, Modifier.weight(1f))
                        AdminActionButton(
                            if (review.blocked) "Unblock author" else "Block author",
                            {
                                if (review.blocked) act({ RepositoryApi.block(review.authorId, false) }) {
                                    toast(context, "${review.author} can publish again")
                                    attempt++
                                    onChanged()
                                } else step = ReviewStep.BLOCK
                            },
                            Modifier.weight(1f)
                        )
                    }
                    if (review.reporters.isNotEmpty()) AdminActionButton("Keep the file and clear its reports", {
                        act({ RepositoryApi.clearReports(review.id) }) {
                            toast(context, "Reports cleared")
                            onChanged()
                            onBack()
                        }
                    }, Modifier.fillMaxWidth())
                }
            }
            item { ListHeading("Reported by", review.reporters.size) }
            items(review.reporters) { reporter ->
                Column(
                    Modifier.fillMaxWidth().glassCard(RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row {
                        Text(
                            reporter.name ?: reporter.email ?: "Unknown", fontSize = 14.5.sp, color = SafinaInk,
                            fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(shortDate(reporter.createdAt), fontSize = 12.sp, color = SafinaMuted)
                    }
                    if (reporter.name != null && reporter.email != null) {
                        Text(reporter.email, fontSize = 12.5.sp, color = SafinaMuted)
                    }
                    Text(reporter.reason, fontSize = 13.5.sp, lineHeight = 19.sp, color = SafinaInk)
                }
            }
        }
    }

    if (review != null) when (step) {
        ReviewStep.DELETE -> ConfirmDeleteDialog(
            "Delete “${review.title}”?", "It disappears for everyone and can't be brought back.",
            onDismiss = { step = null }
        ) {
            step = null
            act({ RepositoryApi.remove(review.id) }) { onRemoved(); step = ReviewStep.TELL }
        }

        ReviewStep.BLOCK -> ConfirmDialog(
            "Block ${review.author}?",
            "All their files and scenes disappear for everyone, and they can't publish files. You can unblock them in Reports.",
            confirm = "Block", danger = true, onDismiss = { step = null }
        ) {
            step = null
            act({ RepositoryApi.block(review.authorId, true) }) {
                toast(context, "${review.author} is blocked")
                attempt++
                onChanged()
            }
        }

        ReviewStep.TELL -> ConfirmDialog(
            "File deleted", "Let ${review.author} know by email?",
            confirm = "Write email", danger = false, onDismiss = { step = null; onBack() }
        ) {
            step = null
            writeEmail(context, review, removed = true)
            onBack()
        }

        null -> Unit
    }
}
