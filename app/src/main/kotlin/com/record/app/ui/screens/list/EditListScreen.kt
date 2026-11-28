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
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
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
import androidx.compose.ui.unit.dp
import com.record.app.R
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.FolderNameSanitizer
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AddStudentResult
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AvatarInitials
import com.record.app.ui.components.performIfEnabled
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState

@OptIn(ExperimentalMaterial3Api::class)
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
        delay(150)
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
            TopAppBar(
                title = { Text("Edit list", style = MaterialTheme.typography.titleLarge) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            state = lazyListState,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Add student section (index 0)
            item(key = "__header__") {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { if (it.length <= 80) newName = it },
                        label = { Text("Add student") },
                        isError = nameError != null,
                        supportingText = {
                            when {
                                nameError != null -> Text(nameError!!, color = MaterialTheme.colorScheme.error)
                                nameSimilar != null -> Text(nameSimilar!!, color = MaterialTheme.colorScheme.tertiary)
                            }
                        },
                        trailingIcon = {
                            Row {
                                if (newName.isNotEmpty()) {
                                    IconButton(onClick = { newName = "" }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear")
                                    }
                                }
                                IconButton(
                                    onClick = { tryAdd() },
                                    enabled = nameError == null && newName.isNotBlank()
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Add")
                                }
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { tryAdd() }),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )

                    duplicateMatch?.let { matchName ->
                        TextButton(onClick = {
                            val idx = localStudents.indexOfFirst {
                                NameNormalizer.normalize(it.name) == NameNormalizer.normalize(matchName)
                            }
                            if (idx >= 0) {
                                scope.launch { lazyListState.animateScrollToItem(idx + 1) }
                            }
                        }) {
                            Text("Go to $matchName")
                        }
                    }

                    TextButton(onClick = { isAddingMultiple = !isAddingMultiple }) {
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
                        OutlinedTextField(
                            value = multipleText,
                            onValueChange = { multipleText = it },
                            label = { Text("One name per line") },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(140.dp),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        if (multipleText.isNotBlank()) {
                            Text(
                                "${parsed.first.size} new · ${parsed.second} duplicates",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Button(
                            onClick = {
                                viewModel.addStudents(parsed.first)
                                multipleText = ""
                                isAddingMultiple = false
                            },
                            enabled = parsed.first.isNotEmpty(),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Add ${parsed.first.size} names")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            }

            // Student list
            itemsIndexed(localStudents, key = { _, s -> s.name }) { index, student ->
                ReorderableItem(reorderState, key = student.name) { isDragging ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                if (isDragging) MaterialTheme.colorScheme.surfaceVariant
                                else Color.Transparent
                            )
                            .padding(horizontal = 16.dp)
                            .heightIn(min = 64.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        AvatarInitials(name = student.name, size = 40.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(
                            student.name,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { renameDialogStudent = student }) {
                            Icon(
                                Icons.Rounded.Edit,
                                contentDescription = "Rename ${student.name}",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        IconButton(onClick = { deleteDialogStudent = student }) {
                            Icon(
                                Icons.Rounded.Delete,
                                contentDescription = "Delete ${student.name}",
                                tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f)
                            )
                        }
                        Icon(
                            painter = painterResource(R.drawable.ic_drag_handle),
                            contentDescription = "Reorder ${student.name}",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                            modifier = Modifier
                                .size(24.dp)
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
                                )
                        )
                    }
                    if (index < localStudents.size - 1) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = 68.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = 0.5.dp
                        )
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
            title = { Text("Remove ${student.name}?") },
            text = {
                if (hasData) {
                    Text("This student has recorded data. Choose whether to keep their saved folder.")
                } else {
                    Text("Remove \"${student.name}\" from the list?")
                }
            },
            confirmButton = {
                if (hasData) {
                    Column(horizontalAlignment = Alignment.End) {
                        TextButton(onClick = {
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
                        }) {
                            Text("Remove from list only (keep data)")
                        }
                        TextButton(
                            onClick = {
                                viewModel.deleteStudent(student.name, deleteData = true)
                                deleteDialogStudent = null
                                scope.launch {
                                    snackbarHostState.showSnackbar("Removed ${student.name} and deleted data")
                                }
                            },
                            colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                        ) {
                            Text("Remove and delete data")
                        }
                    }
                } else {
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
        delay(150)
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
        title = { Text("Rename student") },
        text = {
            OutlinedTextField(
                value = value,
                onValueChange = { if (it.length <= 80) value = it },
                label = { Text("Name") },
                isError = error != null,
                supportingText = { error?.let { Text(it, color = MaterialTheme.colorScheme.error) } },
                singleLine = true,
                shape = RoundedCornerShape(10.dp)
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
