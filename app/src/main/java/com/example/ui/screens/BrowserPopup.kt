package com.example.ui.screens

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.example.data.PageDownloads
import com.example.ui.components.InAppPicker

/**
 * Windows a page opens with window.open(). A sign-in window has to stay connected to the page
 * that opened it (window.opener, postMessage, window.close), so it is shown on top of that page
 * instead of being reopened as an unrelated tab. Ordinary links still become normal tabs.
 */
internal class BrowserPopup(val openerTabId: String, val webView: WebView) {
    var url by mutableStateOf("")
    var progress by mutableIntStateOf(0)
    var kept = false
    var closed = false
}

internal object BrowserPopups {
    /** The window on screen for each tab. */
    val shown = mutableStateMapOf<String, BrowserPopup>()
    private val all = mutableListOf<BrowserPopup>()

    private val SIGN_IN_HOSTS = setOf(
        "accounts.google.com", "accounts.youtube.com", "appleid.apple.com",
        "login.microsoftonline.com", "login.live.com"
    )
    private val SIGN_IN_PATH = Regex("(oauth|signin|sign-in|sign_in|login|logon|/sso|authorize|/auth/|/auth$)")

    private fun looksLikeSignIn(url: String): Boolean {
        val uri = try { Uri.parse(url) } catch (_: Exception) { return false }
        if (uri.host?.lowercase() in SIGN_IN_HOSTS) return true
        if (SIGN_IN_PATH.containsMatchIn(uri.path?.lowercase().orEmpty())) return true
        val query = uri.encodedQuery.orEmpty()
        return query.contains("redirect_uri=") && query.contains("client_id=")
    }

    fun open(
        context: Context,
        openerTabId: String,
        opener: WebView,
        isDialog: Boolean,
        desktop: Boolean,
        message: Message,
        openTab: (String) -> Unit
    ): Boolean {
        val transport = message.obj as? WebView.WebViewTransport ?: return false
        val view = WebView(context)
        view.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        view.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            loadWithOverviewMode = true
            useWideViewPort = true
            setSupportZoom(true)
            builtInZoomControls = true
            displayZoomControls = false
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            // Google refuses to sign in a browser that does not look like the page's own
            userAgentString = opener.settings.userAgentString
        }
        applyBrowserIdentity(view.settings, context, desktop)
        CookieManager.getInstance().setAcceptThirdPartyCookies(view, true)

        val popup = BrowserPopup(openerTabId, view)
        all.add(popup)

        fun keep() {
            if (popup.kept || popup.closed) return
            popup.kept = true
            shown[openerTabId]?.let { close(it) }
            shown[openerTabId] = popup
        }

        fun decide(v: WebView, url: String) {
            if (popup.kept || popup.closed || url.isBlank() || url == "about:blank") return
            if (looksLikeSignIn(url)) {
                keep()
                return
            }
            // A plain link has no opener; a window a script is waiting on does
            v.evaluateJavascript("window.opener!=null") { result ->
                if (popup.kept || popup.closed) return@evaluateJavascript
                if (result == "true") {
                    keep()
                } else {
                    openTab(url)
                    close(popup)
                }
            }
        }

        view.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            PageDownloads.handle(context, null, url, userAgent, contentDisposition, mimeType)
            close(popup)
        }
        view.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                return scheme != "http" && scheme != "https" && scheme != "about" && scheme != "blob" && scheme != "data"
            }

            override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                if (url == null || url == "about:blank") return
                popup.url = url
                if (isDialog || looksLikeSignIn(url)) keep()
            }

            override fun onPageCommitVisible(v: WebView?, url: String?) {
                if (v != null && url != null) decide(v, url)
            }

            override fun onPageFinished(v: WebView?, url: String?) {
                try {
                    CookieManager.getInstance().flush()
                } catch (_: Exception) {
                }
                if (v != null && url != null) decide(v, url)
            }

            override fun onReceivedError(v: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                if (!popup.kept && request?.isForMainFrame == true) {
                    openTab(request.url.toString())
                    close(popup)
                }
            }

            override fun onRenderProcessGone(v: WebView?, detail: android.webkit.RenderProcessGoneDetail?): Boolean {
                v?.post { close(popup) }
                return true
            }
        }
        view.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView?, newProgress: Int) {
                popup.progress = newProgress
            }

            override fun onCloseWindow(window: WebView?) {
                close(popup)
            }

            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean = InAppPicker.fromChooser(fileChooserParams, filePathCallback)
        }

        // A window that never goes anywhere is cleaned up
        Handler(Looper.getMainLooper()).postDelayed({
            if (!popup.kept && popup.url.isBlank()) close(popup)
        }, 20_000L)

        transport.webView = view
        message.sendToTarget()
        return true
    }

    fun close(popup: BrowserPopup) {
        if (popup.closed) return
        popup.closed = true
        all.remove(popup)
        if (shown[popup.openerTabId] === popup) shown.remove(popup.openerTabId)
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
        val view = popup.webView
        // Posted: this can be called from one of the view's own callbacks
        Handler(Looper.getMainLooper()).post {
            try {
                (view.parent as? ViewGroup)?.removeView(view)
                view.stopLoading()
                view.destroy()
            } catch (_: Exception) {
            }
        }
    }

    fun closeFor(tabId: String) {
        all.filter { it.openerTabId == tabId }.forEach { close(it) }
    }
}

@Composable
internal fun BrowserPopupWindow(popup: BrowserPopup, onOpenAsTab: (String) -> Unit, onGone: () -> Unit) {
    val latestGone by rememberUpdatedState(onGone)
    DisposableEffect(popup) { onDispose { latestGone() } }
    BackHandler {
        if (popup.webView.canGoBack()) popup.webView.goBack() else BrowserPopups.close(popup)
    }
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(colors.surfaceContainerLowest)
            // Taps must not reach the page underneath
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().background(colors.surfaceContainer).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { BrowserPopups.close(popup) }) {
                Icon(Icons.Filled.Close, "Close window", tint = colors.onSurface)
            }
            Icon(Icons.Filled.Lock, null, tint = colors.onSurfaceVariant)
            Text(
                text = Uri.parse(popup.url).host ?: "Loading…",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
            TextButton(onClick = {
                val url = popup.url
                BrowserPopups.close(popup)
                if (url.isNotBlank()) onOpenAsTab(url)
            }) { Text("Open in tab") }
        }
        if (popup.progress in 1..99) {
            LinearProgressIndicator(progress = { popup.progress / 100f }, modifier = Modifier.fillMaxWidth().height(2.dp))
        }
        key(popup) {
            AndroidView(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                factory = {
                    (popup.webView.parent as? ViewGroup)?.removeView(popup.webView)
                    popup.webView
                }
            )
        }
    }
}
