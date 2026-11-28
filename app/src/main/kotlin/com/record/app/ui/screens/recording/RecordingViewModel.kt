package com.record.app.ui.screens.recording

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.record.app.data.CompletionCriteria
import com.record.app.data.FileRepository
import com.record.app.data.StudentData
import com.record.app.data.StudentReadResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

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
    val lastSavedDisplay: String = "",
    val currentStep: RecordingStep = RecordingStep.Mobile,
    val isLoading: Boolean = true,
    val corruptWarning: String? = null
)

class RecordingViewModel(
    private val repo: FileRepository
) : ViewModel() {

    private val _state = MutableStateFlow(RecordingState())
    val state: StateFlow<RecordingState> = _state.asStateFlow()

    private var saveJob: Job? = null
    private var loadedStudentName: String? = null

    fun loadStudent(name: String, criteria: CompletionCriteria = CompletionCriteria()) {
        if (loadedStudentName == name && !_state.value.isLoading) {
            refreshPhotos()
            return
        }
        loadedStudentName = name
        viewModelScope.launch(Dispatchers.IO) {
            _state.update { RecordingState(studentName = name, isLoading = true) }
            when (val result = repo.readStudent(name)) {
                is StudentReadResult.Success -> {
                    val data = result.data
                    val firstMissingStep = if (data.completed) {
                        RecordingStep.Mobile
                    } else {
                        firstIncompleteStep(
                            criteria = criteria,
                            mobile = data.mobile,
                            email = data.email,
                            photosCount = result.photos.size,
                            notes = data.notes
                        )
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
                            lastSavedDisplay = formatSavedTime(data.updatedAt),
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
                    val initialStep = if (result.photos.isNotEmpty()) {
                        RecordingStep.Photos
                    } else {
                        firstIncompleteStep(
                            criteria = criteria,
                            mobile = "",
                            email = "",
                            photosCount = 0,
                            notes = ""
                        )
                    }
                    _state.update {
                        it.copy(
                            photos = result.photos,
                            currentStep = initialStep,
                            isLoading = false
                        )
                    }
                }
            }
        }
    }

    companion object {
        fun firstIncompleteStep(
            criteria: CompletionCriteria,
            mobile: String,
            email: String,
            photosCount: Int,
            notes: String
        ): RecordingStep {
            return when {
                criteria.requireMobile && mobile.isBlank() -> RecordingStep.Mobile
                criteria.requireEmail && email.isBlank() -> RecordingStep.Email
                criteria.requirePhotos && photosCount == 0 -> RecordingStep.Photos
                criteria.requireNotes && notes.isBlank() -> RecordingStep.Notes
                else -> RecordingStep.Mobile
            }
        }
    }

    fun setMobile(mobile: String) = _state.update { it.copy(mobile = mobile) }
    fun setEmail(email: String) = _state.update { it.copy(email = email) }
    fun setNotes(notes: String) = _state.update { it.copy(notes = notes) }
    fun setStep(step: RecordingStep) = _state.update { it.copy(currentStep = step) }

    fun saveCurrentData(forceCompleted: Boolean? = null) {
        val current = _state.value
        if (current.studentName.isBlank() || current.isLoading) return
        saveJob?.cancel()
        saveJob = viewModelScope.launch(Dispatchers.IO) {
            val photos = repo.scanPhotos(current.studentName)
            val isCompleted = forceCompleted ?: current.completed
            val hasAnyInfo = current.mobile.isNotBlank() ||
                current.email.isNotBlank() ||
                current.notes.isNotBlank() ||
                photos.isNotEmpty() ||
                isCompleted ||
                FileRepository.studentFolder(current.studentName).exists()

            if (!hasAnyInfo) return@launch

            val nowIso = FileRepository.nowIso()
            val data = StudentData(
                name = current.studentName,
                mobile = current.mobile.trim(),
                email = current.email.trim(),
                notes = current.notes.trim(),
                photos = photos,
                completed = isCompleted,
                createdAt = current.createdAt.ifEmpty { nowIso },
                updatedAt = nowIso
            )
            repo.saveStudent(data)
            _state.update {
                it.copy(
                    photos = photos,
                    completed = isCompleted,
                    createdAt = data.createdAt,
                    updatedAt = nowIso,
                    lastSavedDisplay = formatSavedTime(nowIso)
                )
            }
        }
    }

    fun refreshPhotos() {
        val name = _state.value.studentName
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val photos = repo.scanPhotos(name)
            _state.update { it.copy(photos = photos) }
        }
    }

    fun deletePhotoWithBackup(photoName: String, cacheDir: File, onBackedUp: (File?) -> Unit) {
        val name = _state.value.studentName
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            val backup = repo.backupPhotoToCache(name, photoName, cacheDir)
            repo.deletePhoto(name, photoName)
            val photos = repo.scanPhotos(name)
            _state.update { it.copy(photos = photos) }
            if (FileRepository.studentFolder(name).exists()) {
                repo.ensureStudentJsonOnPhotoSaved(name)
            }
            launch(Dispatchers.Main) { onBackedUp(backup) }
        }
    }

    fun restorePhoto(photoName: String, backupFile: File) {
        val name = _state.value.studentName
        if (name.isBlank()) return
        viewModelScope.launch(Dispatchers.IO) {
            repo.restorePhotoFromCache(name, photoName, backupFile)
            val photos = repo.scanPhotos(name)
            _state.update { it.copy(photos = photos) }
            repo.ensureStudentJsonOnPhotoSaved(name)
        }
    }

    suspend fun finishAndSaveSync() {
        saveJob?.cancel()
        val s = _state.value
        if (s.studentName.isBlank()) return
        val photos = repo.scanPhotos(s.studentName)
        val nowIso = FileRepository.nowIso()
        val data = StudentData(
            name = s.studentName,
            mobile = s.mobile.trim(),
            email = s.email.trim(),
            notes = s.notes.trim(),
            photos = photos,
            completed = true,
            createdAt = s.createdAt.ifEmpty { nowIso },
            updatedAt = nowIso
        )
        repo.saveStudent(data)
        _state.update {
            it.copy(
                completed = true,
                photos = photos,
                createdAt = data.createdAt,
                updatedAt = nowIso,
                lastSavedDisplay = formatSavedTime(nowIso)
            )
        }
    }

    private fun formatSavedTime(iso: String): String {
        if (iso.isBlank()) return ""
        return try {
            val zdt = ZonedDateTime.parse(iso, DateTimeFormatter.ISO_OFFSET_DATE_TIME)
            zdt.format(DateTimeFormatter.ofPattern("HH:mm"))
        } catch (_: Exception) {
            ""
        }
    }

    class Factory(private val repo: FileRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return RecordingViewModel(repo) as T
        }
    }
}
