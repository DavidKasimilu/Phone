package com.example.ui.screens

import android.content.Context
import android.graphics.BitmapFactory
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.widget.MediaController
import android.widget.Toast
import android.widget.VideoView
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.DownloadDone
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SmartDisplay
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.nio.ByteBuffer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Brush
import kotlinx.coroutines.withContext

data class YouTubeOfflineVideo(
    val videoId: String,
    val title: String,
    val channelName: String,
    val durationText: String,
    val localVideoPath: String,
    val localThumbnailPath: String?,
    val fileSizeBytes: Long,
    val downloadedAt: Long
)

object YouTubeOfflineRepository {
    private const val PREFS_NAME = "xeno_youtube_offline_prefs"
    private const val KEY_VIDEOS_JSON = "offline_videos_json"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _downloadsFlow = MutableStateFlow<List<YouTubeOfflineVideo>>(emptyList())
    val downloadsFlow: StateFlow<List<YouTubeOfflineVideo>> = _downloadsFlow.asStateFlow()

    // Maps videoId -> download progress (0..100)
    private val _activeDownloadsFlow = MutableStateFlow<Map<String, Int>>(emptyMap())
    val activeDownloadsFlow: StateFlow<Map<String, Int>> = _activeDownloadsFlow.asStateFlow()

    fun updateActiveDownloadProgress(cleanId: String, newPct: Int) {
        val current = _activeDownloadsFlow.value[cleanId]
        if (current == null || kotlin.math.abs(newPct - current) >= 5 || newPct >= 95 || newPct <= 5) {
            _activeDownloadsFlow.value = _activeDownloadsFlow.value + (cleanId to newPct)
        }
    }

    // Tracks videoIds that are currently paused
    private val _pausedDownloadsFlow = MutableStateFlow<Set<String>>(emptySet())
    val pausedDownloadsFlow: StateFlow<Set<String>> = _pausedDownloadsFlow.asStateFlow()

    // Tracks videoIds that have been cancelled
    private val _cancelledDownloadsFlow = MutableStateFlow<Set<String>>(emptySet())

    fun pauseVideoDownload(videoId: String) {
        val cleanId = videoId.trim().substringBefore("&").substringBefore("?").substringBefore("/")
        if (cleanId.isNotBlank()) {
            _pausedDownloadsFlow.value = _pausedDownloadsFlow.value + cleanId
        }
    }

    fun resumeVideoDownload(videoId: String) {
        val cleanId = videoId.trim().substringBefore("&").substringBefore("?").substringBefore("/")
        if (cleanId.isNotBlank()) {
            _pausedDownloadsFlow.value = _pausedDownloadsFlow.value - cleanId
        }
    }

    fun cancelVideoDownload(videoId: String) {
        val cleanId = videoId.trim().substringBefore("&").substringBefore("?").substringBefore("/")
        if (cleanId.isNotBlank()) {
            _cancelledDownloadsFlow.value = _cancelledDownloadsFlow.value + cleanId
            _pausedDownloadsFlow.value = _pausedDownloadsFlow.value - cleanId
            _activeDownloadsFlow.value = _activeDownloadsFlow.value - cleanId
        }
    }

    fun isVideoPaused(videoId: String): Boolean {
        val cleanId = videoId.trim().substringBefore("&").substringBefore("?").substringBefore("/")
        return _pausedDownloadsFlow.value.contains(cleanId)
    }

    // Live stream URLs captured from WebView playback (videoId -> CapturedMediaStreams)
    private data class CapturedMediaStreams(
        var progressiveMp4Url: String? = null,
        var adaptiveVideoMp4Url: String? = null,
        var adaptiveAudioMp4Url: String? = null,
        var userAgent: String = ""
    )

    private val capturedStreamsByVideoId = ConcurrentHashMap<String, CapturedMediaStreams>()
    @Volatile
    private var latestCapturedStreams = CapturedMediaStreams()

    @Volatile
    private var latestVisitorData: String = ""

    @Volatile
    private var latestSignatureTimestamp: Int = 20073

    fun updateSessionHints(visitorData: String, stsStr: String) {
        val cleanVisitor = visitorData.trim()
        if (cleanVisitor.isNotBlank() && cleanVisitor != "null" && cleanVisitor != "undefined") {
            latestVisitorData = cleanVisitor
        }
        val parsedSts = stsStr.trim().toIntOrNull()
        if (parsedSts != null && parsedSts > 18000) {
            latestSignatureTimestamp = parsedSts
        }
    }

    /**
     * Checks if a `googlevideo.com` URL is a true progressive stream that contains BOTH video and audio tracks
     * (`itag=18` [360p MP4+AAC], `itag=22` [720p MP4+AAC], `itag=37`, `itag=59`, `itag=78`).
     * Adaptive `mime=video/mp4` URLs (`itag=133..137, 160, 298, 299, 394..399`) are video-only and must be muxed with audio.
     */
    fun isProgressiveMuxedStreamUrl(url: String): Boolean {
        if (url.isBlank()) return false
        if (!url.contains("googlevideo.com/videoplayback")) {
            return url.startsWith("http://") || url.startsWith("https://")
        }
        val itag = Regex("[?&]itag=(\\d+)").find(url)?.groupValues?.getOrNull(1)?.toIntOrNull() ?: 0
        return itag in setOf(18, 22, 37, 59, 78)
    }

    /**
     * Verifies that a downloaded file is a valid MP4/M4A media container (contains ISO BMFF `ftyp`, `moof`, `styp`, or `mdat` box
     * in the initial header bytes) rather than an HTML error page, JSON error payload, or SABR protobuf response.
     */
    private fun isValidMp4Container(file: File, minBytes: Long = 2048L): Boolean {
        if (!file.exists() || file.length() < minBytes) return false
        return try {
            val header = ByteArray(64)
            val readCount = file.inputStream().use { it.read(header) }
            if (readCount < 12) return false
            val ascii = String(header, 0, readCount, Charsets.ISO_8859_1)
            if (ascii.startsWith("<!DOCTYPE", ignoreCase = true) ||
                ascii.startsWith("<html", ignoreCase = true) ||
                ascii.startsWith("https://", ignoreCase = true) ||
                ascii.startsWith("http://", ignoreCase = true) ||
                ascii.trimStart().startsWith("{")
            ) {
                return false
            }
            ascii.contains("ftyp") || ascii.contains("moof") || ascii.contains("styp") || ascii.contains("moov") || ascii.contains("mdat")
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Inspects a local MP4 file with Android's native `MediaExtractor` to verify that it contains
     * a playable `audio/` track (`audio/mp4a-latm`, `audio/mpeg`, etc.).
     */
    fun hasAudioTrack(mp4File: File): Boolean {
        if (!mp4File.exists() || mp4File.length() <= 1024L) return false
        var extractor: MediaExtractor? = null
        return try {
            extractor = MediaExtractor().apply { setDataSource(mp4File.absolutePath) }
            var foundAudio = false
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/", ignoreCase = true)) {
                    foundAudio = true
                    break
                }
            }
            foundAudio
        } catch (_: Exception) {
            false
        } finally {
            try { extractor?.release() } catch (_: Exception) {}
        }
    }

    /**
     * Inspects a local MP4 file with Android's native `MediaExtractor` to verify that it contains
     * a playable `video/` track.
     */
    fun hasVideoTrack(mp4File: File): Boolean {
        if (!mp4File.exists() || mp4File.length() <= 1024L) return false
        var extractor: MediaExtractor? = null
        return try {
            extractor = MediaExtractor().apply { setDataSource(mp4File.absolutePath) }
            var foundVideo = false
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/", ignoreCase = true)) {
                    foundVideo = true
                    break
                }
            }
            foundVideo
        } catch (_: Exception) {
            false
        } finally {
            try { extractor?.release() } catch (_: Exception) {}
        }
    }

    /**
     * Dedicated Helper Function (`downloadYouTubeVideoWithSoundHelper`):
     * Guarantees that downloaded YouTube videos include both video and sound:
     * 1. Distinguishes true progressive muxed MP4 streams (`itag=18`, `itag=22`) from adaptive video-only streams
     *    (`itag=134`, `135`, `136`, `160`) so an adaptive video-only stream is never saved without its audio track.
     * 2. Verifies any downloaded progressive MP4 using `hasAudioTrack(file)` via `MediaExtractor`.
     * 3. If a downloaded video stream lacks an embedded audio track, automatically downloads the best AAC `audio/mp4`
     *    stream (`itag=140`, `139`, `141`) and muxes the video + audio tracks into a single MP4 with sound using
     *    `muxVideoAndAudioMp4`.
     */
    private fun downloadYouTubeVideoWithSoundHelper(
        cleanId: String,
        progressiveCandidates: List<Pair<String, String>>,
        adaptiveVideoCandidates: List<Pair<String, String>>,
        adaptiveAudioCandidates: List<Pair<String, String>>,
        cookies: String,
        tempFile: File,
        tempVideoOnlyFile: File,
        tempAudioOnlyFile: File
    ): Boolean {
        // Step 1: Try progressive (single-file video+audio MP4) candidates first
        for ((candUrl, candUa) in progressiveCandidates) {
            if (candUrl.isBlank()) continue
            if (downloadStreamWithRangeFallback(
                    urlStr = candUrl,
                    destFile = tempFile,
                    userAgent = candUa,
                    cookies = cookies
                ) { progressPct ->
                    val mapped = (15 + (progressPct * 0.80f).toInt()).coerceIn(15, 95)
                    updateActiveDownloadProgress(cleanId, mapped)
                }
            ) {
                if (hasAudioTrack(tempFile)) {
                    // Confirmed: single MP4 contains both video and audio!
                    return true
                } else if (hasVideoTrack(tempFile) || isValidMp4Container(tempFile, 16384L)) {
                    // The stream only contained video; move it to tempVideoOnlyFile and attach an audio track below
                    if (tempVideoOnlyFile.exists()) tempVideoOnlyFile.delete()
                    tempFile.renameTo(tempVideoOnlyFile)
                    break
                }
            }
        }

        // Step 2: If we already have a downloaded video-only file from Step 1, or if we need to download from adaptiveVideoCandidates,
        // pair it with an AAC audio track and mux them together so the final MP4 always has sound.
        val hasPreDownloadedVideo = tempVideoOnlyFile.exists() && tempVideoOnlyFile.length() > 4096L &&
            (hasVideoTrack(tempVideoOnlyFile) || isValidMp4Container(tempVideoOnlyFile, 4096L))
        val videoSourcesToTry: List<Pair<String, String>?> = if (hasPreDownloadedVideo) {
            listOf(null) + adaptiveVideoCandidates
        } else {
            adaptiveVideoCandidates
        }

        for (videoCandidate in videoSourcesToTry) {
            val videoReady = if (videoCandidate == null) {
                tempVideoOnlyFile.exists() && tempVideoOnlyFile.length() > 4096L
            } else {
                val (vUrl, vUa) = videoCandidate
                if (vUrl.isBlank()) continue
                downloadStreamWithRangeFallback(
                    urlStr = vUrl,
                    destFile = tempVideoOnlyFile,
                    userAgent = vUa,
                    cookies = cookies
                ) { progressPct ->
                    val mapped = (15 + (progressPct * 0.58f).toInt()).coerceIn(15, 73)
                    updateActiveDownloadProgress(cleanId, mapped)
                }
            }

            if (videoReady && tempVideoOnlyFile.exists() && tempVideoOnlyFile.length() > 4096L) {
                // Check if this video file already has an embedded audio track
                if (hasAudioTrack(tempVideoOnlyFile)) {
                    if (tempFile.exists()) tempFile.delete()
                    tempVideoOnlyFile.renameTo(tempFile)
                    return true
                }

                // Download an AAC M4A audio stream and mux it with tempVideoOnlyFile
                for ((aUrl, aUa) in adaptiveAudioCandidates) {
                    if (aUrl.isBlank()) continue
                    val audioOk = downloadStreamWithRangeFallback(
                        urlStr = aUrl,
                        destFile = tempAudioOnlyFile,
                        userAgent = aUa,
                        cookies = cookies
                    ) { progressPct ->
                        val mapped = (73 + (progressPct * 0.19f).toInt()).coerceIn(73, 92)
                        updateActiveDownloadProgress(cleanId, mapped)
                    }
                    if (audioOk && tempAudioOnlyFile.exists() && tempAudioOnlyFile.length() > 512L) {
                        updateActiveDownloadProgress(cleanId, 95)
                        if (muxVideoAndAudioMp4(tempVideoOnlyFile, tempAudioOnlyFile, tempFile)) {
                            if (tempFile.exists() && tempFile.length() > 4096L) {
                                return true
                            }
                        }
                    }
                }

                // No silent fallback: a video without sound is never saved. Try the next video source.
            }
        }

        return false
    }

    /**
     * Called from WebViewClient.onLoadResource whenever YouTube's HTML5 player requests a
     * `googlevideo.com/videoplayback` segment. Ignores SABR/UMP (`ump=1` / `sabr=1`) POST endpoints
     * and strips `&range=`, `&rn=`, `&rbuf=` to yield a signed stream URL.
     */
    fun onCapturedGoogleVideoUrl(pageUrl: String?, resourceUrl: String, userAgent: String) {
        if (!resourceUrl.contains("googlevideo.com/videoplayback")) return
        if (resourceUrl.contains("ump=1") || resourceUrl.contains("sabr=1") || resourceUrl.contains("mime=text")) return
        try {
            val cleanedUrl = sanitizeGoogleVideoUrl(resourceUrl)
            if (!cleanedUrl.startsWith("http")) return

            val videoId = extractVideoIdFromPageUrl(pageUrl ?: "")
            val entry = if (videoId.isNotBlank()) {
                capturedStreamsByVideoId.getOrPut(videoId) { CapturedMediaStreams(userAgent = userAgent) }
            } else {
                latestCapturedStreams
            }
            entry.userAgent = userAgent

            val isProgressiveWithSound = isProgressiveMuxedStreamUrl(cleanedUrl)
            val isVideoMp4 = cleanedUrl.contains("mime=video%2Fmp4", ignoreCase = true) ||
                cleanedUrl.contains("mime=video/mp4", ignoreCase = true)
            val isAudioMp4 = cleanedUrl.contains("mime=audio%2Fmp4", ignoreCase = true) ||
                cleanedUrl.contains("mime=audio/mp4", ignoreCase = true) ||
                cleanedUrl.contains("itag=140&") ||
                cleanedUrl.contains("itag=139&") ||
                cleanedUrl.contains("itag=141&")

            when {
                isProgressiveWithSound -> {
                    entry.progressiveMp4Url = cleanedUrl
                    latestCapturedStreams.progressiveMp4Url = cleanedUrl
                    latestCapturedStreams.userAgent = userAgent
                }
                isVideoMp4 -> {
                    entry.adaptiveVideoMp4Url = cleanedUrl
                    latestCapturedStreams.adaptiveVideoMp4Url = cleanedUrl
                    latestCapturedStreams.userAgent = userAgent
                }
                isAudioMp4 -> {
                    entry.adaptiveAudioMp4Url = cleanedUrl
                    latestCapturedStreams.adaptiveAudioMp4Url = cleanedUrl
                    latestCapturedStreams.userAgent = userAgent
                }
            }
        } catch (_: Exception) {}
    }

    fun sanitizeGoogleVideoUrl(rawUrl: String): String {
        if (!rawUrl.contains("googlevideo.com/videoplayback")) return rawUrl.trim()
        return rawUrl.trim()
            .replace(Regex("([?&])range=[^&]+"), "$1")
            .replace(Regex("([?&])rn=[^&]+"), "$1")
            .replace(Regex("([?&])rbuf=[^&]+"), "$1")
            .replace("?&", "?")
            .replace(Regex("&+"), "&")
            .trimEnd('&', '?')
    }

    private fun extractVideoIdFromPageUrl(url: String): String {
        return when {
            url.contains("v=") -> url.substringAfter("v=").substringBefore("&").substringBefore("#").trim()
            url.contains("/shorts/") -> url.substringAfter("/shorts/").substringBefore("?").substringBefore("/").trim()
            else -> ""
        }
    }

    fun isDeviceOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return true
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val net = cm.activeNetwork ?: return false
                val caps = cm.getNetworkCapabilities(net) ?: return false
                caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            } else {
                @Suppress("DEPRECATION")
                cm.activeNetworkInfo?.isConnected == true
            }
        } catch (_: Exception) {
            true
        }
    }

    private fun getOfflineDir(context: Context): File {
        val dir = context.getExternalFilesDir("youtube_offline")
            ?: File(context.filesDir, "youtube_offline")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    fun loadSavedVideos(context: Context): List<YouTubeOfflineVideo> {
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString(KEY_VIDEOS_JSON, null) ?: run {
            _downloadsFlow.value = emptyList()
            return emptyList()
        }
        val list = mutableListOf<YouTubeOfflineVideo>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val videoPath = obj.optString("localVideoPath", "")
                val file = File(videoPath)
                if (videoPath.isNotBlank() && file.exists() && file.length() > 0L) {
                    list.add(
                        YouTubeOfflineVideo(
                            videoId = obj.optString("videoId", ""),
                            title = obj.optString("title", "YouTube Video"),
                            channelName = obj.optString("channelName", "YouTube"),
                            durationText = obj.optString("durationText", ""),
                            localVideoPath = videoPath,
                            localThumbnailPath = obj.optString("localThumbnailPath", "").takeIf { it.isNotBlank() && File(it).exists() },
                            fileSizeBytes = file.length(),
                            downloadedAt = obj.optLong("downloadedAt", System.currentTimeMillis())
                        )
                    )
                }
            }
        } catch (_: Exception) {}
        _downloadsFlow.value = list
        return list
    }

    private fun saveVideosList(context: Context, list: List<YouTubeOfflineVideo>) {
        val arr = JSONArray()
        for (item in list) {
            val obj = JSONObject().apply {
                put("videoId", item.videoId)
                put("title", item.title)
                put("channelName", item.channelName)
                put("durationText", item.durationText)
                put("localVideoPath", item.localVideoPath)
                put("localThumbnailPath", item.localThumbnailPath ?: "")
                put("fileSizeBytes", item.fileSizeBytes)
                put("downloadedAt", item.downloadedAt)
            }
            arr.put(obj)
        }
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString(KEY_VIDEOS_JSON, arr.toString())
            .apply()
        _downloadsFlow.value = list
    }

    fun deleteOfflineVideo(context: Context, videoId: String) {
        val current = loadSavedVideos(context)
        val target = current.find { it.videoId == videoId }
        target?.let {
            try { File(it.localVideoPath).delete() } catch (_: Exception) {}
            try { it.localThumbnailPath?.let { p -> File(p).delete() } } catch (_: Exception) {}
        }
        val updated = current.filter { it.videoId != videoId }
        saveVideosList(context, updated)
    }

    fun isVideoDownloaded(context: Context, videoId: String): Boolean {
        if (videoId.isBlank()) return false
        return _downloadsFlow.value.any { it.videoId == videoId } ||
                loadSavedVideos(context).any { it.videoId == videoId }
    }

    fun getDownloadProgress(videoId: String): Int {
        return _activeDownloadsFlow.value[videoId] ?: -1
    }

    fun startVideoDownload(
        context: Context,
        mainHandler: Handler,
        videoId: String,
        rawTitle: String,
        rawChannel: String,
        durationSecondsStr: String,
        directStreamUrl: String,
        userAgent: String,
        onCompleted: (Boolean, String) -> Unit = { _, _ -> }
    ) {
        val cleanId = videoId.trim().substringBefore("&").substringBefore("?").substringBefore("/").takeIf { it.isNotBlank() } ?: return
        if (_activeDownloadsFlow.value.containsKey(cleanId)) {
            mainHandler.post {
                Toast.makeText(context, "Already downloading", Toast.LENGTH_SHORT).show()
            }
            return
        }

        val appCtx = context.applicationContext
        _activeDownloadsFlow.value = _activeDownloadsFlow.value + (cleanId to 2)

        mainHandler.post {
            Toast.makeText(
                appCtx,
                "Downloading…",
                Toast.LENGTH_SHORT
            ).show()
        }

        scope.launch {
            var finalTitle = rawTitle.trim().removeSuffix("- YouTube").trim().ifBlank { "YouTube Video ($cleanId)" }
            var finalAuthor = rawChannel.trim().ifBlank { "YouTube Channel" }
            var finalDurationSec = durationSecondsStr.trim().toLongOrNull() ?: 0L
            val offlineDir = getOfflineDir(appCtx)
            val videoFile = File(offlineDir, "yt_${cleanId}.mp4")
            val tempFile = File(offlineDir, "yt_${cleanId}.part")
            val tempVideoOnlyFile = File(offlineDir, "yt_${cleanId}_v.part")
            val tempAudioOnlyFile = File(offlineDir, "yt_${cleanId}_a.part")
            val thumbFile = File(offlineDir, "yt_${cleanId}.jpg")

            try {
                val cookies = try {
                    CookieManager.getInstance().getCookie("https://www.youtube.com")
                        ?: CookieManager.getInstance().getCookie("https://m.youtube.com")
                        ?: ""
                } catch (_: Exception) {
                    ""
                }

                _activeDownloadsFlow.value = _activeDownloadsFlow.value + (cleanId to 6)

                // Parse directStreamUrl if WebView provided a single URL or "videoUrl|||audioUrl" pair
                var pageProgressiveUrl: String? = null
                var pageAdaptiveVideoUrl: String? = null
                var pageAdaptiveAudioUrl: String? = null

                if (directStreamUrl.isNotBlank()) {
                    if (directStreamUrl.contains("|||")) {
                        val parts = directStreamUrl.split("|||")
                        val vPart = sanitizeGoogleVideoUrl(parts.getOrNull(0) ?: "")
                        val aPart = sanitizeGoogleVideoUrl(parts.getOrNull(1) ?: "")
                        if (vPart.startsWith("http") && !vPart.contains("ump=1") && aPart.startsWith("http") && !aPart.contains("ump=1")) {
                            pageAdaptiveVideoUrl = vPart
                            pageAdaptiveAudioUrl = aPart
                        } else if (vPart.startsWith("http") && !vPart.contains("ump=1")) {
                            if (isProgressiveMuxedStreamUrl(vPart)) {
                                pageProgressiveUrl = vPart
                            } else {
                                pageAdaptiveVideoUrl = vPart
                            }
                        }
                    } else {
                        val cleaned = sanitizeGoogleVideoUrl(directStreamUrl)
                        if ((cleaned.startsWith("http://") || cleaned.startsWith("https://")) && !cleaned.contains("ump=1")) {
                            if (isProgressiveMuxedStreamUrl(cleaned)) {
                                pageProgressiveUrl = cleaned
                            } else {
                                pageAdaptiveVideoUrl = cleaned
                            }
                        }
                    }
                }

                // Also check WebView network sniffer cache for this videoId
                val captured = capturedStreamsByVideoId[cleanId] ?: latestCapturedStreams
                if (pageProgressiveUrl.isNullOrBlank() && !captured.progressiveMp4Url.isNullOrBlank()) {
                    pageProgressiveUrl = captured.progressiveMp4Url
                }
                if (pageAdaptiveVideoUrl.isNullOrBlank() && !captured.adaptiveVideoMp4Url.isNullOrBlank()) {
                    pageAdaptiveVideoUrl = captured.adaptiveVideoMp4Url
                }
                if (pageAdaptiveAudioUrl.isNullOrBlank() && !captured.adaptiveAudioMp4Url.isNullOrBlank()) {
                    pageAdaptiveAudioUrl = captured.adaptiveAudioMp4Url
                }

                // Resolve via InnerTube multi-client engine
                _activeDownloadsFlow.value = _activeDownloadsFlow.value + (cleanId to 10)
                val innertubeResult = resolveInnerTubeStream(cleanId, cookies, userAgent)
                var pipedResult = if (innertubeResult == null || (innertubeResult.progressiveCandidates.isEmpty() && innertubeResult.adaptiveAudioCandidates.isEmpty())) {
                    resolvePipedOrInvidiousStream(cleanId)
                } else null

                val primaryMeta = innertubeResult ?: pipedResult
                if (primaryMeta != null) {
                    if (primaryMeta.title.isNotBlank() && (finalTitle.startsWith("YouTube Video") || finalTitle.length < 4)) {
                        finalTitle = primaryMeta.title
                    }
                    if (primaryMeta.author.isNotBlank() && (finalAuthor == "YouTube Channel" || finalAuthor == "YouTube")) {
                        finalAuthor = primaryMeta.author
                    }
                    if (primaryMeta.durationSec > 0L && finalDurationSec <= 0L) {
                        finalDurationSec = primaryMeta.durationSec
                    }
                }

                // Download thumbnail for offline library card
                try {
                    val thumbUrls = listOf(
                        "https://i.ytimg.com/vi/$cleanId/hqdefault.jpg",
                        "https://i.ytimg.com/vi/$cleanId/mqdefault.jpg"
                    )
                    for (tUrl in thumbUrls) {
                        if (downloadBinaryFile(tUrl, thumbFile, userAgent, "", null, sendWebOriginHeaders = false, requireMp4Container = false)) {
                            break
                        }
                    }
                } catch (_: Exception) {}

                _activeDownloadsFlow.value = _activeDownloadsFlow.value + (cleanId to 15)

                // Build candidate lists for downloadYouTubeVideoWithSoundHelper:
                // Prioritize InnerTube native client streams (ANDROID_VR / IOS) first because they are unthrottled and require no PO Token
                val progressiveCandidates = mutableListOf<Pair<String, String>>()
                if (innertubeResult != null) {
                    progressiveCandidates.addAll(innertubeResult.progressiveCandidates)
                }
                if (!pageProgressiveUrl.isNullOrBlank()) {
                    progressiveCandidates.add(pageProgressiveUrl to userAgent)
                }
                if (pipedResult != null) {
                    progressiveCandidates.addAll(pipedResult.progressiveCandidates)
                }

                val adaptiveVideoCandidates = mutableListOf<Pair<String, String>>()
                if (innertubeResult != null) {
                    adaptiveVideoCandidates.addAll(innertubeResult.adaptiveVideoCandidates)
                }
                if (!pageAdaptiveVideoUrl.isNullOrBlank()) {
                    adaptiveVideoCandidates.add(pageAdaptiveVideoUrl to userAgent)
                }
                if (pipedResult != null) {
                    adaptiveVideoCandidates.addAll(pipedResult.adaptiveVideoCandidates)
                }

                val adaptiveAudioCandidates = mutableListOf<Pair<String, String>>()
                if (innertubeResult != null) {
                    adaptiveAudioCandidates.addAll(innertubeResult.adaptiveAudioCandidates)
                }
                if (!pageAdaptiveAudioUrl.isNullOrBlank()) {
                    adaptiveAudioCandidates.add(pageAdaptiveAudioUrl to userAgent)
                }
                if (!captured.adaptiveAudioMp4Url.isNullOrBlank() && captured.adaptiveAudioMp4Url != pageAdaptiveAudioUrl) {
                    adaptiveAudioCandidates.add(captured.adaptiveAudioMp4Url!! to (captured.userAgent.ifBlank { userAgent }))
                }
                if (pipedResult != null) {
                    adaptiveAudioCandidates.addAll(pipedResult.adaptiveAudioCandidates)
                }

                var downloadedOk = downloadYouTubeVideoWithSoundHelper(
                    cleanId = cleanId,
                    progressiveCandidates = progressiveCandidates,
                    adaptiveVideoCandidates = adaptiveVideoCandidates,
                    adaptiveAudioCandidates = adaptiveAudioCandidates,
                    cookies = cookies,
                    tempFile = tempFile,
                    tempVideoOnlyFile = tempVideoOnlyFile,
                    tempAudioOnlyFile = tempAudioOnlyFile
                )

                // Second-chance fallback via Invidious/Piped public APIs if not yet queried
                if (!downloadedOk && pipedResult == null) {
                    pipedResult = resolvePipedOrInvidiousStream(cleanId)
                    if (pipedResult != null) {
                        downloadedOk = downloadYouTubeVideoWithSoundHelper(
                            cleanId = cleanId,
                            progressiveCandidates = pipedResult.progressiveCandidates,
                            adaptiveVideoCandidates = pipedResult.adaptiveVideoCandidates,
                            adaptiveAudioCandidates = pipedResult.adaptiveAudioCandidates,
                            cookies = "",
                            tempFile = tempFile,
                            tempVideoOnlyFile = tempVideoOnlyFile,
                            tempAudioOnlyFile = tempAudioOnlyFile
                        )
                    }
                }

                try { if (tempVideoOnlyFile.exists()) tempVideoOnlyFile.delete() } catch (_: Exception) {}
                try { if (tempAudioOnlyFile.exists()) tempAudioOnlyFile.delete() } catch (_: Exception) {}

                if (downloadedOk && tempFile.exists() && tempFile.length() > 1024L && hasAudioTrack(tempFile)) {
                    if (videoFile.exists()) videoFile.delete()
                    tempFile.renameTo(videoFile)

                    val durationFormatted = formatDurationSeconds(finalDurationSec)
                    val newEntry = YouTubeOfflineVideo(
                        videoId = cleanId,
                        title = finalTitle,
                        channelName = finalAuthor,
                        durationText = durationFormatted,
                        localVideoPath = videoFile.absolutePath,
                        localThumbnailPath = thumbFile.absolutePath.takeIf { thumbFile.exists() && thumbFile.length() > 0L },
                        fileSizeBytes = videoFile.length(),
                        downloadedAt = System.currentTimeMillis()
                    )

                    val existing = loadSavedVideos(appCtx).filter { it.videoId != cleanId }
                    saveVideosList(appCtx, listOf(newEntry) + existing)

                    _activeDownloadsFlow.value = _activeDownloadsFlow.value - cleanId
                    mainHandler.post {
                        Toast.makeText(
                            appCtx,
                            "Downloaded",
                            Toast.LENGTH_SHORT
                        ).show()
                        onCompleted(true, finalTitle)
                    }
                } else {
                    try { tempFile.delete() } catch (_: Exception) {}
                    _activeDownloadsFlow.value = _activeDownloadsFlow.value - cleanId
                    mainHandler.post {
                        Toast.makeText(
                            appCtx,
                            "Couldn't download with sound. Let the video play a few seconds, then try again.",
                            Toast.LENGTH_LONG
                        ).show()
                        onCompleted(false, finalTitle)
                    }
                }
            } catch (e: Exception) {
                try { tempFile.delete() } catch (_: Exception) {}
                try { tempVideoOnlyFile.delete() } catch (_: Exception) {}
                try { tempAudioOnlyFile.delete() } catch (_: Exception) {}
                _activeDownloadsFlow.value = _activeDownloadsFlow.value - cleanId
                mainHandler.post {
                    Toast.makeText(
                        appCtx,
                        "Download error: ${e.localizedMessage ?: "Failed"}",
                        Toast.LENGTH_SHORT
                    ).show()
                    onCompleted(false, finalTitle)
                }
            }
        }
    }

    private data class InnerTubeStreamInfo(
        val progressiveCandidates: List<Pair<String, String>>,
        val adaptiveVideoCandidates: List<Pair<String, String>>,
        val adaptiveAudioCandidates: List<Pair<String, String>>,
        val title: String,
        val author: String,
        val durationSec: Long
    )

    private fun fetchFreshVisitorDataIfNeeded(): String {
        if (latestVisitorData.isNotBlank()) return latestVisitorData
        return try {
            val conn = (URL("https://www.youtube.com/sw.js_data").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 5000
                readTimeout = 5000
                setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36")
            }
            if (conn.responseCode in 200..299) {
                val raw = conn.inputStream.bufferedReader().use { it.readText() }
                val match = Regex("\"([A-Za-z0-9_-]{16,}%3D%3D|Cgt[A-Za-z0-9_-]{8,})\"").find(raw)
                val found = match?.groupValues?.getOrNull(1) ?: ""
                if (found.isNotBlank()) {
                    latestVisitorData = found
                }
                found
            } else ""
        } catch (_: Exception) {
            ""
        }
    }

    private fun resolveInnerTubeStream(videoId: String, cookies: String, webUserAgent: String): InnerTubeStreamInfo? {
        data class ClientProfile(
            val clientName: String,
            val clientVersion: String,
            val clientIdHeader: String,
            val userAgent: String,
            val osName: String,
            val osVersion: String,
            val androidSdkVersion: Int? = null,
            val deviceMake: String = "",
            val deviceModel: String = "",
            val useCookies: Boolean = false,
            val sendOriginHeader: Boolean = false,
            val sendSignatureTimestamp: Boolean = false,
            val thirdPartyEmbedUrl: String? = null,
            val endpointUrl: String = "https://www.youtube.com/youtubei/v1/player?prettyPrint=false"
        )

        val visitorData = fetchFreshVisitorDataIfNeeded()

        val profiles = listOf(
            // 1. ANDROID_VR 1.60.19 (Oculus Quest 3) — returns direct progressive itag 18 & adaptive H.264/AAC streams without PO Token
            ClientProfile(
                clientName = "ANDROID_VR",
                clientVersion = "1.60.19",
                clientIdHeader = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                osName = "Android",
                osVersion = "12L",
                androidSdkVersion = 32,
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                useCookies = false,
                sendOriginHeader = false,
                sendSignatureTimestamp = false,
                endpointUrl = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false"
            ),
            // 2. IOS 20.10.4 — returns direct progressive & adaptive MP4 streams
            ClientProfile(
                clientName = "IOS",
                clientVersion = "20.10.4",
                clientIdHeader = "5",
                userAgent = "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)",
                osName = "iPhone",
                osVersion = "18.3.2.22D82",
                deviceMake = "Apple",
                deviceModel = "iPhone16,2",
                useCookies = false,
                sendOriginHeader = false,
                sendSignatureTimestamp = false,
                endpointUrl = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false"
            ),
            // 3. ANDROID_VR 1.62.27 via www.youtube.com
            ClientProfile(
                clientName = "ANDROID_VR",
                clientVersion = "1.62.27",
                clientIdHeader = "28",
                userAgent = "com.google.android.apps.youtube.vr.oculus/1.62.27 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip",
                osName = "Android",
                osVersion = "12L",
                androidSdkVersion = 32,
                deviceMake = "Oculus",
                deviceModel = "Quest 3",
                useCookies = false,
                sendOriginHeader = false,
                sendSignatureTimestamp = false
            ),
            // 4. ANDROID 20.10.38 WITHOUT cookies
            ClientProfile(
                clientName = "ANDROID",
                clientVersion = "20.10.38",
                clientIdHeader = "3",
                userAgent = "com.google.android.youtube/20.10.38 (Linux; U; Android 14; en_US) gzip",
                osName = "Android",
                osVersion = "14",
                androidSdkVersion = 34,
                useCookies = false,
                sendOriginHeader = false,
                sendSignatureTimestamp = false,
                endpointUrl = "https://youtubei.googleapis.com/youtubei/v1/player?prettyPrint=false"
            ),
            // 5. TVHTML5_SIMPLY_EMBEDDED_PLAYER
            ClientProfile(
                clientName = "TVHTML5_SIMPLY_EMBEDDED_PLAYER",
                clientVersion = "2.0",
                clientIdHeader = "85",
                userAgent = "Mozilla/5.0 (PlayStation; PlayStation 5/2.26) AppleWebKit/605.1.15 (KHTML, like Gecko) Version/13.0 Safari/605.1.15",
                osName = "PlayStation",
                osVersion = "2.26",
                useCookies = false,
                sendOriginHeader = true,
                sendSignatureTimestamp = true,
                thirdPartyEmbedUrl = "https://www.youtube.com/embed/$videoId"
            ),
            // 6. WEB_EMBEDDED_PLAYER
            ClientProfile(
                clientName = "WEB_EMBEDDED_PLAYER",
                clientVersion = "1.20250201.01.00",
                clientIdHeader = "56",
                userAgent = webUserAgent.ifBlank { "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36" },
                osName = "Android",
                osVersion = "14",
                useCookies = false,
                sendOriginHeader = true,
                sendSignatureTimestamp = true,
                thirdPartyEmbedUrl = "https://www.youtube.com/embed/$videoId"
            )
        )

        val allProgressive = mutableListOf<Pair<String, String>>()
        val allAdaptiveVideo = mutableListOf<Pair<String, String>>()
        val allAdaptiveAudio = mutableListOf<Pair<String, String>>()
        var resolvedTitle = ""
        var resolvedAuthor = ""
        var resolvedLengthSec = 0L
        var successfulProfiles = 0

        for (profile in profiles) {
            if (profile.useCookies && cookies.isBlank()) continue
            try {
                val url = URL(profile.endpointUrl)
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 9000
                    readTimeout = 9000
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", profile.userAgent)
                    setRequestProperty("X-YouTube-Client-Name", profile.clientIdHeader)
                    setRequestProperty("X-YouTube-Client-Version", profile.clientVersion)
                    setRequestProperty("X-Goog-Api-Format-Version", "2")
                    if (visitorData.isNotBlank()) {
                        setRequestProperty("X-Goog-Visitor-Id", visitorData)
                    }
                    if (profile.sendOriginHeader) {
                        setRequestProperty("Origin", "https://www.youtube.com")
                        setRequestProperty("Referer", profile.thirdPartyEmbedUrl ?: "https://www.youtube.com/")
                    }
                    if (profile.useCookies && cookies.isNotBlank()) {
                        setRequestProperty("Cookie", cookies)
                    }
                }

                val clientObj = JSONObject().apply {
                    put("clientName", profile.clientName)
                    put("clientVersion", profile.clientVersion)
                    put("userAgent", profile.userAgent)
                    put("osName", profile.osName)
                    put("osVersion", profile.osVersion)
                    put("hl", "en")
                    put("gl", "US")
                    put("utcOffsetMinutes", 0)
                    if (visitorData.isNotBlank()) {
                        put("visitorData", visitorData)
                    }
                    if (profile.androidSdkVersion != null) {
                        put("androidSdkVersion", profile.androidSdkVersion)
                    }
                    if (profile.deviceMake.isNotBlank()) {
                        put("deviceMake", profile.deviceMake)
                    }
                    if (profile.deviceModel.isNotBlank()) {
                        put("deviceModel", profile.deviceModel)
                    }
                }

                val contextObj = JSONObject().apply {
                    put("client", clientObj)
                    if (profile.thirdPartyEmbedUrl != null) {
                        put("thirdParty", JSONObject().apply {
                            put("embedUrl", profile.thirdPartyEmbedUrl)
                        })
                    }
                }

                val payload = JSONObject().apply {
                    put("videoId", videoId)
                    put("context", contextObj)
                    if (profile.sendSignatureTimestamp) {
                        put("playbackContext", JSONObject().apply {
                            put("contentPlaybackContext", JSONObject().apply {
                                put("html5Preference", "HTML5_PREF_WANTS")
                                put("signatureTimestamp", latestSignatureTimestamp)
                            })
                        })
                    }
                    put("contentCheckOk", true)
                    put("racyCheckOk", true)
                }

                OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
                    writer.write(payload.toString())
                    writer.flush()
                }

                if (conn.responseCode in 200..299) {
                    val responseStr = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(responseStr)

                    val respVisitor = json.optJSONObject("responseContext")?.optString("visitorData", "") ?: ""
                    if (respVisitor.isNotBlank() && latestVisitorData.isBlank()) {
                        latestVisitorData = respVisitor
                    }

                    val videoDetails = json.optJSONObject("videoDetails")
                    val title = videoDetails?.optString("title", "") ?: ""
                    val author = videoDetails?.optString("author", "") ?: ""
                    val lengthSec = videoDetails?.optString("lengthSeconds", "0")?.toLongOrNull() ?: 0L
                    if (resolvedTitle.isBlank() && title.isNotBlank()) resolvedTitle = title
                    if (resolvedAuthor.isBlank() && author.isNotBlank()) resolvedAuthor = author
                    if (resolvedLengthSec <= 0L && lengthSec > 0L) resolvedLengthSec = lengthSec

                    val streamingData = json.optJSONObject("streamingData")
                    var foundAnyInProfile = false

                    // 1. Progressive formats (single MP4 containing both video + audio, e.g. itag 18 or 22)
                    val formats = streamingData?.optJSONArray("formats")
                    if (formats != null) {
                        val sortedFormats = mutableListOf<JSONObject>()
                        for (i in 0 until formats.length()) {
                            formats.optJSONObject(i)?.let { sortedFormats.add(it) }
                        }
                        sortedFormats.sortByDescending { fmt ->
                            val mime = fmt.optString("mimeType", "")
                            val itag = fmt.optInt("itag", 0)
                            when {
                                itag == 18 -> 100 // 360p MP4 with audio (fastest & most reliable)
                                itag == 22 -> 95  // 720p MP4 with audio
                                mime.contains("video/mp4") -> 80
                                else -> 40
                            }
                        }
                        for (fmt in sortedFormats) {
                            val directUrl = fmt.optString("url", "")
                            if (directUrl.startsWith("http")) {
                                allProgressive.add(directUrl to profile.userAgent)
                                foundAnyInProfile = true
                            }
                        }
                    }

                    // 2. Adaptive formats (separate video/mp4 and audio/mp4 streams)
                    val adaptive = streamingData?.optJSONArray("adaptiveFormats")
                    if (adaptive != null) {
                        val videoFmts = mutableListOf<JSONObject>()
                        val audioFmts = mutableListOf<JSONObject>()
                        for (i in 0 until adaptive.length()) {
                            val fmt = adaptive.optJSONObject(i) ?: continue
                            val directUrl = fmt.optString("url", "")
                            if (!directUrl.startsWith("http")) continue
                            val mime = fmt.optString("mimeType", "")
                            if (mime.startsWith("video/mp4", ignoreCase = true)) {
                                videoFmts.add(fmt)
                            } else if (mime.startsWith("audio/mp4", ignoreCase = true)) {
                                audioFmts.add(fmt)
                            }
                        }

                        // Prefer H.264 (avc1) 360p/480p/720p for fast download and universal hardware playback
                        videoFmts.sortByDescending { fmt ->
                            val itag = fmt.optInt("itag", 0)
                            val mime = fmt.optString("mimeType", "")
                            val isAvc = mime.contains("avc1", ignoreCase = true)
                            when {
                                itag == 134 -> 100 // 360p H.264 MP4
                                itag == 135 -> 95  // 480p H.264 MP4
                                itag == 136 -> 90  // 720p H.264 MP4
                                itag == 160 -> 80  // 144p H.264 MP4
                                isAvc -> 75
                                else -> 50
                            }
                        }
                        for (vFmt in videoFmts) {
                            allAdaptiveVideo.add(vFmt.optString("url", "") to profile.userAgent)
                            foundAnyInProfile = true
                        }

                        audioFmts.sortByDescending { fmt ->
                            val itag = fmt.optInt("itag", 0)
                            if (itag == 140) 100 else 80
                        }
                        for (aFmt in audioFmts) {
                            val aUrl = aFmt.optString("url", "")
                            if (aUrl.startsWith("http")) {
                                allAdaptiveAudio.add(aUrl to profile.userAgent)
                            }
                        }
                    }

                    if (foundAnyInProfile) {
                        successfulProfiles++
                        if (successfulProfiles >= 2) break
                    }
                }
            } catch (_: Exception) {}
        }

        if (allProgressive.isNotEmpty() || allAdaptiveVideo.isNotEmpty()) {
            return InnerTubeStreamInfo(
                progressiveCandidates = allProgressive,
                adaptiveVideoCandidates = allAdaptiveVideo,
                adaptiveAudioCandidates = allAdaptiveAudio,
                title = resolvedTitle,
                author = resolvedAuthor,
                durationSec = resolvedLengthSec
            )
        }
        return null
    }

    /**
     * Secondary fallback using public Invidious and Piped JSON stream endpoints in case direct InnerTube
     * is rate-limited on the current network.
     */
    private fun resolvePipedOrInvidiousStream(videoId: String): InnerTubeStreamInfo? {
        val defaultUa = "Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/131.0.0.0 Mobile Safari/537.36"
        val invidiousApis = listOf(
            "https://inv.nadeko.net/api/v1/videos/$videoId",
            "https://invidious.nerdvpn.de/api/v1/videos/$videoId",
            "https://invidious.jing.rocks/api/v1/videos/$videoId",
            "https://yewtu.be/api/v1/videos/$videoId"
        )
        for (endpoint in invidiousApis) {
            try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", defaultUa)
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val title = json.optString("title", "")
                    val author = json.optString("author", "")
                    val duration = json.optLong("lengthSeconds", 0L)
                    val progressive = mutableListOf<Pair<String, String>>()
                    val adaptiveVid = mutableListOf<Pair<String, String>>()
                    val adaptiveAud = mutableListOf<Pair<String, String>>()

                    val formatStreams = json.optJSONArray("formatStreams")
                    if (formatStreams != null) {
                        for (i in 0 until formatStreams.length()) {
                            val fs = formatStreams.optJSONObject(i) ?: continue
                            val u = fs.optString("url", "")
                            val type = fs.optString("type", "")
                            if (u.startsWith("http") && (type.contains("video/mp4", true) || u.contains("itag=18") || u.contains("itag=22"))) {
                                progressive.add(u to defaultUa)
                            }
                        }
                    }
                    val adaptiveFormats = json.optJSONArray("adaptiveFormats")
                    if (adaptiveFormats != null) {
                        for (i in 0 until adaptiveFormats.length()) {
                            val af = adaptiveFormats.optJSONObject(i) ?: continue
                            val u = af.optString("url", "")
                            val type = af.optString("type", "")
                            if (!u.startsWith("http")) continue
                            if (type.startsWith("video/mp4", true)) {
                                adaptiveVid.add(u to defaultUa)
                            } else if (type.startsWith("audio/mp4", true) || type.contains("m4a", true)) {
                                adaptiveAud.add(u to defaultUa)
                            }
                        }
                    }
                    if (progressive.isNotEmpty() || adaptiveVid.isNotEmpty()) {
                        return InnerTubeStreamInfo(
                            progressiveCandidates = progressive,
                            adaptiveVideoCandidates = adaptiveVid,
                            adaptiveAudioCandidates = adaptiveAud,
                            title = title,
                            author = author,
                            durationSec = duration
                        )
                    }
                }
            } catch (_: Exception) {}
        }

        val pipedApis = listOf(
            "https://pipedapi.kavin.rocks/streams/$videoId",
            "https://pipedapi.adminforge.de/streams/$videoId",
            "https://pipedapi.drgns.space/streams/$videoId",
            "https://api.piped.private.coffee/streams/$videoId"
        )
        for (endpoint in pipedApis) {
            try {
                val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
                    requestMethod = "GET"
                    connectTimeout = 7000
                    readTimeout = 7000
                    setRequestProperty("Accept", "application/json")
                    setRequestProperty("User-Agent", defaultUa)
                }
                if (conn.responseCode in 200..299) {
                    val body = conn.inputStream.bufferedReader().use { it.readText() }
                    val json = JSONObject(body)
                    val title = json.optString("title", "")
                    val uploader = json.optString("uploader", "")
                    val duration = json.optLong("duration", 0L)
                    val progressive = mutableListOf<Pair<String, String>>()
                    val adaptiveVid = mutableListOf<Pair<String, String>>()
                    val adaptiveAud = mutableListOf<Pair<String, String>>()

                    val videoStreams = json.optJSONArray("videoStreams")
                    if (videoStreams != null) {
                        for (i in 0 until videoStreams.length()) {
                            val vs = videoStreams.optJSONObject(i) ?: continue
                            val u = vs.optString("url", "")
                            val format = vs.optString("format", "")
                            val videoOnly = vs.optBoolean("videoOnly", true)
                            if (u.startsWith("http") && (format.contains("MPEG_4", true) || u.contains("video/mp4") || u.contains("mime=video%2Fmp4"))) {
                                if (!videoOnly) {
                                    progressive.add(u to defaultUa)
                                } else {
                                    adaptiveVid.add(u to defaultUa)
                                }
                            }
                        }
                    }
                    val audioStreams = json.optJSONArray("audioStreams")
                    if (audioStreams != null) {
                        for (i in 0 until audioStreams.length()) {
                            val asObj = audioStreams.optJSONObject(i) ?: continue
                            val u = asObj.optString("url", "")
                            val mime = asObj.optString("mimeType", "")
                            if (u.startsWith("http") && (mime.contains("mp4", true) || mime.contains("m4a", true))) {
                                adaptiveAud.add(u to defaultUa)
                            }
                        }
                    }
                    if (progressive.isNotEmpty() || adaptiveVid.isNotEmpty()) {
                        return InnerTubeStreamInfo(
                            progressiveCandidates = progressive,
                            adaptiveVideoCandidates = adaptiveVid,
                            adaptiveAudioCandidates = adaptiveAud,
                            title = title,
                            author = uploader,
                            durationSec = duration
                        )
                    }
                }
            } catch (_: Exception) {}
        }
        return null
    }

    /**
     * Downloads a YouTube stream URL to disk.
     * - Automatically tries the candidate's minting User-Agent first, then falls back to the `c=` client's
     *   native User-Agent if needed.
     * - Automatically falls back to chunked byte-range requests (`&range=start-end`) if a single GET
     *   is rejected or throttled by `googlevideo.com`.
     */
    private fun downloadStreamWithRangeFallback(
        urlStr: String,
        destFile: File,
        userAgent: String,
        cookies: String,
        onProgress: ((Int) -> Unit)? = null
    ): Boolean {
        val cleanedUrl = sanitizeGoogleVideoUrl(urlStr)
        val isNativeClientUrl = cleanedUrl.contains("c=ANDROID", ignoreCase = true) ||
            cleanedUrl.contains("c=IOS", ignoreCase = true)

        val clientSpecificUa = when {
            cleanedUrl.contains("c=ANDROID_VR", ignoreCase = true) ->
                if (userAgent.contains("youtube.vr.oculus")) userAgent
                else "com.google.android.apps.youtube.vr.oculus/1.60.19 (Linux; U; Android 12L; eureka-user Build/SQ3A.220605.009.A1) gzip"
            cleanedUrl.contains("c=IOS", ignoreCase = true) ->
                if (userAgent.contains("com.google.ios.youtube")) userAgent
                else "com.google.ios.youtube/20.10.4 (iPhone16,2; U; CPU iOS 18_3_2 like Mac OS X;)"
            cleanedUrl.contains("c=ANDROID", ignoreCase = true) ->
                if (userAgent.contains("com.google.android.youtube")) userAgent
                else "com.google.android.youtube/20.10.38 (Linux; U; Android 14; en_US) gzip"
            else -> userAgent
        }

        val primaryUa = userAgent.ifBlank { clientSpecificUa }
        val primaryIsBrowserUa = primaryUa.startsWith("Mozilla/", ignoreCase = true) && !isNativeClientUrl

        // 1. Try direct streaming download with primary User-Agent
        if (downloadBinaryFile(
                urlStr = cleanedUrl,
                destFile = destFile,
                userAgent = primaryUa,
                cookies = if (primaryIsBrowserUa) cookies else "",
                sendWebOriginHeaders = primaryIsBrowserUa,
                onProgress = onProgress
            )
        ) {
            return true
        }

        // 2. If primaryUa differed from clientSpecificUa (e.g. URL minted in WebView vs native), try alternate UA & header profile
        if (primaryUa != clientSpecificUa || isNativeClientUrl) {
            if (downloadBinaryFile(
                    urlStr = cleanedUrl,
                    destFile = destFile,
                    userAgent = clientSpecificUa,
                    cookies = "",
                    sendWebOriginHeaders = false,
                    onProgress = onProgress
                )
            ) {
                return true
            }
        }

        // 3. Fallback: Chunked Range downloading (&range=start-end in 4MB chunks)
        if (downloadInRangeChunks(
                baseUrl = cleanedUrl,
                destFile = destFile,
                userAgent = clientSpecificUa,
                cookies = if (primaryIsBrowserUa) cookies else "",
                sendWebOriginHeaders = primaryIsBrowserUa,
                onProgress = onProgress
            )
        ) {
            return true
        }

        return false
    }

    private fun downloadBinaryFile(
        urlStr: String,
        destFile: File,
        userAgent: String,
        cookies: String,
        onProgress: ((Int) -> Unit)? = null,
        sendWebOriginHeaders: Boolean = true,
        requireMp4Container: Boolean = true,
        redirectDepth: Int = 0
    ): Boolean {
        if (redirectDepth > 4) return false
        var conn: HttpURLConnection? = null
        return try {
            if (destFile.exists()) destFile.delete()
            val url = URL(urlStr)
            conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", userAgent)
                setRequestProperty("Accept", "*/*")
                if (sendWebOriginHeaders) {
                    setRequestProperty("Referer", "https://www.youtube.com/")
                    setRequestProperty("Origin", "https://www.youtube.com")
                }
                if (cookies.isNotBlank()) {
                    setRequestProperty("Cookie", cookies)
                }
            }
            conn.connect()
            val code = conn.responseCode
            if (code in 301..308) {
                val loc = conn.getHeaderField("Location")
                if (!loc.isNullOrBlank() && loc.startsWith("http")) {
                    conn.disconnect()
                    return downloadBinaryFile(loc, destFile, userAgent, cookies, onProgress, sendWebOriginHeaders, requireMp4Container, redirectDepth + 1)
                }
            }
            if (code !in 200..299) return false

            val contentType = (conn.contentType ?: "").lowercase(Locale.US)
            if (contentType.contains("text/html") || contentType.contains("application/vnd.yt-ump")) {
                return false
            }

            // Handle googlevideo.com Application Layer Redirects (alr=yes returns HTTP 200 text/plain with redirect URL)
            val clenHeader = conn.contentLengthLong
            if (contentType.startsWith("text/plain") && clenHeader in 10..2048) {
                val redirectTarget = conn.inputStream.bufferedReader().use { it.readText() }.trim()
                if (redirectTarget.startsWith("https://") || redirectTarget.startsWith("http://")) {
                    conn.disconnect()
                    return downloadBinaryFile(redirectTarget, destFile, userAgent, cookies, onProgress, sendWebOriginHeaders, requireMp4Container, redirectDepth + 1)
                }
                return false
            }

            val clenParam = Regex("[?&]clen=(\\d+)").find(urlStr)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: -1L
            val totalBytes = clenHeader.takeIf { it > 0L } ?: clenParam

            BufferedInputStream(conn.inputStream).use { input ->
                FileOutputStream(destFile).use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var bytesRead: Int
                    var downloaded = 0L
                    var lastReportedPct = -1
                    while (input.read(buffer).also { bytesRead = it } != -1) {
                        // Check if download was cancelled by user
                        val activeCancelled = _cancelledDownloadsFlow.value.firstOrNull { urlStr.contains(it) || destFile.name.contains(it) }
                        if (activeCancelled != null) {
                            return false
                        }

                        // Check if download was paused by user
                        val activePaused = _pausedDownloadsFlow.value.firstOrNull { urlStr.contains(it) || destFile.name.contains(it) }
                        if (activePaused != null) {
                            while (_pausedDownloadsFlow.value.contains(activePaused)) {
                                try { Thread.sleep(300) } catch (_: Exception) {}
                                if (_cancelledDownloadsFlow.value.contains(activePaused)) {
                                    return false
                                }
                            }
                        }

                        output.write(buffer, 0, bytesRead)
                        downloaded += bytesRead
                        if (onProgress != null && totalBytes > 0L) {
                            val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            if (pct != lastReportedPct) {
                                lastReportedPct = pct
                                onProgress(pct)
                            }
                        }
                    }
                    output.flush()
                }
            }

            // Check if file was actually an unlisted text redirect URL
            if (requireMp4Container && destFile.exists() && destFile.length() in 12..2048) {
                val maybeUrl = try { destFile.readText().trim() } catch (_: Exception) { "" }
                if (maybeUrl.startsWith("https://") || maybeUrl.startsWith("http://")) {
                    return downloadBinaryFile(maybeUrl, destFile, userAgent, cookies, onProgress, sendWebOriginHeaders, requireMp4Container, redirectDepth + 1)
                }
            }

            if (!requireMp4Container) {
                destFile.exists() && destFile.length() > 512L
            } else {
                isValidMp4Container(destFile, 2048L)
            }
        } catch (_: Exception) {
            false
        } finally {
            try { conn?.disconnect() } catch (_: Exception) {}
        }
    }

    private fun downloadInRangeChunks(
        baseUrl: String,
        destFile: File,
        userAgent: String,
        cookies: String,
        sendWebOriginHeaders: Boolean,
        onProgress: ((Int) -> Unit)?
    ): Boolean {
        return try {
            if (destFile.exists()) destFile.delete()
            val clenTotal = Regex("[?&]clen=(\\d+)").find(baseUrl)?.groupValues?.getOrNull(1)?.toLongOrNull() ?: -1L
            val chunkSize = 4L * 1024L * 1024L // 4 MB chunks
            var currentOffset = 0L
            var knownTotal = clenTotal

            FileOutputStream(destFile).use { fileOut ->
                val buffer = ByteArray(64 * 1024)
                var chunkIndex = 0
                while (chunkIndex < 120) { // Up to 480 MB max safety bound
                    chunkIndex++
                    val endByte = if (knownTotal > 0L) {
                        (currentOffset + chunkSize - 1L).coerceAtMost(knownTotal - 1L)
                    } else {
                        currentOffset + chunkSize - 1L
                    }
                    if (knownTotal > 0L && currentOffset >= knownTotal) break

                    val sep = if (baseUrl.contains("?")) "&" else "?"
                    val chunkUrl = "${baseUrl}${sep}range=${currentOffset}-${endByte}"
                    var conn: HttpURLConnection? = null
                    var chunkRead = 0L
                    try {
                        conn = (URL(chunkUrl).openConnection() as HttpURLConnection).apply {
                            requestMethod = "GET"
                            connectTimeout = 12000
                            readTimeout = 25000
                            instanceFollowRedirects = true
                            setRequestProperty("User-Agent", userAgent)
                            setRequestProperty("Accept", "*/*")
                            if (sendWebOriginHeaders) {
                                setRequestProperty("Referer", "https://www.youtube.com/")
                                setRequestProperty("Origin", "https://www.youtube.com")
                            }
                            if (cookies.isNotBlank()) {
                                setRequestProperty("Cookie", cookies)
                            }
                        }
                        conn.connect()
                        val code = conn.responseCode
                        if (code !in 200..299) {
                            break
                        }
                        if (knownTotal <= 0L) {
                            val cr = conn.getHeaderField("Content-Range")
                            if (cr != null && cr.contains("/")) {
                                val totalStr = cr.substringAfter("/").trim()
                                knownTotal = totalStr.toLongOrNull() ?: -1L
                            }
                        }
                        BufferedInputStream(conn.inputStream).use { input ->
                            var read: Int
                            while (input.read(buffer).also { read = it } != -1) {
                                fileOut.write(buffer, 0, read)
                                chunkRead += read
                                val totalNow = currentOffset + chunkRead
                                if (onProgress != null && knownTotal > 0L) {
                                    val pct = ((totalNow * 100L) / knownTotal).toInt().coerceIn(0, 100)
                                    onProgress(pct)
                                }
                            }
                        }
                    } finally {
                        try { conn?.disconnect() } catch (_: Exception) {}
                    }

                    if (chunkRead <= 0L) break
                    currentOffset += chunkRead
                    if (knownTotal > 0L && currentOffset >= knownTotal) break
                    if (knownTotal <= 0L && chunkRead < chunkSize) break
                }
                fileOut.flush()
            }
            isValidMp4Container(destFile, 4096L)
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Combines an adaptive H.264 MP4 video file and an AAC M4A audio file into a single
     * playable MP4 file using Android's native MediaExtractor and MediaMuxer.
     */
    private fun muxVideoAndAudioMp4(videoFile: File, audioFile: File, outputFile: File): Boolean {
        var videoExtractor: MediaExtractor? = null
        var audioExtractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return try {
            if (outputFile.exists()) outputFile.delete()
            videoExtractor = MediaExtractor().apply { setDataSource(videoFile.absolutePath) }
            audioExtractor = MediaExtractor().apply { setDataSource(audioFile.absolutePath) }

            var videoTrackIndexExtractor = -1
            var videoFormat: MediaFormat? = null
            for (i in 0 until videoExtractor.trackCount) {
                val fmt = videoExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("video/")) {
                    videoTrackIndexExtractor = i
                    videoFormat = fmt
                    break
                }
            }

            var audioTrackIndexExtractor = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until audioExtractor.trackCount) {
                val fmt = audioExtractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
                if (mime.startsWith("audio/")) {
                    audioTrackIndexExtractor = i
                    audioFormat = fmt
                    break
                }
            }

            if (videoTrackIndexExtractor < 0 || videoFormat == null || audioTrackIndexExtractor < 0 || audioFormat == null) {
                return false
            }

            muxer = MediaMuxer(outputFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            videoExtractor.selectTrack(videoTrackIndexExtractor)
            val muxVideoTrack = muxer.addTrack(videoFormat)

            audioExtractor.selectTrack(audioTrackIndexExtractor)
            val muxAudioTrack = muxer.addTrack(audioFormat)

            muxer.start()

            val buffer = ByteBuffer.allocate(4 * 1024 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()

            // Interleave video and audio by timestamp so every player gets both from the start
            var videoDone = false
            var audioDone = false
            var lastAudioPts = 0L
            while (!videoDone || !audioDone) {
                val vT = if (videoDone) -1L else videoExtractor.sampleTime
                val aT = if (audioDone) -1L else audioExtractor.sampleTime
                if (vT < 0L) videoDone = true
                if (aT < 0L) audioDone = true
                if (videoDone && audioDone) break
                val useVideo = !videoDone && (audioDone || vT <= aT)
                val extractor = if (useVideo) videoExtractor else audioExtractor
                buffer.clear()
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) {
                    if (useVideo) videoDone = true else audioDone = true
                    continue
                }
                var pts = extractor.sampleTime
                if (!useVideo) {
                    pts = if (pts >= lastAudioPts) pts else lastAudioPts + 1L
                    lastAudioPts = pts
                }
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = pts
                bufferInfo.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(if (useVideo) muxVideoTrack else muxAudioTrack, buffer, bufferInfo)
                extractor.advance()
            }

            muxer.stop()
            outputFile.exists() && outputFile.length() > 4096L
        } catch (_: Exception) {
            false
        } finally {
            try { videoExtractor?.release() } catch (_: Exception) {}
            try { audioExtractor?.release() } catch (_: Exception) {}
            try { muxer?.release() } catch (_: Exception) {}
        }
    }

    fun formatDurationSeconds(seconds: Long): String {
        if (seconds <= 0L) return ""
        val hrs = seconds / 3600L
        val mins = (seconds % 3600L) / 60L
        val secs = seconds % 60L
        return if (hrs > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
        } else {
            String.format(Locale.US, "%d:%02d", mins, secs)
        }
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 MB"
        val mb = bytes.toDouble() / (1024.0 * 1024.0)
        return if (mb >= 1.0) {
            String.format(Locale.US, "%.1f MB", mb)
        } else {
            val kb = bytes.toDouble() / 1024.0
            String.format(Locale.US, "%.0f KB", kb)
        }
    }
}

class YouTubeJsDownloadBridge(
    private val context: Context,
    private val mainHandler: Handler,
    private val userAgentProvider: () -> String,
    private val onOpenOfflineLibrary: () -> Unit,
    private val onPageModeChanged: (String) -> Unit = {},
    private val onFullscreenChanged: (Boolean) -> Unit = {}
) {
    @JavascriptInterface
    fun setSessionHints(visitorData: String, sts: String) {
        YouTubeOfflineRepository.updateSessionHints(visitorData, sts)
    }

    @JavascriptInterface
    fun downloadVideo(
        videoId: String,
        title: String,
        author: String,
        durationSeconds: String,
        directStreamUrl: String
    ) {
        mainHandler.post {
            YouTubeOfflineRepository.startVideoDownload(
                context = context,
                mainHandler = mainHandler,
                videoId = videoId,
                rawTitle = title,
                rawChannel = author,
                durationSecondsStr = durationSeconds,
                directStreamUrl = directStreamUrl,
                userAgent = userAgentProvider()
            )
        }
    }

    @JavascriptInterface
    fun openOfflineDownloads() {
        mainHandler.post {
            onOpenOfflineLibrary()
        }
    }

    @JavascriptInterface
    fun onYoutubePageModeChanged(mode: String) {
        mainHandler.post {
            onPageModeChanged(mode.trim().lowercase(Locale.US))
        }
    }

    @JavascriptInterface
    fun setFullscreen(fullscreen: Boolean) {
        mainHandler.post {
            onFullscreenChanged(fullscreen)
        }
    }

    @JavascriptInterface
    fun isDownloaded(videoId: String): Boolean {
        return YouTubeOfflineRepository.isVideoDownloaded(context, videoId)
    }

    @JavascriptInterface
    fun getProgress(videoId: String): Int {
        return YouTubeOfflineRepository.getDownloadProgress(videoId)
    }
}

/**
 * YouTube Desktop-Style Offline Downloads View embedded directly inside the YouTube Clone Space workspace.
 * Displays automatically when visiting YouTube while offline, or when toggled via the Downloads button.
 */
@Composable
fun YouTubeOfflineDesktopView(
    videos: List<YouTubeOfflineVideo>,
    activeDownloads: Map<String, Int>,
    pausedDownloads: Set<String>,
    isOfflineNetwork: Boolean,
    selectedVideo: YouTubeOfflineVideo?,
    onSelectVideo: (YouTubeOfflineVideo?) -> Unit,
    onDeleteVideo: (String) -> Unit,
    onPauseDownload: (String) -> Unit,
    onResumeDownload: (String) -> Unit,
    onCancelDownload: (String) -> Unit,
    onReturnToLiveYouTube: () -> Unit,
    onFullscreenChanged: (Boolean) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var videoViewRef by remember { mutableStateOf<VideoView?>(null) }
    var isPlaying by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableIntStateOf(0) }
    var durationMs by remember { mutableIntStateOf(0) }
    var isFullscreenPlayer by remember { mutableStateOf(false) }

    val activePlayingVideo = selectedVideo ?: videos.firstOrNull()

    var wasFullscreenPlayer by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = isFullscreenPlayer) {
        isFullscreenPlayer = false
        onFullscreenChanged(false)
    }

    LaunchedEffect(isFullscreenPlayer) {
        onFullscreenChanged(isFullscreenPlayer)
        val activity = context as? android.app.Activity
        if (isFullscreenPlayer) {
            wasFullscreenPlayer = true
            activity?.requestedOrientation =
                android.content.pm.ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        } else if (wasFullscreenPlayer) {
            wasFullscreenPlayer = false
            if (activity != null) com.example.ui.components.restoreAppOrientationAfterFullscreen(activity)
        }
    }

    LaunchedEffect(activePlayingVideo?.localVideoPath, isPlaying) {
        while (activePlayingVideo != null) {
            val vv = videoViewRef
            if (vv != null) {
                try {
                    isPlaying = vv.isPlaying
                    if (vv.isPlaying) {
                        currentPosMs = vv.currentPosition.coerceAtLeast(0)
                        val dur = vv.duration
                        if (dur > 0) durationMs = dur
                    }
                } catch (_: Exception) {}
            }
            delay(400L)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            onFullscreenChanged(false)
            if (wasFullscreenPlayer) {
                (context as? android.app.Activity)?.let {
                    com.example.ui.components.restoreAppOrientationAfterFullscreen(it)
                }
            }
            try {
                videoViewRef?.stopPlayback()
            } catch (_: Exception) {}
            videoViewRef = null
        }
    }

    val colors = MaterialTheme.colorScheme
    val dateSdf = remember { SimpleDateFormat("d MMM", Locale.getDefault()) }
    var controlsVisible by remember { mutableStateOf(true) }
    var playError by remember(activePlayingVideo?.localVideoPath) { mutableStateOf(false) }

    // Controls fade away while playing; any tap brings them back
    LaunchedEffect(controlsVisible, isPlaying) {
        if (controlsVisible && isPlaying) {
            delay(2800L)
            controlsVisible = false
        }
    }

    // Downloads made before this fix may have no sound track: say so instead of failing silently
    val hasSound by produceState(true, activePlayingVideo?.localVideoPath) {
        val path = activePlayingVideo?.localVideoPath
        value = if (path == null) true else withContext(Dispatchers.IO) {
            YouTubeOfflineRepository.hasAudioTrack(File(path))
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(if (isFullscreenPlayer) Color.Black else colors.background)
            .testTag("youtube_offline_desktop_view")
    ) {
        if (!isFullscreenPlayer) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(start = 20.dp, end = 8.dp, top = 8.dp, bottom = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Downloads",
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface,
                    modifier = Modifier.weight(1f)
                )
                TextButton(
                    onClick = onReturnToLiveYouTube,
                    modifier = Modifier.testTag("yt_offline_back_to_live_btn")
                ) { Text("YouTube") }
            }

            // Downloads in progress: a thin bar with pause / cancel
            activeDownloads.forEach { (id, pct) ->
                val paused = id in pausedDownloads
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 20.dp, end = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (paused) "Paused" else "$pct%",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                        androidx.compose.material3.LinearProgressIndicator(
                            progress = { (pct / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .height(3.dp),
                            color = colors.primary,
                            trackColor = colors.surfaceContainerHighest
                        )
                    }
                    IconButton(onClick = { if (paused) onResumeDownload(id) else onPauseDownload(id) }) {
                        Icon(
                            imageVector = if (paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                            contentDescription = if (paused) "Resume" else "Pause",
                            tint = colors.onSurface
                        )
                    }
                    IconButton(onClick = { onCancelDownload(id) }) {
                        Icon(Icons.Filled.Close, contentDescription = "Cancel", tint = colors.onSurfaceVariant)
                    }
                }
            }
        }

        if (activePlayingVideo == null) {
            if (activeDownloads.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No downloads", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
                }
            }
        } else {
            // ---- player: one surface, one set of controls ----
            Box(
                modifier = (if (isFullscreenPlayer) Modifier.weight(1f).fillMaxWidth() else Modifier.fillMaxWidth().aspectRatio(16f / 9f))
                    .background(Color.Black)
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { controlsVisible = !controlsVisible }
            ) {
                androidx.compose.runtime.key(activePlayingVideo.localVideoPath) {
                    AndroidView(
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag("yt_offline_video_player"),
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                setVideoURI(Uri.fromFile(File(activePlayingVideo.localVideoPath)))
                                // Take audio focus so the sound is not ducked or shared with other apps
                                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                                    setAudioFocusRequest(android.media.AudioManager.AUDIOFOCUS_GAIN)
                                }
                                setOnPreparedListener { mp ->
                                    try { mp.setVolume(1.0f, 1.0f) } catch (_: Exception) {}
                                    durationMs = mp.duration.coerceAtLeast(1)
                                    playError = false
                                    mp.start()
                                    isPlaying = true
                                }
                                setOnCompletionListener {
                                    isPlaying = false
                                    currentPosMs = durationMs
                                    controlsVisible = true
                                }
                                setOnErrorListener { _, _, _ ->
                                    playError = true
                                    isPlaying = false
                                    true
                                }
                                videoViewRef = this
                            }
                        },
                        update = { vv -> videoViewRef = vv }
                    )
                }

                if (playError) {
                    Text(
                        text = "Can't play this file",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color.White,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                if (controlsVisible && !playError) {
                    // centre: back 10 / play-pause / forward 10
                    Row(
                        modifier = Modifier.align(Alignment.Center),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(20.dp)
                    ) {
                        IconButton(onClick = {
                            videoViewRef?.let { vv ->
                                val t = (vv.currentPosition - 10_000).coerceAtLeast(0)
                                vv.seekTo(t); currentPosMs = t
                            }
                        }) { Icon(Icons.Filled.Replay10, "Back 10 seconds", tint = Color.White, modifier = Modifier.size(32.dp)) }
                        IconButton(
                            onClick = {
                                videoViewRef?.let { vv ->
                                    if (vv.isPlaying) { vv.pause(); isPlaying = false } else { vv.start(); isPlaying = true }
                                }
                            },
                            modifier = Modifier.size(64.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                tint = Color.White,
                                modifier = Modifier.size(48.dp)
                            )
                        }
                        IconButton(onClick = {
                            videoViewRef?.let { vv ->
                                val t = (vv.currentPosition + 10_000).coerceAtMost(vv.duration.coerceAtLeast(0))
                                vv.seekTo(t); currentPosMs = t
                            }
                        }) { Icon(Icons.Filled.Forward10, "Forward 10 seconds", tint = Color.White, modifier = Modifier.size(32.dp)) }
                    }

                    // bottom: time, seek bar, full screen
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                            .padding(start = 16.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = YouTubeOfflineRepository.formatDurationSeconds(currentPosMs / 1000L).ifBlank { "0:00" },
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        Slider(
                            value = if (durationMs > 0) (currentPosMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f,
                            onValueChange = { f ->
                                val t = (f * durationMs).toInt()
                                currentPosMs = t
                                videoViewRef?.seekTo(t)
                            },
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp),
                            colors = SliderDefaults.colors(
                                thumbColor = Color.White,
                                activeTrackColor = Color.White,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                            )
                        )
                        Text(
                            text = YouTubeOfflineRepository.formatDurationSeconds(durationMs / 1000L).ifBlank { "0:00" },
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )
                        IconButton(
                            onClick = { isFullscreenPlayer = !isFullscreenPlayer },
                            modifier = Modifier.testTag("yt_offline_exit_fullscreen")
                        ) {
                            Icon(
                                imageVector = if (isFullscreenPlayer) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                                contentDescription = if (isFullscreenPlayer) "Exit full screen" else "Full screen",
                                tint = Color.White
                            )
                        }
                    }
                }
            }

            if (!isFullscreenPlayer) {
                Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
                    Text(
                        text = activePlayingVideo.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = colors.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${activePlayingVideo.channelName}  ·  ${YouTubeOfflineRepository.formatFileSize(activePlayingVideo.fileSizeBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = colors.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!hasSound) {
                        Text(
                            text = "No sound in this file. Delete it and download again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.error,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }

                androidx.compose.foundation.lazy.LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .testTag("yt_offline_videos_list"),
                    contentPadding = PaddingValues(bottom = 24.dp)
                ) {
                    items(videos, key = { it.videoId }) { video ->
                        YouTubeOfflineVideoCard(
                            video = video,
                            dateSdf = dateSdf,
                            isSelected = video.videoId == activePlayingVideo.videoId,
                            onClick = { onSelectVideo(video); controlsVisible = true },
                            onDelete = { onDeleteVideo(video.videoId) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun YouTubeOfflineVideoCard(
    video: YouTubeOfflineVideo,
    dateSdf: SimpleDateFormat,
    isSelected: Boolean,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val thumbBitmap = remember(video.localThumbnailPath) {
        video.localThumbnailPath?.let { path ->
            try {
                BitmapFactory.decodeFile(path)?.asImageBitmap()
            } catch (_: Exception) {
                null
            }
        }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 8.dp)
            .testTag("yt_offline_item_${video.videoId}"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .width(120.dp)
                .aspectRatio(16f / 9f)
                .clip(RoundedCornerShape(10.dp))
                .background(colors.surfaceContainerHigh)
        ) {
            if (thumbBitmap != null) {
                androidx.compose.foundation.Image(
                    bitmap = thumbBitmap,
                    contentDescription = null,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            if (video.durationText.isNotBlank()) {
                Text(
                    text = video.durationText,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .background(Color.Black.copy(alpha = 0.7f), RoundedCornerShape(4.dp))
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                )
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = video.title,
                style = MaterialTheme.typography.bodyMedium,
                color = if (isSelected) colors.primary else colors.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${video.channelName}  ·  ${YouTubeOfflineRepository.formatFileSize(video.fileSizeBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("yt_offline_delete_${video.videoId}")
        ) {
            Icon(
                imageVector = Icons.Filled.Delete,
                contentDescription = "Delete",
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
        }
    }
}
