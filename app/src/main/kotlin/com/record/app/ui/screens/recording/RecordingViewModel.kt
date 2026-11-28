package com.record.app.ui.screens.recording

import android.content.Context
import com.record.app.data.FileRepository
import com.record.app.data.StudentData
import com.record.app.data.StudentReadResult
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

enum class RecordingStep { Mobile, Email, Photos, Notes }

data class RecordingState(
    val studentName: String = "",
    val mobile: String = "",
    val email: String = "",
    val notes: String = "",
    val photos: List<String> = emptyList(),
    val completed: Boolean = false,
    val createdAt: String = "",
    val updatedAt: String = "",
    val currentStep: RecordingStep = RecordingStep.Mobile,
    val isLoading: Boolean = true,
    val corruptWarning: String? = null
)

class RecordingViewModel(
    private val repo: FileRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
) {
    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var saveJob: Job? = null

    fun loadStudent(name: String) {
        scope.launch(Dispatchers.IO) {
            _state.update { it.copy(studentName = name, isLoading = true) }
            when (val result = repo.readStudent(name)) {
                is StudentReadResult.Success -> {
                    val data = result.data
                    val firstMissingStep = when {
                        data.mobile.isBlank() -> RecordingStep.Mobile
                        data.email.isBlank() -> RecordingStep.Email
                        result.photos.isEmpty() -> RecordingStep.Photos
                        else -> if (data.completed) RecordingStep.Mobile else RecordingStep.Notes
                    }
                    _state.update {
                        it.copy(
                            mobile = data.mobile,
                            email = data.email,
                            notes = data.notes,
                            photos = result.photos,
                            completed = data.completed,
                            createdAt = data.createdAt,
                            updatedAt = data.updatedAt,
                            currentStep = firstMissingStep,
                            isLoading = false,
                            corruptWarning = null
                        )
                    }
                }
                is StudentReadResult.Corrupted -> {
                    _state.update {
                        it.copy(
                            photos = result.photos,
                            isLoading = false,
                            corruptWarning = "Data was corrupted, backed up to ${result.backupPath}"
                        )
                    }
                }
                is StudentReadResult.NotFound -> {
                    _state.update {
                        it.copy(
                            photos = result.photos,
                            isLoading = false
                        )
                    }
                }
            }
        }
    }

    fun setMobile(mobile: String) = _state.update { it.copy(mobile = mobile) }
    fun setEmail(email: String) = _state.update { it.copy(email = email) }
    fun setNotes(notes: String) = _state.update { it.copy(notes = notes) }
    fun setStep(step: RecordingStep) = _state.update { it.copy(currentStep = step) }

    fun saveCurrentData(completed: Boolean = false) {
        saveJob?.cancel()
        saveJob = scope.launch(Dispatchers.IO) {
            val s = _state.value
            val photos = repo.scanPhotos(s.studentName)
            _state.update { it.copy(photos = photos) }
            val data = StudentData(
                name = s.studentName,
                mobile = s.mobile,
                email = s.email,
                notes = s.notes,
                photos = photos,
                completed = completed,
                createdAt = s.createdAt,
                updatedAt = ""
            )
            repo.saveStudent(data)
            if (completed) {
                _state.update { it.copy(completed = true, updatedAt = FileRepository.nowIso()) }
            }
        }
    }

    fun refreshPhotos() {
        scope.launch(Dispatchers.IO) {
            val photos = repo.scanPhotos(_state.value.studentName)
            _state.update { it.copy(photos = photos) }
        }
    }

    fun deletePhoto(photoName: String, onUndo: () -> Unit) {
        scope.launch(Dispatchers.IO) {
            val name = _state.value.studentName
            repo.deletePhoto(name, photoName)
            refreshPhotos()
        }
    }

    fun finish() {
        scope.launch(Dispatchers.IO) {
            val s = _state.value
            val photos = repo.scanPhotos(s.studentName)
            val data = StudentData(
                name = s.studentName,
                mobile = s.mobile,
                email = s.email,
                notes = s.notes,
                photos = photos,
                completed = true,
                createdAt = s.createdAt,
                updatedAt = ""
            )
            repo.saveStudent(data)
            _state.update { it.copy(completed = true, photos = photos) }
        }
    }

    fun waitForPendingWrites() = runBlocking { saveJob?.join() }
}
