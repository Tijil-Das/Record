package com.record.app.ui.screens.list

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AppViewModel
import kotlinx.coroutines.delay

@Composable
fun OnboardingScreen(
    viewModel: AppViewModel,
    onListReady: () -> Unit
) {
    val state by viewModel.listState.collectAsState()
    var newName by remember { mutableStateOf("") }
    var previewNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var nameError by remember { mutableStateOf<String?>(null) }
    var nameSimilar by remember { mutableStateOf<String?>(null) }
    var showPasteMany by remember { mutableStateOf(false) }
    var pasteText by remember { mutableStateOf("") }

    LaunchedEffect(Unit) {
        viewModel.loadList()
    }

    LaunchedEffect(state.students) {
        if (state.students.isNotEmpty()) {
            onListReady()
        }
    }

    // Live debounced duplicate check against previewNames
    LaunchedEffect(newName, previewNames) {
        delay(150)
        val trimmed = NameNormalizer.normalizeForDisplay(newName)
        if (trimmed.isBlank()) {
            nameError = null
            nameSimilar = null
            return@LaunchedEffect
        }
        val exact = DuplicateChecker.findExact(trimmed, previewNames)
        if (exact != null || DuplicateChecker.wouldCollideFolder(trimmed, previewNames)) {
            nameError = "\"${exact ?: trimmed}\" is already in your list"
            nameSimilar = null
        } else {
            nameError = null
            val similar = DuplicateChecker.findSimilar(trimmed, previewNames)
            nameSimilar = similar.firstOrNull()?.let { "Similar to: $it. Is this a different person?" }
        }
    }

    fun tryAddSingle() {
        val display = NameNormalizer.normalizeForDisplay(newName)
        if (display.isNotBlank() && nameError == null && display.length <= 80) {
            previewNames = previewNames + display
            newName = ""
            nameError = null
            nameSimilar = null
        }
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .padding(horizontal = 24.dp),
            verticalArrangement = Arrangement.Center
        ) {
            Text(
                "Create your list",
                style = MaterialTheme.typography.displaySmall,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Add students one by one or paste multiple names.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(24.dp))

            if (!showPasteMany) {
                OutlinedTextField(
                    value = newName,
                    onValueChange = { if (it.length <= 80) newName = it },
                    label = { Text("Student name") },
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
                                onClick = { tryAddSingle() },
                                enabled = newName.isNotBlank() && nameError == null
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = "Add")
                            }
                        }
                    },
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Words,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(onDone = { tryAddSingle() }),
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                val parsedLines = remember(pasteText, previewNames) {
                    val raw = pasteText.lines()
                        .map { NameNormalizer.normalizeForDisplay(it) }
                        .filter { it.isNotBlank() && it.length <= 80 }
                    val uniqueNew = mutableListOf<String>()
                    var dups = 0
                    for (candidate in raw) {
                        val combined = previewNames + uniqueNew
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
                    value = pasteText,
                    onValueChange = { pasteText = it },
                    label = { Text("One name per line") },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(140.dp),
                    shape = RoundedCornerShape(12.dp)
                )
                Spacer(Modifier.height(8.dp))
                if (pasteText.isNotBlank()) {
                    Text(
                        text = "${parsedLines.first.size} new · ${parsedLines.second} duplicates ignored",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                }
                Button(
                    onClick = {
                        previewNames = previewNames + parsedLines.first
                        pasteText = ""
                        showPasteMany = false
                    },
                    enabled = parsedLines.first.isNotEmpty(),
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Text("Add ${parsedLines.first.size} names")
                }
            }

            TextButton(onClick = { showPasteMany = !showPasteMany }) {
                Text(if (showPasteMany) "Add one by one" else "Paste many")
            }

            Spacer(Modifier.height(12.dp))

            if (previewNames.isNotEmpty()) {
                Text(
                    "${previewNames.size} student${if (previewNames.size == 1) "" else "s"}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontFeatureSettings = "tnum"
                )
                Spacer(Modifier.height(8.dp))

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 200.dp)
                ) {
                    itemsIndexed(previewNames) { idx, name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                name,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = {
                                previewNames = previewNames.toMutableList().also { it.removeAt(idx) }
                            }) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove", modifier = Modifier.size(18.dp))
                            }
                        }
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = 0.5.dp)
                    }
                }
                Spacer(Modifier.height(24.dp))

                Button(
                    onClick = {
                        viewModel.addStudents(previewNames)
                        onListReady()
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("Save list (${previewNames.size})", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}
