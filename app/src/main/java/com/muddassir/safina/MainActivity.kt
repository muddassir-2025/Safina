package com.muddassir.safina

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.webkit.WebView
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.muddassir.safina.hadith.HadithWorkScheduler
import com.muddassir.safina.quran.ui.QuranExpandedOverlay
import com.muddassir.safina.quran.ui.QuranSearchScreen
import com.muddassir.safina.quran.ui.QuranSheetTab
import com.muddassir.safina.quran.ui.rememberQuranHubState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        enableEdgeToEdge()
        Analytics.init(applicationContext)
        CloudSession.init(applicationContext)
        handleAuthIntent(intent)
        setContent { ZikrApp() }
    }

    // The Google relay comes back through safina://auth?token=…
    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAuthIntent(intent)
    }

    private fun handleAuthIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme != "safina") return
        val token = data.getQueryParameter("token")
        val parts = token?.count { it == '.' } ?: 0
        android.util.Log.i(
            "SafinaAuth",
            "auth link: params=${data.queryParameterNames} tokenLen=${token?.length ?: 0} jwtParts=$parts"
        )
        if (!CloudSession.handleDeepLink(data)) {
            val reason = when {
                token == null -> "No token in the sign-in link"
                else -> "Sign-in link rejected (len=${token.length}, parts=$parts)"
            }
            Analytics.signInFailed(if (token == null) "missing_token" else "rejected_token")
            Toast.makeText(this, reason, Toast.LENGTH_LONG).show()
        }
    }
}

private const val CLOCK_SECONDS = 8f

private enum class AppScreen { Dashboard, Session, Studio, Repository, Diary }

@Composable
fun ZikrApp() {
    val context = LocalContext.current
    val store = remember { ZikrStore(context) }
    val scope = rememberCoroutineScope()

    var cards by remember { mutableStateOf(store.loadCards()) }
    val counts = remember {
        mutableStateMapOf<String, Int>().apply { cards.forEach { put(it.id, it.count) } }
    }
    var uploaded by remember { mutableStateOf(store.pickerScenes()) }
    var screen by remember { mutableStateOf(AppScreen.Dashboard) }
    var sessionCardId by remember { mutableStateOf<String?>(null) }
    var editorOpen by remember { mutableStateOf(false) }
    var editorTarget by remember { mutableStateOf<Zikr?>(null) }
    var htmlVersion by remember { mutableIntStateOf(0) }
    var thumbVersion by remember { mutableIntStateOf(0) }
    var quranOpenRequest by remember { mutableStateOf(false) }
    var currentTab by remember { mutableStateOf(AppTab.Home) }
    var settingsOpen by remember { mutableStateOf(false) }
    var quranExpanded by remember { mutableStateOf(false) }
    var quranBrowseOpen by remember { mutableStateOf(false) }
    var readRequest by remember { mutableStateOf<ReadRequest?>(null) }
    var readReturnTab by remember { mutableStateOf<AppTab?>(null) }
    var devModePref by remember { mutableStateOf(store.developerMode) }
    var lastUsedZikrId by remember { mutableStateOf(store.lastUsedZikrId) }
    val quranState = rememberQuranHubState()
    val contentRepo = remember { ContentRepository(context) }
    val mediaWeb = remember { MediaWebState(context) }
    var mediaOpened by remember { mutableStateOf(false) }
    DisposableEffect(Unit) { onDispose { mediaWeb.destroy() } }
    var tree by remember { mutableStateOf<ContentTree?>(null) }
    var syncing by remember { mutableStateOf(false) }
    /** Passages can be picked once the library on the device has been indexed. */
    var indexed by remember { mutableStateOf(false) }
    /** The passage each Home card shows, and the library version it was picked from. */
    var homePicks by remember { mutableStateOf<Pair<Int, Map<String, StoredPassage>>>(0 to emptyMap()) }
    var homeCards by remember { mutableStateOf<Map<String, HomeCard>>(emptyMap()) }

    fun syncContent() {
        if (syncing || !indexed) return
        syncing = true
        scope.launch {
            try {
                tree = contentRepo.sync(CloudSession.token)
            } catch (_: Exception) {
                // Offline: the library on the device stays as it is.
            } finally {
                syncing = false
            }
        }
    }
    LaunchedEffect(Unit) {
        tree = contentRepo.localTree()
        contentRepo.indexLocal()
        indexed = true
        syncContent()
    }
    val homeChoices = remember { HomeChoices(context) }
    var homeCardsOpen by remember { mutableStateOf(false) }
    val libraryState = rememberLazyListState()
    LaunchedEffect(tree, currentTab, indexed, homeChoices.chosen) {
        val library = tree ?: return@LaunchedEffect
        if (currentTab != AppTab.Home) return@LaunchedEffect
        val onHome = homeEntries(library, homeChoices.chosen, emptyList()).map { it.key }.toSet()
        val shown = library.collections.filter { categoryCard(it.slug) in onHome }.map { it.display() }
        val kept = homePicks.second.takeIf { homePicks.first == library.version }.orEmpty()
        val picks = buildMap {
            shown.forEach { c -> (kept[c.slug] ?: contentRepo.randomPassage(c.slug))?.let { put(c.slug, it) } }
        }
        homePicks = library.version to picks
        val categories = shown.associate { categoryCard(it.slug) to homeCard(it, picks[it.slug], contentRepo.lastRead(it.slug)) }
        val pages = library.collections.flatMap { collection ->
            collection.categories.flatMap { it.documents }.filter { pageCard(it.id) in onHome }.map { doc ->
                pageCard(doc.id) to HomeCard(
                    collection.title, doc.title, shorten(doc.excerpt), collection.icon, collection.accent,
                    ReadRequest.Page(collection.slug, doc.id)
                )
            }
        }
        homeCards = categories + pages
    }
    LaunchedEffect(currentTab) {
        if (currentTab == AppTab.Read) syncContent()
        if (currentTab == AppTab.Media) mediaWeb.onMediaShown()
    }
    LaunchedEffect(Unit) {
        runCatching { HadithWorkScheduler.ensureScheduled(context) }
    }

    // Seed the bundled default scenes once, on first launch.
    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            store.dropOldThumbnails()
            store.ensureBundledDefaults()
        }
        uploaded = store.pickerScenes()
        htmlVersion++
        // Keep the default scene tab current for everyone, not only when the
        // admin (or a user) happens to open Scene Studio. Fails silently offline.
        runCatching { Api.defaultScenes(store.defaultsEtag) }.onSuccess { result ->
            if (!result.notModified) {
                withContext(Dispatchers.IO) {
                    store.applyRemoteDefaults(result.items, result.hiddenBundledKeys)
                }
                store.defaultsEtag = result.version
                uploaded = store.pickerScenes()
                htmlVersion++
                thumbVersion++
            }
        }
    }

    var profileOpen by remember { mutableStateOf(false) }
    var channelSheetOpen by remember { mutableStateOf(false) }
    var protectionOpen by remember { mutableStateOf(false) }

    // After a Google sign-in, ask for the channel name once.
    LaunchedEffect(CloudSession.token) {
        if (!CloudSession.signedIn) return@LaunchedEffect
        withContext(Dispatchers.IO) { CloudSession.upgradeSession() }
        withContext(Dispatchers.IO) { CloudSession.refreshProfile() }
        Analytics.signedIn("google")
        if (CloudSession.token != null && CloudSession.profile?.channelName.isNullOrBlank()) channelSheetOpen = true
    }

    var soundEnabled by remember { mutableStateOf(store.soundEnabled) }
    var vibrationEnabled by remember { mutableStateOf(store.vibrationEnabled) }
    val systemDark = isSystemInDarkTheme()
    var darkMode by remember { mutableStateOf(store.darkModeOverride ?: systemDark) }

    // Dark mode is the app's own setting, so the system bar icons must follow it.
    val window = (context as? android.app.Activity)?.window
    LaunchedEffect(darkMode, window) {
        if (window == null) return@LaunchedEffect
        androidx.core.view.WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkMode
            isAppearanceLightNavigationBars = !darkMode
        }
    }

    var clockTime by remember { mutableFloatStateOf(0f) }
    var elapsedSeconds by remember { mutableFloatStateOf(0f) }
    var appPaused by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> appPaused = false
                Lifecycle.Event.ON_PAUSE -> {
                    appPaused = true
                    mediaWeb.flush()
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    LaunchedEffect(appPaused) {
        if (appPaused) {
            syncContent()
            return@LaunchedEffect
        }
        var previous = 0L
        while (true) {
            withFrameNanos { now ->
                if (previous != 0L) {
                    val dt = (now - previous) / 1_000_000_000f
                    // Never wrapped: scenes move at fractional speeds and would jump at the seam.
                    clockTime += dt / CLOCK_SECONDS
                    elapsedSeconds += dt
                }
                previous = now
            }
        }
    }

    fun refreshCards() {
        cards = store.loadCards()
        cards.forEach { if (counts[it.id] == null) counts[it.id] = it.count }
    }

    fun setCount(zikrId: String, value: Int) {
        val before = counts[zikrId] ?: 0
        counts[zikrId] = value
        store.saveCount(zikrId, value)
        if (value > before) store.addToToday(value - before)
        val card = cards.firstOrNull { it.id == zikrId }
        if (card != null && before < card.target && value >= card.target) {
            Analytics.sessionCompleted(card.id, card.sceneId, card.target, elapsedSeconds)
        }
    }

    fun saveCard(card: Zikr) {
        if (cards.any { it.id == card.id }) {
            store.updateCard(card)
        } else {
            store.addCard(card)
            counts[card.id] = card.count
        }
        refreshCards()
        editorOpen = false
        editorTarget = null
    }

    fun deleteCard(card: Zikr) {
        store.deleteCard(card.id)
        counts.remove(card.id)
        refreshCards()
        editorOpen = false
        editorTarget = null
    }

    /* ---------- upload flow ---------- */
    val instructions = remember { readAsset(context, "instructions.txt")?.decodeToString().orEmpty() }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    var pendingName by remember { mutableStateOf("") }
    var pendingReplaceId by remember { mutableStateOf<String?>(null) }
    var replaceRequestId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<HtmlSceneMeta?>(null) }
    var deleteSceneTarget by remember { mutableStateOf<HtmlSceneMeta?>(null) }
    var previewScene by remember { mutableStateOf<HtmlSceneMeta?>(null) }
    var pendingThumb by remember { mutableStateOf<String?>(null) }

    // First, so anything open on top of a tab closes before the tab does.
    BackHandler(enabled = screen == AppScreen.Dashboard && (currentTab == AppTab.Read || currentTab == AppTab.Dhikr)) {
        readReturnTab = null
        currentTab = AppTab.Home
    }
    BackHandler(enabled = editorOpen || pendingBytes != null || previewScene != null) {
        when {
            editorOpen && pendingBytes == null -> {
                editorOpen = false
                editorTarget = null
            }
            previewScene != null -> previewScene = null
            else -> {
                pendingBytes = null
                pendingReplaceId = null
                pendingThumb = null
            }
        }
    }

    val pickLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) {
            replaceRequestId = null
            return@rememberLauncherForActivityResult
        }
        val replacing = replaceRequestId
        pendingThumb = null
        scope.launch {
            val bytes = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                }.getOrNull()
            }
            when {
                bytes == null -> toast(context, "Couldn't read that file")
                bytes.isEmpty() -> toast(context, "That file is empty")
                bytes.size > MAX_HTML_BYTES -> toast(context, "Please choose a file under 2 MB")
                !looksLikeHtml(bytes) -> toast(context, "That doesn't look like an HTML file")
                else -> {
                    pendingName = nameFromHtml(bytes, uri)
                    pendingReplaceId = replacing
                    pendingBytes = bytes
                }
            }
            replaceRequestId = null
        }
    }

    val exampleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/html")
    ) { uri ->
        if (uri != null) scope.launch {
            val bytes = withContext(Dispatchers.IO) { readAsset(context, "garden_reference.html") }
            if (bytes != null) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                    }
                }
                toast(context, "Example scene saved")
            } else {
                toast(context, "Example file is unavailable")
            }
        }
    }

    fun openUpload() {
        pendingReplaceId = null
        pickLauncher.launch(arrayOf("text/html", "*/*"))
    }

    val baseSettings = SettingsActions(
        soundEnabled = soundEnabled,
        vibrationEnabled = vibrationEnabled,
        onToggleSound = {
            soundEnabled = !soundEnabled
            store.soundEnabled = soundEnabled
        },
        onToggleVibration = {
            vibrationEnabled = !vibrationEnabled
            store.vibrationEnabled = vibrationEnabled
        },
        darkMode = darkMode,
        onToggleDarkMode = {
            darkMode = !darkMode
            store.darkModeOverride = darkMode
            com.muddassir.safina.quran.widget.QuranReminderWidgetProvider
                .refreshAllWidgets(context)
        },
        onStudio = { screen = AppScreen.Studio },
        onQuran = {
            screen = AppScreen.Dashboard
            currentTab = AppTab.Home
            quranExpanded = true
        },
        signedIn = CloudSession.signedIn,
        identity = (CloudSession.profile?.channelName ?: CloudSession.profile?.email ?: CloudSession.emailUser)
            ?.let { if (CloudSession.isAdmin) "$it (admin)" else it },
        onSignIn = { CloudSession.signInSheetOpen = true },
        onProfile = { profileOpen = true },
        onSignOut = {
            CloudSession.signOut()
            toast(context, "Signed out")
        }
    )

    val palette = if (darkMode) DarkPalette else lightPaletteWithWarmth(quranState.themeWarmth)
    val track = palette.ink.copy(alpha = 0.14f).compositeOver(palette.surface)
    val colorScheme = if (darkMode) darkColorScheme(
        primary = palette.accent, onPrimary = palette.onInk,
        // Slider tracks; dialogs and menus.
        secondaryContainer = track, surfaceContainer = palette.surface, surfaceContainerHigh = palette.surface, surfaceContainerHighest = track,
        primaryContainer = palette.field, onPrimaryContainer = palette.ink,
        background = palette.backdropBottom, onBackground = palette.ink,
        surface = palette.surface, onSurface = palette.ink,
        surfaceVariant = palette.field, onSurfaceVariant = palette.muted,
        outline = palette.border, error = Color(0xFFB06A5C)
    ) else lightColorScheme(
        primary = palette.accent, onPrimary = palette.onInk,
        // Slider tracks; dialogs and menus.
        secondaryContainer = track, surfaceContainer = palette.surface, surfaceContainerHigh = palette.surface, surfaceContainerHighest = track,
        primaryContainer = palette.field, onPrimaryContainer = palette.ink,
        background = palette.backdropBottom, onBackground = palette.ink,
        surface = palette.surface, onSurface = palette.ink,
        surfaceVariant = palette.field, onSurfaceVariant = palette.muted,
        outline = palette.border, error = Color(0xFFB06A5C)
    )
    CompositionLocalProvider(LocalSafinaPalette provides palette) {
    MaterialTheme(colorScheme = colorScheme) {
    Box(Modifier.fillMaxSize()) {
        Crossfade(targetState = screen, animationSpec = tween(420), label = "screen") { current ->
            when (current) {
                AppScreen.Dashboard -> {
                    // The keyboard takes the bar's place, so typing never happens behind it.
                    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
                    // A WebView can't be recorded for the blur.
                    val backdrop = rememberGlassBackdrop().takeIf { currentTab != AppTab.Media }
                    CompositionLocalProvider(LocalBottomBarSpace provides if (typing) 0.dp else bottomBarSpace()) {
                    // Under the other tabs once it was opened, so it never has to load again.
                    if (currentTab == AppTab.Media) mediaOpened = true
                    if (mediaOpened) {
                        MediaScreen(mediaWeb, darkMode, visible = currentTab == AppTab.Media, onExit = { currentTab = AppTab.Home })
                    }
                    Box(Modifier.fillMaxSize().recordBackdrop(backdrop)) {
                        when (currentTab) {
                            AppTab.Home -> AppBackdrop {
                                HomeScreen(
                                    quranState = quranState,
                                    order = remember(tree, homeChoices.chosen, homeChoices.order) {
                                        homeEntries(tree, homeChoices.chosen, homeChoices.order).map { it.key }
                                    },
                                    cards = homeCards,
                                    onChooseCards = { homeCardsOpen = true },
                                    recentZikr = lastUsedZikrId?.let { id -> cards.firstOrNull { it.id == id } },
                                    recentCount = lastUsedZikrId?.let { id -> cards.firstOrNull { it.id == id } }?.let { counts[it.id] ?: it.count } ?: 0,
                                    uploaded = uploaded,
                                    thumbVersion = thumbVersion,
                                    onOpenQuran = { quranExpanded = true },
                                    onOpenCard = { card ->
                                        readRequest = card.target
                                        readReturnTab = AppTab.Home
                                        currentTab = AppTab.Read
                                    },
                                    onOpenRepository = { screen = AppScreen.Repository },
                                    onOpenDiary = { screen = AppScreen.Diary },
                                    onOpenZikr = { z ->
                                        lastUsedZikrId = z.id
                                        store.lastUsedZikrId = z.id
                                        sessionCardId = z.id
                                        screen = AppScreen.Session
                                    },
                                    onOpenDhikr = { currentTab = AppTab.Dhikr },
                                    onOpenSettings = { settingsOpen = true }
                                )
                            }
                            AppTab.Read -> ReadHost(
                                tree = tree,
                                repo = contentRepo,
                                manageMode = devModePref && AdminSession.active,
                                onOpenQuran = {
                                    quranState.quranSheetTab = QuranSheetTab.SURAH
                                    quranState.closeSurah()
                                    quranBrowseOpen = true
                                },
                                onOpenRepository = { screen = AppScreen.Repository },
                                onOpenDiary = { screen = AppScreen.Diary },
                                libraryState = libraryState,
                                home = homeChoices,
                                request = readRequest,
                                onRequestHandled = { readRequest = null },
                                onReturn = {
                                    readReturnTab?.let { currentTab = it }
                                    readReturnTab = null
                                },
                                onPublished = { newTree ->
                                    tree = newTree
                                    syncContent()
                                }
                            )
                            AppTab.Dhikr -> DhikrScreen(
                                week = { store.week() },
                                cards = cards,
                                counts = counts,
                                uploaded = uploaded,
                                thumbVersion = thumbVersion,
                                onOpen = { z ->
                                    lastUsedZikrId = z.id
                                    store.lastUsedZikrId = z.id
                                    sessionCardId = z.id
                                    screen = AppScreen.Session
                                },
                                onNew = {
                                    editorTarget = null
                                    editorOpen = true
                                },
                                onEdit = { z ->
                                    editorTarget = z
                                    editorOpen = true
                                },
                                onDelete = { z -> deleteCard(z) },
                                onOpenStudio = { screen = AppScreen.Studio },
                                onUpload = { openUpload() },
                                onReorder = { from, to ->
                                    if (from in cards.indices && to in cards.indices) {
                                        cards = cards.toMutableList().apply { add(to, removeAt(from)) }
                                        store.moveCard(from, to)
                                    }
                                }
                            )
                            AppTab.Media -> Unit
                        }
                    }
                    }
                    if (!typing) {
                        SafinaBottomBar(currentTab, backdrop, Modifier.align(Alignment.BottomCenter)) {
                            readReturnTab = null
                            currentTab = it
                        }
                    }
                }

                AppScreen.Session -> SessionScreen(
                    cards = cards,
                    counts = counts,
                    store = store,
                    htmlVersion = htmlVersion,
                    time = clockTime,
                    elapsed = elapsedSeconds,
                    paused = appPaused,
                    settings = baseSettings,
                    startCardId = sessionCardId,
                    onCount = { id, value -> setCount(id, value) },
                    onSnapshot = { zikr, dataUrl ->
                        if (zikr.sceneId.startsWith(HTML_SCENE_PREFIX)) {
                            val id = zikr.sceneId.removePrefix(HTML_SCENE_PREFIX)
                            if (!store.hasThumbnail(id)) {
                                decodePngDataUrl(dataUrl)?.let { bytes ->
                                    if (store.saveThumbnail(id, bytes)) thumbVersion++
                                }
                            }
                        }
                    },
                    onHome = { screen = AppScreen.Dashboard }
                )

                AppScreen.Repository -> FullPage {
                    RepositoryScreen(
                        manage = devModePref && AdminSession.active,
                        repo = contentRepo,
                        onNeedChannel = { channelSheetOpen = true },
                        onClose = { screen = AppScreen.Dashboard }
                    )
                }

                AppScreen.Diary -> FullPage { DiaryScreen(contentRepo, onClose = { screen = AppScreen.Dashboard }) }

                AppScreen.Studio -> SceneStudioHost(
                    store = store,
                    settings = baseSettings,
                    thumbVersion = thumbVersion,
                    time = clockTime,
                    onBack = { screen = AppScreen.Dashboard },
                    onLibraryChanged = {
                        uploaded = store.pickerScenes()
                        htmlVersion++
                    }
                )
            }
        }

        if (editorOpen) {
            ZikrEditorScreen(
                existing = editorTarget,
                cards = cards,
                uploaded = uploaded,
                thumbVersion = thumbVersion,
                active = pendingBytes == null,
                onUpload = { openUpload() },
                onDismiss = {
                    editorOpen = false
                    editorTarget = null
                },
                onSave = { saveCard(it) },
                onDelete = { deleteCard(it) }
            )
        }

        pendingBytes?.let { bytes ->
            HtmlPreviewOverlay(
                html = bytes.decodeToString(),
                confirmLabel = if (pendingReplaceId == null) "Add scene" else "Replace",
                onSnapshot = { pendingThumb = it },
                onCancel = {
                    pendingBytes = null
                    pendingReplaceId = null
                    pendingThumb = null
                },
                onConfirm = {
                    val replaceId = pendingReplaceId
                    val snapshot = pendingThumb?.let { decodePngDataUrl(it) }
                    if (replaceId != null) {
                        if (store.saveHtml(replaceId, bytes)) {
                            store.deleteThumbnail(replaceId)
                            snapshot?.let { store.saveThumbnail(replaceId, it) }
                            htmlVersion++
                            thumbVersion++
                            toast(context, "Scene replaced")
                        } else {
                            toast(context, "Couldn't save the scene")
                        }
                    } else {
                        val newId = UUID.randomUUID().toString().replace("-", "").take(16)
                        val name = pendingName.ifBlank { "My scene" }
                        if (store.saveHtml(newId, bytes)) {
                            store.addCustomScene(
                                HtmlSceneMeta(newId, name, "$newId.html", System.currentTimeMillis())
                            )
                            snapshot?.let { store.saveThumbnail(newId, it) }
                            uploaded = store.pickerScenes()
                            thumbVersion++
                            toast(context, if (editorOpen) "Scene added" else "Scene added · pick it in a dhikr card")
                        } else {
                            toast(context, "Couldn't save the scene")
                        }
                    }
                    pendingBytes = null
                    pendingReplaceId = null
                    pendingThumb = null
                }
            )
        }

        ThumbnailHarvester(
            scenes = uploaded,
            store = store,
            version = thumbVersion,
            onCaptured = { thumbVersion++ }
        )

        previewScene?.let { meta ->
            SceneViewerOverlay(
                meta = meta,
                store = store,
                onDismiss = { previewScene = null }
            )
        }

        renameTarget?.let { meta ->
            RenameSceneDialog(
                currentName = meta.name,
                onDismiss = { renameTarget = null },
                onRename = { newName ->
                    store.renameCustomScene(meta.id, newName)
                    renameTarget = null
                    uploaded = store.pickerScenes()
                    refreshCards()
                }
            )
        }

        deleteSceneTarget?.let { meta ->
            DeleteSceneDialog(
                name = meta.name,
                onDismiss = { deleteSceneTarget = null },
                onDelete = {
                    store.removeCustomScene(meta.id)
                    deleteSceneTarget = null
                    uploaded = store.pickerScenes()
                    refreshCards()
                }
            )
        }

        if (homeCardsOpen) FullPage {
            HomeCardsScreen(
                tree, homeChoices,
                onOpenRead = {
                    homeCardsOpen = false
                    readReturnTab = null
                    currentTab = AppTab.Read
                },
                onClose = { homeCardsOpen = false }
            )
        }

        if (profileOpen) {
            ProfileSheet(
                profile = CloudSession.profile,
                onEditChannel = {
                    profileOpen = false
                    channelSheetOpen = true
                },
                onSignOut = {
                    CloudSession.signOut()
                    profileOpen = false
                    toast(context, "Signed out")
                },
                onDismiss = { profileOpen = false }
            )
        }

        if (protectionOpen) {
            ProtectionAdminScreen(onClose = { protectionOpen = false })
        }

        if (channelSheetOpen) {
            ChannelSheet(
                onDismiss = { channelSheetOpen = false },
                onSaved = {
                    channelSheetOpen = false
                    scope.launch { CloudSession.refreshProfile() }
                }
            )
        }

        if (CloudSession.signInSheetOpen) {
            SignInSheet(onDismiss = { CloudSession.signInSheetOpen = false })
        }

        if (quranExpanded) {
            QuranExpandedOverlay(
                state = quranState,
                onClose = { quranExpanded = false }
            )
        }

        if (quranBrowseOpen) {
            QuranSearchScreen(
                state = quranState,
                onDismiss = { quranBrowseOpen = false }
            )
        }

        if (settingsOpen) {
            SettingsScreen(
                quranState = quranState,
                store = store,
                soundEnabled = soundEnabled,
                onToggleSound = {
                    soundEnabled = !soundEnabled
                    store.soundEnabled = soundEnabled
                },
                vibrationEnabled = vibrationEnabled,
                onToggleVibration = {
                    vibrationEnabled = !vibrationEnabled
                    store.vibrationEnabled = vibrationEnabled
                },
                darkMode = darkMode,
                onToggleDarkMode = {
                    darkMode = !darkMode
                    store.darkModeOverride = darkMode
                    com.muddassir.safina.quran.widget.QuranReminderWidgetProvider
                        .refreshAllWidgets(context)
                },
                onChooseHomeCards = {
                    settingsOpen = false
                    homeCardsOpen = true
                },
                developerMode = devModePref,
                onToggleDeveloperMode = {
                    devModePref = !devModePref
                    store.developerMode = devModePref
                },
                onOpenProtection = {
                    settingsOpen = false
                    protectionOpen = true
                },
                onSignIn = {
                    settingsOpen = false
                    CloudSession.signInSheetOpen = true
                },
                onProfile = {
                    settingsOpen = false
                    profileOpen = true
                },
                onDismiss = { settingsOpen = false }
            )
        }

    }
    }
    }
}

/** A page without the floating bar, so nothing half-written is lost by switching tabs. */
@Composable
private fun FullPage(content: @Composable () -> Unit) {
    val typing = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    val bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    CompositionLocalProvider(LocalBottomBarSpace provides if (typing) 0.dp else bottom) {
        // Takes every touch, so none reaches a screen underneath.
        AppBackdrop(Modifier.pointerInput(Unit) {}) { content() }
    }
}

/* ---------- upload helpers ---------- */

internal fun looksLikeHtml(bytes: ByteArray): Boolean {
    val head = bytes.decodeToString(0, minOf(bytes.size, 1024)).lowercase()
    return "<html" in head || "<!doctype html" in head || "<canvas" in head
}

internal fun nameFromHtml(bytes: ByteArray, uri: Uri): String {
    val head = bytes.decodeToString(0, minOf(bytes.size, 8192))
    val title = Regex("<title[^>]*>(.*?)</title>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL))
        .find(head)?.groupValues?.getOrNull(1)
        ?.replace(Regex("\\s+"), " ")
        ?.trim()
    if (!title.isNullOrBlank()) return title.take(48)
    val segment = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: ""
    return segment.substringBeforeLast('.').take(48).ifBlank { "My scene" }
}

internal fun toast(context: Context, message: String) {
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

private fun readAsset(context: Context, name: String): ByteArray? =
    runCatching { context.assets.open(name).use { it.readBytes() } }.getOrNull()
