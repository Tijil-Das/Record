package com.record.app.ui.screens.settings

import android.content.Intent
import android.net.Uri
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
import com.record.app.data.FileRepository
import com.record.app.data.SettingsRepository
import com.record.app.ui.components.AppCard
import com.record.app.ui.components.AppOutlinedButton
import com.record.app.ui.components.AppTopBar
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.theme.AppTheme
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space
import com.record.app.ui.theme.tabular
import kotlinx.coroutines.launch

// Screen goal: Configure theme, camera defaults, haptics, inspect local storage paths, or erase all data.
// Primary action: Adjust a preference row, open folder path, or enter "Delete all data".
// Reading order: 1st Appearance & Camera controls, 2nd About & storage paths, 3rd Danger zone.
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

    val theme by settingsRepo.themeFlow.collectAsState(initial = AppTheme.System)
    val hapticsEnabled by settingsRepo.hapticsFlow.collectAsState(initial = true)
    val fasterShooting by settingsRepo.fasterShootingFlow.collectAsState(initial = false)
    val flashMode by settingsRepo.flashModeFlow.collectAsState(initial = "AUTO")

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
                            subtitle = theme.name,
                            valueLabel = theme.name,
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

                // Camera & Interaction
                SettingsSectionLabel("Camera and controls")
                Spacer(Modifier.height(Space.sm))
                AppCard {
                    var flashMenuExpanded by remember { mutableStateOf(false) }
                    val flashLabel = when (flashMode) {
                        "ON" -> "On"
                        "OFF" -> "Off"
                        else -> "Auto"
                    }
                    val flashSubtitle = when (flashMode) {
                        "ON" -> "Always on"
                        "OFF" -> "Always off"
                        else -> "Auto"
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

                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = Size.divider
                    )
                    SettingsSwitchRow(
                        title = "Faster shooting",
                        subtitle = "Prioritize shutter speed over maximum processing",
                        checked = fasterShooting,
                        onCheckedChange = { scope.launch { settingsRepo.setFasterShooting(it) } }
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = Size.divider
                    )
                    SettingsSwitchRow(
                        title = "Haptic feedback",
                        subtitle = "Vibrate on shutter, reorder, and finish",
                        checked = hapticsEnabled,
                        onCheckedChange = { scope.launch { settingsRepo.setHaptics(it) } }
                    )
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
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = Size.divider
                    )
                    SettingsInfoRow(
                        title = "List file",
                        subtitle = FileRepository.LIST_FILE.absolutePath
                    )
                    HorizontalDivider(
                        color = MaterialTheme.colorScheme.outlineVariant,
                        thickness = Size.divider
                    )
                    SettingsInfoRow(
                        title = "Student folders",
                        subtitle = FileRepository.DATA_DIR.absolutePath
                    )
                }

                Spacer(Modifier.height(Space.md))

                AppOutlinedButton(
                    text = "Open Record folder path",
                    onClick = {
                        val intent = Intent(Intent.ACTION_VIEW).apply {
                            setDataAndType(Uri.parse(FileRepository.ROOT_DIR.absolutePath), "resource/folder")
                        }
                        try {
                            context.startActivity(intent)
                        } catch (_: Exception) {
                            scope.launch {
                                snackbarHostState.showSnackbar("Path: ${FileRepository.ROOT_DIR.absolutePath}")
                            }
                        }
                    },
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
                            text = "Removes all students, photos, backups, and app preferences so you can cleanly uninstall Record.",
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
                style = MaterialTheme.typography.labelLarge,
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
    isTabular: Boolean = false
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = Space.lg, vertical = Space.md)
    ) {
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
