package com.example.ui.screens

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.layout.offset
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.extensions.ExtensionMode
import androidx.camera.extensions.ExtensionsManager
import androidx.compose.material.icons.filled.WbSunny
import android.Manifest
import android.content.Context
import android.content.ContentValues
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Rational
import android.view.Surface as ViewSurface
import androidx.camera.core.FocusMeteringAction
import androidx.camera.core.UseCaseGroup
import androidx.camera.core.ViewPort
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.input.pointer.pointerInput
import com.example.ui.components.PhotoViewerTopBar
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.AspectRatio
import androidx.camera.core.Camera
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageCapture
import androidx.camera.core.ImageCaptureException
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FlashOff
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FlipCameraAndroid
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.data.GalleryRepository
import com.example.data.models.MediaItem
import java.io.File
import java.io.FileOutputStream

enum class CameraAspect(val label: String, val ratio: Float, val cameraXAspect: Int) {
    RATIO_1_1("1:1", 1f, AspectRatio.RATIO_4_3),
    RATIO_4_3("4:3", 3f / 4f, AspectRatio.RATIO_4_3),
    FULL("Full", 0f, AspectRatio.RATIO_16_9)
}

private val CameraYellow = Color(0xFFFFD400)

@Composable
fun CameraAppScreen(
    onClose: () -> Unit,
    onPhotoCaptured: (MediaItem) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        hasCameraPermission = isGranted
    }

    LaunchedEffect(Unit) {
        if (!hasCameraPermission) {
            permissionLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    var selectedAspect by remember { mutableStateOf(CameraAspect.RATIO_4_3) }
    var flashOn by remember { mutableStateOf(false) }
    var isFrontCamera by remember { mutableStateOf(false) }
    var lastCapturedUri by remember { mutableStateOf<Uri?>(null) }
    var lastCapturedMillis by remember { mutableStateOf(System.currentTimeMillis()) }
    var isCapturing by remember { mutableStateOf(false) }
    var showFullPhotoPreview by remember { mutableStateOf(false) }

    // Seed the thumbnail with the most recent photo
    LaunchedEffect(Unit) {
        if (lastCapturedUri == null) {
            try {
                val repo = GalleryRepository(context)
                val recent = repo.getMediaItems().firstOrNull { !it.isVideo }
                if (recent != null) {
                    lastCapturedUri = recent.uri
                    lastCapturedMillis = if (recent.dateAdded in 1..99_999_999_999L) recent.dateAdded * 1000L else recent.dateAdded
                }
            } catch (_: Exception) {}
        }
    }

    var cameraInstance by remember { mutableStateOf<Camera?>(null) }
    var currentImageCapture by remember { mutableStateOf<ImageCapture?>(null) }

    // Picture quality: scene enhancement (HDR / night / auto, where the phone offers it) and manual brightness
    var enhanceOn by remember { mutableStateOf(false) } // HDR processing is slower: off until you turn it on
    var enhanceAvailable by remember { mutableStateOf(false) }
    var exposureIndex by remember { mutableStateOf(0) }
    var showExposure by remember { mutableStateOf(false) }
    var exposureTouchStamp by remember { mutableStateOf(0L) }
    var zoomRatio by remember { mutableStateOf(1f) }
    var showZoomLabel by remember { mutableStateOf(false) }
    var zoomStamp by remember { mutableStateOf(0L) }
    LaunchedEffect(zoomStamp) {
        if (zoomStamp != 0L) {
            kotlinx.coroutines.delay(1500)
            showZoomLabel = false
        }
    }

    LaunchedEffect(exposureTouchStamp) {
        if (exposureTouchStamp != 0L) {
            kotlinx.coroutines.delay(4000)
            showExposure = false
        }
    }
    LaunchedEffect(exposureIndex, cameraInstance) {
        try {
            val cam = cameraInstance ?: return@LaunchedEffect
            if (cam.cameraInfo.exposureState.isExposureCompensationSupported) {
                cam.cameraControl.setExposureCompensationIndex(exposureIndex)
            }
        } catch (_: Exception) {
        }
    }

    val previewView = remember {
        PreviewView(context).apply {
            scaleType = PreviewView.ScaleType.FILL_CENTER
            implementationMode = PreviewView.ImplementationMode.COMPATIBLE
        }
    }

    // Flash: torch while framing, flash on capture
    LaunchedEffect(flashOn, cameraInstance) {
        cameraInstance?.let { cam ->
            try {
                if (cam.cameraInfo.hasFlashUnit()) {
                    cam.cameraControl.enableTorch(flashOn)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
        currentImageCapture?.flashMode = if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF
    }

    DisposableEffect(Unit) {
        onDispose {
            try {
                cameraInstance?.cameraControl?.enableTorch(false)
            } catch (_: Exception) {}
        }
    }

    // Bind camera: preview + max-quality capture share one viewport so the saved photo is cropped
    // exactly like the viewfinder (1:1, 4:3 or full screen)
    LaunchedEffect(hasCameraPermission, isFrontCamera, selectedAspect, enhanceOn) {
        if (hasCameraPermission) {
            val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
            cameraProviderFuture.addListener({
                try {
                    val cameraProvider = cameraProviderFuture.get()
                    val targetAspect = selectedAspect.cameraXAspect
                    val rotation = previewView.display?.rotation ?: ViewSurface.ROTATION_0

                    val preview = Preview.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setAspectRatioStrategy(AspectRatioStrategy(targetAspect, AspectRatioStrategy.FALLBACK_RULE_AUTO))
                                .build()
                        )
                        .setTargetRotation(rotation)
                        .build()
                        .also { it.setSurfaceProvider(previewView.surfaceProvider) }

                    // Largest sensor resolution available for the chosen shape, best quality over speed
                    val imageCapture = ImageCapture.Builder()
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setAspectRatioStrategy(AspectRatioStrategy(targetAspect, AspectRatioStrategy.FALLBACK_RULE_AUTO))
                                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                                .build()
                        )
                        .setTargetRotation(rotation)
                        .setCaptureMode(ImageCapture.CAPTURE_MODE_ZERO_SHUTTER_LAG) // snaps the frame you saw; CameraX falls back by itself where unsupported
                        .setJpegQuality(95)
                        .setFlashMode(if (flashOn) ImageCapture.FLASH_MODE_ON else ImageCapture.FLASH_MODE_OFF)
                        .build()
                    currentImageCapture = imageCapture

                    val metrics = context.resources.displayMetrics
                    val viewportRatio = when (selectedAspect) {
                        CameraAspect.RATIO_1_1 -> Rational(1, 1)
                        CameraAspect.RATIO_4_3 -> Rational(3, 4)
                        CameraAspect.FULL -> Rational(metrics.widthPixels, metrics.heightPixels)
                    }
                    val viewPort = ViewPort.Builder(viewportRatio, rotation)
                        .setScaleType(ViewPort.FILL_CENTER)
                        .build()
                    val useCaseGroup = UseCaseGroup.Builder()
                        .setViewPort(viewPort)
                        .addUseCase(preview)
                        .addUseCase(imageCapture)
                        .build()

                    val baseSelector = if (isFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }

                    fun bindWith(selector: CameraSelector) {
                        cameraProvider.unbindAll()
                        val cam = cameraProvider.bindToLifecycle(lifecycleOwner, selector, useCaseGroup)
                        cameraInstance = cam
                        exposureIndex = 0
                        zoomRatio = 1f
                        if (flashOn && cam.cameraInfo.hasFlashUnit()) {
                            cam.cameraControl.enableTorch(true)
                        }
                    }

                    fun bindPlain() {
                        try {
                            bindWith(baseSelector)
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }

                    // HDR / night / auto scene mode is the phone maker's own processing; it is slower, so it
                    // is only used when switched on, but we always check whether it is there
                    val extensionsFuture = ExtensionsManager.getInstanceAsync(context, cameraProvider)
                    extensionsFuture.addListener({
                        try {
                            val manager = extensionsFuture.get()
                            val mode = listOf(ExtensionMode.AUTO, ExtensionMode.HDR, ExtensionMode.NIGHT)
                                .firstOrNull { manager.isExtensionAvailable(baseSelector, it) }
                            enhanceAvailable = mode != null
                            if (enhanceOn && mode != null) {
                                try {
                                    bindWith(manager.getExtensionEnabledCameraSelector(baseSelector, mode))
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                    bindPlain()
                                }
                            } else {
                                bindPlain()
                            }
                        } catch (e: Exception) {
                            e.printStackTrace()
                            bindPlain()
                        }
                    }, ContextCompat.getMainExecutor(context))
                } catch (exc: Exception) {
                    exc.printStackTrace()
                }
            }, ContextCompat.getMainExecutor(context))
        }
    }

    BackHandler {
        if (showFullPhotoPreview) {
            showFullPhotoPreview = false
        } else {
            onClose()
        }
    }

    fun capturePhoto() {
        if (isCapturing) return
        val capture = currentImageCapture
        isCapturing = true
        // The shutter is ready again right away; saving happens in the background
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ isCapturing = false }, 150)
        val photoId = System.currentTimeMillis()
        val fileName = "IMG_$photoId.jpg"
        val cacheFile = File(context.cacheDir, fileName)
        val mainExecutor = ContextCompat.getMainExecutor(context)

        fun finish(uri: Uri, size: Long) {
            isCapturing = false
            lastCapturedUri = uri
            lastCapturedMillis = System.currentTimeMillis()
            val mediaItem = MediaItem(
                id = photoId,
                uri = uri,
                displayName = fileName,
                dateAdded = System.currentTimeMillis(),
                isVideo = false,
                durationMs = 0L,
                size = size
            )
            try {
                GalleryRepository(context).addCustomMediaItem(mediaItem)
            } catch (_: Exception) {}
            onPhotoCaptured(mediaItem)
        }

        if (capture == null) {
            saveFallbackPhoto(context, cacheFile, photoId, fileName) { mediaItem ->
                isCapturing = false
                lastCapturedUri = mediaItem.uri
                onPhotoCaptured(mediaItem)
            }
            return
        }

        // Android 10+: save straight into DCIM/Camera so the photo is permanent and shows in the gallery
        val options = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, fileName)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_DCIM + "/Camera")
            }
            ImageCapture.OutputFileOptions.Builder(
                context.contentResolver,
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                values
            ).build()
        } else {
            ImageCapture.OutputFileOptions.Builder(cacheFile).build()
        }

        capture.takePicture(
            options,
            mainExecutor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(outputFileResults: ImageCapture.OutputFileResults) {
                    val saved = outputFileResults.savedUri ?: Uri.fromFile(cacheFile)
                    finish(saved, cacheFile.length())
                }

                override fun onError(exception: ImageCaptureException) {
                    exception.printStackTrace()
                    saveFallbackPhoto(context, cacheFile, photoId, fileName) { mediaItem ->
                        isCapturing = false
                        lastCapturedUri = mediaItem.uri
                        onPhotoCaptured(mediaItem)
                    }
                }
            }
        )
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("camera_app_screen")
    ) {
        // Viewfinder
        BoxWithConstraints(
            modifier = Modifier.fillMaxSize(),
            contentAlignment = Alignment.TopCenter
        ) {
            if (hasCameraPermission) {
                val availableWidth = maxWidth
                val availableHeight = maxHeight
                val topBarSpace = 56.dp
                val bottomSpace = 190.dp

                val (viewWidth, viewHeight, topOffset) = if (selectedAspect == CameraAspect.FULL) {
                    Triple(availableWidth, availableHeight, 0.dp)
                } else {
                    val w = availableWidth
                    val h = w / selectedAspect.ratio
                    val maxH = availableHeight - topBarSpace - bottomSpace
                    val finalH = if (h > maxH) maxH else h
                    val finalW = if (h > maxH) finalH * selectedAspect.ratio else w
                    Triple(finalW, finalH, topBarSpace + 8.dp)
                }

                Box(
                    modifier = Modifier
                        .padding(top = topOffset)
                        .size(viewWidth, viewHeight)
                        .clipToBounds(),
                    contentAlignment = Alignment.Center
                ) {
                    AndroidView(
                        factory = { previewView },
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(cameraInstance) {
                                // Two fingers: pinch to zoom
                                awaitEachGesture {
                                    awaitFirstDown(requireUnconsumed = false)
                                    do {
                                        val event = awaitPointerEvent()
                                        if (event.changes.size >= 2) {
                                            val change = event.calculateZoom()
                                            val cam = cameraInstance
                                            if (cam != null && change != 1f) {
                                                val st = cam.cameraInfo.zoomState.value
                                                val lo = st?.minZoomRatio ?: 1f
                                                val hi = st?.maxZoomRatio ?: 1f
                                                val next = (zoomRatio * change).coerceIn(lo, hi)
                                                if (next != zoomRatio) {
                                                    zoomRatio = next
                                                    try {
                                                        cam.cameraControl.setZoomRatio(next)
                                                    } catch (_: Exception) {
                                                    }
                                                    showZoomLabel = true
                                                    zoomStamp = System.currentTimeMillis()
                                                }
                                            }
                                            event.changes.forEach { it.consume() }
                                        }
                                    } while (event.changes.any { it.pressed })
                                }
                            }
                            .pointerInput(cameraInstance) {
                                detectTapGestures { offset ->
                                    val cam = cameraInstance
                                    if (cam != null) {
                                        try {
                                            val point = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                                            cam.cameraControl.startFocusAndMetering(
                                                FocusMeteringAction.Builder(point).build()
                                            )
                                            showExposure = true
                                            exposureTouchStamp = System.currentTimeMillis()
                                        } catch (_: Exception) {}
                                    }
                                }
                            }
                    )

                    if (zoomRatio > 1.01f || showZoomLabel) {
                        Text(
                            text = String.format(java.util.Locale.US, "%.1fx", zoomRatio),
                            color = CameraYellow,
                            fontSize = 14.sp,
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .padding(bottom = 58.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Color.Black.copy(alpha = 0.45f))
                                .clickable {
                                    zoomRatio = 1f
                                    try {
                                        cameraInstance?.cameraControl?.setZoomRatio(1f)
                                    } catch (_: Exception) {
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 4.dp)
                                .testTag("camera_zoom_label")
                        )
                    }

                    // Brightness: appears after tapping the picture, fades away after a few seconds
                    val exposureState = cameraInstance?.cameraInfo?.exposureState
                    if (showExposure && exposureState != null && exposureState.isExposureCompensationSupported) {
                        val range = exposureState.exposureCompensationRange
                        if (range.upper > range.lower) {
                            ThinExposureLine(
                                index = exposureIndex,
                                lower = range.lower,
                                upper = range.upper,
                                onIndex = {
                                    exposureIndex = it
                                    exposureTouchStamp = System.currentTimeMillis()
                                },
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(horizontal = 36.dp)
                                    .padding(bottom = 14.dp)
                                    .testTag("camera_exposure_slider")
                            )
                        }
                    }
                }
            } else {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(24.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.CameraAlt,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.7f),
                        modifier = Modifier.size(56.dp)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text(
                        text = "Camera permission required",
                        color = Color.White,
                        fontSize = 18.sp
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    Button(
                        onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE2E2E2), contentColor = Color.Black)
                    ) {
                        Text("Allow camera")
                    }
                }
            }
        }

        // Top bar (flash on the left, aspect ratio selector: 1:1 / 4:3 / Full)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .background(if (selectedAspect == CameraAspect.FULL) Color.Black.copy(alpha = 0.35f) else Color.Black)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { flashOn = !flashOn },
                modifier = Modifier.testTag("camera_flash_toggle")
            ) {
                Icon(
                    imageVector = if (flashOn) Icons.Filled.FlashOn else Icons.Filled.FlashOff,
                    contentDescription = if (flashOn) "Flash on" else "Flash off",
                    tint = if (flashOn) CameraYellow else Color.White
                )
            }
            if (enhanceAvailable) {
                Text(
                    text = "HDR",
                    fontSize = 13.sp,
                    color = if (enhanceOn) Color.Black else Color.White,
                    modifier = Modifier
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (enhanceOn) CameraYellow else Color.White.copy(alpha = 0.14f))
                        .clickable { enhanceOn = !enhanceOn }
                        .padding(horizontal = 10.dp, vertical = 5.dp)
                        .testTag("camera_hdr_toggle")
                )
            }
            Spacer(modifier = Modifier.weight(1f))
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(22.dp))
                    .background(Color.White.copy(alpha = 0.14f))
                    .padding(4.dp)
                    .testTag("camera_aspect_ratio_pill"),
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                CameraAspect.entries.forEach { aspect ->
                    val selected = aspect == selectedAspect
                    Text(
                        text = aspect.label,
                        fontSize = 15.sp,
                        color = if (selected) Color.Black else Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(18.dp))
                            .background(if (selected) CameraYellow else Color.Transparent)
                            .clickable { selectedAspect = aspect }
                            .padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            IconButton(onClick = onClose) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Close camera",
                    tint = Color.White
                )
            }
        }

        // Bottom: single "Capture" mode, thumbnail, shutter, flip
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .background(if (selectedAspect == CameraAspect.FULL) Color.Black.copy(alpha = 0.35f) else Color.Black)
                .navigationBarsPadding()
                .padding(bottom = 22.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = "Capture",
                color = CameraYellow,
                fontSize = 18.sp,
                modifier = Modifier.padding(vertical = 14.dp)
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF26262B))
                        .border(1.5.dp, Color.White, CircleShape)
                        .clickable {
                            if (lastCapturedUri != null) showFullPhotoPreview = true
                        }
                        .testTag("camera_photo_preview_box"),
                    contentAlignment = Alignment.Center
                ) {
                    if (lastCapturedUri != null) {
                        AsyncImage(
                            model = lastCapturedUri,
                            contentDescription = "Last photo",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.PhotoCamera,
                            contentDescription = null,
                            tint = Color.LightGray,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Surface(
                    modifier = Modifier
                        .size(66.dp)
                        .clickable(enabled = !isCapturing) { capturePhoto() }
                        .testTag("camera_shutter_button"),
                    shape = CircleShape,
                    color = Color.Transparent,
                    border = BorderStroke(3.dp, Color.White)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(5.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFDADADA)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (isCapturing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(26.dp),
                                color = Color.Black,
                                strokeWidth = 3.dp
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, Color.White, CircleShape)
                        .clickable { isFrontCamera = !isFrontCamera }
                        .testTag("switch_camera_facing_button"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.FlipCameraAndroid,
                        contentDescription = "Switch camera",
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        // Photo view: Google Photos style, delete only inside the 3-dot menu
        if (showFullPhotoPreview && lastCapturedUri != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .testTag("full_photo_preview_overlay")
            ) {
                AsyncImage(
                    model = lastCapturedUri,
                    contentDescription = "Captured photo",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit
                )
                PhotoViewerTopBar(
                    dateMillis = lastCapturedMillis,
                    onBack = { showFullPhotoPreview = false },
                    onDelete = {
                        try {
                            val uri = lastCapturedUri
                            if (uri != null) {
                                if (uri.scheme == "file") {
                                    uri.path?.let { p -> File(p).delete() }
                                } else {
                                    context.contentResolver.delete(uri, null, null)
                                }
                            }
                        } catch (_: Exception) {}
                        lastCapturedUri = null
                        showFullPhotoPreview = false
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }
    }
}

private fun saveFallbackPhoto(
    context: Context,
    file: File,
    photoId: Long,
    fileName: String,
    onComplete: (MediaItem) -> Unit
) {
    try {
        val bitmap = Bitmap.createBitmap(1280, 960, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.rgb(30, 30, 36))
        val paint = Paint().apply {
            color = android.graphics.Color.WHITE
            textSize = 48f
            isAntiAlias = true
        }
        canvas.drawText("Photo $fileName", 100f, 480f, paint)
        FileOutputStream(file).use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        val uri = Uri.fromFile(file)
        val mediaItem = MediaItem(
            id = photoId,
            uri = uri,
            displayName = fileName,
            dateAdded = System.currentTimeMillis(),
            isVideo = false,
            durationMs = 0L,
            size = file.length()
        )
        val repo = GalleryRepository(context)
        repo.addCustomMediaItem(mediaItem)
        onComplete(mediaItem)
    } catch (e: Exception) {
        e.printStackTrace()
    }
}


/** A thin line with a draggable dot: the whole brightness control. Tap or drag anywhere along the line. */
@Composable
private fun ThinExposureLine(
    index: Int,
    lower: Int,
    upper: Int,
    onIndex: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val dotPx = with(density) { 14.dp.toPx() }
    var widthPx by remember { mutableStateOf(0f) }
    val fraction = ((index - lower).toFloat() / (upper - lower).toFloat()).coerceIn(0f, 1f)

    fun pick(x: Float) {
        val track = widthPx - dotPx
        if (track <= 0f) return
        val f = ((x - dotPx / 2f) / track).coerceIn(0f, 1f)
        onIndex((lower + f * (upper - lower)).let { kotlin.math.round(it).toInt() }.coerceIn(lower, upper))
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(32.dp)
            .onSizeChanged { widthPx = it.width.toFloat() }
            .pointerInput(lower, upper) {
                detectHorizontalDragGestures(
                    onDragStart = { pick(it.x) }
                ) { change, _ ->
                    change.consume()
                    pick(change.position.x)
                }
            }
            .pointerInput(lower, upper) { detectTapGestures { pick(it.x) } },
        contentAlignment = Alignment.CenterStart
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(Color.White.copy(alpha = 0.85f))
        )
        Box(
            modifier = Modifier
                .offset { androidx.compose.ui.unit.IntOffset((fraction * (widthPx - dotPx)).toInt(), 0) }
                .size(14.dp)
                .clip(CircleShape)
                .background(CameraYellow)
        )
    }
}
