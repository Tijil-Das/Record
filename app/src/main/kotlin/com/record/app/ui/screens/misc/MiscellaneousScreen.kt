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
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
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
import com.record.app.ui.components.AdaptiveButtonPair
import com.record.app.ui.components.AppOutlinedButton
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.EmptyState
import com.record.app.ui.components.PhotoViewerDialog
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.theme.CameraColors
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Screen goal: Capture and review miscellaneous school photos and videos in one shared folder.
// Primary action: "Quick camera" button in the bottom thumb zone (with Phone photo/video fallbacks).
// Reading order: 1st media count & folder path, 2nd captured photo/video grid, 3rd capture buttons.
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
    val gridState = rememberLazyGridState()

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
            AppTopBar(
                title = "Miscellaneous",
                subtitle = "$photoCount photo${if (photoCount == 1) "" else "s"} · $videoCount video${if (videoCount == 1) "" else "s"}",
                onBack = onBack,
                isScrolled = gridState.canScrollBackward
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
            ResponsiveContainer(
                maxWidth = Size.maxListWidth,
                modifier = Modifier.weight(1f)
            ) {
                if (isLoading) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                } else if (mediaItems.isEmpty()) {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        EmptyState(
                            iconPainter = painterResource(R.drawable.ic_photo_camera),
                            title = "No school media yet",
                            description = "Photos and videos save directly to Record/Data/Miscellaneous."
                        )
                    }
                } else {
                    LazyVerticalGrid(
                        state = gridState,
                        columns = GridCells.Adaptive(minSize = Size.gridMinCell),
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = Space.lg),
                        horizontalArrangement = Arrangement.spacedBy(Space.sm),
                        verticalArrangement = Arrangement.spacedBy(Space.sm),
                        contentPadding = PaddingValues(vertical = Space.md)
                    ) {
                        items(mediaItems, key = { it.file.name }) { item ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(Radius.sm))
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
                                            .size(Size.avatarSmall)
                                            .background(CameraColors.Scrim, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.PlayArrow,
                                            contentDescription = "Play video",
                                            tint = CameraColors.OnOverlay,
                                            modifier = Modifier.size(Size.icon)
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
                                        .size(Size.touchTarget)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(Size.statusBadge)
                                            .background(CameraColors.Scrim, CircleShape),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Close,
                                            contentDescription = "Delete ${item.file.name}",
                                            tint = CameraColors.OnOverlay,
                                            modifier = Modifier.size(Size.iconTiny)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Bottom capture controls
            HorizontalDivider(
                color = MaterialTheme.colorScheme.outlineVariant,
                thickness = Size.divider
            )
            ResponsiveContainer(maxWidth = Size.maxListWidth) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(horizontal = Space.lg, vertical = Space.md),
                    verticalArrangement = Arrangement.spacedBy(Space.sm)
                ) {
                    AppPrimaryButton(
                        text = "Quick camera (photo & video)",
                        onClick = onOpenBatchCamera,
                        leadingIcon = painterResource(R.drawable.ic_photo_camera),
                        modifier = Modifier.fillMaxWidth()
                    )

                    AdaptiveButtonPair(
                        first = { itemModifier ->
                            AppOutlinedButton(
                                text = "Phone photo",
                                onClick = { launchSystemCamera(isVideo = false) },
                                leadingPainter = painterResource(R.drawable.ic_photo_camera),
                                modifier = itemModifier
                            )
                        },
                        second = { itemModifier ->
                            AppOutlinedButton(
                                text = "Phone video",
                                onClick = { launchSystemCamera(isVideo = true) },
                                leadingPainter = painterResource(R.drawable.ic_videocam),
                                modifier = itemModifier
                            )
                        }
                    )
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
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceContainerLow))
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
                .background(CameraColors.Backdrop)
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
                    .padding(horizontal = Space.lg, vertical = Space.md),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(Size.touchTarget)
                        .background(CameraColors.Scrim, CircleShape)
                ) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close", tint = CameraColors.OnOverlay)
                }

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = Space.sm),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = file.name,
                        color = CameraColors.OnOverlay,
                        style = MaterialTheme.typography.titleSmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .background(CameraColors.Scrim, RoundedCornerShape(Radius.md))
                            .padding(horizontal = Space.md, vertical = Space.xs)
                    )
                }

                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(Size.touchTarget)
                        .background(CameraColors.Scrim, CircleShape)
                ) {
                    Icon(Icons.Rounded.Delete, contentDescription = "Delete video", tint = CameraColors.OnOverlay)
                }
            }
        }
    }
}
