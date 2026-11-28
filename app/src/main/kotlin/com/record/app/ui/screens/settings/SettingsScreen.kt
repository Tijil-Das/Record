package com.record.app.ui.screens.settings

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import com.record.app.R
import com.record.app.data.AppSettings
import com.record.app.data.FileRepository
import com.record.app.data.SettingsRepository
import com.record.app.ui.components.AppCard
import com.record.app.ui.components.AppOutlinedButton
import com.record.app.ui.components.AppTextField
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.theme.AppTheme
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.tabular
import kotlinx.coroutines.launch

// Screen goal: Configure green-tick completion rules, recording flow, camera defaults, paths, and data wipe.
// Primary action: Toggle completion rules, adjust preferences, or enter "Delete all data".
// Reading order: 1st Appearance & Green-tick rules, 2nd Recording flow & Camera, 3rd About & Danger zone.
@Composable
fun SettingsScreen(
    settingsRepo: SettingsRepository,
    onBack: () -> Unit,
    onDeleteAllData: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val scrollState = rememberScrollState()

    val settings by settingsRepo.settingsFlow.collectAsState(initial = AppSettings())
    var showEmailDomainsDialog by remember { mutableStateOf(false) }

    fun copyPath(label: String, path: String) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, path))
        scope.launch {
            snackbarHostState.showSnackbar("Copied $label path")
        }
    }

    Scaffold(
        topBar = {
            AppTopBar(
                title = "Settings",
                onBack = onBack,
                isScrolled = scrollState.value > 0
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background
    ) { padding ->
        ResponsiveContainer(
            maxWidth = Size.maxContentWidth,
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .padding(horizontal = Space.lg, vertical = Space.lg)
            ) {
                // Appearance
                SettingsSectionLabel("Appearance")
                Spacer(Modifier.height(Space.sm))
                AppCard {
                    var themeMenuExpanded by remember { mutableStateOf(false) }
                    Box {
                        SettingsSelectorRow(
                            title = "Theme",
                            subtitle = settings.theme.name,
                            valueLabel = settings.theme.name,
                            onClick = { themeMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = themeMenuExpanded,
                            onDismissRequest = { themeMenuExpanded = false }
                        ) {
                            AppTheme.entries.forEach { t ->
                                DropdownMenuItem(
                                    text = { Text(t.name) },
                                    onClick = {
                                        scope.launch { settingsRepo.setTheme(t) }
                                        themeMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(Space.xl))

                // Green tick completion criteria
                SettingsSectionLabel("Green tick requirements")
                Spacer(Modifier.height(Space.xs))
                Text(
                    text = "Checked fields must be filled for a student to show a green tick. Exclude any field you don't collect. If all are off, tapping Finish marks the student done.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = Space.xs)
                )
                Spacer(Modifier.height(Space.sm))
                AppCard {
                    SettingsSwitchRow(
                        title = "Mobile number",
                        subtitle = "Require mobile number for green tick",
                        checked = settings.completionCriteria.requireMobile,
                        onCheckedChange = { scope.launch { settingsRepo.setRequireMobile(it) } }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsSwitchRow(
                        title = "Email address",
                        subtitle = "Require email address for green tick",
                        checked = settings.completionCriteria.requireEmail,
                        onCheckedChange = { scope.launch { settingsRepo.setRequireEmail(it) } }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsSwitchRow(
                        title = "Photos",
                        subtitle = "Require at least 1 photo for green tick",
                        checked = settings.completionCriteria.requirePhotos,
                        onCheckedChange = { scope.launch { settingsRepo.setRequirePhotos(it) } }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsSwitchRow(
                        title = "Notes",
                        subtitle = "Require notes for green tick",
                        checked = settings.completionCriteria.requireNotes,
                        onCheckedChange = { scope.launch { settingsRepo.setRequireNotes(it) } }
                    )
                }

                Spacer(Modifier.height(Space.xl))

                // Recording flow
                SettingsSectionLabel("Recording flow")
                Spacer(Modifier.height(Space.sm))
                AppCard {
                    var autoAdvanceMenuExpanded by remember { mutableStateOf(false) }
                    val autoAdvanceLabel = if (!settings.autoAdvanceEnabled) {
                        "Off"
                    } else {
                        "${settings.autoAdvanceDelaySeconds}s"
                    }
                    val autoAdvanceSubtitle = if (!settings.autoAdvanceEnabled) {
                        "Stay on student after tapping Finish"
                    } else {
                        "Move to next not-done student after ${settings.autoAdvanceDelaySeconds} seconds"
                    }
                    Box {
                        SettingsSelectorRow(
                            title = "Auto-advance after Finish",
                            subtitle = autoAdvanceSubtitle,
                            valueLabel = autoAdvanceLabel,
                            onClick = { autoAdvanceMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = autoAdvanceMenuExpanded,
                            onDismissRequest = { autoAdvanceMenuExpanded = false }
                        ) {
                            listOf(
                                0 to "Off (stay here)",
                                2 to "2 seconds",
                                3 to "3 seconds",
                                5 to "5 seconds"
                            ).forEach { (sec, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        scope.launch {
                                            if (sec == 0) {
                                                settingsRepo.setAutoAdvanceEnabled(false)
                                            } else {
                                                settingsRepo.setAutoAdvanceEnabled(true)
                                                settingsRepo.setAutoAdvanceDelaySeconds(sec)
                                            }
                                        }
                                        autoAdvanceMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsSelectorRow(
                        title = "Email quick chips",
                        subtitle = settings.emailDomains.joinToString(", "),
                        valueLabel = "Edit",
                        onClick = { showEmailDomainsDialog = true }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsSwitchRow(
                        title = "Haptic feedback",
                        subtitle = "Vibrate on shutter, reorder, and finish",
                        checked = settings.hapticsEnabled,
                        onCheckedChange = { scope.launch { settingsRepo.setHaptics(it) } }
                    )
                }

                Spacer(Modifier.height(Space.xl))

                // Camera & Media
                SettingsSectionLabel("Camera and media")
                Spacer(Modifier.height(Space.sm))
                AppCard {
                    SettingsSwitchRow(
                        title = "Keep copies in phone Gallery",
                        subtitle = "Default for phone camera batch imports (when off, moves cleanly out of DCIM)",
                        checked = settings.keepGalleryOriginals,
                        onCheckedChange = { scope.launch { settingsRepo.setKeepGalleryOriginals(it) } }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    var flashMenuExpanded by remember { mutableStateOf(false) }
                    val flashLabel = when (settings.flashMode) {
                        "ON" -> "On"
                        "OFF" -> "Off"
                        else -> "Auto"
                    }
                    val flashSubtitle = when (settings.flashMode) {
                        "ON" -> "In-app camera flash always on"
                        "OFF" -> "In-app camera flash always off"
                        else -> "In-app camera flash automatic"
                    }
                    Box {
                        SettingsSelectorRow(
                            title = "Default flash",
                            subtitle = flashSubtitle,
                            valueLabel = flashLabel,
                            onClick = { flashMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = flashMenuExpanded,
                            onDismissRequest = { flashMenuExpanded = false }
                        ) {
                            listOf("AUTO" to "Auto", "ON" to "On", "OFF" to "Off").forEach { (code, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        scope.launch { settingsRepo.setFlashMode(code) }
                                        flashMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsSwitchRow(
                        title = "Volume keys as shutter",
                        subtitle = "Press Volume Up/Down to take photos or start/stop video in-app",
                        checked = settings.volumeShutter,
                        onCheckedChange = { scope.launch { settingsRepo.setVolumeShutter(it) } }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsSwitchRow(
                        title = "Faster shooting (in-app)",
                        subtitle = "Prioritize shutter speed over multi-frame processing",
                        checked = settings.fasterShooting,
                        onCheckedChange = { scope.launch { settingsRepo.setFasterShooting(it) } }
                    )

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    var qualityMenuExpanded by remember { mutableStateOf(false) }
                    val qualityLabel = "${settings.jpegQuality}%"
                    Box {
                        SettingsSelectorRow(
                            title = "In-app JPEG quality",
                            subtitle = "Compression quality for photos captured inside Record",
                            valueLabel = qualityLabel,
                            onClick = { qualityMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = qualityMenuExpanded,
                            onDismissRequest = { qualityMenuExpanded = false }
                        ) {
                            listOf(100 to "Maximum (100%)", 95 to "High (95%)", 85 to "Balanced (85%)").forEach { (q, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        scope.launch { settingsRepo.setJpegQuality(q) }
                                        qualityMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    var storageMenuExpanded by remember { mutableStateOf(false) }
                    val storageLabel = if (settings.lowStorageMb <= 0) "Off" else "${settings.lowStorageMb} MB"
                    Box {
                        SettingsSelectorRow(
                            title = "Low storage warning",
                            subtitle = "Warn before opening camera when free space drops below",
                            valueLabel = storageLabel,
                            onClick = { storageMenuExpanded = true }
                        )
                        DropdownMenu(
                            expanded = storageMenuExpanded,
                            onDismissRequest = { storageMenuExpanded = false }
                        ) {
                            listOf(0 to "Off", 100 to "100 MB", 200 to "200 MB", 500 to "500 MB").forEach { (mb, label) ->
                                DropdownMenuItem(
                                    text = { Text(label) },
                                    onClick = {
                                        scope.launch { settingsRepo.setLowStorageMb(mb) }
                                        storageMenuExpanded = false
                                    }
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(Space.xl))

                // About
                SettingsSectionLabel("About")
                Spacer(Modifier.height(Space.sm))
                AppCard {
                    SettingsInfoRow(
                        title = "Version",
                        subtitle = "1.0.0",
                        isTabular = true
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsInfoRow(
                        title = "List file",
                        subtitle = FileRepository.LIST_FILE.absolutePath,
                        onClick = { copyPath("list file", FileRepository.LIST_FILE.absolutePath) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsInfoRow(
                        title = "Student folders",
                        subtitle = FileRepository.DATA_DIR.absolutePath,
                        onClick = { copyPath("student folders", FileRepository.DATA_DIR.absolutePath) }
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant, thickness = Size.divider)
                    SettingsInfoRow(
                        title = "Miscellaneous folder",
                        subtitle = FileRepository.MISCELLANEOUS_DIR.absolutePath,
                        onClick = { copyPath("miscellaneous folder", FileRepository.MISCELLANEOUS_DIR.absolutePath) }
                    )
                }

                Spacer(Modifier.height(Space.md))

                AppOutlinedButton(
                    text = "Copy Record root path",
                    onClick = { copyPath("Record folder", FileRepository.ROOT_DIR.absolutePath) },
                    leadingPainter = painterResource(R.drawable.ic_folder_open),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(Modifier.height(Space.xl))

                // Danger zone
                SettingsSectionLabel("Danger zone", color = MaterialTheme.colorScheme.error)
                Spacer(Modifier.height(Space.sm))
                Surface(
                    shape = RoundedCornerShape(Radius.lg),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(Space.lg)) {
                        Text(
                            text = "Delete all app data",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(Space.xs))
                        Text(
                            text = "Removes all students, photos, videos, backups, and app preferences so you can cleanly uninstall Record.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                        Spacer(Modifier.height(Space.lg))
                        AppOutlinedButton(
                            text = "Delete all data",
                            onClick = onDeleteAllData,
                            leadingIcon = Icons.Rounded.Delete,
                            contentColor = MaterialTheme.colorScheme.error,
                            borderColor = MaterialTheme.colorScheme.error,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }

                Spacer(Modifier.height(Space.xl))
            }
        }
    }

    if (showEmailDomainsDialog) {
        EmailDomainsDialog(
            currentDomains = settings.emailDomains,
            onSave = { raw ->
                scope.launch { settingsRepo.setEmailDomains(raw) }
                showEmailDomainsDialog = false
            },
            onDismiss = { showEmailDomainsDialog = false }
        )
    }
}

@Composable
private fun EmailDomainsDialog(
    currentDomains: List<String>,
    onSave: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var rawText by remember(currentDomains) {
        mutableStateOf(currentDomains.joinToString(", "))
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(Radius.xxl),
        title = { Text("Email quick chips") },
        text = {
            Column {
                Text(
                    "Comma-separated domains shown as quick chips on the Email step.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(Space.md))
                AppTextField(
                    value = rawText,
                    onValueChange = { rawText = it },
                    label = "Domains",
                    placeholder = "@gmail.com, @school.edu",
                    singleLine = false,
                    minLines = 2,
                    maxLines = 4,
                    clearContentDescription = "Clear domains"
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(rawText) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SettingsSectionLabel(
    text: String,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant
) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        color = color,
        modifier = Modifier.padding(horizontal = Space.xs)
    )
}

@Composable
private fun SettingsSelectorRow(
    title: String,
    subtitle: String,
    valueLabel: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .heightIn(min = Size.listRowMinHeight)
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(Space.xs))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(Space.md))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = valueLabel,
                style = MaterialTheme.typography.labelLarge.tabular(),
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.width(Space.xs))
            Icon(
                imageVector = Icons.Rounded.KeyboardArrowDown,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(Size.iconSmall)
            )
        }
    }
}

@Composable
private fun SettingsInfoRow(
    title: String,
    subtitle: String,
    isTabular: Boolean = false,
    onClick: (() -> Unit)? = null
) {
    val rowMod = if (onClick != null) {
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = Space.lg, vertical = Space.md)
    } else {
        Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.md)
    }
    Column(modifier = rowMod) {
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(Space.xs))
        Text(
            text = subtitle,
            style = if (isTabular) MaterialTheme.typography.bodySmall.tabular() else MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .toggleable(
                value = checked,
                role = Role.Switch,
                onValueChange = onCheckedChange
            )
            .heightIn(min = Size.listRowMinHeight)
            .padding(horizontal = Space.lg, vertical = Space.md),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (subtitle != null) {
                Spacer(Modifier.height(Space.xs))
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.width(Space.md))
        Switch(checked = checked, onCheckedChange = null)
    }
}
