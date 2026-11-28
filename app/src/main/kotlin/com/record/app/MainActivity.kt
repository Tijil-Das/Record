package com.record.app

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.viewmodel.compose.viewModel
import com.record.app.data.FileRepository
import com.record.app.data.SettingsRepository
import com.record.app.ui.AppNavGraph
import com.record.app.ui.AppViewModel
import com.record.app.ui.StoragePermissionScreen
import com.record.app.ui.screens.camera.VolumeShutterDispatcher
import com.record.app.ui.theme.AppTheme
import com.record.app.ui.theme.RecordTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repo = FileRepository()
        val settingsRepo = SettingsRepository(applicationContext)

        setContent {
            val appViewModel: AppViewModel = viewModel(factory = AppViewModel.Factory(repo))
            val theme by settingsRepo.themeFlow.collectAsState(initial = AppTheme.System)
            val fasterShooting by settingsRepo.fasterShootingFlow.collectAsState(initial = false)
            val hapticsEnabled by settingsRepo.hapticsFlow.collectAsState(initial = true)
            val flashMode by settingsRepo.flashModeFlow.collectAsState(initial = "AUTO")
            val cameraLens by settingsRepo.cameraLensFlow.collectAsState(initial = "BACK")

            RecordTheme(appTheme = theme) {
                StoragePermissionScreen(
                    onPermissionNewlyGranted = {
                        appViewModel.initializeFirstRunStorage()
                    }
                ) {
                    LaunchedEffect(Unit) {
                        appViewModel.loadList()
                    }

                    AppNavGraph(
                        repo = repo,
                        settingsRepo = settingsRepo,
                        appViewModel = appViewModel,
                        fasterShooting = fasterShooting,
                        hapticsEnabled = hapticsEnabled,
                        defaultFlash = flashMode,
                        defaultLens = cameraLens
                    )
                }
            }
        }
    }

    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN) {
            val shutter = VolumeShutterDispatcher.onVolumeShutter
            if (shutter != null) {
                if (event?.repeatCount == 0) {
                    shutter()
                }
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }
}
