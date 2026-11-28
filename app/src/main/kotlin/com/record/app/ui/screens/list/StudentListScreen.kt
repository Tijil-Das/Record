package com.record.app.ui.screens.list

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import androidx.compose.ui.text.style.TextOverflow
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
import com.record.app.ui.components.AppNoticeBanner
import com.record.app.ui.components.AppTextField
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.EmptyState
import com.record.app.ui.components.ErrorState
import com.record.app.ui.components.LoadingSkeleton
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.components.StatusIndicator
import com.record.app.ui.components.performIfEnabled
import com.record.app.ui.theme.Motion
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.tabular
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

// Screen goal: Browse, search, filter, and reorder students, or tap one to record their details.
// Primary action: Floating "Add student" FAB (or tapping a student row to enter recording flow).
// Reading order: 1st search bar & status filter chips, 2nd student list rows & completion indicators, 3rd FAB.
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
    val filteredListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
        localStudents = localStudents.toMutableList().apply {
            add(to.index, removeAt(from.index))
        }
    }

    LaunchedEffect(state.students) {
        localStudents = state.students
    }

    val isScrolled = if (!isSearchOrFilterActive) lazyListState.canScrollBackward else filteredListState.canScrollBackward

    Scaffold(
        topBar = {
            AppTopBar(
                title = "Students",
                onBack = onBack,
                isScrolled = isScrolled,
                actions = {
                    TextButton(
                        onClick = onEditList,
                        modifier = Modifier.heightIn(min = Size.touchTarget)
                    ) {
                        Text("Edit")
                    }
                }
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(Radius.lg)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "Add student")
            }
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        ResponsiveContainer(
            maxWidth = Size.maxListWidth,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (state.listCorrupted) {
                    ErrorState(
                        title = "List file could not be read",
                        description = "Backed up to ${state.corruptedBackupPath}",
                        retryLabel = "Try again",
                        onRetry = { viewModel.loadList(forceReload = true) },
                        secondaryLabel = "Start fresh",
                        onSecondary = { viewModel.startFresh() },
                        modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.sm)
                    )
                }

                if (state.orphanFolders.isNotEmpty() && !state.orphansDismissed) {
                    val orphanCount = state.orphanFolders.size
                    AppNoticeBanner(
                        message = "$orphanCount recorded ${if (orphanCount == 1) "folder is" else "folders are"} not in your list. Add them?",
                        actionLabel = "Add",
                        onAction = { viewModel.appendOrphans(state.orphanFolders) },
                        onDismiss = { viewModel.dismissOrphans() },
                        modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.xs)
                    )
                }

                // Sticky search bar
                AppTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    label = "Search students",
                    leadingIcon = Icons.Rounded.Search,
                    clearContentDescription = "Clear search",
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = {
                        if (filteredStudents.size == 1) {
                            onStudentClick(filteredStudents.first().name)
                        }
                    }),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = Space.lg, vertical = Space.sm)
                )

                // Horizontally scrollable filter chips so text never wraps or clips
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = Space.lg, vertical = Space.xs),
                    horizontalArrangement = Arrangement.spacedBy(Space.sm)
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
                        modifier = Modifier.padding(horizontal = Space.lg, vertical = Space.xs)
                    )
                }

                PullToRefreshBox(
                    isRefreshing = state.isRefreshing,
                    onRefresh = { viewModel.loadList(forceReload = true, isPullToRefresh = true) },
                    modifier = Modifier.weight(1f)
                ) {
                    if (state.isLoading && state.students.isEmpty()) {
                        LoadingSkeleton()
                    } else if (state.students.isEmpty()) {
                        EmptyState(
                            iconPainter = painterResource(R.drawable.ic_list),
                            title = "No students yet",
                            description = "Add your first student to start recording details.",
                            actionLabel = "Add student",
                            onAction = { showAddDialog = true }
                        )
                    } else if (isSearchOrFilterActive && filteredStudents.isEmpty()) {
                        val candidate = NameNormalizer.normalizeForDisplay(searchQuery)
                        val existingNames = state.students.map { it.name }
                        val canAddFromSearch = searchQuery.isNotBlank() &&
                            candidate.length <= 80 &&
                            !DuplicateChecker.isDuplicate(candidate, existingNames) &&
                            !DuplicateChecker.wouldCollideFolder(candidate, existingNames)

                        EmptyState(
                            icon = Icons.Rounded.Search,
                            title = if (searchQuery.isNotEmpty()) "No match for \"${searchQuery.trim()}\""
                            else "No students in this filter",
                            description = if (canAddFromSearch) "Add this name directly to your list."
                            else "Try another search or reset the filter.",
                            actionLabel = when {
                                canAddFromSearch -> "Add \"$candidate\""
                                filterChip != FilterChip.All -> "Show all"
                                else -> null
                            },
                            onAction = when {
                                canAddFromSearch -> {
                                    {
                                        viewModel.addStudent(candidate)
                                        searchQuery = ""
                                    }
                                }
                                filterChip != FilterChip.All -> {
                                    { filterChip = FilterChip.All }
                                }
                                else -> null
                            }
                        )
                    } else if (!isSearchOrFilterActive) {
                        LazyColumn(
                            state = lazyListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = Space.xxxl + Space.xxxl)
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
                                            modifier = Modifier.padding(start = Size.avatarMedium + Space.lg + Space.md),
                                            color = MaterialTheme.colorScheme.outlineVariant,
                                            thickness = Size.divider
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        LazyColumn(
                            state = filteredListState,
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(bottom = Space.xxxl + Space.xxxl)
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
                                        modifier = Modifier.padding(start = Size.avatarMedium + Space.lg + Space.md),
                                        color = MaterialTheme.colorScheme.outlineVariant,
                                        thickness = Size.divider
                                    )
                                }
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
        label = {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.tabular(),
                maxLines = 1,
                softWrap = false
            )
        },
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
    val highlightBg = MaterialTheme.colorScheme.primaryContainer
    val surfaceColor = if (isDragging) {
        MaterialTheme.colorScheme.surfaceContainerHigh
    } else {
        Color.Transparent
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(surfaceColor)
            .clickable { onClick() }
            .padding(
                start = Space.lg,
                end = if (isDraggable) Space.xs else Space.lg
            )
            .heightIn(min = Size.listRowMinHeight),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AvatarInitials(name = student.name, size = Size.avatarMedium)
        Spacer(Modifier.width(Space.md))
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(vertical = Space.md)
        ) {
            val displayName = if (searchQuery.isNotEmpty()) {
                highlightText(student.name, searchQuery, highlightBg)
            } else {
                AnnotatedString(student.name)
            }
            Text(
                text = displayName,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            val summary = buildSummary(student)
            if (summary.isNotEmpty()) {
                Spacer(Modifier.height(Space.xs))
                Text(
                    text = summary,
                    style = MaterialTheme.typography.bodySmall.tabular(),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(Space.sm))
        StatusIndicator(status = student.status)
        if (isDraggable) {
            Box(
                modifier = onDragHandle.size(Size.touchTarget),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_drag_handle),
                    contentDescription = "Reorder ${student.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(Size.icon)
                )
            }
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
        delay(Motion.DebounceMs)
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
        shape = RoundedCornerShape(Radius.xxl),
        title = { Text("Add student") },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                AppTextField(
                    value = name,
                    onValueChange = { if (it.length <= 80) name = it },
                    label = "Student name",
                    errorText = error,
                    warningText = similar,
                    clearContentDescription = "Clear name",
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = {
                        if (error == null && name.isNotBlank()) onAdd(name)
                    })
                )
                duplicateMatch?.let { match ->
                    Spacer(Modifier.height(Space.xs))
                    TextButton(
                        onClick = { onGoTo(match) },
                        modifier = Modifier.heightIn(min = Size.touchTarget)
                    ) {
                        Text(
                            text = "Go to $match",
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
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

private fun highlightText(text: String, query: String, highlightColor: Color): AnnotatedString {
    if (query.isBlank()) return AnnotatedString(text)
    val lowerText = text.lowercase()
    val lowerQuery = query.lowercase().trim()
    val start = lowerText.indexOf(lowerQuery)
    return if (start < 0) AnnotatedString(text)
    else buildAnnotatedString {
        append(text)
        addStyle(
            SpanStyle(
                background = highlightColor,
                fontWeight = FontWeight.SemiBold
            ),
            start, start + lowerQuery.length
        )
    }
}
