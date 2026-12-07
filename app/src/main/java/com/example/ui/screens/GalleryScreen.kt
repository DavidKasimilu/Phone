package com.example.ui.screens

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import com.example.ui.components.PhotoViewerTopBar
import androidx.compose.foundation.border
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.CloudDone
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AddPhotoAlternate
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.VideoCall
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material.icons.filled.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.example.data.models.MediaItem
import com.example.ui.components.VideoGridItemCard
import com.example.ui.components.VideoPlayerModal
import com.example.ui.components.VideoThumbnailImage
import com.example.ui.viewmodel.MediaFilter

enum class GalleryTab { IMAGES, VIDEOS }

private enum class GalleryPage { PHOTOS, COLLECTIONS }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    mediaItems: List<MediaItem>,
    filter: MediaFilter,
    selectedImageItem: MediaItem?,
    selectedVideoItem: MediaItem?,
    isControlsHidden: Boolean,
    onToggleHide: (Boolean) -> Unit,
    onFilterChange: (MediaFilter) -> Unit,
    onSelectImage: (MediaItem?) -> Unit,
    onSelectVideo: (MediaItem?) -> Unit,
    onRefresh: () -> Unit,
    onOpenBuiltInCamera: () -> Unit = {},
    onAddCustomMedia: ((android.net.Uri, Boolean, String) -> Unit)? = null,
    onDeleteMedia: ((MediaItem) -> Unit)? = null,
    onDeleteDemoMedia: (() -> Unit)? = null,
    onAddSampleVideos: (() -> Unit)? = null,
    onAddSamplePhotos: (() -> Unit)? = null,
    onClose: (() -> Unit)? = null,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
    modifier: Modifier = Modifier
) {
    var currentTab by remember { mutableStateOf(GalleryTab.VIDEOS) }
    var mediaToDelete by remember { mutableStateOf<MediaItem?>(null) }
    // Back closes the Media screen (folders are now just sections in one grid)
    BackHandler(enabled = selectedImageItem == null && selectedVideoItem == null && onClose != null) {
        onClose?.invoke()
    }

    val context = LocalContext.current

    var galleryPage by remember { mutableStateOf(GalleryPage.PHOTOS) }
    var openedFolder by remember { mutableStateOf<String?>(null) }
    BackHandler(enabled = openedFolder != null && selectedImageItem == null && selectedVideoItem == null) {
        openedFolder = null
    }

    var hasVideoPermission by remember {
        mutableStateOf(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
            } else {
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
            }
        )
    }

    val videoPermissionsLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { perms ->
        val granted = perms.values.any { it }
        hasVideoPermission = granted
        onRefresh()
    }

    fun requestVideoPermissions() {
        val perms = mutableListOf<String>()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            perms.add(Manifest.permission.READ_MEDIA_VIDEO)
            perms.add(Manifest.permission.READ_MEDIA_IMAGES)
            if (Build.VERSION.SDK_INT >= 34) {
                perms.add("android.permission.READ_MEDIA_VISUAL_USER_SELECTED")
            }
        } else {
            perms.add(Manifest.permission.READ_EXTERNAL_STORAGE)
            perms.add(Manifest.permission.WRITE_EXTERNAL_STORAGE)
        }
        videoPermissionsLauncher.launch(perms.toTypedArray())
    }

    // Video Picker Launcher for adding videos with thumbnails
    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            onAddCustomMedia?.invoke(it, true, "Video_${System.currentTimeMillis() % 10000}.mp4")
        }
    }

    // Photo Picker Launcher
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        uri?.let {
            onAddCustomMedia?.invoke(it, false, "Photo_${System.currentTimeMillis() % 10000}.jpg")
        }
    }

    val photosCount = remember(mediaItems) { mediaItems.count { !it.isVideo } }
    val videosCount = remember(mediaItems) { mediaItems.count { it.isVideo } }

    val filteredItems = remember(mediaItems, filter, currentTab) {
        when (currentTab) {
            GalleryTab.IMAGES -> mediaItems.filter { !it.isVideo }
            GalleryTab.VIDEOS -> mediaItems.filter { it.isVideo }
        }
    }

    // Check if any demo items exist to show explicit cleanup button
    val hasDemoItems = remember(mediaItems) {
        mediaItems.any {
            it.id in 8000L..9999L ||
            it.uri.toString().contains("sample") ||
            it.uri.toString().contains("commondatastorage") ||
            it.uri.toString().contains("unsplash")
        }
    }

    Box(modifier = modifier.fillMaxSize().background(Color(0xFF131313)).testTag("gallery_screen")) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Google Photos style top row: status pill, create (+), refresh, profile
            var showPlusMenu by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(22.dp))
                        .background(Color(0xFF2A2A2A))
                        .padding(horizontal = 16.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CloudDone,
                        contentDescription = null,
                        tint = Color(0xFFE2E2E2),
                        modifier = Modifier.size(22.dp)
                    )
                    Text(
                        text = "${photosCount + videosCount} items",
                        fontSize = 15.sp,
                        color = Color(0xFFE2E2E2)
                    )
                }
                Spacer(modifier = Modifier.weight(1f))

                Box {
                    IconButton(
                        onClick = { showPlusMenu = true },
                        modifier = Modifier.testTag("gallery_create_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Add,
                            contentDescription = "Create",
                            tint = Color(0xFFE2E2E2),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                    if (!hasVideoPermission) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(top = 8.dp, end = 8.dp)
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF6B6B))
                        )
                    }
                    DropdownMenu(
                        expanded = showPlusMenu,
                        onDismissRequest = { showPlusMenu = false },
                        shape = RoundedCornerShape(24.dp),
                        containerColor = Color(0xFF2A2A2A)
                    ) {
                        DropdownMenuItem(
                            text = { Text("Take photo") },
                            onClick = {
                                showPlusMenu = false
                                onOpenBuiltInCamera()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Import photo") },
                            onClick = {
                                showPlusMenu = false
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier.testTag("import_photo_btn")
                        )
                        DropdownMenuItem(
                            text = { Text("Import video") },
                            onClick = {
                                showPlusMenu = false
                                videoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                )
                            },
                            modifier = Modifier.testTag("import_video_btn")
                        )
                        if (!hasVideoPermission) {
                            DropdownMenuItem(
                                text = { Text("Allow access to photos & videos") },
                                onClick = {
                                    showPlusMenu = false
                                    requestVideoPermissions()
                                },
                                modifier = Modifier.testTag("grant_media_perm_btn")
                            )
                        }
                        if (hasDemoItems && onDeleteDemoMedia != null) {
                            DropdownMenuItem(
                                text = { Text("Delete demo media", color = Color(0xFFFF6B6B)) },
                                onClick = {
                                    showPlusMenu = false
                                    onDeleteDemoMedia()
                                },
                                modifier = Modifier.testTag("delete_demo_media_btn")
                            )
                        }
                    }
                }

                IconButton(
                    onClick = {
                        hasVideoPermission = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
                        } else {
                            ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
                        }
                        onRefresh()
                    },
                    modifier = Modifier.testTag("refresh_gallery_btn")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = "Refresh",
                        tint = Color(0xFFE2E2E2)
                    )
                }

                Box(
                    modifier = Modifier
                        .padding(start = 6.dp)
                        .size(46.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF2A2A2A))
                        .border(3.dp, Color(0xFF4C8DFF), CircleShape)
                        .then(
                            if (onClose != null) Modifier.clickable(onClick = onClose) else Modifier
                        )
                        .testTag("close_media_manager_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (onClose != null) Icons.Filled.Close else Icons.Filled.Person,
                        contentDescription = if (onClose != null) "Close Media" else "Profile",
                        tint = Color(0xFFE2E2E2),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            // Photos / Videos filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 2.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple(GalleryTab.IMAGES, if (photosCount > 0) "Photos ($photosCount)" else "Photos", "gallery_tab_images"),
                    Triple(GalleryTab.VIDEOS, if (videosCount > 0) "Videos ($videosCount)" else "Videos", "gallery_tab_videos")
                ).forEach { (tab, label, tag) ->
                    val selected = currentTab == tab
                    Text(
                        text = label,
                        fontSize = 15.sp,
                        color = if (selected) Color(0xFFE2E2E2) else Color(0xFFC6C6C6),
                        modifier = Modifier
                            .clip(RoundedCornerShape(20.dp))
                            .background(if (selected) Color(0xFF474747) else Color.Transparent)
                            .clickable { currentTab = tab }
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .testTag(tag)
                    )
                }
            }

            // Main Content Area
            if (filteredItems.isEmpty()) {
                    // Empty state
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(72.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = if (currentTab == GalleryTab.VIDEOS) {
                                            if (!hasVideoPermission) Icons.Filled.Lock else Icons.Filled.Videocam
                                        } else Icons.Filled.Image,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }
                            }

                            Text(
                                text = if (currentTab == GalleryTab.VIDEOS) {
                                    if (!hasVideoPermission) "Storage & Video Permission Required" else "No videos in gallery"
                                } else "No photos in gallery",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center
                            )

                            Text(
                                text = if (currentTab == GalleryTab.VIDEOS) {
                                    if (!hasVideoPermission)
                                        "Grant video permission so Xeno can scan your device folders and play all your videos."
                                    else
                                        "Import videos with thumbnails from your device using the button below"
                                } else
                                    "Take photos using the camera or import photos from your device",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 24.dp)
                            )

                            Spacer(modifier = Modifier.height(6.dp))

                            if (currentTab == GalleryTab.VIDEOS && !hasVideoPermission) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = { requestVideoPermissions() },
                                        modifier = Modifier.testTag("empty_grant_video_perm_btn")
                                    ) {
                                        Icon(Icons.Filled.VideoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Grant Video Permission")
                                    }

                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = {
                                                videoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                                )
                                            },
                                            modifier = Modifier.testTag("empty_add_video_btn")
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Import Video")
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                try {
                                                    val intent = Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                                        data = Uri.fromParts("package", context.packageName, null)
                                                    }
                                                    context.startActivity(intent)
                                                } catch (_: Exception) {}
                                            }
                                        ) {
                                            Text("App Settings")
                                        }
                                    }
                                }
                            } else {
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (currentTab == GalleryTab.VIDEOS) {
                                        Button(
                                            onClick = {
                                                videoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                                                )
                                            },
                                            modifier = Modifier.testTag("empty_add_video_btn")
                                        ) {
                                            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Import Video")
                                        }
                                    } else {
                                        Button(
                                            onClick = onOpenBuiltInCamera,
                                            modifier = Modifier.testTag("empty_open_camera_btn")
                                        ) {
                                            Icon(Icons.Filled.PhotoCamera, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Open Camera")
                                        }

                                        OutlinedButton(
                                            onClick = {
                                                photoPickerLauncher.launch(
                                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                                )
                                            },
                                            modifier = Modifier.testTag("empty_import_photo_btn")
                                        ) {
                                            Icon(Icons.Filled.AddPhotoAlternate, contentDescription = null, modifier = Modifier.size(18.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Import Photo")
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    Column(modifier = Modifier.fillMaxSize()) {
                        if (currentTab == GalleryTab.VIDEOS && !hasVideoPermission) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier.weight(1f),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                                    ) {
                                        Icon(
                                            Icons.Filled.Lock,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Grant permission to see all device video folders",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onPrimaryContainer
                                        )
                                    }
                                    TextButton(
                                        onClick = { requestVideoPermissions() },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                    ) {
                                        Text("Grant", fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }

                        if (galleryPage == GalleryPage.COLLECTIONS) {
                            val folderName = openedFolder
                            if (folderName == null) {
                                CollectionsPage(
                                    mediaItems = mediaItems,
                                    onOpenFolder = { openedFolder = it },
                                    onShowPhotos = {
                                        currentTab = GalleryTab.IMAGES
                                        galleryPage = GalleryPage.PHOTOS
                                    },
                                    onShowVideos = {
                                        currentTab = GalleryTab.VIDEOS
                                        galleryPage = GalleryPage.PHOTOS
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                            } else {
                                FolderGroupedGrid(
                                    items = mediaItems.filter { it.folderName == folderName },
                                    gridState = gridState,
                                    onItemClick = { item ->
                                        if (item.isVideo) onSelectVideo(item) else onSelectImage(item)
                                    },
                                    onItemLongClick = { mediaToDelete = it },
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            MonthGroupedGrid(
                                items = filteredItems,
                                gridState = gridState,
                                onItemClick = { item ->
                                    if (item.isVideo) onSelectVideo(item) else onSelectImage(item)
                                },
                                onItemLongClick = { mediaToDelete = it },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        GalleryBottomPill(
                            page = galleryPage,
                            onPage = {
                                galleryPage = it
                                openedFolder = null
                            },
                            onCreate = onOpenBuiltInCamera
                        )
                    }
                }
            }

        // Fullscreen Photo Viewer with HorizontalPager
        selectedImageItem?.let { imageItem ->
            val photos = filteredItems.filter { !it.isVideo }
            val initialIndex = photos.indexOfFirst { it.id == imageItem.id }.coerceAtLeast(0)
            val pagerState = rememberPagerState(initialPage = initialIndex) { photos.size.coerceAtLeast(1) }
            val currentPhoto = if (photos.isNotEmpty() && pagerState.currentPage in photos.indices) {
                photos[pagerState.currentPage]
            } else {
                imageItem
            }

            BackHandler {
                onSelectImage(null)
            }

            Surface(
                modifier = Modifier
                    .fillMaxSize()
                    .testTag("fullscreen_photo_viewer"),
                color = Color.Black
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { page ->
                        val photo = photos.getOrNull(page) ?: currentPhoto
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(LocalContext.current)
                                    .data(photo.uri)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = photo.displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }

                    PhotoViewerTopBar(
                        dateMillis = currentPhoto.dateAdded,
                        onBack = { onSelectImage(null) },
                        onDelete = if (onDeleteMedia != null) ({ mediaToDelete = currentPhoto }) else null,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                }
            }
        }

        // Fullscreen Video Player Modal
        selectedVideoItem?.let { videoItem ->
            VideoPlayerModal(
                videoItem = videoItem,
                isControlsHidden = isControlsHidden,
                onToggleHide = onToggleHide,
                onClose = { onSelectVideo(null) },
                onDeleteVideo = { target ->
                    onSelectVideo(null)
                    onDeleteMedia?.invoke(target)
                }
            )
        }

        // Delete Confirmation Dialog
        mediaToDelete?.let { target ->
            AlertDialog(
                onDismissRequest = { mediaToDelete = null },
                icon = { Icon(Icons.Filled.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                title = { Text(if (target.isVideo) "Delete Video?" else "Delete Photo?") },
                text = { Text("Are you sure you want to delete \"${target.displayName}\" from your gallery?") },
                confirmButton = {
                    Button(
                        onClick = {
                            mediaToDelete = null
                            if (selectedImageItem?.id == target.id) {
                                onSelectImage(null)
                            }
                            if (selectedVideoItem?.id == target.id) {
                                onSelectVideo(null)
                            }
                            onDeleteMedia?.invoke(target)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.testTag("confirm_delete_media_btn")
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    OutlinedButton(
                        onClick = { mediaToDelete = null },
                        modifier = Modifier.testTag("cancel_delete_media_btn")
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Floating Action Buttons
        if (selectedVideoItem == null && selectedImageItem == null) {
            when (currentTab) {
                GalleryTab.VIDEOS -> {
                    ExtendedFloatingActionButton(
                        onClick = {
                            videoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        },
                        icon = { Icon(Icons.Filled.VideoCall, contentDescription = null) },
                        text = { Text("Add Video") },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 16.dp, bottom = 16.dp)
                            .testTag("add_video_fab")
                    )
                }
                GalleryTab.IMAGES -> {
                    // No camera FAB
                }
            }
        }
    }
}

/**
 * Clean, properly spaced card item for the Photos Grid with delete affordance
 */
@Composable
private fun GalleryPhotoGridItem(
    item: MediaItem,
    onClick: () -> Unit,
    onDelete: ((MediaItem) -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier
            .aspectRatio(1f)
            .clickable(onClick = onClick)
            .testTag("gallery_photo_${item.id}")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (item.isVideo) {
                VideoThumbnailImage(
                    item = item,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Duration & play icon badge for video items in photos grid
                Surface(
                    shape = RoundedCornerShape(6.dp),
                    color = Color.Black.copy(alpha = 0.7f),
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 4.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PlayArrow,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(12.dp)
                        )
                        Text(
                            text = item.formattedDuration,
                            style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                }
            } else {
                AsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(item.uri)
                        .size(360, 360)
                        .memoryCacheKey(item.uri.toString())
                        .diskCacheKey(item.uri.toString())
                        .crossfade(true)
                        .build(),
                    contentDescription = item.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Quick delete icon on top right
            if (onDelete != null) {
                IconButton(
                    onClick = { onDelete(item) },
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(4.dp)
                        .size(28.dp)
                        .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                        .testTag("delete_photo_item_${item.id}")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Delete,
                        contentDescription = "Delete photo",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }
    }
}

/**
 * Beautiful Material 3 Folder Card with cover image/video thumbnail,
 * album badge, item count, and subtle gradient scrim.
 */
@Composable
fun MediaFolderCard(
    name: String,
    count: Int,
    coverItem: MediaItem?,
    isVideo: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f)),
        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        modifier = modifier
            .aspectRatio(1f)
            .clickable(onClick = onClick)
            .testTag(if (isVideo) "video_folder_$name" else "photo_folder_$name")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (coverItem != null) {
                if (coverItem.isVideo) {
                    VideoThumbnailImage(
                        item = coverItem,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    AsyncImage(
                        model = ImageRequest.Builder(LocalContext.current)
                            .data(coverItem.uri)
                            .size(360, 360)
                            .crossfade(true)
                            .build(),
                        contentDescription = name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isVideo) Icons.Filled.Videocam else Icons.Filled.Image,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }

            // Top Badge with Folder Icon
            Surface(
                shape = RoundedCornerShape(8.dp),
                color = Color.Black.copy(alpha = 0.65f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .padding(8.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isVideo) "Video Album" else "Album",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }

            // Bottom Scrim with Folder Name and Count
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                        )
                    )
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Column {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = Color.White,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (isVideo) "$count ${if (count == 1) "Video" else "Videos"}" else "$count ${if (count == 1) "Photo" else "Photos"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color.White.copy(alpha = 0.75f)
                    )
                }
            }
        }
    }
}

/**
 * Simple gallery grid: media is grouped by folder. Each folder gets a small header
 * (name + item count) followed by a 3-column grid of square thumbnails.
 * Works for both photos and videos. Tap opens the item, long-press asks to delete it.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGroupedGrid(
    items: List<MediaItem>,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onItemClick: (MediaItem) -> Unit,
    onItemLongClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val groups = remember(items) {
        items.groupBy { it.folderName }
            .map { (name, list) -> name to list.sortedByDescending { it.dateAdded } }
            .sortedByDescending { (_, list) -> list.firstOrNull()?.dateAdded ?: 0L }
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 110.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("gallery_folder_grid"),
        contentPadding = PaddingValues(start = 4.dp, top = 0.dp, end = 4.dp, bottom = 96.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
        verticalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        groups.forEach { (folderName, folderItems) ->
            item(
                key = "folder_header_$folderName",
                span = { GridItemSpan(maxLineSpan) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 8.dp, end = 8.dp, top = 14.dp, bottom = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = folderName,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = folderItems.size.toString(),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            itemsIndexed(
                folderItems,
                key = { index, item -> "m_${folderName}_${item.id}_${item.uri}_$index" }
            ) { _, item ->
                FolderGridThumb(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongClick = { onItemLongClick(item) }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FolderGridThumb(
    item: MediaItem,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    corner: androidx.compose.ui.unit.Dp = 4.dp
) {
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(corner))
            .background(Color(0xFF1A1A1A))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .testTag("gallery_thumb_${item.id}")
    ) {
        if (item.isVideo) {
            VideoThumbnailImage(
                item = item,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(horizontal = 5.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = Icons.Filled.PlayArrow,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = item.formattedDuration,
                    style = MaterialTheme.typography.labelSmall.copy(fontSize = 10.sp),
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )
            }
        } else {
            AsyncImage(
                model = ImageRequest.Builder(LocalContext.current)
                    .data(item.uri)
                    .size(300, 300)
                    .memoryCacheKey(item.uri.toString())
                    .diskCacheKey(item.uri.toString())
                    .crossfade(true)
                    .build(),
                contentDescription = item.displayName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}


/** Google Photos style grid: all media newest first, 5 columns, 1dp gaps, centered month headers. */
@Composable
private fun MonthGroupedGrid(
    items: List<MediaItem>,
    gridState: androidx.compose.foundation.lazy.grid.LazyGridState,
    onItemClick: (MediaItem) -> Unit,
    onItemLongClick: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val groups = remember(items) {
        val thisYear = java.util.Calendar.getInstance().get(java.util.Calendar.YEAR)
        val monthOnly = java.text.SimpleDateFormat("MMMM", java.util.Locale.getDefault())
        val monthYear = java.text.SimpleDateFormat("MMMM yyyy", java.util.Locale.getDefault())
        val cal = java.util.Calendar.getInstance()
        items.sortedByDescending { it.dateAdded }
            .groupBy {
                cal.timeInMillis = it.dateAdded * 1000L
                val date = java.util.Date(it.dateAdded * 1000L)
                if (cal.get(java.util.Calendar.YEAR) == thisYear) monthOnly.format(date) else monthYear.format(date)
            }
            .toList()
    }

    LazyVerticalGrid(
        state = gridState,
        columns = GridCells.Adaptive(minSize = 76.dp),
        modifier = modifier
            .fillMaxSize()
            .testTag("gallery_folder_grid"),
        contentPadding = PaddingValues(bottom = 24.dp),
        horizontalArrangement = Arrangement.spacedBy(1.dp),
        verticalArrangement = Arrangement.spacedBy(1.dp)
    ) {
        groups.forEach { (label, list) ->
            item(key = "month_$label", span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = label,
                    fontSize = 17.sp,
                    color = Color(0xFFE2E2E2),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 18.dp)
                )
            }
            itemsIndexed(
                list,
                key = { index, item -> "mg_${label}_${item.id}_${item.uri}_$index" }
            ) { _, item ->
                FolderGridThumb(
                    item = item,
                    onClick = { onItemClick(item) },
                    onLongClick = { onItemLongClick(item) },
                    corner = 0.dp
                )
            }
        }
    }
}

/** Collections page: "On this device" folders + "Other Collections" tiles. */
@Composable
private fun CollectionsPage(
    mediaItems: List<MediaItem>,
    onOpenFolder: (String) -> Unit,
    onShowPhotos: () -> Unit,
    onShowVideos: () -> Unit,
    modifier: Modifier = Modifier
) {
    val folders = remember(mediaItems) {
        mediaItems.groupBy { it.folderName }
            .map { (name, list) -> name to list.sortedByDescending { it.dateAdded } }
            .sortedByDescending { (_, list) -> list.firstOrNull()?.dateAdded ?: 0L }
    }
    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "On this device",
                    fontSize = 19.sp,
                    color = Color(0xFFE2E2E2),
                    modifier = Modifier.weight(1f)
                )
                Text(text = "${folders.size}", fontSize = 14.sp, color = Color(0xFFC6C6C6))
            }
        }
        item {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(folders, key = { it.first }) { (name, list) ->
                    val cover = list.firstOrNull()
                    Box(
                        modifier = Modifier
                            .size(width = 120.dp, height = 150.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(Color(0xFF1B1B1B))
                            .clickable { onOpenFolder(name) }
                    ) {
                        if (cover != null) {
                            if (cover.isVideo) {
                                VideoThumbnailImage(
                                    item = cover,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                AsyncImage(
                                    model = ImageRequest.Builder(LocalContext.current)
                                        .data(cover.uri)
                                        .size(300, 300)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))
                                    )
                                )
                        )
                        Text(
                            text = name,
                            color = Color.White,
                            fontSize = 15.sp,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(12.dp)
                        )
                    }
                }
            }
        }
        item {
            Text(
                text = "Other Collections",
                fontSize = 19.sp,
                color = Color(0xFFE2E2E2),
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 28.dp, bottom = 14.dp)
            )
        }
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                CollectionTile(
                    icon = Icons.Filled.PhotoLibrary,
                    label = "Photos",
                    onClick = onShowPhotos,
                    modifier = Modifier.weight(1f)
                )
                CollectionTile(
                    icon = Icons.Filled.PlayArrow,
                    label = "Videos",
                    onClick = onShowVideos,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CollectionTile(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .background(Color(0xFF1B1B1B))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = Color(0xFFE2E2E2))
        Text(text = label, fontSize = 16.sp, color = Color(0xFFE2E2E2))
    }
}

/** Floating-style pill navigation: Photos | Collections | Create (opens the camera). */
@Composable
private fun GalleryBottomPill(
    page: GalleryPage,
    onPage: (GalleryPage) -> Unit,
    onCreate: () -> Unit
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Row(
            modifier = Modifier
                .clip(RoundedCornerShape(40.dp))
                .background(Color(0xFF1B1B1B))
                .padding(6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            val items = listOf(
                Triple(GalleryPage.PHOTOS, "Photos", Icons.Filled.PhotoLibrary),
                Triple(GalleryPage.COLLECTIONS, "Collections", Icons.Filled.Collections)
            )
            items.forEach { (target, label, icon) ->
                val selected = page == target
                Row(
                    modifier = Modifier
                        .clip(RoundedCornerShape(30.dp))
                        .background(if (selected) Color(0xFF474747) else Color.Transparent)
                        .clickable { onPage(target) }
                        .padding(horizontal = 18.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (selected) {
                        Icon(imageVector = icon, contentDescription = null, tint = Color(0xFFE2E2E2), modifier = Modifier.size(22.dp))
                    }
                    Text(text = label, fontSize = 16.sp, color = Color(0xFFE2E2E2))
                }
            }
            Text(
                text = "Create",
                fontSize = 16.sp,
                color = Color(0xFFE2E2E2),
                modifier = Modifier
                    .clip(RoundedCornerShape(30.dp))
                    .clickable(onClick = onCreate)
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            )
        }
    }
}
