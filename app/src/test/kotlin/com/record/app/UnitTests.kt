package com.record.app

import com.record.app.data.CompletionCriteria
import com.record.app.data.SettingsRepository
import com.record.app.data.StockCameraBatchManager
import com.record.app.data.StudentData
import com.record.app.data.StudentListFile
import com.record.app.ui.screens.recording.RecordingStep
import com.record.app.ui.screens.recording.RecordingViewModel
import com.record.app.domain.DuplicateChecker
import com.record.app.domain.FolderNameSanitizer
import com.record.app.domain.NameNormalizer
import kotlinx.serialization.json.Json
import org.junit.Assert.*
import org.junit.Test

class NameNormalizerTest {
    @Test fun `normalize trims whitespace`() {
        assertEquals("aarav sharma", NameNormalizer.normalize("  Aarav Sharma  "))
    }

    @Test fun `normalize collapses spaces`() {
        assertEquals("aarav sharma", NameNormalizer.normalize("Aarav   Sharma"))
    }

    @Test fun `normalize lowercases`() {
        assertEquals("diya patel", NameNormalizer.normalize("DIYA PATEL"))
    }

    @Test fun `normalizeForDisplay preserves case but collapses spaces`() {
        assertEquals("Aarav Sharma", NameNormalizer.normalizeForDisplay("  Aarav   Sharma  "))
    }

    @Test fun `normalize NFC combines decomposed unicode`() {
        val decomposed = "Jose\u0301"
        val composed = "Jos\u00E9"
        assertEquals(NameNormalizer.normalize(composed), NameNormalizer.normalize(decomposed))
    }

    @Test fun `edit distance same string`() {
        assertEquals(0, NameNormalizer.editDistance("Aarav", "Aarav"))
    }

    @Test fun `edit distance one char off`() {
        assertEquals(1, NameNormalizer.editDistance("Aarav", "Aaraf"))
    }
}

class DuplicateCheckerTest {
    private val names = listOf("Aarav Sharma", "Diya Patel", "Priya Singh")

    @Test fun `isDuplicate exact match`() {
        assertTrue(DuplicateChecker.isDuplicate("Aarav Sharma", names))
    }

    @Test fun `isDuplicate case insensitive`() {
        assertTrue(DuplicateChecker.isDuplicate("aarav sharma", names))
    }

    @Test fun `isDuplicate extra spaces`() {
        assertTrue(DuplicateChecker.isDuplicate("Aarav  Sharma", names))
    }

    @Test fun `isDuplicate different name`() {
        assertFalse(DuplicateChecker.isDuplicate("Rahul Kumar", names))
    }

    @Test fun `findSimilar returns near match`() {
        val similar = DuplicateChecker.findSimilar("Aaraf Sharma", names)
        assertEquals(listOf("Aarav Sharma"), similar)
    }

    @Test fun `findSimilar excludes exact match`() {
        val similar = DuplicateChecker.findSimilar("aarav sharma", names)
        assertTrue(similar.isEmpty())
    }

    @Test fun `deduplicateList keeps first and counts dropped`() {
        val list = listOf("Aarav Sharma", "aarav sharma", "Diya Patel", "DIYA  PATEL")
        val (result, removed) = DuplicateChecker.deduplicateList(list)
        assertEquals(listOf("Aarav Sharma", "Diya Patel"), result)
        assertEquals(2, removed)
    }

    @Test fun `wouldCollideFolder detects sanitized collision`() {
        assertTrue(DuplicateChecker.wouldCollideFolder("Aarav/Sharma", listOf("Aarav_Sharma")))
    }
}

class FolderSanitizerTest {
    @Test fun `sanitize removes illegal chars`() {
        val result = FolderNameSanitizer.sanitize("Test/Name:File*?")
        assertEquals("Test_Name_File__", result)
    }

    @Test fun `sanitize trims trailing dots and spaces`() {
        val result = FolderNameSanitizer.sanitize("Test Name... ")
        assertEquals("Test Name", result)
    }

    @Test fun `sanitize limits length to 100`() {
        val long = "A".repeat(200)
        val result = FolderNameSanitizer.sanitize(long)
        assertTrue(result.length <= 100)
    }

    @Test fun `sanitize normal name unchanged`() {
        assertEquals("Aarav Sharma", FolderNameSanitizer.sanitize("Aarav Sharma"))
    }

    @Test fun `normalizeForComparison is case insensitive`() {
        assertEquals(
            FolderNameSanitizer.normalizeForComparison("Aarav Sharma"),
            FolderNameSanitizer.normalizeForComparison("aarav sharma")
        )
    }
}

class ListParsingTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; prettyPrint = true }

    @Test fun `parse valid list`() {
        val raw = """{"version":1,"updatedAt":"2025-01-31T10:15:00+05:30","students":[{"name":"Aarav"},{"name":"Diya"}]}"""
        val parsed = json.decodeFromString<StudentListFile>(raw)
        assertEquals(2, parsed.students.size)
        assertEquals("Aarav", parsed.students[0].name)
    }

    @Test fun `parse list missing version and updatedAt`() {
        val raw = """{"students":[{"name":"Aarav"}]}"""
        val parsed = json.decodeFromString<StudentListFile>(raw)
        assertEquals(1, parsed.version)
        assertEquals("", parsed.updatedAt)
        assertEquals(1, parsed.students.size)
    }

    @Test fun `parse list ignores unknown fields`() {
        val raw = """{"version":1,"unknownField":"blah","students":[{"name":"Test","extra":42}]}"""
        val parsed = json.decodeFromString<StudentListFile>(raw)
        assertEquals(1, parsed.students.size)
        assertEquals("Test", parsed.students[0].name)
    }

    @Test(expected = Exception::class) fun `corrupted json throws`() {
        val raw = "not json at all {"
        json.decodeFromString<StudentListFile>(raw)
    }

    @Test fun `parse student json ignores unknown fields`() {
        val raw = """{"name":"Aarav","mobile":"9876543210","completed":true,"extra":"x"}"""
        val parsed = json.decodeFromString<StudentData>(raw)
        assertEquals("Aarav", parsed.name)
        assertEquals("9876543210", parsed.mobile)
        assertTrue(parsed.completed)
    }
}

class PhotoNumberingTest {
    private fun nextNumber(existing: List<String>): Int {
        val highest = existing
            .filter { it.matches(Regex("\\d+\\.jpg")) }
            .mapNotNull { it.removeSuffix(".jpg").toIntOrNull() }
            .maxOrNull() ?: 0
        return highest + 1
    }

    @Test fun `next number after empty is 1`() {
        assertEquals(1, nextNumber(emptyList()))
    }

    @Test fun `next number after 1,2,3 is 4`() {
        assertEquals(4, nextNumber(listOf("1.jpg", "2.jpg", "3.jpg")))
    }

    @Test fun `next number skips gaps without reusing deleted slots`() {
        assertEquals(6, nextNumber(listOf("1.jpg", "3.jpg", "5.jpg")))
    }

    @Test fun `ignores non-photo files when numbering`() {
        assertEquals(3, nextNumber(listOf("1.jpg", "2.jpg", "student.json", "2.jpg.tmp")))
    }
}

class CompletionCriteriaTest {
    @Test fun `default criteria requires mobile email and photos but excludes notes`() {
        val criteria = CompletionCriteria()
        assertTrue(criteria.isStudentDone("9876543210", "a@b.com", 1, "", markedCompleted = false))
        assertFalse(criteria.isStudentDone("9876543210", "", 1, "note", markedCompleted = true))
        assertFalse(criteria.isStudentDone("", "a@b.com", 1, "note", markedCompleted = true))
        assertFalse(criteria.isStudentDone("9876543210", "a@b.com", 0, "note", markedCompleted = true))
    }

    @Test fun `excluding email and photos allows green tick with only mobile`() {
        val criteria = CompletionCriteria(
            requireMobile = true,
            requireEmail = false,
            requirePhotos = false,
            requireNotes = false
        )
        assertTrue(criteria.isStudentDone("9876543210", "", 0, "", markedCompleted = false))
        assertFalse(criteria.isStudentDone("", "a@b.com", 2, "ok", markedCompleted = true))
    }

    @Test fun `requiring notes enforces non-blank notes`() {
        val criteria = CompletionCriteria(requireNotes = true)
        assertFalse(criteria.isStudentDone("9876543210", "a@b.com", 1, "   ", markedCompleted = true))
        assertTrue(criteria.isStudentDone("9876543210", "a@b.com", 1, "Verified", markedCompleted = false))
    }

    @Test fun `all excluded falls back to markedCompleted`() {
        val criteria = CompletionCriteria(
            requireMobile = false,
            requireEmail = false,
            requirePhotos = false,
            requireNotes = false
        )
        assertFalse(criteria.isStudentDone("", "", 0, "", markedCompleted = false))
        assertTrue(criteria.isStudentDone("", "", 0, "", markedCompleted = true))
    }

    @Test fun `parseEmailDomains normalizes and falls back to defaults`() {
        assertEquals(
            listOf("@school.edu", "@gmail.com"),
            SettingsRepository.parseEmailDomains("school.edu, @gmail.com, school.edu")
        )
        assertEquals(
            SettingsRepository.DEFAULT_EMAIL_DOMAINS,
            SettingsRepository.parseEmailDomains("   ")
        )
    }
}

class StockCameraBatchFilterTest {
    @Test fun `excludes screenshots thumbnails pending trashed and Record folder`() {
        assertTrue(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/Screenshots/Screenshot_1.png", "Screenshot_1.png"))
        assertTrue(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/.thumbnails/123.jpg", "123.jpg"))
        assertTrue(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/Camera/.pending-123-IMG.jpg", ".pending-123-IMG.jpg"))
        assertTrue(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/Camera/.trashed-123-IMG.jpg", ".trashed-123-IMG.jpg"))
        assertTrue(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/Record/Data/Aarav/1.jpg", "1.jpg"))
        assertTrue(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/Camera/IMG_1.jpg.tmp", "IMG_1.jpg.tmp"))
    }

    @Test fun `allows normal OEM camera paths across Samsung Pixel Xiaomi`() {
        assertFalse(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/Camera/20261128_175000.jpg", "20261128_175000.jpg"))
        assertFalse(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/Camera/PXL_20261128_120000.jpg", "PXL_20261128_120000.jpg"))
        assertFalse(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/Live focus/PORTRAIT_01.heic", "PORTRAIT_01.heic"))
        assertFalse(StockCameraBatchManager.isExcludedCameraPath("/storage/emulated/0/DCIM/100ANDRO/DSC_001.JPG", "DSC_001.JPG"))
    }

    @Test fun `filterExtensionAllowed respects allowVideo flag`() {
        assertTrue(StockCameraBatchManager.filterExtensionAllowed("IMG_1.jpg", allowVideo = false))
        assertTrue(StockCameraBatchManager.filterExtensionAllowed("IMG_1.HEIC", allowVideo = false))
        assertFalse(StockCameraBatchManager.filterExtensionAllowed("VID_1.mp4", allowVideo = false))
        assertTrue(StockCameraBatchManager.filterExtensionAllowed("VID_1.mp4", allowVideo = true))
        assertFalse(StockCameraBatchManager.filterExtensionAllowed("notes.txt", allowVideo = true))
    }

    @Test fun `firstIncompleteStep skips excluded fields`() {
        val photosOnly = CompletionCriteria(
            requireMobile = false,
            requireEmail = false,
            requirePhotos = true,
            requireNotes = false
        )
        assertEquals(
            RecordingStep.Photos,
            RecordingViewModel.firstIncompleteStep(photosOnly, "", "", 0, "")
        )

        val mobileAndNotes = CompletionCriteria(
            requireMobile = true,
            requireEmail = false,
            requirePhotos = false,
            requireNotes = true
        )
        assertEquals(
            RecordingStep.Notes,
            RecordingViewModel.firstIncompleteStep(mobileAndNotes, "9876543210", "", 0, "")
        )
    }
}
