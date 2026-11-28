package com.record.app.ui.screens.settings

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import com.record.app.data.DataSizeInfo
import com.record.app.data.FileRepository
import com.record.app.ui.components.AppCard
import com.record.app.ui.components.AppOutlinedButton
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.AppTextField
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.ErrorState
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.semanticColors
import com.record.app.ui.theme.tabular
import kotlin.system.exitProcess
import kotlinx.coroutines.launch

// Screen goal: Review storage footprint and permanently wipe all user data and preferences cleanly.
// Primary action: Pinned bottom destructive "Delete all data forever" button (or "Close Record" after completion).
// Reading order: 1st warning & data summary, 2nd DELETE confirmation input, 3rd bottom destructive CTA.
@Composable
fun DeleteAllDataScreen(
    repo: FileRepository,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val scrollState = rememberScrollState()

    var dataSize by remember { mutableStateOf<DataSizeInfo?>(null) }
    var confirmText by remember { mutableStateOf("") }
    var showDialog by remember { mutableStateOf(false) }
    var isDeleting by remember { mutableStateOf(false) }
    var failedPaths by remember { mutableStateOf<List<String>>(emptyList()) }
    var deleteComplete by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        dataSize = repo.calculateDataSize()
    }

    fun closeAppCompletely() {
        (context as? Activity)?.finishAndRemoveTask()
        exitProcess(0)
    }

    BackHandler(enabled = !isDeleting) {
        if (deleteComplete) {
            closeAppCompletely()
        } else {
            onBack()
        }
    }

    fun performDelete() {
        isDeleting = true
        failedPaths = emptyList()
        scope.launch {
            val failures = repo.deleteAllData(context)
            isDeleting = false
            if (failures.isEmpty()) {
                deleteComplete = true
            } else {
                failedPaths = failures
            }
        }
    }

    Scaffold(
        topBar = {
            if (!deleteComplete) {
                AppTopBar(
                    title = "Delete all data",
                    onBack = { if (!isDeleting) onBack() },
                    isScrolled = scrollState.value > 0
                )
            }
        },
        bottomBar = {
            if (!deleteComplete) {
                Surface(color = MaterialTheme.colorScheme.background) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                    ) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = Size.divider
                        )
                        ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Space.lg, vertical = Space.md)
                            ) {
                                AppPrimaryButton(
                                    text = if (isDeleting) "Deleting..." else "Delete all data forever",
                                    onClick = { showDialog = true },
                                    enabled = confirmText == "DELETE" && !isDeleting,
                                    isLoading = isDeleting,
                                    containerColor = MaterialTheme.colorScheme.error,
                                    contentColor = MaterialTheme.colorScheme.onError,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        ResponsiveContainer(
            maxWidth = Size.maxContentWidth,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            if (deleteComplete) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(Space.xl),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(
                        imageVector = Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.semanticColors.success,
                        modifier = Modifier.size(Size.iconHero)
                    )
                    Spacer(Modifier.height(Space.lg))
                    Text(
                        text = "All data removed.",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        text = "You can now uninstall Record.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.xl))
                    Text(
                        text = "Special access (All files) can be removed in Settings > Apps > Record > Permissions.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.md))
                    AppOutlinedButton(
                        text = "Open app permissions",
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${context.packageName}")
                            }
                            context.startActivity(intent)
                        }
                    )
                    Spacer(Modifier.height(Space.xl))
                    AppPrimaryButton(
                        text = "Close Record",
                        onClick = { closeAppCompletely() },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            } else {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = Space.xl, vertical = Space.lg),
                    verticalArrangement = Arrangement.spacedBy(Space.lg)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(Size.avatarSmall)
                    )

                    Text(
                        text = "This will permanently delete:",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )

                    dataSize?.let { size ->
                        AppCard(containerColor = MaterialTheme.colorScheme.surfaceContainerLow) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(Space.lg),
                                verticalArrangement = Arrangement.spacedBy(Space.sm)
                            ) {
                                DataRow("Students recorded", "${size.studentCount}")
                                DataRow("Photos", "${size.photoCount}")
                                DataRow("Total size", String.format("%.1f MB", size.totalMb))
                                DataRow("Storage", FileRepository.ROOT_DIR.absolutePath)
                                DataRow("App files", "Caches, preferences, settings")
                            }
                        }
                    } ?: CircularProgressIndicator(modifier = Modifier.size(Size.icon))

                    Text(
                        text = "To confirm, type DELETE below:",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AppTextField(
                        value = confirmText,
                        onValueChange = { confirmText = it },
                        label = "Type DELETE to confirm",
                        isError = confirmText.isNotEmpty() && confirmText != "DELETE",
                        errorText = if (confirmText.isNotEmpty() && confirmText != "DELETE") {
                            "Type DELETE in uppercase to enable deletion"
                        } else null,
                        clearContentDescription = "Clear confirmation"
                    )

                    if (failedPaths.isNotEmpty()) {
                        ErrorState(
                            title = "Could not delete some paths",
                            description = failedPaths.joinToString("\n"),
                            retryLabel = "Retry",
                            onRetry = { performDelete() }
                        )
                    }
                }
            }
        }
    }

    if (showDialog) {
        AlertDialog(
            onDismissRequest = { showDialog = false },
            shape = RoundedCornerShape(Radius.xxl),
            title = { Text("Delete everything?") },
            text = { Text("This action cannot be undone. All student data, photos, and your list will be permanently deleted.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDialog = false
                        performDelete()
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete everything") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun DataRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Top
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(0.45f)
        )
        Spacer(Modifier.width(Space.md))
        Text(
            text = value,
            style = MaterialTheme.typography.bodySmall.tabular(),
            color = MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(0.55f)
        )
    }
}
