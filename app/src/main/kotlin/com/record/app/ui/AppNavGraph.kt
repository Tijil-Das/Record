package com.record.app.ui

import androidx.compose.runtime.*
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.record.app.data.FileRepository
import com.record.app.data.SettingsRepository
import com.record.app.ui.screens.camera.CameraScreen
import com.record.app.ui.screens.home.HomeScreen
import com.record.app.ui.screens.list.EditListScreen
import com.record.app.ui.screens.list.OnboardingScreen
import com.record.app.ui.screens.list.StudentListScreen
import com.record.app.ui.screens.recording.RecordingFlowScreen
import com.record.app.ui.screens.settings.DeleteAllDataScreen
import com.record.app.ui.screens.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val ONBOARDING = "onboarding"
    const val STUDENT_LIST = "studentList"
    const val EDIT_LIST = "editList"
    const val RECORDING = "recording/{name}"
    const val CAMERA = "camera/{name}"
    const val SETTINGS = "settings"
    const val DELETE_DATA = "deleteData"

    fun recording(name: String) = "recording/${java.net.URLEncoder.encode(name, "UTF-8")}"
    fun camera(name: String) = "camera/${java.net.URLEncoder.encode(name, "UTF-8")}"
}

@Composable
fun AppNavGraph(
    repo: FileRepository,
    settingsRepo: SettingsRepository,
    appViewModel: AppViewModel,
    fasterShooting: Boolean,
    defaultFlash: String,
    defaultLens: String
) {
    val navController = rememberNavController()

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
                onSettings = { navController.navigate(Routes.SETTINGS) },
                onCreateList = { navController.navigate(Routes.ONBOARDING) }
            )
        }

        composable(Routes.ONBOARDING) {
            OnboardingScreen(
                viewModel = appViewModel,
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
                onStudentClick = { name ->
                    navController.navigate(Routes.recording(name))
                },
                onAddStudent = { navController.navigate(Routes.EDIT_LIST) },
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.EDIT_LIST) {
            EditListScreen(
                viewModel = appViewModel,
                onBack = { navController.popBackStack() }
            )
        }

        composable(Routes.RECORDING) { backStackEntry ->
            val encodedName = backStackEntry.arguments?.getString("name") ?: ""
            val name = java.net.URLDecoder.decode(encodedName, "UTF-8")
            val index = appViewModel.getStudentIndex(name)
            val total = appViewModel.listState.value.students.size

            RecordingFlowScreen(
                studentName = name,
                studentIndex = index,
                totalStudents = total,
                appViewModel = appViewModel,
                onBack = { navController.popBackStack() },
                onFinish = { nextName ->
                    appViewModel.refreshStudent(name)
                    if (nextName != null) {
                        navController.navigate(Routes.recording(nextName)) {
                            popUpTo(Routes.HOME)
                        }
                    } else {
                        navController.navigate(Routes.HOME) {
                            popUpTo(Routes.HOME) { inclusive = true }
                        }
                    }
                },
                onOpenCamera = { studentName ->
                    navController.navigate(Routes.camera(studentName))
                }
            )
        }

        composable(Routes.CAMERA) { backStackEntry ->
            val encodedName = backStackEntry.arguments?.getString("name") ?: ""
            val name = java.net.URLDecoder.decode(encodedName, "UTF-8")

            CameraScreen(
                studentName = name,
                fasterShooting = fasterShooting,
                defaultFlash = defaultFlash,
                defaultLens = defaultLens,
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
                settingsRepo = settingsRepo,
                onDeleted = {
                    // After delete, pop everything and restart
                    navController.navigate(Routes.HOME) {
                        popUpTo(0) { inclusive = true }
                    }
                },
                onBack = { navController.popBackStack() }
            )
        }
    }
}
