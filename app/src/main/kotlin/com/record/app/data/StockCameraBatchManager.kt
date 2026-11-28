package com.record.app.data

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.ImageDecoder
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File

@Serializable
data class StockBatchSession(
    val targetType: String, // "student" or "misc"
    val targetName: String,
    val launchTimeMs: Long,
    val launchTimeSec: Long,
    val allowVideo: Boolean,
    val baselinePaths: Set<String> = emptySet(),
    val baselineUris: Set<String> = emptySet()
)

data class DetectedMediaItem(
    val uriString: String?,
    val filePath: String,
    val displayName: String,
    val isVideo: Boolean,
    val dateAddedSec: Long,
    val sizeBytes: Long
) {
    val uri: Uri? get() = uriString?.let { Uri.parse(it) }
    val uniqueKey: String get() = filePath.ifEmpty { uriString ?: displayName }
}

data class BatchScanResult(
    val items: List<DetectedMediaItem>,
    val pendingCount: Int
)

data class BatchImportResult(
    val importedCount: Int,
    val failedCount: Int,
    val galleryCleanupFailures: Int
)

class StockCameraBatchManager(private val context: Context) {

    companion object {
        const val TARGET_STUDENT = "student"
        const val TARGET_MISC = "misc"

        private const val SESSION_FILE_NAME = "stock_batch_session.json"
        private val IMAGE_EXTS = setOf("jpg", "jpeg", "png", "webp", "heic", "heif")
        private val VIDEO_EXTS = setOf("mp4", "mov", "mkv", "3gp", "webm")

        private val EXCLUDED_SEGMENTS = listOf(
            "/screenshots/",
            "/screenrecordings/",
            "/screenrecorder/",
            "/.thumbnails/",
            "/record/",
            "/.trash/",
            "/recycle/"
        )

        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        fun isExcludedCameraPath(path: String, fileName: String): Boolean {
            val lowerPath = path.replace('\\', '/').lowercase()
            val lowerName = fileName.lowercase()
            if (lowerName.startsWith(".") ||
                lowerName.startsWith(".pending") ||
                lowerName.startsWith(".trashed") ||
                lowerName.startsWith("screenshot_") ||
                lowerName.endsWith(".tmp")
            ) {
                return true
            }
            if (EXCLUDED_SEGMENTS.any { lowerPath.contains(it) }) {
                return true
            }
            // Ignore hidden directories anywhere in path
            val segments = lowerPath.split('/')
            if (segments.any { it.startsWith(".") && it.length > 1 }) {
                return true
            }
            return false
        }

        fun filterExtensionAllowed(fileName: String, allowVideo: Boolean): Boolean {
            val ext = fileName.substringAfterLast('.', "").lowercase()
            return ext in IMAGE_EXTS || (allowVideo && ext in VIDEO_EXTS)
        }
    }

    private val sessionFile: File
        get() = File(context.cacheDir, SESSION_FILE_NAME)

    fun buildCameraIntent(isVideo: Boolean): Intent {
        val action = if (isVideo) {
            MediaStore.INTENT_ACTION_VIDEO_CAMERA
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }
        return Intent(action)
    }

    suspend fun startSession(
        targetType: String,
        targetName: String,
        allowVideo: Boolean
    ): StockBatchSession = withContext(Dispatchers.IO) {
        val nowMs = System.currentTimeMillis()
        // Capture a 12-second baseline window before launch to avoid MediaStore 1s rounding misses
        // while excluding files that already existed prior to launch.
        val baselineFromSec = (nowMs / 1000L) - 12L
        val baselineFromMs = nowMs - 12_000L

        val baselineItems = queryAllRecentCandidates(
            sinceSec = baselineFromSec,
            sinceMs = baselineFromMs,
            allowVideo = true
        ).items

        val session = StockBatchSession(
            targetType = targetType,
            targetName = targetName,
            launchTimeMs = nowMs - 1_500L,
            launchTimeSec = (nowMs / 1000L) - 2L,
            allowVideo = allowVideo,
            baselinePaths = baselineItems.mapNotNull { canonicalPathOrNull(it.filePath) }.toSet(),
            baselineUris = baselineItems.mapNotNull { it.uriString }.toSet()
        )
        saveSession(session)
        session
    }

    fun getActiveSession(): StockBatchSession? {
        val file = sessionFile
        if (!file.exists()) return null
        return try {
            json.decodeFromString<StockBatchSession>(file.readText(Charsets.UTF_8))
        } catch (_: Exception) {
            null
        }
    }

    fun clearSession() {
        try {
            sessionFile.delete()
        } catch (_: Exception) {}
    }

    private fun saveSession(session: StockBatchSession) {
        try {
            context.cacheDir.mkdirs()
            val tmp = File(context.cacheDir, "$SESSION_FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(session), Charsets.UTF_8)
            tmp.renameTo(sessionFile)
        } catch (_: Exception) {}
    }

    /**
     * Scans for newly created camera media after [session] start, waiting briefly if the phone's
     * OEM camera app is still finalizing HDR / Night / Video writes (IS_PENDING = 1 or .pending*).
     */
    suspend fun scanSessionWithSettlement(
        session: StockBatchSession,
        maxWaitMs: Long = 4_500L
    ): BatchScanResult = withContext(Dispatchers.IO) {
        // Trigger a quick directory scan on DCIM/Camera so Xiaomi/Oppo lagging MediaScanners flush
        triggerDcimMediaScan()

        var latest = scanSessionOnce(session)
        if (latest.pendingCount == 0 && latest.items.isNotEmpty()) {
            // Brief extra check so rapid final shot isn't mid-flush
            delay(300)
            return@withContext scanSessionOnce(session)
        }

        val deadline = System.currentTimeMillis() + maxWaitMs
        while (System.currentTimeMillis() < deadline) {
            if (latest.pendingCount == 0 && latest.items.isNotEmpty()) break
            // Wait up to 450ms or until MediaStore fires a change notification
            withTimeoutOrNull(450L) {
                awaitNextMediaStoreChange(session.allowVideo)
            }
            latest = scanSessionOnce(session)
            if (latest.pendingCount == 0 && latest.items.isNotEmpty()) {
                delay(250)
                latest = scanSessionOnce(session)
                break
            }
        }
        latest
    }

    suspend fun scanSessionOnce(session: StockBatchSession): BatchScanResult = withContext(Dispatchers.IO) {
        val raw = queryAllRecentCandidates(
            sinceSec = session.launchTimeSec,
            sinceMs = session.launchTimeMs,
            allowVideo = session.allowVideo
        )
        val filtered = raw.items.filter { item ->
            val canon = canonicalPathOrNull(item.filePath)
            val inBaselinePath = canon != null && canon in session.baselinePaths
            val inBaselineUri = item.uriString != null && item.uriString in session.baselineUris
            !inBaselinePath && !inBaselineUri && item.sizeBytes > 0L
        }.sortedBy { it.dateAddedSec }

        BatchScanResult(items = filtered, pendingCount = raw.pendingCount)
    }

    private suspend fun awaitNextMediaStoreChange(allowVideo: Boolean) {
        val flow: Flow<Unit> = callbackFlow {
            val handler = Handler(Looper.getMainLooper())
            val observer = object : ContentObserver(handler) {
                override fun onChange(selfChange: Boolean) {
                    trySend(Unit)
                }
            }
            val resolver = context.contentResolver
            resolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, observer)
            if (allowVideo) {
                resolver.registerContentObserver(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, true, observer)
            }
            awaitClose {
                resolver.unregisterContentObserver(observer)
            }
        }
        flow.first()
    }

    private fun triggerDcimMediaScan() {
        try {
            val dcim = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
            val cameraDir = File(dcim, "Camera")
            val dirs = listOfNotNull(
                cameraDir.takeIf { it.exists() },
                dcim.takeIf { it.exists() }
            )
            val recentFiles = dirs.flatMap { dir ->
                dir.listFiles()?.filter { f ->
                    f.isFile &&
                        System.currentTimeMillis() - f.lastModified() <= 120_000L &&
                        !isExcludedCameraPath(f.absolutePath, f.name)
                } ?: emptyList()
            }.map { it.absolutePath }.distinct().toTypedArray()

            if (recentFiles.isNotEmpty()) {
                MediaScannerConnection.scanFile(context, recentFiles, null, null)
            }
        } catch (_: Exception) {}
    }

    private fun queryAllRecentCandidates(
        sinceSec: Long,
        sinceMs: Long,
        allowVideo: Boolean
    ): BatchScanResult {
        val byCanonPath = LinkedHashMap<String, DetectedMediaItem>()
        var pendingCount = 0

        // 1. MediaStore Images
        val imgRes = queryMediaStoreCollection(
            collectionUri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            isVideo = false,
            sinceSec = sinceSec,
            sinceMs = sinceMs
        )
        pendingCount += imgRes.pendingCount
        for (item in imgRes.items) {
            val key = canonicalPathOrNull(item.filePath) ?: item.uniqueKey
            byCanonPath[key] = item
        }

        // 2. MediaStore Videos
        if (allowVideo) {
            val vidRes = queryMediaStoreCollection(
                collectionUri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                isVideo = true,
                sinceSec = sinceSec,
                sinceMs = sinceMs
            )
            pendingCount += vidRes.pendingCount
            for (item in vidRes.items) {
                val key = canonicalPathOrNull(item.filePath) ?: item.uniqueKey
                byCanonPath[key] = item
            }
        }

        // 3. Direct DCIM filesystem fallback (handles OEM scanners with 1-2s indexing lag)
        val dcimFallback = scanDcimFilesystemFallback(sinceMs, allowVideo)
        pendingCount += dcimFallback.pendingCount
        for (item in dcimFallback.items) {
            val key = canonicalPathOrNull(item.filePath) ?: item.uniqueKey
            if (!byCanonPath.containsKey(key)) {
                byCanonPath[key] = item
            }
        }

        return BatchScanResult(
            items = byCanonPath.values.toList(),
            pendingCount = pendingCount
        )
    }

    @Suppress("DEPRECATION")
    private fun queryMediaStoreCollection(
        collectionUri: Uri,
        isVideo: Boolean,
        sinceSec: Long,
        sinceMs: Long
    ): BatchScanResult {
        val items = mutableListOf<DetectedMediaItem>()
        var pendingCount = 0

        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.MediaColumns.DISPLAY_NAME)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.MediaColumns.DATE_MODIFIED)
            add(MediaStore.MediaColumns.SIZE)
            add(MediaStore.MediaColumns.DATA)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                add(MediaStore.MediaColumns.IS_PENDING)
                add(MediaStore.MediaColumns.DATE_TAKEN)
            }
        }.toTypedArray()

        val selection = "(${MediaStore.MediaColumns.DATE_ADDED} >= ? OR ${MediaStore.MediaColumns.DATE_MODIFIED} >= ?)"
        val args = arrayOf(sinceSec.toString(), sinceSec.toString())
        val sortOrder = "${MediaStore.MediaColumns.DATE_ADDED} ASC"

        try {
            context.contentResolver.query(collectionUri, projection, selection, args, sortOrder)?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
                val nameCol = cursor.getColumnIndex(MediaStore.MediaColumns.DISPLAY_NAME)
                val addedCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_ADDED)
                val modCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATE_MODIFIED)
                val sizeCol = cursor.getColumnIndex(MediaStore.MediaColumns.SIZE)
                val dataCol = cursor.getColumnIndex(MediaStore.MediaColumns.DATA)
                val pendingCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.IS_PENDING)
                } else -1
                val takenCol = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    cursor.getColumnIndex(MediaStore.MediaColumns.DATE_TAKEN)
                } else -1

                while (cursor.moveToNext()) {
                    val id = cursor.getLong(idCol)
                    val displayName = if (nameCol >= 0) cursor.getString(nameCol) ?: "" else ""
                    val path = if (dataCol >= 0) cursor.getString(dataCol) ?: "" else ""
                    val dateAdded = if (addedCol >= 0) cursor.getLong(addedCol) else 0L
                    val dateMod = if (modCol >= 0) cursor.getLong(modCol) else 0L
                    val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                    val isPending = pendingCol >= 0 && cursor.getInt(pendingCol) != 0
                    val dateTaken = if (takenCol >= 0) cursor.getLong(takenCol) else 0L

                    // Only monitor Camera / DCIM / Pictures folders (skip Downloads/WhatsApp/Screenshots/Record)
                    val lowerPath = path.replace('\\', '/').lowercase()
                    val isCameraLocation = lowerPath.contains("/dcim/") ||
                        lowerPath.contains("/pictures/") ||
                        lowerPath.isEmpty()
                    if (!isCameraLocation) continue

                    val effectiveName = displayName.ifEmpty { File(path).name }
                    if (isPending || effectiveName.lowercase().startsWith(".pending")) {
                        pendingCount++
                        continue
                    }

                    if (isExcludedCameraPath(path, effectiveName)) continue
                    if (dateTaken > 0L && dateTaken < sinceMs - 5_000L) continue
                    if (size <= 0L) {
                        // File might still be flushing to disk
                        val f = path.takeIf { it.isNotEmpty() }?.let { File(it) }
                        if (f != null && f.exists() && f.length() > 0L) {
                            // Keep with real disk size
                        } else {
                            pendingCount++
                            continue
                        }
                    }

                    val uri = ContentUris.withAppendedId(collectionUri, id)
                    val actualSize = if (size > 0L) size else File(path).length()
                    items.add(
                        DetectedMediaItem(
                            uriString = uri.toString(),
                            filePath = path,
                            displayName = effectiveName,
                            isVideo = isVideo,
                            dateAddedSec = maxOf(dateAdded, dateMod),
                            sizeBytes = actualSize
                        )
                    )
                }
            }
        } catch (_: Exception) {}

        return BatchScanResult(items = items, pendingCount = pendingCount)
    }

    private fun scanDcimFilesystemFallback(sinceMs: Long, allowVideo: Boolean): BatchScanResult {
        val items = mutableListOf<DetectedMediaItem>()
        var pendingCount = 0

        val dcimRoot = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DCIM)
        if (!dcimRoot.exists()) return BatchScanResult(emptyList(), 0)

        try {
            dcimRoot.walkTopDown()
                .maxDepth(3)
                .onEnter { dir ->
                    val name = dir.name.lowercase()
                    !name.startsWith(".") &&
                        name != "screenshots" &&
                        name != "screenrecordings" &&
                        name != "screenrecorder" &&
                        name != ".thumbnails"
                }
                .forEach { file ->
                    if (!file.isFile) return@forEach
                    val modified = file.lastModified()
                    if (modified < sinceMs) return@forEach

                    val name = file.name
                    if (name.lowercase().startsWith(".pending") || name.endsWith(".tmp")) {
                        pendingCount++
                        return@forEach
                    }
                    if (isExcludedCameraPath(file.absolutePath, name)) return@forEach
                    if (!filterExtensionAllowed(name, allowVideo)) return@forEach

                    if (file.length() <= 0L) {
                        pendingCount++
                        return@forEach
                    }

                    val ext = file.extension.lowercase()
                    val isVideo = ext in VIDEO_EXTS
                    items.add(
                        DetectedMediaItem(
                            uriString = null,
                            filePath = file.absolutePath,
                            displayName = name,
                            isVideo = isVideo,
                            dateAddedSec = modified / 1000L,
                            sizeBytes = file.length()
                        )
                    )
                }
        } catch (_: Exception) {}

        return BatchScanResult(items = items, pendingCount = pendingCount)
    }

    /**
     * Atomically imports selected items into Record/Data/<Student>/ or Record/Data/Miscellaneous/.
     * Optionally deletes originals cleanly from DCIM and MediaStore so no ghost thumbnails remain.
     */
    suspend fun importSelectedMedia(
        session: StockBatchSession,
        selectedItems: List<DetectedMediaItem>,
        keepOriginals: Boolean,
        repo: FileRepository
    ): BatchImportResult = withContext(Dispatchers.IO) {
        val targetFolder = if (session.targetType == TARGET_MISC) {
            FileRepository.MISCELLANEOUS_DIR
        } else {
            FileRepository.studentFolder(session.targetName)
        }
        targetFolder.mkdirs()

        var nextPhotoNum = getHighestNumber(targetFolder, "jpg") + 1
        var nextVideoNum = getHighestNumber(targetFolder, "mp4") + 1

        var imported = 0
        var failed = 0
        var cleanupFailures = 0
        val pathsToPurgeScan = mutableListOf<String>()

        for (item in selectedItems) {
            val targetExt = if (item.isVideo) "mp4" else "jpg"
            val num = if (item.isVideo) nextVideoNum++ else nextPhotoNum++
            val tmpFile = File(targetFolder, "$num.$targetExt.tmp")
            val finalFile = File(targetFolder, "$num.$targetExt")

            val copiedOk = copyItemToTemp(item, tmpFile) && tmpFile.length() > 0L
            if (!copiedOk) {
                tmpFile.delete()
                failed++
                continue
            }

            val renamed = tmpFile.renameTo(finalFile)
            if (!renamed) {
                try {
                    tmpFile.copyTo(finalFile, overwrite = true)
                    tmpFile.delete()
                } catch (_: Exception) {
                    tmpFile.delete()
                    failed++
                    continue
                }
            }

            if (finalFile.exists() && finalFile.length() > 0L) {
                imported++
                if (!keepOriginals) {
                    val deleted = deleteSourceCleanly(item, pathsToPurgeScan)
                    if (!deleted) cleanupFailures++
                }
            } else {
                failed++
            }
        }

        if (pathsToPurgeScan.isNotEmpty()) {
            try {
                MediaScannerConnection.scanFile(
                    context,
                    pathsToPurgeScan.toTypedArray(),
                    null,
                    null
                )
            } catch (_: Exception) {}
        }

        if (imported > 0 && session.targetType == TARGET_STUDENT) {
            repo.ensureStudentJsonOnPhotoSaved(session.targetName)
        }

        clearSession()
        BatchImportResult(
            importedCount = imported,
            failedCount = failed,
            galleryCleanupFailures = cleanupFailures
        )
    }

    private fun copyItemToTemp(item: DetectedMediaItem, destTmp: File): Boolean {
        val ext = item.displayName.substringAfterLast('.', "").lowercase()
        val isRawCopySafe = item.isVideo || ext == "jpg" || ext == "jpeg" || ext.isEmpty()

        val srcFile = item.filePath.takeIf { it.isNotEmpty() }?.let { File(it) }
        if (!isRawCopySafe) {
            // Transcode HEIC / PNG / WebP into JPEG quality 100 so every saved photo is valid .jpg
            val transcoded = tryTranscodeToJpeg(srcFile, item.uri, destTmp)
            if (transcoded) return true
        }

        // Prefer direct File copy when readable (preserves exact JPEG/MP4 bytes & EXIF bit-for-bit)
        if (srcFile != null && srcFile.exists() && srcFile.canRead() && srcFile.length() > 0L) {
            try {
                srcFile.inputStream().use { input ->
                    destTmp.outputStream().use { output ->
                        input.copyTo(output, bufferSize = 64 * 1024)
                    }
                }
                return true
            } catch (_: Exception) {}
        }

        val uri = item.uri ?: return false
        return try {
            context.contentResolver.openInputStream(uri)?.use { input ->
                destTmp.outputStream().use { output ->
                    input.copyTo(output, bufferSize = 64 * 1024)
                }
            } != null
        } catch (_: Exception) {
            false
        }
    }

    private fun tryTranscodeToJpeg(srcFile: File?, uri: Uri?, destTmp: File): Boolean {
        return try {
            val bitmap: Bitmap? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val source = when {
                    srcFile != null && srcFile.exists() && srcFile.canRead() ->
                        ImageDecoder.createSource(srcFile)
                    uri != null ->
                        ImageDecoder.createSource(context.contentResolver, uri)
                    else -> null
                }
                source?.let { ImageDecoder.decodeBitmap(it) }
            } else {
                when {
                    srcFile != null && srcFile.exists() && srcFile.canRead() ->
                        BitmapFactory.decodeFile(srcFile.absolutePath)
                    uri != null ->
                        context.contentResolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it) }
                    else -> null
                }
            }
            if (bitmap == null) return false
            destTmp.outputStream().use { out ->
                bitmap.compress(Bitmap.CompressFormat.JPEG, 100, out)
            }
            bitmap.recycle()
            destTmp.length() > 0L
        } catch (_: Exception) {
            false
        }
    }

    private fun deleteSourceCleanly(item: DetectedMediaItem, pathsToScan: MutableList<String>): Boolean {
        var deletedViaResolver = false
        val uri = item.uri
        if (uri != null) {
            try {
                deletedViaResolver = context.contentResolver.delete(uri, null, null) > 0
            } catch (_: Exception) {}
        }

        val srcFile = item.filePath.takeIf { it.isNotEmpty() }?.let { File(it) }
        var fileGone = srcFile == null || !srcFile.exists()
        if (srcFile != null && srcFile.exists()) {
            fileGone = srcFile.delete()
            pathsToScan.add(srcFile.absolutePath)
        } else if (srcFile != null && !deletedViaResolver) {
            pathsToScan.add(srcFile.absolutePath)
        }

        return deletedViaResolver || fileGone
    }

    private fun getHighestNumber(folder: File, ext: String): Int {
        if (!folder.exists()) return 0
        return folder.listFiles()
            ?.filter { it.isFile && it.extension.equals(ext, ignoreCase = true) }
            ?.mapNotNull { it.nameWithoutExtension.toIntOrNull() }
            ?.maxOrNull() ?: 0
    }

    private fun canonicalPathOrNull(path: String): String? {
        if (path.isBlank()) return null
        return try {
            File(path).canonicalPath.lowercase()
        } catch (_: Exception) {
            path.lowercase()
        }
    }
}
