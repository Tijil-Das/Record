package com.record.app.ui.screens.list

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import com.record.app.R
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.NameNormalizer
import com.record.app.ui.AppViewModel
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.AppSecondaryButton
import com.record.app.ui.components.AppTextField
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.EmptyState
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.theme.Motion
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.tabular
import kotlinx.coroutines.delay

// Screen goal: Build the initial student list one by one or by pasting multiple names.
// Primary action: "Save list" primary CTA anchored in the bottom bar once names are added.
// Reading order: 1st name input / paste mode, 2nd preview list count & items, 3rd Save list button.
@Composable
fun OnboardingScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit = {},
    onListReady: () -> Unit
) {
    val state by viewModel.listState.collectAsState()
    val lazyListState = rememberLazyListState()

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
        delay(Motion.DebounceMs)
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
        topBar = {
            AppTopBar(
                title = "Create your list",
                onBack = onBack,
                isScrolled = lazyListState.canScrollBackward
            )
        },
        bottomBar = {
            if (previewNames.isNotEmpty()) {
                Surface(
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .imePadding()
                            .navigationBarsPadding()
                    ) {
                        HorizontalDivider(
                            color = MaterialTheme.colorScheme.outlineVariant,
                            thickness = Size.divider
                        )
                        ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = Space.lg, vertical = Space.md)
                            ) {
                                AppPrimaryButton(
                                    text = "Save list (${previewNames.size})",
                                    onClick = {
                                        viewModel.addStudents(previewNames)
                                        onListReady()
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                        }
                    }
                }
            }
        },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        ResponsiveContainer(
            maxWidth = Size.maxContentWidth,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (previewNames.isEmpty()) Modifier.imePadding() else Modifier),
                contentPadding = PaddingValues(
                    start = Space.lg,
                    end = Space.lg,
                    top = Space.md,
                    bottom = Space.xxl
                )
            ) {
                item(key = "__header__") {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "Add students one by one or paste multiple names.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(Space.xl))

                        if (!showPasteMany) {
                            AppTextField(
                                value = newName,
                                onValueChange = { if (it.length <= 80) newName = it },
                                label = "Student name",
                                errorText = nameError,
                                warningText = nameSimilar,
                                clearContentDescription = "Clear name",
                                extraTrailing = {
                                    IconButton(
                                        onClick = { tryAddSingle() },
                                        enabled = newName.isNotBlank() && nameError == null,
                                        modifier = Modifier.size(Size.touchTarget)
                                    ) {
                                        Icon(Icons.Rounded.Add, contentDescription = "Add")
                                    }
                                },
                                keyboardOptions = KeyboardOptions(
                                    capitalization = KeyboardCapitalization.Words,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(onDone = { tryAddSingle() })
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

                            AppTextField(
                                value = pasteText,
                                onValueChange = { pasteText = it },
                                label = "One name per line",
                                singleLine = false,
                                minLines = 4,
                                maxLines = 8,
                                showClearButton = false
                            )
                            if (pasteText.isNotBlank()) {
                                Spacer(Modifier.height(Space.sm))
                                Text(
                                    text = "${parsedLines.first.size} new · ${parsedLines.second} duplicates ignored",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(Space.md))
                            AppSecondaryButton(
                                text = "Add ${parsedLines.first.size} names",
                                onClick = {
                                    previewNames = previewNames + parsedLines.first
                                    pasteText = ""
                                    showPasteMany = false
                                },
                                enabled = parsedLines.first.isNotEmpty()
                            )
                        }

                        Spacer(Modifier.height(Space.xs))
                        TextButton(
                            onClick = { showPasteMany = !showPasteMany },
                            modifier = Modifier.heightIn(min = Size.touchTarget)
                        ) {
                            Text(if (showPasteMany) "Add one by one" else "Paste many names")
                        }

                        Spacer(Modifier.height(Space.lg))

                        if (previewNames.isNotEmpty()) {
                            Text(
                                text = "${previewNames.size} student${if (previewNames.size == 1) "" else "s"} ready",
                                style = MaterialTheme.typography.labelMedium.tabular(),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(Space.sm))
                        }
                    }
                }

                if (previewNames.isEmpty()) {
                    item(key = "__empty__") {
                        EmptyState(
                            iconPainter = painterResource(R.drawable.ic_list),
                            title = "Your list is empty",
                            description = "Add names above to preview and save your list."
                        )
                    }
                } else {
                    itemsIndexed(previewNames, key = { idx, name -> "${idx}_$name" }) { idx, name ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(min = Size.buttonMinHeight)
                                .padding(vertical = Space.xs),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = name,
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(
                                onClick = {
                                    previewNames = previewNames.toMutableList().also { it.removeAt(idx) }
                                },
                                modifier = Modifier.size(Size.touchTarget)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Remove $name",
                                    modifier = Modifier.size(Size.iconSmall)
                                )
                            }
                        }
                        if (idx < previewNames.lastIndex) {
                            HorizontalDivider(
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
