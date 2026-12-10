package com.example.ui.screens

import androidx.compose.foundation.combinedClickable
import com.example.data.BrowserShortcut
import com.example.data.BrowserShortcuts
import com.example.data.GoogleAccount
import com.example.data.PageDownloads
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.PermissionRequest
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DesktopWindows
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.example.data.DownloadTracker
import com.example.data.TransferItem
import com.example.data.TransferState
import com.example.data.models.BrowserHistoryItem
import com.example.data.models.WebTab
import com.example.ui.components.GlobalSwipeDownTracker
import com.example.ui.components.InAppPicker

/**
 * Global pool for Browser WebViews so every open tab keeps its page, scroll position and session
 * while you switch tabs or leave the browser.
 */
object BrowserWebViewPool {
    private val pool = mutableMapOf<String, WebView>()
    private val ready = mutableSetOf<String>()
    private val desktop = mutableMapOf<String, Boolean>()
    private val withContent = mutableSetOf<String>()

    fun getOrCreate(tabId: String, context: Context): WebView {
        return pool.getOrPut(tabId) {
            WebView(context.applicationContext).apply {
                layoutParams = ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        }
    }

    internal fun hasContent(tabId: String) = tabId in withContent
    internal fun markContent(tabId: String) { withContent.add(tabId) }
    internal fun isReady(tabId: String) = tabId in ready
    internal fun markReady(tabId: String) { ready.add(tabId) }
    internal fun appliedDesktop(tabId: String): Boolean? = desktop[tabId]
    internal fun setAppliedDesktop(tabId: String, value: Boolean) { desktop[tabId] = value }

    fun remove(tabId: String) {
        ready.remove(tabId)
        desktop.remove(tabId)
        withContent.remove(tabId)
        pool.remove(tabId)?.let { wv ->
            try {
                (wv.parent as? ViewGroup)?.removeView(wv)
                wv.stopLoading()
                wv.loadUrl("about:blank")
                wv.clearHistory()
                wv.removeAllViews()
                wv.destroy()
            } catch (_: Exception) {
            }
        }
    }

    fun clear() {
        pool.keys.toList().forEach { remove(it) }
    }
}

internal const val NEW_TAB_URL = "xeno://newtab"

private fun isNewTabUrl(url: String): Boolean = url.isBlank() || url == "about:blank" || url == NEW_TAB_URL

/** Turns whatever was typed into a URL: real URLs are kept, everything else becomes a search. */
internal fun normalizeBrowserInput(raw: String): String {
    val text = raw.trim()
    if (text.isEmpty()) return NEW_TAB_URL
    if (text.startsWith("http://") || text.startsWith("https://") || text.startsWith("file://")) return text
    val looksLikeHost = !text.contains(' ') && (text.contains('.') || text.startsWith("localhost"))
    return if (looksLikeHost) "https://$text" else "https://www.google.com/search?q=${Uri.encode(text)}"
}

private fun hostLabel(url: String): String {
    if (isNewTabUrl(url)) return "Search or type a URL"
    return try {
        Uri.parse(url).host?.removePrefix("www.")?.ifBlank { null } ?: url
    } catch (_: Exception) {
        url
    }
}

private val BarColor = Color(0xFF1B1B1B)
private val PillColor = Color(0xFF2C2C2E)
private val PageColor = Color(0xFF131313)

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
fun BrowserScreen(
    tabs: List<WebTab>,
    activeTabId: String,
    history: List<BrowserHistoryItem>,
    showTabSwitcher: Boolean,
    showHistoryDialog: Boolean,
    onOpenNewTab: (String) -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onUpdateTabUrl: (String, String) -> Unit,
    onUpdateTabLoading: (Boolean, Int) -> Unit,
    onUpdateTabNavState: (Boolean, Boolean) -> Unit,
    onToggleTabDesktopMode: () -> Unit,
    onSetShowTabSwitcher: (Boolean) -> Unit,
    onSetShowHistoryDialog: (Boolean) -> Unit,
    onClearHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenFiles: () -> Unit,
    /** Opens the file manager in this folder (null = the Downloads folder). */
    onOpenDownloadedFile: (String?) -> Unit = {},
    isBrowserFullscreenVideo: Boolean = false,
    onSetBrowserFullscreenVideo: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val activeTab = tabs.firstOrNull { it.id == activeTabId } ?: tabs.firstOrNull()

    if (activeTab == null) {
        LaunchedEffect(Unit) { onOpenNewTab(NEW_TAB_URL) }
        Box(modifier = modifier.fillMaxSize().background(PageColor))
        return
    }

    val tabId = activeTab.id
    val currentTabId by rememberUpdatedState(tabId)
    val latestOnUrl by rememberUpdatedState(onUpdateTabUrl)
    val latestOnLoading by rememberUpdatedState(onUpdateTabLoading)
    val latestOnNav by rememberUpdatedState(onUpdateTabNavState)
    val latestOpenTab by rememberUpdatedState(onOpenNewTab)
    val latestCloseTab by rememberUpdatedState(onCloseTab)
    val tabCount by rememberUpdatedState(tabs.size)

    var webView by remember(tabId) { mutableStateOf<WebView?>(null) }
    var progress by remember(tabId) { mutableIntStateOf(0) }
    var liveUrl by remember(tabId) { mutableStateOf(activeTab.url) }
    var loadError by remember(tabId) { mutableStateOf<String?>(null) }
    var barVisible by remember { mutableStateOf(true) }
    // First content on screen? Until then a calm placeholder shows instead of a blank white page
    var contentVisible by remember(tabId) { mutableStateOf(BrowserWebViewPool.hasContent(tabId)) }
    LaunchedEffect(tabId) { barVisible = true }
    var editing by remember { mutableStateOf(false) }
    var menuOpen by remember { mutableStateOf(false) }
    var customView by remember { mutableStateOf<View?>(null) }
    var customViewCallback by remember { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var pendingPermission by remember { mutableStateOf<PermissionRequest?>(null) }
    var scrollAccum by remember { mutableIntStateOf(0) }

    // Google account: signing in happens on Google's own page; the cookies make the whole browser signed in
    var googleSignedIn by remember { mutableStateOf(GoogleAccount.isSignedIn()) }
    var googleName by remember { mutableStateOf(GoogleAccount.savedName(context)) }
    var googleEmail by remember { mutableStateOf(GoogleAccount.savedEmail(context)) }
    var showProfile by remember { mutableStateOf(false) }
    var shortcuts by remember { mutableStateOf(BrowserShortcuts.load(context)) }
    LaunchedEffect(activeTab.url) { googleSignedIn = GoogleAccount.isSignedIn() }

    val transfers by DownloadTracker.items.collectAsState()
    val activeTransfers = transfers.filter {
        it.state == TransferState.RUNNING || it.state == TransferState.QUEUED || it.state == TransferState.PAUSED
    }

    LaunchedEffect(Unit) { DownloadTracker.refresh(context) }

    // "Download complete" banner: only for downloads that finish while you are here
    val initialDone = remember { DownloadTracker.items.value.filter { it.state == TransferState.DONE }.map { it.id }.toSet() }
    var seenRunning by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var notifiedIds by remember { mutableStateOf(initialDone) }
    var finishedBanner by remember { mutableStateOf<TransferItem?>(null) }
    LaunchedEffect(transfers) {
        seenRunning = seenRunning + transfers
            .filter { it.state == TransferState.RUNNING || it.state == TransferState.QUEUED || it.state == TransferState.PAUSED }
            .map { it.id }
        val fresh = transfers.firstOrNull {
            it.state == TransferState.DONE && it.id !in notifiedIds && (it.id in seenRunning || (it.id < 0 && it.id !in initialDone))
        }
        if (fresh != null) {
            notifiedIds = notifiedIds + fresh.id
            finishedBanner = fresh
        }
    }
    LaunchedEffect(finishedBanner) {
        if (finishedBanner != null) {
            kotlinx.coroutines.delay(7000)
            finishedBanner = null
        }
    }

    fun osGranted(permission: String) =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun grantNow(request: PermissionRequest) {
        val allowed = request.resources.filter { res ->
            when (res) {
                PermissionRequest.RESOURCE_AUDIO_CAPTURE -> osGranted(Manifest.permission.RECORD_AUDIO)
                PermissionRequest.RESOURCE_VIDEO_CAPTURE -> osGranted(Manifest.permission.CAMERA)
                else -> false
            }
        }
        try {
            if (allowed.isEmpty()) request.deny() else request.grant(allowed.toTypedArray())
        } catch (_: Exception) {
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        pendingPermission?.let { grantNow(it) }
        pendingPermission = null
    }

    fun setImmersive(on: Boolean) {
        val window = (context as? Activity)?.window ?: return
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        if (on) {
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            controller.hide(WindowInsetsCompat.Type.systemBars())
        } else {
            controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    fun leaveFullscreen() {
        try {
            customViewCallback?.onCustomViewHidden()
        } catch (_: Exception) {
        }
        customView = null
        customViewCallback = null
        onSetBrowserFullscreenVideo(false)
        setImmersive(false)
    }

    DisposableEffect(Unit) {
        onDispose {
            if (customView != null) leaveFullscreen()
            // Parked tabs must not keep playing audio in the background
            webView?.let { wv ->
                try {
                    (wv.parent as? ViewGroup)?.removeView(wv)
                } catch (_: Exception) {
                }
            }
        }
    }

    BackHandler(
        enabled = customView != null || showTabSwitcher || showHistoryDialog || editing || menuOpen ||
            (webView?.canGoBack() == true && !isNewTabUrl(activeTab.url))
    ) {
        when {
            customView != null -> leaveFullscreen()
            menuOpen -> menuOpen = false
            showTabSwitcher -> onSetShowTabSwitcher(false)
            showHistoryDialog -> onSetShowHistoryDialog(false)
            editing -> editing = false
            else -> webView?.goBack()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(PageColor)
            .imePadding()
            .testTag("browser_screen")
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            AnimatedVisibility(
                visible = barVisible || editing || isNewTabUrl(activeTab.url) || progress < 100 || loadError != null,
                enter = expandVertically(),
                exit = shrinkVertically()
            ) {
                Column {
                    BrowserBar(
                        url = liveUrl,
                        tabCount = tabs.size,
                        editing = editing,
                        isDesktop = activeTab.isDesktopMode,
                        downloadsActive = activeTransfers.size,
                        canGoForward = webView?.canGoForward() == true,
                        menuOpen = menuOpen,
                        onStartEdit = { editing = true },
                        onStopEdit = { editing = false },
                        onSubmit = { typed ->
                            editing = false
                            val target = normalizeBrowserInput(typed)
                            liveUrl = target
                            if (isNewTabUrl(target)) {
                                latestOnUrl(NEW_TAB_URL, "New tab")
                            } else if (isNewTabUrl(activeTab.url)) {
                                // The tab was showing the start page: switch it to the real page
                                latestOnUrl(target, hostLabel(target))
                            } else {
                                webView?.loadUrl(target)
                            }
                        },
                        onOpenTabs = { onSetShowTabSwitcher(true) },
                        onMenuToggle = { menuOpen = it },
                        onNewTab = { onOpenNewTab(NEW_TAB_URL) },
                        onForward = { webView?.goForward() },
                        onReload = {
                            if (progress in 1..99) webView?.stopLoading() else webView?.reload()
                        },
                        onDownloads = onOpenDownloads,
                        onFiles = onOpenFiles,
                        onHistory = { onSetShowHistoryDialog(true) },
                        onToggleDesktop = onToggleTabDesktopMode,
                        homeMode = isNewTabUrl(activeTab.url),
                        canAddShortcut = !isNewTabUrl(activeTab.url) && liveUrl.startsWith("http"),
                        shortcutSaved = BrowserShortcuts.isSaved(shortcuts, liveUrl),
                        onAddShortcut = {
                            if (BrowserShortcuts.isSaved(shortcuts, liveUrl)) {
                                Toast.makeText(context, "Already on your home screen", Toast.LENGTH_SHORT).show()
                            } else {
                                // The page's own title if it is short, otherwise the site name
                                val name = activeTab.title.takeIf { it.isNotBlank() && it.length <= 18 } ?: hostLabel(liveUrl)
                                shortcuts = BrowserShortcuts.add(context, name, liveUrl)
                                Toast.makeText(context, "Shortcut added", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    if (progress in 1..99) {
                        LinearProgressIndicator(
                            progress = { progress / 100f },
                            modifier = Modifier.fillMaxWidth().height(2.dp),
                            color = Color(0xFF8AB4F8),
                            trackColor = Color.Transparent
                        )
                    } else {
                        Spacer(Modifier.height(2.dp))
                    }
                }
            }

            AnimatedVisibility(
                visible = finishedBanner != null,
                enter = expandVertically() + fadeIn(tween(160)),
                exit = shrinkVertically() + fadeOut(tween(140))
            ) {
                finishedBanner?.let { done ->
                    androidx.compose.runtime.key(done.id) {
                        DownloadDoneBanner(
                            item = done,
                            onOpen = {
                                finishedBanner = null
                                val folder = done.localPath?.let { java.io.File(it).parent }
                                    ?: android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS).absolutePath
                                onOpenDownloadedFile(folder)
                            },
                            onDismiss = { finishedBanner = null }
                        )
                    }
                }
            }

            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                if (isNewTabUrl(activeTab.url)) {
                    BrowserStartPage(
                        shortcuts = shortcuts,
                        onAddShortcut = { title, url ->
                            shortcuts = BrowserShortcuts.add(context, title, url)
                            true
                        },
                        onRemoveShortcut = { id -> shortcuts = BrowserShortcuts.remove(context, id) },
                        signedIn = googleSignedIn,
                        profileName = googleName,
                        onProfileClick = {
                            if (googleSignedIn) {
                                showProfile = true
                            } else {
                                liveUrl = GoogleAccount.SIGN_IN_URL
                                latestOnUrl(GoogleAccount.SIGN_IN_URL, "Sign in")
                            }
                        },
                        onGo = { typed ->
                            val target = normalizeBrowserInput(typed)
                            if (!isNewTabUrl(target)) {
                                liveUrl = target
                                latestOnUrl(target, hostLabel(target))
                            }
                        }
                    )
                } else {
                    key(tabId) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = { ctx ->
                                val wv = BrowserWebViewPool.getOrCreate(tabId, ctx)
                                (wv.parent as? ViewGroup)?.removeView(wv)

                                if (!BrowserWebViewPool.isReady(tabId)) {
                                    wv.settings.apply {
                                        javaScriptEnabled = true
                                        domStorageEnabled = true
                                        databaseEnabled = true
                                        loadWithOverviewMode = true
                                        useWideViewPort = true
                                        setSupportZoom(true)
                                        builtInZoomControls = true
                                        displayZoomControls = false
                                        mediaPlaybackRequiresUserGesture = true
                                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                        cacheMode = WebSettings.LOAD_DEFAULT
                                        javaScriptCanOpenWindowsAutomatically = true
                                        setSupportMultipleWindows(true)
                                        setGeolocationEnabled(false)
                                        allowFileAccess = false
                                        allowContentAccess = true
                                    }
                                    CookieManager.getInstance().setAcceptCookie(true)
                                    CookieManager.getInstance().setAcceptThirdPartyCookies(wv, true)
                                    PageDownloads.attach(wv) // lets pages save blob: / data: files
                                    wv.setBackgroundColor(android.graphics.Color.WHITE)
                                    wv.overScrollMode = View.OVER_SCROLL_NEVER
                                    BrowserWebViewPool.markReady(tabId)
                                    wv.settings.userAgentString =
                                        if (activeTab.isDesktopMode) desktopUserAgent(ctx) else mobileUserAgent(ctx)
                                    BrowserWebViewPool.setAppliedDesktop(tabId, activeTab.isDesktopMode)
                                    applyBrowserIdentity(wv.settings, ctx, activeTab.isDesktopMode)
                                    wv.loadUrl(activeTab.url)
                                }

                                GlobalSwipeDownTracker.attachToWebView(wv)

                                // The page itself decides when the address bar leaves: scroll down = hide, up = show
                                wv.setOnScrollChangeListener { _, _, scrollY, _, oldScrollY ->
                                    val dy = scrollY - oldScrollY
                                    if (scrollY < 12) {
                                        scrollAccum = 0
                                        barVisible = true
                                    } else {
                                        scrollAccum = if ((dy > 0) == (scrollAccum > 0)) scrollAccum + dy else dy
                                        if (scrollAccum > 40) barVisible = false
                                        else if (scrollAccum < -24) barVisible = true
                                    }
                                }

                                wv.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                    PageDownloads.handle(ctx, wv, url, userAgent, contentDisposition, mimeType)

                                    // The click turned into a file download, not a new page: the page stays as it was
                                    if (currentTabId == tabId) {
                                        progress = 100
                                        latestOnLoading(false, 100)
                                        wv.url?.let { if (it.startsWith("http")) liveUrl = it }
                                        if (!BrowserWebViewPool.hasContent(tabId)) {
                                            // This tab only existed to start the download and never showed anything:
                                            // close it instead of leaving a blank white tab
                                            wv.post {
                                                if (tabCount > 1) {
                                                    latestCloseTab(tabId)
                                                } else {
                                                    BrowserWebViewPool.remove(tabId)
                                                    latestOnUrl(NEW_TAB_URL, "New tab")
                                                }
                                            }
                                        }
                                    }
                                }

                                wv.webViewClient = object : WebViewClient() {
                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        if (currentTabId != tabId) return
                                        loadError = null
                                        barVisible = true
                                        url?.let { liveUrl = it }
                                        latestOnLoading(true, 5)
                                    }

                                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                                        if (currentTabId == tabId) contentVisible = true
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        if (currentTabId != tabId) return
                                        contentVisible = true
                                        progress = 100
                                        latestOnLoading(false, 100)
                                        try {
                                            CookieManager.getInstance().flush()
                                        } catch (_: Exception) {
                                        }
                                        if (url != null && url.startsWith("http")) {
                                            BrowserWebViewPool.markContent(tabId)
                                            liveUrl = url
                                            latestOnUrl(url, view?.title.orEmpty())
                                        }
                                        latestOnNav(view?.canGoBack() == true, view?.canGoForward() == true)

                                        val host = try { Uri.parse(url ?: "").host.orEmpty() } catch (_: Exception) { "" }
                                        if (host.endsWith("google.com")) {
                                            googleSignedIn = GoogleAccount.isSignedIn()
                                            if (googleSignedIn) {
                                                view?.evaluateJavascript(
                                                    "(function(){var a=document.querySelector('a[aria-label^=\"Google Account\"]');return a?(a.getAttribute('aria-label')||''):'';})()"
                                                ) { raw ->
                                                    val label = try {
                                                        org.json.JSONTokener(raw ?: "").nextValue() as? String
                                                    } catch (_: Exception) {
                                                        null
                                                    }
                                                    if (!label.isNullOrBlank() && GoogleAccount.saveFromLabel(ctx, label)) {
                                                        googleName = GoogleAccount.savedName(ctx)
                                                        googleEmail = GoogleAccount.savedEmail(ctx)
                                                    }
                                                }
                                            }
                                        }
                                    }

                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                        if (currentTabId != tabId) return
                                        url?.let { if (it.startsWith("http")) liveUrl = it }
                                        latestOnNav(view?.canGoBack() == true, view?.canGoForward() == true)
                                    }

                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val req = request ?: return false
                                        val scheme = req.url.scheme?.lowercase().orEmpty()
                                        if (scheme == "http" || scheme == "https" || scheme == "about" || scheme == "file" || scheme == "blob" || scheme == "data") return false
                                        if (scheme == "tel" || scheme == "mailto" || scheme == "sms" || scheme == "geo") {
                                            try {
                                                ctx.startActivity(Intent(Intent.ACTION_VIEW, req.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            } catch (_: Exception) {
                                            }
                                        }
                                        return true
                                    }

                                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                        if (currentTabId == tabId && request?.isForMainFrame == true) {
                                            loadError = error?.description?.toString() ?: "Couldn't load this page"
                                        }
                                    }
                                }

                                wv.webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        if (currentTabId != tabId) return
                                        progress = newProgress
                                        if (newProgress < 100) latestOnLoading(true, newProgress)
                                    }

                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        if (currentTabId != tabId || title.isNullOrBlank()) return
                                        val u = view?.url
                                        if (u != null && u.startsWith("http")) latestOnUrl(u, title)
                                    }

                                    override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                                        if (view == null) return
                                        customView = view
                                        customViewCallback = callback
                                        onSetBrowserFullscreenVideo(true)
                                        setImmersive(true)
                                    }

                                    override fun onHideCustomView() {
                                        leaveFullscreen()
                                    }

                                    override fun onPermissionRequest(request: PermissionRequest?) {
                                        request ?: return
                                        val missing = mutableListOf<String>()
                                        request.resources.forEach { res ->
                                            if (res == PermissionRequest.RESOURCE_AUDIO_CAPTURE && !osGranted(Manifest.permission.RECORD_AUDIO)) {
                                                missing.add(Manifest.permission.RECORD_AUDIO)
                                            }
                                            if (res == PermissionRequest.RESOURCE_VIDEO_CAPTURE && !osGranted(Manifest.permission.CAMERA)) {
                                                missing.add(Manifest.permission.CAMERA)
                                            }
                                        }
                                        if (missing.isEmpty()) {
                                            grantNow(request)
                                        } else {
                                            pendingPermission = request
                                            permissionLauncher.launch(missing.toTypedArray())
                                        }
                                    }

                                    override fun onGeolocationPermissionsShowPrompt(origin: String?, callback: GeolocationPermissions.Callback?) {
                                        callback?.invoke(origin, false, false)
                                    }

                                    // Uploads use the app's own picker, never the phone's
                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean = InAppPicker.fromChooser(fileChooserParams, filePathCallback)

                                    // window.open / target=_blank becomes a new tab
                                    override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                                        val msg = resultMsg ?: return false
                                        val transport = msg.obj as? WebView.WebViewTransport ?: return false
                                        val temp = WebView(ctx)
                                        temp.settings.javaScriptEnabled = true
                                        temp.settings.domStorageEnabled = true
                                        temp.settings.userAgentString = mobileUserAgent(ctx)
                                        CookieManager.getInstance().setAcceptThirdPartyCookies(temp, true)
                                        var finished = false
                                        fun finish(openUrl: String?) {
                                            if (finished) return
                                            finished = true
                                            if (openUrl != null) latestOpenTab(openUrl)
                                            temp.post {
                                                try {
                                                    temp.stopLoading()
                                                    temp.destroy()
                                                } catch (_: Exception) {
                                                }
                                            }
                                        }
                                        // A link that is really a file: download it, and do NOT open an empty tab for it
                                        temp.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                            PageDownloads.handle(ctx, null, url, userAgent, contentDisposition, mimeType)
                                            finish(null)
                                        }
                                        temp.webViewClient = object : WebViewClient() {
                                            override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                                                val scheme = request?.url?.scheme?.lowercase().orEmpty()
                                                return scheme != "http" && scheme != "https"
                                            }

                                            // First real content on screen: this is a page, so it becomes a tab
                                            override fun onPageCommitVisible(v: WebView?, url: String?) {
                                                if (!url.isNullOrBlank() && url != "about:blank") finish(url)
                                            }

                                            override fun onPageFinished(v: WebView?, url: String?) {
                                                if (!url.isNullOrBlank() && url != "about:blank") finish(url)
                                            }

                                            override fun onReceivedError(v: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                                if (request?.isForMainFrame == true) finish(request?.url?.toString())
                                            }
                                        }
                                        // A window that never navigates anywhere is cleaned up
                                        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ finish(null) }, 20_000L)
                                        transport.webView = temp
                                        msg.sendToTarget()
                                        return true
                                    }
                                }

                                webView = wv
                                wv
                            },
                            update = { wv ->
                                // Desktop-site toggle: swap the identity and reload once
                                val applied = BrowserWebViewPool.appliedDesktop(tabId)
                                if (applied != null && applied != activeTab.isDesktopMode) {
                                    BrowserWebViewPool.setAppliedDesktop(tabId, activeTab.isDesktopMode)
                                    wv.settings.userAgentString =
                                        if (activeTab.isDesktopMode) desktopUserAgent(wv.context) else mobileUserAgent(wv.context)
                                    applyBrowserIdentity(wv.settings, wv.context, activeTab.isDesktopMode)
                                    wv.reload()
                                }
                            }
                        )
                    }

                    androidx.compose.animation.AnimatedVisibility(
                        visible = !contentVisible && loadError == null,
                        enter = fadeIn(tween(120)),
                        exit = fadeOut(tween(220))
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize().background(PageColor),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            androidx.compose.material3.CircularProgressIndicator(
                                modifier = Modifier.size(28.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF8AB4F8)
                            )
                            Spacer(Modifier.height(14.dp))
                            Text(hostLabel(liveUrl), color = Color(0xFF9A9A9F), fontSize = 13.sp)
                        }
                    }

                    loadError?.let { message ->
                        Column(
                            modifier = Modifier.fillMaxSize().background(PageColor).padding(32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Text("Can't open this page", color = Color.White, fontSize = 18.sp)
                            Spacer(Modifier.height(8.dp))
                            Text(message, color = Color(0xFFB0B0B0), fontSize = 13.sp)
                            Spacer(Modifier.height(16.dp))
                            TextButton(onClick = {
                                loadError = null
                                webView?.reload()
                            }) { Text("Try again") }
                        }
                    }
                }
            }
        }

        // Download progress: one small pill, only while something is downloading
        if (activeTransfers.isNotEmpty() && customView == null) {
            val overall = DownloadTracker.overallFraction
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color(0xE62C2C2E))
                    .clickable(onClick = onOpenDownloads)
                    .padding(horizontal = 16.dp, vertical = 10.dp)
                    .width(220.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Download, null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = if (activeTransfers.size == 1) activeTransfers[0].fileName else "${activeTransfers.size} downloads",
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (overall >= 0f) {
                        Text("${(overall * 100).toInt()}%", color = Color(0xFF8AB4F8), fontSize = 12.sp)
                    }
                }
                Spacer(Modifier.height(6.dp))
                if (overall >= 0f) {
                    LinearProgressIndicator(
                        progress = { overall },
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = Color(0xFF8AB4F8),
                        trackColor = Color(0xFF3A3A3C)
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(3.dp),
                        color = Color(0xFF8AB4F8),
                        trackColor = Color(0xFF3A3A3C)
                    )
                }
            }
        }

        if (showProfile) {
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { showProfile = false },
                title = { Text(googleName ?: "Google account") },
                text = { Text(googleEmail ?: "You're signed in to Google in this browser.") },
                confirmButton = {
                    TextButton(onClick = {
                        showProfile = false
                        liveUrl = GoogleAccount.ACCOUNT_URL
                        latestOnUrl(GoogleAccount.ACCOUNT_URL, "Google Account")
                    }) { Text("Manage account") }
                },
                dismissButton = {
                    TextButton(onClick = {
                        showProfile = false
                        GoogleAccount.signOut(context)
                        googleSignedIn = false
                        googleName = null
                        googleEmail = null
                    }) { Text("Sign out") }
                }
            )
        }

        AnimatedVisibility(
            visible = showTabSwitcher,
            enter = fadeIn(tween(150)) + slideInVertically(tween(200)) { it / 14 },
            exit = fadeOut(tween(110))
        ) {
            TabSwitcher(
                tabs = tabs,
                activeTabId = tabId,
                onSelect = {
                    onSelectTab(it)
                    onSetShowTabSwitcher(false)
                },
                onClose = onCloseTab,
                onNewTab = {
                    onOpenNewTab(NEW_TAB_URL)
                    onSetShowTabSwitcher(false)
                },
                onDismiss = { onSetShowTabSwitcher(false) }
            )
        }

        AnimatedVisibility(
            visible = showHistoryDialog,
            enter = fadeIn(tween(150)) + slideInVertically(tween(200)) { it / 14 },
            exit = fadeOut(tween(110))
        ) {
            HistoryPanel(
                history = history,
                onOpen = { url ->
                    onSetShowHistoryDialog(false)
                    if (isNewTabUrl(activeTab.url)) latestOnUrl(url, hostLabel(url)) else webView?.loadUrl(url)
                },
                onClear = onClearHistory,
                onDismiss = { onSetShowHistoryDialog(false) }
            )
        }

        customView?.let { view ->
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = {
                        (view.parent as? ViewGroup)?.removeView(view)
                        view
                    }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Address bar: [ address pill ] [ tabs ] [ menu ]  and nothing else
// ---------------------------------------------------------------------------------------------

@Composable
private fun BrowserBar(
    url: String,
    tabCount: Int,
    editing: Boolean,
    isDesktop: Boolean,
    downloadsActive: Int,
    canGoForward: Boolean,
    menuOpen: Boolean,
    onStartEdit: () -> Unit,
    onStopEdit: () -> Unit,
    onSubmit: (String) -> Unit,
    onOpenTabs: () -> Unit,
    onMenuToggle: (Boolean) -> Unit,
    onNewTab: () -> Unit,
    onForward: () -> Unit,
    onReload: () -> Unit,
    onDownloads: () -> Unit,
    onFiles: () -> Unit,
    onHistory: () -> Unit,
    onToggleDesktop: () -> Unit,
    homeMode: Boolean,
    canAddShortcut: Boolean,
    shortcutSaved: Boolean,
    onAddShortcut: () -> Unit
) {
    var field by remember { mutableStateOf(TextFieldValue("")) }
    val focus = remember { FocusRequester() }

    LaunchedEffect(editing) {
        if (editing) {
            val shown = if (isNewTabUrl(url)) "" else url
            field = TextFieldValue(shown, TextRange(0, shown.length))
            try {
                focus.requestFocus()
            } catch (_: Exception) {
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(BarColor)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (homeMode) {
            // Home screen: no address bar, just a quick new-tab button, the tab count and the menu
            Spacer(Modifier.weight(1f))
            IconButton(onClick = onNewTab) {
                Icon(Icons.Filled.Add, "New tab", tint = Color.White)
            }
        } else Row(
            modifier = Modifier
                .weight(1f)
                .height(38.dp)
                .clip(RoundedCornerShape(19.dp))
                .background(PillColor)
                .clickable(enabled = !editing, onClick = onStartEdit)
                .padding(horizontal = 14.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (editing) {
                Icon(Icons.Filled.Search, null, tint = Color(0xFF9A9A9F), modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                BasicTextField(
                    value = field,
                    onValueChange = { field = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 15.sp),
                    cursorBrush = SolidColor(Color(0xFF8AB4F8)),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onSubmit(field.text) }),
                    modifier = Modifier
                        .weight(1f)
                        .focusRequester(focus)
                )
                if (field.text.isNotEmpty()) {
                    Icon(
                        Icons.Filled.Close, "Clear",
                        tint = Color(0xFF9A9A9F),
                        modifier = Modifier
                            .size(20.dp)
                            .clickable { field = TextFieldValue("") }
                    )
                }
            } else {
                Icon(
                    imageVector = if (url.startsWith("https://")) Icons.Filled.Lock else Icons.Filled.Public,
                    contentDescription = null,
                    tint = Color(0xFF9A9A9F),
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = hostLabel(url),
                    color = Color.White,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        Spacer(Modifier.width(6.dp))

        Box(
            modifier = Modifier
                .size(30.dp)
                .border(1.6.dp, Color(0xFFD0D0D0), RoundedCornerShape(8.dp))
                .clip(RoundedCornerShape(8.dp))
                .clickable(onClick = onOpenTabs)
                .testTag("browser_tabs_button"),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (tabCount > 99) ":D" else tabCount.toString(),
                color = Color.White,
                fontSize = 12.sp
            )
        }

        Box {
            IconButton(onClick = { onMenuToggle(true) }) {
                Icon(Icons.Filled.MoreVert, "Menu", tint = Color.White)
            }
            DropdownMenu(expanded = menuOpen, onDismissRequest = { onMenuToggle(false) }) {
                DropdownMenuItem(
                    text = { Text("New tab") },
                    leadingIcon = { Icon(Icons.Filled.Add, null) },
                    onClick = { onMenuToggle(false); onNewTab() }
                )
                if (canGoForward) {
                    DropdownMenuItem(
                        text = { Text("Forward") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.ArrowForward, null) },
                        onClick = { onMenuToggle(false); onForward() }
                    )
                }
                DropdownMenuItem(
                    text = { Text("Refresh") },
                    leadingIcon = { Icon(Icons.Filled.Refresh, null) },
                    onClick = { onMenuToggle(false); onReload() }
                )
                DropdownMenuItem(
                    text = { Text(if (downloadsActive > 0) "Downloads ($downloadsActive active)" else "Downloads") },
                    leadingIcon = { Icon(Icons.Filled.Download, null) },
                    onClick = { onMenuToggle(false); onDownloads() }
                )
                DropdownMenuItem(
                    text = { Text("Files") },
                    leadingIcon = { Icon(Icons.Filled.FolderOpen, null) },
                    onClick = { onMenuToggle(false); onFiles() }
                )
                DropdownMenuItem(
                    text = { Text("History") },
                    leadingIcon = { Icon(Icons.Filled.History, null) },
                    onClick = { onMenuToggle(false); onHistory() }
                )
                if (canAddShortcut) {
                    DropdownMenuItem(
                        text = { Text(if (shortcutSaved) "On home screen" else "Add shortcut") },
                        leadingIcon = { Icon(Icons.Filled.Add, null) },
                        onClick = { onMenuToggle(false); onAddShortcut() }
                    )
                }
                DropdownMenuItem(
                    text = { Text(if (isDesktop) "Mobile site" else "Desktop site") },
                    leadingIcon = { Icon(Icons.Filled.DesktopWindows, null) },
                    onClick = { onMenuToggle(false); onToggleDesktop() }
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Start page: one search box and your last few sites
// ---------------------------------------------------------------------------------------------

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun BrowserStartPage(
    shortcuts: List<BrowserShortcut>,
    signedIn: Boolean,
    profileName: String?,
    onProfileClick: () -> Unit,
    onAddShortcut: (title: String, url: String) -> Boolean,
    onRemoveShortcut: (String) -> Unit,
    onGo: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    var showAdd by remember { mutableStateOf(false) }
    var removeMenuFor by remember { mutableStateOf<String?>(null) }

    Box(modifier = Modifier.fillMaxSize().background(PageColor)) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 20.dp)
                .padding(top = 90.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The empty search bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .clip(RoundedCornerShape(26.dp))
                    .background(PillColor)
                    .padding(horizontal = 18.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Filled.Search, null, tint = Color(0xFF9A9A9F))
                Spacer(Modifier.width(10.dp))
                BasicTextField(
                    value = query,
                    onValueChange = { query = it },
                    singleLine = true,
                    textStyle = TextStyle(color = Color.White, fontSize = 16.sp),
                    cursorBrush = SolidColor(Color(0xFF8AB4F8)),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { onGo(query) }),
                    decorationBox = { inner ->
                        if (query.isEmpty()) Text("Search or type a URL", color = Color(0xFF8E8E93), fontSize = 16.sp)
                        inner()
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(36.dp))

            // Shortcuts: a circle with the site's logo, and a + at the end to add one
            val cells: List<BrowserShortcut?> = shortcuts + listOf<BrowserShortcut?>(null)
            cells.chunked(4).forEach { rowCells ->
                Row(modifier = Modifier.fillMaxWidth().padding(bottom = 18.dp)) {
                    rowCells.forEach { cell ->
                        Column(
                            modifier = Modifier.weight(1f),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            if (cell == null) {
                                Box(
                                    modifier = Modifier
                                        .size(56.dp)
                                        .clip(CircleShape)
                                        .background(PillColor)
                                        .clickable { showAdd = true }
                                        .testTag("browser_add_shortcut"),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Filled.Add, contentDescription = "Add shortcut", tint = Color(0xFFD0D0D0))
                                }
                                Spacer(Modifier.height(6.dp))
                                Text("Add", color = Color(0xFF9A9A9F), fontSize = 11.sp, maxLines = 1)
                            } else {
                                Box {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFFF1F3F4))
                                            .combinedClickable(
                                                onClick = { onGo(cell.url) },
                                                onLongClick = { removeMenuFor = cell.id }
                                            )
                                            .testTag("browser_shortcut_${cell.id}"),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        ShortcutLogo(cell)
                                    }
                                    DropdownMenu(
                                        expanded = removeMenuFor == cell.id,
                                        onDismissRequest = { removeMenuFor = null }
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text("Remove shortcut") },
                                            leadingIcon = { Icon(Icons.Filled.Delete, null) },
                                            onClick = {
                                                removeMenuFor = null
                                                onRemoveShortcut(cell.id)
                                            }
                                        )
                                    }
                                }
                                Spacer(Modifier.height(6.dp))
                                Text(
                                    cell.title.ifBlank { cell.host },
                                    color = Color(0xFFD0D0D0),
                                    fontSize = 11.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                    // Keep the last row's circles the same size as the full rows
                    repeat(4 - rowCells.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        // Profile circle: tap to sign in to Google, or to see / leave the signed-in account
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 6.dp, start = 16.dp)
                .size(40.dp)
                .clip(CircleShape)
                .background(if (signedIn) Color(0xFF1A73E8) else PillColor)
                .clickable(onClick = onProfileClick)
                .testTag("browser_profile_circle"),
            contentAlignment = Alignment.Center
        ) {
            val initial = profileName?.trim()?.firstOrNull()?.uppercaseChar()
            if (signedIn && initial != null) {
                Text(initial.toString(), color = Color.White, fontSize = 18.sp)
            } else {
                Icon(
                    Icons.Filled.Person,
                    contentDescription = if (signedIn) "Google account" else "Sign in to Google",
                    tint = if (signedIn) Color.White else Color(0xFFB0B0B0),
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var address by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text("Add shortcut") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    androidx.compose.material3.OutlinedTextField(
                        value = address,
                        onValueChange = { address = it; error = null },
                        label = { Text("Website, e.g. youtube.com") },
                        singleLine = true,
                        isError = error != null,
                        supportingText = error?.let { msg -> { Text(msg) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri)
                    )
                    androidx.compose.material3.OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name (optional)") },
                        singleLine = true
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val url = BrowserShortcuts.normalizeUrl(address)
                    if (url == null) {
                        error = "Enter a website address"
                    } else {
                        onAddShortcut(name, url)
                        showAdd = false
                    }
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showAdd = false }) { Text("Cancel") } }
        )
    }
}

/** The site's logo inside its circle; a letter while it loads or when the logo can't be fetched. */
@Composable
private fun ShortcutLogo(shortcut: BrowserShortcut) {
    val letter = (shortcut.title.ifBlank { shortcut.host }).firstOrNull()?.uppercaseChar()?.toString() ?: "?"
    coil.compose.SubcomposeAsyncImage(
        model = shortcut.logoUrl,
        contentDescription = shortcut.title,
        loading = { Text(letter, color = Color(0xFF3C4043), fontSize = 22.sp) },
        error = { Text(letter, color = Color(0xFF3C4043), fontSize = 22.sp) },
        modifier = Modifier.size(34.dp)
    )
}


// ---------------------------------------------------------------------------------------------
// Tabs and history
// ---------------------------------------------------------------------------------------------

@Composable
private fun TabSwitcher(
    tabs: List<WebTab>,
    activeTabId: String,
    onSelect: (String) -> Unit,
    onClose: (String) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF161616))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text("${tabs.size} tabs", color = Color.White, fontSize = 18.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = onNewTab) {
                Icon(Icons.Filled.Add, "New tab", tint = Color.White)
            }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(tabs, key = { it.id }) { tab ->
                val isActive = tab.id == activeTabId
                Row(
                    modifier = Modifier
                        .animateItem()
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (isActive) Color(0xFF2A3A55) else Color(0xFF232325))
                        .clickable { onSelect(tab.id) }
                        .padding(start = 14.dp, top = 10.dp, bottom = 10.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = tab.title.ifBlank { hostLabel(tab.url) },
                            color = Color.White,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = hostLabel(tab.url),
                            color = Color(0xFF9A9A9F),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = { onClose(tab.id) }) {
                        Icon(Icons.Filled.Close, "Close tab", tint = Color(0xFFB0B0B0))
                    }
                }
            }
        }
    }
}

@Composable
private fun HistoryPanel(
    history: List<BrowserHistoryItem>,
    onOpen: (String) -> Unit,
    onClear: () -> Unit,
    onDismiss: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF161616))
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onDismiss) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text("History", color = Color.White, fontSize = 18.sp, modifier = Modifier.weight(1f))
            if (history.isNotEmpty()) {
                IconButton(onClick = onClear) {
                    Icon(Icons.Filled.Delete, "Clear history", tint = Color.White)
                }
            }
        }
        if (history.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nothing here yet", color = Color(0xFF9A9A9F))
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(history.take(300), key = { "${it.id}_${it.url}" }) { item ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onOpen(item.url) }
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = item.title.ifBlank { hostLabel(item.url) },
                            color = Color.White,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = item.url,
                            color = Color(0xFF9A9A9F),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}


/** Slides in under the address bar when a download finishes. Swipe it away, or tap Open. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun DownloadDoneBanner(item: TransferItem, onOpen: () -> Unit, onDismiss: () -> Unit) {
    val state = androidx.compose.material3.rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            if (value != androidx.compose.material3.SwipeToDismissBoxValue.Settled) {
                onDismiss()
                true
            } else {
                false
            }
        }
    )
    androidx.compose.material3.SwipeToDismissBox(
        state = state,
        backgroundContent = {},
        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color(0xFF2C2C2E))
                .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp)
                .testTag("download_done_banner"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Filled.Download, contentDescription = null, tint = Color(0xFF8AB4F8), modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text("Download complete", color = Color(0xFF9A9A9F), fontSize = 12.sp)
                Text(item.fileName, color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            TextButton(onClick = onOpen) { Text("Open") }
        }
    }
}
