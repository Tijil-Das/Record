package com.record.app.ui.screens.list

import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.theme.LightSuccess
import com.record.app.ui.theme.LightWarning
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StudentListScreen(
    viewModel: AppViewModel,
    onStudentClick: (String) -> Unit,
    onAddStudent: () -> Unit,
    onBack: () -> Unit
) {
    val state by viewModel.listState.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var filterChip by remember { mutableStateOf(FilterChip.All) }
    val snackbarHostState = remember { SnackbarHostState() }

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
    val reorderState = rememberReorderableLazyListState(
        onMove = { from, to ->
            localStudents = localStudents.toMutableList().apply {
                add(to.index, removeAt(from.index))
            }
        },
        onDragEnd = { _, _ ->
            viewModel.reorderStudents(localStudents)
        }
    )

    LaunchedEffect(state.students) {
        localStudents = state.students
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Students", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = onAddStudent,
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
            // Search bar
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
                            Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                        }
                    }
                },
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

            if (isSearchOrFilterActive && filteredStudents.isEmpty()) {
                // Empty search state
                Column(
                    modifier = Modifier.fillMaxWidth().padding(32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text("No match for \"$searchQuery\"", style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                    if (searchQuery.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = {
                            val name = searchQuery.trim()
                            searchQuery = ""
                            viewModel.addStudent(name)
                        }) {
                            Text("Add \"$searchQuery\" to list")
                        }
                    }
                }
            } else if (!isSearchOrFilterActive) {
                // Reorderable list
                LazyColumn(
                    state = reorderState.listState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 80.dp)
                ) {
                    itemsIndexed(localStudents, key = { _, s -> s.name }) { index, student ->
                        ReorderableItem(reorderState, key = student.name) { isDragging ->
                            StudentRow(
                                student = student,
                                searchQuery = "",
                                isDraggable = true,
                                isDragging = isDragging,
                                onDragHandle = Modifier.draggableHandle(),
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
                // Filtered list (no reorder)
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = 80.dp)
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

enum class FilterChip { All, NotDone, Done }

@Composable
private fun FilterChipButton(label: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelSmall) },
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
        Column(modifier = Modifier.weight(1f).padding(vertical = 12.dp)) {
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        StatusIndicator(status = student.status)
        if (isDraggable) {
            Spacer(Modifier.width(8.dp))
            Icon(
                Icons.Rounded.DragHandle,
                contentDescription = "Reorder",
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                modifier = onDragHandle.size(24.dp)
            )
        }
    }
}

@Composable
private fun StatusIndicator(status: StudentStatus) {
    when (status) {
        StudentStatus.Done -> {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF1F9D57)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Check,
                    contentDescription = "Done",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        StudentStatus.Partial -> {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFD98E04).copy(alpha = 0.15f)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFD98E04))
                )
            }
        }
        StudentStatus.NotStarted -> {
            Box(
                modifier = Modifier
                    .size(24.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.outlineVariant),
                contentAlignment = Alignment.Center
            ) {}
        }
    }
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
                background = Color(0xFF0E6B63).copy(alpha = 0.15f),
                fontWeight = FontWeight.SemiBold
            ),
            start, start + lowerQuery.length
        )
    }
}
