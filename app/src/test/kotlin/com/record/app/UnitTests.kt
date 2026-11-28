package com.record.app

import com.record.app.data.StudentData
import com.record.app.data.StudentListFile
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
