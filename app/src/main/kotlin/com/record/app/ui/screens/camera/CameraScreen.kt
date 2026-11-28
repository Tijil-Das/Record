package com.record.app.ui.screens.camera

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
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
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.material.icons.rounded.Cameraswitch
import androidx.compose.material.icons.rounded.FlashAuto
import androidx.compose.material.icons.rounded.FlashOff
import androidx.compose.material.icons.rounded.FlashOn
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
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

@Composable
fun CameraScreen(
    studentName: String,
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

    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var permissionDeniedOnce by remember { mutableStateOf(false) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (!granted) permissionDeniedOnce = true
    }

    if (!hasCameraPermission) {
        LaunchedEffect(Unit) {
            if (!permissionDeniedOnce) {
                permissionLauncher.launch(Manifest.permission.CAMERA)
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
                Text(
                    "Camera access needed",
                    color = Color.White,
                    style = MaterialTheme.typography.titleLarge
                )
                Spacer(Modifier.height(12.dp))
                Text(
                    "Record uses the in-app camera so you can shoot multiple photos in one fast batch.",
                    color = Color.White.copy(alpha = 0.75f),
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(24.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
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

    var flashMode by remember { mutableStateOf(defaultFlash) }
    var lensFacing by remember {
        mutableIntStateOf(
            if (defaultLens == "FRONT") CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
        )
    }
    var hasFlashUnit by remember { mutableStateOf(false) }
    var zoomLevel by remember { mutableFloatStateOf(1f) }
    var sessionPhotos by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingCaptures by remember { mutableIntStateOf(0) }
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

    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val executor = remember { Executors.newFixedThreadPool(2) }
    val photoCounter = remember { AtomicInteger(0) }

    LaunchedEffect(studentName) {
        val existing = repo.scanPhotos(studentName)
        val highest = existing.mapNotNull { it.removeSuffix(".jpg").toIntOrNull() }.maxOrNull() ?: 0
        photoCounter.set(highest)
    }

    // Keep screen on only while camera is open
    val window = remember { (context as? Activity)?.window }
    DisposableEffect(Unit) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    // Orientation listener for upright EXIF rotation even in landscape holds
    DisposableEffect(imageCapture) {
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
            }
        }
        listener.enable()
        onDispose { listener.disable() }
    }

    fun finishAndExit(goDone: Boolean) {
        if (isWaitingToClose) return
        if (pendingCaptures <= 0) {
            if (goDone) onDone() else onBack()
        } else {
            isWaitingToClose = true
            scope.launch {
                while (pendingCaptures > 0) {
                    delay(50)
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
        val folder = FileRepository.studentFolder(studentName)
        folder.mkdirs()

        val num = photoCounter.incrementAndGet()
        pendingCaptures++

        val tmpFile = File(folder, "$num.jpg.tmp")
        val finalFile = File(folder, "$num.jpg")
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
                        repo.ensureStudentJsonOnPhotoSaved(studentName)
                        sessionPhotos = sessionPhotos + finalFile.name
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

    // Wire up hardware Volume Up/Down keys as shutter
    DisposableEffect(Unit) {
        VolumeShutterDispatcher.onVolumeShutter = { capturePhoto() }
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

        LaunchedEffect(lensFacing, fasterShooting) {
            try {
                val cameraProviderFuture = ProcessCameraProvider.getInstance(context)
                val cameraProvider = withContext(Dispatchers.IO) { cameraProviderFuture.get() }

                val preview = Preview.Builder().build().also {
                    it.surfaceProvider = previewView.surfaceProvider
                }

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

                val cameraSelector = CameraSelector.Builder()
                    .requireLensFacing(lensFacing)
                    .build()

                cameraProvider.unbindAll()
                val boundCamera = cameraProvider.bindToLifecycle(
                    lifecycleOwner, cameraSelector, preview, ic
                )
                camera = boundCamera
                hasFlashUnit = boundCamera.cameraInfo.hasFlashUnit()
            } catch (e: Exception) {
                errorMessage = "Camera unavailable or in use (${e.message ?: "error"})"
            }
        }

        LaunchedEffect(flashMode, imageCapture) {
            imageCapture?.flashMode = when (flashMode) {
                "ON" -> ImageCapture.FLASH_MODE_ON
                "OFF" -> ImageCapture.FLASH_MODE_OFF
                else -> ImageCapture.FLASH_MODE_AUTO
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

        // Focus ring positioned accurately in pixels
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

        // Error message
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
                    "Low storage (< 200 MB free). Photos may fail.",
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

            Text(
                studentName,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            )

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
                    icon = when (flashMode) {
                        "ON" -> Icons.Rounded.FlashOn
                        "OFF" -> Icons.Rounded.FlashOff
                        else -> Icons.Rounded.FlashAuto
                    },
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
            CameraControlButton(
                icon = Icons.Rounded.Cameraswitch,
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

        // Zoom badge
        if (zoomLevel > 1.05f) {
            Text(
                "${String.format("%.1f", zoomLevel)}x",
                color = Color.White.copy(alpha = 0.9f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 72.dp)
                    .background(Color.Black.copy(alpha = 0.45f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        // Bottom bar: session thumbnail strip + shutter
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            if (sessionPhotos.isNotEmpty()) {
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
                        itemsIndexed(sessionPhotos, key = { _, name -> name }) { index, photoName ->
                            val isLatest = index == sessionPhotos.lastIndex
                            val thumbSize = if (isLatest) 68.dp else 50.dp
                            val photoFile = File(FileRepository.studentFolder(studentName), photoName)
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(photoFile)
                                    .crossfade(true)
                                    .size(160)
                                    .build(),
                                contentDescription = "Photo $photoName",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(thumbSize)
                                    .clip(RoundedCornerShape(8.dp))
                                    .border(
                                        width = if (isLatest) 2.dp else 1.dp,
                                        color = Color.White.copy(alpha = if (isLatest) 0.85f else 0.45f),
                                        shape = RoundedCornerShape(8.dp)
                                    )
                                    .clickable { viewerIndex = index }
                            )
                        }
                    }
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        color = Color.Black.copy(alpha = 0.55f),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "${sessionPhotos.size} photo${if (sessionPhotos.size == 1) "" else "s"}",
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall,
                            fontFeatureSettings = "tnum",
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .scale(shutterScale)
                        .clip(CircleShape)
                        .background(Color.White)
                        .clickable { capturePhoto() },
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .border(3.dp, Color.Black.copy(alpha = 0.12f), CircleShape)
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
        PhotoViewerDialog(
            studentName = studentName,
            photos = sessionPhotos,
            initialIndex = startIdx,
            onDeletePhoto = { photoName ->
                scope.launch {
                    repo.deletePhoto(studentName, photoName)
                    sessionPhotos = sessionPhotos.filter { it != photoName }
                    repo.ensureStudentJsonOnPhotoSaved(studentName)
                    if (sessionPhotos.isEmpty()) viewerIndex = null
                }
            },
            onDismiss = { viewerIndex = null }
        )
    }
}

@Composable
private fun CameraControlButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    IconButton(
        onClick = onClick,
        modifier = Modifier
            .background(Color.Black.copy(alpha = 0.45f), CircleShape)
            .size(44.dp)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
