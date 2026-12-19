package com.muddassir.safina

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView

private const val SUBSCRIPTIONS_URL = "https://m.youtube.com/feed/subscriptions"
private const val YOUTUBE_HOST = "m.youtube.com"

/**
 * Returns the safe destination URL for a navigation request, or null to block it.
 *
 * Allowed:
 *  - Subscriptions feed and account/profile pages on YouTube mobile
 *  - Individual videos (`/watch`) and single Shorts (rewritten to `/watch?v=…`
 *    so the vertical Shorts feed can never be swiped into)
 *  - Google sign-in / account hosts needed to sign in and switch accounts
 *
 * Everything else (YouTube Home, Search, Explore, Trending, channels, playlists,
 * external sites) is blocked.
 */
internal fun safeMediaUrl(raw: String?): String? {
    val uri = runCatching { Uri.parse(raw) }.getOrNull() ?: return null
    if (uri.scheme != "https" && uri.scheme != "http") return null
    val host = uri.host?.lowercase() ?: return null
    val normalizedHost = host.removePrefix("www.").removePrefix("m.")

    if (normalizedHost == "youtube.com") {
        val path = uri.path ?: "/"
        return when {
            path == "/feed/subscriptions" ->
                "https://$YOUTUBE_HOST/feed/subscriptions" + (uri.query?.let { "?$it" } ?: "")
            path == "/watch" -> {
                val v = uri.getQueryParameter("v")
                if (v.isNullOrBlank()) null else "https://$YOUTUBE_HOST/watch?v=$v"
            }
            path.startsWith("/shorts/") -> {
                val id = path.removePrefix("/shorts/").substringBefore('/').substringBefore('?')
                if (id.isBlank()) null else "https://$YOUTUBE_HOST/watch?v=$id"
            }
            // Account/profile pages, sign-in and sign-out.
            path.startsWith("/post/") ||
                path == "/feed/you" || path.startsWith("/feed/you/") ||
                path == "/profile" || path.startsWith("/profile/") ||
                path == "/account" || path.startsWith("/account/") ||
                path == "/accounts" || path.startsWith("/accounts/") ||
                path == "/settings" || path.startsWith("/settings/") ||
                path.startsWith("/signin") ||
                path == "/signout" || path == "/logout" ||
                path == "/ServiceLogin" || path.startsWith("/ServiceLogin") ||
                path == "/o/oauth2" || path.startsWith("/o/oauth2") ->
                "https://$YOUTUBE_HOST$path" + (uri.query?.let { "?$it" } ?: "")
            else -> null
        }
    }
    if (host == "accounts.google.com" || host == "accounts.youtube.com" ||
        host == "myaccount.google.com" || host == "consent.youtube.com" ||
        host == "consent.google.com" || host == "policies.google.com"
    ) {
        return raw
    }
    return null
}

private val CLEANUP_JS = """
(function() {
  if (window.__safinaMediaClean) return;
  window.__safinaMediaClean = true;
  var style = document.createElement('style');
  style.id = 'safina-media-style';
  style.textContent = [
    'html, body, ytm-app, #app, ytm-watch { background: #0b0b0b !important; }',
    '/* Hide recommendation shelves, related videos, comments and end screens */',
    'ytm-watch-next-secondary-results-renderer,',
    'ytd-watch-next-secondary-results-renderer,',
    'ytm-item-section-renderer[section-identifier="related"],',
    'ytm-item-section-renderer[section-identifier="watch-next-secondary-results"],',
    'ytm-reel-shelf-renderer, ytm-shorts-lockup-view-model, ytm-shorts-shelf-renderer,',
    'ytm-comments-entry-point-header-renderer, ytm-comment-section-renderer,',
    'ytm-comment-thread-renderer, ytm-engagement-panel-section-list-renderer,',
    'ytm-promoted-video-renderer, ytm-companion-slot-renderer, #player-ads,',
    'ytm-statement-banner-renderer, ytm-chip-cloud-renderer, ytm-explore-shelf-renderer,',
    '.ytp-ce-element, .ytp-endscreen-content, .ytp-pause-overlay { display: none !important; }',
    '/* Only Subscriptions + account: hide YouTube bottom nav and search entry points */',
    'ytm-pivot-bar-renderer, ytm-pivot-bar-item-renderer,',
    'ytm-search-button-renderer, ytm-searchbox, ytm-search-history,',
    'button[aria-label*="Search" i], a[aria-label*="Search" i],',
    'a[href^="/results"], ytm-mobile-topbar-renderer a[href="/"],',
    'ytm-mobile-topbar-renderer button[aria-label*="Search" i] { display: none !important; }',
    'ytm-watch ytm-single-column-watch-next-results-renderer { min-height: 55vh !important; background: #0b0b0b !important; }',
    'ytm-watch #player-container, ytm-watch ytm-player { background: #000 !important; }'
  ].join('\n');
  (document.head || document.documentElement).appendChild(style);
  function clean() {
    try {
      document.querySelectorAll(
        'ytm-watch-next-secondary-results-renderer, ytd-watch-next-secondary-results-renderer, ytm-reel-shelf-renderer, ytm-comments-entry-point-header-renderer, ytm-comment-section-renderer, ytm-pivot-bar-renderer, ytm-search-button-renderer, a[href^="/results"]'
      ).forEach(function(el) { el.style.display = 'none'; });
      document.body && (document.body.style.background = '#0b0b0b');
    } catch (e) {}
  }
  clean();
  setInterval(clean, 1000);
  // Rewrite Shorts taps to normal watch pages so a single Short plays without the vertical feed.
  document.addEventListener('click', function(e) {
    try {
      var a = e.target && e.target.closest ? e.target.closest('a[href]') : null;
      if (!a) return;
      var u = new URL(a.href, location.href);
      if (u.hostname.replace(/^www\./, '').replace(/^m\./, '') === 'youtube.com') {
        if (u.pathname.indexOf('/shorts/') === 0) {
          var id = u.pathname.split('/')[2];
          if (id) { e.preventDefault(); e.stopPropagation(); location.href = 'https://m.youtube.com/watch?v=' + id; }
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
    var currentUrl: String = SUBSCRIPTIONS_URL
        private set
    var canGoBack: Boolean = false
        private set

    @SuppressLint("SetJavaScriptEnabled")
    fun obtain(): WebView {
        webView?.let { existing ->
            (existing.parent as? ViewGroup)?.removeView(existing)
            return existing
        }
        val view = WebView(context)
        WebView.setWebContentsDebuggingEnabled(BuildConfig.DEBUG)
        CookieManager.getInstance().apply {
            setAcceptCookie(true)
            setAcceptThirdPartyCookies(view, true)
        }
        view.setBackgroundColor(android.graphics.Color.BLACK)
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
            // Present as mobile Chrome rather than an embedded WebView marker.
            userAgentString = userAgentString.replace("; wv", "")
        }
        view.webViewClient = object : WebViewClient() {
            private fun enforce(view: WebView, url: String?) {
                val raw = url ?: return
                if (raw.startsWith("about:blank")) return
                val safe = safeMediaUrl(raw)
                if (safe == null) {
                    if (view.canGoBack()) view.goBack() else view.loadUrl(SUBSCRIPTIONS_URL)
                } else if (safe != raw && !raw.contains("/shorts/")) {
                    view.loadUrl(safe)
                }
            }

            override fun shouldOverrideUrlLoading(
                view: WebView,
                request: WebResourceRequest
            ): Boolean {
                val raw = request.url.toString()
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
                canGoBack = view.canGoBack()
                if (safe != raw && !raw.contains("/shorts/")) {
                    view.loadUrl(safe)
                }
            }

            override fun onPageFinished(view: WebView, url: String?) {
                super.onPageFinished(view, url)
                enforce(view, url)
                canGoBack = view.canGoBack()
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
                canGoBack = view.canGoBack()
                if (safe != raw && !raw.contains("/shorts/")) view.loadUrl(safe)
            }
        }
        view.loadUrl(SUBSCRIPTIONS_URL)
        webView = view
        currentUrl = SUBSCRIPTIONS_URL
        canGoBack = false
        return view
    }

    /** Called when the Media destination is selected again. */
    fun onMediaShown() {
        val view = webView ?: return
        // Keep an allowed video that the user is watching; otherwise start at Subscriptions.
        if (!currentUrl.contains("/watch")) view.loadUrl(SUBSCRIPTIONS_URL)
    }

    fun handleBack() {
        val view = webView ?: return
        if (view.canGoBack()) view.goBack() else view.loadUrl(SUBSCRIPTIONS_URL)
    }

    fun flush() {
        runCatching { CookieManager.getInstance().flush() }
    }

    fun destroy() {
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
fun MediaScreen(webState: MediaWebState) {
    BackHandler(enabled = true) { webState.handleBack() }
    Box(
        Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { webState.obtain() }
        )
    }
}
