package com.record.app.data

import android.os.Environment
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.FolderNameSanitizer
import com.record.app.domain.NameNormalizer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

sealed class ListReadResult {
    data class Success(
        val students: List<StudentEntry>,
        val duplicatesRemoved: Int = 0
    ) : ListReadResult()
    data class Corrupted(val backupPath: String) : ListReadResult()
    data class Empty(val imported: Boolean = false) : ListReadResult()
}

sealed class StudentReadResult {
    data class Success(val data: StudentData, val photos: List<String>) : StudentReadResult()
    data class Corrupted(val backupPath: String, val photos: List<String>) : StudentReadResult()
    data class NotFound(val photos: List<String>) : StudentReadResult()
}

class FileRepository {
    companion object {
        val ROOT_DIR: File
            get() = File(Environment.getExternalStorageDirectory(), "Record")
        val APP_DATA_DIR: File
            get() = File(ROOT_DIR, "AppData")
        val DATA_DIR: File
            get() = File(ROOT_DIR, "Data")
        val LIST_FILE: File
            get() = File(APP_DATA_DIR, "list.json")

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
            prettyPrint = true
        }

        private val isoFormatter = DateTimeFormatter.ISO_OFFSET_DATE_TIME

        fun nowIso(): String = ZonedDateTime.now().format(isoFormatter)

        fun studentFolder(name: String): File =
            File(DATA_DIR, FolderNameSanitizer.sanitize(name))

        fun studentJsonFile(name: String): File =
            File(studentFolder(name), "student.json")
    }

    suspend fun ensureDirectories() = withContext(Dispatchers.IO) {
        ROOT_DIR.mkdirs()
        APP_DATA_DIR.mkdirs()
        DATA_DIR.mkdirs()
    }

    suspend fun readList(): ListReadResult = withContext(Dispatchers.IO) {
        val file = LIST_FILE
        if (!file.exists()) {
            // Try to import from another file in AppData
            val imported = tryImportAlternativeList()
            return@withContext if (imported != null) {
                val (students, dupsRemoved) = imported
                ListReadResult.Success(students, dupsRemoved)
            } else {
                ListReadResult.Empty()
            }
        }

        val content = file.readText(Charsets.UTF_8)
        return@withContext try {
            val parsed = json.decodeFromString<StudentListFile>(content)
            val normalizedStudents = parsed.students.map { entry ->
                entry.copy(name = NameNormalizer.normalizeForDisplay(entry.name))
            }
            val (deduplicated, removed) = DuplicateChecker.deduplicateList(
                normalizedStudents.map { it.name }
            )
            ListReadResult.Success(
                students = deduplicated.map { StudentEntry(it) },
                duplicatesRemoved = removed
            )
        } catch (e: Exception) {
            // Back up the corrupted file
            val backupName = "list.corrupt-${System.currentTimeMillis()}.json"
            val backupFile = File(APP_DATA_DIR, backupName)
            try { file.copyTo(backupFile, overwrite = true) } catch (_: Exception) {}
            ListReadResult.Corrupted(backupFile.absolutePath)
        }
    }

    private fun tryImportAlternativeList(): Pair<List<StudentEntry>, Int>? {
        val dir = APP_DATA_DIR
        if (!dir.exists()) return null
        val candidates = dir.listFiles()?.filter { f ->
            f.isFile && (f.extension == "json" || f.extension == "txt" || f.extension == "csv") &&
                    f.name != "list.json" && !f.name.startsWith("list.corrupt")
        } ?: return null
        if (candidates.size != 1) return null
        val candidate = candidates[0]
        return try {
            val names = when (candidate.extension) {
                "json" -> {
                    val parsed = json.decodeFromString<StudentListFile>(candidate.readText(Charsets.UTF_8))
                    parsed.students.map { it.name }
                }
                "csv" -> {
                    val lines = candidate.readLines(Charsets.UTF_8)
                    val start = if (lines.firstOrNull()?.lowercase()?.trim() == "name") 1 else 0
                    lines.drop(start).map { it.split(",").firstOrNull()?.trim() ?: "" }
                        .filter { it.isNotBlank() }
                }
                else -> { // txt
                    candidate.readLines(Charsets.UTF_8).map { it.trim() }.filter { it.isNotBlank() }
                }
            }
            val normalized = names.map { NameNormalizer.normalizeForDisplay(it) }.filter { it.isNotBlank() }
            val (deduplicated, removed) = DuplicateChecker.deduplicateList(normalized)
            val students = deduplicated.map { StudentEntry(it) }
            // Save as list.json
            saveListAtomic(students)
            Pair(students, removed)
        } catch (_: Exception) {
            null
        }
    }

    suspend fun saveList(students: List<StudentEntry>) = withContext(Dispatchers.IO) {
        saveListAtomic(students)
    }

    private fun saveListAtomic(students: List<StudentEntry>) {
        val data = StudentListFile(
            version = 1,
            updatedAt = nowIso(),
            students = students
        )
        val content = json.encodeToString(data)
        val tmpFile = File(APP_DATA_DIR, "list.json.tmp")
        tmpFile.writeText(content, Charsets.UTF_8)
        tmpFile.renameTo(LIST_FILE)
    }

    suspend fun getListLastModified(): Long = withContext(Dispatchers.IO) {
        LIST_FILE.lastModified()
    }

    suspend fun readStudent(name: String): StudentReadResult = withContext(Dispatchers.IO) {
        val folder = studentFolder(name)
        val photos = scanPhotos(name)
        val jsonFile = studentJsonFile(name)

        if (!jsonFile.exists()) {
            return@withContext if (photos.isNotEmpty()) {
                StudentReadResult.NotFound(photos)
            } else {
                StudentReadResult.NotFound(emptyList())
            }
        }

        return@withContext try {
            val parsed = json.decodeFromString<StudentData>(jsonFile.readText(Charsets.UTF_8))
            StudentReadResult.Success(parsed, photos)
        } catch (e: Exception) {
            val backupName = "student.corrupt-${System.currentTimeMillis()}.json"
            val backupFile = File(folder, backupName)
            try { jsonFile.copyTo(backupFile, overwrite = true) } catch (_: Exception) {}
            StudentReadResult.Corrupted(backupFile.absolutePath, photos)
        }
    }

    suspend fun saveStudent(data: StudentData) = withContext(Dispatchers.IO) {
        val folder = studentFolder(data.name)
        folder.mkdirs()

        val photos = scanPhotos(data.name)
        val updatedData = data.copy(
            photos = photos,
            updatedAt = nowIso(),
            createdAt = data.createdAt.ifEmpty { nowIso() }
        )

        val content = json.encodeToString(updatedData)
        val jsonFile = studentJsonFile(data.name)
        val tmpFile = File(folder, "student.json.tmp")
        tmpFile.writeText(content, Charsets.UTF_8)
        tmpFile.renameTo(jsonFile)
    }

    suspend fun scanPhotos(name: String): List<String> = withContext(Dispatchers.IO) {
        val folder = studentFolder(name)
        if (!folder.exists()) return@withContext emptyList()
        folder.listFiles()
            ?.filter { it.isFile && it.name.matches(Regex("\\d+\\.jpg")) }
            ?.sortedBy { it.nameWithoutExtension.toIntOrNull() ?: 0 }
            ?.map { it.name }
            ?: emptyList()
    }

    suspend fun getNextPhotoNumber(name: String): Int = withContext(Dispatchers.IO) {
        val folder = studentFolder(name)
        if (!folder.exists()) return@withContext 1
        val highest = folder.listFiles()
            ?.filter { it.isFile && it.name.matches(Regex("\\d+\\.jpg")) }
            ?.mapNotNull { it.nameWithoutExtension.toIntOrNull() }
            ?.maxOrNull() ?: 0
        highest + 1
    }

    suspend fun deletePhoto(name: String, photoName: String): Boolean = withContext(Dispatchers.IO) {
        val photo = File(studentFolder(name), photoName)
        if (photo.exists()) photo.delete() else false
    }

    suspend fun renameStudent(oldName: String, newName: String): Boolean = withContext(Dispatchers.IO) {
        val oldFolder = studentFolder(oldName)
        val newFolder = studentFolder(newName)
        if (newFolder.exists()) return@withContext false
        if (oldFolder.exists()) {
            val success = oldFolder.renameTo(newFolder)
            if (success) {
                // Update student.json name field
                val jsonFile = File(newFolder, "student.json")
                if (jsonFile.exists()) {
                    try {
                        val data = json.decodeFromString<StudentData>(jsonFile.readText(Charsets.UTF_8))
                        val updated = data.copy(name = newName, updatedAt = nowIso())
                        val content = json.encodeToString(updated)
                        val tmpFile = File(newFolder, "student.json.tmp")
                        tmpFile.writeText(content, Charsets.UTF_8)
                        tmpFile.renameTo(jsonFile)
                    } catch (_: Exception) {}
                }
            }
            return@withContext success
        }
        return@withContext true // No folder to rename, that's fine
    }

    suspend fun deleteStudentData(name: String): Boolean = withContext(Dispatchers.IO) {
        val folder = studentFolder(name)
        if (folder.exists()) folder.deleteRecursively() else true
    }

    /**
     * Scan Data/ folder for all existing student folders.
     * Returns a map of sanitized-lower-case-name -> (folderName, studentData?, photosList)
     */
    suspend fun scanAllStudentFolders(): List<StudentFolderInfo> = withContext(Dispatchers.IO) {
        val dataDir = DATA_DIR
        if (!dataDir.exists()) return@withContext emptyList()
        dataDir.listFiles()
            ?.filter { it.isDirectory }
            ?.map { folder ->
                val photos = folder.listFiles()
                    ?.filter { it.isFile && it.name.matches(Regex("\\d+\\.jpg")) }
                    ?.sortedBy { it.nameWithoutExtension.toIntOrNull() ?: 0 }
                    ?.map { it.name }
                    ?: emptyList()
                val studentData = try {
                    val jsonFile = File(folder, "student.json")
                    if (jsonFile.exists()) {
                        json.decodeFromString<StudentData>(jsonFile.readText(Charsets.UTF_8))
                    } else null
                } catch (_: Exception) { null }
                StudentFolderInfo(
                    folderName = folder.name,
                    studentData = studentData,
                    photos = photos
                )
            }
            ?: emptyList()
    }

    suspend fun deleteAllData(context: android.content.Context) = withContext(Dispatchers.IO) {
        // 1. Delete Record/Data
        DATA_DIR.deleteRecursively()
        // 2. Delete Record/AppData
        APP_DATA_DIR.deleteRecursively()
        // 3. Delete Record/ root
        ROOT_DIR.deleteRecursively()
        // 4. App-private files
        context.filesDir?.deleteRecursively()
        context.cacheDir?.deleteRecursively()
        context.codeCacheDir?.deleteRecursively()
        context.getExternalFilesDir(null)?.deleteRecursively()
        context.externalCacheDir?.deleteRecursively()
        // DataStore
        try {
            File(context.filesDir, "datastore").deleteRecursively()
        } catch (_: Exception) {}
        // SharedPreferences
        try {
            val spDir = File(context.applicationInfo.dataDir, "shared_prefs")
            spDir.deleteRecursively()
        } catch (_: Exception) {}
    }

    suspend fun calculateDataSize(): DataSizeInfo = withContext(Dispatchers.IO) {
        var totalBytes = 0L
        var photoCount = 0
        var studentCount = 0

        if (DATA_DIR.exists()) {
            DATA_DIR.walkTopDown().forEach { f ->
                if (f.isFile) {
                    totalBytes += f.length()
                    if (f.name.matches(Regex("\\d+\\.jpg"))) photoCount++
                }
            }
            studentCount = DATA_DIR.listFiles()?.count { it.isDirectory } ?: 0
        }
        if (APP_DATA_DIR.exists()) {
            APP_DATA_DIR.walkTopDown().forEach { f ->
                if (f.isFile) totalBytes += f.length()
            }
        }
        DataSizeInfo(
            studentCount = studentCount,
            photoCount = photoCount,
            totalBytes = totalBytes
        )
    }

    suspend fun getAvailableStorage(): Long = withContext(Dispatchers.IO) {
        ROOT_DIR.parentFile?.freeSpace ?: Long.MAX_VALUE
    }
}

data class StudentFolderInfo(
    val folderName: String,
    val studentData: StudentData?,
    val photos: List<String>
)

data class DataSizeInfo(
    val studentCount: Int,
    val photoCount: Int,
    val totalBytes: Long
) {
    val totalMb: Float get() = totalBytes / (1024f * 1024f)
}
