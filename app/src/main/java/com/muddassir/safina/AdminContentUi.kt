package com.muddassir.safina

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import android.provider.OpenableColumns
import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.AutoStories
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.HistoryEdu
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Mosque
import androidx.compose.material.icons.filled.NightsStay
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.VolunteerActivism
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal val DangerColor = Color(0xFFB06A5C)

/* ------------------------------------------------------------------ */
/* Category look                                                       */
/* ------------------------------------------------------------------ */

/** Icons an admin can give a category. Keys are stored on the server: add freely, never rename. */
internal val CATEGORY_ICONS: Map<String, ImageVector> = linkedMapOf(
    "book" to Icons.AutoMirrored.Filled.MenuBook,
    "story" to Icons.Filled.AutoStories,
    "mosque" to Icons.Filled.Mosque,
    "school" to Icons.Filled.School,
    "star" to Icons.Filled.Star,
    "moon" to Icons.Filled.NightsStay,
    "heart" to Icons.Filled.Favorite,
    "charity" to Icons.Filled.VolunteerActivism,
    "people" to Icons.Filled.Groups,
    "history" to Icons.Filled.HistoryEdu,
    "idea" to Icons.Filled.Lightbulb,
    "world" to Icons.Filled.Public,
    "calm" to Icons.Filled.Spa
)

private val CATEGORY_ACCENTS = listOf("", "#7D8F5A", "#4F8A8B", "#5B7DB1", "#8C6BB1", "#B5654A", "#B8923A")

internal fun accentColor(hex: String): Color? =
    if (!Regex("#[0-9A-Fa-f]{6}").matches(hex)) null else Color(0xFF000000 or hex.drop(1).toLong(16))

/* ------------------------------------------------------------------ */
/* Draft workspace                                                     */
/* ------------------------------------------------------------------ */

private fun normalizeSnapshot(snapshot: DraftSnapshot): DraftSnapshot = snapshot.copy(
    collections = snapshot.collections.mapIndexed { ci, collection ->
        collection.copy(
            sortOrder = ci,
            categories = collection.categories.mapIndexed { ki, holder ->
                holder.copy(
                    sortOrder = ki,
                    documents = holder.documents.mapIndexed { di, doc -> doc.copy(sortOrder = di) }
                )
            }
        )
    }
)

private fun slugify(title: String, taken: Set<String>): String {
    val base = title.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').take(40)
    val slug = if (base.length >= 2) base else "collection_${newContentId().take(6)}"
    return if (slug in taken) "${slug.take(35)}_${newContentId().take(4)}" else slug
}

/** What the category dialog edits. */
internal data class CategoryForm(
    val title: String = "",
    val description: String = "",
    val icon: String = "",
    val accent: String = "",
    val showOnHome: Boolean = false,
    val showOnRead: Boolean = true
)

/**
 * The admin's working copy. Every edit is kept on the device at once, Save sends
 * it to the server as a draft, and only Publish changes what readers see.
 */
internal class AdminContentState(
    private val repo: ContentRepository,
    private val scope: CoroutineScope,
    private val onPublished: (ContentTree) -> Unit
) {
    var working by mutableStateOf<DraftSnapshot?>(null)
        private set
    var revision by mutableStateOf<Int?>(null)
        private set
    var dirty by mutableStateOf(false)
        private set
    var loading by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var message by mutableStateOf<String?>(null)
        private set
    var error by mutableStateOf<String?>(null)
        private set
    private var baseVersion = 1

    fun reset() {
        working = null
        revision = null
        dirty = false
        message = null
        error = null
    }

    fun load() {
        scope.launch {
            loading = true
            error = null
            message = null
            try {
                val workspace = repo.adminWorkspace()
                val draft = workspace.draft
                val local = repo.loadLocalAdminDraft()
                if (local != null && local.baseVersion == workspace.version && local.revision == draft?.revision) {
                    use(local.snapshot, local.baseVersion, draft?.revision, unsaved = true)
                    message = "Unsaved changes restored"
                } else {
                    if (local != null) repo.clearLocalAdminDraft()
                    if (draft != null) use(draft.snapshot, draft.baseVersion, draft.revision, unsaved = false)
                    else use(workspace.published, workspace.version, null, unsaved = false)
                }
            } catch (e: Exception) {
                error = when ((e as? ApiException)?.status) {
                    401, 403 -> "Your administrator sign-in has expired. Sign in again to edit."
                    else -> e.message ?: "Couldn't load the admin workspace"
                }
            } finally {
                loading = false
            }
        }
    }

    private fun use(snapshot: DraftSnapshot, base: Int, draftRevision: Int?, unsaved: Boolean) {
        working = normalizeSnapshot(snapshot)
        baseVersion = base
        revision = draftRevision
        dirty = unsaved
    }

    private fun run(failure: String, block: suspend () -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            error = null
            try {
                block()
            } catch (e: Exception) {
                error = e.message ?: failure
            } finally {
                busy = false
            }
        }
    }

    fun saveDraft() {
        val snapshot = working ?: return
        run("Couldn't save the draft. Your changes are kept on this device.") {
            val draft = repo.adminSaveDraft(baseVersion, revision, snapshot)
            revision = draft.revision
            baseVersion = draft.baseVersion
            settle(snapshot)
            message = "Draft saved"
        }
    }

    fun publish() {
        val snapshot = working ?: return
        run("Publish failed. Your changes are kept on this device.") {
            val tree = repo.adminPublish(baseVersion, revision, snapshot)
            baseVersion = tree.version
            revision = null
            settle(snapshot)
            message = "Published"
            onPublished(tree)
        }
    }

    /** Clears the unsaved mark, unless something was edited while [sent] was on its way. */
    private fun settle(sent: DraftSnapshot) {
        val current = working
        if (current === sent) {
            dirty = false
            repo.clearLocalAdminDraft()
        } else if (current != null) {
            repo.saveLocalAdminDraft(baseVersion, revision, current)
        }
    }

    fun discard() = run("Couldn't discard the draft.") {
        repo.adminDiscardDraft()
        repo.clearLocalAdminDraft()
        load()
    }

    private fun mutate(block: (DraftSnapshot) -> DraftSnapshot) {
        val next = normalizeSnapshot(block(working ?: return))
        working = next
        dirty = true
        message = null
        error = null
        repo.saveLocalAdminDraft(baseVersion, revision, next)
    }

    private fun edit(collectionId: String, block: (DraftCollection) -> DraftCollection) = mutate { snapshot ->
        snapshot.copy(collections = snapshot.collections.map { if (it.id == collectionId) block(it) else it })
    }

    /* ---------------- categories ---------------- */

    fun addCategory(form: CategoryForm) = mutate { snapshot ->
        snapshot.copy(
            collections = snapshot.collections + DraftCollection(
                id = newContentId(),
                slug = slugify(form.title, snapshot.collections.mapTo(mutableSetOf()) { it.slug }),
                title = form.title,
                description = form.description,
                sortOrder = snapshot.collections.size,
                isSystem = false,
                categories = emptyList(),
                icon = form.icon,
                accent = form.accent,
                showOnHome = form.showOnHome,
                showOnRead = form.showOnRead
            )
        )
    }

    fun updateCategory(id: String, form: CategoryForm) = edit(id) {
        it.copy(
            title = form.title,
            description = form.description,
            icon = form.icon,
            accent = form.accent,
            showOnHome = form.showOnHome,
            showOnRead = form.showOnRead
        )
    }

    fun deleteCategory(id: String) = mutate { snapshot ->
        snapshot.copy(collections = snapshot.collections.filterNot { it.id == id && !it.isSystem })
    }

    fun moveCategory(id: String, delta: Int) = mutate { snapshot ->
        val list = snapshot.collections.toMutableList()
        val from = list.indexOfFirst { it.id == id }
        if (from < 0 || from + delta !in list.indices) snapshot
        else {
            list.add(from + delta, list.removeAt(from))
            snapshot.copy(collections = list)
        }
    }

    /* ---------------- sub-cards ---------------- */

    fun document(docId: String): DraftDoc? =
        working?.collections?.firstNotNullOfOrNull { c -> c.documents().firstOrNull { it.id == docId } }

    /** [pages] are (title, Markdown) pairs. */
    fun addDocuments(collectionId: String, pages: List<Pair<String, String>>) = edit(collectionId) {
        it.addDocuments(pages.map { (title, content) -> DraftDoc(newContentId(), title, content, 0) })
    }

    fun updateDocument(collectionId: String, docId: String, title: String, content: String) =
        edit(collectionId) { it.updateDocument(docId, title, content) }

    fun deleteDocument(collectionId: String, docId: String) = edit(collectionId) { it.removeDocument(docId) }

    fun moveDocument(collectionId: String, docId: String, delta: Int) =
        edit(collectionId) { it.moveDocument(docId, delta) }

    fun moveDocumentTo(docId: String, collectionId: String) = mutate { it.moveDocumentTo(docId, collectionId) }
}

/* ------------------------------------------------------------------ */
/* Files                                                               */
/* ------------------------------------------------------------------ */

internal const val MAX_MARKDOWN_BYTES = 1024 * 1024

/** Reads a picked Markdown file as (file name, text), or explains why it can't be used. */
internal fun readMarkdownFile(context: Context, uri: Uri): Result<Pair<String, String>> = runCatching {
    val name = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
        if (it.moveToFirst()) it.getString(0) else null
    } ?: uri.lastPathSegment?.substringAfterLast('/') ?: "document.md"
    val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
        ?: error("“$name” couldn't be opened")
    check(bytes.size <= MAX_MARKDOWN_BYTES) { "“$name” is larger than 1 MB" }
    val text = runCatching { bytes.decodeToString(throwOnInvalidSequence = true) }.getOrNull()
    check(text != null && '\u0000' !in text) { "“$name” isn't a text file" }
    check(text.isNotBlank()) { "“$name” is empty" }
    name to text.removePrefix("\uFEFF")
}

/* ------------------------------------------------------------------ */
/* Draft bar and dialogs                                               */
/* ------------------------------------------------------------------ */

@Composable
internal fun AdminDraftBar(admin: AdminContentState) {
    var confirmPublish by remember { mutableStateOf(false) }
    var confirmDiscard by remember { mutableStateOf(false) }
    val pending = admin.dirty || admin.revision != null
    Column(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 4.dp)
            .glassCard(RoundedCornerShape(16.dp))
            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
    ) {
        Row(Modifier.heightIn(min = 40.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(8.dp).clip(CircleShape)
                    .background(if (pending) SafinaAccent else SafinaMuted.copy(alpha = 0.5f))
            )
            Spacer(Modifier.width(8.dp))
            Text(
                when {
                    admin.loading || (admin.working == null && admin.error == null) -> "Loading…"
                    admin.busy -> "Working…"
                    admin.working == null -> "Not loaded"
                    admin.dirty -> "Unsaved changes"
                    admin.revision != null -> "Draft, not published"
                    else -> admin.message ?: "Published"
                },
                fontSize = 12.5.sp,
                color = SafinaInk,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f)
            )
            if (admin.working != null && pending) {
                BarButton("Discard", SafinaMuted, !admin.busy) { confirmDiscard = true }
                if (admin.dirty) BarButton("Save", SafinaAccent, !admin.busy) { admin.saveDraft() }
                BarButton("Publish", SafinaAccent, !admin.busy) { confirmPublish = true }
            }
        }
        admin.error?.let { error ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(error, fontSize = 12.sp, lineHeight = 17.sp, color = DangerColor, modifier = Modifier.weight(1f))
                BarButton("Reload", SafinaAccent, !admin.loading) { admin.load() }
            }
        }
    }
    if (confirmPublish) {
        ConfirmDialog(
            "Publish these changes?", "Everyone using Safina gets them the next time the app syncs.",
            confirm = "Publish", danger = false, onDismiss = { confirmPublish = false }
        ) { confirmPublish = false; admin.publish() }
    }
    if (confirmDiscard) {
        ConfirmDialog(
            "Discard the draft?", "All unpublished changes are lost, including those saved on the server.",
            confirm = "Discard", danger = true, onDismiss = { confirmDiscard = false }
        ) { confirmDiscard = false; admin.discard() }
    }
}

@Composable
private fun BarButton(label: String, color: Color, enabled: Boolean, onClick: () -> Unit) {
    TextButton(
        onClick = onClick,
        enabled = enabled,
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp)
    ) {
        Text(label, fontSize = 13.sp, color = if (enabled) color else SafinaMuted.copy(alpha = 0.5f), fontWeight = FontWeight.Medium)
    }
}

@Composable
internal fun ConfirmDialog(
    title: String,
    message: String,
    confirm: String,
    danger: Boolean,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title, fontSize = 20.sp) },
    text = { Text(message) },
    confirmButton = {
        TextButton(onClick = onConfirm) { Text(confirm, color = if (danger) DangerColor else SafinaAccent) }
    },
    dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SafinaMuted) } }
)

@Composable
internal fun ConfirmDeleteDialog(title: String, message: String, onDismiss: () -> Unit, onConfirm: () -> Unit) =
    ConfirmDialog(title, message, "Delete", danger = true, onDismiss = onDismiss, onConfirm = onConfirm)

@Composable
internal fun AdminActionButton(label: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier
            .heightIn(min = 42.dp)
            .glass(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.5.sp,
            color = SafinaInk,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun CategoryDialog(
    heading: String,
    initial: CategoryForm,
    onDismiss: () -> Unit,
    onConfirm: (CategoryForm) -> Unit
) {
    var form by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(heading, fontSize = 20.sp) },
        text = {
            Column(
                Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                FormField("Title", form.title) { form = form.copy(title = it.take(80)) }
                FormField("Subtitle", form.description) { form = form.copy(description = it.take(200)) }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Icon", fontSize = 12.sp, color = SafinaMuted)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        (listOf<Pair<String, ImageVector?>>("" to null) + CATEGORY_ICONS.toList()).forEach { (key, icon) ->
                            PickerCell(selected = form.icon == key, onClick = { form = form.copy(icon = key) }) {
                                if (icon == null) Text("None", fontSize = 10.sp, color = SafinaMuted)
                                else Icon(icon, contentDescription = key, tint = SafinaInk, modifier = Modifier.size(20.dp))
                            }
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Colour", fontSize = 12.sp, color = SafinaMuted)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        // A colour set elsewhere stays selectable.
                        (CATEGORY_ACCENTS + initial.accent).distinctBy { it.uppercase() }.forEach { hex ->
                            PickerCell(
                                selected = form.accent.equals(hex, ignoreCase = true),
                                onClick = { form = form.copy(accent = hex) }
                            ) {
                                val color = accentColor(hex)
                                if (color == null) Text("None", fontSize = 10.sp, color = SafinaMuted)
                                else Box(Modifier.size(20.dp).clip(CircleShape).background(color))
                            }
                        }
                    }
                }
                FormSwitch("Show on Home", form.showOnHome) { form = form.copy(showOnHome = it) }
                FormSwitch("Show on Read", form.showOnRead) { form = form.copy(showOnRead = it) }
            }
        },
        confirmButton = {
            val valid = form.title.isNotBlank()
            TextButton(
                enabled = valid,
                onClick = { onConfirm(form.copy(title = form.title.trim(), description = form.description.trim())) }
            ) { Text("Done", color = if (valid) SafinaAccent else SafinaMuted) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SafinaMuted) } }
    )
}

@Composable
private fun PickerCell(selected: Boolean, onClick: () -> Unit, content: @Composable () -> Unit) {
    Box(
        Modifier
            .size(42.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SafinaField)
            .border(if (selected) 2.dp else 1.dp, if (selected) SafinaAccent else SafinaBorder, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { content() }
}

@Composable
private fun FormField(label: String, value: String, onChange: (String) -> Unit) {
    Column {
        Text(label, fontSize = 12.sp, color = SafinaMuted)
        Spacer(Modifier.height(4.dp))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = true,
            cursorBrush = SolidColor(SafinaAccent),
            textStyle = TextStyle(fontSize = 14.sp, color = SafinaInk),
            modifier = Modifier
                .fillMaxWidth()
                .glass(RoundedCornerShape(12.dp))
                .padding(horizontal = 12.dp, vertical = 11.dp)
        )
    }
}

@Composable
private fun FormSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { onChange(!checked) }, verticalAlignment = Alignment.CenterVertically) {
        Text(label, fontSize = 14.sp, color = SafinaInk, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onChange)
    }
}

@Composable
internal fun MoveTargetDialog(
    docTitle: String,
    targets: List<DisplayCollection>,
    onDismiss: () -> Unit,
    onMove: (DisplayCollection) -> Unit
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Move “$docTitle” to", fontSize = 20.sp) },
    text = {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            if (targets.isEmpty()) Text("There is no other category yet.", color = SafinaMuted)
            targets.forEach { target ->
                Text(
                    target.title,
                    fontSize = 15.sp,
                    color = SafinaInk,
                    modifier = Modifier.fillMaxWidth().clickable { onMove(target) }.padding(vertical = 13.dp)
                )
            }
        }
    },
    confirmButton = { TextButton(onClick = onDismiss) { Text("Cancel", color = SafinaMuted) } }
)

/* ------------------------------------------------------------------ */
/* Page editor                                                         */
/* ------------------------------------------------------------------ */

/** What the editor adds for the Public Repository and the Diary. */
internal class EditorOptions(
    val saveLabel: String = "Save to draft",
    val saving: Boolean = false,
    val maxBytes: Int = MAX_MARKDOWN_BYTES,
    val titleLimit: Int = 200,
    /** Unsaved work outside the title and text. */
    val otherChanges: Boolean = false,
    /** Work kept from last time, shown instead of the saved text. */
    val unsaved: Pair<String, String>? = null,
    /** Called when the app leaves the screen, with whether there is unsaved work. */
    val onPause: ((title: String, content: String, changed: Boolean) -> Unit)? = null,
    /** Asks for pictures and hands over the Markdown to insert. */
    val onAddPicture: ((insert: (String) -> Unit) -> Unit)? = null,
    /** Between the title and the text. */
    val fields: @Composable () -> Unit = {}
)

/** Title and Markdown with a preview in the reader itself. Saving goes to the draft unless [options] say otherwise. */
@Composable
internal fun PageEditorScreen(
    initialTitle: String,
    initialContent: String,
    collectionTitle: String,
    repo: ContentRepository,
    onClose: () -> Unit,
    options: EditorOptions = EditorOptions(),
    onSave: (title: String, content: String) -> Unit
) {
    val context = LocalContext.current
    var title by remember { mutableStateOf(options.unsaved?.first ?: initialTitle) }
    var field by remember { mutableStateOf(TextFieldValue(options.unsaved?.second ?: initialContent)) }
    var preview by remember { mutableStateOf(false) }
    var confirmClose by remember { mutableStateOf(false) }
    val content = field.text
    val changed = title != initialTitle || content != initialContent || options.otherChanges

    fun close() { if (changed) confirmClose = true else onClose() }
    BackHandler { if (preview) preview = false else close() }

    val onPause by rememberUpdatedState { options.onPause?.invoke(title, content, changed) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event -> if (event == Lifecycle.Event.ON_PAUSE) onPause() }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }

    val history = remember { EditHistory() }
    fun edit(new: TextFieldValue) {
        history.record(field, new, SystemClock.uptimeMillis())
        field = new
    }
    fun insert(text: String) = edit(insertBlock(field, text))

    if (preview) {
        val rows = remember(content) { parseDocument(content) }
        ReaderBody(
            title = title.ifBlank { "Untitled" },
            caption = collectionTitle,
            rows = rows,
            repo = repo,
            listState = rememberLazyListState(),
            actions = null,
            toolbarStart = {
                TextButton(onClick = { preview = false }) { Text("Edit", fontSize = 13.sp, color = SafinaAccent) }
            }
        )
    } else {
        Column(
            Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .imePadding()
                .padding(bottom = LocalBottomBarSpace.current)
        ) {
            Row(
                Modifier.fillMaxWidth().padding(6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = { close() }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = SafinaInk)
                }
                Spacer(Modifier.weight(1f))
                if (options.onAddPicture != null) {
                    IconButton(onClick = { options.onAddPicture.invoke(::insert) }) {
                        Icon(Icons.Filled.AddPhotoAlternate, contentDescription = "Add pictures", tint = SafinaInk)
                    }
                }
                TextButton(onClick = { preview = true }, enabled = content.isNotBlank()) {
                    Text("Preview", fontSize = 13.sp, color = if (content.isNotBlank()) SafinaInk else SafinaMuted)
                }
                TextButton(enabled = !options.saving, onClick = {
                    when {
                        title.isBlank() -> toast(context, "Add a title first")
                        content.isBlank() -> toast(context, "This page is empty")
                        content.encodeToByteArray().size > options.maxBytes ->
                            toast(context, "Pages can be up to ${options.maxBytes / 1024} KB")
                        else -> onSave(title.trim(), content)
                    }
                }) {
                    Text(
                        options.saveLabel, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                        color = if (options.saving) SafinaMuted else SafinaAccent
                    )
                }
            }
            EditorField(
                title, "Title", singleLine = true,
                TextStyle(fontSize = 19.sp, color = SafinaInk, fontWeight = FontWeight.SemiBold),
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)
            ) { title = it.take(options.titleLimit) }
            Box(Modifier.fillMaxWidth().padding(horizontal = 20.dp).height(1.dp).background(SafinaBorder))
            options.fields()
            val style = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = SafinaInk, fontFamily = FontFamily.Monospace)
            Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 20.dp, vertical = 8.dp)) {
                if (content.isEmpty()) Text("Start writing…", style = style.copy(color = SafinaMuted))
                BasicTextField(
                    value = field,
                    onValueChange = { edit(continueList(field, it)) },
                    cursorBrush = SolidColor(SafinaAccent),
                    textStyle = style,
                    modifier = Modifier.fillMaxSize()
                )
            }
            FormatBar(
                field, history.canUndo, history.canRedo,
                onUndo = { field = history.undo(field) },
                onRedo = { field = history.redo(field) },
                onEdit = ::edit
            )
        }
    }
    if (confirmClose) {
        ConfirmDialog(
            "Leave without saving?", "Your edits to this page will be lost.",
            confirm = "Leave", danger = true, onDismiss = { confirmClose = false }
        ) { confirmClose = false; onClose() }
    }
}

@Composable
internal fun EditorField(
    value: String,
    placeholder: String,
    singleLine: Boolean,
    style: TextStyle,
    modifier: Modifier,
    onChange: (String) -> Unit
) {
    Box(modifier) {
        if (value.isEmpty()) Text(placeholder, style = style.copy(color = SafinaMuted))
        BasicTextField(
            value = value,
            onValueChange = onChange,
            singleLine = singleLine,
            cursorBrush = SolidColor(SafinaAccent),
            textStyle = style,
            modifier = if (singleLine) Modifier.fillMaxWidth() else Modifier.fillMaxSize()
        )
    }
}
