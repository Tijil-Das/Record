package com.record.app.ui.screens.recording

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.record.app.data.FileRepository
import com.record.app.ui.AppViewModel
import com.record.app.ui.components.AvatarInitials
import java.io.File
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecordingFlowScreen(
    studentName: String,
    studentIndex: Int,
    totalStudents: Int,
    appViewModel: AppViewModel,
    onBack: () -> Unit,
    onFinish: (nextStudentName: String?) -> Unit,
    onOpenCamera: (studentName: String) -> Unit
) {
    val repo = remember { FileRepository() }
    val viewModel = remember { RecordingViewModel(repo) }
    val state by viewModel.state.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    LaunchedEffect(studentName) {
        viewModel.loadStudent(studentName)
    }

    // Autosave while typing (debounced)
    LaunchedEffect(state.mobile, state.email, state.notes) {
        delay(800)
        if (!state.isLoading) viewModel.saveCurrentData()
    }

    // Corrupt warning snackbar
    LaunchedEffect(state.corruptWarning) {
        state.corruptWarning?.let {
            snackbarHostState.showSnackbar(it, duration = SnackbarDuration.Long)
        }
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
                            Text(
                                "Student ${studentIndex + 1} of $totalStudents",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    navigationIcon = {
                        AvatarInitials(name = studentName, size = 36.dp, modifier = Modifier.padding(start = 8.dp))
                    },
                    actions = {
                        // Student switcher
                        IconButton(onClick = { /* TODO: open search sheet */ }) {
                            Icon(Icons.Rounded.Search, contentDescription = "Find student")
                        }
                        // Overflow menu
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
                                    onFinish(next?.name)
                                }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background
                    )
                )

                // Step progress bar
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

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Step content
            Box(modifier = Modifier.weight(1f)) {
                AnimatedContent(
                    targetState = state.currentStep,
                    transitionSpec = {
                        if (targetState.ordinal > initialState.ordinal) {
                            slideInHorizontally { it } + fadeIn() togetherWith slideOutHorizontally { -it } + fadeOut()
                        } else {
                            slideInHorizontally { -it } + fadeIn() togetherWith slideOutHorizontally { it } + fadeOut()
                        }
                    },
                    label = "step"
                ) { step ->
                    when (step) {
                        RecordingStep.Mobile -> MobileStep(
                            value = state.mobile,
                            allMobiles = emptyMap(), // could pass for duplicate check
                            onValueChange = { viewModel.setMobile(it) }
                        )
                        RecordingStep.Email -> EmailStep(
                            value = state.email,
                            onValueChange = { viewModel.setEmail(it) }
                        )
                        RecordingStep.Photos -> PhotosStep(
                            studentName = studentName,
                            photos = state.photos,
                            onOpenCamera = { onOpenCamera(studentName) },
                            onDeletePhoto = { photo ->
                                viewModel.deletePhoto(photo) {}
                                scope.launch {
                                    snackbarHostState.showSnackbar("Photo deleted")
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
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = {
                        keyboardController?.hide()
                        viewModel.saveCurrentData()
                        if (state.currentStep.ordinal > 0) {
                            viewModel.setStep(RecordingStep.values()[state.currentStep.ordinal - 1])
                        } else {
                            onBack()
                        }
                    }
                ) {
                    Text(if (state.currentStep.ordinal == 0) "Back" else "Back")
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
                        keyboardController?.hide()
                        viewModel.saveCurrentData()
                        if (isLastStep) {
                            viewModel.finish()
                            val next = appViewModel.nextNotDone(studentName)
                            scope.launch {
                                val result = snackbarHostState.showSnackbar(
                                    "Saved $studentName.${if (next != null) " Next: ${next.name}" else ""}",
                                    actionLabel = "Stay",
                                    duration = SnackbarDuration.Short
                                )
                                if (result != SnackbarResult.ActionPerformed) {
                                    onFinish(next?.name)
                                }
                            }
                        } else {
                            viewModel.setStep(RecordingStep.values()[state.currentStep.ordinal + 1])
                        }
                    },
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isLastStep) Color(0xFF1F9D57) else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(buttonLabel, style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun StepProgressBar(currentStep: RecordingStep) {
    val steps = RecordingStep.values()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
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
            .padding(horizontal = 16.dp),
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
    allMobiles: Map<String, String>,
    onValueChange: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text("Mobile number", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text("Enter the student's mobile number.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = value,
            onValueChange = { raw ->
                // Allow digits, +, spaces only
                val filtered = raw.filter { it.isDigit() || it == '+' || it == ' ' }
                onValueChange(filtered)
            },
            label = { Text("Phone number") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Phone,
                imeAction = ImeAction.Done
            ),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Rounded.Phone, contentDescription = null) }
        )

        // Validation hint
        val digitCount = value.filter { it.isDigit() }.length
        if (value.isNotBlank() && (digitCount < 7 || digitCount > 15)) {
            Spacer(Modifier.height(4.dp))
            Text(
                "Typically 7–15 digits",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EmailStep(
    value: String,
    onValueChange: (String) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Text("Email address", style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(8.dp))
        Text("Enter the student's email address.", style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(24.dp))

        OutlinedTextField(
            value = value,
            onValueChange = onValueChange,
            label = { Text("Email") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done,
                autoCorrect = false
            ),
            singleLine = true,
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth(),
            leadingIcon = { Icon(Icons.Rounded.Email, contentDescription = null) }
        )

        Spacer(Modifier.height(12.dp))
        // Quick domain chips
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
            Text("${photos.size} photo${if (photos.size == 1) "" else "s"}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.height(16.dp))

        Button(
            onClick = onOpenCamera,
            modifier = Modifier.fillMaxWidth().height(56.dp),
            shape = RoundedCornerShape(12.dp)
        ) {
            Icon(Icons.Rounded.PhotoCamera, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text("Open camera", style = MaterialTheme.typography.labelLarge)
        }

        if (photos.isNotEmpty()) {
            Spacer(Modifier.height(16.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(photos) { photoName ->
                    val photoFile = File(FileRepository.studentFolder(studentName), photoName)
                    Box(modifier = Modifier.aspectRatio(1f)) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(photoFile)
                                .crossfade(true)
                                .size(300)
                                .build(),
                            contentDescription = photoName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(8.dp))
                        )
                        // Delete button
                        IconButton(
                            onClick = { onDeletePhoto(photoName) },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(28.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(
                                Icons.Rounded.Close,
                                contentDescription = "Delete",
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
        Text("Optional", style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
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
            )
        )
    }
}
