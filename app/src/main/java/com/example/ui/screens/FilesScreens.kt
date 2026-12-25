package com.example.ui.screens

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.InsertDriveFile
import androidx.compose.material.icons.filled.Android
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NoteAdd
import androidx.compose.material.icons.filled.PictureAsPdf
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoFile
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.DownloadTracker
import com.example.data.TransferItem
import com.example.data.TransferState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.DateFormat
import java.util.Date
import androidx.compose.material3.MaterialTheme


internal fun formatBytes(bytes: Long): String {
    if (bytes < 0) return "—"
    if (bytes < 1024) return "$bytes B"
    val units = arrayOf("KB", "MB", "GB", "TB")
    var value = bytes / 1024.0
    var i = 0
    while (value >= 1024 && i < units.size - 1) {
        value /= 1024; i++
    }
    return String.format(java.util.Locale.US, if (value >= 100) "%.0f %s" else "%.1f %s", value, units[i])
}

private fun mimeOf(file: File): String {
    val ext = file.extension.lowercase()
    if (ext == "apk") return "application/vnd.android.package-archive"
    return MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext) ?: "*/*"
}

private fun iconFor(file: File): Pair<ImageVector, Color> {
    if (file.isDirectory) return Icons.Filled.Folder to Color(0xFFFFC107)
    val mime = mimeOf(file)
    return when {
        file.extension.equals("apk", true) -> Icons.Filled.Android to Color(0xFF3DDC84)
        mime.startsWith("image/") -> Icons.Filled.Image to Color(0xFF4FC3F7)
        mime.startsWith("video/") -> Icons.Filled.VideoFile to Color(0xFFBA68C8)
        mime.startsWith("audio/") -> Icons.Filled.AudioFile to Color(0xFFFF8A65)
        mime == "application/pdf" -> Icons.Filled.PictureAsPdf to Color(0xFFEF5350)
        file.extension.lowercase() in listOf("zip", "rar", "7z", "tar", "gz") -> Icons.Filled.Archive to Color(0xFFA1887F)
        else -> Icons.AutoMirrored.Filled.InsertDriveFile to Color(0xFFB0BEC5)
    }
}

private fun openFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).setDataAndType(uri, mimeOf(file))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
    } catch (_: Exception) {
        Toast.makeText(context, "No app can open this file", Toast.LENGTH_SHORT).show()
    }
}

private fun shareFile(context: Context, file: File) {
    try {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).setType(mimeOf(file)).putExtra(Intent.EXTRA_STREAM, uri)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        context.startActivity(Intent.createChooser(send, "Share").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    } catch (_: Exception) {
        Toast.makeText(context, "Can't share this file", Toast.LENGTH_SHORT).show()
    }
}

private fun hasAllFilesAccess(): Boolean =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) Environment.isExternalStorageManager() else true

private fun uniqueTarget(dir: File, name: String): File {
    var target = File(dir, name)
    if (!target.exists()) return target
    val base = name.substringBeforeLast('.', name)
    val ext = name.substringAfterLast('.', "")
    var n = 1
    while (target.exists()) {
        target = File(dir, if (ext.isEmpty()) "$base ($n)" else "$base ($n).$ext")
        n++
    }
    return target
}

private enum class SortMode(val label: String) { NAME("Name"), DATE("Date"), SIZE("Size") }

private sealed class FmDialog {
    object NewFolder : FmDialog()
    object NewFile : FmDialog()
    data class Rename(val file: File) : FmDialog()
    data class Delete(val files: List<File>) : FmDialog()
    data class Extract(val file: File) : FmDialog()
}

// ---------------------------------------------------------------------------------------------
// File manager: real folders, real files, real changes
// ---------------------------------------------------------------------------------------------

/** "Free 13GB of 64GB" for the phone's own storage, as the Settings app counts it. */
private fun storageSummary(context: Context): String = try {
    fun fileSystem(): Pair<Long, Long> {
        val fs = android.os.StatFs(Environment.getDataDirectory().path)
        return fs.availableBytes to fs.totalBytes
    }
    // Android 8 and later report the phone's advertised size (64GB), not only the part left for files
    val (free, total) = if (android.os.Build.VERSION.SDK_INT >= 26) {
        try {
            val stats = context.getSystemService(android.app.usage.StorageStatsManager::class.java)
            val uuid = android.os.storage.StorageManager.UUID_DEFAULT
            stats.getFreeBytes(uuid) to stats.getTotalBytes(uuid)
        } catch (_: Exception) {
            fileSystem()
        }
    } else {
        fileSystem()
    }
    fun gb(bytes: Long): String {
        val value = bytes / 1_000_000_000.0
        return if (value < 10) String.format(java.util.Locale.US, "%.1fGB", value)
        else "${kotlin.math.round(value).toLong()}GB"
    }
    "Free ${gb(free)} of ${gb(total)}"
} catch (_: Exception) {
    ""
}

/** Read again whenever [key] changes, so it follows deletes, copies and finished downloads. */
@Composable
private fun StorageLabel(key: Any?) {
    val context = LocalContext.current
    var text by remember { mutableStateOf("") }
    LaunchedEffect(key) { text = withContext(Dispatchers.IO) { storageSummary(context) } }
    if (text.isNotEmpty()) {
        Text(
            text,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 6.dp).testTag("storage_free_label")
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun FileManagerScreen(
    onClose: () -> Unit,
    startPath: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val storageRoot = remember { Environment.getExternalStorageDirectory() }

    var allowed by remember { mutableStateOf(hasAllFilesAccess()) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) allowed = hasAllFilesAccess()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var current by remember {
        mutableStateOf(startPath?.let { File(it) }?.takeIf { it.isDirectory } ?: storageRoot)
    }
    var entries by remember { mutableStateOf<List<File>>(emptyList()) }
    var refreshKey by remember { mutableIntStateOf(0) }
    var showHidden by remember { mutableStateOf(false) }
    var sort by remember { mutableStateOf(SortMode.NAME) }
    var selection by remember { mutableStateOf<Set<String>>(emptySet()) }
    var clipboard by remember { mutableStateOf<List<File>>(emptyList()) }
    var clipboardMove by remember { mutableStateOf(false) }
    var dialog by remember { mutableStateOf<FmDialog?>(null) }
    var menuOpen by remember { mutableStateOf(false) }
    var selMenuOpen by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var viewer by remember { mutableStateOf<FileViewerTarget?>(null) }

    LaunchedEffect(current, refreshKey, showHidden, sort, allowed) {
        entries = withContext(Dispatchers.IO) {
            val list = current.listFiles()?.toList().orEmpty().filter { showHidden || !it.name.startsWith(".") }
            val cmp: Comparator<File> = when (sort) {
                SortMode.NAME -> compareBy<File> { it.name.lowercase() }
                SortMode.DATE -> compareByDescending<File> { it.lastModified() }
                SortMode.SIZE -> compareByDescending<File> { if (it.isDirectory) -1L else it.length() }
            }
            list.sortedWith(compareByDescending<File> { it.isDirectory }.then(cmp))
        }
    }

    fun toast(msg: String) = Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()

    fun runOp(label: String, block: suspend () -> Unit) {
        scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (e: Exception) {
                toast("$label failed: ${e.message ?: "error"}")
            }
            busy = false
            refreshKey++
        }
    }

    // Zip: a single item is named after itself, several become "Archive.zip"
    fun doZip(items: List<File>) {
        val where = current
        val name = if (items.size == 1) {
            (if (items[0].isDirectory) items[0].name else items[0].nameWithoutExtension) + ".zip"
        } else "Archive.zip"
        selection = emptySet()
        runOp("Zip") {
            zipItems(items, uniqueTarget(where, name))
            withContext(Dispatchers.Main) { toast("Zipped") }
        }
    }

    // Unzip: "here" extracts next to the zip; otherwise into a new folder named like the zip
    fun doUnzip(zip: File, intoFolder: Boolean) {
        val where = zip.parentFile ?: current
        selection = emptySet()
        runOp("Unzip") {
            val dest = if (intoFolder) uniqueTarget(where, zip.nameWithoutExtension) else where
            val count = unzipTo(zip, dest)
            withContext(Dispatchers.Main) { toast(if (count == 1) "1 file" else "$count files") }
        }
    }

    val selectedFiles = entries.filter { it.absolutePath in selection }
    val atTop = current.absolutePath == storageRoot.absolutePath || current.parentFile == null

    BackHandler {
        when {
            dialog != null -> dialog = null
            selection.isNotEmpty() -> selection = emptySet()
            !atTop -> current.parentFile?.let { current = it }
            else -> onClose()
        }
    }

    viewer?.let { v ->
        FileViewerHost(target = v, onClose = { viewer = null })
        return
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).testTag("file_manager")) {
        // ---- top bar -------------------------------------------------------------------------
        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (selection.isEmpty()) {
                IconButton(onClick = { if (atTop) onClose() else current.parentFile?.let { current = it } }) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, "Up", tint = MaterialTheme.colorScheme.onSurface)
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState(Int.MAX_VALUE)),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val rel = current.absolutePath.removePrefix(storageRoot.absolutePath)
                        val parts = rel.split('/').filter { it.isNotEmpty() }
                        Text(
                            "Storage",
                            color = if (parts.isEmpty()) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { current = storageRoot }.padding(6.dp)
                        )
                        var walk = storageRoot
                        parts.forEachIndexed { i, part ->
                            walk = File(walk, part)
                            val target = walk
                            Text("›", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                part,
                                color = if (i == parts.lastIndex) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                modifier = Modifier.clip(RoundedCornerShape(6.dp)).clickable { current = target }.padding(6.dp)
                            )
                        }
                    }
                    StorageLabel(entries)
                }
                Box {
                    IconButton(onClick = { menuOpen = true }) { Icon(Icons.Filled.MoreVert, "Menu", tint = MaterialTheme.colorScheme.onSurface) }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("New folder") },
                            onClick = { menuOpen = false; dialog = FmDialog.NewFolder }
                        )
                        DropdownMenuItem(
                            text = { Text("New file") },
                            onClick = { menuOpen = false; dialog = FmDialog.NewFile }
                        )
                        DropdownMenuItem(
                            text = { Text("Sort: ${sort.label}") },
                            onClick = {
                                sort = SortMode.values()[(sort.ordinal + 1) % SortMode.values().size]
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showHidden) "Hide hidden files" else "Show hidden files") },
                            onClick = { menuOpen = false; showHidden = !showHidden }
                        )
                        DropdownMenuItem(
                            text = { Text("Downloads folder") },
                            onClick = {
                                menuOpen = false
                                current = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("App storage") },
                            onClick = { menuOpen = false; current = context.filesDir }
                        )
                        DropdownMenuItem(
                            text = { Text("Refresh") },
                            onClick = { menuOpen = false; refreshKey++ }
                        )
                    }
                }
            } else {
                IconButton(onClick = { selection = emptySet() }) { Icon(Icons.Filled.Close, "Cancel", tint = MaterialTheme.colorScheme.onSurface) }
                Text("${selection.size} selected", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                IconButton(onClick = { selection = entries.map { it.absolutePath }.toSet() }) {
                    Icon(Icons.Filled.SelectAll, "Select all", tint = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { clipboard = selectedFiles; clipboardMove = false; selection = emptySet(); toast("Copied") }) {
                    Icon(Icons.Filled.ContentCopy, "Copy", tint = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { clipboard = selectedFiles; clipboardMove = true; selection = emptySet(); toast("Ready to move") }) {
                    Icon(Icons.Filled.ContentCut, "Cut", tint = MaterialTheme.colorScheme.onSurface)
                }
                IconButton(onClick = { dialog = FmDialog.Delete(selectedFiles) }) {
                    Icon(Icons.Filled.Delete, "Delete", tint = MaterialTheme.colorScheme.error)
                }
                Box {
                    IconButton(onClick = { selMenuOpen = true }) {
                        Icon(Icons.Filled.MoreVert, "More", tint = MaterialTheme.colorScheme.onSurface)
                    }
                    DropdownMenu(expanded = selMenuOpen, onDismissRequest = { selMenuOpen = false }) {
                        if (selectedFiles.size == 1) {
                            DropdownMenuItem(
                                text = { Text("Rename") },
                                onClick = { selMenuOpen = false; dialog = FmDialog.Rename(selectedFiles[0]) }
                            )
                            if (selectedFiles[0].isFile) {
                                DropdownMenuItem(
                                    text = { Text("Share") },
                                    onClick = { selMenuOpen = false; shareFile(context, selectedFiles[0]) }
                                )
                            }
                        }
                        DropdownMenuItem(
                            text = { Text("Zip") },
                            onClick = { selMenuOpen = false; doZip(selectedFiles) }
                        )
                        if (selectedFiles.size == 1 && selectedFiles[0].isZipFile()) {
                            DropdownMenuItem(
                                text = { Text("Unzip here") },
                                onClick = { selMenuOpen = false; doUnzip(selectedFiles[0], intoFolder = false) }
                            )
                            DropdownMenuItem(
                                text = { Text("Unzip to folder") },
                                onClick = { selMenuOpen = false; doUnzip(selectedFiles[0], intoFolder = true) }
                            )
                        }
                    }
                }
            }
        }

        if (busy) LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(2.dp), color = MaterialTheme.colorScheme.primary)

        if (!allowed) {
            Column(
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.tertiaryContainer).padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Allow file access.", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall)
                Button(onClick = {
                    try {
                        val i = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                            .setData(Uri.parse("package:${context.packageName}"))
                        context.startActivity(i)
                    } catch (_: Exception) {
                        context.startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                    }
                }) { Text("Allow") }
            }
        }

        // ---- list ----------------------------------------------------------------------------
        Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            if (entries.isEmpty()) {
                Text(
                    if (current.canRead()) "Empty" else "Can't read this folder",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center)
                )
            } else {
                val fmt = remember { DateFormat.getDateInstance(DateFormat.MEDIUM) }
                LazyColumn(modifier = Modifier.fillMaxSize()) {
                    items(entries, key = { it.absolutePath }) { file ->
                        val (icon, tint) = iconFor(file)
                        val selected = file.absolutePath in selection
                        Row(
                            modifier = Modifier
                                .animateItem()
                                .fillMaxWidth()
                                .background(if (selected) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
                                .combinedClickable(
                                    onClick = {
                                        if (selection.isNotEmpty()) {
                                            selection = if (selected) selection - file.absolutePath else selection + file.absolutePath
                                        } else if (file.isDirectory) {
                                            current = file
                                        } else if (file.isZipFile()) {
                                            dialog = FmDialog.Extract(file)
                                        } else if (file.extension.equals("apk", true)) {
                                            openFile(context, file) // the system installer
                                        } else {
                                            viewerTargetFor(context, file, entries)?.let { viewer = it }
                                        }
                                    },
                                    onLongClick = { selection = selection + file.absolutePath }
                                )
                                .padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(modifier = Modifier.size(40.dp), contentAlignment = Alignment.Center) {
                                if (selected) Icon(Icons.Filled.Check, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                                else Icon(icon, null, tint = tint, modifier = Modifier.size(30.dp))
                            }
                            Spacer(Modifier.width(14.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(file.name, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    text = if (file.isDirectory) {
                                        "${file.list()?.size ?: 0} items · ${fmt.format(Date(file.lastModified()))}"
                                    } else {
                                        "${formatBytes(file.length())} · ${fmt.format(Date(file.lastModified()))}"
                                    },
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        }
                    }
                }
            }
        }

        // ---- paste bar -----------------------------------------------------------------------
        if (clipboard.isNotEmpty()) {
            Row(
                modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${clipboard.size} to ${if (clipboardMove) "move" else "copy"}",
                    color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f)
                )
                TextButton(onClick = { clipboard = emptyList() }) { Text("Cancel") }
                Button(onClick = {
                    val items = clipboard
                    val move = clipboardMove
                    val dest = current
                    clipboard = emptyList()
                    runOp(if (move) "Move" else "Copy") {
                        items.forEach { src ->
                            if (src.isDirectory && dest.absolutePath.startsWith(src.absolutePath)) return@forEach
                            val target = uniqueTarget(dest, src.name)
                            if (move) {
                                if (!src.renameTo(target)) {
                                    src.copyRecursively(target, overwrite = false)
                                    src.deleteRecursively()
                                }
                            } else {
                                src.copyRecursively(target, overwrite = false)
                            }
                        }
                    }
                }) { Text("Paste here") }
            }
        }
    }

    // ---- dialogs -----------------------------------------------------------------------------
    when (val d = dialog) {
        is FmDialog.NewFolder, is FmDialog.NewFile -> {
            val isFolder = d is FmDialog.NewFolder
            var name by remember(d) { mutableStateOf("") }
            com.example.ui.components.XenoDialog(
                onDismissRequest = { dialog = null },
                title = { Text(if (isFolder) "New folder" else "New file") },
                text = {
                    OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true, label = { Text("Name") })
                },
                confirmButton = {
                    TextButton(
                        enabled = name.isNotBlank() && !name.contains('/'),
                        onClick = {
                            val where = current
                            val n = name.trim()
                            dialog = null
                            runOp("Create") {
                                val f = File(where, n)
                                if (f.exists()) throw IllegalStateException("already exists")
                                if (isFolder) check(f.mkdirs()) { "can't create folder" } else check(f.createNewFile()) { "can't create file" }
                            }
                        }
                    ) { Text("Create") }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
            )
        }
        is FmDialog.Rename -> {
            var name by remember(d) { mutableStateOf(d.file.name) }
            com.example.ui.components.XenoDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Rename") },
                text = { OutlinedTextField(value = name, onValueChange = { name = it }, singleLine = true) },
                confirmButton = {
                    TextButton(
                        enabled = name.isNotBlank() && !name.contains('/') && name != d.file.name,
                        onClick = {
                            val src = d.file
                            val n = name.trim()
                            dialog = null
                            selection = emptySet()
                            runOp("Rename") {
                                val target = File(src.parentFile, n)
                                if (target.exists()) throw IllegalStateException("name already used")
                                check(src.renameTo(target)) { "can't rename" }
                            }
                        }
                    ) { Text("Rename") }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
            )
        }
        is FmDialog.Delete -> {
            com.example.ui.components.XenoDialog(
                onDismissRequest = { dialog = null },
                title = { Text("Delete ${d.files.size} item(s)?") },
                text = { Text("This permanently removes ${if (d.files.size == 1) d.files[0].name else "the selected items"}. It can't be undone.") },
                confirmButton = {
                    TextButton(onClick = {
                        val victims = d.files
                        dialog = null
                        selection = emptySet()
                        runOp("Delete") { victims.forEach { check(it.deleteRecursively()) { "can't delete ${it.name}" } } }
                    }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
            )
        }
        is FmDialog.Extract -> {
            com.example.ui.components.XenoDialog(
                onDismissRequest = { dialog = null },
                title = { Text(d.file.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                text = {
                    Column {
                        TextButton(
                            onClick = { dialog = null; doUnzip(d.file, intoFolder = false) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Unzip here", modifier = Modifier.fillMaxWidth()) }
                        TextButton(
                            onClick = { dialog = null; doUnzip(d.file, intoFolder = true) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Unzip to \"${d.file.nameWithoutExtension}\"", maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth()) }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { dialog = null }) { Text("Cancel") } }
            )
        }
        null -> {}
    }
}

// ---------------------------------------------------------------------------------------------
// Downloads: live progress for everything the browser (or the apps) downloaded
// ---------------------------------------------------------------------------------------------

@Composable
fun DownloadsScreen(
    onClose: () -> Unit,
    onShowInFiles: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val items by DownloadTracker.items.collectAsState()
    var viewer by remember { mutableStateOf<FileViewerTarget?>(null) }
    LaunchedEffect(Unit) { DownloadTracker.refresh(context) }
    BackHandler { onClose() }

    viewer?.let { v ->
        FileViewerHost(target = v, onClose = { viewer = null })
        return
    }

    Column(modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.surfaceContainerLowest).testTag("downloads_screen")) {
        Row(
            modifier = Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow).padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = MaterialTheme.colorScheme.onSurface) }
            Column(modifier = Modifier.weight(1f)) {
                Text("Downloads", color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(horizontal = 6.dp))
                StorageLabel(items.map { it.id to it.state })
            }
            IconButton(onClick = {
                onShowInFiles(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS).absolutePath)
            }) { Icon(Icons.Filled.FolderOpen, "Open folder", tint = MaterialTheme.colorScheme.onSurface) }
        }
        if (items.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No downloads yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(modifier = Modifier.fillMaxSize()) {
                items(items, key = { it.id }) { item ->
                  Box(Modifier.animateItem()) {
                    DownloadRow(item, context, onShowInFiles) { file ->
                        if (file.extension.equals("apk", true)) openFile(context, file)
                        else viewerTargetFor(context, file, listOf(file))?.let { viewer = it }
                    }
                  }
                }
            }
        }
    }
}

@Composable
private fun DownloadRow(
    item: TransferItem,
    context: Context,
    onShowInFiles: (String) -> Unit,
    onOpen: (File) -> Unit
) {
    val file = item.localPath?.let { File(it) }
    val running = item.state == TransferState.RUNNING || item.state == TransferState.QUEUED || item.state == TransferState.PAUSED
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = item.state == TransferState.DONE && file != null) { file?.let { onOpen(it) } }
            .padding(horizontal = 16.dp, vertical = 10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            val (icon, tint) = file?.let { iconFor(it) } ?: (Icons.AutoMirrored.Filled.InsertDriveFile to Color(0xFFB0BEC5))
            Icon(icon, null, tint = tint, modifier = Modifier.size(30.dp))
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(item.fileName, color = MaterialTheme.colorScheme.onSurface, style = MaterialTheme.typography.bodyMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val status = when (item.state) {
                    TransferState.QUEUED -> "Waiting…"
                    TransferState.RUNNING ->
                        if (item.total > 0) "${formatBytes(item.bytes)} of ${formatBytes(item.total)}" else formatBytes(item.bytes)
                    TransferState.PAUSED -> "Paused · ${formatBytes(item.bytes)}"
                    TransferState.FAILED -> "Failed"
                    TransferState.DONE -> formatBytes(if (item.total > 0) item.total else item.bytes)
                }
                Text(status, color = if (item.state == TransferState.FAILED) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
            }
            if (item.state == TransferState.DONE && file != null) {
                IconButton(onClick = { file.parentFile?.let { onShowInFiles(it.absolutePath) } }) {
                    Icon(Icons.Filled.FolderOpen, "Show in files", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            IconButton(onClick = { DownloadTracker.cancel(context, item.id) }) {
                Icon(if (running) Icons.Filled.Close else Icons.Filled.Delete, if (running) "Cancel" else "Delete", tint = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (running) {
            Spacer(Modifier.height(6.dp))
            if (item.fraction >= 0f) {
                LinearProgressIndicator(
                    progress = { item.fraction },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest
                )
            } else {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth().height(3.dp), color = MaterialTheme.colorScheme.primary, trackColor = MaterialTheme.colorScheme.surfaceContainerHighest)
            }
        }
    }
}
