package com.example.ui.screens

import com.example.data.PageDownloads
import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.webkit.UserAgentMetadata
import androidx.webkit.WebSettingsCompat
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import com.example.data.DownloadTracker
import com.example.data.models.ClonedAppInstance
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import com.example.ui.components.FloatingMenuButton
import com.example.ui.components.FloatingMenuItem
import com.example.ui.components.GlobalSwipeDownTracker
import com.example.ui.components.InAppPicker
import androidx.compose.material.icons.filled.Home

/*
 * WhatsApp Web and Instagram, rebuilt from scratch as two thin, phone-first WebView screens.
 *
 * Design goals
 *  - No toolbar at all: 100% of the screen is the app. Switching apps is done with the floating drawer button.
 *  - One small script per site, injected BEFORE the page runs (document-start), instead of the old
 *    thousands of lines of re-injected JavaScript that were fighting the pages.
 *  - Hardware-accelerated WebView, no software layer, no pre-raster, no zoom, no overscroll glow.
 *  - Instagram: reels keep their sound setting, videos are preloaded, expensive blur effects are removed.
 *  - WhatsApp: phone viewport so WhatsApp's own single-pane layout is used, call audio routing, real Back.
 */

enum class SocialKind { WHATSAPP, INSTAGRAM }

fun socialKindOf(instance: ClonedAppInstance): SocialKind? {
    val hay = (instance.packageName + " " + instance.originalName + " " + instance.displayName + " " + instance.targetUrl)
        .lowercase()
    return when {
        hay.contains("whatsapp") -> SocialKind.WHATSAPP
        hay.contains("instagram") -> SocialKind.INSTAGRAM
        else -> null
    }
}

private const val WA_HOME = "https://web.whatsapp.com/"
private const val IG_HOME = "https://www.instagram.com/"

// ---------------------------------------------------------------------------------------------
// Browser identity
// ---------------------------------------------------------------------------------------------

@Volatile
private var socialChromeMajor: String? = null

private fun chromeMajor(context: Context): String {
    socialChromeMajor?.let { return it }
    val found = try {
        Regex("Chrome/(\\d+)\\.").find(WebSettings.getDefaultUserAgent(context))?.groupValues?.get(1)
    } catch (_: Exception) {
        null
    }
    return (found ?: "131").also { socialChromeMajor = it }
}

/** This phone's real model name (e.g. "SM-S918B"), without characters that could break the UA string. */
internal fun deviceModelForUserAgent(): String =
    android.os.Build.MODEL.replace(Regex("[^A-Za-z0-9 ._-]"), "").trim().ifBlank { "Android" }

internal fun mobileUserAgent(context: Context): String =
    "Mozilla/5.0 (Linux; Android ${android.os.Build.VERSION.RELEASE}; ${deviceModelForUserAgent()}) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/${chromeMajor(context)}.0.0.0 Mobile Safari/537.36"

// WhatsApp Web only serves its real app to a current desktop Chrome
internal fun desktopUserAgent(context: Context): String =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) " +
        "Chrome/${chromeMajor(context)}.0.0.0 Safari/537.36"

private fun whatsAppHeaders(context: Context): Map<String, String> {
    val m = chromeMajor(context)
    return mapOf(
        "Sec-CH-UA" to "\"Google Chrome\";v=\"$m\", \"Chromium\";v=\"$m\", \"Not_A Brand\";v=\"24\"",
        "Sec-CH-UA-Mobile" to "?0",
        "Sec-CH-UA-Platform" to "\"Windows\""
    )
}

// ---------------------------------------------------------------------------------------------
// Page scripts (kept deliberately small)
// ---------------------------------------------------------------------------------------------

private val WHATSAPP_SCRIPT = """
(function () {
  if (window.__xenoWa) return;
  window.__xenoWa = 1;

  // Phone viewport: WhatsApp Web switches to its own single-pane layout at this width
  var vp = function () {
    try {
      var m = document.querySelector('meta[name=viewport]');
      if (!m) {
        m = document.createElement('meta');
        m.name = 'viewport';
        (document.head || document.documentElement).appendChild(m);
      }
      m.setAttribute('content', 'width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover');
    } catch (e) {}
  };
  vp();
  document.addEventListener('DOMContentLoaded', vp);
  window.addEventListener('load', vp);

  try {
    var st = document.createElement('style');
    st.textContent = 'html,body{overscroll-behavior:none;-webkit-tap-highlight-color:transparent}';
    (document.head || document.documentElement).appendChild(st);
  } catch (e) {}

  // Look like desktop Chrome all the way down, so WhatsApp's browser check lets calling through
  try {
    Object.defineProperty(navigator, 'platform', { get: function () { return 'Win32'; }, configurable: true });
  } catch (e) {}
  try {
    if (!window.chrome) window.chrome = { runtime: {} };
  } catch (e) {}
  // A desktop has no touch screen and a mouse pointer: answer the way a desktop would
  try {
    Object.defineProperty(Navigator.prototype, 'maxTouchPoints', { get: function () { return 0; }, configurable: true });
  } catch (e) {}
  try {
    ['ontouchstart', 'ontouchend', 'ontouchmove', 'ontouchcancel'].forEach(function (k) {
      try { delete window[k]; } catch (e) {}
      try { delete Window.prototype[k]; } catch (e) {}
      try { delete GlobalEventHandlers.prototype[k]; } catch (e) {}
    });
  } catch (e) {}
  try {
    var mm = window.matchMedia.bind(window);
    window.matchMedia = function (q) {
      var m = String(q).replace(/\s+/g, ' ').trim();
      if (/^\(\s*(any-)?pointer\s*:\s*coarse\s*\)$/.test(m) || /^\(\s*(any-)?hover\s*:\s*none\s*\)$/.test(m)) return mm('not all');
      if (/^\(\s*(any-)?pointer\s*:\s*fine\s*\)$/.test(m) || /^\(\s*(any-)?hover\s*:\s*hover\s*\)$/.test(m)) return mm('all');
      return mm(q);
    };
  } catch (e) {}

  // Android Back: step out of panels / the open chat before leaving the app
  window.__xenoBack = function () {
    try {
      var icon = document.querySelector('[data-icon="back"],[data-icon="back-refreshed"],[data-icon="back-light"],[data-icon="chevron-left"]');
      if (icon) {
        var btn = icon.closest('button,[role="button"],[tabindex]') || icon;
        btn.click();
        return 'handled';
      }
      var main = document.querySelector('#main');
      if (main && main.getBoundingClientRect().width > 0 && window.innerWidth < 900) {
        document.dispatchEvent(new KeyboardEvent('keydown', { key: 'Escape', code: 'Escape', keyCode: 27, which: 27, bubbles: true, cancelable: true }));
        return 'handled';
      }
    } catch (e) {}
    return 'exit';
  };
})();
""".trimIndent()

private val INSTAGRAM_SCRIPT = """
(function () {
  if (window.__xenoIg) return;
  window.__xenoIg = 1;

  // No pinch / double-tap zoom: double-tap stays "like"
  var vp = function () {
    try {
      var m = document.querySelector('meta[name=viewport]');
      if (!m) {
        m = document.createElement('meta');
        m.name = 'viewport';
        (document.head || document.documentElement).appendChild(m);
      }
      m.setAttribute('content', 'width=device-width, initial-scale=1, maximum-scale=1, user-scalable=no, viewport-fit=cover');
    } catch (e) {}
  };
  vp();
  document.addEventListener('DOMContentLoaded', vp);

  // Cheaper rendering: blur effects are the #1 cause of dropped frames on mid-range phones
  try {
    var st = document.createElement('style');
    st.textContent =
      'html,body{overscroll-behavior-y:none;-webkit-tap-highlight-color:transparent}' +
      '*{-webkit-backdrop-filter:none!important;backdrop-filter:none!important}' +
      'video{transform:translateZ(0)}';
    (document.head || document.documentElement).appendChild(st);
  } catch (e) {}

  // Reels: remember the sound choice and preload every video that appears
  var wantSound = false;
  document.addEventListener('volumechange', function (e) {
    var v = e.target;
    if (v && v.tagName === 'VIDEO') wantSound = !v.muted;
  }, true);

  var tune = function (v) {
    if (v.__xeno) return;
    v.__xeno = 1;
    try { v.preload = 'auto'; v.setAttribute('playsinline', ''); } catch (e) {}
    v.addEventListener('loadeddata', function () {
      if (wantSound && v.muted) { try { v.muted = false; } catch (e) {} }
    });
  };

  var queued = false;
  var scan = function () {
    queued = false;
    var list = document.getElementsByTagName('video');
    for (var i = 0; i < list.length; i++) tune(list[i]);
  };
  var start = function () {
    scan();
    try {
      new MutationObserver(function () {
        if (!queued) { queued = true; setTimeout(scan, 350); }
      }).observe(document.documentElement, { childList: true, subtree: true });
    } catch (e) {}
  };
  if (document.readyState === 'loading') document.addEventListener('DOMContentLoaded', start);
  else start();

  window.__xenoPauseMedia = function () {
    try {
      var all = document.querySelectorAll('video,audio');
      for (var i = 0; i < all.length; i++) all[i].pause();
    } catch (e) {}
  };
})();
""".trimIndent()

// ---------------------------------------------------------------------------------------------
// WhatsApp call window. Calls open in a separate popup window, so that popup lives here, outside the
// composition: a call keeps running when you switch to another app in the drawer.
// ---------------------------------------------------------------------------------------------

private object WaCallHolder {
    var popup by mutableStateOf<WebView?>(null)
    var shown by mutableStateOf(false)
    var audioActive = false
    var focus: AudioFocusRequest? = null

    /** The last few console warnings/errors from WhatsApp Web, shown in the call diagnostics. */
    val console = java.util.ArrayDeque<String>()

    fun logConsole(line: String) {
        synchronized(console) {
            console.addLast(line.take(240))
            while (console.size > 40) console.removeFirst()
        }
    }

    fun consoleText(): String = synchronized(console) { console.joinToString("\n") }
}

/**
 * Makes the WebView present itself as desktop Chrome on Windows in the places a page can look:
 * User-Agent client hints (navigator.userAgentData) and the X-Requested-With header that marks WebViews.
 */
internal fun applyBrowserIdentity(settings: WebSettings, context: Context, desktop: Boolean = true) {
    try {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.USER_AGENT_METADATA)) {
            val major = chromeMajor(context)
            val full = "$major.0.0.0"
            val brands = listOf(
                UserAgentMetadata.BrandVersion.Builder().setBrand("Chromium").setMajorVersion(major).setFullVersion(full).build(),
                UserAgentMetadata.BrandVersion.Builder().setBrand("Google Chrome").setMajorVersion(major).setFullVersion(full).build(),
                UserAgentMetadata.BrandVersion.Builder().setBrand("Not_A Brand").setMajorVersion("24").setFullVersion("24.0.0.0").build()
            )
            val meta = if (desktop) {
                UserAgentMetadata.Builder()
                    .setBrandVersionList(brands)
                    .setFullVersion(full)
                    .setPlatform("Windows")
                    .setPlatformVersion("10.0.0")
                    .setArchitecture("x86")
                    .setBitness(64)
                    .setModel("")
                    .setMobile(false)
                    .build()
            } else {
                UserAgentMetadata.Builder()
                    .setBrandVersionList(brands)
                    .setFullVersion(full)
                    .setPlatform("Android")
                    .setPlatformVersion(android.os.Build.VERSION.RELEASE.let { if (it.contains('.')) it else "$it.0.0" })
                    .setModel(deviceModelForUserAgent())
                    .setMobile(true)
                    .build()
            }
            WebSettingsCompat.setUserAgentMetadata(settings, meta)
        }
    } catch (_: Throwable) {
    }
    try {
        if (WebViewFeature.isFeatureSupported(WebViewFeature.REQUESTED_WITH_HEADER_ALLOW_LIST)) {
            WebSettingsCompat.setRequestedWithHeaderOriginAllowList(settings, emptySet())
        }
    } catch (_: Throwable) {
    }
}

private val WHATSAPP_DIAGNOSTICS_JS = """
(function () {
  var r = [];
  var t = function (k, v) { r.push(k + ': ' + v); };
  try { t('secure context', window.isSecureContext); } catch (e) {}
  try { t('RTCPeerConnection', typeof RTCPeerConnection); } catch (e) {}
  try { t('getUserMedia', !!(navigator.mediaDevices && navigator.mediaDevices.getUserMedia)); } catch (e) {}
  try { t('RTCRtpScriptTransform', typeof RTCRtpScriptTransform); } catch (e) {}
  try { t('createEncodedStreams', typeof RTCRtpSender !== 'undefined' && !!RTCRtpSender.prototype.createEncodedStreams); } catch (e) {}
  try { t('WebCodecs', typeof VideoEncoder + ' / ' + typeof AudioEncoder); } catch (e) {}
  try { t('AudioWorklet', typeof AudioWorkletNode); } catch (e) {}
  try { t('SharedArrayBuffer', typeof SharedArrayBuffer); } catch (e) {}
  try { t('window.chrome', typeof window.chrome); } catch (e) {}
  try { t('platform', navigator.platform); } catch (e) {}
  try { t('pointer coarse / hover', window.matchMedia('(pointer: coarse)').matches + ' / ' + window.matchMedia('(hover: hover)').matches); } catch (e) {}
  try { t('screen / window', screen.width + 'x' + screen.height + ' / ' + innerWidth + 'x' + innerHeight); } catch (e) {}
  try {
    var d = document.querySelector('[role="dialog"],[data-animate-modal-popup="true"]');
    t('open dialog', d ? (d.innerText || '').slice(0, 300) : 'none');
  } catch (e) {}
  try { t('touch points', navigator.maxTouchPoints); } catch (e) {}
  try {
    var u = navigator.userAgentData;
    t('client hints', u ? (u.platform + ', mobile=' + u.mobile + ', ' + u.brands.map(function (b) { return b.brand + ' ' + b.version; }).join('; ')) : 'none');
  } catch (e) {}
  try { t('user agent', navigator.userAgent); } catch (e) {}
  return r.join('\n');
})();
""".trimIndent()

// ---------------------------------------------------------------------------------------------
// Public screens
// ---------------------------------------------------------------------------------------------

@Composable
fun WhatsAppScreen(
    instance: ClonedAppInstance,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onUrlChanged: (String) -> Unit,
    onOpenInBrowser: ((String) -> Unit)?,
    modifier: Modifier = Modifier
) = SocialWebHost(SocialKind.WHATSAPP, instance, onMinimize, onClose, onUrlChanged, onOpenInBrowser, modifier)

@Composable
fun InstagramScreen(
    instance: ClonedAppInstance,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onUrlChanged: (String) -> Unit,
    onOpenInBrowser: ((String) -> Unit)?,
    modifier: Modifier = Modifier
) = SocialWebHost(SocialKind.INSTAGRAM, instance, onMinimize, onClose, onUrlChanged, onOpenInBrowser, modifier)

// ---------------------------------------------------------------------------------------------
// Shared host
// ---------------------------------------------------------------------------------------------

private fun hostOf(url: String): String = try {
    Uri.parse(url).host?.lowercase().orEmpty()
} catch (_: Exception) {
    ""
}

private fun isInternalHost(kind: SocialKind, host: String): Boolean {
    if (host.isEmpty()) return true
    return when (kind) {
        SocialKind.WHATSAPP ->
            host.endsWith("whatsapp.com") || host.endsWith("whatsapp.net") || host.endsWith("wa.me")
        SocialKind.INSTAGRAM ->
            host.endsWith("instagram.com") || host.endsWith("cdninstagram.com") ||
                host.endsWith("facebook.com") || host.endsWith("fbcdn.net") || host.endsWith("fb.com") ||
                host.endsWith("fbsbx.com") || host.endsWith("accounts.google.com")
    }
}

@SuppressLint("SetJavaScriptEnabled", "ClickableViewAccessibility")
@Composable
private fun SocialWebHost(
    kind: SocialKind,
    instance: ClonedAppInstance,
    onMinimize: () -> Unit,
    onClose: () -> Unit,
    onUrlChanged: (String) -> Unit,
    onOpenInBrowser: ((String) -> Unit)?,
    modifier: Modifier
) {
    val context = LocalContext.current
    val isWhatsApp = kind == SocialKind.WHATSAPP
    val script = if (isWhatsApp) WHATSAPP_SCRIPT else INSTAGRAM_SCRIPT
    val documentStartScripts = remember {
        try {
            WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)
        } catch (_: Throwable) {
            false
        }
    }

    val cached = remember(instance.instanceId) { CloneWebViewPool.get(instance.instanceId) }
    var webView by remember(instance.instanceId) { mutableStateOf<WebView?>(cached) }
    var progress by remember(instance.instanceId) { mutableIntStateOf(if (cached != null) 100 else 0) }
    var loadError by remember(instance.instanceId) { mutableStateOf<String?>(null) }
    var reloadKey by remember(instance.instanceId) { mutableIntStateOf(0) }
    var lastHandledBackAt by remember(instance.instanceId) { mutableLongStateOf(0L) }
    var diagnostics by remember { mutableStateOf<String?>(null) }
    var pendingPermission by remember { mutableStateOf<PermissionRequest?>(null) }

    fun osGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun enterCallAudio() {
        if (!isWhatsApp || WaCallHolder.audioActive) return
        WaCallHolder.audioActive = true
        WaCallHolder.focus = setWhatsAppCallAudioMode(context, active = true, speakerphoneOn = true)
        webView?.keepScreenOn = true
    }

    fun leaveCallAudio() {
        if (!WaCallHolder.audioActive) return
        WaCallHolder.audioActive = false
        try {
            WaCallHolder.focus?.let { req ->
                (context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager)?.abandonAudioFocusRequest(req)
            }
        } catch (_: Exception) {
        }
        WaCallHolder.focus = null
        setWhatsAppCallAudioMode(context, active = false)
        webView?.keepScreenOn = false
    }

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

    fun openExternal(url: String) {
        if (onOpenInBrowser != null) onOpenInBrowser(url)
        else try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        } catch (_: Exception) {
        }
    }

    // Keep the WebView alive in the pool so coming back from the drawer is instant
    DisposableEffect(instance.instanceId) {
        onDispose {
            try {
                webView?.let { wv ->
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    if (!isWhatsApp) {
                        wv.evaluateJavascript("if(window.__xenoPauseMedia)window.__xenoPauseMedia();", null)
                        wv.onPause()
                    }
                    CloneWebViewPool.retain(instance.instanceId, wv)
                }
            } catch (_: Exception) {
            }
            webView = null
        }
    }

    fun handlePermissionRequest(request: PermissionRequest) {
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

    fun closeCallWindow() {
        val pop = WaCallHolder.popup
        WaCallHolder.popup = null
        WaCallHolder.shown = false
        leaveCallAudio()
        if (pop != null) {
            (pop.parent as? ViewGroup)?.removeView(pop)
            pop.post {
                try {
                    pop.stopLoading()
                    pop.destroy()
                } catch (_: Exception) {
                }
            }
        }
    }

    fun createCallPopup(ctx: Context): WebView {
        val pop = WebView(ctx)
        applyCloneProfile(pop, instance)
        pop.layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
        pop.setBackgroundColor(android.graphics.Color.parseColor("#111B21"))
        pop.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = false
            setSupportZoom(false)
            textZoom = 100
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
            javaScriptCanOpenWindowsAutomatically = true
            setSupportMultipleWindows(false)
            userAgentString = desktopUserAgent(ctx)
        }
        applyBrowserIdentity(pop.settings, ctx)
        CookieManager.getInstance().setAcceptThirdPartyCookies(pop, true)
        if (documentStartScripts) {
            try {
                WebViewCompat.addDocumentStartJavaScript(pop, script, setOf("*"))
            } catch (_: Throwable) {
            }
        }
        fun reveal() {
            if (WaCallHolder.popup === pop && !WaCallHolder.shown) {
                WaCallHolder.shown = true
                enterCallAudio()
            }
        }
        pop.webViewClient = object : WebViewClient() {
            private fun leavesWhatsApp(url: String?): Boolean {
                if (url == null || !url.startsWith("http")) return false
                val host = hostOf(url)
                return host.isNotEmpty() && !isInternalHost(SocialKind.WHATSAPP, host)
            }

            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString()
                if (leavesWhatsApp(url)) {
                    openExternal(url!!)
                    closeCallWindow()
                    return true
                }
                return false
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                if (leavesWhatsApp(url)) {
                    openExternal(url!!)
                    closeCallWindow()
                    return
                }
                if (url != null && url.startsWith("http")) reveal()
                if (!documentStartScripts) view?.evaluateJavascript(script, null)
            }
        }
        pop.webChromeClient = object : WebChromeClient() {
            override fun onPermissionRequest(request: PermissionRequest?) {
                request ?: return
                handlePermissionRequest(request)
            }

            override fun onCloseWindow(window: WebView?) {
                closeCallWindow()
            }
        }
        // A popup that is filled by script (never navigates) is still the call window: show it shortly
        Handler(Looper.getMainLooper()).postDelayed({ reveal() }, 700)
        return pop
    }

    fun buildClient(ctx: Context, documentStartScripts: Boolean): WebViewClient = object : WebViewClient() {
                                override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                    loadError = null
                                    if (!documentStartScripts) view?.evaluateJavascript(script, null)
                                }

                                override fun onPageFinished(view: WebView?, url: String?) {
                                    progress = 100
                                    if (!documentStartScripts) view?.evaluateJavascript(script, null)
                                    try {
                                        CookieManager.getInstance().flush()
                                    } catch (_: Exception) {
                                    }
                                    if (url != null && (url.startsWith("http://") || url.startsWith("https://"))) {
                                        onUrlChanged(url)
                                    }
                                }

                                override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                    val req = request ?: return false
                                    val target = req.url.toString()
                                    val scheme = req.url.scheme?.lowercase().orEmpty()
                                    if (scheme != "http" && scheme != "https") {
                                        // intent://, market://, instagram:// ... never leave the app for these
                                        if (scheme == "tel" || scheme == "mailto") {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, req.url).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            } catch (_: Exception) {
                                            }
                                        }
                                        return true
                                    }
                                    val host = hostOf(target)
                                    if (host.contains("play.google.com") || host.contains("apps.apple.com")) return true // "Get the app" nags
                                    if (isInternalHost(kind, host)) return false
                                    openExternal(target)
                                    return true
                                }

                                override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                                    if (request?.isForMainFrame == true) {
                                        loadError = error?.description?.toString() ?: "Couldn't load the page"
                                    }
                                }

                                override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                    // Throw the dead WebView away; the retry button builds a fresh one
                                    CloneWebViewPool.destroy(instance.instanceId)
                                    try {
                                        (view?.parent as? ViewGroup)?.removeView(view)
                                        view?.destroy()
                                    } catch (_: Exception) {
                                    }
                                    webView = null
                                    loadError = "The page ran out of memory"
                                    return true
                                }
                            }

    fun buildChrome(ctx: Context): WebChromeClient = object : WebChromeClient() {
                                override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                    progress = newProgress
                                }

                                override fun onPermissionRequest(request: PermissionRequest?) {
                                    request ?: return
                                    handlePermissionRequest(request)
                                }

                                override fun onConsoleMessage(cm: android.webkit.ConsoleMessage?): Boolean {
                                    if (isWhatsApp && cm != null) {
                                        val msg = cm.message().orEmpty()
                                        val interesting = cm.messageLevel() != android.webkit.ConsoleMessage.MessageLevel.LOG &&
                                            cm.messageLevel() != android.webkit.ConsoleMessage.MessageLevel.DEBUG ||
                                            msg.contains("support", ignoreCase = true) || msg.contains("call", ignoreCase = true)
                                        if (interesting) WaCallHolder.logConsole("[${cm.messageLevel()}] $msg")
                                    }
                                    return false
                                }

                                override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                                    if (pendingPermission === request) pendingPermission = null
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

                                // Links that open a new window: in-app hosts load in place, everything else goes to the browser
                                override fun onCreateWindow(view: WebView?, isDialog: Boolean, isUserGesture: Boolean, resultMsg: Message?): Boolean {
                                    val msg = resultMsg ?: return false
                                    val transport = msg.obj as? WebView.WebViewTransport ?: return false
                                    if (isWhatsApp) {
                                        // A call opens as a real popup window that talks to this page: host it, don't redirect it
                                        closeCallWindow()
                                        val pop = createCallPopup(view?.context ?: ctx)
                                        WaCallHolder.popup = pop
                                        WaCallHolder.shown = false
                                        transport.webView = pop
                                        msg.sendToTarget()
                                        return true
                                    }
                                    val temp = WebView(view?.context ?: ctx)
                                    temp.webViewClient = object : WebViewClient() {
                                        private var done = false
                                        private fun route(url: String?) {
                                            if (done || url.isNullOrBlank() || url == "about:blank") return
                                            done = true
                                            if (isInternalHost(kind, hostOf(url))) view?.loadUrl(url) else openExternal(url)
                                            temp.post {
                                                try {
                                                    temp.stopLoading()
                                                    temp.destroy()
                                                } catch (_: Exception) {
                                                }
                                            }
                                        }

                                        override fun shouldOverrideUrlLoading(v: WebView?, request: WebResourceRequest?): Boolean {
                                            route(request?.url?.toString())
                                            return true
                                        }

                                        override fun onPageStarted(v: WebView?, url: String?, favicon: Bitmap?) {
                                            route(url)
                                        }
                                    }
                                    transport.webView = temp
                                    msg.sendToTarget()
                                    return true
                                }
                            }

    BackHandler {
        val wv = webView
        if (isWhatsApp && WaCallHolder.popup != null && WaCallHolder.shown) {
            closeCallWindow()
        } else if (wv == null) {
            onMinimize()
        } else if (isWhatsApp) {
            val now = System.currentTimeMillis()
            // Second Back within 0.7s always leaves, even if the page claims to have handled the first
            if (now - lastHandledBackAt < 700L) {
                onMinimize()
            } else {
                wv.evaluateJavascript("(window.__xenoBack&&window.__xenoBack())||'exit'") { res ->
                    if (res?.contains("handled") == true) {
                        lastHandledBackAt = System.currentTimeMillis()
                    } else if (wv.canGoBack()) {
                        wv.goBack()
                    } else {
                        onMinimize()
                    }
                }
            }
        } else if (wv.canGoBack()) {
            wv.goBack()
        } else {
            onMinimize()
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(if (isWhatsApp) Color(0xFF111B21) else Color.Black)
            .testTag(if (isWhatsApp) "whatsapp_screen" else "instagram_screen")
    ) {
        key(instance.instanceId, reloadKey) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    val existing = CloneWebViewPool.get(instance.instanceId)
                    if (existing != null && reloadKey == 0) {
                        (existing.parent as? ViewGroup)?.removeView(existing)
                        existing.layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        if (!isWhatsApp) existing.onResume()
                        existing.webViewClient = buildClient(ctx, documentStartScripts)
                        existing.webChromeClient = buildChrome(ctx)
                        webView = existing
                        progress = 100
                        existing
                    } else {
                        WebView(ctx).apply {
                            // Must come before anything else touches the WebView
                            applyCloneProfile(this, instance)
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            setLayerType(View.LAYER_TYPE_NONE, null) // let WebView composite on the GPU itself (no offscreen layer)
                            overScrollMode = View.OVER_SCROLL_NEVER
                            isVerticalScrollBarEnabled = false
                            isHorizontalScrollBarEnabled = false
                            setBackgroundColor(if (isWhatsApp) android.graphics.Color.parseColor("#111B21") else android.graphics.Color.BLACK)

                            settings.apply {
                                javaScriptEnabled = true
                                domStorageEnabled = true
                                databaseEnabled = true
                                useWideViewPort = true
                                loadWithOverviewMode = false
                                setSupportZoom(false)
                                builtInZoomControls = false
                                displayZoomControls = false
                                textZoom = 100
                                safeBrowsingEnabled = false
                                mediaPlaybackRequiresUserGesture = false
                                mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                cacheMode = WebSettings.LOAD_DEFAULT
                                allowFileAccess = false
                                allowContentAccess = true
                                javaScriptCanOpenWindowsAutomatically = true
                                setSupportMultipleWindows(true)
                                setGeolocationEnabled(false)
                                userAgentString = if (isWhatsApp) desktopUserAgent(ctx) else mobileUserAgent(ctx)
                            }
                            if (isWhatsApp) applyBrowserIdentity(settings, ctx)

                            CookieManager.getInstance().setAcceptCookie(true)
                            CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                            if (documentStartScripts) {
                                try {
                                    WebViewCompat.addDocumentStartJavaScript(this, script, setOf("*"))
                                } catch (_: Throwable) {
                                }
                            }

                            // Keeps the pull-down notification gesture working without stealing the page's scrolling
                            GlobalSwipeDownTracker.attachToWebView(this, disallowParentIntercept = true)

                            // Normal links, data: and blob: files (WhatsApp media, Instagram saves) all land in Downloads
                            PageDownloads.attach(this)
                            setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
                                PageDownloads.handle(ctx, this, url, userAgent, contentDisposition, mimeType)
                            }

                            webViewClient = buildClient(ctx, documentStartScripts)
                            webChromeClient = buildChrome(ctx)

                            val start = if (isWhatsApp) {
                                WA_HOME
                            } else {
                                instance.lastUrl.takeIf { it.startsWith("http") && hostOf(it).endsWith("instagram.com") } ?: IG_HOME
                            }
                            if (isWhatsApp) loadUrl(start, whatsAppHeaders(ctx)) else loadUrl(start)

                            CloneWebViewPool.retain(instance.instanceId, this)
                            webView = this
                        }
                    }
                }
            )
        }

        if (progress in 1..99 && loadError == null) {
            LinearProgressIndicator(
                progress = { progress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp)
                    .align(Alignment.TopCenter),
                color = if (isWhatsApp) Color(0xFF25D366) else Color(0xFFE1306C),
                trackColor = Color.Transparent
            )
        }

        loadError?.let { message ->
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .background(if (isWhatsApp) Color(0xFF111B21) else Color.Black)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = androidx.compose.foundation.layout.Arrangement.Center
            ) {
                Text(
                    text = if (isWhatsApp) "WhatsApp can't load" else "Instagram can't load",
                    color = Color.White,
                    fontSize = 18.sp
                )
                Spacer(Modifier.height(8.dp))
                Text(text = message, color = Color(0xFFB0B0B0), fontSize = 13.sp, textAlign = TextAlign.Center)
                Spacer(Modifier.height(20.dp))
                Button(onClick = {
                    loadError = null
                    progress = 0
                    CloneWebViewPool.destroy(instance.instanceId)
                    reloadKey += 1
                }) { Text("Try again") }
            }
        }

        if (isWhatsApp) {
            WaCallHolder.popup?.let { pv ->
                if (WaCallHolder.shown) {
                    Box(modifier = Modifier.fillMaxSize().background(Color(0xFF111B21))) {
                        AndroidView(
                            modifier = Modifier.fillMaxSize(),
                            factory = {
                                (pv.parent as? ViewGroup)?.removeView(pv)
                                pv
                            }
                        )
                    }
                }
            }
        }

        diagnostics?.let { report ->
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { diagnostics = null },
                title = { Text("Call diagnostics") },
                text = { Text(report, fontSize = 12.sp) },
                confirmButton = { androidx.compose.material3.TextButton(onClick = { diagnostics = null }) { Text("Close") } },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("WhatsApp call diagnostics", report))
                        android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                    }) { Text("Copy") }
                }
            )
        }

        FloatingMenuButton(
            items = listOfNotNull(
                FloatingMenuItem("Home", Icons.Filled.Home) { onMinimize() },
                if (isWhatsApp && WaCallHolder.popup != null && WaCallHolder.shown) {
                    FloatingMenuItem("End call window", Icons.Filled.Close) { closeCallWindow() }
                } else null,
                if (isWhatsApp) {
                    FloatingMenuItem("Call diagnostics", Icons.Filled.Info) {
                        webView?.evaluateJavascript(WHATSAPP_DIAGNOSTICS_JS) { raw ->
                            val page = try {
                                org.json.JSONTokener(raw ?: "").nextValue() as? String ?: (raw ?: "no result")
                            } catch (_: Exception) {
                                raw ?: "no result"
                            }
                            val log = WaCallHolder.consoleText()
                            diagnostics = if (log.isBlank()) page else page + "\n\nRecent console messages:\n" + log
                        }
                    }
                } else null,
                FloatingMenuItem("Refresh", Icons.Filled.Refresh) {
                    loadError = null
                    val wv = webView
                    if (wv == null) {
                        progress = 0
                        CloneWebViewPool.destroy(instance.instanceId)
                        reloadKey += 1
                    } else if (isWhatsApp) {
                        wv.loadUrl(WA_HOME, whatsAppHeaders(context))
                    } else {
                        wv.reload()
                    }
                },
                FloatingMenuItem("Close", Icons.Filled.Close) {
                    closeCallWindow()
                    webView = null
                    CloneWebViewPool.destroy(instance.instanceId)
                    onClose()
                }
            )
        )
    }
}
