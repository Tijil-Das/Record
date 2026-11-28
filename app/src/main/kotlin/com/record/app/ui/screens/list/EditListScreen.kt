package com.record.app.ui.screens.list

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AddStudentResult
import com.record.app.ui.AppViewModel
import com.record.app.ui.StudentStatus
import com.record.app.ui.StudentUiState
import com.record.app.ui.components.AvatarInitials
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EditListScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit
) {
    val state by viewModel.listState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var newName by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var nameSimilar by remember { mutableStateOf<String?>(null) }
    var isAddingMultiple by remember { mutableStateOf(false) }
    var multipleText by remember { mutableStateOf("") }
    var deleteDialogStudent by remember { mutableStateOf<StudentUiState?>(null) }
    var renameDialogStudent by remember { mutableStateOf<StudentUiState?>(null) }

    // Live duplicate check (debounced)
    LaunchedEffect(newName) {
        delay(150)
        if (newName.isBlank()) {
            nameError = null
            nameSimilar = null
            return@LaunchedEffect
        }
        val names = state.students.map { it.name }
        val existing = DuplicateChecker.findExact(newName, names)
        nameError = if (existing != null) "\"$existing\" is already in your list" else null
        if (nameError == null) {
            val similar = DuplicateChecker.findSimilar(newName, names)
            nameSimilar = similar.firstOrNull()?.let { "Similar to: $it. Is this a different person?" }
        } else {
            nameSimilar = null
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Edit list", style = MaterialTheme.typography.titleLarge) },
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
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
            contentPadding = PaddingValues(bottom = 32.dp)
        ) {
            // Add student field
            item {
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
                                else -> null
                            }
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = {
                                    if (nameError == null && newName.isNotBlank()) {
                                        val result = viewModel.addStudent(newName)
                                        if (result is AddStudentResult.Success) {
                                            newName = ""
                                            nameError = null
                                        } else if (result is AddStudentResult.Duplicate) {
                                            nameError = "\"${result.existingName}\" is already in your list"
                                        }
                                    }
                                },
                                enabled = nameError == null && newName.isNotBlank()
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add")
                            }
                        },
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Words,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = {
                            if (nameError == null && newName.isNotBlank()) {
                                viewModel.addStudent(newName)
                                newName = ""
                            }
                        }),
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(12.dp),
                        singleLine = true
                    )

                    // Paste many
                    TextButton(onClick = { isAddingMultiple = !isAddingMultiple }) {
                        Text(if (isAddingMultiple) "Single add" else "Paste many names")
                    }
                    if (isAddingMultiple) {
                        OutlinedTextField(
                            value = multipleText,
                            onValueChange = { multipleText = it },
                            label = { Text("One name per line") },
                            modifier = Modifier.fillMaxWidth().height(140.dp),
                            shape = RoundedCornerShape(12.dp)
                        )
                        Spacer(Modifier.height(8.dp))
                        val previewNames = multipleText.lines()
                            .map { it.trim() }.filter { it.isNotBlank() }
                        val existing = previewNames.filter {
                            DuplicateChecker.isDuplicate(it, state.students.map { s -> s.name })
                        }
                        val newOnes = previewNames.size - existing.size
                        if (previewNames.isNotEmpty()) {
                            Text(
                                "$newOnes new · ${existing.size} duplicates",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Button(
                            onClick = {
                                viewModel.addStudents(previewNames)
                                multipleText = ""
                                isAddingMultiple = false
                            },
                            enabled = newOnes > 0,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text("Add $newOnes names")
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
            }

            // Student list
            itemsIndexed(state.students, key = { _, s -> s.name }) { index, student ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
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
                        Icon(Icons.Rounded.Edit, contentDescription = "Rename", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { deleteDialogStudent = student }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error.copy(alpha = 0.7f))
                    }
                }
                if (index < state.students.size - 1) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = 68.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = 0.5.dp
                    )
                }
            }
        }
    }

    // Delete confirmation dialog
    deleteDialogStudent?.let { student ->
        val hasData = student.status != StudentStatus.NotStarted
        AlertDialog(
            onDismissRequest = { deleteDialogStudent = null },
            title = { Text("Remove ${student.name}?") },
            text = {
                if (hasData) {
                    Text("This student has recorded data. What would you like to do?")
                } else {
                    Text("Remove \"${student.name}\" from the list?")
                }
            },
            confirmButton = {
                if (hasData) {
                    Column {
                        TextButton(onClick = {
                            viewModel.deleteStudent(student.name, deleteData = false)
                            deleteDialogStudent = null
                            scope.launch { snackbarHostState.showSnackbar("Removed ${student.name} from list (data kept)") }
                        }) {
                            Text("Remove from list only")
                        }
                        TextButton(
                            onClick = {
                                viewModel.deleteStudent(student.name, deleteData = true)
                                deleteDialogStudent = null
                                scope.launch { snackbarHostState.showSnackbar("Removed ${student.name} and all data") }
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
        if (value.isBlank()) { error = "Name cannot be empty"; return@LaunchedEffect }
        val others = existingNames.filter { NameNormalizer.normalize(it) != NameNormalizer.normalize(oldName) }
        val existing = DuplicateChecker.findExact(value, others)
        error = if (existing != null) "\"$existing\" is already in the list" else null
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
