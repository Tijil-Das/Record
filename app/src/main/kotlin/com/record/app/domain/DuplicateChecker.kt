package com.record.app.domain

/**
 * Checks for duplicate or near-duplicate names in a list.
 */
object DuplicateChecker {

    /**
     * Returns true if [candidate] already exists in [existingNames] (case-insensitive, normalized).
     */
    fun isDuplicate(candidate: String, existingNames: List<String>): Boolean {
        val normalized = NameNormalizer.normalize(candidate)
        return existingNames.any { NameNormalizer.normalize(it) == normalized }
    }

    /**
     * Returns the first existing name that matches [candidate] exactly (normalized).
     */
    fun findExact(candidate: String, existingNames: List<String>): String? {
        val normalized = NameNormalizer.normalize(candidate)
        return existingNames.firstOrNull { NameNormalizer.normalize(it) == normalized }
    }

    /**
     * Returns names from [existingNames] that have edit distance <= 1 to [candidate]
     * but are NOT an exact match.
     */
    fun findSimilar(candidate: String, existingNames: List<String>): List<String> {
        val normalizedCandidate = NameNormalizer.normalize(candidate)
        return existingNames.filter { existing ->
            val normalizedExisting = NameNormalizer.normalize(existing)
            normalizedExisting != normalizedCandidate &&
                    NameNormalizer.editDistance(candidate, existing) <= 1
        }
    }

    /**
     * Remove duplicates from a list (keep first occurrence, case-insensitive).
     * Returns a pair: (deduplicated list, count removed)
     */
    fun deduplicateList(names: List<String>): Pair<List<String>, Int> {
        val seen = mutableSetOf<String>()
        val result = mutableListOf<String>()
        var removed = 0
        for (name in names) {
            val normalized = NameNormalizer.normalize(name)
            if (seen.add(normalized)) {
                result.add(name)
            } else {
                removed++
            }
        }
        return Pair(result, removed)
    }

    /**
     * Check if adding [candidate] would create a folder name collision
     * with any of the [existingFolderNames].
     */
    fun wouldCollideFolder(candidate: String, existingFolderNames: List<String>): Boolean {
        val sanitized = FolderNameSanitizer.normalizeForComparison(candidate)
        return existingFolderNames.any { FolderNameSanitizer.normalizeForComparison(it) == sanitized }
    }
}
