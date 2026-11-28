package com.record.app.ui.screens.misc

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import android.widget.MediaController
import android.widget.VideoView
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.R
import com.record.app.data.FileRepository
import com.record.app.data.MiscMediaItem
import com.record.app.ui.components.PhotoViewerDialog
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MiscellaneousScreen(
    repo: FileRepository,
    onOpenBatchCamera: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var mediaItems by remember { mutableStateOf<List<MiscMediaItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var photoViewerStartIndex by remember { mutableStateOf<Int?>(null) }
    var activeVideo by remember { mutableStateOf<File?>(null) }
    var pendingSystemFile by remember { mutableStateOf<File?>(null) }
    var pendingSystemLaunchAction by remember { mutableStateOf<(() -> Unit)?>(null) }

    fun reloadMedia() {
        scope.launch {
            mediaItems = repo.scanMiscellaneousMedia()
            isLoading = false
        }
    }

    LaunchedEffect(Unit) { reloadMedia() }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                reloadMedia()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // System Camera app launchers saving directly into Record/Data/Miscellaneous/
    val systemPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { saved ->
        val file = pendingSystemFile
        pendingSystemFile = null
        if (!saved && file != null && file.length() == 0L) {
            file.delete()
        }
        reloadMedia()
    }

    val systemVideoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CaptureVideo()
    ) { saved ->
        val file = pendingSystemFile
        pendingSystemFile = null
        if (!saved && file != null && file.length() == 0L) {
            file.delete()
        }
        reloadMedia()
    }

    val cameraPermForSystemLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val action = pendingSystemLaunchAction
        pendingSystemLaunchAction = null
        if (granted) {
            action?.invoke()
        } else {
            scope.launch { snackbarHostState.showSnackbar("Camera permission is needed") }
        }
    }

    fun launchSystemCamera(isVideo: Boolean) {
        val trigger: () -> Unit = {
            scope.launch {
                try {
                    val targetFile = repo.createMiscTargetFile(isVideo = isVideo)
                    pendingSystemFile = targetFile
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        targetFile
                    )
                    if (isVideo) {
                        systemVideoLauncher.launch(uri)
                    } else {
                        systemPhotoLauncher.launch(uri)
                    }
                } catch (e: Exception) {
                    pendingSystemFile?.delete()
                    pendingSystemFile = null
                    snackbarHostState.showSnackbar("Could not open phone camera: ${e.message ?: "error"}")
                }
            }
        }

        val hasCam = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) ==
            PackageManager.PERMISSION_GRANTED
        if (hasCam) {
            trigger()
        } else {
            pendingSystemLaunchAction = trigger
            cameraPermForSystemLauncher.launch(Manifest.permission.CAMERA)
        }
    }

    val photoCount = mediaItems.count { !it.isVideo }
    val videoCount = mediaItems.count { it.isVideo }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("Miscellaneous", style = MaterialTheme.typography.titleLarge)
                        Text(
                            "Record/Data/Miscellaneous · $photoCount photos · $videoCount videos",
                            style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (isLoading) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            } else if (mediaItems.isEmpty()) {
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(32.dp),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "No school photos or videos yet",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Photos and videos captured here save directly to Internal Storage/Record/Data/Miscellaneous.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)
                ) {
                    items(mediaItems, key = { it.file.name }) { item ->
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    if (item.isVideo) {
                                        activeVideo = item.file
                                    } else {
                                        val photosOnly = mediaItems.filter { !it.isVideo }
                                        val idx = photosOnly.indexOfFirst { it.file.name == item.file.name }
                                        if (idx >= 0) photoViewerStartIndex = idx
                                    }
                                }
                        ) {
                            if (item.isVideo) {
                                MiscVideoThumb(file = item.file, modifier = Modifier.fillMaxSize())
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(36.dp)
                                        .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Play video",
                                        tint = Color.White,
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            } else {
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(item.file)
                                        .crossfade(true)
                                        .size(300)
                                        .build(),
                                    contentDescription = item.file.name,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            IconButton(
                                onClick = {
                                    scope.launch {
                                        repo.deleteMiscMedia(item.file.name)
                                        reloadMedia()
                                        snackbarHostState.showSnackbar("Deleted ${item.file.name}")
                                    }
                                },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(26.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            ) {
                                Icon(
                                    Icons.Rounded.Close,
                                    contentDescription = "Delete ${item.file.name}",
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Bottom capture controls
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onOpenBatchCamera,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_photo_camera),
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Quick Camera (Photo & Video)", style = MaterialTheme.typography.labelLarge)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = { launchSystemCamera(isVideo = false) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_photo_camera),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Phone Photo", style = MaterialTheme.typography.labelMedium)
                    }
                    OutlinedButton(
                        onClick = { launchSystemCamera(isVideo = true) },
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(10.dp)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_videocam),
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text("Phone Video", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }

    photoViewerStartIndex?.let { startIdx ->
        val photos = mediaItems.filter { !it.isVideo }.map { it.file.name }
        PhotoViewerDialog(
            studentName = "Miscellaneous",
            photos = photos,
            initialIndex = startIdx,
            folderOverride = FileRepository.MISCELLANEOUS_DIR,
            onDeletePhoto = { name ->
                scope.launch {
                    repo.deleteMiscMedia(name)
                    reloadMedia()
                    if (photos.size <= 1) photoViewerStartIndex = null
                }
            },
            onDismiss = { photoViewerStartIndex = null }
        )
    }

    activeVideo?.let { videoFile ->
        VideoPlayerDialog(
            file = videoFile,
            onDelete = {
                scope.launch {
                    repo.deleteMiscMedia(videoFile.name)
                    activeVideo = null
                    reloadMedia()
                }
            },
            onDismiss = { activeVideo = null }
        )
    }
}

@Composable
private fun MiscVideoThumb(file: File, modifier: Modifier = Modifier) {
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
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}

@Composable
private fun VideoPlayerDialog(
    file: File,
    onDelete: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            AndroidView(
                factory = { ctx ->
                    VideoView(ctx).apply {
                        setVideoPath(file.absolutePath)
                        val controller = MediaController(ctx)
                        controller.setAnchorView(this)
                        setMediaController(controller)
                        setOnPreparedListener { mp ->
                            mp.isLooping = false
                            start()
                        }
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.Center)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
                }
                Text(
                    file.name,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    modifier = Modifier
                        .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(12.dp))
                        .padding(horizontal = 12.dp, vertical = 6.dp)
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier.background(Color.Black.copy(alpha = 0.55f), CircleShape)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete video", tint = Color.White)
                }
            }
        }
    }
}
