package com.record.app.ui.screens.list

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.record.app.R
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.FolderNameSanitizer
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AddStudentResult
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.StatusIndicator
import com.record.app.ui.components.performIfEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentListScreen(
    viewModel: AppViewModel,
    hapticsEnabled: Boolean = true,
    onStudentClick: (String) -> Unit,
    onEditList: () -> Unit,
    onBack: () -> Unit
) {
    val state by viewModel.listState.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }

    var searchQuery by remember { mutableStateOf("") }
    var filterChip by remember { mutableStateOf(FilterChip.All) }
    var showAddDialog by remember { mutableStateOf(false) }

    // Re-read disk every time list screen opens or app comes to foreground
    LaunchedEffect(Unit) {
        viewModel.loadList(forceReload = true)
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

    val filteredStudents = remember(state.students, searchQuery, filterChip) {
        var list = state.students
        if (searchQuery.isNotEmpty()) {
            val q = searchQuery.trim().lowercase()
            list = list.filter { it.name.lowercase().contains(q) }
        }
        list = when (filterChip) {
            FilterChip.NotDone -> list.filter { it.status != StudentStatus.Done }
            FilterChip.Done -> list.filter { it.status == StudentStatus.Done }
            FilterChip.All -> list
        }
        list
    }

    val isSearchOrFilterActive = searchQuery.isNotEmpty() || filterChip != FilterChip.All

    var localStudents by remember(state.students) { mutableStateOf(state.students) }
    var orderBeforeDrag by remember { mutableStateOf<List<StudentUiState>?>(null) }
    val lazyListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
        localStudents = localStudents.toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
    }

    LaunchedEffect(state.students) {
        localStudents = state.students
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Students", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(onClick = onEditList) {
                        Text("Edit")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add student")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            // Corrupted list card
            if (state.listCorrupted) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.08f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Your list.json file is corrupted.",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.error
                        )
                        Text(
                            "Backed up to ${state.corruptedBackupPath}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(onClick = { viewModel.loadList(forceReload = true) }) {
                                Text("Try again")
                            }
                            Button(onClick = { viewModel.startFresh() }) {
                                Text("Start fresh")
                            }
                        }
                    }
                }
            }

            // Orphan banner
            if (state.orphanFolders.isNotEmpty() && !state.orphansDismissed) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${state.orphanFolders.size} recorded ${if (state.orphanFolders.size == 1) "folder is" else "folders are"} not in your list. Add them?",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.appendOrphans(state.orphanFolders) }) {
                            Text("Add", style = MaterialTheme.typography.labelSmall)
                        }
                        IconButton(onClick = { viewModel.dismissOrphans() }, modifier = Modifier.size(32.dp)) {
                            Icon(Icons.Rounded.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // Sticky search bar
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                placeholder = { Text("Search students") },
                leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                trailingIcon = {
                    if (searchQuery.isNotEmpty()) {
                        IconButton(onClick = { searchQuery = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear search")
                        }
                    }
                },
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                keyboardActions = KeyboardActions(onSearch = {
                    if (filteredStudents.size == 1) {
                        onStudentClick(filteredStudents.first().name)
                    }
                }),
                singleLine = true,
                shape = RoundedCornerShape(12.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                    focusedBorderColor = MaterialTheme.colorScheme.primary
                )
            )

            // Filter chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChipButton(
                    label = "All (${state.students.size})",
                    selected = filterChip == FilterChip.All,
                    onClick = { filterChip = FilterChip.All }
                )
                FilterChipButton(
                    label = "Not done (${state.students.count { it.status != StudentStatus.Done }})",
                    selected = filterChip == FilterChip.NotDone,
                    onClick = { filterChip = FilterChip.NotDone }
                )
                FilterChipButton(
                    label = "Done (${state.students.count { it.status == StudentStatus.Done }})",
                    selected = filterChip == FilterChip.Done,
                    onClick = { filterChip = FilterChip.Done }
                )
            }

            if (isSearchOrFilterActive && filteredStudents.isNotEmpty()) {
                Text(
                    text = "Clear search and filters to reorder",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                )
            }

            PullToRefreshBox(
                isRefreshing = state.isRefreshing,
                onRefresh = { viewModel.loadList(forceReload = true, isPullToRefresh = true) },
                modifier = Modifier.weight(1f)
            ) {
                if (state.isLoading && state.students.isEmpty()) {
                    // Skeleton placeholder rows
                    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
                        repeat(8) {
                            Row(
                                modifier = Modifier.fillMaxWidth().height(64.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(44.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                                Spacer(Modifier.width(12.dp))
                                Box(
                                    modifier = Modifier
                                        .height(16.dp)
                                        .fillMaxWidth(0.55f)
                                        .clip(RoundedCornerShape(4.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant)
                                )
                            }
                        }
                    }
                } else if (isSearchOrFilterActive && filteredStudents.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            if (searchQuery.isNotEmpty()) "No match for \"${searchQuery.trim()}\""
                            else "No students in this filter",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (searchQuery.isNotBlank()) {
                            val candidate = NameNormalizer.normalizeForDisplay(searchQuery)
                            val exists = DuplicateChecker.isDuplicate(candidate, state.students.map { it.name }) ||
                                DuplicateChecker.wouldCollideFolder(candidate, state.students.map { it.name })
                            if (!exists && candidate.length <= 80) {
                                Spacer(Modifier.height(12.dp))
                                OutlinedButton(onClick = {
                                    viewModel.addStudent(candidate)
                                    searchQuery = ""
                                }) {
                                    Text("Add \"$candidate\" to the list")
                                }
                            }
                        }
                    }
                } else if (!isSearchOrFilterActive) {
                    LazyColumn(
                        state = lazyListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        itemsIndexed(localStudents, key = { _, s -> s.name }) { index, student ->
                            ReorderableItem(reorderState, key = student.name) { isDragging ->
                                StudentRow(
                                    student = student,
                                    searchQuery = "",
                                    isDraggable = true,
                                    isDragging = isDragging,
                                    onDragHandle = Modifier.draggableHandle(
                                        onDragStarted = {
                                            orderBeforeDrag = localStudents
                                            haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.LongPress)
                                        },
                                        onDragStopped = {
                                            haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.TextHandleMove)
                                            val prev = orderBeforeDrag
                                            orderBeforeDrag = null
                                            if (prev != null && prev != localStudents) {
                                                viewModel.reorderStudents(localStudents)
                                                scope.launch {
                                                    val res = snackbarHostState.showSnackbar(
                                                        "List reordered",
                                                        actionLabel = "Undo",
                                                        duration = SnackbarDuration.Short
                                                    )
                                                    if (res == SnackbarResult.ActionPerformed) {
                                                        localStudents = prev
                                                        viewModel.reorderStudents(prev)
                                                    }
                                                }
                                            }
                                        }
                                    ),
                                    onClick = { onStudentClick(student.name) }
                                )
                                if (index < localStudents.size - 1) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(start = 72.dp),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        thickness = 0.5.dp
                                    )
                                }
                            }
                        }
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 88.dp)
                    ) {
                        itemsIndexed(filteredStudents, key = { _, s -> s.name }) { index, student ->
                            StudentRow(
                                student = student,
                                searchQuery = searchQuery,
                                isDraggable = false,
                                isDragging = false,
                                onDragHandle = Modifier,
                                onClick = { onStudentClick(student.name) }
                            )
                            if (index < filteredStudents.size - 1) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = 72.dp),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                    thickness = 0.5.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        QuickAddStudentDialog(
            existingNames = state.students.map { it.name },
            onAdd = { name ->
                val res = viewModel.addStudent(name)
                if (res is AddStudentResult.Success) {
                    showAddDialog = false
                }
            },
            onGoTo = { existingName ->
                showAddDialog = false
                searchQuery = existingName
            },
            onDismiss = { showAddDialog = false }
        )
    }
}

enum class FilterChip { All, NotDone, Done }

@Composable
private fun FilterChipButton(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum")) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
            selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
        )
    )
}

@Composable
private fun StudentRow(
    student: StudentUiState,
    searchQuery: String,
    isDraggable: Boolean,
    isDragging: Boolean,
    onDragHandle: Modifier,
    onClick: () -> Unit
) {
    val surfaceColor = if (isDragging)
        MaterialTheme.colorScheme.surfaceVariant
    else
        Color.Transparent

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(surfaceColor)
            .clickable { onClick() }
            .padding(horizontal = 16.dp)
            .heightIn(min = 64.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarInitials(name = student.name, size = 44.dp)
        Spacer(Modifier.width(12.dp))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = 12.dp)
        ) {
            val displayName = if (searchQuery.isNotEmpty()) {
                highlightText(student.name, searchQuery)
            } else {
                AnnotatedString(student.name)
            }
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            val summary = buildSummary(student)
            if (summary.isNotEmpty()) {
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        StatusIndicator(status = student.status)
        if (isDraggable) {
            Spacer(Modifier.width(12.dp))
            Icon(
                painter = painterResource(R.drawable.ic_drag_handle),
                contentDescription = "Reorder ${student.name}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = onDragHandle.size(24.dp)
            )
        }
    }
}

@Composable
private fun QuickAddStudentDialog(
    existingNames: List<String>,
    onAdd: (String) -> Unit,
    onGoTo: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var duplicateMatch by remember { mutableStateOf<String?>(null) }
    var similar by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(name) {
        delay(150)
        val trimmed = NameNormalizer.normalizeForDisplay(name)
        if (trimmed.isBlank()) {
            error = null
            duplicateMatch = null
            similar = null
            return@LaunchedEffect
        }
        val exact = DuplicateChecker.findExact(trimmed, existingNames)
        if (exact != null) {
            error = "$exact is already in your list"
            duplicateMatch = exact
            similar = null
        } else if (DuplicateChecker.wouldCollideFolder(trimmed, existingNames)) {
            val collider = existingNames.first {
                FolderNameSanitizer.normalizeForComparison(it) ==
                    FolderNameSanitizer.normalizeForComparison(trimmed)
            }
            error = "$collider uses the same folder name"
            duplicateMatch = collider
            similar = null
        } else {
            error = null
            duplicateMatch = null
            similar = DuplicateChecker.findSimilar(trimmed, existingNames)
                .firstOrNull()?.let { "Similar to: $it. Is this a different person?" }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add student") },
        text = {
            Column {
                OutlinedTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = { Text("Student name") },
                    isError = error != null,
                    supportingText = {
                        when {
                            error != null -> Text(error!!, color = MaterialTheme.colorScheme.error)
                            similar != null -> Text(similar!!, color = MaterialTheme.colorScheme.tertiary)
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        if (error == null && name.isNotBlank()) onAdd(name)
                    })
                )
                duplicateMatch?.let { match ->
                    TextButton(onClick = { onGoTo(match) }) {
                        Text("Go to $match")
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onAdd(name) },
                enabled = error == null && name.isNotBlank()
            ) { Text("Add") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

private fun buildSummary(student: StudentUiState): String {
    val parts = mutableListOf<String>()
    if (student.mobile.isNotBlank()) parts.add("Mobile")
    if (student.email.isNotBlank()) parts.add("Email")
    if (student.photos.isNotEmpty()) parts.add("${student.photos.size} photo${if (student.photos.size == 1) "" else "s"}")
    return parts.joinToString(" · ")
}

private fun highlightText(text: String, query: String): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val lowerText = text.lowercase()
    val lowerQuery = query.lowercase().trim()
    val start = lowerText.indexOf(lowerQuery)
    return if (start < 0) AnnotatedString(text)
    else buildAnnotatedString {
        append(text)
        addStyle(
            SpanStyle(
                background = Color(0xFF0E6B63).copy(alpha = 0.18f),
                fontWeight = FontWeight.SemiBold
            ),
            start, start + lowerQuery.length
        )
    }
}
