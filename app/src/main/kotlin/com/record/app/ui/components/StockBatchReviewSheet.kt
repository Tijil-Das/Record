package com.record.app.ui.components

import android.graphics.Bitmap
import android.media.MediaMetadataRetriever
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.data.DetectedMediaItem
import com.record.app.data.StockBatchSession
import com.record.app.ui.theme.CameraColors
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.tabular
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StockBatchReviewSheet(
    session: StockBatchSession,
    targetLabel: String,
    items: List<DetectedMediaItem>,
    isScanning: Boolean,
    isImporting: Boolean,
    pendingProcessingCount: Int,
    defaultKeepOriginals: Boolean = false,
    onRescan: () -> Unit,
    onReopenCamera: () -> Unit,
    onConfirmImport: (selected: List<DetectedMediaItem>, keepOriginals: Boolean) -> Unit,
    onDiscard: () -> Unit
) {
    val context = LocalContext.current
    var selectedKeys by remember(items) {
        mutableStateOf(items.map { it.uniqueKey }.toSet())
    }
    var keepOriginals by remember(session, defaultKeepOriginals) { mutableStateOf(defaultKeepOriginals) }

    val selectedItems = remember(items, selectedKeys) {
        items.filter { it.uniqueKey in selectedKeys }
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isImporting) onDiscard() },
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = Space.lg)
                .padding(bottom = Space.lg)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            isScanning && items.isEmpty() -> "Checking phone camera..."
                            items.isEmpty() -> "No new captures found"
                            else -> {
                                val pCount = items.count { !it.isVideo }
                                val vCount = items.count { it.isVideo }
                                buildList {
                                    if (pCount > 0) add("$pCount photo${if (pCount == 1) "" else "s"}")
                                    if (vCount > 0) add("$vCount video${if (vCount == 1) "" else "s"}")
                                }.joinToString(" · ") + " captured"
                            }
                        },
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (pendingProcessingCount > 0) {
                            "Waiting for phone camera processing ($pendingProcessingCount)..."
                        } else {
                            "Destination: $targetLabel"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                IconButton(
                    onClick = onRescan,
                    enabled = !isScanning && !isImporting,
                    modifier = Modifier.size(Size.touchTarget)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = "Rescan camera folder")
                }
            }

            Spacer(Modifier.height(Space.md))

            if (isScanning && items.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(modifier = Modifier.size(32.dp))
                        Spacer(Modifier.height(Space.md))
                        Text(
                            "Scanning DCIM & MediaStore...",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (items.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = Space.lg),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "No new photos or videos were detected since opening the phone camera. " +
                            "If your phone takes a moment to finish saving HDR/video, tap Rescan.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.lg))
                    AdaptiveButtonPair(
                        first = { itemModifier ->
                            AppOutlinedButton(
                                text = "Close",
                                onClick = onDiscard,
                                modifier = itemModifier
                            )
                        },
                        second = { itemModifier ->
                            AppPrimaryButton(
                                text = "Open camera",
                                onClick = onReopenCamera,
                                minHeight = Size.buttonMinHeight,
                                modifier = itemModifier
                            )
                        }
                    )
                }
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "${selectedItems.size} of ${items.size} selected",
                        style = MaterialTheme.typography.labelMedium.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    TextButton(onClick = {
                        selectedKeys = if (selectedKeys.size == items.size) {
                            emptySet()
                        } else {
                            items.map { it.uniqueKey }.toSet()
                        }
                    }) {
                        Text(if (selectedKeys.size == items.size) "Deselect all" else "Select all")
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = Size.gridMinCell),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 300.dp),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    verticalArrangement = Arrangement.spacedBy(Space.sm)
                ) {
                    items(items, key = { it.uniqueKey }) { item ->
                        val isSelected = item.uniqueKey in selectedKeys
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(Radius.sm))
                                .border(
                                    width = if (isSelected) Size.borderThick else Size.border,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outlineVariant,
                                    shape = RoundedCornerShape(Radius.sm)
                                )
                                .clickable(enabled = !isImporting) {
                                    selectedKeys = if (isSelected) {
                                        selectedKeys - item.uniqueKey
                                    } else {
                                        selectedKeys + item.uniqueKey
                                    }
                                }
                        ) {
                            if (item.isVideo) {
                                BatchVideoThumb(item = item, modifier = Modifier.fillMaxSize())
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.Center)
                                        .size(Size.avatarSmall)
                                        .background(CameraColors.Scrim, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "Video",
                                        tint = CameraColors.OnOverlay,
                                        modifier = Modifier.size(Size.icon)
                                    )
                                }
                            } else {
                                val dataModel: Any = item.filePath.takeIf { it.isNotEmpty() }?.let { File(it) }
                                    ?: item.uri
                                    ?: item.displayName
                                AsyncImage(
                                    model = ImageRequest.Builder(context)
                                        .data(dataModel)
                                        .crossfade(true)
                                        .size(260)
                                        .build(),
                                    contentDescription = item.displayName,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }

                            if (!isSelected) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color.Black.copy(alpha = 0.38f))
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(Space.xs)
                                    .size(Size.statusBadge)
                                    .clip(CircleShape)
                                    .background(
                                        if (isSelected) MaterialTheme.colorScheme.primary
                                        else CameraColors.Scrim
                                    )
                                    .border(1.5.dp, Color.White, CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                if (isSelected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = Color.White,
                                        modifier = Modifier.size(Size.iconTiny)
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(Space.md))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(Radius.md))
                        .clickable(enabled = !isImporting) { keepOriginals = !keepOriginals }
                        .padding(vertical = Space.xs),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Keep copies in phone Gallery",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (keepOriginals) "Originals stay in DCIM too"
                            else "Moves files cleanly out of DCIM",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = keepOriginals,
                        onCheckedChange = { keepOriginals = it },
                        enabled = !isImporting
                    )
                }

                Spacer(Modifier.height(Space.md))

                val verb = if (keepOriginals) "Copy" else "Move"
                AppPrimaryButton(
                    text = "$verb ${selectedItems.size} item${if (selectedItems.size == 1) "" else "s"}",
                    onClick = { onConfirmImport(selectedItems, keepOriginals) },
                    enabled = selectedItems.isNotEmpty() && !isImporting,
                    isLoading = isImporting,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(Space.sm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm)
                ) {
                    TextButton(
                        onClick = onDiscard,
                        enabled = !isImporting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Discard")
                    }
                    TextButton(
                        onClick = onReopenCamera,
                        enabled = !isImporting,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Open camera again")
                    }
                }
            }
        }
    }
}

@Composable
private fun BatchVideoThumb(item: DetectedMediaItem, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var bmp by remember(item.uniqueKey) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.uniqueKey) {
        bmp = withContext(Dispatchers.IO) {
            try {
                val retriever = MediaMetadataRetriever()
                if (item.filePath.isNotEmpty() && File(item.filePath).exists()) {
                    retriever.setDataSource(item.filePath)
                } else if (item.uri != null) {
                    retriever.setDataSource(context, item.uri)
                }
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
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            modifier = modifier
        )
    } else {
        Box(modifier = modifier.background(MaterialTheme.colorScheme.surfaceVariant))
    }
}
