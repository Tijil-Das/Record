package com.record.app.ui.screens.camera

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.Surface
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.core.resolutionselector.AspectRatioStrategy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.video.*
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.R
import com.record.app.data.FileRepository
import com.record.app.ui.components.PhotoViewerDialog
import com.record.app.ui.components.performIfEnabled
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

object VolumeShutterDispatcher {
    var onVolumeShutter: (() -> Unit)? = null
}

private data class SessionMediaItem(
    val fileName: String,
    val isVideo: Boolean
)

@SuppressLint("MissingPermission")
@Composable
fun CameraScreen(
    studentName: String,
    isMiscellaneous: Boolean = false,
    onDone: () -> Unit,
    onBack: () -> Unit,
    fasterShooting: Boolean = false,
    hapticsEnabled: Boolean = true,
    defaultFlash: String = "AUTO",
    defaultLens: String = "BACK",
    onFlashChanged: (String) -> Unit = {},
    onLensChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val repo = remember { FileRepository() }
    val density = LocalDensity.current

    val targetFolder = remember(studentName, isMiscellaneous) {
        if (isMiscellaneous) FileRepository.MISCELLANEOUS_DIR
        else FileRepository.studentFolder(studentName)
    }

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var hasAudioPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasAudioPermission = granted
    }

    if (!hasCameraPermission) {
        LaunchedEffect(Unit) {
            if (!permissionDeniedOnce) {
                cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
            }
        }
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black)
                .padding(32.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Camera access needed", color = Color.White, style = MaterialTheme.typography.titleLarge)
                Spacer(Modifier.height(12.dp))
                Text(
                    "Record uses the in-app camera so you can shoot multiple photos and videos in one fast session.",
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Allow camera")
                }
                if (permissionDeniedOnce) {
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = {
                        context.startActivity(
                            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                        )
                    }) {
                        Text("Open app settings", color = Color.White)
                    }
                }
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = onBack) {
                    Text("Go back", color = Color.White.copy(alpha = 0.7f))
                }
            }
        }
        return
    }

    var isVideoMode by remember { mutableStateOf(false) }
    var flashMode by remember { mutableStateOf(defaultFlash) }
    var lensFacing by remember {
        mutableIntStateOf(
            if (defaultLens == "FRONT") CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        )
    }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var zoomLevel by remember { mutableFloatStateOf(1f) }
    var sessionItems by remember { mutableStateOf<List<SessionMediaItem>>(emptyList()) }
    var pendingCaptures by remember { mutableIntStateOf(0) }
    var isRecording by remember { mutableStateOf(false) }
    var recordingSeconds by remember { mutableIntStateOf(0) }
    var activeRecording by remember { mutableStateOf<Recording?>(null) }
    var isWaitingToClose by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var focusRingVisible by remember { mutableStateOf(false) }
    var focusRingX by remember { mutableFloatStateOf(0f) }
    var focusRingY by remember { mutableFloatStateOf(0f) }
    var shutterScale by remember { mutableFloatStateOf(1f) }
    var lowStorageWarning by remember { mutableStateOf(false) }
    var viewerIndex by remember { mutableStateOf<Int?>(null) }

    LaunchedEffect(Unit) {
        val free = repo.getAvailableStorage()
        lowStorageWarning = free < 200L * 1024 * 1024
    }

    // Request mic permission once when switching to Video mode
    LaunchedEffect(isVideoMode) {
        if (isVideoMode && !hasAudioPermission) {
            audioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    // Live recording timer
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordingSeconds = 0
            while (isRecording) {
                delay(1000)
                recordingSeconds++
            }
        } else {
            recordingSeconds = 0
        }
    }

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var videoCapture by remember { mutableStateOf<VideoCapture<Recorder>?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val executor = remember { Executors.newFixedThreadPool(2) }
    val mainExecutor = remember { ContextCompat.getMainExecutor(context) }

    val photoCounter = remember { AtomicInteger(0) }
    val videoCounter = remember { AtomicInteger(0) }

    LaunchedEffect(targetFolder) {
        if (isMiscellaneous) {
            val highestPhoto = repo.getHighestMiscNumber("jpg")
            val highestVideo = repo.getHighestMiscNumber("mp4")
            photoCounter.set(highestPhoto)
            videoCounter.set(highestVideo)
        } else {
            val existing = repo.scanPhotos(studentName)
            val highest = existing.mapNotNull { it.removeSuffix(".jpg").toIntOrNull() }.maxOrNull() ?: 0
            photoCounter.set(highest)
        }
    }

    // Keep screen on while camera is open
    val window = remember { (context as? Activity)?.window }
    DisposableEffect(Unit) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(Unit) {
        onDispose {
            activeRecording?.stop()
            executor.shutdown()
        }
    }

    // Orientation listener for upright EXIF rotation
    DisposableEffect(imageCapture, videoCapture) {
        val listener = object : OrientationEventListener(context) {
            override fun onOrientationChanged(orientation: Int) {
                if (orientation == ORIENTATION_UNKNOWN) return
                val rotation = when (orientation) {
                    in 45..134 -> Surface.ROTATION_270
                    in 135..224 -> Surface.ROTATION_180
                    in 225..314 -> Surface.ROTATION_90
                    else -> Surface.ROTATION_0
                }
                imageCapture?.targetRotation = rotation
                videoCapture?.targetRotation = rotation
            }
        }
        listener.enable()
        onDispose { listener.disable() }
    }

    fun finishAndExit(goDone: Boolean) {
        if (isWaitingToClose) return
        if (isRecording) {
            activeRecording?.stop()
        }
        if (pendingCaptures <= 0 && !isRecording) {
            if (goDone) onDone() else onBack()
        } else {
            isWaitingToClose = true
            scope.launch {
                while (pendingCaptures > 0 || isRecording) {
                    delay(60)
                }
                isWaitingToClose = false
                if (goDone) onDone() else onBack()
            }
        }
    }

    BackHandler { finishAndExit(goDone = false) }

    fun capturePhoto() {
        val capture = imageCapture ?: return
        if (isWaitingToClose) return
        targetFolder.mkdirs()

        val num = photoCounter.incrementAndGet()
        pendingCaptures++

        val tmpFile = File(targetFolder, "$num.jpg.tmp")
        val finalFile = File(targetFolder, "$num.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tmpFile).build()

        haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.TextHandleMove)
        shutterScale = 0.86f
        scope.launch {
            delay(100)
            shutterScale = 1f
        }

        capture.takePicture(
            outputOptions,
            executor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    val renamed = tmpFile.renameTo(finalFile)
                    if (!renamed) {
                        tmpFile.copyTo(finalFile, overwrite = true)
                        tmpFile.delete()
                    }
                    scope.launch {
                        if (!isMiscellaneous) {
                            repo.ensureStudentJsonOnPhotoSaved(studentName)
                        }
                        sessionItems = sessionItems + SessionMediaItem(finalFile.name, isVideo = false)
                        pendingCaptures = (pendingCaptures - 1).coerceAtLeast(0)
                    }
                }

                override fun onError(exc: ImageCaptureException) {
                    tmpFile.delete()
                    scope.launch {
                        pendingCaptures = (pendingCaptures - 1).coerceAtLeast(0)
                        errorMessage = "Could not save photo: ${exc.message ?: "Camera error"}"
                    }
                }
            }
        )
    }

    fun toggleVideoRecording() {
        val vc = videoCapture ?: return
        if (isWaitingToClose) return

        if (isRecording) {
            haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.TextHandleMove)
            activeRecording?.stop()
            return
        }

        targetFolder.mkdirs()
        val num = videoCounter.incrementAndGet()
        val finalFile = File(targetFolder, "$num.mp4")
        val fileOutputOptions = FileOutputOptions.Builder(finalFile).build()

        haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.LongPress)
        isRecording = true

        val pending = vc.output
            .prepareRecording(context, fileOutputOptions)
            .apply {
                if (hasAudioPermission) withAudioEnabled()
            }

        activeRecording = pending.start(mainExecutor) { event ->
            when (event) {
                is VideoRecordEvent.Finalize -> {
                    isRecording = false
                    activeRecording = null
                    if (event.hasError()) {
                        finalFile.delete()
                        errorMessage = "Video error (${event.error})"
                    } else if (finalFile.exists() && finalFile.length() > 0L) {
                        sessionItems = sessionItems + SessionMediaItem(finalFile.name, isVideo = true)
                    }
                }
            }
        }
    }

    fun onShutterTriggered() {
        if (isVideoMode) toggleVideoRecording() else capturePhoto()
    }

    // Wire up hardware Volume Up/Down keys
    DisposableEffect(isVideoMode, isRecording) {
        VolumeShutterDispatcher.onVolumeShutter = { onShutterTriggered() }
        onDispose { VolumeShutterDispatcher.onVolumeShutter = null }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val previewView = remember { PreviewView(context) }
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        LaunchedEffect(lensFacing, fasterShooting, isVideoMode) {
            try {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val cameraProvider = withContext(Dispatchers.IO) { cameraProviderFuture.get() }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

                val cameraSelector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()

                cameraProvider.unbindAll()
                val boundCamera = if (isVideoMode) {
                    val recorder = Recorder.Builder()
                        .setQualitySelector(
                            QualitySelector.from(
                                Quality.HIGHEST,
                                FallbackStrategy.lowerQualityOrHigherThan(Quality.SD)
                            )
                        )
                        .build()
                    val vc = VideoCapture.withOutput(recorder)
                    videoCapture = vc
                    imageCapture = null
                    cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, vc)
                } else {
                    val captureMode = if (fasterShooting)
                        ImageCapture.CAPTURE_MODE_MINIMIZE_LATENCY
                    else
                        ImageCapture.CAPTURE_MODE_MAXIMIZE_QUALITY

                    val ic = ImageCapture.Builder()
                        .setCaptureMode(captureMode)
                        .setJpegQuality(100)
                        .setResolutionSelector(
                            ResolutionSelector.Builder()
                                .setResolutionStrategy(ResolutionStrategy.HIGHEST_AVAILABLE_STRATEGY)
                                .setAspectRatioStrategy(AspectRatioStrategy.RATIO_4_3_FALLBACK_AUTO_STRATEGY)
                                .build()
                        )
                        .build()
                    imageCapture = ic
                    videoCapture = null
                    cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, ic)
                }
                camera = boundCamera
                hasFlashUnit = boundCamera.cameraInfo.hasFlashUnit()
            } catch (e: Exception) {
                errorMessage = "Camera unavailable or in use (${e.message ?: "error"})"
            }
        }

        LaunchedEffect(flashMode, imageCapture, isVideoMode, isRecording) {
            if (!isVideoMode) {
                imageCapture?.flashMode = when (flashMode) {
                    "ON" -> ImageCapture.FLASH_MODE_ON
                    "OFF" -> ImageCapture.FLASH_MODE_OFF
                    else -> ImageCapture.FLASH_MODE_AUTO
                }
            } else {
                camera?.cameraControl?.enableTorch(flashMode == "ON" && isRecording)
            }
        }

        LaunchedEffect(zoomLevel) {
            camera?.cameraControl?.setLinearZoom(((zoomLevel - 1f) / 4f).coerceIn(0f, 1f))
        }

        // Tap-to-focus + pinch-to-zoom overlay
        Box(
            modifier = Modifier
                .fillMaxSize()
                .pointerInput(Unit) {
                    detectTapGestures { offset ->
                        focusRingX = offset.x
                        focusRingY = offset.y
                        focusRingVisible = true
                        val meteringPoint = previewView.meteringPointFactory.createPoint(offset.x, offset.y)
                        val action = FocusMeteringAction.Builder(meteringPoint, FocusMeteringAction.FLAG_AF)
                            .setAutoCancelDuration(3, TimeUnit.SECONDS)
                            .build()
                        camera?.cameraControl?.startFocusAndMetering(action)
                        scope.launch {
                            delay(2000)
                            focusRingVisible = false
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, _, zoom, _ ->
                        zoomLevel = (zoomLevel * zoom).coerceIn(1f, 5f)
                    }
                }
        )

        // Focus ring
        AnimatedVisibility(
            visible = focusRingVisible,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            val halfRingPx = with(density) { 32.dp.toPx() }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (focusRingX - halfRingPx).roundToInt(),
                            (focusRingY - halfRingPx).roundToInt()
                        )
                    }
                    .size(64.dp)
                    .border(2.dp, Color.White, RoundedCornerShape(10.dp))
            )
        }

        errorMessage?.let { msg ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp, start = 16.dp, end = 16.dp),
                action = {
                    TextButton(onClick = { errorMessage = null }) { Text("Dismiss") }
                }
            ) { Text(msg) }
        }

        if (lowStorageWarning) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 68.dp, start = 16.dp, end = 16.dp),
                color = Color(0xFFD98E04),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    "Low storage (< 200 MB free). Capture may fail.",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Top bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { finishAndExit(goDone = false) },
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.45f), CircleShape)
                    .size(44.dp)
            ) {
                Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }

            if (isRecording) {
                val mins = recordingSeconds / 60
                val secs = recordingSeconds % 60
                Surface(
                    color = Color(0xFFC93B3B),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "REC %02d:%02d".format(mins, secs),
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            } else {
                Text(
                    if (isMiscellaneous) "Miscellaneous" else studentName,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                )
            }

            Button(
                onClick = { finishAndExit(goDone = true) },
                enabled = !isWaitingToClose,
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.92f)),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                if (isWaitingToClose) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), color = Color.Black, strokeWidth = 2.dp)
                } else {
                    Text("Done", color = Color.Black, style = MaterialTheme.typography.labelLarge)
                }
            }
        }

        // Right side controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (hasFlashUnit) {
                CameraControlButton(
                    painter = painterResource(
                        when (flashMode) {
                            "ON" -> R.drawable.ic_flash_on
                            "OFF" -> R.drawable.ic_flash_off
                            else -> R.drawable.ic_flash_auto
                        }
                    ),
                    contentDescription = "Flash: $flashMode",
                    onClick = {
                        val next = when (flashMode) {
                            "AUTO" -> "ON"
                            "ON" -> "OFF"
                            else -> "AUTO"
                        }
                        flashMode = next
                        onFlashChanged(next)
                    }
                )
            }
            if (!isRecording) {
                CameraControlButton(
                    painter = painterResource(R.drawable.ic_camera_switch),
                    contentDescription = "Flip camera",
                    onClick = {
                        val nextFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                            CameraSelector.LENS_FACING_FRONT
                        else
                            CameraSelector.LENS_FACING_BACK
                        lensFacing = nextFacing
                        onLensChanged(if (nextFacing == CameraSelector.LENS_FACING_FRONT) "FRONT" else "BACK")
                    }
                )
            }
        }

        // Zoom badge
        if (zoomLevel > 1.05f) {
            Text(
                "${String.format("%.1f", zoomLevel)}x",
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 72.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        // Bottom bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (sessionItems.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.Bottom
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        itemsIndexed(sessionItems, key = { _, item -> item.fileName }) { index, item ->
                            val isLatest = index == sessionItems.lastIndex
                            val thumbSize = if (isLatest) 68.dp else 50.dp
                            val file = File(targetFolder, item.fileName)
                            Box(
                                modifier = Modifier
                                    .size(thumbSize)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (isLatest) 2.dp else 1.dp,
                                        color = Color.White.copy(alpha = if (isLatest) 0.85f else 0.45f),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable {
                                        if (!item.isVideo) {
                                            val photoOnlyList = sessionItems.filter { !it.isVideo }
                                            val pIdx = photoOnlyList.indexOfFirst { it.fileName == item.fileName }
                                            if (pIdx >= 0) viewerIndex = pIdx
                                        }
                                    }
                            ) {
                                if (item.isVideo) {
                                    VideoThumbBitmap(file = file, modifier = Modifier.fillMaxSize())
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Video",
                                        tint = Color.White,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(24.dp)
                                            .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                                    )
                                } else {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(file)
                                            .crossfade(true)
                                            .size(160)
                                            .build(),
                                        contentDescription = item.fileName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "${sessionItems.size} item${if (sessionItems.size == 1) "" else "s"}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            // Photo / Video mode switch (only in Miscellaneous mode)
            if (isMiscellaneous && !isRecording) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        ModeChip(
                            label = "Photo",
                            selected = !isVideoMode,
                            onClick = { isVideoMode = false }
                        )
                        ModeChip(
                            label = "Video",
                            selected = isVideoMode,
                            onClick = { isVideoMode = true }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            // Shutter / Record button
            Box(
                modifier = Modifier
                    .size(80.dp)
                    .scale(shutterScale)
                    .clip(CircleShape)
                    .border(4.dp, Color.White, CircleShape)
                    .background(
                        if (isVideoMode) Color.Black.copy(alpha = 0.25f) else Color.White
                    )
                    .clickable { onShutterTriggered() },
                contentAlignment = Alignment.Center
            ) {
                if (isVideoMode) {
                    Box(
                        modifier = Modifier
                            .size(if (isRecording) 30.dp else 60.dp)
                            .clip(RoundedCornerShape(if (isRecording) 6.dp else 30.dp))
                            .background(Color(0xFFD93025))
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .border(2.5.dp, Color.Black.copy(alpha = 0.14f), CircleShape)
                    )
                }
            }

            if (pendingCaptures > 0) {
                Spacer(Modifier.height(10.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 48.dp)
                        .height(2.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.25f)
                )
            }
        }
    }

    viewerIndex?.let { startIdx ->
        val photoNames = sessionItems.filter { !it.isVideo }.map { it.fileName }
        PhotoViewerDialog(
            studentName = studentName,
            photos = photoNames,
            initialIndex = startIdx,
            folderOverride = targetFolder,
            onDeletePhoto = { photoName ->
                scope.launch {
                    File(targetFolder, photoName).delete()
                    sessionItems = sessionItems.filter { it.fileName != photoName }
                    if (!isMiscellaneous) {
                        repo.ensureStudentJsonOnPhotoSaved(studentName)
                    }
                    if (sessionItems.none { !it.isVideo }) viewerIndex = null
                }
            },
            onDismiss = { viewerIndex = null }
        )
    }
}

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) Color.White else Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.clickable { onClick() }
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else Color.White,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
        )
    }
}

@Composable
private fun VideoThumbBitmap(file: File, modifier: Modifier = Modifier) {
    var bmp by remember(file.absolutePath) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(file.absolutePath) {
        bmp = withContext(Dispatchers.IO) {
            try {
                val retriever = MediaMetadataRetriever()
                retriever.setDataSource(file.absolutePath)
                val frame = retriever.getFrameAtTime(0)
                retriever.release()
                frame
            } catch (_: Exception) {
                null
            }
        }
    }
    if (bmp != null) {
        Image(
            bitmap = bmp!!.asImageBitmap(),
            contentDescription = file.name,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier.background(Color.DarkGray))
    }
}

@Composable
private fun CameraControlButton(
    painter: Painter,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
            .size(44.dp)
    ) {
        Icon(painter = painter, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
