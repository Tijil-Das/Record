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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.R
import com.record.app.data.FileRepository
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.PhotoViewerDialog
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.components.performIfEnabled
import com.record.app.ui.theme.CameraColors
import com.record.app.ui.theme.Motion
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.semanticColors
import com.record.app.ui.theme.tabular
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

// Screen goal: Capture multiple photos (or videos in miscellaneous mode) rapidly in a single session.
// Primary action: Oversized bottom-center shutter button (or hardware volume keys).
// Reading order: 1st live camera preview, 2nd top student label & Done button, 3rd shutter & session strip.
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
    volumeShutterEnabled: Boolean = true,
    jpegQuality: Int = 100,
    lowStorageMb: Int = 200,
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
            modifier = Modifier
                .fillMaxSize()
                .background(CameraColors.Backdrop)
                .statusBarsPadding()
                .navigationBarsPadding(),
            contentAlignment = Alignment.Center
        ) {
            ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(Space.xxl),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        text = "Camera access needed",
                        color = CameraColors.OnOverlay,
                        style = MaterialTheme.typography.titleLarge,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.md))
                    Text(
                        text = "Record uses the in-app camera so you can shoot multiple photos and videos in one fast session.",
                        color = CameraColors.OnOverlayMuted,
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.xl))
                    AppPrimaryButton(
                        text = "Allow camera",
                        onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (permissionDeniedOnce) {
                        Spacer(Modifier.height(Space.sm))
                        TextButton(
                            onClick = {
                                context.startActivity(
                                    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                        data = Uri.parse("package:${context.packageName}")
                                    }
                                )
                            },
                            modifier = Modifier.heightIn(min = Size.touchTarget)
                        ) {
                            Text("Open app settings", color = CameraColors.OnOverlay)
                        }
                    }
                    Spacer(Modifier.height(Space.xs))
                    TextButton(
                        onClick = onBack,
                        modifier = Modifier.heightIn(min = Size.touchTarget)
                    ) {
                        Text("Go back", color = CameraColors.OnOverlayMuted)
                    }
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

    LaunchedEffect(lowStorageMb) {
        val free = repo.getAvailableStorage()
        lowStorageWarning = lowStorageMb > 0 && free < lowStorageMb.toLong() * 1024 * 1024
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
    DisposableEffect(isVideoMode, isRecording, volumeShutterEnabled) {
        VolumeShutterDispatcher.onVolumeShutter = if (volumeShutterEnabled) {
            { onShutterTriggered() }
        } else {
            null
        }
        onDispose { VolumeShutterDispatcher.onVolumeShutter = null }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CameraColors.Backdrop)
    ) {
        val previewView = remember { PreviewView(context) }
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        LaunchedEffect(lensFacing, fasterShooting, isVideoMode, jpegQuality) {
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
                        .setJpegQuality(jpegQuality.coerceIn(50, 100))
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
                            delay(Motion.FocusRingTimeoutMs)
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
            val halfRingPx = with(density) { (Size.cameraFocusRing / 2).toPx() }
            Box(
                modifier = Modifier
                    .offset {
                        IntOffset(
                            (focusRingX - halfRingPx).roundToInt(),
                            (focusRingY - halfRingPx).roundToInt()
                        )
                    }
                    .size(Size.cameraFocusRing)
                    .border(Size.borderThick, CameraColors.OnOverlay, RoundedCornerShape(Radius.md))
            )
        }

        // Top bar (student name constrained cleanly so Done button never wraps or clips)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = Space.lg, vertical = Space.md),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = { finishAndExit(goDone = false) },
                modifier = Modifier
                    .size(Size.touchTarget)
                    .background(CameraColors.Scrim, CircleShape)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back",
                    tint = CameraColors.OnOverlay
                )
            }

            Box(
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = Space.sm),
                contentAlignment = Alignment.Center
            ) {
                if (isRecording) {
                    val mins = recordingSeconds / 60
                    val secs = recordingSeconds % 60
                    Surface(
                        color = CameraColors.RecordRed,
                        shape = RoundedCornerShape(Radius.md)
                    ) {
                        Text(
                            text = "REC %02d:%02d".format(mins, secs),
                            color = CameraColors.OnOverlay,
                            style = MaterialTheme.typography.labelLarge.tabular(),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs)
                        )
                    }
                } else {
                    Text(
                        text = if (isMiscellaneous) "Miscellaneous" else studentName,
                        color = CameraColors.OnOverlay,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .background(CameraColors.ScrimLight, RoundedCornerShape(Radius.md))
                            .padding(horizontal = Space.md, vertical = Space.xs)
                    )
                }
            }

            Button(
                onClick = { finishAndExit(goDone = true) },
                enabled = !isWaitingToClose,
                shape = RoundedCornerShape(Radius.md),
                colors = ButtonDefaults.buttonColors(
                    containerColor = CameraColors.SurfaceChip,
                    contentColor = CameraColors.OnSurfaceChip
                ),
                contentPadding = PaddingValues(horizontal = Space.lg, vertical = Space.sm),
                modifier = Modifier.heightIn(min = Size.touchTarget)
            ) {
                if (isWaitingToClose) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(Size.iconTiny),
                        color = CameraColors.OnSurfaceChip,
                        strokeWidth = Size.borderThick
                    )
                } else {
                    Text(
                        text = "Done",
                        style = MaterialTheme.typography.labelLarge,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        // Stacked top notices & zoom badge so they never overlap each other
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = Size.topBarMinHeight + Space.md, start = Space.lg, end = Space.lg),
            verticalArrangement = Arrangement.spacedBy(Space.sm),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            errorMessage?.let { msg ->
                Snackbar(
                    action = {
                        TextButton(onClick = { errorMessage = null }) { Text("Dismiss") }
                    }
                ) {
                    Text(msg, maxLines = 3, overflow = TextOverflow.Ellipsis)
                }
            }

            if (lowStorageWarning) {
                Surface(
                    color = MaterialTheme.semanticColors.warningContainer,
                    shape = RoundedCornerShape(Radius.md)
                ) {
                    Text(
                        text = "Low storage (< 200 MB free). Capture may fail.",
                        modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm),
                        color = MaterialTheme.semanticColors.onWarningContainer,
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            if (zoomLevel > 1.05f) {
                Text(
                    text = "${String.format("%.1f", zoomLevel)}x",
                    color = CameraColors.OnOverlay,
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    modifier = Modifier
                        .background(CameraColors.Scrim, RoundedCornerShape(Radius.sm))
                        .padding(horizontal = Space.md, vertical = Space.xs)
                )
            }
        }

        // Right side controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = Space.lg),
            verticalArrangement = Arrangement.spacedBy(Space.lg)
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

        // Bottom bar
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = Space.xl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (sessionItems.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.lg, vertical = Space.sm),
                    verticalAlignment = Alignment.Bottom
                ) {
                    LazyRow(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(Space.sm),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        itemsIndexed(sessionItems, key = { _, item -> item.fileName }) { index, item ->
                            val isLatest = index == sessionItems.lastIndex
                            val thumbSize = if (isLatest) Size.cameraThumbLatest else Size.cameraThumb
                            val file = File(targetFolder, item.fileName)
                            Box(
                                modifier = Modifier
                                    .size(thumbSize)
                                    .clip(RoundedCornerShape(Radius.sm))
                                    .border(
                                        width = if (isLatest) Size.borderThick else Size.border,
                                        color = CameraColors.OnOverlay.copy(alpha = if (isLatest) 0.85f else 0.45f),
                                        shape = RoundedCornerShape(Radius.sm)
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
                                        imageVector = Icons.Rounded.PlayArrow,
                                        contentDescription = "Video",
                                        tint = CameraColors.OnOverlay,
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(Size.statusBadge)
                                            .background(CameraColors.Scrim, CircleShape)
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
                    Spacer(Modifier.width(Space.sm))
                    Surface(
                        color = CameraColors.Scrim,
                        shape = RoundedCornerShape(Radius.md)
                    ) {
                        Text(
                            text = "${sessionItems.size} item${if (sessionItems.size == 1) "" else "s"}",
                            color = CameraColors.OnOverlay,
                            style = MaterialTheme.typography.labelMedium.tabular(),
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = Space.md, vertical = Space.xs)
                        )
                    }
                }
                Spacer(Modifier.height(Space.sm))
            }

            // Photo / Video mode switch (only in Miscellaneous mode)
            if (isMiscellaneous && !isRecording) {
                Surface(
                    color = CameraColors.Scrim,
                    shape = CircleShape
                ) {
                    Row(modifier = Modifier.padding(Space.xs)) {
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
                Spacer(Modifier.height(Space.md))
            }

            // Shutter / Record button
            Box(
                modifier = Modifier
                    .size(Size.cameraShutter)
                    .scale(shutterScale)
                    .clip(CircleShape)
                    .border(Size.cameraShutterBorder, CameraColors.OnOverlay, CircleShape)
                    .background(
                        if (isVideoMode) CameraColors.ScrimLight else CameraColors.OnOverlay
                    )
                    .clickable { onShutterTriggered() },
                contentAlignment = Alignment.Center
            ) {
                if (isVideoMode) {
                    Box(
                        modifier = Modifier
                            .size(if (isRecording) Space.xxl else Size.cameraShutterInner)
                            .clip(if (isRecording) RoundedCornerShape(Radius.sm) else CircleShape)
                            .background(CameraColors.RecordRed)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(Size.cameraShutterInner)
                            .clip(CircleShape)
                            .border(Size.borderThick, CameraColors.ShutterInnerBorder, CircleShape)
                    )
                }
            }

            if (pendingCaptures > 0) {
                Spacer(Modifier.height(Space.md))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.xxxl)
                        .height(Size.borderThick),
                    color = CameraColors.OnOverlay,
                    trackColor = CameraColors.OnOverlay.copy(alpha = 0.25f)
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
        color = if (selected) CameraColors.OnOverlay else Color.Transparent,
        shape = CircleShape,
        modifier = Modifier
            .clip(CircleShape)
            .clickable { onClick() }
    ) {
        Text(
            text = label,
            color = if (selected) CameraColors.OnSurfaceChip else CameraColors.OnOverlay,
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm)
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
        Box(modifier = modifier.background(CameraColors.PlaceholderDark))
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
            .size(Size.touchTarget)
            .background(CameraColors.Scrim, CircleShape)
    ) {
        Icon(
            painter = painter,
            contentDescription = contentDescription,
            tint = CameraColors.OnOverlay,
            modifier = Modifier.size(Size.icon)
        )
    }
}
