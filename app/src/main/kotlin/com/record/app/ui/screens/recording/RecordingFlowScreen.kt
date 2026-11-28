package com.record.app.ui.screens.recording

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.R
import com.record.app.data.FileRepository
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.PhotoViewerDialog
import com.record.app.ui.components.StudentPickerBottomSheet
import com.record.app.ui.components.areAnimationsReduced
import com.record.app.ui.components.performIfEnabled
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingFlowScreen(
    studentName: String,
    studentIndex: Int,
    totalStudents: Int,
    appViewModel: AppViewModel,
    hapticsEnabled: Boolean = true,
    onBack: () -> Unit,
    onJumpToStudent: (String) -> Unit,
    onGoToList: () -> Unit,
    onFinishNext: (nextStudentName: String) -> Unit,
    onOpenCamera: (studentName: String) -> Unit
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

    LaunchedEffect(studentName) {
        viewModel.loadStudent(studentName)
    }

    // Refresh photos and autosave on lifecycle transitions
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> viewModel.refreshPhotos()
                Lifecycle.Event.ON_PAUSE -> viewModel.saveCurrentData()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Autosave while typing (debounced)
    LaunchedEffect(state.mobile, state.email, state.notes) {
        delay(700)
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
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(32.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AnimatedCheckMark(reduceMotion = areAnimationsReduced(context))
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "All $total recorded",
                    style = MaterialTheme.typography.displaySmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "Every student in your list is marked complete.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(32.dp))
                Button(
                    onClick = onGoToList,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Go to list", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
        return
    }

    Scaffold(
        topBar = {
            Column {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                studentName,
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            val sub = buildString {
                                append("Student ${studentIndex + 1} of $totalStudents")
                                if (state.lastSavedDisplay.isNotEmpty()) {
                                    append(" · Saved ${state.lastSavedDisplay}")
                                }
                            }
                            Text(
                                sub,
                                style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        AvatarInitials(
                            name = studentName,
                            size = 36.dp,
                            modifier = Modifier.padding(start = 12.dp)
                        )
                    },
                    actions = {
                        IconButton(onClick = { showSwitcherSheet = true }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Switch student")
                        }
                        var showMenu by remember { mutableStateOf(false) }
                        IconButton(onClick = { showMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More options")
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
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )

                StepProgressBar(currentStep = state.currentStep)
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        if (state.isLoading) {
            Box(Modifier.fillMaxSize().padding(padding), contentAlignment = Alignment.Center) {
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
                    Surface(
                        color = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "Saved $studentName. Next: $nextName",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { pendingAutoAdvanceNext = null }) {
                                Text("Stay here")
                            }
                        }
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
                                slideInHorizontally { it / 2 } + fadeIn(tween(180)) togetherWith
                                    slideOutHorizontally { -it / 2 } + fadeOut(tween(180))
                            } else {
                                slideInHorizontally { -it / 2 } + fadeIn(tween(180)) togetherWith
                                    slideOutHorizontally { it / 2 } + fadeOut(tween(180))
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
                                onValueChange = { viewModel.setEmail(it) },
                                onNext = { goNextStep() }
                            )
                            RecordingStep.Photos -> PhotosStep(
                                studentName = studentName,
                                photos = state.photos,
                                onOpenCamera = {
                                    scope.launch {
                                        val free = repo.getAvailableStorage()
                                        if (free < 200L * 1024 * 1024) {
                                            lowStorageDialog = true
                                        } else {
                                            onOpenCamera(studentName)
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
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { handleBackPress() }) {
                        Text("Back")
                    }
                    Spacer(Modifier.weight(1f))

                    val isLastStep = state.currentStep == RecordingStep.Notes
                    val isCurrentStepEmpty = when (state.currentStep) {
                        RecordingStep.Mobile -> state.mobile.isBlank()
                        RecordingStep.Email -> state.email.isBlank()
                        RecordingStep.Photos -> state.photos.isEmpty()
                        RecordingStep.Notes -> state.notes.isBlank()
                    }
                    val buttonLabel = if (isLastStep) "Finish" else if (isCurrentStepEmpty) "Skip" else "Next"

                    Button(
                        onClick = {
                            if (isLastStep) {
                                keyboardController?.hide()
                                scope.launch {
                                    withContext(Dispatchers.IO) {
                                        viewModel.finishAndSaveSync()
                                    }
                                    appViewModel.refreshStudent(studentName)
                                    haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.LongPress)
                                    showFinishAnimation = true
                                    delay(550)
                                    showFinishAnimation = false

                                    val next = appViewModel.nextNotDone(studentName)
                                    val anyRemaining = listState.students.any {
                                        it.name != studentName && it.status != StudentStatus.Done
                                    }
                                    if (next != null && anyRemaining) {
                                        pendingAutoAdvanceNext = next.name
                                        delay(3000)
                                        if (pendingAutoAdvanceNext == next.name) {
                                            pendingAutoAdvanceNext = null
                                            onFinishNext(next.name)
                                        }
                                    } else {
                                        showAllDoneCelebration = true
                                    }
                                }
                            } else {
                                goNextStep()
                            }
                        },
                        modifier = Modifier.height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isLastStep) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                        )
                    ) {
                        Text(buttonLabel, style = MaterialTheme.typography.labelLarge)
                    }
                }
            }

            // Finish check-mark overlay
            AnimatedVisibility(
                visible = showFinishAnimation,
                enter = fadeIn(tween(150)),
                exit = fadeOut(tween(150)),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp
                ) {
                    Box(modifier = Modifier.padding(24.dp)) {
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

    if (lowStorageDialog) {
        AlertDialog(
            onDismissRequest = { lowStorageDialog = false },
            title = { Text("Storage almost full") },
            text = { Text("Less than 200 MB of free space remains. New photos may fail to save.") },
            confirmButton = {
                TextButton(onClick = {
                    lowStorageDialog = false
                    onOpenCamera(studentName)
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
    val color = MaterialTheme.colorScheme.tertiary

    LaunchedEffect(Unit) {
        if (!reduceMotion) {
            progress.animateTo(1f, animationSpec = tween(350))
        }
    }

    Canvas(modifier = Modifier.size(64.dp)) {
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
            style = Stroke(width = 5.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
        )
    }
}

@Composable
private fun StepProgressBar(currentStep: RecordingStep) {
    val steps = RecordingStep.entries
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        steps.forEach { step ->
            val isActive = step.ordinal <= currentStep.ordinal
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(
                        if (isActive) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant
                    )
            )
        }
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        val labels = listOf("Mobile", "Email", "Photos", "Notes")
        labels.forEachIndexed { idx, label ->
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = if (idx <= currentStep.ordinal) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text("Mobile number", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Enter the student's mobile number.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                val filtered = raw.filter { it.isDigit() || it == '+' || it == ' ' }
                onValueChange(filtered)
            },
            label = { Text("Phone number") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester),
            leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) },
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear mobile")
                    }
                }
            }
        )

        val digitCount = value.filter { it.isDigit() }.length
        if (value.isNotBlank() && (digitCount < 7 || digitCount > 15)) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Typically 7–15 digits",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (duplicateOwner != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Same number as $duplicateOwner",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD98E04)
            )
        }
    }
}

@Composable
private fun EmailStep(
    value: String,
    duplicateOwner: String?,
    onValueChange: (String) -> Unit,
    onNext: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text("Email address", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text(
            "Enter the student's email address.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text("Email") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                capitalization = KeyboardCapitalization.None,
                autoCorrectEnabled = false,
                imeAction = ImeAction.Next
            ),
            keyboardActions = KeyboardActions(onNext = { onNext() }),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) },
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear email")
                    }
                }
            }
        )

        if (duplicateOwner != null) {
            Spacer(Modifier.height(6.dp))
            Text(
                "Same email as $duplicateOwner",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFD98E04)
            )
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("@gmail.com", "@yahoo.com", "@outlook.com").forEach { domain ->
                AssistChip(
                    onClick = {
                        val base = value.substringBefore("@")
                        onValueChange(base + domain)
                    },
                    label = { Text(domain, style = MaterialTheme.typography.labelSmall) }
                )
            }
        }
    }
}

@Composable
private fun PhotosStep(
    studentName: String,
    photos: List<String>,
    onOpenCamera: () -> Unit,
    onPhotoClick: (Int) -> Unit,
    onDeletePhoto: (String) -> Unit,
    onRefresh: () -> Unit
) {
    val context = LocalContext.current

    LaunchedEffect(Unit) { onRefresh() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(16.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Photos", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.weight(1f))
            Text(
                "${photos.size} photo${if (photos.size == 1) "" else "s"}",
                style = MaterialTheme.typography.bodyMedium.copy(fontFeatureSettings = "tnum"),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = onOpenCamera,
            modifier = Modifier
                .fillMaxWidth()
                .height(56.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(painter = painterResource(R.drawable.ic_photo_camera), contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Open camera", style = MaterialTheme.typography.labelLarge)
        }

        if (photos.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                itemsIndexed(photos, key = { _, p -> p }) { index, photoName ->
                    val photoFile = File(FileRepository.studentFolder(studentName), photoName)
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .clip(RoundedCornerShape(8.dp))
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
                                .padding(4.dp)
                                .size(28.dp)
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Delete photo",
                                tint = Color.White,
                                modifier = Modifier.size(16.dp)
                            )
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
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text("Notes", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(4.dp))
        Text(
            "Optional",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text("Notes (optional)") },
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(180.dp),
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Sentences
            ),
            trailingIcon = {
                if (value.isNotEmpty()) {
                    IconButton(onClick = { onValueChange("") }) {
                        Icon(Icons.Rounded.Clear, contentDescription = "Clear notes")
                    }
                }
            }
        )
    }
}
