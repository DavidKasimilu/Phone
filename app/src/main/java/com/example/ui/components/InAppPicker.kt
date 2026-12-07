package com.example.ui.components

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.content.Intent
import android.webkit.MimeTypeMap
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * The app's own "choose a file" screen. Every WebView in the app (browser, WhatsApp, Instagram,
 * YouTube, Facebook, Discord, ...) routes its upload buttons here instead of opening the phone's
 * system picker. Hosted once, in MainActivity, via [InAppPickerOverlay].
 */
object InAppPicker {
    class Request(
        val accept: List<String>,
        val multiple: Boolean,
        val callback: ValueCallback<Array<Uri>>
    )

    var request by mutableStateOf<Request?>(null)
        private set

    /** Call from WebChromeClient.onShowFileChooser. Always handles the request. */
    fun fromChooser(
        params: WebChromeClient.FileChooserParams?,
        callback: ValueCallback<Array<Uri>>?
    ): Boolean {
        if (callback == null) return false
        request?.callback?.onReceiveValue(null)
        val accept = params?.acceptTypes.orEmpty()
            .flatMap { it.split(',') }
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
        val multiple = params?.mode == WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
        request = Request(accept, multiple, callback)
        return true
    }

    /** For native code (not a WebView): pick files with the app's own picker. */
    fun pick(accept: List<String> = emptyList(), multiple: Boolean = false, onResult: (List<Uri>) -> Unit) {
        request?.callback?.onReceiveValue(null)
        request = Request(
            accept.map { it.lowercase() },
            multiple,
            ValueCallback<Array<Uri>> { picked -> if (picked != null) onResult(picked.toList()) }
        )
    }

    fun finish(uris: List<Uri>?) {
        val r = request ?: return
        request = null
        r.callback.onReceiveValue(uris?.takeIf { it.isNotEmpty() }?.toTypedArray())
    }
}

private fun mimeFor(name: String): String? =
    MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', "").lowercase())

private fun accepts(accept: List<String>, mime: String?, name: String): Boolean {
    if (accept.isEmpty()) return true
    return accept.any { a ->
        when {
            a == "*/*" || a == "*" -> true
            a.startsWith(".") -> name.lowercase().endsWith(a)
            a.endsWith("/*") -> mime?.startsWith(a.dropLast(1)) == true
            else -> mime == a
        }
    }
}

private fun wantsMedia(accept: List<String>): Boolean =
    accept.isEmpty() || accept.any {
        it == "*/*" || it.startsWith("image/") || it.startsWith("video/") ||
            it in listOf(".jpg", ".jpeg", ".png", ".gif", ".webp", ".mp4", ".mov", ".heic")
    }

private val PkBg = Color(0xFF131313)
private val PkBar = Color(0xFF1B1B1B)
private val PkAccent = Color(0xFF8AB4F8)

private data class PickMedia(val uri: Uri, val isVideo: Boolean, val mime: String?, val name: String)

private fun hasAllFiles(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true

@Composable
fun InAppPickerOverlay(modifier: Modifier = Modifier) {
    val req = InAppPicker.request ?: return
    val context = LocalContext.current

    var tab by remember(req) { mutableIntStateOf(if (wantsMedia(req.accept)) 0 else 1) }
    var picked by remember(req) { mutableStateOf<List<Uri>>(emptyList()) }

    fun toggle(uri: Uri) {
        if (!req.multiple) {
            InAppPicker.finish(listOf(uri))
        } else {
            picked = if (uri in picked) picked - uri else picked + uri
        }
    }

    BackHandler { InAppPicker.finish(null) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(PkBg)
            .statusBarsPadding()
            .navigationBarsPadding()
            // Block touches from reaching the page underneath
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {}
            .testTag("in_app_picker")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().background(PkBar).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = { InAppPicker.finish(null) }) {
                Icon(Icons.Filled.Close, "Cancel", tint = Color.White)
            }
            Text(
                text = if (picked.isEmpty()) (if (req.multiple) "Select files" else "Select a file") else "${picked.size} selected",
                color = Color.White,
                fontSize = 18.sp,
                modifier = Modifier.weight(1f)
            )
            if (req.multiple && picked.isNotEmpty()) {
                Button(onClick = { InAppPicker.finish(picked) }) { Text("Done") }
                Spacer(Modifier.width(8.dp))
            }
        }

        if (wantsMedia(req.accept)) {
            Row(modifier = Modifier.fillMaxWidth().background(PkBar)) {
                listOf("Photos & videos", "Files").forEachIndexed { i, label ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clickable { tab = i }
                            .padding(vertical = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(label, color = if (tab == i) PkAccent else Color(0xFF9A9A9F), fontSize = 14.sp)
                    }
                }
            }
        }

        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (tab == 0 && wantsMedia(req.accept)) {
                PickerMediaTab(accept = req.accept, picked = picked, onTap = { toggle(it) })
            } else {
                PickerFilesTab(accept = req.accept, picked = picked, onTap = { toggle(it) })
            }
        }
    }
}

// ---- Photos & videos ----------------------------------------------------------------------

@Composable
private fun PickerMediaTab(accept: List<String>, picked: List<Uri>, onTap: (Uri) -> Unit) {
    val context = LocalContext.current
    val perms = remember {
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
    }
    fun allowedNow() = perms.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }
    var granted by remember { mutableStateOf(allowedNow()) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        granted = allowedNow()
    }
    var items by remember { mutableStateOf<List<PickMedia>?>(null) }
    val loader = remember { ImageLoader.Builder(context.applicationContext).components { add(VideoFrameDecoder.Factory()) }.build() }

    LaunchedEffect(granted) {
        if (!granted) return@LaunchedEffect
        items = withContext(Dispatchers.IO) {
            val out = ArrayList<PickMedia>()
            try {
                val projection = arrayOf(
                    MediaStore.Files.FileColumns._ID,
                    MediaStore.Files.FileColumns.MEDIA_TYPE,
                    MediaStore.Files.FileColumns.MIME_TYPE,
                    MediaStore.Files.FileColumns.DISPLAY_NAME
                )
                val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
                val args = arrayOf(
                    MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
                    MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
                )
                context.contentResolver.query(
                    MediaStore.Files.getContentUri("external"),
                    projection, selection, args,
                    "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"
                )?.use { c ->
                    val iId = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                    val iType = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                    val iMime = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                    val iName = c.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                    while (c.moveToNext() && out.size < 1500) {
                        val isVideo = c.getInt(iType) == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO
                        val mime = c.getString(iMime)
                        val name = c.getString(iName) ?: ""
                        if (!accepts(accept, mime, name)) continue
                        val base = if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
                        out.add(PickMedia(ContentUris.withAppendedId(base, c.getLong(iId)), isVideo, mime, name))
                    }
                }
            } catch (_: Exception) {
            }
            out
        }
    }

    when {
        !granted -> Column(
            modifier = Modifier.fillMaxSize().padding(32.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Text("Allow access to your photos and videos to pick them here.", color = Color(0xFFD0D0D0), fontSize = 14.sp)
            Spacer(Modifier.size(16.dp))
            Button(onClick = { launcher.launch(perms) }) { Text("Allow") }
        }
        items == null -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Loading…", color = Color(0xFF9A9A9F))
        }
        items!!.isEmpty() -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("No photos or videos found", color = Color(0xFF9A9A9F))
        }
        else -> LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier.fillMaxSize(),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            items(items!!, key = { it.uri.toString() }) { m ->
                val index = picked.indexOf(m.uri)
                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .background(Color(0xFF232325))
                        .clickable { onTap(m.uri) }
                ) {
                    AsyncImage(
                        model = m.uri,
                        imageLoader = loader,
                        contentDescription = m.name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                    if (m.isVideo) {
                        Icon(
                            Icons.Filled.PlayArrow, null, tint = Color.White,
                            modifier = Modifier.align(Alignment.BottomStart).padding(4.dp).size(20.dp)
                        )
                    }
                    if (index >= 0) {
                        Box(Modifier.fillMaxSize().background(Color(0x663A78D6)))
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(PkAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("${index + 1}", color = Color.Black, fontSize = 12.sp)
                        }
                    }
                }
            }
        }
    }
}

// ---- Files ---------------------------------------------------------------------------------

private fun contentUriFor(context: Context, file: File): Uri =
    try {
        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    } catch (_: Exception) {
        Uri.fromFile(file)
    }

@Composable
private fun PickerFilesTab(accept: List<String>, picked: List<Uri>, onTap: (Uri) -> Unit) {
    val context = LocalContext.current
    val root = remember { Environment.getExternalStorageDirectory() }
    var allowed by remember { mutableStateOf(hasAllFiles()) }
    var current by remember {
        mutableStateOf(
            Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).takeIf { it.isDirectory } ?: root
        )
    }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }

    LaunchedEffect(current, allowed) {
        entries = withContext(Dispatchers.IO) {
            current.listFiles().orEmpty()
                .filter { !it.name.startsWith(".") }
                .filter { it.isDirectory || accepts(accept, mimeFor(it.name), it.name) }
                .sortedWith(compareByDescending<File> { it.isDirectory }.thenBy { it.name.lowercase() })
        }
    }

    BackHandler(enabled = current.absolutePath != root.absolutePath) {
        current.parentFile?.let { current = it }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier.fillMaxWidth().background(Color(0xFF181818)).padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                enabled = current.absolutePath != root.absolutePath,
                onClick = { current.parentFile?.let { current = it } }
            ) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up", tint = Color.White)
            }
            Text(
                text = current.absolutePath.removePrefix(root.absolutePath).ifEmpty { "/" },
                color = Color(0xFFD0D0D0), fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        if (!allowed) {
            Column(
                modifier = Modifier.fillMaxWidth().background(Color(0xFF2A2417)).padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("Allow access to all files to browse your storage.", color = Color(0xFFEDEDED), fontSize = 13.sp)
                TextButton(onClick = {
                    try {
                        context.startActivity(
                            Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                                .setData(Uri.parse("package:${context.packageName}"))
                        )
                    } catch (_: Exception) {
                    }
                    allowed = hasAllFiles()
                }) { Text("Allow") }
            }
        }
        if (entries.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("Nothing to pick here", color = Color(0xFF9A9A9F))
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(entries, key = { it.absolutePath }) { file ->
                    val uri = remember(file) { if (file.isFile) contentUriFor(context, file) else null }
                    val selected = uri != null && uri in picked
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(if (selected) Color(0xFF263447) else Color.Transparent)
                            .clickable {
                                if (file.isDirectory) current = file else if (uri != null) onTap(uri)
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (file.isDirectory) Icons.Filled.Folder else Icons.AutoMirrored.Filled.InsertDriveFile,
                            contentDescription = null,
                            tint = if (file.isDirectory) Color(0xFFFFC107) else Color(0xFFB0BEC5),
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(Modifier.width(14.dp))
                        Text(
                            file.name, color = Color(0xFFEDEDED), fontSize = 15.sp,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        if (selected) Icon(Icons.Filled.Check, null, tint = PkAccent)
                    }
                }
            }
        }
    }
}
