package com.record.app.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.record.app.data.CompletionCriteria
import com.record.app.data.FileRepository
import com.record.app.data.ListReadResult
import com.record.app.data.SettingsRepository
import com.record.app.data.StudentEntry
import com.record.app.data.StudentFolderInfo
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.FolderNameSanitizer
import com.record.app.domain.NameNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StudentUiState(
    val name: String,
    val mobile: String = "",
    val email: String = "",
    val notes: String = "",
    val photos: List<String> = emptyList(),
    val completed: Boolean = false,
    val status: StudentStatus = StudentStatus.NotStarted,
    val createdAt: String = "",
    val updatedAt: String = ""
)

enum class StudentStatus { NotStarted, Partial, Done }

data class ListUiState(
    val students: List<StudentUiState> = emptyList(),
    val isLoading: Boolean = true,
    val isRefreshing: Boolean = false,
    val isInitialized: Boolean = true,
    val listCorrupted: Boolean = false,
    val corruptedBackupPath: String = "",
    val duplicatesRemovedCount: Int = 0,
    val orphanFolders: List<String> = emptyList(),
    val orphansDismissed: Boolean = false,
    val lastModified: Long = 0L,
    val error: String? = null,
    val errorDetails: String? = null
)

class AppViewModel(
    private val repo: FileRepository,
    private val settingsRepo: SettingsRepository
) : ViewModel() {

    private val _listState = MutableStateFlow(ListUiState())
    val listState: StateFlow<ListUiState> = _listState.asStateFlow()

    private var cachedLastModified = -1L
    private var cachedDataSignature = -1L
    private var completionCriteria = CompletionCriteria()

    init {
        viewModelScope.launch {
            settingsRepo.completionCriteriaFlow.collect { criteria ->
                completionCriteria = criteria
                _listState.update { state ->
                    if (state.students.isEmpty()) state
                    else state.copy(
                        students = state.students.map { student ->
                            student.copy(
                                status = computeStatus(
                                    mobile = student.mobile,
                                    email = student.email,
                                    photos = student.photos,
                                    notes = student.notes,
                                    completed = student.completed,
                                    hasFolder = student.createdAt.isNotEmpty() ||
                                        student.updatedAt.isNotEmpty() ||
                                        student.mobile.isNotEmpty() ||
                                        student.email.isNotEmpty() ||
                                        student.notes.isNotEmpty() ||
                                        student.photos.isNotEmpty() ||
                                        student.completed
                                )
                            )
                        }
                    )
                }
            }
        }
    }

    fun loadList(forceReload: Boolean = false, isPullToRefresh: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                if (!repo.isRootInitialized()) {
                    _listState.update {
                        it.copy(
                            students = emptyList(),
                            isLoading = false,
                            isRefreshing = false,
                            isInitialized = false,
                            listCorrupted = false
                        )
                    }
                    return@launch
                }

                val newLastModified = repo.getListLastModified()
                val newDataSig = repo.getDataDirSignature()
                if (!forceReload &&
                    newLastModified == cachedLastModified &&
                    newDataSig == cachedDataSignature &&
                    cachedLastModified >= 0L
                ) {
                    return@launch
                }

                _listState.update {
                    it.copy(
                        isLoading = !isPullToRefresh && it.students.isEmpty(),
                        isRefreshing = isPullToRefresh,
                        isInitialized = true,
                        error = null,
                        errorDetails = null
                    )
                }
                repo.ensureDirectories()

                when (val result = repo.readList()) {
                    is ListReadResult.Success -> {
                        val folderInfos = repo.scanAllStudentFolders()
                        val students = buildStudentUiStates(result.students, folderInfos)
                        val orphans = findOrphans(result.students, folderInfos)
                        cachedLastModified = repo.getListLastModified()
                        cachedDataSignature = repo.getDataDirSignature()
                        _listState.update {
                            it.copy(
                                students = students,
                                isLoading = false,
                                isRefreshing = false,
                                isInitialized = true,
                                listCorrupted = false,
                                duplicatesRemovedCount = result.duplicatesRemoved,
                                orphanFolders = orphans,
                                orphansDismissed = if (orphans.isEmpty()) false else it.orphansDismissed,
                                lastModified = cachedLastModified
                            )
                        }
                    }
                    is ListReadResult.Corrupted -> {
                        _listState.update {
                            it.copy(
                                isLoading = false,
                                isRefreshing = false,
                                isInitialized = true,
                                listCorrupted = true,
                                corruptedBackupPath = result.backupPath
                            )
                        }
                    }
                    is ListReadResult.Empty -> {
                        val folderInfos = repo.scanAllStudentFolders()
                        val orphans = findOrphans(emptyList(), folderInfos)
                        cachedLastModified = repo.getListLastModified()
                        cachedDataSignature = repo.getDataDirSignature()
                        _listState.update {
                            it.copy(
                                students = emptyList(),
                                isLoading = false,
                                isRefreshing = false,
                                isInitialized = true,
                                listCorrupted = false,
                                orphanFolders = orphans
                            )
                        }
                    }
                }
            } catch (e: Exception) {
                _listState.update {
                    it.copy(
                        isLoading = false,
                        isRefreshing = false,
                        error = "Could not read files from storage.",
                        errorDetails = e.stackTraceToString()
                    )
                }
            }
        }
    }

    fun initializeFirstRunStorage() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.ensureDirectories()
            _listState.update { it.copy(isInitialized = true) }
            loadList(forceReload = true)
        }
    }

    fun consumeDuplicatesNotice() {
        _listState.update { it.copy(duplicatesRemovedCount = 0) }
    }

    fun dismissOrphans() {
        _listState.update { it.copy(orphansDismissed = true) }
    }

    fun clearError() {
        _listState.update { it.copy(error = null, errorDetails = null) }
    }

    private fun computeStatus(
        mobile: String,
        email: String,
        photos: List<String>,
        notes: String,
        completed: Boolean,
        hasFolder: Boolean
    ): StudentStatus {
        return when {
            completionCriteria.isStudentDone(mobile, email, photos.size, notes, completed) -> StudentStatus.Done
            hasFolder || photos.isNotEmpty() || mobile.isNotBlank() || email.isNotBlank() || notes.isNotBlank() -> StudentStatus.Partial
            else -> StudentStatus.NotStarted
        }
    }

    private fun buildStudentUiStates(
        entries: List<StudentEntry>,
        folderInfos: List<StudentFolderInfo>
    ): List<StudentUiState> {
        val folderMap = folderInfos.associateBy {
            FolderNameSanitizer.normalizeForComparison(
                it.studentData?.name ?: it.folderName
            )
        }

        return entries.map { entry ->
            val key = FolderNameSanitizer.normalizeForComparison(entry.name)
            val folderInfo = folderMap[key]
            if (folderInfo == null) {
                StudentUiState(name = entry.name, status = StudentStatus.NotStarted)
            } else {
                val data = folderInfo.studentData
                val photos = folderInfo.photos
                val mobile = data?.mobile ?: ""
                val email = data?.email ?: ""
                val notes = data?.notes ?: ""
                val completed = data?.completed ?: false
                val status = computeStatus(
                    mobile = mobile,
                    email = email,
                    photos = photos,
                    notes = notes,
                    completed = completed,
                    hasFolder = data != null
                )
                StudentUiState(
                    name = entry.name,
                    mobile = mobile,
                    email = email,
                    notes = notes,
                    photos = photos,
                    completed = completed,
                    status = status,
                    createdAt = data?.createdAt ?: "",
                    updatedAt = data?.updatedAt ?: ""
                )
            }
        }
    }

    private fun findOrphans(
        entries: List<StudentEntry>,
        folderInfos: List<StudentFolderInfo>
    ): List<String> {
        val normalizedNames = entries.map {
            FolderNameSanitizer.normalizeForComparison(it.name)
        }.toSet()

        return folderInfos.filter { folderInfo ->
            val folderKey = FolderNameSanitizer.normalizeForComparison(
                folderInfo.studentData?.name ?: folderInfo.folderName
            )
            folderKey !in normalizedNames
        }.map { it.studentData?.name ?: it.folderName }
    }

    fun addStudents(names: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            repo.ensureDirectories()
            val current = _listState.value.students.map { it.name }.toMutableList()
            val added = mutableListOf<String>()
            for (raw in names) {
                val display = NameNormalizer.normalizeForDisplay(raw)
                if (display.isBlank() || display.length > 80 || display.equals("Miscellaneous", ignoreCase = true)) continue
                val combined = current + added
                if (!DuplicateChecker.isDuplicate(display, combined) &&
                    !DuplicateChecker.wouldCollideFolder(display, combined)
                ) {
                    added.add(display)
                }
            }
            val updated = current + added
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
    }

    fun addStudent(name: String): AddStudentResult {
        val displayName = NameNormalizer.normalizeForDisplay(name)
        if (displayName.isBlank()) return AddStudentResult.Empty
        if (displayName.length > 80) return AddStudentResult.TooLong
        if (displayName.equals("Miscellaneous", ignoreCase = true)) {
            return AddStudentResult.Duplicate("Miscellaneous (reserved folder)")
        }
        val current = _listState.value.students.map { it.name }
        val existing = DuplicateChecker.findExact(displayName, current)
        if (existing != null) return AddStudentResult.Duplicate(existing)
        if (DuplicateChecker.wouldCollideFolder(displayName, current)) {
            val collider = current.first {
                FolderNameSanitizer.normalizeForComparison(it) ==
                    FolderNameSanitizer.normalizeForComparison(displayName)
            }
            return AddStudentResult.Duplicate(collider)
        }

        _listState.update { state ->
            state.copy(
                isInitialized = true,
                students = state.students + StudentUiState(name = displayName)
            )
        }
        viewModelScope.launch(Dispatchers.IO) {
            repo.ensureDirectories()
            val updated = current + displayName
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
        return AddStudentResult.Success
    }

    fun insertStudentAt(name: String, index: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _listState.value.students.map { it.name }.toMutableList()
            if (!DuplicateChecker.isDuplicate(name, current)) {
                val safeIndex = index.coerceIn(0, current.size)
                current.add(safeIndex, name)
                repo.saveList(current.map { StudentEntry(it) })
                loadList(forceReload = true)
            }
        }
    }

    fun renameStudent(oldName: String, newName: String): AddStudentResult {
        val displayName = NameNormalizer.normalizeForDisplay(newName)
        if (displayName.isBlank()) return AddStudentResult.Empty
        if (displayName.length > 80) return AddStudentResult.TooLong
        if (displayName.equals("Miscellaneous", ignoreCase = true)) {
            return AddStudentResult.Duplicate("Miscellaneous (reserved folder)")
        }
        val current = _listState.value.students.map { it.name }
        val others = current.filter { NameNormalizer.normalize(it) != NameNormalizer.normalize(oldName) }
        val existing = DuplicateChecker.findExact(displayName, others)
        if (existing != null) return AddStudentResult.Duplicate(existing)
        if (DuplicateChecker.wouldCollideFolder(displayName, others)) {
            val collider = others.first {
                FolderNameSanitizer.normalizeForComparison(it) ==
                    FolderNameSanitizer.normalizeForComparison(displayName)
            }
            return AddStudentResult.Duplicate(collider)
        }

        viewModelScope.launch(Dispatchers.IO) {
            val renamed = repo.renameStudent(oldName, displayName)
            if (!renamed) {
                _listState.update {
                    it.copy(error = "Could not rename folder for $oldName — target folder already exists.")
                }
                return@launch
            }
            val updated = current.map {
                if (NameNormalizer.normalize(it) == NameNormalizer.normalize(oldName)) displayName else it
            }
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
        return AddStudentResult.Success
    }

    fun deleteStudent(name: String, deleteData: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            if (deleteData) repo.deleteStudentData(name)
            val current = _listState.value.students.map { it.name }
            val updated = current.filter { NameNormalizer.normalize(it) != NameNormalizer.normalize(name) }
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
    }

    fun reorderStudents(newOrder: List<StudentUiState>) {
        _listState.update { it.copy(students = newOrder) }
        viewModelScope.launch(Dispatchers.IO) {
            repo.saveList(newOrder.map { StudentEntry(it.name) })
            cachedLastModified = repo.getListLastModified()
        }
    }

    fun appendOrphans(orphanNames: List<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = _listState.value.students.map { it.name }
            val toAdd = orphanNames.filter { candidate ->
                !DuplicateChecker.isDuplicate(candidate, current)
            }
            val updated = current + toAdd
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
    }

    fun startFresh() {
        viewModelScope.launch(Dispatchers.IO) {
            repo.ensureDirectories()
            repo.saveList(emptyList())
            loadList(forceReload = true)
        }
    }

    fun firstNotDone(): StudentUiState? {
        return _listState.value.students.firstOrNull { it.status != StudentStatus.Done }
    }

    fun nextNotDone(afterName: String): StudentUiState? {
        val students = _listState.value.students
        val idx = students.indexOfFirst { NameNormalizer.normalize(it.name) == NameNormalizer.normalize(afterName) }
        if (idx < 0) return firstNotDone()
        return students.drop(idx + 1).firstOrNull { it.status != StudentStatus.Done }
            ?: students.take(idx).firstOrNull { it.status != StudentStatus.Done }
    }

    fun getStudentIndex(name: String): Int {
        return _listState.value.students.indexOfFirst {
            NameNormalizer.normalize(it.name) == NameNormalizer.normalize(name)
        }
    }

    fun duplicateMobileOwner(mobile: String, excludeName: String): String? {
        val clean = mobile.filter { it.isDigit() }
        if (clean.length < 7) return null
        return _listState.value.students.firstOrNull { student ->
            NameNormalizer.normalize(student.name) != NameNormalizer.normalize(excludeName) &&
                student.mobile.filter { it.isDigit() } == clean
        }?.name
    }

    fun duplicateEmailOwner(email: String, excludeName: String): String? {
        val clean = email.trim().lowercase()
        if (clean.isEmpty() || !clean.contains("@")) return null
        return _listState.value.students.firstOrNull { student ->
            NameNormalizer.normalize(student.name) != NameNormalizer.normalize(excludeName) &&
                student.email.trim().lowercase() == clean
        }?.name
    }

    fun refreshStudent(name: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val folderInfos = repo.scanAllStudentFolders()
            cachedDataSignature = repo.getDataDirSignature()
            val current = _listState.value.students
            val updatedList = current.map { student ->
                if (NameNormalizer.normalize(student.name) == NameNormalizer.normalize(name)) {
                    val folderKey = FolderNameSanitizer.normalizeForComparison(name)
                    val folderInfo = folderInfos.find {
                        FolderNameSanitizer.normalizeForComparison(it.studentData?.name ?: it.folderName) == folderKey
                    }
                    if (folderInfo != null) {
                        val data = folderInfo.studentData
                        val photos = folderInfo.photos
                        val mobile = data?.mobile ?: student.mobile
                        val email = data?.email ?: student.email
                        val notes = data?.notes ?: student.notes
                        val completed = data?.completed ?: student.completed
                        val status = computeStatus(
                            mobile = mobile,
                            email = email,
                            photos = photos,
                            notes = notes,
                            completed = completed,
                            hasFolder = data != null
                        )
                        student.copy(
                            mobile = mobile,
                            email = email,
                            notes = notes,
                            photos = photos,
                            completed = completed,
                            status = status,
                            createdAt = data?.createdAt ?: student.createdAt,
                            updatedAt = data?.updatedAt ?: student.updatedAt
                        )
                    } else student
                } else student
            }
            _listState.update { it.copy(students = updatedList) }
        }
    }

    class Factory(
        private val repo: FileRepository,
        private val settingsRepo: SettingsRepository
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            return AppViewModel(repo, settingsRepo) as T
        }
    }
}

sealed class AddStudentResult {
    object Success : AddStudentResult()
    object Empty : AddStudentResult()
    object TooLong : AddStudentResult()
    data class Duplicate(val existingName: String) : AddStudentResult()
}
