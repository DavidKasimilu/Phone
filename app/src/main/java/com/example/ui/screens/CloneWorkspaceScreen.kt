package com.example.ui.screens

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Message
import android.view.View
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.GeolocationPermissions
import android.webkit.JavascriptInterface
import android.webkit.JsResult
import android.webkit.PermissionRequest
import android.webkit.RenderProcessGoneDetail
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebStorage
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cameraswitch
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DesktopMac
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.PhoneInTalk
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import android.content.pm.ActivityInfo
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.data.models.ClonedAppInstance
import com.example.ui.components.AppIconImage
import com.example.ui.components.parseHexColor

/**
 * Retains minimized Clone Space WebViews in memory so that when a clone app is minimized
 * to a floating icon and then tapped to restore, its exact session/scroll/video/chat state
 * is restored instantaneously without reloading.
 */
object CloneWebViewPool {
    private val retainedWebViews = mutableMapOf<String, WebView>()

    fun get(instanceId: String): WebView? = retainedWebViews[instanceId]

    fun retain(instanceId: String, webView: WebView) {
        retainedWebViews[instanceId] = webView
    }

    fun destroy(instanceId: String) {
        val wv = retainedWebViews.remove(instanceId) ?: return
        try {
            wv.keepScreenOn = false
            (wv.parent as? ViewGroup)?.removeView(wv)
            wv.stopLoading()
            wv.destroy()
        } catch (_: Exception) {}
    }
}

// Clones created from release 01 onward get their OWN browser profile (own cookies, storage and login),
// so a second WhatsApp / Instagram clone is a genuinely separate account. Clones that existed before this
// release keep the shared profile so nobody is logged out.
private const val CLONE_PROFILE_START_MS = 1796083200000L

internal fun applyCloneProfile(webView: WebView, instance: ClonedAppInstance) {
    if (instance.createdAt < CLONE_PROFILE_START_MS) return
    try {
        val featureClass = Class.forName("androidx.webkit.WebViewFeature")
        val supported = featureClass
            .getMethod("isFeatureSupported", String::class.java)
            .invoke(null, "MULTI_PROFILE") as? Boolean ?: false
        if (!supported) return
        val profileName = "xeno_" + instance.instanceId.filter { it.isLetterOrDigit() }.take(40)
        Class.forName("androidx.webkit.WebViewCompat")
            .getMethod("setProfile", WebView::class.java, String::class.java)
            .invoke(null, webView, profileName)
    } catch (_: Throwable) {
        // Older WebView without profile support: falls back to the shared profile
    }
}

private const val IG_REELS_PERF_TWEAKS_ENABLED = true

// Chrome major version of this phone's WebView. WhatsApp Web only enables calling for current
// browser versions, so the desktop identity must use the real, current version (not a fixed old one).
@Volatile
private var detectedChromeMajor: String = "131"

private fun initChromeMajor(context: Context) {
    try {
        val ua = android.webkit.WebSettings.getDefaultUserAgent(context)
        Regex("Chrome/(\\d+)\\.").find(ua)?.groupValues?.get(1)?.let { detectedChromeMajor = it }
    } catch (_: Exception) {
    }
}

private val MOBILE_USER_AGENT: String
    get() = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Pro) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$detectedChromeMajor.0.0.0 Mobile Safari/537.36"

private val DESKTOP_USER_AGENT: String
    get() = "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/$detectedChromeMajor.0.0.0 Safari/537.36"

private val WHATSAPP_WEB_HEADERS: Map<String, String>
    get() = mapOf(
        "Sec-CH-UA" to "\"Google Chrome\";v=\"$detectedChromeMajor\", \"Chromium\";v=\"$detectedChromeMajor\", \"Not_A Brand\";v=\"24\"",
        "Sec-CH-UA-Mobile" to "?0",
        "Sec-CH-UA-Platform" to "\"Windows\"",
        "Upgrade-Insecure-Requests" to "1"
    )

/**
 * Configures Android's hardware AudioManager for real-time WebRTC Voice & Video Calls in WhatsApp Web.
 */
@Suppress("DEPRECATION")
internal fun setWhatsAppCallAudioMode(
    context: Context,
    active: Boolean,
    speakerphoneOn: Boolean = true
): AudioFocusRequest? {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return null
    return try {
        if (active) {
            val focusRequest = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_VOICE_COMMUNICATION)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
                AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                    .setAudioAttributes(attrs)
                    .setAcceptsDelayedFocusGain(true)
                    .setOnAudioFocusChangeListener { }
                    .build().also { req ->
                        audioManager.requestAudioFocus(req)
                    }
            } else {
                audioManager.requestAudioFocus(
                    null,
                    AudioManager.STREAM_VOICE_CALL,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT
                )
                null
            }

            audioManager.mode = AudioManager.MODE_IN_COMMUNICATION
            audioManager.isMicrophoneMute = false
            audioManager.isSpeakerphoneOn = speakerphoneOn

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val commDevices = audioManager.availableCommunicationDevices
                val targetDevice = if (speakerphoneOn) {
                    commDevices.firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER }
                } else {
                    commDevices.firstOrNull {
                        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
                                it.type == AudioDeviceInfo.TYPE_BLE_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_WIRED_HEADSET ||
                                it.type == AudioDeviceInfo.TYPE_BUILTIN_EARPIECE
                    }
                }
                if (targetDevice != null) {
                    audioManager.setCommunicationDevice(targetDevice)
                }
            }
            focusRequest
        } else {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                try {
                    audioManager.clearCommunicationDevice()
                } catch (_: Exception) {}
            }
            audioManager.isSpeakerphoneOn = false
            audioManager.mode = AudioManager.MODE_NORMAL
            null
        }
    } catch (_: Exception) {
        null
    }
}

/**
 * Native bridge exposed to WhatsApp Web as `window.XenoCallBridge` so WebRTC voice/video calls
 * can coordinate Android hardware microphone, camera, speakerphone, and runtime permissions.
 */
private class WhatsAppCallJsBridge(
    private val mainHandler: Handler,
    private val onCallStateChanged: (active: Boolean, isVideo: Boolean) -> Unit,
    private val onEnsurePermissions: (needAudio: Boolean, needVideo: Boolean) -> Unit,
    private val checkPermissionsGranted: () -> Boolean,
    private val onMobileChatStateChanged: (isChatOpen: Boolean, chatTitle: String) -> Unit = { _, _ -> }
) {
    @JavascriptInterface
    fun onCallStarted(isVideo: Boolean) {
        mainHandler.post {
            onCallStateChanged(true, isVideo)
        }
    }

    @JavascriptInterface
    fun onCallEnded() {
        mainHandler.post {
            onCallStateChanged(false, false)
        }
    }

    @JavascriptInterface
    fun requestNativeCallPermissions(needAudio: Boolean, needVideo: Boolean) {
        mainHandler.post {
            onEnsurePermissions(needAudio, needVideo)
        }
    }

    @JavascriptInterface
    fun hasNativeCallPermissions(): Boolean {
        return checkPermissionsGranted()
    }

    @JavascriptInterface
    fun onMobileNavStateChanged(isChatOpen: Boolean, chatTitle: String?) {
        mainHandler.post {
            onMobileChatStateChanged(isChatOpen, chatTitle.orEmpty())
        }
    }
}

/**
 * Non-intrusive Facebook Feed, Watch & Reels Video and Smooth Scrolling Helper Engine:
 * Optimizes native touch scrolling, inline Watch/Reels video playback, pre-buffering,
 * stall recovery, and suppresses intrusive "Open in App" banners without breaking
 * Reels vertical swipes or Stories horizontal carousels.
 */
private fun injectFacebookVideoAndScrollHelper(view: WebView?) {
    val js = """
        (function() {
            try {
                // 1. Environment & Page Visibility stabilization so Facebook Watch/Reels never throttle
                if (!window.__xenoFbEnvPatched) {
                    window.__xenoFbEnvPatched = true;
                    try {
                        Object.defineProperty(navigator, 'webdriver', { get: function() { return false; }, configurable: true });
                        Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                        Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
                    } catch(e) {}

                    // Passive wheel optimization only — keep touchstart/touchmove native so Facebook Reels & Stories swipes work smoothly
                    var origAddEventListener = EventTarget.prototype.addEventListener;
                    EventTarget.prototype.addEventListener = function(type, listener, options) {
                        if (type === 'wheel' || type === 'mousewheel') {
                            var newOpts = options;
                            if (typeof options === 'boolean') {
                                newOpts = { capture: options, passive: true };
                            } else if (typeof options === 'object' && options !== null) {
                                if (typeof options.passive === 'undefined') {
                                    newOpts = Object.assign({}, options, { passive: true });
                                }
                            } else if (typeof options === 'undefined') {
                                newOpts = { passive: true };
                            }
                            return origAddEventListener.call(this, type, listener, newOpts);
                        }
                        return origAddEventListener.call(this, type, listener, options);
                    };

                    // Unlock audio on first user tap
                    window.__xenoFbAudioUnlocked = false;
                    document.addEventListener('touchend', function() {
                        window.__xenoFbAudioUnlocked = true;
                    }, { passive: true });
                }

                // Keep the page at phone width (a missing / fixed-width viewport makes items look small or squished)
                try {
                    var fbVp = document.querySelector('meta[name="viewport"]');
                    if (!fbVp && document.head) {
                        fbVp = document.createElement('meta');
                        fbVp.setAttribute('name', 'viewport');
                        document.head.appendChild(fbVp);
                    }
                    if (fbVp) {
                        var fbVpContent = fbVp.getAttribute('content') || '';
                        if (fbVpContent.indexOf('width=device-width') === -1) {
                            fbVp.setAttribute('content', 'width=device-width, initial-scale=1, minimum-scale=1');
                        }
                    }
                } catch(e) {}

                // 2. Clean Smooth Scroll & Non-Destructive App-Banner Suppression CSS
                var styleId = 'xeno-fb-video-smooth-style';
                if (!document.getElementById(styleId) && document.head) {
                    var st = document.createElement('style');
                    st.id = styleId;
                    st.textContent =
                        'html, body { -webkit-overflow-scrolling: touch !important; -webkit-tap-highlight-color: transparent !important; } ' +
                        'div[role="main"], div[role="feed"], div[style*="scroll-snap"] { -webkit-overflow-scrolling: touch !important; } ' +
                        'video { backface-visibility: hidden; -webkit-backface-visibility: hidden; } ' +
                        'div[data-sigil*="m-promo-jewel"], div[id*="smartbanner"], div[data-sigil="m-app-upsell"] { display: none !important; } ' +
                        '::-webkit-scrollbar { width: 0px !important; height: 0px !important; display: none !important; }';
                    document.head.appendChild(st);
                }

                // 3. Facebook Watch & Reels Inline Video Playback, Preload & Off-Screen Pause Optimizer
                if (!window.__xenoFbVideoHelper) {
                    window.__xenoFbVideoHelper = {
                        userPausedMap: new WeakMap(),
                        observedVideos: new WeakSet(),
                        observer: null
                    };

                    if ('IntersectionObserver' in window) {
                        window.__xenoFbVideoHelper.observer = new IntersectionObserver(function(entries) {
                            entries.forEach(function(entry) {
                                var vid = entry.target;
                                if (!vid || vid.tagName !== 'VIDEO') return;
                                if (entry.isIntersecting && entry.intersectionRatio >= 0.65) {
                                    vid.preload = 'auto';
                                    if (vid.paused && !window.__xenoFbVideoHelper.userPausedMap.get(vid)) {
                                        var playPromise = vid.play();
                                        if (playPromise && typeof playPromise.catch === 'function') {
                                            playPromise.catch(function() {
                                                if (!vid.muted) {
                                                    vid.muted = true;
                                                    vid.play().catch(function(){});
                                                }
                                            });
                                        }
                                    }
                                } else if (!entry.isIntersecting && entry.intersectionRatio <= 0.05) {
                                    // Only pause completely off-screen feed videos so active Reels/Watch transitions never stutter
                                    if (!vid.paused) {
                                        try { vid.pause(); } catch(e) {}
                                    }
                                }
                            });
                        }, { threshold: [0.0, 0.05, 0.65] });
                    }
                }

                function optimizeFacebookVideos() {
                    var videos = document.querySelectorAll('video');
                    for (var i = 0; i < videos.length; i++) {
                        var v = videos[i];
                        if (!v.hasAttribute('playsinline')) v.setAttribute('playsinline', '');
                        if (!v.hasAttribute('webkit-playsinline')) v.setAttribute('webkit-playsinline', '');
                        v.playsInline = true;
                        if (!v.preload || v.preload === 'none' || v.preload === 'metadata') {
                            v.preload = 'auto';
                        }

                        if (!window.__xenoFbVideoHelper.observedVideos.has(v)) {
                            window.__xenoFbVideoHelper.observedVideos.add(v);
                            v.addEventListener('click', function() {
                                var self = this;
                                setTimeout(function() {
                                    window.__xenoFbVideoHelper.userPausedMap.set(self, self.paused);
                                }, 100);
                            }, { passive: true });

                            v.addEventListener('stalled', function() {
                                var self = this;
                                if (!self.paused && self.readyState >= 2) {
                                    self.play().catch(function(){});
                                }
                            }, { passive: true });

                            if (window.__xenoFbVideoHelper.observer) {
                                window.__xenoFbVideoHelper.observer.observe(v);
                            }
                        }
                    }

                    // Convert any intent:// links with fallback URLs into direct web links so tapping Reels/videos stays in web player
                    var intentLinks = document.querySelectorAll('a[href^="intent://"]');
                    for (var j = 0; j < intentLinks.length; j++) {
                        var href = intentLinks[j].getAttribute('href') || '';
                        var match = href.match(/S\.browser_fallback_url=([^;]+)/);
                        if (match && match[1]) {
                            try {
                                var decoded = decodeURIComponent(match[1]);
                                if (decoded.indexOf('http') === 0 && decoded.indexOf('play.google.com') === -1) {
                                    intentLinks[j].setAttribute('href', decoded);
                                }
                            } catch(e) {}
                        }
                    }
                }

                optimizeFacebookVideos();

                if (!window.__xenoFbMutationObserver && window.MutationObserver && document.body) {
                    var throttleTimer = null;
                    window.__xenoFbMutationObserver = new MutationObserver(function() {
                        if (throttleTimer) return;
                        throttleTimer = setTimeout(function() {
                            throttleTimer = null;
                            optimizeFacebookVideos();
                        }, 220);
                    });
                    window.__xenoFbMutationObserver.observe(document.body, {
                        childList: true,
                        subtree: true
                    });
                }
            } catch(e) {}
        })();
    """.trimIndent()
    view?.evaluateJavascript(js, null)
}

/**
 * Layout-Safe YouTube Watch, Shorts & Offline Download Helper Engine:
 * - Preserves 100% of YouTube's native mobile (`m.youtube.com`) and desktop (`www.youtube.com`) layout,
 *   sticky player container (`#player-container-id`), watch metadata, comments drawers, and Shorts vertical pager
 *   without injecting destructive CSS or inline `html`/`body` position/overflow overrides.
 * - Unlocks inline HTML5 video playback (`playsinline`) and unmutes audio on user interaction.
 * - Provides in-WebView stream extraction (via `ytInitialPlayerResponse`, `performance.getEntriesByType('resource')`
 *   `googlevideo.com/videoplayback` capture, and same-origin InnerTube `/youtubei/v1/player` resolution)
 *   for reliable offline video downloads.
 */
private fun injectYouTubeAndShortsSmoothHelper(view: WebView?) {
    val js = """
        (function() {
            try {
                // 1. Clean up any legacy layout-breaking CSS or inline style overrides if present
                if (document.documentElement && document.body) {
                    if (!window.__xenoYtLayoutCleanedV3) {
                        window.__xenoYtLayoutCleanedV3 = true;
                        document.documentElement.removeAttribute('data-xeno-yt-mode');
                        document.documentElement.removeAttribute('data-xeno-shorts');
                        document.body.removeAttribute('data-xeno-yt-mode');
                        document.body.removeAttribute('data-xeno-shorts');
                        var propsToRemove = ['overflow-y', 'overflow-x', 'overflow', 'position', 'height', 'min-height', 'top', 'touch-action'];
                        for (var p = 0; p < propsToRemove.length; p++) {
                            try {
                                document.documentElement.style.removeProperty(propsToRemove[p]);
                                document.body.style.removeProperty(propsToRemove[p]);
                            } catch(e) {}
                        }
                    }
                }

                // 2. Browser Environment, Audio Unlock & SPA Route Detection
                if (!window.__xenoYtEnvPatchedV3) {
                    window.__xenoYtEnvPatchedV3 = true;
                    try {
                        Object.defineProperty(navigator, 'webdriver', { get: function() { return false; }, configurable: true });
                        Object.defineProperty(document, 'hidden', { get: function() { return false; }, configurable: true });
                        Object.defineProperty(document, 'visibilityState', { get: function() { return 'visible'; }, configurable: true });
                        Object.defineProperty(document, 'fullscreenEnabled', { get: function() { return true; }, configurable: true });
                        Object.defineProperty(document, 'webkitFullscreenEnabled', { get: function() { return true; }, configurable: true });
                        if (window.HTMLVideoElement) {
                            HTMLVideoElement.prototype.webkitSupportsFullscreen = true;
                        }
                        if (window.screen && window.screen.orientation) {
                            window.screen.orientation.lock = function(mode) {
                                try {
                                    if (window.XenoYtBridge && typeof window.XenoYtBridge.setFullscreen === 'function') {
                                        window.XenoYtBridge.setFullscreen(true);
                                    }
                                } catch(e) {}
                                return Promise.resolve();
                            };
                            window.screen.orientation.unlock = function() {
                                try {
                                    if (window.XenoYtBridge && typeof window.XenoYtBridge.setFullscreen === 'function') {
                                        window.XenoYtBridge.setFullscreen(false);
                                    }
                                } catch(e) {}
                            };
                        }
                    } catch(e) {}

                    // YouTube Fullscreen Video Engine (Native + In-DOM Fullscreen Synchronization)
                    window.__xenoSetYtFullscreenState = function(active) {
                        try {
                            window.__xenoYtIsFullscreen = !!active;
                            if (document.documentElement) {
                                if (active) {
                                    document.documentElement.setAttribute('data-xeno-yt-fs', '1');
                                } else {
                                    document.documentElement.removeAttribute('data-xeno-yt-fs');
                                }
                            }
                            var pill = document.getElementById('xeno-yt-download-pill');
                            if (pill) {
                                pill.style.display = active ? 'none' : (getYouTubePageMode() === 'watch' ? 'flex' : 'none');
                            }
                            if (window.XenoYtBridge && typeof window.XenoYtBridge.setFullscreen === 'function') {
                                window.XenoYtBridge.setFullscreen(!!active);
                            }
                            setTimeout(function() {
                                try { window.dispatchEvent(new Event('resize')); } catch(e) {}
                            }, 60);
                        } catch(e) {}
                    };

                    window.__xenoExitYtFullscreen = function() {
                        try {
                            var wasFs = !!(document.fullscreenElement || document.webkitFullscreenElement || window.__xenoYtIsFullscreen);
                            if (document.fullscreenElement && typeof document.exitFullscreen === 'function') {
                                document.exitFullscreen().catch(function(){});
                            } else if (document.webkitFullscreenElement && typeof document.webkitExitFullscreen === 'function') {
                                document.webkitExitFullscreen();
                            }
                            window.__xenoSetYtFullscreenState(false);
                            return wasFs;
                        } catch(e) {
                            window.__xenoSetYtFullscreenState(false);
                            return false;
                        }
                    };

                    var onNativeFsChange = function() {
                        var fsEl = document.fullscreenElement || document.webkitFullscreenElement;
                        window.__xenoSetYtFullscreenState(!!fsEl);
                    };
                    document.addEventListener('fullscreenchange', onNativeFsChange, false);
                    document.addEventListener('webkitfullscreenchange', onNativeFsChange, false);

                    // Intercept clicks on YouTube's fullscreen button so tapping the fullscreen icon always enters/exits full screen
                    document.addEventListener('click', function(ev) {
                        try {
                            var t = ev && ev.target;
                            if (!t || typeof t.closest !== 'function') return;
                            var fsBtn = t.closest(
                                '.fullscreen-icon, ' +
                                '.ytp-fullscreen-button, ' +
                                'button[aria-label*="Full screen" i], ' +
                                'button[aria-label*="fullscreen" i], ' +
                                'button[aria-label*="Exit full screen" i], ' +
                                'ytm-custom-control .player-controls-bottom .icon-button[aria-label*="full" i]'
                            );
                            if (!fsBtn) {
                                // Also check if the clicked button contains a fullscreen icon class or path
                                var btnCandidate = t.closest('button, [role="button"], .icon-button');
                                if (btnCandidate && btnCandidate.closest('#movie_player, #player-container-id, .html5-video-player, ytm-custom-control')) {
                                    var label = (btnCandidate.getAttribute('aria-label') || btnCandidate.getAttribute('title') || '').toLowerCase();
                                    var cls = (btnCandidate.className && typeof btnCandidate.className === 'string') ? btnCandidate.className.toLowerCase() : '';
                                    if (label.indexOf('full screen') !== -1 || label.indexOf('fullscreen') !== -1 || cls.indexOf('fullscreen') !== -1 || btnCandidate.querySelector('.fullscreen-icon')) {
                                        fsBtn = btnCandidate;
                                    }
                                }
                            }
                            if (!fsBtn) return;

                            var currentlyFs = !!(
                                document.fullscreenElement ||
                                document.webkitFullscreenElement ||
                                window.__xenoYtIsFullscreen ||
                                (document.documentElement && document.documentElement.getAttribute('data-xeno-yt-fs') === '1')
                            );

                            setTimeout(function() {
                                var nativeFsNow = !!(document.fullscreenElement || document.webkitFullscreenElement);
                                if (currentlyFs) {
                                    // User tapped fullscreen icon to EXIT fullscreen
                                    if (nativeFsNow) {
                                        if (typeof document.exitFullscreen === 'function') {
                                            document.exitFullscreen().catch(function(){});
                                        } else if (typeof document.webkitExitFullscreen === 'function') {
                                            document.webkitExitFullscreen();
                                        }
                                    }
                                    window.__xenoSetYtFullscreenState(false);
                                } else {
                                    // User tapped fullscreen icon to ENTER fullscreen
                                    window.__xenoSetYtFullscreenState(true);
                                    if (!nativeFsNow) {
                                        var playerTarget = document.getElementById('movie_player') ||
                                                           document.getElementById('player-container-id') ||
                                                           document.querySelector('.html5-video-player') ||
                                                           document.querySelector('video');
                                        if (playerTarget) {
                                            try {
                                                if (typeof playerTarget.requestFullscreen === 'function') {
                                                    var p = playerTarget.requestFullscreen();
                                                    if (p && typeof p.catch === 'function') p.catch(function(){});
                                                } else if (typeof playerTarget.webkitRequestFullscreen === 'function') {
                                                    playerTarget.webkitRequestFullscreen();
                                                }
                                            } catch(e) {}
                                        }
                                    }
                                }
                            }, 50);
                        } catch(e) {}
                    }, true);

                    // Unlock YouTube & Shorts audio on first user interaction
                    window.__xenoYtAudioUnlocked = false;
                    var unlockYtAudio = function() {
                        window.__xenoYtAudioUnlocked = true;
                        try {
                            var mp = document.getElementById('movie_player');
                            if (mp && typeof mp.unMute === 'function') {
                                mp.unMute();
                                if (typeof mp.setVolume === 'function') mp.setVolume(100);
                            }
                            var sp = document.getElementById('shorts-player');
                            if (sp && typeof sp.unMute === 'function') {
                                sp.unMute();
                                if (typeof sp.setVolume === 'function') sp.setVolume(100);
                            }
                            var unmuteBtn = document.querySelector('.ytp-unmute, button[aria-label*="Tap to unmute"], button[aria-label*="Unmute"]');
                            if (unmuteBtn && unmuteBtn.offsetParent !== null) {
                                unmuteBtn.click();
                            }
                        } catch(e) {}
                    };
                    document.addEventListener('touchstart', unlockYtAudio, { passive: true, once: true });
                    document.addEventListener('touchend', unlockYtAudio, { passive: true, once: true });
                    document.addEventListener('click', unlockYtAudio, { passive: true, once: true });

                    // Hook SPA History navigation so the floating Download button updates immediately
                    var origPushState = history.pushState;
                    var origReplaceState = history.replaceState;
                    history.pushState = function() {
                        var ret = origPushState.apply(this, arguments);
                        if (window.__xenoYtIsFullscreen) window.__xenoSetYtFullscreenState(false);
                        if (window.__xenoRunYtOptimizer) {
                            setTimeout(window.__xenoRunYtOptimizer, 60);
                            setTimeout(window.__xenoRunYtOptimizer, 350);
                        }
                        return ret;
                    };
                    history.replaceState = function() {
                        var ret = origReplaceState.apply(this, arguments);
                        if (window.__xenoRunYtOptimizer) {
                            setTimeout(window.__xenoRunYtOptimizer, 60);
                            setTimeout(window.__xenoRunYtOptimizer, 350);
                        }
                        return ret;
                    };
                    window.addEventListener('popstate', function() {
                        if (window.__xenoYtIsFullscreen) window.__xenoSetYtFullscreenState(false);
                        if (window.__xenoRunYtOptimizer) {
                            setTimeout(window.__xenoRunYtOptimizer, 60);
                            setTimeout(window.__xenoRunYtOptimizer, 350);
                        }
                    });
                }

                // 3. Minimal CSS: Suppress promo banners & provide full-bleed landscape layout when in fullscreen mode
                var styleId = 'xeno-yt-shorts-smooth-style';
                var styleEl = document.getElementById(styleId);
                if (!styleEl && (document.head || document.documentElement)) {
                    styleEl = document.createElement('style');
                    styleEl.id = styleId;
                    (document.head || document.documentElement).appendChild(styleEl);
                }
                if (styleEl && !styleEl.__xenoCleanLayoutV4) {
                    styleEl.__xenoCleanLayoutV4 = true;
                    styleEl.textContent =
                        'ytm-mealbar-promo-renderer, ytm-app-banner, .mealbar-promo-renderer, ' +
                        'ytm-statement-banner-renderer { ' +
                        '  display: none !important; pointer-events: none !important; ' +
                        '} ' +
                        'html[data-xeno-yt-fs="1"], html[data-xeno-yt-fs="1"] body { ' +
                        '  overflow: hidden !important; background: #000 !important; width: 100vw !important; height: 100vh !important; margin: 0 !important; padding: 0 !important; ' +
                        '} ' +
                        'html[data-xeno-yt-fs="1"] ytm-mobile-topbar-renderer, ' +
                        'html[data-xeno-yt-fs="1"] ytm-pivot-bar-renderer, ' +
                        'html[data-xeno-yt-fs="1"] #header-bar, ' +
                        'html[data-xeno-yt-fs="1"] #xeno-yt-download-pill, ' +
                        'html[data-xeno-yt-fs="1"] .watch-below-the-player { ' +
                        '  display: none !important; ' +
                        '} ' +
                        'html[data-xeno-yt-fs="1"] #player-container-id, ' +
                        'html[data-xeno-yt-fs="1"] #player, ' +
                        'html[data-xeno-yt-fs="1"] #movie_player, ' +
                        'html[data-xeno-yt-fs="1"] .html5-video-player { ' +
                        '  position: fixed !important; inset: 0 !important; top: 0 !important; left: 0 !important; right: 0 !important; bottom: 0 !important; ' +
                        '  width: 100vw !important; max-width: 100vw !important; height: 100vh !important; max-height: 100vh !important; ' +
                        '  z-index: 2147483645 !important; background: #000 !important; margin: 0 !important; padding: 0 !important; ' +
                        '} ' +
                        'html[data-xeno-yt-fs="1"] .html5-video-container, ' +
                        'html[data-xeno-yt-fs="1"] video.html5-main-video, ' +
                        'html[data-xeno-yt-fs="1"] #movie_player video { ' +
                        '  width: 100vw !important; height: 100vh !important; max-width: 100vw !important; max-height: 100vh !important; ' +
                        '  left: 0 !important; top: 0 !important; object-fit: contain !important; ' +
                        '}';
                }

                function getYouTubePageMode() {
                    var path = (window.location.pathname || '').toLowerCase();
                    var search = (window.location.search || '').toLowerCase();
                    var href = (window.location.href || '').toLowerCase();
                    if (path.indexOf('/shorts') === 0 || path.indexOf('/shorts/') !== -1 || href.indexOf('/shorts/') !== -1) {
                        return 'shorts';
                    }
                    var shortsDom = document.querySelector('ytm-shorts, ytd-shorts, #shorts-container');
                    if (shortsDom && shortsDom.offsetParent !== null && path.indexOf('/watch') === -1 && search.indexOf('v=') === -1) {
                        return 'shorts';
                    }
                    if (path.indexOf('/watch') === 0 || path.indexOf('/watch') !== -1 || (search.indexOf('v=') !== -1 && path.indexOf('/results') === -1)) {
                        return 'watch';
                    }
                    return 'home';
                }

                function isMuxedVideoWithSoundUrl(url) {
                    if (!url || typeof url !== 'string') return false;
                    if (url.indexOf('|||') !== -1) return true;
                    return url.indexOf('itag=18&') !== -1 ||
                           url.indexOf('itag=22&') !== -1 ||
                           url.indexOf('itag=37&') !== -1 ||
                           url.indexOf('itag=59&') !== -1 ||
                           url.indexOf('itag=78&') !== -1 ||
                           /([?&])itag=(18|22|37|59|78)$/.test(url);
                }

                function sanitizeVideoPlaybackUrl(rawUrl) {
                    if (!rawUrl || rawUrl.indexOf('http') !== 0) return '';
                    if (rawUrl.indexOf('googlevideo.com/videoplayback') === -1) return rawUrl;
                    if (rawUrl.indexOf('ump=1') !== -1 || rawUrl.indexOf('sabr=1') !== -1) return '';
                    return rawUrl
                        .replace(/([?&])range=[^&]+/g, '$1')
                        .replace(/([?&])rn=[^&]+/g, '$1')
                        .replace(/([?&])rbuf=[^&]+/g, '$1')
                        .replace(/\?&/g, '?')
                        .replace(/&+/g, '&')
                        .replace(/[&?]$/, '');
                }

                function extractBestStreamFromStreamingData(sd) {
                    if (!sd) return '';
                    var fmts = sd.formats || [];
                    var bestProg = '';
                    for (var i = 0; i < fmts.length; i++) {
                        var f = fmts[i];
                        if (f && f.url && f.url.indexOf('http') === 0 && f.url.indexOf('ump=1') === -1 && f.url.indexOf('sabr=1') === -1) {
                            if (f.itag === 18 || f.itag === 22) {
                                return f.url;
                            }
                            if (!bestProg) bestProg = f.url;
                        }
                    }
                    if (bestProg) return bestProg;

                    var adaptive = sd.adaptiveFormats || [];
                    var bestVid = '';
                    var bestAud = '';
                    for (var j = 0; j < adaptive.length; j++) {
                        var af = adaptive[j];
                        if (!af || !af.url || af.url.indexOf('http') !== 0 || af.url.indexOf('ump=1') !== -1 || af.url.indexOf('sabr=1') !== -1) continue;
                        var mime = (af.mimeType || '').toLowerCase();
                        if (mime.indexOf('video/mp4') === 0) {
                            if (af.itag === 134 || af.itag === 135 || af.itag === 136 || !bestVid) {
                                bestVid = af.url;
                                if (af.itag === 134) break;
                            }
                        }
                    }
                    for (var k = 0; k < adaptive.length; k++) {
                        var audF = adaptive[k];
                        if (!audF || !audF.url || audF.url.indexOf('http') !== 0 || audF.url.indexOf('ump=1') !== -1 || audF.url.indexOf('sabr=1') !== -1) continue;
                        var aMime = (audF.mimeType || '').toLowerCase();
                        if (aMime.indexOf('audio/mp4') === 0) {
                            bestAud = audF.url;
                            if (audF.itag === 140) break;
                        }
                    }
                    if (bestVid && bestAud) return bestVid + '|||' + bestAud;
                    if (bestVid) return bestVid;
                    return '';
                }

                function extractStreamFromPerformanceEntries() {
                    try {
                        if (!window.performance || typeof window.performance.getEntriesByType !== 'function') return '';
                        var entries = window.performance.getEntriesByType('resource') || [];
                        var progUrl = '';
                        var vidUrl = '';
                        var audUrl = '';
                        for (var i = entries.length - 1; i >= 0; i--) {
                            var u = entries[i] && entries[i].name ? entries[i].name : '';
                            if (u.indexOf('googlevideo.com/videoplayback') === -1) continue;
                            if (u.indexOf('ump=1') !== -1 || u.indexOf('sabr=1') !== -1 || u.indexOf('mime=text') !== -1) continue;
                            var clean = sanitizeVideoPlaybackUrl(u);
                            if (!clean) continue;
                            if (isMuxedVideoWithSoundUrl(clean)) {
                                progUrl = clean;
                                break;
                            }
                            if (!vidUrl && (clean.indexOf('mime=video%2Fmp4') !== -1 || clean.indexOf('mime=video/mp4') !== -1)) {
                                vidUrl = clean;
                            }
                            if (!audUrl && (clean.indexOf('mime=audio%2Fmp4') !== -1 || clean.indexOf('mime=audio/mp4') !== -1 || clean.indexOf('itag=140&') !== -1 || clean.indexOf('itag=139&') !== -1 || clean.indexOf('itag=141&') !== -1)) {
                                audUrl = clean;
                            }
                        }
                        if (progUrl) return progUrl;
                        if (vidUrl && audUrl) return vidUrl + '|||' + audUrl;
                        if (vidUrl) return vidUrl;
                    } catch(e) {}
                    return '';
                }

                function forwardSessionHints() {
                    try {
                        if (!window.XenoYtBridge || typeof window.XenoYtBridge.setSessionHints !== 'function') return;
                        var vData = '';
                        var stsVal = '';
                        if (window.ytcfg && typeof window.ytcfg.get === 'function') {
                            vData = String(window.ytcfg.get('VISITOR_DATA') || '');
                            stsVal = String(window.ytcfg.get('STS') || '');
                            if (!vData) {
                                var innCtx = window.ytcfg.get('INNERTUBE_CONTEXT');
                                if (innCtx && innCtx.client && innCtx.client.visitorData) {
                                    vData = String(innCtx.client.visitorData);
                                }
                            }
                        }
                        if (vData || stsVal) {
                            window.XenoYtBridge.setSessionHints(vData, stsVal);
                        }
                    } catch(e) {}
                }

                function extractActiveYouTubeMetadata() {
                    forwardSessionHints();
                    var m = getYouTubePageMode();
                    if (m === 'shorts') {
                        return {
                            videoId: '',
                            title: '',
                            author: '',
                            durationSec: '0',
                            directStreamUrl: ''
                        };
                    }
                    var rawId = '';
                    if (m === 'watch') {
                        try {
                            rawId = (new URLSearchParams(window.location.search)).get('v') || '';
                        } catch(e) {}
                    }

                    var pEl = document.getElementById('movie_player') ||
                              document.querySelector('.html5-video-player');
                    var pr = null;
                    try {
                        if (pEl && typeof pEl.getPlayerResponse === 'function') {
                            pr = pEl.getPlayerResponse();
                        }
                    } catch(e) {}
                    if ((!pr || !pr.videoDetails || (rawId && pr.videoDetails.videoId !== rawId)) && window.__xenoLatestPlayerResponse) {
                        var lpr = window.__xenoLatestPlayerResponse;
                        if (lpr && lpr.videoDetails && (!rawId || lpr.videoDetails.videoId === rawId)) {
                            pr = lpr;
                        }
                    }
                    if (!pr && window.ytInitialPlayerResponse) {
                        var ipr = window.ytInitialPlayerResponse;
                        if (ipr && ipr.videoDetails && (!rawId || ipr.videoDetails.videoId === rawId)) {
                            pr = ipr;
                        }
                    }

                    var vDetails = (pr && pr.videoDetails) ? pr.videoDetails : null;
                    if (vDetails && vDetails.videoId && (!rawId || vDetails.videoId === rawId)) {
                        rawId = vDetails.videoId;
                    }
                    if (!rawId && pEl && typeof pEl.getVideoData === 'function') {
                        try {
                            var vd = pEl.getVideoData();
                            if (vd && vd.video_id) rawId = vd.video_id;
                        } catch(e) {}
                    }

                    var title = '';
                    var author = '';
                    var durationSec = 0;

                    if (vDetails && vDetails.videoId === rawId) {
                        title = vDetails.title || '';
                        author = vDetails.author || '';
                        durationSec = parseInt(vDetails.lengthSeconds || '0', 10) || 0;
                    }
                    if (pEl && typeof pEl.getVideoData === 'function') {
                        try {
                            var vd2 = pEl.getVideoData();
                            if (vd2 && (!rawId || vd2.video_id === rawId)) {
                                if (!title && vd2.title) title = vd2.title;
                                if (!author && vd2.author) author = vd2.author;
                            }
                        } catch(e) {}
                    }
                    if (!title) {
                        var domTitleEl = document.querySelector(
                            '.slim-video-metadata-header .slim-video-information-title, ' +
                            'ytm-slim-video-metadata-section-renderer h2, ' +
                            'h1.title'
                        );
                        if (domTitleEl && domTitleEl.textContent) {
                            title = domTitleEl.textContent.trim();
                        } else if (document.title) {
                            title = document.title.replace(/\s*-\s*YouTube$/i, '').trim();
                        }
                    }
                    if (!author) {
                        var domAuthorEl = document.querySelector(
                            'ytm-slim-owner-renderer .slim-owner-icon-and-title a, ' +
                            '.slim-owner-channel-name'
                        );
                        if (domAuthorEl && domAuthorEl.textContent) {
                            author = domAuthorEl.textContent.trim();
                        }
                    }
                    if (!durationSec) {
                        try {
                            if (pEl && typeof pEl.getDuration === 'function') {
                                durationSec = Math.round(pEl.getDuration() || 0);
                            }
                        } catch(e) {}
                    }
                    if (!durationSec) {
                        var activeVid = document.querySelector('video');
                        if (activeVid && activeVid.duration && isFinite(activeVid.duration)) {
                            durationSec = Math.round(activeVid.duration);
                        }
                    }

                    var directStream = '';
                    // 1. Check active <video> element currentSrc first if it is a direct HTTP(S) MP4 URL
                    var domVid = document.querySelector('video');
                    if (domVid) {
                        var src = domVid.currentSrc || domVid.src || '';
                        if ((src.indexOf('http://') === 0 || src.indexOf('https://') === 0) && src.indexOf('ump=1') === -1 && src.indexOf('sabr=1') === -1) {
                            var cleanDomSrc = sanitizeVideoPlaybackUrl(src);
                            if (cleanDomSrc) directStream = cleanDomSrc;
                        }
                    }
                    // 2. Check playerResponse streamingData if it matches current videoId
                    try {
                        if ((!directStream || !isMuxedVideoWithSoundUrl(directStream)) && pr && pr.streamingData && vDetails && vDetails.videoId === rawId) {
                            var sdStream = extractBestStreamFromStreamingData(pr.streamingData);
                            if (sdStream) directStream = sdStream;
                        }
                    } catch(e) {}
                    // 3. Check performance resource entries for non-UMP MP4 streams
                    if (!directStream || !isMuxedVideoWithSoundUrl(directStream)) {
                        var perfStream = extractStreamFromPerformanceEntries();
                        if (perfStream && (isMuxedVideoWithSoundUrl(perfStream) || !directStream)) {
                            directStream = perfStream;
                        }
                    }

                    return {
                        videoId: rawId || '',
                        title: title || 'YouTube Video',
                        author: author || 'YouTube',
                        durationSec: String(durationSec || 0),
                        directStreamUrl: directStream || ''
                    };
                }

                window.__xenoTriggerYtDownload = function() {
                    if (getYouTubePageMode() === 'shorts') {
                        return false;
                    }
                    var meta = extractActiveYouTubeMetadata();
                    if (!meta.videoId) {
                        return false;
                    }
                    if (!window.XenoYtBridge || typeof window.XenoYtBridge.downloadVideo !== 'function') {
                        return false;
                    }

                    if (typeof window.__xenoResolveVideoWithSoundStream === 'function') {
                        return window.__xenoResolveVideoWithSoundStream(meta);
                    }

                    window.XenoYtBridge.downloadVideo(
                        meta.videoId,
                        meta.title,
                        meta.author,
                        meta.durationSec,
                        meta.directStreamUrl || ''
                    );
                    return true;
                };

                function renderCircularDownloadButtonState(btn, prog, isSaved) {
                    if (!btn) return;
                    var stateKey = (prog >= 0) ? ('p:' + prog) : (isSaved ? 'saved' : 'idle');
                    if (btn.getAttribute('data-xeno-dl-state') === stateKey) return;
                    btn.setAttribute('data-xeno-dl-state', stateKey);
                    if (prog >= 0) {
                        var pct = Math.max(1, Math.min(100, prog));
                        btn.style.border = '0';
                        btn.style.background = 'conic-gradient(#FF0000 ' + (pct * 3.6) + 'deg, rgba(255,255,255,0.25) 0deg)';
                        btn.title = 'Downloading ' + pct + '%';
                        btn.setAttribute('aria-label', 'Downloading ' + pct + '%');
                        btn.innerHTML =
                            '<span style="width:38px;height:38px;border-radius:50%;background:#141414;display:flex;align-items:center;justify-content:center;' +
                            'font-size:11px;font-weight:700;color:#FFFFFF;line-height:1;letter-spacing:-0.3px;">' +
                            pct + '%</span>';
                    } else if (isSaved) {
                        btn.style.border = '2px solid #2BA640';
                        btn.style.background = 'rgba(20,38,24,0.95)';
                        btn.title = 'Downloaded (Tap to open Offline Videos)';
                        btn.setAttribute('aria-label', 'Downloaded Offline');
                        btn.innerHTML =
                            '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#2BA640" stroke-width="2.5" stroke-linecap="round" stroke-linejoin="round">' +
                            '<polyline points="20 6 9 17 4 12"></polyline>' +
                            '</svg>';
                    } else {
                        btn.style.border = '2px solid #FF0000';
                        btn.style.background = 'rgba(15,15,15,0.95)';
                        btn.title = 'Download Video';
                        btn.setAttribute('aria-label', 'Download Video');
                        btn.innerHTML =
                            '<svg width="22" height="22" viewBox="0 0 24 24" fill="none" stroke="#FFFFFF" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round">' +
                            '<path d="M12 3v12"></path>' +
                            '<polyline points="7 10 12 15 17 10"></polyline>' +
                            '<path d="M5 20h14"></path>' +
                            '</svg>';
                    }
                }

                // Starts the download of the video that is open right now (never on Shorts).
                // Uses the rich metadata path first and falls back to the video id in the URL.
                function xenoStartYtDownloadFromPill(pill) {
                    if (getYouTubePageMode() === 'shorts') return;
                    var started = false;
                    try { started = !!window.__xenoTriggerYtDownload(); } catch(e) {}
                    if (!started) {
                        var fid = '';
                        try { fid = new URLSearchParams(window.location.search).get('v') || ''; } catch(e) {}
                        if (!fid) {
                            var mm = (window.location.pathname || '').match(/\/(?:embed|live|v)\/([\w-]{6,})/);
                            if (mm) fid = mm[1];
                        }
                        if (fid && window.XenoYtBridge && typeof window.XenoYtBridge.downloadVideo === 'function') {
                            try {
                                if (typeof window.XenoYtBridge.setSessionHints === 'function' && window.ytcfg && typeof window.ytcfg.get === 'function') {
                                    window.XenoYtBridge.setSessionHints(String(window.ytcfg.get('VISITOR_DATA') || ''), String(window.ytcfg.get('STS') || ''));
                                }
                            } catch(e) {}
                            var t = (document.title || 'YouTube Video').replace(/\s*-\s*YouTube/i, '').trim();
                            window.XenoYtBridge.downloadVideo(fid, t || 'YouTube Video', 'YouTube', '0', '');
                            started = true;
                        }
                    }
                    if (started) {
                        renderCircularDownloadButtonState(pill, 2, false);
                    } else {
                        renderCircularDownloadButtonState(pill, -1, false);
                    }
                }

                function optimizeYouTubeAndShorts() {
                    var mode = getYouTubePageMode();
                    if (document.documentElement) {
                        document.documentElement.setAttribute('data-xeno-yt-page', mode);
                    }
                    if (window.__xenoLastReportedYtMode !== mode) {
                        window.__xenoLastReportedYtMode = mode;
                        try {
                            if (window.XenoYtBridge && typeof window.XenoYtBridge.onYoutubePageModeChanged === 'function') {
                                window.XenoYtBridge.onYoutubePageModeChanged(mode);
                            }
                        } catch(e) {}
                    }

                    // Ensure inline video playback without altering YouTube layout or forcing play/pause loops
                    var videos = document.querySelectorAll('video');
                    for (var i = 0; i < videos.length; i++) {
                        var v = videos[i];
                        if (!v.hasAttribute('playsinline')) v.setAttribute('playsinline', 'true');
                        if (!v.hasAttribute('webkit-playsinline')) v.setAttribute('webkit-playsinline', 'true');
                        v.playsInline = true;
                    }

                    // Intercept /feed/downloads navigation to open the Clone Space Offline Library
                    var pathLower = (window.location.pathname || '').toLowerCase();
                    if (pathLower.indexOf('/feed/downloads') === 0 && window.XenoYtBridge && typeof window.XenoYtBridge.openOfflineDownloads === 'function') {
                        window.XenoYtBridge.openOfflineDownloads();
                    }

                    // Inject or update the small circular Download Icon Button ONLY on Watch pages (strictly hidden on Shorts!)
                    var pillId = 'xeno-yt-download-pill';
                    var existingPill = document.getElementById(pillId);
                    if (mode === 'watch') {
                        if (!existingPill && document.body) {
                            existingPill = document.createElement('button');
                            existingPill.id = pillId;
                            existingPill.type = 'button';
                            existingPill.style.cssText =
                                'position:fixed; right:14px; bottom:64px; width:46px; height:46px; ' +
                                'z-index:2147483640; display:flex; align-items:center; justify-content:center; ' +
                                'background:rgba(15,15,15,0.95); color:#ffffff; border:2px solid #FF0000; ' +
                                'border-radius:50%; padding:0; font-family:Roboto,sans-serif; ' +
                                'box-shadow:0 4px 12px rgba(0,0,0,0.5); cursor:pointer; ' +
                                '-webkit-tap-highlight-color:transparent; transition:transform 0.15s ease, border-color 0.2s ease;';
                            var xenoLastPillTap = 0;
                            var xenoPillHandler = function(ev) {
                                ev.stopPropagation();
                                ev.preventDefault();
                                var nowTap = Date.now();
                                if (nowTap - xenoLastPillTap < 700) return;
                                xenoLastPillTap = nowTap;
                                if (getYouTubePageMode() === 'shorts') return;
                                var curMeta = extractActiveYouTubeMetadata();
                                var curId = curMeta.videoId;
                                if (!curId) {
                                    try { curId = new URLSearchParams(window.location.search).get('v') || ''; } catch(e) {}
                                }
                                try {
                                    if (curId && window.XenoYtBridge) {
                                        if (typeof window.XenoYtBridge.isDownloaded === 'function' && window.XenoYtBridge.isDownloaded(curId)) {
                                            window.XenoYtBridge.openOfflineDownloads();
                                            return;
                                        }
                                        if (typeof window.XenoYtBridge.getProgress === 'function' && window.XenoYtBridge.getProgress(curId) >= 0) {
                                            return;
                                        }
                                    }
                                } catch(e) {}
                                xenoStartYtDownloadFromPill(existingPill);
                            };
                            existingPill.addEventListener('click', xenoPillHandler);
                            existingPill.addEventListener('touchend', xenoPillHandler, { passive: false });
                            document.body.appendChild(existingPill);
                        }
                        if (existingPill) {
                            var isFsNow = !!(window.__xenoYtIsFullscreen || document.fullscreenElement || document.webkitFullscreenElement);
                            existingPill.style.width = '46px';
                            existingPill.style.height = '46px';
                            existingPill.style.borderRadius = '50%';
                            existingPill.style.padding = '0';
                            existingPill.style.bottom = '64px';
                            existingPill.style.display = isFsNow ? 'none' : 'flex';
                            var curIdCheck = extractActiveYouTubeMetadata().videoId;
                            var prog = -1;
                            var isSaved = false;
                            try {
                                if (curIdCheck && window.XenoYtBridge) {
                                    prog = window.XenoYtBridge.getProgress(curIdCheck);
                                    isSaved = window.XenoYtBridge.isDownloaded(curIdCheck);
                                }
                            } catch(e) {}
                            renderCircularDownloadButtonState(existingPill, prog, isSaved);
                        }
                    } else if (existingPill) {
                        existingPill.style.display = 'none';
                    }
                }

                window.__xenoRunYtOptimizer = optimizeYouTubeAndShorts;
                optimizeYouTubeAndShorts();

                if (!window.__xenoYtProgressTimer) {
                    window.__xenoYtProgressTimer = setInterval(function() {
                        try {
                            if (getYouTubePageMode() === 'watch') {
                                optimizeYouTubeAndShorts();
                            }
                        } catch(e) {}
                    }, 500);
                }

                if (!window.__xenoYtMutationObserver && window.MutationObserver && document.body) {
                    var throttleTimer = null;
                    window.__xenoYtMutationObserver = new MutationObserver(function() {
                        if (throttleTimer) return;
                        throttleTimer = setTimeout(function() {
                            throttleTimer = null;
                            optimizeYouTubeAndShorts();
                        }, 300);
                    });
                    window.__xenoYtMutationObserver.observe(document.body, {
                        childList: true,
                        subtree: true
                    });
                }
            } catch(e) {}
        })();
    """.trimIndent()
    view?.evaluateJavascript(js, null)
    injectYouTubeDownloadWithSoundAndShortsGuardHelper(view)
}

/**
 * Dedicated YouTube Video-With-Sound Download & Shorts Button Guard Helper:
 * 1. Captures fresh `/youtubei/v1/player` responses during SPA navigation and forwards
 *    `visitorData` / `sts` session hints to `YouTubeOfflineRepository` so native InnerTube
 *    requests resolve muxed MP4 (`itag=18` / `itag=22`) or adaptive video+audio streams reliably.
 * 2. Strictly hides the Download Video button whenever the user is watching YouTube Shorts
 *    (`/shorts/...` or active Shorts player).
 */
private fun injectYouTubeDownloadWithSoundAndShortsGuardHelper(view: WebView?) {
    val js = """
        (function() {
            try {
                // 1. CSS Guard: Force-hide the floating circular download button whenever on YouTube Shorts or Home
                var guardStyleId = 'xeno-yt-shorts-download-guard-style';
                var guardStyleEl = document.getElementById(guardStyleId);
                if (!guardStyleEl && (document.head || document.documentElement)) {
                    guardStyleEl = document.createElement('style');
                    guardStyleEl.id = guardStyleId;
                    (document.head || document.documentElement).appendChild(guardStyleEl);
                }
                if (guardStyleEl && !guardStyleEl.__xenoApplied) {
                    guardStyleEl.__xenoApplied = true;
                    guardStyleEl.textContent =
                        'html[data-xeno-yt-page="shorts"] #xeno-yt-download-pill, ' +
                        'html[data-xeno-yt-page="home"] #xeno-yt-download-pill { ' +
                        '  display: none !important; visibility: hidden !important; pointer-events: none !important; opacity: 0 !important; ' +
                        '}';
                }

                // 2. Hook fetch to capture fresh /youtubei/v1/player JSON during SPA video switches
                if (!window.__xenoYtPlayerFetchHooked && window.fetch) {
                    window.__xenoYtPlayerFetchHooked = true;
                    var origFetch = window.fetch;
                    window.fetch = function(input, init) {
                        var urlStr = (typeof input === 'string') ? input : (input && input.url ? input.url : '');
                        var p = origFetch.apply(this, arguments);
                        if (urlStr && urlStr.indexOf('/youtubei/v1/player') !== -1) {
                            p.then(function(resp) {
                                try {
                                    var clone = resp.clone();
                                    clone.json().then(function(data) {
                                        if (data && data.videoDetails && data.videoDetails.videoId) {
                                            window.__xenoLatestPlayerResponse = data;
                                        }
                                    }).catch(function(){});
                                } catch(e) {}
                            }).catch(function(){});
                        }
                        return p;
                    };
                }

                // 3. Dispatch immediately to Android's YouTubeOfflineRepository (which resolves ANDROID_VR / IOS / ANDROID / EMBEDDED streams natively)
                window.__xenoResolveVideoWithSoundStream = function(meta) {
                    if (!meta || !meta.videoId) return false;
                    var pathNow = (window.location.pathname || '').toLowerCase();
                    if (pathNow.indexOf('/shorts') === 0 || pathNow.indexOf('/shorts/') !== -1) {
                        return false;
                    }
                    try {
                        if (window.XenoYtBridge && typeof window.XenoYtBridge.setSessionHints === 'function' && window.ytcfg && typeof window.ytcfg.get === 'function') {
                            var vd = String(window.ytcfg.get('VISITOR_DATA') || '');
                            var sts = String(window.ytcfg.get('STS') || '');
                            if (vd || sts) {
                                window.XenoYtBridge.setSessionHints(vd, sts);
                            }
                        }
                    } catch(e) {}

                    window.XenoYtBridge.downloadVideo(
                        meta.videoId,
                        meta.title || 'YouTube Video',
                        meta.author || 'YouTube',
                        meta.durationSec || '0',
                        meta.directStreamUrl || ''
                    );
                    return true;
                };

                // Immediately enforce Shorts download button hiding if currently on Shorts
                var curPath = (window.location.pathname || '').toLowerCase();
                if (curPath.indexOf('/shorts') === 0 || curPath.indexOf('/shorts/') !== -1) {
                    if (document.documentElement) {
                        document.documentElement.setAttribute('data-xeno-yt-page', 'shorts');
                    }
                    var pill = document.getElementById('xeno-yt-download-pill');
                    if (pill) pill.style.display = 'none';
                    if (window.XenoYtBridge && typeof window.XenoYtBridge.onYoutubePageModeChanged === 'function') {
                        window.XenoYtBridge.onYoutubePageModeChanged('shorts');
                    }
                }
            } catch(e) {}
        })();
    """.trimIndent()
    view?.evaluateJavascript(js, null)
}

/**
 * Dedicated Discord Helper Function (`injectDiscordStabilityAndLoginHelper`) for Clone Space:
 * 1. Preserves `window.localStorage` across Discord's web bundle initialization (Discord deletes
 *    `window.localStorage` during startup; caching and restoring a safe getter ensures authentication
 *    tokens, 2FA sessions, and account switching persist reliably across reloads).
 * 2. Bypasses "Open in Discord App" / "Download Discord for Android" mobile interstitials and
 *    automatically clicks "Continue in browser" if shown.
 * 3. Adapts Discord's login form (`/login`, `/register`) and channel/chat layout (`/channels/...`)
 *    for mobile touch screens when not in full desktop zoom mode — hiding the desktop QR code panel on
 *    narrow screens so email/password/2FA inputs are centered and easy to use, and enabling smooth
 *    horizontal/vertical touch scrolling across servers, channels, and chat history.
 * 4. Polyfills WebRTC permissions, Notifications, and AudioContext unlock for stable voice channels
 *    and real-time Gateway WebSocket messaging.
 */
private fun injectDiscordStabilityAndLoginHelper(view: WebView?, isDesktopMode: Boolean) {
    val mobileAdaptiveFlag = if (isDesktopMode) "false" else "true"
    val js = """
        (function() {
            try {
                // 1. Preserve window.localStorage before Discord's bundle deletes it from window
                if (!window.__xenoDiscordStorageSaved) {
                    window.__xenoDiscordStorageSaved = true;
                    try {
                        var nativeStorage = window.localStorage;
                        if (nativeStorage) {
                            window.__xenoDiscordLocalStorage = nativeStorage;
                            Object.defineProperty(window, 'localStorage', {
                                get: function() { return window.__xenoDiscordLocalStorage; },
                                configurable: true
                            });
                        }
                    } catch(e) {}
                }

                if (!window.__xenoDiscordPolyfilled) {
                    window.__xenoDiscordPolyfilled = true;

                    if (!window.chrome) {
                        window.chrome = { runtime: {}, app: { isInstalled: false } };
                    }

                    // Polyfill Notification API so Discord Gateway & unread alerts never throw
                    if (typeof window.Notification === 'undefined' || window.Notification.permission !== 'granted') {
                        var MockDiscordNotif = function(title, opts) {
                            this.title = title;
                            this.options = opts || {};
                            this.close = function() {};
                        };
                        MockDiscordNotif.permission = 'granted';
                        MockDiscordNotif.requestPermission = function(cb) {
                            if (typeof cb === 'function') cb('granted');
                            return Promise.resolve('granted');
                        };
                        window.Notification = MockDiscordNotif;
                    }

                    // Polyfill navigator.permissions for microphone, camera, and notifications
                    if (navigator.permissions && typeof navigator.permissions.query === 'function') {
                        var origQuery = navigator.permissions.query.bind(navigator.permissions);
                        navigator.permissions.query = function(desc) {
                            var name = (desc && desc.name) ? String(desc.name).toLowerCase() : '';
                            if (name === 'microphone' || name === 'camera' || name === 'notifications' || name === 'speaker-selection') {
                                return Promise.resolve({
                                    name: name,
                                    state: 'granted',
                                    status: 'granted',
                                    onchange: null,
                                    addEventListener: function() {},
                                    removeEventListener: function() {}
                                });
                            }
                            return origQuery(desc).catch(function() {
                                return { state: 'granted', status: 'granted' };
                            });
                        };
                    }

                    // Unlock WebAudio / HTML5 audio on first user tap for Discord message sounds & voice channels
                    var unlockDiscordAudio = function() {
                        try {
                            var AudioCtx = window.AudioContext || window.webkitAudioContext;
                            if (AudioCtx) {
                                if (!window.__xenoDiscordAudioCtx) {
                                    window.__xenoDiscordAudioCtx = new AudioCtx();
                                }
                                if (window.__xenoDiscordAudioCtx.state === 'suspended') {
                                    window.__xenoDiscordAudioCtx.resume();
                                }
                            }
                        } catch(e) {}
                    };
                    document.addEventListener('touchstart', unlockDiscordAudio, { passive: true });
                    document.addEventListener('click', unlockDiscordAudio, { passive: true });
                }

                // 2. Ensure proper viewport meta tag so login inputs and chat UI scale cleanly
                var vp = document.querySelector('meta[name="viewport"]');
                if (!vp && document.head) {
                    vp = document.createElement('meta');
                    vp.name = 'viewport';
                    document.head.appendChild(vp);
                }
                if (vp) {
                    if ($mobileAdaptiveFlag) {
                        vp.setAttribute('content', 'width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no, viewport-fit=cover');
                    } else {
                        vp.setAttribute('content', 'width=1100, initial-scale=0.45, minimum-scale=0.25, maximum-scale=2.0, user-scalable=yes');
                    }
                }

                // 3. Inject responsive CSS for Discord Login, Server Sidebar, Channel List & Chat Scroller
                var styleEl = document.getElementById('__xeno_discord_helper_css');
                if (!styleEl && (document.head || document.documentElement)) {
                    styleEl = document.createElement('style');
                    styleEl.id = '__xeno_discord_helper_css';
                    (document.head || document.documentElement).appendChild(styleEl);
                }
                if (styleEl) {
                    if ($mobileAdaptiveFlag) {
                        styleEl.textContent =
                            'html, body { background-color: #313338 !important; overscroll-behavior: none !important; } ' +
                            /* Hide mobile app download banners & upsell notices */
                            '[class*="downloadApps"], [class*="mobileAppPrompt"], [class*="noticeMobile"], a[href*="play.google.com"], a[href*="itunes.apple.com"] { display: none !important; } ' +
                            /* Optimize Discord Login & Register Box for mobile portrait screens */
                            '[class*="authBox"] { width: 94vw !important; max-width: 440px !important; padding: 20px 16px !important; margin: 12px auto !important; box-sizing: border-box !important; } ' +
                            '[class*="qrLogin"], [class*="verticalSeparator"] { display: none !important; } ' +
                            '[class*="mainLoginContainer"] { width: 100% !important; } ' +
                            /* Smooth touch scrolling inside Discord scrollers, server list, channel list, and chat */
                            '[class*="scroller"] { -webkit-overflow-scrolling: touch !important; touch-action: pan-y !important; } ' +
                            /* Allow horizontal pan across Discord panels on narrow phone viewports when in /channels/ */
                            '#app-mount, [class*="appAsidePanelWrapper"], [class*="app_"] { overflow-x: auto !important; -webkit-overflow-scrolling: touch !important; } ' +
                            '[class*="sidebar_"] { width: 195px !important; min-width: 170px !important; } ' +
                            '[class*="chat_"], [class*="chatContent_"] { min-width: 280px !important; }';
                    } else {
                        styleEl.textContent =
                            'html, body { background-color: #313338 !important; } ' +
                            '[class*="scroller"] { -webkit-overflow-scrolling: touch !important; }';
                    }
                }

                // 4. Auto-bypass any "Continue in browser" / "Open in Discord App" interstitials
                function bypassDiscordInterstitials() {
                    var buttons = document.querySelectorAll('button, a');
                    for (var i = 0; i < buttons.length; i++) {
                        var btn = buttons[i];
                        var txt = (btn.innerText || btn.textContent || '').trim().toLowerCase();
                        if (txt === 'continue in browser' ||
                            txt === 'open discord in your browser' ||
                            txt === 'continue to discord') {
                            try { btn.click(); } catch(e) {}
                        }
                    }

                    // If landed on discord.com marketing home page instead of /app or /login, route to /app
                    var path = (window.location.pathname || '/').toLowerCase();
                    if (window.location.hostname.indexOf('discord.com') !== -1 && (path === '/' || path === '/download')) {
                        window.location.replace('https://discord.com/app');
                    }
                }

                bypassDiscordInterstitials();

                if (!window.__xenoDiscordObserver && window.MutationObserver && document.body) {
                    var throttle = null;
                    window.__xenoDiscordObserver = new MutationObserver(function() {
                        if (throttle) return;
                        throttle = setTimeout(function() {
                            throttle = null;
                            bypassDiscordInterstitials();
                            try {
                                if (!window.localStorage && window.__xenoDiscordLocalStorage) {
                                    Object.defineProperty(window, 'localStorage', {
                                        get: function() { return window.__xenoDiscordLocalStorage; },
                                        configurable: true
                                    });
                                }
                            } catch(e) {}
                        }, 300);
                    });
                    window.__xenoDiscordObserver.observe(document.body, { childList: true, subtree: true });
                }
            } catch(e) {}
        })();
    """.trimIndent()
    view?.evaluateJavascript(js, null)
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
fun CloneWorkspaceScreen(
    instance: ClonedAppInstance,
    onCloseWorkspace: () -> Unit,
    onMinimizeWorkspace: () -> Unit = {},
    onUrlChanged: (String) -> Unit,
    onToggleDesktopMode: () -> Unit,
    onOpenInBrowser: ((String) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    remember(context) { initChromeMajor(context); true }
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    val cachedWebView = remember(instance.instanceId) { CloneWebViewPool.get(instance.instanceId) }
    var webViewInstance by remember(instance.instanceId) { mutableStateOf<WebView?>(cachedWebView) }
    var isLoading by remember(instance.instanceId) { mutableStateOf(cachedWebView == null) }
    var loadProgress by remember(instance.instanceId) { mutableIntStateOf(if (cachedWebView != null) 100 else 0) }
    var currentTitle by remember(instance.instanceId) { mutableStateOf(cachedWebView?.title ?: instance.displayName) }
    var currentUrl by remember(instance.instanceId) { mutableStateOf(cachedWebView?.url ?: instance.lastUrl) }
    var canGoBack by remember(instance.instanceId) { mutableStateOf(cachedWebView?.canGoBack() == true) }
    var hasRenderCrash by remember(instance.instanceId) { mutableStateOf(false) }
    var useSoftwareLayer by remember(instance.instanceId) { mutableStateOf(true) }
    var reloadKey by remember(instance.instanceId) { mutableIntStateOf(0) }
    var keepAliveInMinimizedPool by remember(instance.instanceId) { mutableStateOf(true) }

    // Voice & Video Call hardware states
    var hasMicPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }
    var pendingWebPermissionRequest by remember { mutableStateOf<PermissionRequest?>(null) }
    var isCallActive by remember(instance.instanceId) { mutableStateOf(false) }
    var isVideoCallActive by remember(instance.instanceId) { mutableStateOf(false) }
    var isSpeakerphoneOn by remember(instance.instanceId) { mutableStateOf(true) }
    var isFrontCamera by remember(instance.instanceId) { mutableStateOf(true) }
    var audioFocusRequest by remember { mutableStateOf<AudioFocusRequest?>(null) }
    var isWhatsAppPhoneUi by remember(instance.instanceId) { mutableStateOf(true) }
    var isWhatsAppChatOpen by remember(instance.instanceId) { mutableStateOf(false) }

    val badgeColor = remember(instance.badgeColorHex) { parseHexColor(instance.badgeColorHex) }

    val isWhatsapp = remember(instance.instanceId, instance.packageName, instance.targetUrl) {
        instance.packageName.contains("whatsapp", ignoreCase = true) ||
                instance.originalName.contains("whatsapp", ignoreCase = true) ||
                instance.displayName.contains("whatsapp", ignoreCase = true) ||
                instance.targetUrl.contains("whatsapp.com", ignoreCase = true)
    }

    val isInstagram = remember(instance.instanceId, instance.packageName, instance.targetUrl) {
        instance.packageName.contains("instagram", ignoreCase = true) ||
                instance.originalName.contains("instagram", ignoreCase = true) ||
                instance.displayName.contains("instagram", ignoreCase = true) ||
                instance.targetUrl.contains("instagram.com", ignoreCase = true)
    }

    val isFacebook = remember(instance.instanceId, instance.packageName, instance.targetUrl) {
        instance.packageName.contains("facebook", ignoreCase = true) ||
                instance.originalName.contains("facebook", ignoreCase = true) ||
                instance.displayName.contains("facebook", ignoreCase = true) ||
                instance.targetUrl.contains("facebook.com", ignoreCase = true)
    }

    val isYoutube = remember(instance.instanceId, instance.packageName, instance.targetUrl) {
        instance.packageName.contains("youtube", ignoreCase = true) ||
                instance.originalName.contains("youtube", ignoreCase = true) ||
                instance.displayName.contains("youtube", ignoreCase = true) ||
                instance.targetUrl.contains("youtube.com", ignoreCase = true) ||
                instance.targetUrl.contains("youtu.be", ignoreCase = true)
    }

    val isDiscord = remember(instance.instanceId, instance.packageName, instance.targetUrl) {
        instance.packageName.contains("discord", ignoreCase = true) ||
                instance.originalName.contains("discord", ignoreCase = true) ||
                instance.displayName.contains("discord", ignoreCase = true) ||
                instance.targetUrl.contains("discord.com", ignoreCase = true) ||
                instance.targetUrl.contains("discord.gg", ignoreCase = true)
    }

    val isShortVideoSocialApp = isInstagram || isFacebook || isYoutube

    // YouTube Offline Downloads & Desktop-Style Offline Mode state
    val youtubeOfflineVideos by YouTubeOfflineRepository.downloadsFlow.collectAsStateWithLifecycle()
    val youtubeActiveDownloads by YouTubeOfflineRepository.activeDownloadsFlow.collectAsStateWithLifecycle()
    val youtubePausedDownloads by YouTubeOfflineRepository.pausedDownloadsFlow.collectAsStateWithLifecycle()
    var isYoutubeNetworkOffline by remember(instance.instanceId) {
        mutableStateOf(isYoutube && !YouTubeOfflineRepository.isDeviceOnline(context))
    }
    var showYoutubeOfflineLibrary by remember(instance.instanceId) {
        mutableStateOf(isYoutube && !YouTubeOfflineRepository.isDeviceOnline(context))
    }
    var selectedOfflineYtVideo by remember(instance.instanceId) {
        mutableStateOf<YouTubeOfflineVideo?>(null)
    }
    var isYoutubeShortsPage by remember(instance.instanceId) {
        mutableStateOf(currentUrl.contains("/shorts", ignoreCase = true))
    }

    // HTML5 / YouTube Fullscreen Video State
    var customVideoView by remember(instance.instanceId) { mutableStateOf<View?>(null) }
    var customVideoViewCallback by remember(instance.instanceId) { mutableStateOf<WebChromeClient.CustomViewCallback?>(null) }
    var isWebVideoFullscreen by remember(instance.instanceId) { mutableStateOf(false) }

    val applyVideoFullscreenSystemUi: (Boolean) -> Unit = remember(context) {
        { fullscreen ->
            val activity = context as? Activity
            if (activity != null) {
                if (fullscreen) {
                    activity.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                } else {
                    com.example.ui.components.restoreAppOrientationAfterFullscreen(activity)
                }
                try {
                    val window = activity.window
                    val controller = WindowCompat.getInsetsController(window, window.decorView)
                    if (fullscreen) {
                        controller.systemBarsBehavior =
                            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        controller.hide(WindowInsetsCompat.Type.systemBars())
                    } else {
                        controller.show(WindowInsetsCompat.Type.systemBars())
                    }
                } catch (_: Exception) {}
            }
        }
    }

    LaunchedEffect(currentUrl) {
        if (isYoutube) {
            isYoutubeShortsPage = currentUrl.contains("/shorts", ignoreCase = true)
        }
    }

    LaunchedEffect(instance.instanceId, isYoutube) {
        if (isYoutube) {
            val saved = YouTubeOfflineRepository.loadSavedVideos(context)
            val online = YouTubeOfflineRepository.isDeviceOnline(context)
            isYoutubeNetworkOffline = !online
            if (!online) {
                showYoutubeOfflineLibrary = true
                if (selectedOfflineYtVideo == null) {
                    selectedOfflineYtVideo = saved.firstOrNull()
                }
            }
        }
    }

    val buildRequiredCallPermissions: (Boolean, Boolean) -> Array<String> = remember {
        { needAudio, needVideo ->
            val list = mutableListOf<String>()
            if (needAudio) list.add(Manifest.permission.RECORD_AUDIO)
            if (needVideo) list.add(Manifest.permission.CAMERA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                list.add(Manifest.permission.BLUETOOTH_CONNECT)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                list.add(Manifest.permission.POST_NOTIFICATIONS)
            }
            list.toTypedArray()
        }
    }

    val callPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasMicPermission = results[Manifest.permission.RECORD_AUDIO]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
        hasCameraPermission = results[Manifest.permission.CAMERA]
            ?: (ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)

        // Complete any pending WebView WebRTC PermissionRequest immediately once Android OS permissions resolve
        pendingWebPermissionRequest?.let { req ->
            try {
                val requested = req.resources ?: emptyArray()
                val granted = mutableListOf<String>()
                for (r in requested) {
                    if (r == PermissionRequest.RESOURCE_AUDIO_CAPTURE && hasMicPermission) granted.add(r)
                    else if (r == PermissionRequest.RESOURCE_VIDEO_CAPTURE && hasCameraPermission) granted.add(r)
                    else if (r == PermissionRequest.RESOURCE_PROTECTED_MEDIA_ID || r == PermissionRequest.RESOURCE_MIDI_SYSEX) granted.add(r)
                }
                val wantsAudio = requested.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                val wantsVideo = requested.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)
                if (wantsAudio || wantsVideo) {
                    isCallActive = true
                    isVideoCallActive = wantsVideo
                    audioFocusRequest = setWhatsAppCallAudioMode(context, active = true, speakerphoneOn = isSpeakerphoneOn)
                    webViewInstance?.keepScreenOn = true
                }
                if (granted.isNotEmpty()) {
                    req.grant(granted.toTypedArray())
                } else {
                    req.grant(requested)
                }
            } catch (_: Exception) {}
            pendingWebPermissionRequest = null
        }

        if (isDiscord) {
            injectDiscordStabilityAndLoginHelper(webViewInstance, instance.isDesktopMode)
        }
    }

    var fileChooserCallback by remember { mutableStateOf<ValueCallback<Array<Uri>>?>(null) }
    val fileChooserLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val uris = if (result.resultCode == Activity.RESULT_OK) {
            val data = result.data
            if (data?.clipData != null) {
                val count = data.clipData!!.itemCount
                val list = mutableListOf<Uri>()
                for (i in 0 until count) {
                    list.add(data.clipData!!.getItemAt(i).uri)
                }
                list.toTypedArray()
            } else if (data?.data != null) {
                arrayOf(data.data!!)
            } else {
                null
            }
        } else {
            null
        }
        fileChooserCallback?.onReceiveValue(uris)
        fileChooserCallback = null
    }

    // Proactively request Microphone, Camera, Bluetooth & Notification permissions when opening WhatsApp Web
    LaunchedEffect(instance.instanceId, isWhatsapp) {
        hasMicPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        if (isWhatsapp && (!hasMicPermission || !hasCameraPermission)) {
            callPermissionsLauncher.launch(buildRequiredCallPermissions(true, true))
        }
    }

    // Properly release or retain WebView renderer and call audio resources when leaving CloneWorkspaceScreen
    DisposableEffect(instance.instanceId) {
        onDispose {
            applyVideoFullscreenSystemUi(false)
            if (keepAliveInMinimizedPool) {
                try {
                    webViewInstance?.let { wv ->
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        CloneWebViewPool.retain(instance.instanceId, wv)
                    }
                } catch (_: Exception) {}
            } else {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        audioFocusRequest?.let { req ->
                            val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                            am?.abandonAudioFocusRequest(req)
                        }
                    }
                    setWhatsAppCallAudioMode(context, active = false)
                } catch (_: Exception) {}
                CloneWebViewPool.destroy(instance.instanceId)
                try {
                    webViewInstance?.let { wv ->
                        wv.keepScreenOn = false
                        (wv.parent as? ViewGroup)?.removeView(wv)
                        wv.stopLoading()
                        wv.destroy()
                    }
                } catch (_: Exception) {}
            }
            webViewInstance = null
        }
    }

    BackHandler {
        if (customVideoView != null || isWebVideoFullscreen) {
            try {
                customVideoViewCallback?.onCustomViewHidden()
            } catch (_: Exception) {}
            customVideoView = null
            customVideoViewCallback = null
            isWebVideoFullscreen = false
            applyVideoFullscreenSystemUi(false)
            webViewInstance?.evaluateJavascript(
                "if (window.__xenoExitYtFullscreen) window.__xenoExitYtFullscreen();",
                null
            )
        } else if (isYoutube && showYoutubeOfflineLibrary && YouTubeOfflineRepository.isDeviceOnline(context)) {
            showYoutubeOfflineLibrary = false
        } else if (isWhatsapp && webViewInstance != null) {
            val wv = webViewInstance
            if (wv != null) {
                wv.evaluateJavascript(
                    "(function(){ return (window.__xenoHandleAndroidBack && window.__xenoHandleAndroidBack()) || 'exit'; })()"
                ) { res ->
                    val cleaned = res?.trim('"') ?: "exit"
                    if (cleaned != "handled") {
                        if (wv.canGoBack()) {
                            wv.goBack()
                        } else {
                            keepAliveInMinimizedPool = false
                            CloneWebViewPool.destroy(instance.instanceId)
                            onCloseWorkspace()
                        }
                    }
                }
            }
        } else if (webViewInstance?.canGoBack() == true && !showYoutubeOfflineLibrary) {
            webViewInstance?.goBack()
        } else {
            keepAliveInMinimizedPool = false
            CloneWebViewPool.destroy(instance.instanceId)
            onCloseWorkspace()
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .background(if (isWebVideoFullscreen || customVideoView != null) Color.Black else MaterialTheme.colorScheme.surface)
            .testTag("clone_workspace_${instance.instanceId}")
    ) {
        // Workspace Top Bar - Sleek, Compact & Space-Efficient (Hidden during fullscreen video playback)
        if (!isWebVideoFullscreen && customVideoView == null) {
            CloneWorkspaceTopBar(
                instance = instance,
                badgeColor = badgeColor,
                currentTitle = currentTitle,
                currentUrl = currentUrl,
                isWhatsapp = isWhatsapp,
                isWhatsAppPhoneUi = isWhatsAppPhoneUi,
                isWhatsAppChatOpen = isWhatsAppChatOpen,
                isYoutube = isYoutube,
                isYoutubeShortsPage = isYoutubeShortsPage,
                showYoutubeOfflineLibrary = showYoutubeOfflineLibrary,
                offlineVideosCount = youtubeOfflineVideos.size,
                isDownloadingAny = youtubeActiveDownloads.isNotEmpty(),
                isCallActive = isCallActive,
                isVideoCallActive = isVideoCallActive,
                isSpeakerphoneOn = isSpeakerphoneOn,
                hasMicPermission = hasMicPermission,
                hasCameraPermission = hasCameraPermission,
                onBackClick = {
                    if (isWhatsapp && isWhatsAppPhoneUi && isWhatsAppChatOpen && webViewInstance != null) {
                        webViewInstance?.evaluateJavascript(
                            "if (window.__xenoHandleAndroidBack) window.__xenoHandleAndroidBack();",
                            null
                        )
                    } else {
                        keepAliveInMinimizedPool = false
                        CloneWebViewPool.destroy(instance.instanceId)
                        onCloseWorkspace()
                    }
                },
                onChatsClick = {
                    webViewInstance?.evaluateJavascript(
                        "if (window.__xenoCloseMobileChat) window.__xenoCloseMobileChat();",
                        null
                    )
                },
                onYoutubeDownloadClick = {
                    val wv = webViewInstance
                    if (wv != null && !showYoutubeOfflineLibrary) {
                        wv.evaluateJavascript(
                            "(function(){ return (window.__xenoTriggerYtDownload && window.__xenoTriggerYtDownload()) ? 'started' : ''; })()"
                        ) { result ->
                            val cleaned = result?.trim('"') ?: ""
                            if (cleaned != "started") {
                                // Fallback: parse video ID from current URL if on /watch (never on /shorts)
                                val urlStr = wv.url ?: currentUrl
                                val fallbackId = if (urlStr.contains("v=") && !urlStr.contains("/shorts", ignoreCase = true)) {
                                    urlStr.substringAfter("v=").substringBefore("&")
                                } else {
                                    ""
                                }
                                if (fallbackId.isNotBlank()) {
                                    YouTubeOfflineRepository.startVideoDownload(
                                        context = context,
                                        mainHandler = mainHandler,
                                        videoId = fallbackId,
                                        rawTitle = currentTitle.removeSuffix("- YouTube").trim(),
                                        rawChannel = "YouTube",
                                        durationSecondsStr = "0",
                                        directStreamUrl = "",
                                        userAgent = wv.settings.userAgentString ?: MOBILE_USER_AGENT
                                    )
                                } else {
                                    Toast.makeText(
                                        context,
                                        "Open any YouTube video first to download it with sound for offline viewing",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    } else {
                        Toast.makeText(
                            context,
                            "Switch to Live YouTube and open a video to download",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onToggleYoutubeOfflineLibrary = {
                    val nextShow = !showYoutubeOfflineLibrary
                    showYoutubeOfflineLibrary = nextShow
                    if (nextShow) {
                        webViewInstance?.evaluateJavascript(
                            "try { document.querySelectorAll('video').forEach(function(v){ v.pause(); }); } catch(e){}",
                            null
                        )
                        val saved = YouTubeOfflineRepository.loadSavedVideos(context)
                        if (selectedOfflineYtVideo == null) {
                            selectedOfflineYtVideo = saved.firstOrNull()
                        }
                    }
                },
                onToggleCallSpeakerphone = {
                    isSpeakerphoneOn = !isSpeakerphoneOn
                    setWhatsAppCallAudioMode(context, active = true, speakerphoneOn = isSpeakerphoneOn)
                    Toast.makeText(
                        context,
                        if (isSpeakerphoneOn) "Speakerphone On" else "Earpiece / Headset Mode",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onSwitchCamera = {
                    isFrontCamera = !isFrontCamera
                    val targetFacing = if (isFrontCamera) "user" else "environment"
                    webViewInstance?.evaluateJavascript(
                        "if (window.__xenoFlipCallCamera) window.__xenoFlipCallCamera('$targetFacing');",
                        null
                    )
                    Toast.makeText(
                        context,
                        if (isFrontCamera) "Switched to Front Camera" else "Switched to Back Camera",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onCallPermissionsClick = {
                    hasMicPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                    hasCameraPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                    if (!hasMicPermission || !hasCameraPermission) {
                        callPermissionsLauncher.launch(buildRequiredCallPermissions(true, true))
                    } else {
                        setWhatsAppCallAudioMode(context, active = true, speakerphoneOn = isSpeakerphoneOn)
                        Toast.makeText(
                            context,
                            "Voice & Video Calls Ready (Mic & Camera Enabled)",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                },
                onToggleDesktopMode = {
                    if (isWhatsapp) {
                        isWhatsAppPhoneUi = !isWhatsAppPhoneUi
                        Toast.makeText(
                            context,
                            if (isWhatsAppPhoneUi) "WhatsApp Phone Screen UI Active" else "WhatsApp Split Desktop UI Active",
                            Toast.LENGTH_SHORT
                        ).show()
                    } else {
                        onToggleDesktopMode()
                        webViewInstance?.let { wv ->
                            wv.settings.userAgentString = if (!instance.isDesktopMode) DESKTOP_USER_AGENT else MOBILE_USER_AGENT
                            wv.reload()
                        }
                    }
                },
                onReloadClick = {
                    hasRenderCrash = false
                    if (isWhatsapp) {
                        webViewInstance?.loadUrl("https://web.whatsapp.com/", WHATSAPP_WEB_HEADERS)
                    } else {
                        webViewInstance?.reload()
                    }
                },
                onHomeClick = {
                    keepAliveInMinimizedPool = true
                    onMinimizeWorkspace()
                },
                onCloseClick = {
                    keepAliveInMinimizedPool = false
                    CloneWebViewPool.destroy(instance.instanceId)
                    onCloseWorkspace()
                }
            )
        }

        // Loading Progress Indicator
        if (!isInstagram && isLoading && loadProgress < 100 && !isWebVideoFullscreen && customVideoView == null) {
            LinearProgressIndicator(
                progress = { loadProgress / 100f },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.dp),
                color = badgeColor,
                trackColor = MaterialTheme.colorScheme.surfaceVariant
            )
        }

        // Isolated WebView Container with Automatic Renderer Recovery
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    when {
                        isWhatsapp -> Color(0xFF111B21)
                        isDiscord -> Color(0xFF313338)
                        isInstagram || isYoutube -> Color.Black
                        else -> Color.White
                    }
                )
        ) {
            if (hasRenderCrash) {
                CloneRenderRecoveryCard(
                    isWhatsapp = isWhatsapp,
                    onReload = {
                        CloneWebViewPool.destroy(instance.instanceId)
                        if (!isYoutube && !isFacebook && (!IG_REELS_PERF_TWEAKS_ENABLED || !isInstagram)) {
                            useSoftwareLayer = true
                        }
                        hasRenderCrash = false
                        reloadKey++
                    },
                    onResetCache = {
                        CloneWebViewPool.destroy(instance.instanceId)
                        try {
                            val cookieManager = CookieManager.getInstance()
                            cookieManager.removeAllCookies(null)
                            cookieManager.flush()
                            WebStorage.getInstance().deleteAllData()
                        } catch (_: Exception) {}
                        if (!isYoutube && !isFacebook && (!IG_REELS_PERF_TWEAKS_ENABLED || !isInstagram)) {
                            useSoftwareLayer = true
                        }
                        hasRenderCrash = false
                        reloadKey++
                    },
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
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
                                isLoading = false
                                loadProgress = 100
                                canGoBack = existing.canGoBack()
                                if (isYoutube) {
                                    injectYouTubeAndShortsSmoothHelper(existing)
                                }
                                com.example.ui.components.GlobalSwipeDownTracker.attachToWebView(
                                    existing,
                                    disallowParentIntercept = isYoutube || isFacebook || isInstagram || isDiscord
                                )
                                com.example.ui.components.GlobalSwipeDownTracker.injectSwipeScrollObserver(existing)
                                webViewInstance = existing
                                existing
                            } else {
                                WebView(ctx).apply {
                                    applyCloneProfile(this, instance)
                                    layoutParams = ViewGroup.LayoutParams(
                                        ViewGroup.LayoutParams.MATCH_PARENT,
                                        ViewGroup.LayoutParams.MATCH_PARENT
                                    )
                                    // YouTube needs the hardware layer: software layers make video slow, black or unplayable
                                    if (useSoftwareLayer && !isYoutube && !isFacebook && (!IG_REELS_PERF_TWEAKS_ENABLED || !isInstagram)) {
                                        setLayerType(View.LAYER_TYPE_SOFTWARE, null)
                                    } else {
                                        setLayerType(View.LAYER_TYPE_NONE, null)
                                    }
                                    isVerticalScrollBarEnabled = !isShortVideoSocialApp || isYoutube || isFacebook
                                    isHorizontalScrollBarEnabled = !isShortVideoSocialApp
                                    if (isInstagram) {
                                        overScrollMode = View.OVER_SCROLL_NEVER
                                    } else {
                                        overScrollMode = View.OVER_SCROLL_IF_CONTENT_SCROLLS
                                    }
                                isNestedScrollingEnabled = true
                                isFocusable = true
                                isFocusableInTouchMode = true
                                com.example.ui.components.GlobalSwipeDownTracker.attachToWebView(
                                    this,
                                    disallowParentIntercept = isYoutube || isFacebook || isInstagram || isDiscord
                                )
                                setBackgroundColor(
                                    when {
                                        isWhatsapp -> android.graphics.Color.parseColor("#111B21")
                                        isDiscord -> android.graphics.Color.parseColor("#313338")
                                        isInstagram || isYoutube -> android.graphics.Color.BLACK
                                        else -> android.graphics.Color.WHITE
                                    }
                                )

                                settings.apply {
                                    javaScriptEnabled = true
                                    domStorageEnabled = true
                                    databaseEnabled = true
                                    loadWithOverviewMode = !(isWhatsapp && isWhatsAppPhoneUi) && !isFacebook
                                    useWideViewPort = true
                                    // Disable pinch-zoom on Instagram, Facebook, TikTok & YouTube so double-tap-to-like and fast vertical video swipes stay crisp
                                    builtInZoomControls = !isShortVideoSocialApp
                                    displayZoomControls = false
                                    safeBrowsingEnabled = false
                                    setSupportZoom(!isShortVideoSocialApp)
                                    mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                                    mediaPlaybackRequiresUserGesture = false
                                    cacheMode = WebSettings.LOAD_DEFAULT
                                    javaScriptCanOpenWindowsAutomatically = true
                                    setSupportMultipleWindows(true)
                                    setGeolocationEnabled(true)
                                    allowFileAccess = true
                                    allowContentAccess = true
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                                        offscreenPreRaster = true
                                    }
                                    @Suppress("DEPRECATION")
                                    setRenderPriority(WebSettings.RenderPriority.HIGH)
                                    defaultTextEncodingName = "UTF-8"
                                    // Discord web client (/app & /login) and WhatsApp Web require a desktop Chrome User-Agent to serve full calling and web app features
                                    userAgentString = if (isWhatsapp || isDiscord || instance.isDesktopMode) {
                                        DESKTOP_USER_AGENT
                                    } else {
                                        MOBILE_USER_AGENT
                                    }
                                }

                                // Register native WhatsApp Voice & Video Call hardware bridge
                                addJavascriptInterface(
                                    WhatsAppCallJsBridge(
                                        mainHandler = mainHandler,
                                        onCallStateChanged = { active, isVideo ->
                                            isCallActive = active
                                            isVideoCallActive = isVideo
                                            this@apply.keepScreenOn = active
                                            if (active) {
                                                audioFocusRequest = setWhatsAppCallAudioMode(
                                                    ctx,
                                                    active = true,
                                                    speakerphoneOn = isSpeakerphoneOn
                                                )
                                            } else {
                                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                                    audioFocusRequest?.let { req ->
                                                        val am = ctx.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
                                                        am?.abandonAudioFocusRequest(req)
                                                    }
                                                }
                                                audioFocusRequest = null
                                                setWhatsAppCallAudioMode(ctx, active = false)
                                            }
                                        },
                                        onEnsurePermissions = { needAudio, needVideo ->
                                            val micOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                            val camOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                            hasMicPermission = micOk
                                            hasCameraPermission = camOk
                                            if ((needAudio && !micOk) || (needVideo && !camOk)) {
                                                callPermissionsLauncher.launch(buildRequiredCallPermissions(needAudio || !micOk, needVideo || !camOk))
                                            }
                                        },
                                        checkPermissionsGranted = {
                                            val micOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                            val camOk = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                            micOk && camOk
                                        },
                                        onMobileChatStateChanged = { chatOpen, _ ->
                                            isWhatsAppChatOpen = chatOpen
                                        }
                                    ),
                                    "XenoCallBridge"
                                )

                                // Register YouTube Offline Download Bridge
                                if (isYoutube) {
                                    addJavascriptInterface(
                                        YouTubeJsDownloadBridge(
                                            context = ctx,
                                            mainHandler = mainHandler,
                                            userAgentProvider = {
                                                this@apply.settings.userAgentString ?: MOBILE_USER_AGENT
                                            },
                                            onOpenOfflineLibrary = {
                                                this@apply.evaluateJavascript(
                                                    "try { document.querySelectorAll('video').forEach(function(v){ v.pause(); }); } catch(e){}",
                                                    null
                                                )
                                                val saved = YouTubeOfflineRepository.loadSavedVideos(ctx)
                                                if (selectedOfflineYtVideo == null) {
                                                    selectedOfflineYtVideo = saved.firstOrNull()
                                                }
                                                showYoutubeOfflineLibrary = true
                                            },
                                            onPageModeChanged = { mode ->
                                                isYoutubeShortsPage = (mode == "shorts")
                                            },
                                            onFullscreenChanged = { fullscreen ->
                                                isWebVideoFullscreen = fullscreen
                                                applyVideoFullscreenSystemUi(fullscreen)
                                            }
                                        ),
                                        "XenoYtBridge"
                                    )
                                }

                                setDownloadListener { url, userAgent, contentDisposition, mimetype, _ ->
                                    try {
                                        val request = android.app.DownloadManager.Request(android.net.Uri.parse(url)).apply {
                                            setMimeType(mimetype)
                                            val cookies = CookieManager.getInstance().getCookie(url)
                                            addRequestHeader("cookie", cookies)
                                            addRequestHeader("User-Agent", userAgent)
                                            setDescription("Downloading file...")
                                            setTitle(android.webkit.URLUtil.guessFileName(url, contentDisposition, mimetype))
                                            setNotificationVisibility(android.app.DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            setDestinationInExternalPublicDir(
                                                android.os.Environment.DIRECTORY_DOWNLOADS,
                                                android.webkit.URLUtil.guessFileName(url, contentDisposition, mimetype)
                                            )
                                        }
                                        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as android.app.DownloadManager
                                        dm.enqueue(request)
                                        Toast.makeText(ctx, "Downloading file...", Toast.LENGTH_SHORT).show()
                                    } catch (e: Exception) {
                                        Toast.makeText(ctx, "Download failed: ${e.message}", Toast.LENGTH_SHORT).show()
                                    }
                                }

                                val cookieManager = CookieManager.getInstance()
                                cookieManager.setAcceptCookie(true)
                                cookieManager.setAcceptThirdPartyCookies(this, true)

                                webViewClient = object : WebViewClient() {
                                    private var lastWhatsAppResourceInjectMs = 0L

                                    private fun injectSocialAppHelpers(view: WebView?, url: String?) {
                                        com.example.ui.components.GlobalSwipeDownTracker.injectSwipeScrollObserver(view)
                                        when {
                                            isDiscord || url?.contains("discord.com", ignoreCase = true) == true || url?.contains("discord.gg", ignoreCase = true) == true ->
                                                injectDiscordStabilityAndLoginHelper(view, instance.isDesktopMode)
                                            isFacebook || url?.contains("facebook.com", ignoreCase = true) == true ->
                                                injectFacebookVideoAndScrollHelper(view)
                                            isYoutube || url?.contains("youtube.com", ignoreCase = true) == true || url?.contains("youtu.be", ignoreCase = true) == true ->
                                                injectYouTubeAndShortsSmoothHelper(view)
                                        }
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        isLoading = true
                                        lastWhatsAppResourceInjectMs = 0L
                                        if (isYoutube) {
                                            isYoutubeNetworkOffline = !YouTubeOfflineRepository.isDeviceOnline(ctx)
                                            if (isYoutubeNetworkOffline) {
                                                showYoutubeOfflineLibrary = true
                                            }
                                        }
                                        injectSocialAppHelpers(view, url)
                                        url?.let {
                                            if (it.startsWith("http://") || it.startsWith("https://")) {
                                                currentUrl = it
                                                onUrlChanged(it)
                                            }
                                        }
                                        canGoBack = view?.canGoBack() == true
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        super.onReceivedError(view, request, error)
                                        if (isYoutube && request?.isForMainFrame == true) {
                                            val errCode = error?.errorCode ?: 0
                                            if (!YouTubeOfflineRepository.isDeviceOnline(ctx) ||
                                                errCode == ERROR_HOST_LOOKUP ||
                                                errCode == ERROR_CONNECT ||
                                                errCode == ERROR_TIMEOUT
                                            ) {
                                                isLoading = false
                                                isYoutubeNetworkOffline = true
                                                val saved = YouTubeOfflineRepository.loadSavedVideos(ctx)
                                                if (selectedOfflineYtVideo == null) {
                                                    selectedOfflineYtVideo = saved.firstOrNull()
                                                }
                                                showYoutubeOfflineLibrary = true
                                            }
                                        }
                                    }

                                    override fun onLoadResource(view: WebView?, url: String?) {
                                        super.onLoadResource(view, url)
                                        if (isYoutube && url != null && url.contains("googlevideo.com/videoplayback")) {
                                            YouTubeOfflineRepository.onCapturedGoogleVideoUrl(
                                                pageUrl = view?.url ?: currentUrl,
                                                resourceUrl = url,
                                                userAgent = view?.settings?.userAgentString ?: MOBILE_USER_AGENT
                                            )
                                        }
                                    }

                                    override fun onPageCommitVisible(view: WebView?, url: String?) {
                                        super.onPageCommitVisible(view, url)
                                        injectSocialAppHelpers(view, url)
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        isLoading = false
                                        injectSocialAppHelpers(view, url)
                                        try {
                                            CookieManager.getInstance().flush()
                                        } catch (_: Exception) {}
                                        url?.let {
                                            if (it.startsWith("http://") || it.startsWith("https://")) {
                                                currentUrl = it
                                                onUrlChanged(it)
                                            }
                                        }
                                        currentTitle = view?.title ?: instance.displayName
                                        canGoBack = view?.canGoBack() == true
                                    }

                                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                        super.doUpdateVisitedHistory(view, url, isReload)
                                        injectSocialAppHelpers(view, url)
                                        url?.let {
                                            if (it.startsWith("http://") || it.startsWith("https://")) {
                                                currentUrl = it
                                                onUrlChanged(it)
                                            }
                                        }
                                        canGoBack = view?.canGoBack() == true
                                    }

                                    override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                                        val url = request?.url?.toString() ?: return false
                                        val lowerUrl = url.lowercase()
                                        if (isWhatsapp) {
                                            if (url.contains("whatsapp.com/download") ||
                                                url.contains("whatsapp.com/android") ||
                                                (url.contains("www.whatsapp.com") && !url.contains("web.whatsapp.com"))
                                            ) {
                                                val curr = view?.url ?: ""
                                                if (!curr.startsWith("https://web.whatsapp.com")) {
                                                    view?.post {
                                                        view.loadUrl("https://web.whatsapp.com/", WHATSAPP_WEB_HEADERS)
                                                    }
                                                }
                                                return true
                                            }
                                        }
                                        if (isDiscord) {
                                            if (lowerUrl.startsWith("discord://") ||
                                                lowerUrl.contains("discord.com/download") ||
                                                lowerUrl.contains("play.google.com/store/apps")
                                            ) {
                                                val curr = view?.url ?: ""
                                                if (!curr.contains("discord.com/app") && !curr.contains("discord.com/login") && !curr.contains("discord.com/channels")) {
                                                    view?.loadUrl("https://discord.com/app")
                                                }
                                                return true
                                            }
                                        }
                                        // Convert vnd.youtube:// links into mobile web YouTube URLs
                                        if (lowerUrl.startsWith("vnd.youtube:") || lowerUrl.startsWith("youtube://")) {
                                            val cleaned = url.substringAfter("://").substringAfter(":")
                                            if (cleaned.isNotBlank()) {
                                                val webYtUrl = when {
                                                    cleaned.startsWith("http://") || cleaned.startsWith("https://") -> cleaned
                                                    cleaned.contains("youtube.com") || cleaned.contains("youtu.be") -> "https://${cleaned.trimStart('/')}"
                                                    else -> "https://m.youtube.com/watch?v=${cleaned.trimStart('/')}"
                                                }
                                                if (webYtUrl != view?.url) {
                                                    view?.loadUrl(webYtUrl)
                                                }
                                            }
                                            return true
                                        }
                                        // Prevent Facebook, Instagram, YouTube & Discord from kicking the user out to Play Store or external app prompts
                                        if (isFacebook || isInstagram || isYoutube || isDiscord) {
                                            if (lowerUrl.contains("play.google.com/store/apps") ||
                                                lowerUrl.startsWith("market://") ||
                                                lowerUrl.startsWith("fb://") ||
                                                lowerUrl.startsWith("fbmessenger://") ||
                                                lowerUrl.startsWith("discord://")
                                            ) {
                                                return true
                                            }
                                        }
                                        if (url.startsWith("intent://")) {
                                            try {
                                                val parsed = Intent.parseUri(url, Intent.URI_INTENT_SCHEME)
                                                val fallbackUrl = parsed.getStringExtra("browser_fallback_url")
                                                val hostAndPath = url.removePrefix("intent://").substringBefore("#Intent").trimStart('/')
                                                val candidateUrl = if (!fallbackUrl.isNullOrBlank()) {
                                                    fallbackUrl
                                                } else {
                                                    val dataStr = parsed.dataString
                                                    when {
                                                        !dataStr.isNullOrBlank() && (dataStr.startsWith("http://") || dataStr.startsWith("https://")) -> dataStr
                                                        hostAndPath.contains("youtube.com", ignoreCase = true) || hostAndPath.contains("youtu.be", ignoreCase = true) ->
                                                            "https://$hostAndPath"
                                                        isYoutube && hostAndPath.isNotBlank() ->
                                                            "https://m.youtube.com/$hostAndPath"
                                                        url.contains("scheme=https", ignoreCase = true) || url.contains("scheme=http", ignoreCase = true) ->
                                                            if (hostAndPath.isNotBlank()) "https://$hostAndPath" else null
                                                        else -> null
                                                    }
                                                }
                                                if (!candidateUrl.isNullOrBlank() &&
                                                    (candidateUrl.startsWith("http://") || candidateUrl.startsWith("https://")) &&
                                                    !candidateUrl.contains("play.google.com/store/apps", ignoreCase = true) &&
                                                    !candidateUrl.contains("tiktok.com/download", ignoreCase = true) &&
                                                    candidateUrl != view?.url
                                                ) {
                                                    view?.loadUrl(candidateUrl)
                                                }
                                            } catch (_: Exception) {}
                                            return true
                                        }
                                        if (!lowerUrl.startsWith("http://") &&
                                            !lowerUrl.startsWith("https://") &&
                                            !lowerUrl.startsWith("file://") &&
                                            !lowerUrl.startsWith("about:") &&
                                            !lowerUrl.startsWith("javascript:") &&
                                            !lowerUrl.startsWith("blob:") &&
                                            !lowerUrl.startsWith("data:")
                                        ) {
                                            return true
                                        }
                                        return false
                                    }

                                    override fun onRenderProcessGone(view: WebView?, detail: RenderProcessGoneDetail?): Boolean {
                                        try {
                                            view?.let {
                                                val parent = it.parent as? ViewGroup
                                                parent?.removeView(it)
                                                it.stopLoading()
                                                it.destroy()
                                            }
                                        } catch (_: Exception) {}
                                        webViewInstance = null
                                        if (!isYoutube && !isFacebook && (!IG_REELS_PERF_TWEAKS_ENABLED || !isInstagram)) {
                                            useSoftwareLayer = true
                                        }
                                        reloadKey++
                                        return true
                                    }
                                }

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        if (newProgress >= 100) {
                                            loadProgress = 100
                                            isLoading = false
                                        } else if (kotlin.math.abs(newProgress - loadProgress) >= 5 || newProgress <= 10) {
                                            loadProgress = newProgress
                                        }
                                    }

                                    override fun onReceivedTitle(view: WebView?, title: String?) {
                                        if (!title.isNullOrBlank()) {
                                            currentTitle = title
                                        }
                                    }

                                    override fun onPermissionRequest(request: PermissionRequest?) {
                                        if (request == null) return
                                        mainHandler.post {
                                            try {
                                                val res = request.resources ?: emptyArray()
                                                val needsAudio = res.contains(PermissionRequest.RESOURCE_AUDIO_CAPTURE)
                                                val needsVideo = res.contains(PermissionRequest.RESOURCE_VIDEO_CAPTURE)

                                                val micGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
                                                val camGranted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
                                                hasMicPermission = micGranted
                                                hasCameraPermission = camGranted

                                                if ((needsAudio && !micGranted) || (needsVideo && !camGranted)) {
                                                    // Hold the WebView PermissionRequest until the user grants Android OS Mic/Camera permissions
                                                    pendingWebPermissionRequest = request
                                                    callPermissionsLauncher.launch(
                                                        buildRequiredCallPermissions(needsAudio || !micGranted, needsVideo || !camGranted)
                                                    )
                                                } else {
                                                    if (needsAudio || needsVideo) {
                                                        isCallActive = true
                                                        isVideoCallActive = needsVideo
                                                        this@apply.keepScreenOn = true
                                                        audioFocusRequest = setWhatsAppCallAudioMode(
                                                            ctx,
                                                            active = true,
                                                            speakerphoneOn = isSpeakerphoneOn
                                                        )
                                                    }
                                                    request.grant(res)
                                                }
                                            } catch (_: Exception) {
                                                try {
                                                    request.grant(request.resources)
                                                } catch (_: Exception) {}
                                            }
                                        }
                                    }

                                    override fun onPermissionRequestCanceled(request: PermissionRequest?) {
                                        if (pendingWebPermissionRequest == request) {
                                            pendingWebPermissionRequest = null
                                        }
                                    }

                                    override fun onGeolocationPermissionsShowPrompt(
                                        origin: String?,
                                        callback: GeolocationPermissions.Callback?
                                    ) {
                                        callback?.invoke(origin, true, false)
                                    }

                                    override fun onJsAlert(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        result: JsResult?
                                    ): Boolean {
                                        try {
                                            val msgLower = message?.lowercase() ?: ""
                                            if (isWhatsapp && msgLower.contains("call") && (msgLower.contains("support") || msgLower.contains("browser"))) {
                                                view?.evaluateJavascript(
                                                    "if (window.__xenoStartWhatsAppCallOverlay) { var c = window.__xenoExtractActiveChatContact ? window.__xenoExtractActiveChatContact() : {}; window.__xenoStartWhatsAppCallOverlay(c.name, c.avatar, Boolean(c.isVideo)); }",
                                                    null
                                                )
                                            } else if (!message.isNullOrBlank()) {
                                                Toast.makeText(ctx, message, Toast.LENGTH_SHORT).show()
                                            }
                                        } catch (_: Exception) {}
                                        result?.confirm()
                                        return true
                                    }

                                    override fun onJsConfirm(
                                        view: WebView?,
                                        url: String?,
                                        message: String?,
                                        result: JsResult?
                                    ): Boolean {
                                        result?.confirm()
                                        return true
                                    }

                                    override fun onShowFileChooser(
                                        webView: WebView?,
                                        filePathCallback: ValueCallback<Array<Uri>>?,
                                        fileChooserParams: FileChooserParams?
                                    ): Boolean {
                                        fileChooserCallback?.onReceiveValue(null)
                                        fileChooserCallback = filePathCallback
                                        val intent = fileChooserParams?.createIntent() ?: Intent(Intent.ACTION_GET_CONTENT).apply {
                                            type = "*/*"
                                            addCategory(Intent.CATEGORY_OPENABLE)
                                        }
                                        return try {
                                            fileChooserLauncher.launch(intent)
                                            true
                                        } catch (_: Exception) {
                                            fileChooserCallback?.onReceiveValue(null)
                                            fileChooserCallback = null
                                            false
                                        }
                                    }

                                    override fun onCreateWindow(
                                        view: WebView?,
                                        isDialog: Boolean,
                                        isUserGesture: Boolean,
                                        resultMsg: Message?
                                    ): Boolean {
                                        val transport = resultMsg?.obj as? WebView.WebViewTransport ?: return false
                                        val parentWebView = view ?: return false
                                        val tempWebView = WebView(parentWebView.context).apply {
                                            settings.javaScriptEnabled = true
                                            settings.domStorageEnabled = true
                                            settings.userAgentString = parentWebView.settings.userAgentString
                                            webViewClient = object : WebViewClient() {
                                                override fun shouldOverrideUrlLoading(
                                                    childView: WebView?,
                                                    request: WebResourceRequest?
                                                ): Boolean {
                                                    val targetUrl = request?.url?.toString() ?: return false
                                                    if (targetUrl.startsWith("http://") || targetUrl.startsWith("https://")) {
                                                        if (isWhatsapp && (targetUrl.contains("whatsapp.com/download") || targetUrl.contains("whatsapp.com/android"))) {
                                                            return true
                                                        }
                                                        parentWebView.loadUrl(
                                                            targetUrl,
                                                            if (isWhatsapp) WHATSAPP_WEB_HEADERS else emptyMap()
                                                        )
                                                    }
                                                    try {
                                                        childView?.destroy()
                                                    } catch (_: Exception) {}
                                                    return true
                                                }
                                            }
                                        }
                                        transport.webView = tempWebView
                                        resultMsg.sendToTarget()
                                        return true
                                    }

                                    override fun onShowCustomView(
                                        view: View?,
                                        callback: CustomViewCallback?
                                    ) {
                                        if (customVideoView != null) {
                                            try {
                                                callback?.onCustomViewHidden()
                                            } catch (_: Exception) {}
                                            return
                                        }
                                        customVideoView = view
                                        customVideoViewCallback = callback
                                        isWebVideoFullscreen = true
                                        this@apply.keepScreenOn = true
                                        applyVideoFullscreenSystemUi(true)
                                    }

                                    override fun onHideCustomView() {
                                        try {
                                            customVideoViewCallback?.onCustomViewHidden()
                                        } catch (_: Exception) {}
                                        customVideoView = null
                                        customVideoViewCallback = null
                                        isWebVideoFullscreen = false
                                        if (!isCallActive) {
                                            this@apply.keepScreenOn = false
                                        }
                                        applyVideoFullscreenSystemUi(false)
                                        this@apply.evaluateJavascript(
                                            "if (window.__xenoSetYtFullscreenState) window.__xenoSetYtFullscreenState(false);",
                                            null
                                        )
                                    }

                                    override fun getDefaultVideoPoster(): Bitmap? {
                                        return try {
                                            Bitmap.createBitmap(1, 1, Bitmap.Config.ARGB_8888)
                                        } catch (_: Exception) {
                                            super.getDefaultVideoPoster()
                                        }
                                    }

                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                        return true
                                    }
                                }

                                val startUrl = when {
                                    isWhatsapp -> "https://web.whatsapp.com/"
                                    isDiscord -> if (instance.lastUrl.startsWith("http") && instance.lastUrl.contains("discord.com", ignoreCase = true) && !instance.lastUrl.contains("/download", ignoreCase = true)) {
                                        instance.lastUrl
                                    } else {
                                        "https://discord.com/app"
                                    }
                                    isYoutube -> if (instance.lastUrl.startsWith("http") && (instance.lastUrl.contains("youtube.com", ignoreCase = true) || instance.lastUrl.contains("youtu.be", ignoreCase = true))) {
                                        instance.lastUrl
                                    } else {
                                        "https://m.youtube.com/"
                                    }
                                    isFacebook -> if (instance.lastUrl.startsWith("http") && instance.lastUrl.contains("facebook.com", ignoreCase = true)) {
                                        instance.lastUrl
                                    } else {
                                        "https://m.facebook.com/"
                                    }
                                    else -> instance.lastUrl.ifBlank { instance.targetUrl }
                                }
                                val extraHeaders = if (isWhatsapp) {
                                    WHATSAPP_WEB_HEADERS
                                } else emptyMap()

                                if (extraHeaders.isNotEmpty()) {
                                    loadUrl(startUrl, extraHeaders)
                                } else {
                                    loadUrl(startUrl)
                                }
                                webViewInstance = this
                            }
                            }
                        },
                        update = { wv ->
                            webViewInstance = wv
                            canGoBack = wv.canGoBack()
                        }
                    )
                }
            }

            if (isYoutube && showYoutubeOfflineLibrary) {
                YouTubeOfflineDesktopView(
                    videos = youtubeOfflineVideos,
                    activeDownloads = youtubeActiveDownloads,
                    pausedDownloads = youtubePausedDownloads,
                    isOfflineNetwork = isYoutubeNetworkOffline,
                    selectedVideo = selectedOfflineYtVideo,
                    onSelectVideo = { selectedOfflineYtVideo = it },
                    onDeleteVideo = { videoId ->
                        YouTubeOfflineRepository.deleteOfflineVideo(context, videoId)
                        if (selectedOfflineYtVideo?.videoId == videoId) {
                            selectedOfflineYtVideo = youtubeOfflineVideos.firstOrNull { it.videoId != videoId }
                        }
                    },
                    onPauseDownload = { YouTubeOfflineRepository.pauseVideoDownload(it) },
                    onResumeDownload = { YouTubeOfflineRepository.resumeVideoDownload(it) },
                    onCancelDownload = { YouTubeOfflineRepository.cancelVideoDownload(it) },
                    onReturnToLiveYouTube = {
                        val online = YouTubeOfflineRepository.isDeviceOnline(context)
                        isYoutubeNetworkOffline = !online
                        isWebVideoFullscreen = false
                        applyVideoFullscreenSystemUi(false)
                        if (online) {
                            showYoutubeOfflineLibrary = false
                            webViewInstance?.reload()
                        } else {
                            showYoutubeOfflineLibrary = false
                            webViewInstance?.reload()
                        }
                    },
                    onFullscreenChanged = { fs ->
                        isWebVideoFullscreen = fs
                        applyVideoFullscreenSystemUi(fs)
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else if (isLoading && loadProgress < 25 && !hasRenderCrash && customVideoView == null && !isWebVideoFullscreen) {
                CloneWorkspaceLoadingOverlay(
                    isWhatsapp = isWhatsapp,
                    displayName = instance.displayName,
                    badgeColor = badgeColor,
                    modifier = Modifier.align(Alignment.Center)
                )
            }

            // Native HTML5 Fullscreen Video CustomView Overlay (keeps WebView mounted underneath)
            customVideoView?.let { activeCustomView ->
                CloneFullscreenVideoOverlay(activeCustomView = activeCustomView)
            }
        }
    }
}

