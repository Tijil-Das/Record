package com.record.app.ui.screens.camera

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.StatFs
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.*
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.data.FileRepository
import java.io.File
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.*

@Composable
fun CameraScreen(
    studentName: String,
    onDone: () -> Unit,
    onBack: () -> Unit,
    fasterShooting: Boolean = false,
    defaultFlash: String = "AUTO",
    defaultLens: String = "BACK"
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val repo = remember { FileRepository() }

    var hasCameraPermission by remember {
        mutableStateOf(ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED)
    }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        hasCameraPermission = it
    }

    if (!hasCameraPermission) {
        LaunchedEffect(Unit) { permissionLauncher.launch(Manifest.permission.CAMERA) }
        Box(Modifier.fillMaxSize().background(Color.Black), contentAlignment = Alignment.Center) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("Camera access needed", color = Color.White, style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(16.dp))
                Button(onClick = { permissionLauncher.launch(Manifest.permission.CAMERA) }) {
                    Text("Grant permission")
                }
            }
        }
        return
    }

    // State
    var flashMode by remember { mutableStateOf(defaultFlash) }
    var lensFacing by remember { mutableIntStateOf(
        if (defaultLens == "FRONT") CameraSelector.LENS_FACING_FRONT else CameraSelector.LENS_FACING_BACK
    )}
    var zoomLevel by remember { mutableFloatStateOf(1f) }
    var sessionPhotos by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingCaptures by remember { mutableIntStateOf(0) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var focusRingVisible by remember { mutableStateOf(false) }
    var focusRingX by remember { mutableFloatStateOf(0f) }
    var focusRingY by remember { mutableFloatStateOf(0f) }
    var shutterScale by remember { mutableFloatStateOf(1f) }
    var lowStorageWarning by remember { mutableStateOf(false) }

    // Check storage
    LaunchedEffect(Unit) {
        val free = repo.getAvailableStorage()
        lowStorageWarning = free < 200L * 1024 * 1024
    }

    // CameraX refs
    var imageCapture by remember { mutableStateOf<ImageCapture?>(null) }
    var camera by remember { mutableStateOf<Camera?>(null) }
    val executor = remember { Executors.newSingleThreadExecutor() }

    // Thread-safe photo counter
    val photoCounter = remember { AtomicInteger(0) }
    LaunchedEffect(Unit) {
        // Initialize counter from existing files
        val photos = repo.scanPhotos(studentName)
        val highest = photos.mapNotNull { it.removeSuffix(".jpg").toIntOrNull() }.maxOrNull() ?: 0
        photoCounter.set(highest)
    }

    // Keep screen on
    val window = remember {
        (context as? android.app.Activity)?.window
    }
    DisposableEffect(Unit) {
        window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }

    DisposableEffect(Unit) {
        onDispose { executor.shutdown() }
    }

    fun capturePhoto() {
        val capture = imageCapture ?: return
        val folder = FileRepository.studentFolder(studentName)
        folder.mkdirs()

        // Reserve number atomically
        val num = photoCounter.incrementAndGet()
        pendingCaptures++

        val tmpFile = File(folder, "$num.jpg.tmp")
        val finalFile = File(folder, "$num.jpg")
        val outputOptions = ImageCapture.OutputFileOptions.Builder(tmpFile).build()

        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)

        // Animate shutter
        shutterScale = 0.85f

        capture.takePicture(
            outputOptions,
            executor,
            object : ImageCapture.OnImageSavedCallback {
                override fun onImageSaved(output: ImageCapture.OutputFileResults) {
                    tmpFile.renameTo(finalFile)
                    pendingCaptures--
                    sessionPhotos = sessionPhotos + finalFile.name
                }

                override fun onError(exc: ImageCaptureException) {
                    tmpFile.delete()
                    pendingCaptures--
                    errorMessage = "Failed to save photo: ${exc.message}"
                }
            }
        )

        scope.launch {
            delay(100)
            shutterScale = 1f
        }
    }

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        // Camera preview
        val previewView = remember { PreviewView(context) }
        AndroidView(
            factory = { previewView },
            modifier = Modifier.fillMaxSize()
        )

        // Setup camera
        LaunchedEffect(lensFacing) {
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

            try {
                cameraProvider.unbindAll()
                camera = cameraProvider.bindToLifecycle(
                    lifecycleOwner, cameraSelector, preview, ic
                )
            } catch (e: Exception) {
                errorMessage = "Camera error: ${e.message}"
            }
        }

        // Flash mode sync
        LaunchedEffect(flashMode) {
            imageCapture?.flashMode = when (flashMode) {
                "ON" -> ImageCapture.FLASH_MODE_ON
                "OFF" -> ImageCapture.FLASH_MODE_OFF
                else -> ImageCapture.FLASH_MODE_AUTO
            }
        }

        // Zoom
        LaunchedEffect(zoomLevel) {
            camera?.cameraControl?.setLinearZoom(((zoomLevel - 1f) / 4f).coerceIn(0f, 1f))
        }

        // Tap to focus + pinch zoom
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
                            .setAutoCancelDuration(3, java.util.concurrent.TimeUnit.SECONDS)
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
            Box(
                modifier = Modifier
                    .offset(
                        x = (focusRingX - 32.dp.value).dp,
                        y = (focusRingY - 32.dp.value).dp
                    )
                    .size(64.dp)
                    .border(2.dp, Color.White, RoundedCornerShape(8.dp))
            )
        }

        // Error message
        errorMessage?.let { msg ->
            Snackbar(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(16.dp),
                action = {
                    TextButton(onClick = { errorMessage = null }) { Text("Dismiss") }
                }
            ) { Text(msg) }
        }

        // Low storage warning
        if (lowStorageWarning) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 80.dp, start = 16.dp, end = 16.dp),
                color = Color(0xFFD98E04),
                shape = RoundedCornerShape(10.dp)
            ) {
                Text(
                    "Low storage (< 200 MB free). Photos may fail.",
                    modifier = Modifier.padding(12.dp),
                    color = Color.White,
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }

        // Top controls
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(16.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            // Back/close
            IconButton(
                onClick = {
                    // Wait for pending writes
                    scope.launch { onBack() }
                },
                modifier = Modifier
                    .background(Color.Black.copy(alpha = 0.4f), CircleShape)
                    .size(44.dp)
            ) {
                Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
            }

            // Student name
            Text(
                studentName,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.SemiBold
            )

            // Done button
            Button(
                onClick = {
                    if (pendingCaptures > 0) {
                        scope.launch {
                            // Show spinner briefly while writes complete
                            delay(500)
                            onDone()
                        }
                    } else {
                        onDone()
                    }
                },
                shape = RoundedCornerShape(10.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.9f)),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("Done", color = Color.Black, style = MaterialTheme.typography.labelLarge)
            }
        }

        // Right side controls
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Flash
            CameraControlButton(
                icon = when (flashMode) {
                    "ON" -> Icons.Rounded.FlashOn
                    "OFF" -> Icons.Rounded.FlashOff
                    else -> Icons.Rounded.FlashAuto
                },
                contentDescription = "Flash: $flashMode",
                onClick = {
                    flashMode = when (flashMode) {
                        "AUTO" -> "ON"
                        "ON" -> "OFF"
                        else -> "AUTO"
                    }
                }
            )
            // Flip camera
            CameraControlButton(
                icon = Icons.Rounded.Cameraswitch,
                contentDescription = "Flip camera",
                onClick = {
                    lensFacing = if (lensFacing == CameraSelector.LENS_FACING_BACK)
                        CameraSelector.LENS_FACING_FRONT
                    else
                        CameraSelector.LENS_FACING_BACK
                }
            )
        }

        // Zoom indicator
        if (zoomLevel > 1.05f) {
            Text(
                "${String.format("%.1f", zoomLevel)}x",
                color = Color.White.copy(alpha = 0.8f),
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = 100.dp)
                    .background(Color.Black.copy(alpha = 0.4f), RoundedCornerShape(8.dp))
                    .padding(horizontal = 10.dp, vertical = 4.dp)
            )
        }

        // Bottom controls
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            // Thumbnail strip
            if (sessionPhotos.isNotEmpty()) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    reverseLayout = true
                ) {
                    items(sessionPhotos) { photoName ->
                        val photoFile = File(FileRepository.studentFolder(studentName), photoName)
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(photoFile)
                                .crossfade(true)
                                .size(80)
                                .build(),
                            contentDescription = "Photo $photoName",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .border(2.dp, Color.White.copy(alpha = 0.6f), RoundedCornerShape(8.dp))
                        )
                    }
                }
                Text(
                    "${sessionPhotos.size} photo${if (sessionPhotos.size == 1) "" else "s"} this session",
                    color = Color.White.copy(alpha = 0.7f),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                )
                Spacer(Modifier.height(8.dp))
            }

            // Shutter button row
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 32.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Shutter button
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
                            .border(3.dp, Color.Black.copy(alpha = 0.1f), CircleShape)
                    )
                }
            }

            // Pending indicator
            if (pendingCaptures > 0) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 32.dp)
                        .height(2.dp),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.3f)
                )
            }
        }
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
            .background(Color.Black.copy(alpha = 0.4f), CircleShape)
            .size(44.dp)
    ) {
        Icon(icon, contentDescription = contentDescription, tint = Color.White, modifier = Modifier.size(22.dp))
    }
}
