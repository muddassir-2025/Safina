package com.muddassir.safina

import android.annotation.SuppressLint
import android.app.Dialog
import android.graphics.Color
import android.content.Context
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
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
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

private const val SUBSCRIPTIONS_URL = "https://m.youtube.com/feed/subscriptions"

/**
 * Returns the safe destination URL for a navigation request, or null to block it.
 *
 * Allowed:
 *  - Subscriptions feed, channel and account/profile pages on YouTube
 *  - Individual videos (`/watch`) and single Shorts (rewritten to `/watch?v=…`
 *    so the vertical Shorts feed can never be swiped into)
 *  - Google sign-in / account hosts needed to sign in and switch accounts
 *
 * Everything else (YouTube Home, Search, Explore, Trending and external sites)
 * is blocked.
 *
 * An allowed URL is returned unchanged, host included. YouTube moves phones
 * between www. and m.; rewriting the host back made the two redirect each other
 * forever and left the tab black.
 */
internal fun safeMediaUrl(raw: String?): String? {
    val uri = runCatching { java.net.URI(raw.orEmpty().substringBefore('#').replace("|", "%7C")) }
        .getOrNull() ?: return null
    if (uri.scheme != "https" && uri.scheme != "http") return null
    val host = uri.host?.lowercase() ?: return null

    if (host == "youtube.com" || host == "www.youtube.com" || host == "m.youtube.com") {
        val path = uri.path?.ifEmpty { "/" } ?: "/"
        if (path.startsWith("/shorts/")) {
            val id = path.removePrefix("/shorts/").substringBefore('/')
            return if (id.isBlank()) null else "https://$host/watch?v=$id"
        }
        val allowed = when {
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
    "/feed/subscriptions", "/feed/channels", "/feed/you",
    "/profile", "/account", "/accounts", "/settings",
    "/signout", "/logout", "/o/oauth2"
)
private val MEDIA_PREFIXES = listOf("/@", "/channel/", "/c/", "/user/", "/post/", "/signin", "/ServiceLogin")
private val MEDIA_ACCOUNT_HOSTS = setOf(
    "accounts.google.com", "accounts.youtube.com", "myaccount.google.com",
    "consent.youtube.com", "consent.google.com", "policies.google.com"
)

private fun isAllowedShortsSource(raw: String): Boolean {
    val path = runCatching { Uri.parse(raw).path.orEmpty() }.getOrDefault("")
    return path == "/feed/subscriptions" || path == "/feed/channels" ||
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

private val CLEANUP_JS = """
(function() {
  if (window.__safinaMediaClean) return;
  window.__safinaMediaClean = true;
  var style = document.createElement('style');
  style.id = 'safina-media-style';
  style.textContent = [
    '/* Hide recommendation shelves, related videos, comments and end screens */',
    'ytm-watch-next-secondary-results-renderer,',
    'ytd-watch-next-secondary-results-renderer,',
    'ytd-watch-flexy #secondary,',
    'ytm-item-section-renderer[section-identifier="related"],',
    'ytm-item-section-renderer[section-identifier="watch-next-secondary-results"],',
    'ytm-reel-shelf-renderer, ytm-shorts-lockup-view-model, ytm-shorts-shelf-renderer,',
    'ytm-single-column-watch-next-results-renderer ytm-item-section-renderer:has(ytm-video-with-context-renderer, ytm-compact-video-renderer, yt-lockup-view-model),',
    'ytm-watch yt-video-metadata-carousel-view-model,',
    'ytm-comments-entry-point-header-renderer, ytm-comment-section-renderer,',
    'ytm-comment-thread-renderer, ytm-engagement-panel-section-list-renderer,',
    'ytm-promoted-video-renderer, ytm-companion-slot-renderer, #player-ads,',
    'ytm-statement-banner-renderer, ytm-chip-cloud-renderer, ytm-explore-shelf-renderer,',
    '.ytp-ce-element, .ytp-endscreen-content, .ytp-pause-overlay { display: none !important; }',
    '/* Only Subscriptions + account: hide YouTube bottom nav and search entry points */',
    'ytm-pivot-bar-renderer, ytm-pivot-bar-item-renderer,',
    'ytd-guide-entry-renderer a[href="/"], ytd-guide-entry-renderer a[href^="/feed/home"],',
    'ytd-guide-entry-renderer a[href^="/feed/explore"], ytd-guide-entry-renderer a[href^="/shorts"],',
    'ytd-guide-entry-renderer a[href^="/results"], ytd-mini-guide-entry-renderer a[href="/"],',
    'ytd-mini-guide-entry-renderer a[href^="/shorts"], ytd-mini-guide-entry-renderer a[href^="/results"],',
    'ytd-searchbox, ytd-topbar-logo,',
    'ytm-search-button-renderer, ytm-searchbox, ytm-search-history,',
    'button[aria-label*="Search" i], a[aria-label*="Search" i],',
    'a[href^="/results"], ytm-mobile-topbar-renderer a[href="/"],',
    'ytm-mobile-topbar-renderer button[aria-label*="Search" i] { display: none !important; }',
    'ytm-watch ytm-single-column-watch-next-results-renderer { min-height: 55vh !important; }',
    'ytm-watch #player-container, ytm-watch ytm-player { background: #000 !important; }'
  ].join('\n');
  (document.head || document.documentElement).appendChild(style);
  function clean() {
    try {
      document.querySelectorAll(
        'ytm-watch-next-secondary-results-renderer, ytd-watch-next-secondary-results-renderer, ytm-reel-shelf-renderer, ytm-comments-entry-point-header-renderer, ytm-comment-section-renderer, ytm-pivot-bar-renderer, ytm-search-button-renderer, a[href^="/results"]'
      ).forEach(function(el) { el.style.display = 'none'; });
    } catch (e) {}
  }
  clean();
  setInterval(clean, 1000);
  // Rewrite Shorts taps to normal watch pages so a single Short plays without the vertical feed.
  document.addEventListener('click', function(e) {
    try {
      // The YouTube logo leads to Subscriptions, since Home is blocked.
      if (e.target && e.target.closest && e.target.closest('ytm-home-logo, #home-icon, .mobile-topbar-logo')) {
        e.preventDefault(); e.stopImmediatePropagation();
        if (location.pathname === '/feed/subscriptions') window.scrollTo(0, 0);
        else location.href = location.origin + '/feed/subscriptions';
        return;
      }
      var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
      if (!a) return;
      var u = new URL(a.href, location.href);
        if (u.hostname.replace(/^www\./, '').replace(/^m\./, '') === 'youtube.com') {
        if (u.pathname.indexOf('/shorts/') === 0) {
          var id = u.pathname.split('/')[2];
          var source = location.pathname;
          var allowedSource = source === '/feed/subscriptions' || source === '/feed/channels' ||
            source.indexOf('/@') === 0 || source.indexOf('/channel/') === 0 ||
            source.indexOf('/c/') === 0 || source.indexOf('/user/') === 0;
          if (id && allowedSource) { e.preventDefault(); e.stopPropagation(); location.href = location.origin + '/watch?v=' + id; }
          else if (id) { e.preventDefault(); e.stopPropagation(); }
        } else if (['/results', '/feed/home', '/feed/explore', '/feed/trending', '/'].indexOf(u.pathname) >= 0) {
          e.preventDefault(); e.stopPropagation();
        }
      }
    } catch (err) {}
  }, true);
})();
""".trimIndent()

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

    /** True until the first page of a load has something to show. */
    var loading by mutableStateOf(true)
        private set

    /** Message for a page that could not load; null while the page is usable. */
    var error by mutableStateOf<String?>(null)
        private set

    /** YouTube answers a signed-out Subscriptions request with an empty page, so the app asks instead. */
    var needsSignIn by mutableStateOf(false)
        private set

    private fun updateSignIn(url: String?) {
        needsSignIn = isSubscriptions(url) && !signedInToYouTube()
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
        view.setBackgroundColor(if (dark) 0xFF0F0F0F.toInt() else Color.WHITE)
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
            }

            override fun onHideCustomView() {
                exitCustomView(notify = true)
            }
        }
        view.webViewClient = object : WebViewClient() {
            private fun enforce(view: WebView, url: String?) {
                val raw = url ?: return
                if (raw.startsWith("about:blank")) return
                val safe = safeMediaUrl(raw)
                if (safe == null) {
                    if (view.canGoBack()) view.goBack() else view.loadUrl(SUBSCRIPTIONS_URL)
                } else if (safe != raw) {
                    view.loadUrl(safe)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val raw = request.url.toString()
                if (raw.contains("/shorts/") && !isAllowedShortsSource(currentUrl)) return true
                val safe = safeMediaUrl(raw)
                if (safe == null) return true
                if (safe != raw) {
                    view.loadUrl(safe)
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                val raw = url ?: SUBSCRIPTIONS_URL
                val safe = safeMediaUrl(raw)
                if (raw.startsWith("about:blank")) return
                if (safe == null) {
                    enforce(view, raw)
                    return
                }
                currentUrl = safe
                error = null
                loading = true
                needsSignIn = false
                if (safe != raw) {
                    view.loadUrl(safe)
                }
            }

            override fun onPageCommitVisible(view: WebView, url: String?) {
                super.onPageCommitVisible(view, url)
                loading = false
                view.evaluateJavascript(CLEANUP_JS, null)
            }

            override fun onReceivedError(
                view: WebView,
                request: WebResourceRequest,
                failure: WebResourceError
            ) {
                if (!request.isForMainFrame) return
                loading = false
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
                enforce(view, url)
                loading = false
                updateSignIn(url)
                view.evaluateJavascript(CLEANUP_JS, null)
                CookieManager.getInstance().flush()
            }

            override fun doUpdateVisitedHistory(view: WebView, url: String?, isReload: Boolean) {
                super.doUpdateVisitedHistory(view, url, isReload)
                val raw = url ?: return
                // Single-page history changes do not always hit shouldOverrideUrlLoading.
                val safe = safeMediaUrl(raw)
                if (safe == null) {
                    enforce(view, raw)
                    return
                }
                currentUrl = safe
                if (!loading) updateSignIn(raw)
                if (safe != raw) view.loadUrl(safe)
            }
        }
        loading = true
        view.loadUrl(currentUrl)
        webView = view
        return view
    }

    /** Called when the Media destination is selected again. */
    fun onMediaShown() {
        if (error != null) retry()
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
        webView?.let {
            it.onPause()
            it.pauseTimers()
        }
    }

    private fun exitCustomView(notify: Boolean) {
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
    }
}

@Composable
fun MediaScreen(webState: MediaWebState, dark: Boolean, onExit: () -> Unit) {
    LaunchedEffect(dark) { webState.setDark(dark) }
    BackHandler(enabled = true) { if (!webState.handleBack()) onExit() }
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
            // A web page can't pad its own list, so it ends above the floating bar.
            .padding(bottom = LocalBottomBarSpace.current)
    ) {
        if (webViewReady) {
            key(webState.generation) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { webState.obtain() }
                )
            }
        }
        if (error != null || webState.loading || webState.needsSignIn) {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(LocalSafinaPalette.current.backdropBottom)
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
                        "Sign in to YouTube to watch only the channels you follow, without Home, Shorts or Search.",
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
                    Text("Loading Media…", fontSize = 13.sp, color = SafinaMuted)
                } else {
                    Text(error, fontSize = 15.sp, color = SafinaInk, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(10.dp))
                    TextButton(onClick = { webState.retry() }) {
                        Text("Try again", fontSize = 14.sp, color = SafinaAccent)
                    }
                }
            }
        }
    }
}
