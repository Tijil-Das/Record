package com.record.app.ui.screens.recording

import android.content.ActivityNotFoundException
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.R
import com.record.app.data.CompletionCriteria
import com.record.app.data.DetectedMediaItem
import com.record.app.data.FileRepository
import com.record.app.data.SettingsRepository
import com.record.app.data.StockBatchSession
import com.record.app.data.StockCameraBatchManager
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AddStudentResult
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.components.AppNoticeBanner
import com.record.app.ui.components.AppOutlinedButton
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.AppSecondaryButton
import com.record.app.ui.components.AppTextField
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.EmptyState
import com.record.app.ui.components.PhotoViewerDialog
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.components.StockBatchReviewSheet
import com.record.app.ui.components.StudentPickerBottomSheet
import com.record.app.ui.components.areAnimationsReduced
import com.record.app.ui.components.performIfEnabled
import com.record.app.ui.theme.AppIcons
import com.record.app.ui.theme.CameraColors
import com.record.app.ui.theme.Elevation
import com.record.app.ui.theme.Motion
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.semanticColors
import com.record.app.ui.theme.tabular
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// Screen goal: Collect mobile, email, photos, and optional notes for the active student step by step.
// Primary action: Thumb-zone "Next" / "Skip" / "Finish" button in the bottom bar.
// Reading order: 1st student name & step bar, 2nd current step input or photo grid, 3rd Back / Next bar.
@Composable
fun RecordingFlowScreen(
    studentName: String,
    studentIndex: Int,
    totalStudents: Int,
    appViewModel: AppViewModel,
    hapticsEnabled: Boolean = true,
    completionCriteria: CompletionCriteria = CompletionCriteria(),
    autoAdvanceEnabled: Boolean = true,
    autoAdvanceDelaySeconds: Int = 3,
    emailDomains: List<String> = SettingsRepository.DEFAULT_EMAIL_DOMAINS,
    lowStorageMb: Int = 200,
    defaultKeepGalleryOriginals: Boolean = false,
    onBack: () -> Unit,
    onJumpToStudent: (String) -> Unit,
    onGoToList: () -> Unit,
    onFinishNext: (nextStudentName: String) -> Unit
) {
    val repo = remember { FileRepository() }
    val viewModel: RecordingViewModel = viewModel(
        key = "rec_$studentName",
        factory = RecordingViewModel.Factory(repo)
    )
    val state by viewModel.state.collectAsState()
    val listState by appViewModel.listState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showSwitcherSheet by remember { mutableStateOf(false) }
    var viewerStartIndex by remember { mutableStateOf<Int?>(null) }
    var showFinishAnimation by remember { mutableStateOf(false) }
    var showAllDoneCelebration by remember { mutableStateOf(false) }
    var lowStorageDialog by remember { mutableStateOf(false) }
    var pendingAutoAdvanceNext by remember { mutableStateOf<String?>(null) }

    val batchManager = remember(context) { StockCameraBatchManager(context.applicationContext) }
    var activeBatchSession by remember { mutableStateOf<StockBatchSession?>(null) }
    var detectedBatchItems by remember { mutableStateOf<List<DetectedMediaItem>>(emptyList()) }
    var pendingProcessingCount by remember { mutableIntStateOf(0) }
    var isScanningBatch by remember { mutableStateOf(false) }
    var isImportingBatch by remember { mutableStateOf(false) }

    fun scanPendingBatchSession(session: StockBatchSession) {
        viewModel.setStep(RecordingStep.Photos)
        activeBatchSession = session
        isScanningBatch = true
        scope.launch {
            val result = batchManager.scanSessionWithSettlement(session)
            detectedBatchItems = result.items
            pendingProcessingCount = result.pendingCount
            isScanningBatch = false
        }
    }

    fun launchStockCameraBatch(reuseExistingSession: Boolean = false) {
        scope.launch {
            val existing = if (reuseExistingSession) batchManager.getActiveSession() else null
            val session = existing ?: batchManager.startSession(
                targetType = StockCameraBatchManager.TARGET_STUDENT,
                targetName = studentName,
                allowVideo = false
            )
            try {
                context.startActivity(batchManager.buildCameraIntent(isVideo = false))
            } catch (_: ActivityNotFoundException) {
                batchManager.clearSession()
                activeBatchSession = null
                snackbarHostState.showSnackbar("No system camera app found on this device")
            } catch (e: Exception) {
                batchManager.clearSession()
                activeBatchSession = null
                snackbarHostState.showSnackbar("Could not open phone camera: ${e.message ?: "error"}")
            }
        }
    }

    LaunchedEffect(studentName) {
        viewModel.loadStudent(studentName, completionCriteria)
        val pending = batchManager.getActiveSession()
        if (pending != null &&
            pending.targetType == StockCameraBatchManager.TARGET_STUDENT &&
            NameNormalizer.normalize(pending.targetName) == NameNormalizer.normalize(studentName)
        ) {
            scanPendingBatchSession(pending)
        }
    }

    // Refresh photos and autosave on lifecycle transitions
    DisposableEffect(lifecycleOwner, studentName) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.refreshPhotos()
                    val pending = batchManager.getActiveSession()
                    if (pending != null &&
                        pending.targetType == StockCameraBatchManager.TARGET_STUDENT &&
                        NameNormalizer.normalize(pending.targetName) == NameNormalizer.normalize(studentName)
                    ) {
                        scanPendingBatchSession(pending)
                    }
                }
                Lifecycle.Event.ON_PAUSE -> viewModel.saveCurrentData()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Autosave while typing (debounced)
    LaunchedEffect(state.mobile, state.email, state.notes) {
        delay(Motion.AutosaveDebounceMs)
        if (!state.isLoading) {
            viewModel.saveCurrentData()
        }
    }

    // Corrupt warning snackbar
    LaunchedEffect(state.corruptWarning) {
        state.corruptWarning?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
    }

    fun goNextStep() {
        keyboardController?.hide()
        viewModel.saveCurrentData()
        if (state.currentStep.ordinal < RecordingStep.entries.size - 1) {
            viewModel.setStep(RecordingStep.entries[state.currentStep.ordinal + 1])
        }
    }

    fun handleBackPress() {
        keyboardController?.hide()
        viewModel.saveCurrentData()
        appViewModel.refreshStudent(studentName)
        if (state.currentStep.ordinal > 0 && !showAllDoneCelebration) {
            viewModel.setStep(RecordingStep.entries[state.currentStep.ordinal - 1])
        } else {
            onBack()
        }
    }

    BackHandler {
        handleBackPress()
    }

    // Celebration screen when all students are done
    if (showAllDoneCelebration) {
        val total = listState.students.size
        Scaffold(containerColor = MaterialTheme.colorScheme.background) { padding ->
            ResponsiveContainer(
                maxWidth = Size.maxContentWidth,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(Space.xl),
                    verticalArrangement = Arrangement.Center,
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    AnimatedCheckMark(reduceMotion = areAnimationsReduced(context))
                    Spacer(Modifier.height(Space.xl))
                    Text(
                        text = "All $total recorded",
                        style = MaterialTheme.typography.displaySmall.tabular(),
                        color = MaterialTheme.colorScheme.onBackground,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.sm))
                    Text(
                        text = "Every student in your list is marked complete.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(Space.xxl))
                    AppPrimaryButton(
                        text = "Go to list",
                        onClick = onGoToList,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        return
    }

    Scaffold(
        topBar = {
            Column {
                AppTopBar(
                    title = "Student ${studentIndex + 1} of $totalStudents",
                    onBack = { handleBackPress() },
                    actions = {
                        IconButton(
                            onClick = { showSwitcherSheet = true },
                            modifier = Modifier.size(Size.touchTarget)
                        ) {
                            Icon(AppIcons.Search, contentDescription = "Switch student")
                        }
                        var showMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(
                                onClick = { showMenu = true },
                                modifier = Modifier.size(Size.touchTarget)
                            ) {
                                Icon(AppIcons.MoreVert, contentDescription = "More options")
                            }
                            DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                DropdownMenuItem(
                                    text = { Text("Skip student") },
                                    onClick = {
                                        showMenu = false
                                        val next = appViewModel.nextNotDone(studentName)
                                        if (next != null) {
                                            onFinishNext(next.name)
                                        } else {
                                            onBack()
                                        }
                                    }
                                )
                            }
                        }
                    }
                )
                ResponsiveContainer(maxWidth = Size.maxListWidth) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Space.lg)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(Radius.md))
                                .clickable { showSwitcherSheet = true }
                                .padding(bottom = Space.md, top = Space.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AvatarInitials(name = studentName, size = Size.avatarLarge)
                            Spacer(Modifier.width(Space.md))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = studentName,
                                        style = MaterialTheme.typography.titleLarge,
                                        color = MaterialTheme.colorScheme.onBackground,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    Spacer(Modifier.width(Space.xs))
                                    Icon(
                                        imageVector = AppIcons.ChevronDown,
                                        contentDescription = "Switch student",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(Size.iconSmall)
                                    )
                                }
                                Text(
                                    text = if (state.lastSavedDisplay.isNotEmpty()) {
                                        "Saved at ${state.lastSavedDisplay}"
                                    } else {
                                        "Autosaves as you edit"
                                    },
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        StepProgressBar(currentStep = state.currentStep)
                        Spacer(Modifier.height(Space.xs))
                    }
                }
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = Size.divider
                )
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (state.isLoading) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
            return@Scaffold
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Pending auto-advance banner with Stay here option
                pendingAutoAdvanceNext?.let { nextName ->
                    ResponsiveContainer(maxWidth = Size.maxListWidth) {
                        AppNoticeBanner(
                            message = "Saved $studentName. Next: $nextName",
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                            icon = null,
                            actionLabel = "Stay here",
                            onAction = { pendingAutoAdvanceNext = null },
                            modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm)
                        )
                    }
                }

                Box(modifier = Modifier.weight(1f)) {
                    val reduceMotion = areAnimationsReduced(context)
                    AnimatedContent(
                        targetState = state.currentStep,
                        transitionSpec = {
                            if (reduceMotion) {
                                EnterTransition.None togetherWith ExitTransition.None
                            } else if (targetState.ordinal > initialState.ordinal) {
                                slideInHorizontally { it / 2 } + fadeIn(tween(Motion.Fast)) togetherWith
                                    slideOutHorizontally { -it / 2 } + fadeOut(tween(Motion.Fast))
                            } else {
                                slideInHorizontally { -it / 2 } + fadeIn(tween(Motion.Fast)) togetherWith
                                    slideOutHorizontally { it / 2 } + fadeOut(tween(Motion.Fast))
                            }
                        },
                        label = "step"
                    ) { step ->
                        when (step) {
                            RecordingStep.Mobile -> MobileStep(
                                value = state.mobile,
                                duplicateOwner = appViewModel.duplicateMobileOwner(state.mobile, studentName),
                                onValueChange = { viewModel.setMobile(it) },
                                onNext = { goNextStep() }
                            )
                            RecordingStep.Email -> EmailStep(
                                value = state.email,
                                duplicateOwner = appViewModel.duplicateEmailOwner(state.email, studentName),
                                emailDomains = emailDomains,
                                onValueChange = { viewModel.setEmail(it) },
                                onNext = { goNextStep() }
                            )
                            RecordingStep.Photos -> PhotosStep(
                                studentName = studentName,
                                photos = state.photos,
                                onOpenStockBatchCamera = {
                                    scope.launch {
                                        val free = repo.getAvailableStorage()
                                        if (lowStorageMb > 0 && free < lowStorageMb.toLong() * 1024 * 1024) {
                                            lowStorageDialog = true
                                        } else {
                                            launchStockCameraBatch()
                                        }
                                    }
                                },
                                onPhotoClick = { idx -> viewerStartIndex = idx },
                                onDeletePhoto = { photo ->
                                    viewModel.deletePhotoWithBackup(photo, context.cacheDir) { backup ->
                                        scope.launch {
                                            val res = snackbarHostState.showSnackbar(
                                                "Photo deleted",
                                                actionLabel = if (backup != null) "Undo" else null,
                                                duration = SnackbarDuration.Short
                                            )
                                            if (res == SnackbarResult.ActionPerformed && backup != null) {
                                                viewModel.restorePhoto(photo, backup)
                                            } else {
                                                backup?.delete()
                                            }
                                        }
                                    }
                                },
                                onRefresh = { viewModel.refreshPhotos() }
                            )
                            RecordingStep.Notes -> NotesStep(
                                value = state.notes,
                                onValueChange = { viewModel.setNotes(it) }
                            )
                        }
                    }
                }

                // Bottom navigation bar
                HorizontalDivider(
                    color = MaterialTheme.colorScheme.outlineVariant,
                    thickness = Size.divider
                )
                ResponsiveContainer(maxWidth = Size.maxListWidth) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                            .padding(horizontal = Space.lg, vertical = Space.md),
                        horizontalArrangement = Arrangement.spacedBy(Space.md),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(
                            onClick = { handleBackPress() },
                            modifier = Modifier.heightIn(min = Size.touchTarget)
                        ) {
                            Text("Back")
                        }

                        val isLastStep = state.currentStep == RecordingStep.Notes
                        val isCurrentStepEmpty = when (state.currentStep) {
                            RecordingStep.Mobile -> state.mobile.isBlank()
                            RecordingStep.Email -> state.email.isBlank()
                            RecordingStep.Photos -> state.photos.isEmpty()
                            RecordingStep.Notes -> state.notes.isBlank()
                        }
                        val nextUp = remember(listState.students, studentName) {
                            appViewModel.nextNotDone(studentName)
                        }
                        val buttonLabel = when {
                            isLastStep && nextUp != null -> "Finish and continue with ${nextUp.name}"
                            isLastStep -> "Finish"
                            isCurrentStepEmpty -> "Skip"
                            else -> "Next"
                        }

                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterEnd
                        ) {
                            AppPrimaryButton(
                                text = buttonLabel,
                                minHeight = Size.buttonMinHeight,
                                onClick = {
                                    if (isLastStep) {
                                        keyboardController?.hide()
                                        scope.launch {
                                            withContext(Dispatchers.IO) {
                                                viewModel.finishAndSaveSync()
                                            }
                                            appViewModel.refreshStudent(studentName)
                                            haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.LongPress)

                                            val next = appViewModel.nextNotDone(studentName)
                                            val anyRemaining = listState.students.any {
                                                it.name != studentName && it.status != StudentStatus.Done
                                            }
                                            if (next != null && anyRemaining) {
                                                onFinishNext(next.name)
                                            } else {
                                                showAllDoneCelebration = true
                                            }
                                        }
                                    } else {
                                        goNextStep()
                                    }
                                }
                            )
                        }
                    }
                }
            }

            // Finish check-mark overlay
            AnimatedVisibility(
                visible = showFinishAnimation,
                enter = fadeIn(tween(Motion.Fast)),
                exit = fadeOut(tween(Motion.Fast)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.semanticColors.cardSurface,
                    shadowElevation = Elevation.level3
                ) {
                    Box(modifier = Modifier.padding(Space.xl)) {
                        AnimatedCheckMark(reduceMotion = areAnimationsReduced(context))
                    }
                }
            }
        }
    }

    if (showSwitcherSheet) {
        StudentPickerBottomSheet(
            students = listState.students,
            currentStudentName = studentName,
            onSelect = { target ->
                viewModel.saveCurrentData()
                appViewModel.refreshStudent(studentName)
                onJumpToStudent(target)
            },
            onQuickAddAndStart = { rawName ->
                val cleanName = NameNormalizer.normalizeForDisplay(rawName)
                viewModel.saveCurrentData()
                appViewModel.refreshStudent(studentName)
                if (appViewModel.addStudent(cleanName) is AddStudentResult.Success) {
                    onJumpToStudent(cleanName)
                }
            },
            onDismiss = { showSwitcherSheet = false }
        )
    }

    viewerStartIndex?.let { startIdx ->
        PhotoViewerDialog(
            studentName = studentName,
            photos = state.photos,
            initialIndex = startIdx,
            onDeletePhoto = { photo ->
                viewModel.deletePhotoWithBackup(photo, context.cacheDir) { backup ->
                    if (state.photos.size <= 1) viewerStartIndex = null
                    scope.launch {
                        val res = snackbarHostState.showSnackbar(
                            "Photo deleted",
                            actionLabel = if (backup != null) "Undo" else null,
                            duration = SnackbarDuration.Short
                        )
                        if (res == SnackbarResult.ActionPerformed && backup != null) {
                            viewModel.restorePhoto(photo, backup)
                        } else {
                            backup?.delete()
                        }
                    }
                }
            },
            onDismiss = { viewerStartIndex = null }
        )
    }

    activeBatchSession?.let { session ->
        StockBatchReviewSheet(
            session = session,
            targetLabel = studentName,
            items = detectedBatchItems,
            isScanning = isScanningBatch,
            isImporting = isImportingBatch,
            pendingProcessingCount = pendingProcessingCount,
            defaultKeepOriginals = defaultKeepGalleryOriginals,
            onRescan = { scanPendingBatchSession(session) },
            onReopenCamera = { launchStockCameraBatch(reuseExistingSession = true) },
            onConfirmImport = { selected, keepOriginals ->
                isImportingBatch = true
                scope.launch {
                    val result = batchManager.importSelectedMedia(
                        session = session,
                        selectedItems = selected,
                        keepOriginals = keepOriginals,
                        repo = repo
                    )
                    isImportingBatch = false
                    activeBatchSession = null
                    detectedBatchItems = emptyList()
                    viewModel.refreshPhotos()
                    appViewModel.refreshStudent(studentName)
                    val verb = if (keepOriginals) "Copied" else "Moved"
                    val msg = buildString {
                        append("$verb ${result.importedCount} photo${if (result.importedCount == 1) "" else "s"}")
                        if (result.failedCount > 0) append(" (${result.failedCount} failed)")
                    }
                    snackbarHostState.showSnackbar(msg)
                }
            },
            onDiscard = {
                batchManager.clearSession()
                activeBatchSession = null
                detectedBatchItems = emptyList()
            }
        )
    }

    if (lowStorageDialog) {
        AlertDialog(
            onDismissRequest = { lowStorageDialog = false },
            shape = RoundedCornerShape(Radius.xxl),
            title = { Text("Storage almost full") },
            text = { Text("Less than $lowStorageMb MB of free space remains. New photos may fail to save.") },
            confirmButton = {
                TextButton(onClick = {
                    lowStorageDialog = false
                    launchStockCameraBatch()
                }) { Text("Open camera anyway") }
            },
            dismissButton = {
                TextButton(onClick = { lowStorageDialog = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun AnimatedCheckMark(reduceMotion: Boolean) {
    val progress = remember { Animatable(if (reduceMotion) 1f else 0f) }
    val color = MaterialTheme.semanticColors.success

    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            progress.animateTo(1f, animationSpec = tween(Motion.Slow))
        }
    }

    Canvas(modifier = Modifier.size(Size.statusBadgeLarge)) {
        drawCircle(color = color.copy(alpha = 0.14f))
        val path = Path().apply {
            moveTo(size.width * 0.28f, size.height * 0.52f)
            lineTo(size.width * 0.44f, size.height * 0.68f)
            lineTo(size.width * 0.74f, size.height * 0.34f)
        }
        val dash = androidx.compose.ui.graphics.PathMeasure().apply { setPath(path, false) }
        val drawnPath = Path()
        dash.getSegment(0f, dash.length * progress.value, drawnPath, true)
        drawPath(
            path = drawnPath,
            color = color,
            style = Stroke(width = Space.xs.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun StepProgressBar(currentStep: RecordingStep) {
    val steps = RecordingStep.entries
    val labels = listOf("Mobile", "Email", "Photos", "Notes")

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.sm)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.sm)
        ) {
            steps.forEach { step ->
                val isActive = step.ordinal <= currentStep.ordinal
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(Space.xs)
                        .clip(RoundedCornerShape(Radius.xs))
                        .background(
                            if (isActive) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant
                        )
                )
            }
        }
        Spacer(Modifier.height(Space.xs))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(Space.sm)
        ) {
            labels.forEachIndexed { idx, label ->
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = if (idx <= currentStep.ordinal) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    softWrap = false,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun MobileStep(
    value: String,
    duplicateOwner: String?,
    onValueChange: (String) -> Unit,
    onNext: () -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current

    LaunchedEffect(Unit) {
        delay(120)
        focusRequester.requestFocus()
        keyboard?.show()
    }

    ResponsiveContainer(maxWidth = Size.maxContentWidth) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Space.xl)
        ) {
            Text(
                text = "Mobile number",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(Space.sm))
            Text(
                text = "Enter the student's mobile number.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Space.xl))

            val digitCount = value.filter { it.isDigit() }.length
            val lengthHint = if (value.isNotBlank() && (digitCount < 7 || digitCount > 15)) {
                "Typically 7–15 digits"
            } else null

            AppTextField(
                value = value,
                onValueChange = { raw ->
                    val filtered = raw.filter { it.isDigit() || it == '+' || it == ' ' }
                    onValueChange(filtered)
                },
                label = "Phone number",
                leadingIcon = AppIcons.Phone,
                clearContentDescription = "Clear mobile",
                warningText = duplicateOwner?.let { "Same number as $it" },
                helperText = lengthHint,
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Phone,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { onNext() }),
                modifier = Modifier
                    .fillMaxWidth()
                    .focusRequester(focusRequester)
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun EmailStep(
    value: String,
    duplicateOwner: String?,
    emailDomains: List<String>,
    onValueChange: (String) -> Unit,
    onNext: () -> Unit
) {
    ResponsiveContainer(maxWidth = Size.maxContentWidth) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Space.xl)
        ) {
            Text(
                text = "Email address",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(Space.sm))
            Text(
                text = "Enter the student's email address.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Space.xl))

            AppTextField(
                value = value,
                onValueChange = onValueChange,
                label = "Email",
                leadingIcon = AppIcons.Email,
                clearContentDescription = "Clear email",
                warningText = duplicateOwner?.let { "Same email as $it" },
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Email,
                    capitalization = KeyboardCapitalization.None,
                    autoCorrectEnabled = false,
                    imeAction = ImeAction.Next
                ),
                keyboardActions = KeyboardActions(onNext = { onNext() }),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(Modifier.height(Space.md))
            FlowRow(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(Space.sm),
                verticalArrangement = Arrangement.spacedBy(Space.sm)
            ) {
                emailDomains.forEach { domain ->
                    AssistChip(
                        onClick = {
                            val base = value.substringBefore("@")
                            onValueChange(base + domain)
                        },
                        label = {
                            Text(
                                text = domain,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1
                            )
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun PhotosStep(
    studentName: String,
    photos: List<String>,
    onOpenStockBatchCamera: () -> Unit,
    onPhotoClick: (Int) -> Unit,
    onDeletePhoto: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) { onRefresh() }

    ResponsiveContainer(maxWidth = Size.maxListWidth) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = Space.lg)
        ) {
            Spacer(Modifier.height(Space.lg))
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Photos",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(Space.sm))
                Text(
                    text = "${photos.size} photo${if (photos.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.bodyMedium.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(Space.lg))

            AppSecondaryButton(
                text = "Open camera",
                onClick = onOpenStockBatchCamera,
                leadingPainter = painterResource(R.drawable.ic_photo_camera),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = Size.primaryCtaMinHeight)
            )

            if (photos.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyState(
                        iconPainter = painterResource(R.drawable.ic_photo_camera),
                        title = "No photos yet",
                        description = "Open the camera to capture photos in one batch."
                    )
                }
            } else {
                Spacer(Modifier.height(Space.lg))
                LazyVerticalGrid(
                    columns = GridCells.Adaptive(minSize = Size.gridMinCell),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm),
                    verticalArrangement = Arrangement.spacedBy(Space.sm),
                    contentPadding = PaddingValues(bottom = Space.lg),
                    modifier = Modifier.weight(1f)
                ) {
                    itemsIndexed(photos, key = { _, p -> p }) { index, photoName ->
                        val photoFile = File(FileRepository.studentFolder(studentName), photoName)
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(Radius.sm))
                                .clickable { onPhotoClick(index) }
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(photoFile)
                                    .crossfade(true)
                                    .size(300)
                                    .build(),
                                contentDescription = "Photo ${index + 1} of ${photos.size}",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            IconButton(
                                onClick = { onDeletePhoto(photoName) },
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
                                        imageVector = AppIcons.Close,
                                        contentDescription = "Delete photo",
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
    }
}

@Composable
private fun NotesStep(
    value: String,
    onValueChange: (String) -> Unit
) {
    ResponsiveContainer(maxWidth = Size.maxContentWidth) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(Space.xl)
        ) {
            Text(
                text = "Notes",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(Space.xs))
            Text(
                text = "Optional",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(Space.xl))

            AppTextField(
                value = value,
                onValueChange = onValueChange,
                label = "Notes (optional)",
                singleLine = false,
                minLines = 5,
                maxLines = 10,
                clearContentDescription = "Clear notes",
                keyboardOptions = KeyboardOptions(
                    capitalization = KeyboardCapitalization.Sentences
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
