package com.record.app.domain

object FolderNameSanitizer {
    // Characters not allowed in Android/Linux folder names (but be safe cross-platform too)
    private val ILLEGAL_CHARS = Regex("""[/\\:*?"<>|\u0000-\u001F]""")

    /**
     * Sanitize a student name for use as a folder name:
     * - Replace illegal chars with _
     * - Trim
     * - Remove trailing dots and spaces
     * - Limit to ~100 chars
     */
    fun sanitize(name: String): String {
        var sanitized = ILLEGAL_CHARS.replace(name.trim(), "_")
        // Remove trailing dots/spaces (Windows restriction, good practice)
        sanitized = sanitized.trimEnd('.', ' ')
        // Limit length
        if (sanitized.length > 100) {
            sanitized = sanitized.take(100).trimEnd('.', ' ')
        }
        return sanitized.ifEmpty { "_" }
    }

    /**
     * Normalize for comparison: sanitize + lowercase.
     */
    fun normalizeForComparison(name: String): String {
        return sanitize(name).lowercase()
    }
}
