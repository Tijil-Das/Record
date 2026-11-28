package com.record.app.ui

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.record.app.R
import com.record.app.ui.components.AppPrimaryButton
import com.record.app.ui.components.ResponsiveContainer
import com.record.app.ui.theme.Radius
import com.record.app.ui.theme.Size
import com.record.app.ui.theme.Space

// Screen goal: Explain why Record stores plain files in shared storage and prompt for permission.
// Primary action: Single bottom-anchored grant permission CTA ("Allow all files access" / "Allow storage access").
// Reading order: 1st Storage access title, 2nd rationale & folder path, 3rd grant permission button.
@Composable
fun StoragePermissionScreen(
    onPermissionNewlyGranted: () -> Unit,
    onPermissionGranted: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var hasPermission by remember {
        mutableStateOf(checkStoragePermission(context))
    }
    var hadPermissionInitially by remember {
        mutableStateOf(hasPermission)
    }

    // Re-check when returning from Settings
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                val nowHas = checkStoragePermission(context)
                if (nowHas && !hasPermission) {
                    hasPermission = true
                    onPermissionNewlyGranted()
                } else {
                    hasPermission = nowHas
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // For Android 11+ MANAGE_EXTERNAL_STORAGE
    val manageStorageLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val nowHas = checkStoragePermission(context)
        if (nowHas && !hadPermissionInitially) {
            onPermissionNewlyGranted()
        }
        hasPermission = nowHas
    }

    // For Android 8-10 READ/WRITE runtime
    val runtimePermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val nowHas = results.values.all { it } || checkStoragePermission(context)
        if (nowHas && !hadPermissionInitially) {
            onPermissionNewlyGranted()
        }
        hasPermission = nowHas
    }

    if (hasPermission) {
        onPermissionGranted()
    } else {
        PermissionRationaleContent(
            onGrantClick = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    val intent = Intent(
                        Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION,
                        Uri.parse("package:${context.packageName}")
                    )
                    manageStorageLauncher.launch(intent)
                } else {
                    runtimePermissionLauncher.launch(
                        arrayOf(
                            android.Manifest.permission.READ_EXTERNAL_STORAGE,
                            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
                        )
                    )
                }
            }
        )
    }
}

fun checkStoragePermission(context: android.content.Context): Boolean {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
        Environment.isExternalStorageManager()
    } else {
        androidx.core.content.ContextCompat.checkSelfPermission(
            context,
            android.Manifest.permission.WRITE_EXTERNAL_STORAGE
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
    }
}

@Composable
private fun PermissionRationaleContent(onGrantClick: () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            val minHeight = maxHeight
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .heightIn(min = minHeight)
                    .padding(horizontal = Space.xl, vertical = Space.xl),
                verticalArrangement = Arrangement.SpaceBetween,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Spacer(Modifier.height(Space.lg))

                ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Icon(
                            painter = painterResource(R.drawable.ic_folder_open),
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(Size.iconHero)
                        )
                        Spacer(Modifier.height(Space.lg))
                        Text(
                            text = "Storage access",
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.onBackground,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(Space.md))
                        Text(
                            text = "Record saves your list and student photos directly as plain files on your phone. " +
                                "Everything stays offline and is easy to move between phones.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(Space.lg))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerLow,
                            shape = RoundedCornerShape(Radius.sm)
                        ) {
                            Text(
                                text = "/storage/emulated/0/Record/",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = Space.md, vertical = Space.sm)
                            )
                        }
                    }
                }

                ResponsiveContainer(maxWidth = Size.maxContentWidth) {
                    AppPrimaryButton(
                        text = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R)
                            "Allow all files access" else "Allow storage access",
                        onClick = onGrantClick,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = Space.xl)
                    )
                }
            }
        }
    }
}
