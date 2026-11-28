package com.record.app.ui.screens.list

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import com.record.app.R
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.FolderNameSanitizer
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AddStudentResult
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AppOutlinedButton
import com.record.app.ui.components.AppSecondaryButton
import com.record.app.ui.components.AppTextField
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.EmptyState
import com.record.app.ui.components.ResponsiveContainer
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

// Screen goal: Add, rename, remove, and reorder students in the master list.
// Primary action: Add student field (with live duplicate validation) or drag/edit row actions.
// Reading order: 1st add/paste student input, 2nd editable student rows with rename/delete/reorder controls.
@Composable
fun EditListScreen(
    viewModel: AppViewModel,
    hapticsEnabled: Boolean = true,
    onBack: () -> Unit
) {
    val state by viewModel.listState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    var newName by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var duplicateMatch by remember { mutableStateOf<String?>(null) }
    var nameSimilar by remember { mutableStateOf<String?>(null) }
    var isAddingMultiple by remember { mutableStateOf(false) }
    var multipleText by remember { mutableStateOf("") }
    var deleteDialogStudent by remember { mutableStateOf<StudentUiState?>(null) }
    var renameDialogStudent by remember { mutableStateOf<StudentUiState?>(null) }

    var localStudents by remember(state.students) { mutableStateOf(state.students) }
    var orderBeforeDrag by remember { mutableStateOf<List<StudentUiState>?>(null) }
    val lazyListState = rememberLazyListState()
    val reorderState = rememberReorderableLazyListState(lazyListState) { from, to ->
        // Header occupies index 0 in LazyColumn; map item index offset by 1
        val fromIdx = from.index - 1
        val toIdx = to.index - 1
        if (fromIdx in localStudents.indices && toIdx in localStudents.indices) {
            localStudents = localStudents.toMutableList().apply {
                add(toIdx, removeAt(fromIdx))
            }
        }
    }

    LaunchedEffect(state.students) {
        localStudents = state.students
    }

    // Live duplicate check (debounced 150ms)
    LaunchedEffect(newName, state.students) {
        delay(Motion.DebounceMs)
        val trimmed = NameNormalizer.normalizeForDisplay(newName)
        if (trimmed.isBlank()) {
            nameError = null
            duplicateMatch = null
            nameSimilar = null
            return@LaunchedEffect
        }
        val names = state.students.map { it.name }
        val existing = DuplicateChecker.findExact(trimmed, names)
        if (existing != null) {
            nameError = "$existing is already in your list"
            duplicateMatch = existing
            nameSimilar = null
        } else if (DuplicateChecker.wouldCollideFolder(trimmed, names)) {
            val collider = names.first {
                FolderNameSanitizer.normalizeForComparison(it) ==
                    FolderNameSanitizer.normalizeForComparison(trimmed)
            }
            nameError = "$collider uses the same folder name"
            duplicateMatch = collider
            nameSimilar = null
        } else {
            nameError = null
            duplicateMatch = null
            val similar = DuplicateChecker.findSimilar(trimmed, names)
            nameSimilar = similar.firstOrNull()?.let { "Similar to: $it. Is this a different person?" }
        }
    }

    fun tryAdd() {
        if (nameError == null && newName.isNotBlank()) {
            val result = viewModel.addStudent(newName)
            if (result is AddStudentResult.Success) {
                newName = ""
                nameError = null
                duplicateMatch = null
            } else if (result is AddStudentResult.Duplicate) {
                nameError = "${result.existingName} is already in your list"
                duplicateMatch = result.existingName
            }
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "Edit list",
                subtitle = "${localStudents.size} student${if (localStudents.size == 1) "" else "s"}",
                onBack = onBack,
                isScrolled = lazyListState.canScrollBackward
            )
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
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(bottom = Space.xxl)
            ) {
                // Add student section (index 0)
                item(key = "__header__") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = Space.lg, vertical = Space.sm)
                    ) {
                        AppTextField(
                            value = newName,
                            onValueChange = { if (it.length <= 80) newName = it },
                            label = "Add student",
                            errorText = nameError,
                            warningText = nameSimilar,
                            clearContentDescription = "Clear name",
                            extraTrailing = {
                                IconButton(
                                    onClick = { tryAdd() },
                                    enabled = nameError == null && newName.isNotBlank(),
                                    modifier = Modifier.size(Size.touchTarget)
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Add")
                                }
                            },
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Words,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { tryAdd() })
                        )

                        duplicateMatch?.let { matchName ->
                            Spacer(Modifier.height(Space.xs))
                            TextButton(
                                onClick = {
                                    val idx = localStudents.indexOfFirst {
                                        NameNormalizer.normalize(it.name) == NameNormalizer.normalize(matchName)
                                    }
                                    if (idx >= 0) {
                                        scope.launch { lazyListState.animateScrollToItem(idx + 1) }
                                    }
                                },
                                modifier = Modifier.heightIn(min = Size.touchTarget)
                            ) {
                                Text(
                                    text = "Go to $matchName",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Spacer(Modifier.height(Space.xs))
                        TextButton(
                            onClick = { isAddingMultiple = !isAddingMultiple },
                            modifier = Modifier.heightIn(min = Size.touchTarget)
                        ) {
                            Text(if (isAddingMultiple) "Single add" else "Paste many names")
                        }

                        if (isAddingMultiple) {
                            val existingNames = state.students.map { it.name }
                            val parsed = remember(multipleText, existingNames) {
                                val raw = multipleText.lines()
                                    .map { NameNormalizer.normalizeForDisplay(it) }
                                    .filter { it.isNotBlank() && it.length <= 80 }
                                val uniqueNew = mutableListOf<String>()
                                var dups = 0
                                for (candidate in raw) {
                                    val combined = existingNames + uniqueNew
                                    if (DuplicateChecker.isDuplicate(candidate, combined) ||
                                        DuplicateChecker.wouldCollideFolder(candidate, combined)
                                    ) {
                                        dups++
                                    } else {
                                        uniqueNew.add(candidate)
                                    }
                                }
                                Pair(uniqueNew, dups)
                            }
                            Spacer(Modifier.height(Space.sm))
                            AppTextField(
                                value = multipleText,
                                onValueChange = { multipleText = it },
                                label = "One name per line",
                                singleLine = false,
                                minLines = 4,
                                maxLines = 8,
                                showClearButton = false
                            )
                            if (multipleText.isNotBlank()) {
                                Spacer(Modifier.height(Space.sm))
                                Text(
                                    text = "${parsed.first.size} new · ${parsed.second} duplicates",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(Space.md))
                            AppSecondaryButton(
                                text = "Add ${parsed.first.size} names",
                                onClick = {
                                    viewModel.addStudents(parsed.first)
                                    multipleText = ""
                                    isAddingMultiple = false
                                },
                                enabled = parsed.first.isNotEmpty()
                            )
                        }
                    }
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = Size.divider
                    )
                }

                if (localStudents.isEmpty()) {
                    item(key = "__empty__") {
                        EmptyState(
                            iconPainter = painterResource(R.drawable.ic_list),
                            title = "No students in list",
                            description = "Add a student above to build your list."
                        )
                    }
                } else {
                    itemsIndexed(localStudents, key = { _, s -> s.name }) { index, student ->
                        ReorderableItem(reorderState, key = student.name) { isDragging ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .background(
                                        if (isDragging) MaterialTheme.colorScheme.surfaceContainerHigh
                                        else Color.Transparent
                                    )
                                    .padding(start = Space.lg, end = Space.xs)
                                    .heightIn(min = Size.listRowMinHeight),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                AvatarInitials(name = student.name, size = Size.avatarSmall)
                                Spacer(Modifier.width(Space.md))
                                Text(
                                    text = student.name,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(vertical = Space.sm)
                                )
                                IconButton(
                                    onClick = { renameDialogStudent = student },
                                    modifier = Modifier.size(Size.touchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Edit,
                                        contentDescription = "Rename ${student.name}",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = { deleteDialogStudent = student },
                                    modifier = Modifier.size(Size.touchTarget)
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Delete,
                                        contentDescription = "Delete ${student.name}",
                                        tint = MaterialTheme.colorScheme.error
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(Size.touchTarget)
                                        .draggableHandle(
                                            onDragStarted = {
                                                orderBeforeDrag = localStudents
                                                haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.LongPress)
                                            },
                                            onDragStopped = {
                                                haptic.performIfEnabled(hapticsEnabled, HapticFeedbackType.TextHandleMove)
                                                val previousOrder = orderBeforeDrag
                                                orderBeforeDrag = null
                                                if (previousOrder != null && previousOrder != localStudents) {
                                                    viewModel.reorderStudents(localStudents)
                                                    scope.launch {
                                                        val res = snackbarHostState.showSnackbar(
                                                            "List reordered",
                                                            actionLabel = "Undo",
                                                            duration = SnackbarDuration.Short
                                                        )
                                                        if (res == SnackbarResult.ActionPerformed) {
                                                            localStudents = previousOrder
                                                            viewModel.reorderStudents(previousOrder)
                                                        }
                                                    }
                                                }
                                            }
                                        ),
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
                            if (index < localStudents.size - 1) {
                                HorizontalDivider(
                                    modifier = Modifier.padding(start = Size.avatarSmall + Space.lg + Space.md),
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

    // Delete confirmation dialog
    deleteDialogStudent?.let { student ->
        val hasData = student.status != StudentStatus.NotStarted
        val originalIdx = localStudents.indexOfFirst { it.name == student.name }
        AlertDialog(
            onDismissRequest = { deleteDialogStudent = null },
            shape = RoundedCornerShape(Radius.xxl),
            title = {
                Text(
                    text = "Remove ${student.name}?",
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            },
            text = {
                if (hasData) {
                    Column(verticalArrangement = Arrangement.spacedBy(Space.sm)) {
                        Text(
                            text = "This student has recorded data. Choose whether to keep their saved folder.",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Spacer(Modifier.height(Space.xs))
                        AppSecondaryButton(
                            text = "Remove from list only (keep data)",
                            onClick = {
                                viewModel.deleteStudent(student.name, deleteData = false)
                                deleteDialogStudent = null
                                scope.launch {
                                    val res = snackbarHostState.showSnackbar(
                                        "Removed ${student.name} (data kept)",
                                        actionLabel = "Undo",
                                        duration = SnackbarDuration.Short
                                    )
                                    if (res == SnackbarResult.ActionPerformed) {
                                        viewModel.insertStudentAt(student.name, originalIdx)
                                    }
                                }
                            },
                            modifier = Modifier.fillMaxWidth()
                        )
                        AppOutlinedButton(
                            text = "Remove and delete data",
                            onClick = {
                                viewModel.deleteStudent(student.name, deleteData = true)
                                deleteDialogStudent = null
                                scope.launch {
                                    snackbarHostState.showSnackbar("Removed ${student.name} and deleted data")
                                }
                            },
                            contentColor = MaterialTheme.colorScheme.error,
                            borderColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                } else {
                    Text("Remove \"${student.name}\" from the list?")
                }
            },
            confirmButton = {
                if (!hasData) {
                    TextButton(
                        onClick = {
                            viewModel.deleteStudent(student.name, deleteData = false)
                            deleteDialogStudent = null
                            scope.launch {
                                val res = snackbarHostState.showSnackbar(
                                    "Removed ${student.name}",
                                    actionLabel = "Undo",
                                    duration = SnackbarDuration.Short
                                )
                                if (res == SnackbarResult.ActionPerformed) {
                                    viewModel.insertStudentAt(student.name, originalIdx)
                                }
                            }
                        },
                        colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Text("Remove")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteDialogStudent = null }) { Text("Cancel") }
            }
        )
    }

    // Rename dialog
    renameDialogStudent?.let { student ->
        RenameDialog(
            oldName = student.name,
            existingNames = state.students.map { it.name },
            onRename = { newNameStr ->
                val result = viewModel.renameStudent(student.name, newNameStr)
                if (result is AddStudentResult.Success) {
                    renameDialogStudent = null
                    true
                } else false
            },
            onDismiss = { renameDialogStudent = null }
        )
    }
}

@Composable
private fun RenameDialog(
    oldName: String,
    existingNames: List<String>,
    onRename: (String) -> Boolean,
    onDismiss: () -> Unit
) {
    var value by remember { mutableStateOf(oldName) }
    var error by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(value) {
        delay(Motion.DebounceMs)
        val trimmed = NameNormalizer.normalizeForDisplay(value)
        if (trimmed.isBlank()) {
            error = "Name cannot be empty"
            return@LaunchedEffect
        }
        val others = existingNames.filter { NameNormalizer.normalize(it) != NameNormalizer.normalize(oldName) }
        val existing = DuplicateChecker.findExact(trimmed, others)
        error = when {
            existing != null -> "$existing is already in the list"
            DuplicateChecker.wouldCollideFolder(trimmed, others) -> "Conflicts with an existing folder name"
            else -> null
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Radius.xxl),
        title = { Text("Rename student") },
        text = {
            AppTextField(
                value = value,
                onValueChange = { if (it.length <= 80) value = it },
                label = "Name",
                errorText = error,
                clearContentDescription = "Clear name"
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onRename(value) },
                enabled = error == null && value.isNotBlank() && value != oldName
            ) { Text("Rename") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
