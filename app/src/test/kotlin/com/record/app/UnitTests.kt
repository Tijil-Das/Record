package com.record.app

import com.record.app.data.FileRepository
import com.record.app.data.StudentListFile
import com.record.app.data.StudentEntry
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
        assertEquals("aarav sharma", NameNormalizer.normalize("Aarav  Sharma"))
    }

    @Test fun `normalize lowercases`() {
        assertEquals("diya patel", NameNormalizer.normalize("DIYA PATEL"))
    }

    @Test fun `edit distance same string`() {
        assertEquals(0, NameNormalizer.editDistance("Aarav", "Aarav"))
    }

    @Test fun `edit distance one char off`() {
        assertEquals(1, NameNormalizer.editDistance("Aarav", "Aarav "))
    }

    @Test fun `edit distance typo`() {
        assertTrue(NameNormalizer.editDistance("Aarav", "Aaraf") <= 1)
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
        assertTrue(similar.isNotEmpty())
    }

    @Test fun `deduplicateList removes duplicates`() {
        val list = listOf("Aarav Sharma", "aarav sharma", "Diya Patel")
        val (result, removed) = DuplicateChecker.deduplicateList(list)
        assertEquals(2, result.size)
        assertEquals(1, removed)
    }
}

class FolderSanitizerTest {
    @Test fun `sanitize removes illegal chars`() {
        val result = FolderNameSanitizer.sanitize("Test/Name:File")
        assertFalse(result.contains('/'))
        assertFalse(result.contains(':'))
    }

    @Test fun `sanitize trims trailing dots`() {
        val result = FolderNameSanitizer.sanitize("Test Name...")
        assertFalse(result.endsWith('.'))
    }

    @Test fun `sanitize limits length`() {
        val long = "A".repeat(200)
        val result = FolderNameSanitizer.sanitize(long)
        assertTrue(result.length <= 100)
    }

    @Test fun `sanitize normal name unchanged`() {
        assertEquals("Aarav Sharma", FolderNameSanitizer.sanitize("Aarav Sharma"))
    }

    @Test fun `normalizeForComparison lowercases`() {
        assertEquals(
            FolderNameSanitizer.normalizeForComparison("Aarav Sharma"),
            FolderNameSanitizer.normalizeForComparison("aarav sharma")
        )
    }
}

class ListParsingTest {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true; prettyPrint = true }

    @Test fun `parse valid list`() {
        val raw = """{"version":1,"updatedAt":"2025-01-31","students":[{"name":"Aarav"},{"name":"Diya"}]}"""
        val parsed = json.decodeFromString<StudentListFile>(raw)
        assertEquals(2, parsed.students.size)
        assertEquals("Aarav", parsed.students[0].name)
    }

    @Test fun `parse list missing version`() {
        val raw = """{"students":[{"name":"Aarav"}]}"""
        val parsed = json.decodeFromString<StudentListFile>(raw)
        assertEquals(1, parsed.students.size)
    }

    @Test fun `parse list missing updatedAt`() {
        val raw = """{"version":1,"students":[{"name":"Aarav"}]}"""
        val parsed = json.decodeFromString<StudentListFile>(raw)
        assertEquals("", parsed.updatedAt)
    }

    @Test fun `parse list ignores unknown fields`() {
        val raw = """{"version":1,"unknownField":"blah","students":[{"name":"Test"}]}"""
        val parsed = json.decodeFromString<StudentListFile>(raw)
        assertEquals(1, parsed.students.size)
    }

    @Test(expected = Exception::class) fun `corrupted json throws`() {
        val raw = "not json at all {"
        json.decodeFromString<StudentListFile>(raw)
    }

    @Test fun `duplicate detection in list`() {
        val names = listOf("Aarav", "diya", "Aarav", "DIYA")
        val (deduped, removed) = DuplicateChecker.deduplicateList(names)
        assertEquals(2, deduped.size)
        assertEquals(2, removed)
    }
}

class PhotoNumberingTest {
    @Test fun `next number after empty is 1`() {
        val existing = emptyList<String>()
        val highest = existing.mapNotNull { it.removeSuffix(".jpg").toIntOrNull() }.maxOrNull() ?: 0
        assertEquals(1, highest + 1)
    }

    @Test fun `next number after 1,2,3 is 4`() {
        val existing = listOf("1.jpg", "2.jpg", "3.jpg")
        val highest = existing.mapNotNull { it.removeSuffix(".jpg").toIntOrNull() }.maxOrNull() ?: 0
        assertEquals(4, highest + 1)
    }

    @Test fun `next number skips gaps`() {
        val existing = listOf("1.jpg", "3.jpg", "5.jpg") // 2 and 4 deleted
        val highest = existing.mapNotNull { it.removeSuffix(".jpg").toIntOrNull() }.maxOrNull() ?: 0
        assertEquals(6, highest + 1)
    }
}
