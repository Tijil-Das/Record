package com.record.app.ui.screens.home

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.record.app.R
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AdaptiveButtonPair
import com.record.app.ui.components.AppCard
import com.record.app.ui.components.AppNoticeBanner
import com.record.app.ui.components.AppOutlinedButton
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.ErrorAlertDialog
import com.record.app.ui.components.ErrorState
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.components.StudentPickerBottomSheet
import com.record.app.ui.components.areAnimationsReduced
import com.record.app.ui.theme.Motion
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.tabular
import kotlinx.coroutines.launch

// Screen goal: Check overall recording progress and immediately start or resume the next student.
// Primary action: Single filled bottom CTA ("Start with <Name>", "Create your list", or "Review student list").
// Reading order: 1st progress ring & recorded count, 2nd next-up student card, 3rd bottom actions.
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
    val scrollState = rememberScrollState()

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
        topBar = {
            AppTopBar(
                title = "Record",
                isScrolled = scrollState.value > 0,
                actions = {
                    IconButton(
                        onClick = onStudentList,
                        modifier = Modifier.size(Size.touchTarget)
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_list),
                            contentDescription = "Student list",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    IconButton(
                        onClick = onSettings,
                        modifier = Modifier.size(Size.touchTarget)
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val minBodyHeight = maxHeight
            val horizontalMargin = if (maxWidth >= Size.maxContentWidth) Space.xl else Space.lg

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(scrollState)
                    .heightIn(min = minBodyHeight)
                    .padding(horizontal = horizontalMargin),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Space.sm),
                        verticalArrangement = Arrangement.spacedBy(Space.sm)
                    ) {
                        if (state.listCorrupted) {
                            ErrorState(
                                title = "List file could not be read",
                                description = "A backup was saved to ${state.corruptedBackupPath}.",
                                retryLabel = "Try again",
                                onRetry = { viewModel.loadList(forceReload = true) },
                                secondaryLabel = "Start fresh",
                                onSecondary = { viewModel.startFresh() }
                            )
                        }

                        if (state.orphanFolders.isNotEmpty() && !state.orphansDismissed) {
                            val orphanCount = state.orphanFolders.size
                            AppNoticeBanner(
                                message = "$orphanCount recorded ${if (orphanCount == 1) "folder is" else "folders are"} not in your list. Add them?",
                                actionLabel = "Add",
                                onAction = { viewModel.appendOrphans(state.orphanFolders) },
                                onDismiss = { viewModel.dismissOrphans() }
                            )
                        }
                    }
                }

                ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = Space.xl),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        if (!state.isInitialized) {
                            Text(
                                text = "Set up your list",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(Space.sm))
                            Text(
                                text = "Initialize local storage and add students to start collecting contacts and photos.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        } else if (state.isLoading) {
                            CircularProgressIndicator(modifier = Modifier.size(Size.avatarSmall))
                        } else if (totalCount > 0) {
                            ProgressRing(
                                done = doneCount,
                                total = totalCount,
                                reduceMotion = areAnimationsReduced(context)
                            )
                            Spacer(Modifier.height(Space.xl))
                            Text(
                                text = if (allDone) "All $totalCount recorded" else "$doneCount of $totalCount recorded",
                                style = MaterialTheme.typography.headlineMedium.tabular(),
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(Space.xs))
                            Text(
                                text = if (allDone) "Every student is complete" else "${totalCount - doneCount} remaining",
                                style = MaterialTheme.typography.bodyMedium.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        } else {
                            Text(
                                text = "No student list yet",
                                style = MaterialTheme.typography.headlineMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                                textAlign = TextAlign.Center
                            )
                            Spacer(Modifier.height(Space.sm))
                            Text(
                                text = "Create your student list to begin recording details.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center
                            )
                        }

                        if (state.isInitialized && nextStudent != null && !allDone) {
                            Spacer(Modifier.height(Space.xl))
                            NextStudentCard(
                                student = nextStudent,
                                onClick = { onStartRecording(nextStudent.name) }
                            )
                        }
                    }
                }

                ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = Space.xl),
                        verticalArrangement = Arrangement.spacedBy(Space.md)
                    ) {
                        val primaryText = when {
                            !state.isInitialized || totalCount == 0 -> "Create your list"
                            allDone -> "Review student list"
                            nextStudent != null -> "Start with ${nextStudent.name}"
                            else -> "Open student list"
                        }
                        AppPrimaryButton(
                            text = primaryText,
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
                            trailingIcon = when {
                                !state.isInitialized || totalCount == 0 -> null
                                allDone -> Icons.Rounded.CheckCircle
                                nextStudent != null -> Icons.AutoMirrored.Rounded.ArrowForward
                                else -> null
                            },
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (state.isInitialized && totalCount > 0) {
                            AdaptiveButtonPair(
                                first = { itemModifier ->
                                    AppOutlinedButton(
                                        text = "Pick student",
                                        onClick = { showPickerSheet = true },
                                        modifier = itemModifier
                                    )
                                },
                                second = { itemModifier ->
                                    AppOutlinedButton(
                                        text = "Edit list",
                                        onClick = onEditList,
                                        modifier = itemModifier
                                    )
                                }
                            )
                        }

                        AppOutlinedButton(
                            text = "Miscellaneous media",
                            onClick = {
                                if (!state.isInitialized) {
                                    viewModel.initializeFirstRunStorage()
                                }
                                onMiscellaneous()
                            },
                            leadingPainter = painterResource(R.drawable.ic_photo_camera),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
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
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else Motion.Slow, easing = FastOutSlowInEasing),
        label = "progress"
    )
    val trackColor = MaterialTheme.colorScheme.outlineVariant
    val activeColor = MaterialTheme.colorScheme.primary

    Box(
        modifier = Modifier
            .size(Size.progressRing)
            .semantics(mergeDescendants = true) { },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val stroke = Stroke(width = Size.progressStroke.toPx(), cap = StrokeCap.Round)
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
        Column(
            modifier = Modifier.padding(horizontal = Space.xl),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = done.toString(),
                style = MaterialTheme.typography.headlineMedium.tabular().copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "of $total",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                softWrap = false,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NextStudentCard(
    student: StudentUiState,
    onClick: () -> Unit
) {
    AppCard(onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Space.lg),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AvatarInitials(name = student.name, size = Size.avatarLarge)
            Spacer(Modifier.width(Space.md))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Next up",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Spacer(Modifier.height(Space.xs))
                Text(
                    text = student.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Spacer(Modifier.width(Space.sm))
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.ArrowForward,
                contentDescription = "Start ${student.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
}
