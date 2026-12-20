package com.muddassir.safina

import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Color
import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.ActivityInfo
import android.graphics.Bitmap
import android.net.Uri
import android.view.ContextThemeWrapper
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.RenderProcessGoneDetail
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.webkit.JavaScriptReplyProxy
import androidx.webkit.WebViewCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import org.json.JSONObject
import androidx.webkit.WebViewFeature
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import android.widget.FrameLayout

/** How long a report can be taken back before it is sent. */
private const val UNDO_MS = 7000L

/** YouTube's dark background; Media loads on it whatever the app's theme is. */
private const val MEDIA_DARK = 0xFF0F0F0F.toInt()

private const val SUBSCRIPTIONS_URL = "https://m.youtube.com/feed/subscriptions"

/** YouTube's Settings; its first entry is Switch account. */
private const val SETTINGS_URL = "https://m.youtube.com/select_site"

/** The gear that page.js adds next to the YouTube logo opens this. */
private const val MENU_URL = "safina://media"

/** What the user lets into Media. Subscriptions, channels and account pages are always there. */
internal data class MediaRules(
    val search: Boolean = false,
    val home: Boolean = false,
    /** Shorts of channels the user follows or opened; never YouTube's own Shorts feed. */
    val shorts: Boolean = true,
    /** Text and picture posts of channels. */
    val posts: Boolean = true,
    /** The user's own history, playlists and saved videos. */
    val library: Boolean = true,
    /** Leaves out the channels hidden for everyone. */
    val protection: Boolean = true
)

/**
 * Returns [raw] if Media may open it, or null to block it.
 *
 * An allowed URL is returned unchanged, host included. YouTube moves phones
 * between www. and m.; rewriting the host back made the two redirect each other
 * forever and left the tab black.
 */
internal fun safeMediaUrl(raw: String?, rules: MediaRules = MediaRules()): String? {
    val uri = runCatching { java.net.URI(raw.orEmpty().substringBefore('#').replace("|", "%7C")) }
        .getOrNull() ?: return null
    if (uri.scheme != "https" && uri.scheme != "http") return null
    val host = uri.host?.lowercase() ?: return null

    if (host == "youtube.com" || host == "www.youtube.com" || host == "m.youtube.com") {
        val path = uri.path?.ifEmpty { "/" } ?: "/"
        val allowed = when {
            path == "/" -> rules.home
            path == "/results" -> rules.search
            path.startsWith("/shorts/") -> rules.shorts && path.length > "/shorts/".length
            !rules.posts && (path.startsWith("/post/") || path.endsWith("/posts") || path.endsWith("/community")) -> false
            MEDIA_LIBRARY_PATHS.any { path == it || path.startsWith("$it/") } -> rules.library
            path == "/watch" -> uri.rawQuery.orEmpty().split('&').any { it.startsWith("v=") && it.length > 2 }
            MEDIA_PATHS.any { path == it || path.startsWith("$it/") } -> true
            MEDIA_PREFIXES.any { path.startsWith(it) } -> true
            else -> false
        }
        return if (allowed) raw else null
    }
    return if (host in MEDIA_ACCOUNT_HOSTS) raw else null
}

private val MEDIA_PATHS = listOf(
    "/feed/subscriptions", "/feed/channels",
    "/profile", "/account", "/accounts", "/settings",
    "/select_site", "/signout", "/logout", "/o/oauth2"
)
private val MEDIA_LIBRARY_PATHS = listOf("/feed/library", "/feed/you", "/feed/history", "/feed/playlists", "/playlist")
private val MEDIA_PREFIXES = listOf("/@", "/channel/", "/c/", "/user/", "/post/", "/signin", "/ServiceLogin")
private val MEDIA_ACCOUNT_HOSTS = setOf(
    "accounts.google.com", "accounts.youtube.com", "myaccount.google.com",
    "consent.youtube.com", "consent.google.com", "policies.google.com"
)

private const val YOUTUBE_ORIGIN = "https://m.youtube.com"
private const val RESTRICTED_FLAG = 0x8000000L

/** YouTube's PREF cookie with Restricted Mode on; it is one bit of the hexadecimal `f2` part. */
internal fun restrictedPref(pref: String): String {
    val parts = pref.split('&').filter { it.isNotBlank() }
    val flags = parts.firstOrNull { it.startsWith("f2=") }?.drop(3)?.toLongOrNull(16) ?: 0L
    if (flags and RESTRICTED_FLAG != 0L) return pref
    return (parts.filterNot { it.startsWith("f2=") } + "f2=${(flags or RESTRICTED_FLAG).toString(16)}").joinToString("&")
}

private fun isHome(raw: String): Boolean = Uri.parse(raw).let {
    it.host?.endsWith("youtube.com") == true && it.path.orEmpty() in setOf("", "/")
}

private fun isAllowedShortsSource(raw: String): Boolean {
    val path = runCatching { Uri.parse(raw).path.orEmpty() }.getOrDefault("")
    // From one Short, page.js only moves to another of the same list.
    return path.startsWith("/feed/subscriptions") || path == "/feed/channels" || path.startsWith("/shorts/") ||
        path.startsWith("/@") || path.startsWith("/channel/") ||
        path.startsWith("/c/") || path.startsWith("/user/")
}

private const val SIGN_IN_URL = "https://accounts.google.com/ServiceLogin?service=youtube&continue=" +
    "https%3A%2F%2Fm.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26app%3Dm%26next%3D%252Ffeed%252Fsubscriptions"

private fun isSubscriptions(url: String?) = url?.contains("youtube.com/feed/subscriptions") == true

/** YouTube sets LOGIN_INFO only for a signed-in session. */
private fun signedInToYouTube(): Boolean =
    CookieManager.getInstance().getCookie("https://m.youtube.com").orEmpty()
        .split(';').any { it.trim().startsWith("LOGIN_INFO=") }

/**
 * Owns the one WebView used by the Media tab so that switching tabs does not
 * destroy the YouTube session or interrupt an allowed video.
 */
class MediaWebState(private val context: Context) {
    private var webView: WebView? = null
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var customViewDialog: Dialog? = null
    private var currentUrl: String = SUBSCRIPTIONS_URL

    /** True until there is a page to show; later pages load while the last one stays. */
    var loading by mutableStateOf(true)
        private set

    /** True while any page is on its way. */
    var pageLoading by mutableStateOf(false)
        private set
    private var hasPage = false

    /** Message for a page that could not load; null while the page is usable. */
    var error by mutableStateOf<String?>(null)
        private set

    /** YouTube answers a signed-out Subscriptions request with an empty page, so the app asks instead. */
    var needsSignIn by mutableStateOf(false)
        private set

    private fun showPage() {
        loading = false
        if (error == null) hasPage = true
    }

    private fun updateSignIn(url: String?) {
        needsSignIn = isSubscriptions(url) && !signedInToYouTube()
    }

    private val prefs = context.getSharedPreferences("media", Context.MODE_PRIVATE)
    private val pageScript by lazy { script("explicit.js") + "\n" + script("page.js") }

    private fun script(name: String) = context.assets.open("media/$name").bufferedReader().use { it.readText() }

    internal var rules by mutableStateOf(
        MediaRules().let {
            MediaRules(
                prefs.getBoolean("search", it.search), prefs.getBoolean("home", it.home),
                prefs.getBoolean("shorts", it.shorts), prefs.getBoolean("posts", it.posts),
                prefs.getBoolean("library", it.library), prefs.getBoolean("protection", it.protection)
            )
        }
    )
        private set

    var menuOpen by mutableStateOf(false)

    /** The list of reported videos, opened from the menu. */
    var reportedOpen by mutableStateOf(false)

    internal fun changeRules(next: MediaRules) {
        rules = next
        prefs.edit().putBoolean("search", next.search).putBoolean("home", next.home)
            .putBoolean("shorts", next.shorts).putBoolean("posts", next.posts)
            .putBoolean("library", next.library).putBoolean("protection", next.protection).apply()
        val view = webView ?: return
        if (safeMediaUrl(currentUrl, next) == null) view.loadUrl(SUBSCRIPTIONS_URL) else applyRules(view)
    }

    /**
     * Restricted Mode, YouTube's filter for mature videos, is always on. YouTube keeps it
     * in a cookie that it sometimes rewrites, so it is put back around every page.
     */
    private fun keepRestricted() {
        val cookies = CookieManager.getInstance()
        val current = cookies.getCookie(YOUTUBE_ORIGIN).orEmpty().split(';')
            .map { it.trim() }.firstOrNull { it.startsWith("PREF=") }?.removePrefix("PREF=").orEmpty()
        val wanted = restrictedPref(current)
        if (wanted == current) return
        cookies.setCookie(YOUTUBE_ORIGIN, "PREF=$wanted; Domain=.youtube.com; Path=/; Secure; Max-Age=63072000")
        cookies.flush()
    }

    private fun applyRules(view: WebView) {
        val r = rules
        view.evaluateJavascript(
            "window.__safinaRules={search:${r.search},home:${r.home},shorts:${r.shorts},posts:${r.posts},library:${r.library}};" +
                "window.__safinaGone=${protection.script(r.protection)};$pageScript",
            null
        )
    }

    /** Opens one of the places listed in the menu. */
    fun open(url: String) {
        menuOpen = false
        webView?.loadUrl(url)
    }

    private var dark = false

    /** A WebView can't change its colour scheme, so a different one replaces it on the same page. */
    fun setDark(value: Boolean) {
        if (dark == value) return
        dark = value
        if (webView != null) discardView()
    }

    fun signIn() {
        needsSignIn = false
        hasPage = false
        loading = true
        webView?.loadUrl(SIGN_IN_URL)
    }

    @SuppressLint("SetJavaScriptEnabled")
    fun obtain(): WebView {
        webView?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        // YouTube follows the colour scheme of the theme its WebView was created with.
        val view = WebView(
            ContextThemeWrapper(
                context,
                if (dark) android.R.style.Theme_Material_NoActionBar
                else android.R.style.Theme_Material_Light_NoActionBar
            )
        )
        // Without this Compose wraps the view's height and Chromium then reports a page
        // height of 0, so YouTube picks its landscape layout and squashes the player.
        view.layoutParams = ViewGroup.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT
        )
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
            WebViewCompat.addDocumentStartJavaScript(view, script("start.js"), setOf("https://*.youtube.com"))
        }
        if (WebViewFeature.isFeatureSupported(WebViewFeature.WEB_MESSAGE_LISTENER)) {
            WebViewCompat.addWebMessageListener(view, "safinaThumbs", setOf("https://*.youtube.com")) { _, message, _, _, reply ->
                message.data?.let { answerThumbnail(it, reply) }
            }
        }
        scope.launch { thumbnails.prepare() }
        refreshProtection()
        view.setBackgroundColor(MEDIA_DARK)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            mediaPlaybackRequiresUserGesture = false
            loadWithOverviewMode = true
            useWideViewPort = true
            javaScriptCanOpenWindowsAutomatically = false
            setSupportMultipleWindows(false)
            allowFileAccess = false
            allowContentAccess = false
            setGeolocationEnabled(false)
            setSupportZoom(false)
            // YouTube serves a broken shell to Android WebViews that advertise
            // the `wv` marker or the old Version/4.0 browser token. Match the
            // working BrowserSession configuration used by urlblocker2.
            userAgentString = userAgentString
                .replace(Regex(";\\s*wv\\)"), ")")
                .replace("Version/4.0 ", "")
            loadsImagesAutomatically = true
            mixedContentMode = android.webkit.WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                safeBrowsingEnabled = true
            }
        }
        view.isVerticalScrollBarEnabled = true
        view.overScrollMode = View.OVER_SCROLL_NEVER
        view.isScrollbarFadingEnabled = true
        view.webChromeClient = object : WebChromeClient() {
            override fun onShowCustomView(view: View, callback: CustomViewCallback) {
                if (customView != null) {
                    callback.onCustomViewHidden()
                    return
                }
                val dialog = Dialog(context, android.R.style.Theme_Black_NoTitleBar_Fullscreen)
                val container = FrameLayout(context).apply {
                    setBackgroundColor(Color.BLACK)
                    addView(view, FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    ))
                }
                dialog.setContentView(container)
                dialog.window?.let { window ->
                    window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    WindowCompat.setDecorFitsSystemWindows(window, false)
                    WindowCompat.getInsetsController(window, container).apply {
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        hide(WindowInsetsCompat.Type.systemBars())
                    }
                }
                dialog.setOnDismissListener { exitCustomView(notify = true) }
                customView = view
                customViewCallback = callback
                customViewDialog = dialog
                dialog.show()
                turnToLandscape()
            }

            override fun onHideCustomView() {
                exitCustomView(notify = true)
            }
        }
        view.webViewClient = object : WebViewClient() {
            private fun blocked(raw: String): Boolean =
                safeMediaUrl(raw, rules) == null ||
                    (raw.contains("youtube.com/shorts/") && !isAllowedShortsSource(currentUrl))

            private fun leave(view: WebView, raw: String) {
                // Signing in and switching accounts end on Home.
                if (!isHome(raw) && view.canGoBack()) view.goBack() else view.loadUrl(SUBSCRIPTIONS_URL)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val raw = request.url.toString()
                if (raw == MENU_URL) {
                    openMenu()
                    return true
                }
                if (!request.isForMainFrame || !blocked(raw)) return false
                if (isHome(raw)) view.loadUrl(SUBSCRIPTIONS_URL)
                return true
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val raw = url ?: SUBSCRIPTIONS_URL
                if (raw.startsWith("about:blank")) return
                if (blocked(raw)) {
                    leave(view, raw)
                    return
                }
                currentUrl = raw
                keepRestricted()
                error = null
                pageLoading = true
                if (!hasPage) loading = true
                needsSignIn = false
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                super.onPageCommitVisible(view, url)
                showPage()
                applyRules(view)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                failure: WebResourceError
            ) {
                if (!request.isForMainFrame) return
                loading = false
                pageLoading = false
                hasPage = false
                error = when (failure.errorCode) {
                    ERROR_HOST_LOOKUP, ERROR_CONNECT, ERROR_IO, ERROR_TIMEOUT ->
                        "You're offline. Media needs an internet connection."
                    else -> "YouTube couldn't be loaded."
                }
            }

            override fun onRenderProcessGone(view: WebView, detail: RenderProcessGoneDetail): Boolean {
                // Without this the whole app is killed together with the page.
                discardView()
                loading = false
                error = "The page stopped working."
                return true
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                pageLoading = false
                showPage()
                updateSignIn(url)
                applyRules(view)
                keepRestricted()
                CookieManager.getInstance().flush()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                val raw = url ?: return
                if (raw.startsWith("about:blank")) return
                // Single-page history changes do not always hit shouldOverrideUrlLoading.
                if (blocked(raw)) {
                    leave(view, raw)
                    return
                }
                currentUrl = raw
                if (!pageLoading) {
                    updateSignIn(raw)
                    applyRules(view)
                }
            }
        }
        loading = true
        keepRestricted()
        view.loadUrl(currentUrl)
        webView = view
        return view
    }

    /** Called when the Media destination is selected again. */
    fun onMediaShown() {
        if (error != null) retry()
        refreshProtection()
    }

    fun retry() {
        error = null
        loading = true
        webView?.loadUrl(currentUrl)
    }

    /** Goes back one page. Returns false at the start, so the caller can leave Media. */
    fun handleBack(): Boolean {
        val view = webView ?: return false
        if (error != null || needsSignIn || !view.canGoBack()) return false
        view.goBack()
        return true
    }

    fun flush() {
        runCatching { CookieManager.getInstance().flush() }
    }

    fun onResume() {
        webView?.let {
            it.onResume()
            it.resumeTimers()
        }
    }

    fun onPause() {
        scope.launch { thumbnails.save() }
        webView?.let {
            it.onPause()
            it.pauseTimers()
        }
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val thumbnails = ThumbnailChecker.get(context)

    /** page.js asks about one picture; the answer is its score, or -1 when it couldn't be checked. */
    private fun answerThumbnail(request: String, reply: JavaScriptReplyProxy) {
        val json = runCatching { JSONObject(request) }.getOrNull() ?: return
        json.optJSONObject("report")?.let {
            report(it)
            return
        }
        val key = json.optString("key")
        scope.launch {
            val score = thumbnails.score(key, json.optString("url"), json.optBoolean("short")) ?: -1f
            runCatching { reply.postMessage(JSONObject().put("key", key).put("score", score.toDouble()).toString()) }
        }
    }

    private val protection by lazy { MediaProtection(context) }

    /** The report that can still be taken back; it is sent when the time for that is over. */
    internal var undoable by mutableStateOf<VideoReport?>(null)
        private set
    private val sending = mutableMapOf<String, Job>()

    internal var reportedVideos by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set

    fun openMenu() {
        reportedVideos = protection.hiddenVideos()
        menuOpen = true
    }

    private fun report(json: JSONObject) {
        val report = VideoReport.from(json) ?: return
        // Gone for this user at once, whatever others report.
        protection.hideVideo(report.videoId, report.title)
        undoable = report
        sending.remove(report.videoId)?.cancel()
        sending[report.videoId] = scope.launch {
            delay(UNDO_MS)
            sending.remove(report.videoId)
            if (undoable == report) undoable = null
            if (runCatching { protection.send(report) }.isFailure) toast(context, "The report couldn't be sent. The video stays hidden.")
        }
    }

    /** Brings a reported video back; a report that wasn't sent yet never is. */
    fun showAgain(videoId: String) {
        sending.remove(videoId)?.cancel()
        if (undoable?.videoId == videoId) undoable = null
        protection.showVideo(videoId)
        reportedVideos = protection.hiddenVideos()
        webView?.let { applyRules(it) }
    }

    private fun refreshProtection() {
        scope.launch {
            val changed = runCatching { protection.refresh() }.getOrDefault(false)
            if (changed) webView?.let { applyRules(it) }
        }
    }

    private val activity: Activity?
        get() = generateSequence(context) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()

    /** Fullscreen is sideways, except for a video that is taller than wide. */
    private fun turnToLandscape() {
        webView?.evaluateJavascript(
            "(function(){var v=document.querySelector('video');return !!v&&v.videoHeight>v.videoWidth})()"
        ) { tall ->
            // The answer may come after fullscreen was already left.
            if (tall != "true" && customView != null) {
                activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
            }
        }
    }

    private fun exitCustomView(notify: Boolean) {
        if (customView != null) activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        val callback = customViewCallback
        customView = null
        customViewCallback = null
        customViewDialog?.let { dialog ->
            customViewDialog = null
            if (dialog.isShowing) dialog.dismiss()
        }
        if (notify) runCatching { callback?.onCustomViewHidden() }
    }

    private fun discardView() {
        exitCustomView(notify = false)
        webView?.let { view ->
            (view.parent as? ViewGroup)?.removeView(view)
            view.destroy()
        }
        webView = null
        hasPage = false
        pageLoading = false
        generation++
    }

    /** Changes when the WebView had to be replaced, so the screen attaches the new one. */
    var generation by mutableIntStateOf(0)
        private set

    fun destroy() {
        exitCustomView(notify = true)
        webView?.let { view ->
            runCatching {
                flush()
                (view.parent as? ViewGroup)?.removeView(view)
                view.stopLoading()
                view.loadUrl("about:blank")
                view.destroy()
            }
        }
        webView = null
        scope.cancel()
    }
}

/** Stays in place, out of sight, while another tab is [visible], so coming back finds the page as it was. */
@Composable
fun MediaScreen(webState: MediaWebState, dark: Boolean, visible: Boolean, onExit: () -> Unit) {
    LaunchedEffect(dark) { webState.setDark(dark) }
    BackHandler(enabled = visible) { if (!webState.handleBack()) onExit() }
    var webViewReady by remember { mutableStateOf(false) }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(Unit) {
        // Avoid constructing Chromium while Compose is still measuring the
        // destination at 0x0; that leaves YouTube's 100vh viewport broken.
        androidx.compose.runtime.withFrameNanos { }
        androidx.compose.runtime.withFrameNanos { }
        webViewReady = true
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> webState.onResume()
                Lifecycle.Event.ON_PAUSE -> webState.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    val error = webState.error
    Box(
        Modifier
            .fillMaxSize()
            .background(LocalSafinaPalette.current.backdropBottom)
            .statusBarsPadding()
    ) {
        if (webViewReady) {
            key(webState.generation) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { webState.obtain() },
                    update = { it.visibility = if (visible) View.VISIBLE else View.INVISIBLE }
                )
            }
        }
        if (!visible) return@Box
        if (webState.pageLoading && !webState.loading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(2.dp), color = SafinaAccent, trackColor = ComposeColor.Transparent
            )
        }
        if (error != null || webState.loading || webState.needsSignIn) {
            val loadingOnly = error == null && !webState.needsSignIn
            Column(
                Modifier
                    .fillMaxSize()
                    .background(if (loadingOnly) ComposeColor(MEDIA_DARK) else LocalSafinaPalette.current.backdropBottom)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                if (error == null && webState.needsSignIn) {
                    Text(
                        "Your YouTube subscriptions",
                        fontSize = 20.sp,
                        color = SafinaInk,
                        fontFamily = FontFamily.Serif,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Sign in to YouTube to watch the channels you follow, without the distractions.",
                        fontSize = 13.5.sp,
                        lineHeight = 20.sp,
                        color = SafinaMuted,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(18.dp))
                    Button(
                        onClick = { webState.signIn() },
                        colors = ButtonDefaults.buttonColors(containerColor = SafinaInk, contentColor = SafinaOnInk)
                    ) { Text("Sign in to YouTube", fontSize = 14.sp) }
                } else if (error == null) {
                    CircularProgressIndicator(color = SafinaAccent, strokeWidth = 2.5.dp, modifier = Modifier.size(30.dp))
                    Spacer(Modifier.height(14.dp))
                    Text("Loading Media…", fontSize = 13.sp, color = ComposeColor(0xFFB8B8B8))
                } else {
                    Text(error, fontSize = 15.sp, color = SafinaInk, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { webState.retry() }) {
                        Text("Try again", fontSize = 14.sp, color = SafinaAccent)
                    }
                }
            }
        }
        AnimatedVisibility(
            webState.undoable != null,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 }
        ) {
            UndoBar("Video reported and hidden", onUndo = { webState.undoable?.let { webState.showAgain(it.videoId) } })
        }
    }
    if (!visible) return
    if (webState.menuOpen) MediaMenu(webState)
    if (webState.reportedOpen) ReportedVideosMenu(webState)
}

/** Shown for a few seconds after a report, above the floating bar. */
@Composable
private fun UndoBar(text: String, onUndo: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .padding(start = 16.dp, end = 16.dp, bottom = 108.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(SafinaInk)
            .padding(start = 18.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text, fontSize = 14.5.sp, color = SafinaOnInk, modifier = Modifier.weight(1f))
        TextButton(onClick = onUndo) {
            Text("Undo", fontSize = 15.sp, color = SafinaOnInk, fontWeight = FontWeight.Bold)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MediaMenu(state: MediaWebState) {
    val rules = state.rules
    ModalBottomSheet(
        onDismissRequest = { state.menuOpen = false },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SafinaSurface
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp)) {
            MenuHeading("Protection")
            SettingsToggleRow("Search", "Find any video on YouTube", rules.search) {
                state.changeRules(rules.copy(search = !rules.search))
            }
            SettingsToggleRow("Home feed", "YouTube's recommendations, with an icon at the top", rules.home) {
                state.changeRules(rules.copy(home = !rules.home))
            }
            SettingsToggleRow("Shorts", "Only Shorts of the channels you open or follow, never random ones", rules.shorts) {
                state.changeRules(rules.copy(shorts = !rules.shorts))
            }
            SettingsToggleRow("Posts", "Text and picture posts from channels", rules.posts) {
                state.changeRules(rules.copy(posts = !rules.posts))
            }
            SettingsToggleRow("Library", "Your history, playlists and saved videos", rules.library) {
                state.changeRules(rules.copy(library = !rules.library))
            }
            SettingsToggleRow("Global protection", "Also leave out channels that Safina protects everyone from", rules.protection) {
                state.changeRules(rules.copy(protection = !rules.protection))
            }
            MenuLink("Videos you reported (${state.reportedVideos.size})") {
                state.menuOpen = false
                state.reportedOpen = true
            }
            MenuHeading("Account")
            MenuLink("Switch account and YouTube settings") { state.open(SETTINGS_URL) }
        }
    }
}

/** Every video this user reported, each with a way back. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReportedVideosMenu(state: MediaWebState) {
    fun close() {
        state.reportedOpen = false
        state.openMenu()
    }
    ModalBottomSheet(
        onDismissRequest = { close() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = SafinaSurface
    ) {
        Text(
            "Videos you reported",
            fontSize = 20.sp, color = SafinaInk, fontFamily = FontFamily.Serif,
            modifier = Modifier.padding(horizontal = 20.dp)
        )
        Text(
            if (state.reportedVideos.isEmpty()) "You haven't reported any videos."
            else "These are hidden from you. Reported one by mistake? Show it again.",
            fontSize = 13.sp, lineHeight = 18.sp, color = SafinaMuted,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp)
        )
        LazyColumn(
            Modifier.fillMaxWidth().weight(1f, fill = false),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(state.reportedVideos, key = { it.first }) { (id, title) ->
                Row(
                    Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .glassCard(RoundedCornerShape(16.dp))
                        .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        title.ifBlank { "Untitled video" },
                        fontSize = 14.5.sp, lineHeight = 20.sp, color = SafinaInk,
                        maxLines = 2, overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    TextButton(onClick = { state.showAgain(id) }) {
                        Text("Show again", fontSize = 14.sp, color = SafinaAccent, fontWeight = FontWeight.Medium)
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuHeading(text: String) {
    Text(
        text,
        fontSize = 13.sp,
        color = SafinaMuted,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 2.dp)
    )
}

@Composable
private fun MenuLink(label: String, onClick: () -> Unit) {
    Text(
        label,
        fontSize = 17.sp,
        color = SafinaInk,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 16.dp)
    )
}
