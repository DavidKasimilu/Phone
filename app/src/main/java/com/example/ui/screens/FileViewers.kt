package com.example.ui.screens

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalContext
import coil.compose.AsyncImage
import com.example.data.DocFileType
import com.example.data.DocumentFileItem
import com.example.data.DocumentRepository
import com.example.data.models.MediaItem
import com.example.ui.components.VideoPlayerModal
import java.io.File

/** What the Files app can show without leaving the app. */
sealed class FileViewerTarget {
    data class Image(val files: List<File>, val index: Int) : FileViewerTarget()
    data class Video(val file: File) : FileViewerTarget()
    data class Doc(val file: File) : FileViewerTarget()
}

private val IMAGE_EXT = setOf("jpg", "jpeg", "png", "gif", "webp", "bmp", "heic", "heif", "avif")
private val VIDEO_EXT = setOf("mp4", "mkv", "webm", "3gp", "mov", "avi", "m4v")
private val TEXT_EXT = setOf("txt", "log", "md", "csv", "json", "xml", "ini", "conf", "yml", "yaml")

private fun docTypeOf(ext: String): DocFileType? = when (ext) {
    "pdf" -> DocFileType.PDF
    "docx" -> DocFileType.DOCX
    "doc" -> DocFileType.DOC
    in TEXT_EXT -> DocFileType.TXT
    else -> null
}

/**
 * Opens [file] in the app's own viewer. Returns null (after telling the user) when the type is not
 * supported, so the phone's default "open with" chooser is never started.
 * APK files are the one exception: they go to the system installer.
 */
fun viewerTargetFor(context: Context, file: File, siblings: List<File>): FileViewerTarget? {
    val ext = file.extension.lowercase()
    return when {
        ext in IMAGE_EXT -> {
            val images = siblings.filter { it.isFile && it.extension.lowercase() in IMAGE_EXT }.ifEmpty { listOf(file) }
            FileViewerTarget.Image(images, images.indexOf(file).coerceAtLeast(0))
        }
        ext in VIDEO_EXT -> FileViewerTarget.Video(file)
        docTypeOf(ext) != null -> FileViewerTarget.Doc(file)
        else -> {
            Toast.makeText(context, "This file type isn't supported", Toast.LENGTH_SHORT).show()
            null
        }
    }
}

@Composable
fun FileViewerHost(target: FileViewerTarget, onClose: () -> Unit) {
    BackHandler { onClose() }
    when (target) {
        is FileViewerTarget.Image -> InAppImageViewer(target.files, target.index, onClose)
        is FileViewerTarget.Video -> {
            val f = target.file
            val item = remember(f) {
                MediaItem(
                    id = f.absolutePath.hashCode().toLong(),
                    uri = Uri.fromFile(f),
                    displayName = f.name,
                    dateAdded = f.lastModified() / 1000L,
                    size = f.length(),
                    isVideo = true
                )
            }
            var controlsHidden by remember { mutableStateOf(false) }
            VideoPlayerModal(
                videoItem = item,
                isControlsHidden = controlsHidden,
                onToggleHide = { controlsHidden = it },
                onClose = onClose,
                modifier = Modifier.fillMaxSize()
            )
        }
        is FileViewerTarget.Doc -> {
            val f = target.file
            val context = LocalContext.current
            val repo = remember { DocumentRepository(context.applicationContext) }
            val ext = f.extension.lowercase()
            val doc = remember(f) {
                DocumentFileItem(
                    id = f.absolutePath,
                    name = f.name,
                    filePath = f.absolutePath,
                    contentUri = Uri.fromFile(f),
                    folderName = f.parentFile?.name ?: "",
                    folderPath = f.parentFile?.absolutePath ?: "",
                    sizeBytes = f.length(),
                    lastModified = f.lastModified(),
                    extension = ext,
                    fileType = docTypeOf(ext) ?: DocFileType.TXT
                )
            }
            InAppReadOnlyDocumentViewer(
                document = doc,
                onLoadContent = { repo.openDocumentReadOnly(it) },
                onBack = onClose,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

// ---------------------------------------------------------------------------------------------
// Image viewer: swipe between the folder's images, pinch to zoom, double-tap to zoom
// ---------------------------------------------------------------------------------------------

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InAppImageViewer(files: List<File>, startIndex: Int, onClose: () -> Unit) {
    val pager = rememberPagerState(initialPage = startIndex.coerceIn(0, (files.size - 1).coerceAtLeast(0))) { files.size }
    var zoomed by remember { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pager,
            userScrollEnabled = !zoomed,
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            ZoomableImage(file = files[page], onZoomChanged = { zoomed = it })
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color(0x66000000))
                .statusBarsPadding()
                .padding(4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
            }
            Text(
                text = files.getOrNull(pager.currentPage)?.name.orEmpty(),
                color = Color.White,
                fontSize = 15.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (files.size > 1) {
                Text("${pager.currentPage + 1} / ${files.size}", color = Color(0xFFCCCCCC), fontSize = 13.sp, modifier = Modifier.padding(end = 12.dp))
            }
        }
    }
}

@Composable
private fun ZoomableImage(file: File, onZoomChanged: (Boolean) -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    var size by remember { mutableStateOf(IntSize.Zero) }

    fun clamp(o: Offset, s: Float): Offset {
        val maxX = size.width * (s - 1f) / 2f
        val maxY = size.height * (s - 1f) / 2f
        return Offset(o.x.coerceIn(-maxX, maxX), o.y.coerceIn(-maxY, maxY))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { size = it }
            .pointerInput(Unit) {
                detectTapGestures(onDoubleTap = {
                    if (scale > 1f) {
                        scale = 1f
                        offset = Offset.Zero
                    } else {
                        scale = 2.5f
                    }
                    onZoomChanged(scale > 1f)
                })
            }
            .pointerInput(Unit) {
                // Only takes over for pinches, or for panning once zoomed in, so paging still works at 1x
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        if (event.changes.size >= 2 || scale > 1f) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            scale = (scale * zoom).coerceIn(1f, 6f)
                            offset = if (scale > 1f) clamp(offset + pan, scale) else Offset.Zero
                            onZoomChanged(scale > 1f)
                            event.changes.forEach { if (it.positionChanged()) it.consume() }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = file,
            contentDescription = file.name,
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
    }
}
