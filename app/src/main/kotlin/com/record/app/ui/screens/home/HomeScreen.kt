package com.record.app.ui.screens.home

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.record.app.R
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.ErrorAlertDialog
import com.record.app.ui.components.StudentPickerBottomSheet
import com.record.app.ui.components.areAnimationsReduced
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    viewModel: AppViewModel,
    onStartRecording: (String) -> Unit,
    onEditList: () -> Unit,
    onStudentList: () -> Unit,
    onMiscellaneous: () -> Unit,
    onSettings: () -> Unit,
    onCreateList: () -> Unit
) {
    val state by viewModel.listState.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showPickerSheet by remember { mutableStateOf(false) }
    var lastBackPressTime by remember { mutableLongStateOf(0L) }

    // Double-back to exit on Home
    BackHandler {
        val now = System.currentTimeMillis()
        if (now - lastBackPressTime < 2000L) {
            (context as? Activity)?.finish()
        } else {
            lastBackPressTime = now
            scope.launch {
                snackbarHostState.showSnackbar("Press back again to exit", duration = SnackbarDuration.Short)
            }
        }
    }

    // Re-read from disk whenever Home comes to foreground
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.loadList()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // One-time duplicate names removed snackbar
    LaunchedEffect(state.duplicatesRemovedCount) {
        val count = state.duplicatesRemovedCount
        if (count > 0) {
            snackbarHostState.showSnackbar(
                "$count duplicate ${if (count == 1) "name was" else "names were"} ignored"
            )
            viewModel.consumeDuplicatesNotice()
        }
    }

    if (state.error != null) {
        ErrorAlertDialog(
            message = state.error!!,
            details = state.errorDetails,
            onDismiss = { viewModel.clearError() }
        )
    }

    val totalCount = state.students.size
    val doneCount = state.students.count { it.status == StudentStatus.Done }
    val nextStudent = viewModel.firstNotDone()
    val allDone = totalCount > 0 && doneCount == totalCount

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Record",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Row {
                    IconButton(onClick = onStudentList) {
                        Icon(
                            painter = painterResource(R.drawable.ic_list),
                            contentDescription = "Student list",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(onClick = onSettings) {
                        Icon(
                            Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Corrupted list warning
            if (state.listCorrupted) {
                CorruptedListCard(
                    backupPath = state.corruptedBackupPath,
                    onStartFresh = { viewModel.startFresh() },
                    onTryAgain = { viewModel.loadList(forceReload = true) }
                )
            }

            // Orphan banner
            if (state.orphanFolders.isNotEmpty() && !state.orphansDismissed) {
                OrphanBanner(
                    count = state.orphanFolders.size,
                    onAdd = { viewModel.appendOrphans(state.orphanFolders) },
                    onDismiss = { viewModel.dismissOrphans() }
                )
            }

            Spacer(Modifier.weight(1f))

            // Main center section
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (!state.isInitialized) {
                    Text(
                        text = "Welcome to Record",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Set up storage and create your student list to begin.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                } else if (state.isLoading) {
                    CircularProgressIndicator(modifier = Modifier.size(36.dp))
                } else if (totalCount > 0) {
                    ProgressRing(
                        done = doneCount,
                        total = totalCount,
                        reduceMotion = areAnimationsReduced(context)
                    )
                    Spacer(Modifier.height(24.dp))
                    Text(
                        text = if (allDone) "All $totalCount recorded" else "$doneCount of $totalCount recorded",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = if (allDone) "Every student is complete" else "${totalCount - doneCount} remaining",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    Text(
                        text = "No list yet",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        text = "Create your student list to get started.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }

                // Next student card
                if (state.isInitialized && nextStudent != null && !allDone) {
                    Spacer(Modifier.height(24.dp))
                    NextStudentCard(student = nextStudent)
                }
            }

            Spacer(Modifier.weight(1f))

            // Bottom action buttons
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        when {
                            !state.isInitialized -> {
                                viewModel.initializeFirstRunStorage()
                                onCreateList()
                            }
                            totalCount == 0 -> onCreateList()
                            allDone -> onStudentList()
                            nextStudent != null -> onStartRecording(nextStudent.name)
                            else -> onStudentList()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary
                    )
                ) {
                    if (!state.isInitialized || totalCount == 0) {
                        Text("Create your list", style = MaterialTheme.typography.labelLarge)
                    } else if (allDone) {
                        Icon(Icons.Rounded.CheckCircle, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("All done. Review list", style = MaterialTheme.typography.labelLarge)
                    } else if (nextStudent != null) {
                        Text(
                            "Start with ${nextStudent.name}",
                            style = MaterialTheme.typography.labelLarge
                        )
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = null)
                    }
                }

                if (state.isInitialized && totalCount > 0) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { showPickerSheet = true },
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Pick another", style = MaterialTheme.typography.labelMedium)
                        }
                        OutlinedButton(
                            onClick = onEditList,
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Edit list", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }

                // Miscellaneous school photos & videos
                OutlinedButton(
                    onClick = {
                        if (!state.isInitialized) {
                            viewModel.initializeFirstRunStorage()
                        }
                        onMiscellaneous()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_photo_camera),
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text("Miscellaneous (School media)", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }

    if (showPickerSheet) {
        StudentPickerBottomSheet(
            students = state.students,
            onSelect = { name -> onStartRecording(name) },
            onDismiss = { showPickerSheet = false }
        )
    }
}

@Composable
private fun ProgressRing(done: Int, total: Int, reduceMotion: Boolean) {
    val progress = if (total == 0) 0f else done.toFloat() / total.toFloat()
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else 450, easing = FastOutSlowInEasing),
        label = "progress"
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val activeColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier.size(140.dp),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(140.dp)) {
            val stroke = Stroke(width = 10.dp.toPx(), cap = StrokeCap.Round)
            drawArc(
                color = trackColor,
                startAngle = -90f,
                sweepAngle = 360f,
                useCenter = false,
                style = stroke
            )
            drawArc(
                color = activeColor,
                startAngle = -90f,
                sweepAngle = 360f * animatedProgress,
                useCenter = false,
                style = stroke
            )
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = done.toString(),
                style = MaterialTheme.typography.displaySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = "of $total",
                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun NextStudentCard(student: StudentUiState) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        tonalElevation = 0.dp,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarInitials(name = student.name, size = 48.dp)
            Spacer(Modifier.width(12.dp))
            Column {
                Text(
                    text = "Next up",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = student.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
private fun OrphanBanner(count: Int, onAdd: () -> Unit, onDismiss: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Row(
            modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "$count recorded ${if (count == 1) "folder is" else "folders are"} not in your list. Add them?",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAdd) {
                Text("Add", style = MaterialTheme.typography.labelSmall)
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun CorruptedListCard(
    backupPath: String,
    onStartFresh: () -> Unit,
    onTryAgain: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = "Your list.json file could not be read.",
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.error
            )
            Spacer(Modifier.height(4.dp))
            Text(
                text = "A backup was saved to $backupPath.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = onTryAgain) { Text("Try again") }
                Button(onClick = onStartFresh) { Text("Start fresh") }
            }
        }
    }
}
