package com.record.app.ui.screens.home

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.record.app.R
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AddStudentResult
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AppCard
import com.record.app.ui.components.AppNoticeBanner
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.ErrorAlertDialog
import com.record.app.ui.components.ErrorState
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.components.StudentPickerBottomSheet
import com.record.app.ui.components.areAnimationsReduced
import com.record.app.ui.theme.AppIcons
import com.record.app.ui.theme.Motion
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.semanticColors
import com.record.app.ui.theme.tabular
import kotlinx.coroutines.launch

// Screen goal: Check overall recording progress and immediately start or resume the next student.
// Primary action: Single filled bottom CTA ("Start with <Name>", "Create your list", or "Review student list").
// Reading order: 1st typographic progress summary, 2nd Next-up student card, 3rd quiet workspace links & bottom CTA.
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

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.loadList()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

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
    val partialCount = state.students.count { it.status == StudentStatus.Partial }
    val nextStudent = viewModel.firstNotDone()
    val nextIndex = nextStudent?.let { ns -> state.students.indexOfFirst { it.name == ns.name } } ?: -1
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
                            imageVector = AppIcons.Settings,
                            contentDescription = "Settings",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            )
        },
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = Size.divider
                    )
                    ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = Space.lg, vertical = Space.md),
                            verticalArrangement = Arrangement.spacedBy(Space.xs)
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
                                    allDone -> AppIcons.CheckCircle
                                    nextStudent != null -> AppIcons.ArrowForward
                                    else -> null
                                },
                                modifier = Modifier.fillMaxWidth()
                            )

                            TextButton(
                                onClick = {
                                    if (!state.isInitialized) {
                                        viewModel.initializeFirstRunStorage()
                                    }
                                    showPickerSheet = true
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = Size.touchTarget)
                            ) {
                                Text(
                                    text = if (state.isInitialized && totalCount > 0) "Pick or add student"
                                    else "Quick add & start",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            val horizontalMargin = if (maxWidth >= Size.maxContentWidth) Space.xl else Space.lg

            ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(scrollState)
                        .padding(horizontal = horizontalMargin, vertical = Space.xl),
                    verticalArrangement = Arrangement.spacedBy(Space.xl)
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

                    // 1st read: Open typographic progress section directly on background (no card chrome)
                    if (!state.isInitialized) {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "Set up your list",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(Space.sm))
                            Text(
                                text = "Initialize local storage and add students to start collecting contacts and photos.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else if (state.isLoading) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = Space.xxl),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(Size.avatarSmall))
                        }
                    } else if (totalCount > 0) {
                        ProgressSummarySection(
                            done = doneCount,
                            partial = partialCount,
                            total = totalCount,
                            allDone = allDone,
                            reduceMotion = areAnimationsReduced(context)
                        )
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = "No student list yet",
                                style = MaterialTheme.typography.displaySmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(Modifier.height(Space.sm))
                            Text(
                                text = "Create your student list to start recording details step by step.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    // 2nd read: Single focal card for the Next-up student
                    if (state.isInitialized && nextStudent != null && !allDone) {
                        NextStudentCard(
                            student = nextStudent,
                            position = nextIndex + 1,
                            total = totalCount,
                            onClick = { onStartRecording(nextStudent.name) }
                        )
                    }

                    // 3rd read: Quiet flat navigation rows (no cards)
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Manage",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(Space.xs))
                        if (state.isInitialized && totalCount > 0) {
                            HomeActionRow(
                                title = "Students",
                                subtitle = "$totalCount in list",
                                iconRes = R.drawable.ic_list,
                                onClick = onStudentList
                            )
                            HomeActionRow(
                                title = "Edit list",
                                subtitle = "Add, rename, or reorder",
                                iconRes = R.drawable.ic_drag_handle,
                                onClick = onEditList
                            )
                        }
                        HomeActionRow(
                            title = "Miscellaneous media",
                            subtitle = "Shared school photos and videos",
                            iconRes = R.drawable.ic_photo_camera,
                            onClick = {
                                if (!state.isInitialized) {
                                    viewModel.initializeFirstRunStorage()
                                }
                                onMiscellaneous()
                            }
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
            onQuickAddAndStart = { rawName ->
                val cleanName = NameNormalizer.normalizeForDisplay(rawName)
                if (viewModel.addStudent(cleanName) is AddStudentResult.Success) {
                    onStartRecording(cleanName)
                }
            },
            onDismiss = { showPickerSheet = false }
        )
    }
}

@Composable
private fun ProgressSummarySection(
    done: Int,
    partial: Int,
    total: Int,
    allDone: Boolean,
    reduceMotion: Boolean
) {
    val progress = if (total == 0) 0f else done.toFloat() / total.toFloat()
    val animatedProgress by animateFloatAsState(
        targetValue = progress,
        animationSpec = tween(durationMillis = if (reduceMotion) 0 else Motion.Slow, easing = FastOutSlowInEasing),
        label = "homeProgress"
    )
    val percent = if (total == 0) 0 else ((done.toFloat() / total.toFloat()) * 100f).toInt()
    val semantic = MaterialTheme.semanticColors

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Progress",
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                text = "$percent%",
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = if (allDone) semantic.success else MaterialTheme.colorScheme.primary
            )
        }
        Spacer(Modifier.height(Space.xs))
        Row(verticalAlignment = Alignment.Bottom) {
            Text(
                text = "$done",
                style = MaterialTheme.typography.displaySmall.tabular(),
                color = MaterialTheme.colorScheme.onBackground,
                maxLines = 1
            )
            Spacer(Modifier.width(Space.sm))
            Text(
                text = "of $total recorded",
                style = MaterialTheme.typography.titleMedium.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = Space.xs)
            )
        }
        Spacer(Modifier.height(Space.md))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(Space.md)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(animatedProgress.coerceIn(0f, 1f))
                    .clip(CircleShape)
                    .background(if (allDone) semantic.success else MaterialTheme.colorScheme.primary)
            )
        }
        Spacer(Modifier.height(Space.sm))
        val statusText = when {
            allDone -> "Every student is complete"
            partial > 0 -> "${total - done} remaining · $partial in progress"
            else -> "${total - done} remaining"
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium.tabular(),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun NextStudentCard(
    student: StudentUiState,
    position: Int,
    total: Int,
    onClick: () -> Unit
) {
    val missingParts = remember(student) {
        buildList {
            if (student.mobile.isBlank()) add("mobile")
            if (student.email.isBlank()) add("email")
            if (student.photos.isEmpty()) add("photos")
        }
    }
    val subtitle = when {
        student.status == StudentStatus.Partial && missingParts.isNotEmpty() ->
            "In progress · Needs ${missingParts.joinToString(", ")}"
        else -> "Student $position of $total"
    }

    AppCard(onClick = onClick) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(Space.lg)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Next up",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "#$position",
                    style = MaterialTheme.typography.labelMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(Space.md))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                AvatarInitials(name = student.name, size = Size.avatarLarge)
                Spacer(Modifier.width(Space.md))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = student.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(Modifier.height(Space.xs))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall.tabular(),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(Modifier.width(Space.sm))
                Icon(
                    imageVector = AppIcons.ArrowForward,
                    contentDescription = "Start ${student.name}",
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(Size.icon)
                )
            }
        }
    }
}

@Composable
private fun HomeActionRow(
    title: String,
    subtitle: String,
    iconRes: Int,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(Radius.md))
            .clickable(onClick = onClick)
            .heightIn(min = Size.listRowMinHeight)
            .padding(vertical = Space.sm, horizontal = Space.xs),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            painter = painterResource(iconRes),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Size.icon)
        )
        Spacer(Modifier.width(Space.lg))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(Space.sm))
        Icon(
            imageVector = AppIcons.ArrowForward,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(Size.iconSmall)
        )
    }
}
