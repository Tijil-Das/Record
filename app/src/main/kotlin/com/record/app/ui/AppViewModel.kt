package com.record.app.ui

import com.record.app.data.FileRepository
import com.record.app.data.ListReadResult
import com.record.app.data.StudentData
import com.record.app.data.StudentEntry
import com.record.app.data.StudentFolderInfo
import com.record.app.data.StudentReadResult
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.FolderNameSanitizer
import com.record.app.domain.NameNormalizer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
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
    val listCorrupted: Boolean = false,
    val corruptedBackupPath: String = "",
    val duplicatesRemovedCount: Int = 0,
    val orphanFolders: List<String> = emptyList(),
    val lastModified: Long = 0L,
    val error: String? = null
)

class AppViewModel(
    private val repo: FileRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
) {
    private val _listState = MutableStateFlow(ListUiState())
    val listState: StateFlow<ListUiState> = _listState.asStateFlow()

    private var cachedLastModified = 0L

    fun loadList(forceReload: Boolean = false) {
        scope.launch(Dispatchers.IO) {
            val newLastModified = repo.getListLastModified()
            if (!forceReload && newLastModified == cachedLastModified && _listState.value.students.isNotEmpty()) return@launch

            _listState.update { it.copy(isLoading = true) }
            repo.ensureDirectories()

            when (val result = repo.readList()) {
                is ListReadResult.Success -> {
                    val folderInfos = repo.scanAllStudentFolders()
                    val students = buildStudentUiStates(result.students, folderInfos)
                    val orphans = findOrphans(result.students, folderInfos)
                    cachedLastModified = repo.getListLastModified()
                    _listState.update {
                        it.copy(
                            students = students,
                            isLoading = false,
                            listCorrupted = false,
                            duplicatesRemovedCount = result.duplicatesRemoved,
                            orphanFolders = orphans,
                            lastModified = cachedLastModified
                        )
                    }
                }
                is ListReadResult.Corrupted -> {
                    _listState.update {
                        it.copy(
                            isLoading = false,
                            listCorrupted = true,
                            corruptedBackupPath = result.backupPath
                        )
                    }
                }
                is ListReadResult.Empty -> {
                    _listState.update {
                        it.copy(students = emptyList(), isLoading = false, listCorrupted = false)
                    }
                }
            }
        }
    }

    private suspend fun buildStudentUiStates(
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
                val status = when {
                    data?.completed == true -> StudentStatus.Done
                    data != null || photos.isNotEmpty() -> StudentStatus.Partial
                    else -> StudentStatus.NotStarted
                }
                StudentUiState(
                    name = entry.name,
                    mobile = data?.mobile ?: "",
                    email = data?.email ?: "",
                    notes = data?.notes ?: "",
                    photos = photos,
                    completed = data?.completed ?: false,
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
        scope.launch(Dispatchers.IO) {
            val current = _listState.value.students.map { it.name }
            val newNames = names.map { NameNormalizer.normalizeForDisplay(it) }
                .filter { it.isNotBlank() }
                .filter { candidate ->
                    !DuplicateChecker.isDuplicate(candidate, current)
                }
            val updated = current + newNames
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
    }

    fun addStudent(name: String): AddStudentResult {
        val displayName = NameNormalizer.normalizeForDisplay(name)
        if (displayName.isBlank()) return AddStudentResult.Empty
        if (displayName.length > 80) return AddStudentResult.TooLong
        val current = _listState.value.students.map { it.name }
        val existing = DuplicateChecker.findExact(displayName, current)
        if (existing != null) return AddStudentResult.Duplicate(existing)

        scope.launch(Dispatchers.IO) {
            val updated = current + displayName
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
        return AddStudentResult.Success
    }

    fun renameStudent(oldName: String, newName: String): AddStudentResult {
        val displayName = NameNormalizer.normalizeForDisplay(newName)
        if (displayName.isBlank()) return AddStudentResult.Empty
        if (displayName.length > 80) return AddStudentResult.TooLong
        val current = _listState.value.students.map { it.name }
        val others = current.filter { NameNormalizer.normalize(it) != NameNormalizer.normalize(oldName) }
        val existing = DuplicateChecker.findExact(displayName, others)
        if (existing != null) return AddStudentResult.Duplicate(existing)

        scope.launch(Dispatchers.IO) {
            repo.renameStudent(oldName, displayName)
            val updated = current.map { if (NameNormalizer.normalize(it) == NameNormalizer.normalize(oldName)) displayName else it }
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
        return AddStudentResult.Success
    }

    fun deleteStudent(name: String, deleteData: Boolean) {
        scope.launch(Dispatchers.IO) {
            if (deleteData) repo.deleteStudentData(name)
            val current = _listState.value.students.map { it.name }
            val updated = current.filter { NameNormalizer.normalize(it) != NameNormalizer.normalize(name) }
            repo.saveList(updated.map { StudentEntry(it) })
            loadList(forceReload = true)
        }
    }

    fun reorderStudents(newOrder: List<StudentUiState>) {
        scope.launch(Dispatchers.IO) {
            repo.saveList(newOrder.map { StudentEntry(it.name) })
            _listState.update { it.copy(students = newOrder) }
            cachedLastModified = repo.getListLastModified()
        }
    }

    fun appendOrphans(orphanNames: List<String>) {
        scope.launch(Dispatchers.IO) {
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
        scope.launch(Dispatchers.IO) {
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
        // Search after current position, then wrap to beginning
        return students.drop(idx + 1).firstOrNull { it.status != StudentStatus.Done }
            ?: students.take(idx).firstOrNull { it.status != StudentStatus.Done }
    }

    fun getStudentIndex(name: String): Int {
        return _listState.value.students.indexOfFirst {
            NameNormalizer.normalize(it.name) == NameNormalizer.normalize(name)
        }
    }

    fun refreshStudent(name: String) {
        scope.launch(Dispatchers.IO) {
            val folderInfos = repo.scanAllStudentFolders()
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
                        val status = when {
                            data?.completed == true -> StudentStatus.Done
                            data != null || photos.isNotEmpty() -> StudentStatus.Partial
                            else -> StudentStatus.NotStarted
                        }
                        student.copy(
                            mobile = data?.mobile ?: student.mobile,
                            email = data?.email ?: student.email,
                            notes = data?.notes ?: student.notes,
                            photos = photos,
                            completed = data?.completed ?: student.completed,
                            status = status,
                            updatedAt = data?.updatedAt ?: student.updatedAt
                        )
                    } else student
                } else student
            }
            _listState.update { it.copy(students = updatedList) }
        }
    }
}

sealed class AddStudentResult {
    object Success : AddStudentResult()
    object Empty : AddStudentResult()
    object TooLong : AddStudentResult()
    data class Duplicate(val existingName: String) : AddStudentResult()
}
