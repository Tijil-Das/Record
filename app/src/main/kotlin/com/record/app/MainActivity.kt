package com.record.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.record.app.data.FileRepository
import com.record.app.data.SettingsRepository
import com.record.app.ui.AppNavGraph
import com.record.app.ui.AppViewModel
import com.record.app.ui.StoragePermissionScreen
import com.record.app.ui.theme.AppTheme
import com.record.app.ui.theme.RecordTheme
import kotlinx.coroutines.flow.collectLatest

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val repo = FileRepository()
        val settingsRepo = SettingsRepository(applicationContext)
        val appViewModel = AppViewModel(repo)

        setContent {
            val theme by settingsRepo.themeFlow.collectAsState(initial = AppTheme.System)
            val fasterShooting by settingsRepo.fasterShootingFlow.collectAsState(initial = false)
            val flashMode by settingsRepo.flashModeFlow.collectAsState(initial = "AUTO")
            val cameraLens by settingsRepo.cameraLensFlow.collectAsState(initial = "BACK")

            RecordTheme(appTheme = theme) {
                StoragePermissionScreen {
                    // Once permission granted, initialize directories and load list
                    LaunchedEffect(Unit) {
                        repo.ensureDirectories()
                        appViewModel.loadList()
                    }

                    AppNavGraph(
                        repo = repo,
                        settingsRepo = settingsRepo,
                        appViewModel = appViewModel,
                        fasterShooting = fasterShooting,
                        defaultFlash = flashMode,
                        defaultLens = cameraLens
                    )
                }
            }
        }
    }
}
