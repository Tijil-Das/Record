package com.record.app.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.record.app.data.AppSettings
import com.record.app.data.FileRepository
import com.record.app.data.SettingsRepository
import com.record.app.data.StockCameraBatchManager
import com.record.app.ui.screens.camera.CameraScreen
import com.record.app.ui.screens.home.HomeScreen
import com.record.app.ui.screens.list.EditListScreen
import com.record.app.ui.screens.list.OnboardingScreen
import com.record.app.ui.screens.list.StudentListScreen
import com.record.app.ui.screens.misc.MiscellaneousScreen
import com.record.app.ui.screens.recording.RecordingFlowScreen
import com.record.app.ui.screens.settings.DeleteAllDataScreen
import com.record.app.ui.screens.settings.SettingsScreen
import java.net.URLDecoder
import java.net.URLEncoder
import kotlinx.coroutines.launch

object Routes {
    const val HOME = "home"
    const val ONBOARDING = "onboarding"
    const val STUDENT_LIST = "studentList"
    const val EDIT_LIST = "editList"
    const val RECORDING = "recording/{name}"
    const val CAMERA = "camera/{name}"
    const val MISCELLANEOUS = "miscellaneous"
    const val MISC_CAMERA = "miscCamera"
    const val SETTINGS = "settings"
    const val DELETE_DATA = "deleteData"

    fun recording(name: String) = "recording/${URLEncoder.encode(name, "UTF-8")}"
    fun camera(name: String) = "camera/${URLEncoder.encode(name, "UTF-8")}"
}

@Composable
fun AppNavGraph(
    repo: FileRepository,
    settingsRepo: SettingsRepository,
    appViewModel: AppViewModel,
    settings: AppSettings
) {
    val navController = rememberNavController()
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val batchManager = remember(context) { StockCameraBatchManager(context.applicationContext) }

    // If Android killed our process while the stock camera app was open, restore the target screen cleanly
    LaunchedEffect(Unit) {
        val pendingSession = batchManager.getActiveSession()
        if (pendingSession != null) {
            if (pendingSession.targetType == StockCameraBatchManager.TARGET_MISC) {
                navController.navigate(Routes.MISCELLANEOUS) {
                    launchSingleTop = true
                }
            } else if (pendingSession.targetType == StockCameraBatchManager.TARGET_STUDENT &&
                pendingSession.targetName.isNotBlank()
            ) {
                navController.navigate(Routes.recording(pendingSession.targetName)) {
                    launchSingleTop = true
                }
            }
        }
    }

    NavHost(navController = navController, startDestination = Routes.HOME) {

        composable(Routes.HOME) {
            HomeScreen(
                viewModel = appViewModel,
                onStartRecording = { name ->
                    navController.navigate(Routes.recording(name))
                },
                onEditList = {
                    if (appViewModel.listState.value.students.isEmpty()) {
                        navController.navigate(Routes.ONBOARDING)
                    } else {
                        navController.navigate(Routes.EDIT_LIST)
                    }
                },
                onStudentList = { navController.navigate(Routes.STUDENT_LIST) },
                onMiscellaneous = { navController.navigate(Routes.MISCELLANEOUS) },
                onSettings = { navController.navigate(Routes.SETTINGS) },
                onCreateList = { navController.navigate(Routes.ONBOARDING) }
            )
        }

        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                viewModel = appViewModel,
                onBack = { navController.popBackStack() },
                onListReady = {
                    navController.navigate(Routes.HOME) {
                        popUpTo(Routes.ONBOARDING) { inclusive = true }
                    }
                }
            )
        }

        composable(Routes.STUDENT_LIST) {
            StudentListScreen(
                viewModel = appViewModel,
                hapticsEnabled = settings.hapticsEnabled,
                onStudentClick = { name ->
                    navController.navigate(Routes.recording(name))
                },
                onEditList = { navController.navigate(Routes.EDIT_LIST) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.EDIT_LIST) {
            EditListScreen(
                viewModel = appViewModel,
                hapticsEnabled = settings.hapticsEnabled,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.MISCELLANEOUS) {
            MiscellaneousScreen(
                repo = repo,
                defaultKeepGalleryOriginals = settings.keepGalleryOriginals,
                onOpenBatchCamera = { navController.navigate(Routes.MISC_CAMERA) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.MISC_CAMERA) {
            CameraScreen(
                studentName = "Miscellaneous",
                isMiscellaneous = true,
                fasterShooting = settings.fasterShooting,
                hapticsEnabled = settings.hapticsEnabled,
                defaultFlash = settings.flashMode,
                defaultLens = settings.cameraLens,
                volumeShutterEnabled = settings.volumeShutter,
                jpegQuality = settings.jpegQuality,
                lowStorageMb = settings.lowStorageMb,
                onFlashChanged = { flash ->
                    scope.launch { settingsRepo.setFlashMode(flash) }
                },
                onLensChanged = { lens ->
                    scope.launch { settingsRepo.setCameraLens(lens) }
                },
                onDone = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.RECORDING) { backStackEntry ->
            val encodedName = backStackEntry.arguments?.getString("name") ?: ""
            val name = URLDecoder.decode(encodedName, "UTF-8")
            val listState by appViewModel.listState.collectAsState()
            val index = appViewModel.getStudentIndex(name).coerceAtLeast(0)
            val total = listState.students.size.coerceAtLeast(1)

            RecordingFlowScreen(
                studentName = name,
                studentIndex = index,
                totalStudents = total,
                appViewModel = appViewModel,
                hapticsEnabled = settings.hapticsEnabled,
                completionCriteria = settings.completionCriteria,
                autoAdvanceEnabled = settings.autoAdvanceEnabled,
                autoAdvanceDelaySeconds = settings.autoAdvanceDelaySeconds,
                emailDomains = settings.emailDomains,
                lowStorageMb = settings.lowStorageMb,
                defaultKeepGalleryOriginals = settings.keepGalleryOriginals,
                onBack = { navController.popBackStack() },
                onJumpToStudent = { target ->
                    navController.navigate(Routes.recording(target)) {
                        popUpTo(Routes.HOME)
                    }
                },
                onGoToList = {
                    navController.navigate(Routes.STUDENT_LIST) {
                        popUpTo(Routes.HOME)
                    }
                },
                onFinishNext = { nextName ->
                    navController.navigate(Routes.recording(nextName)) {
                        popUpTo(Routes.HOME)
                    }
                },
                onOpenCamera = { studentName ->
                    navController.navigate(Routes.camera(studentName))
                }
            )
        }

        composable(Routes.CAMERA) { backStackEntry ->
            val encodedName = backStackEntry.arguments?.getString("name") ?: ""
            val name = URLDecoder.decode(encodedName, "UTF-8")

            CameraScreen(
                studentName = name,
                isMiscellaneous = false,
                fasterShooting = settings.fasterShooting,
                hapticsEnabled = settings.hapticsEnabled,
                defaultFlash = settings.flashMode,
                defaultLens = settings.cameraLens,
                volumeShutterEnabled = settings.volumeShutter,
                jpegQuality = settings.jpegQuality,
                lowStorageMb = settings.lowStorageMb,
                onFlashChanged = { flash ->
                    scope.launch { settingsRepo.setFlashMode(flash) }
                },
                onLensChanged = { lens ->
                    scope.launch { settingsRepo.setCameraLens(lens) }
                },
                onDone = { navController.popBackStack() },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.SETTINGS) {
            SettingsScreen(
                settingsRepo = settingsRepo,
                onBack = { navController.popBackStack() },
                onDeleteAllData = { navController.navigate(Routes.DELETE_DATA) }
            )
        }

        composable(Routes.DELETE_DATA) {
            DeleteAllDataScreen(
                repo = repo,
                onBack = { navController.popBackStack() }
            )
        }
    }
}
