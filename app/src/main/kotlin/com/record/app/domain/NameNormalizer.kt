package com.record.app.domain

import java.text.Normalizer

object NameNormalizer {
    /**
     * Normalizes a name for comparison (not for display/storage).
     * - NFC Unicode normalization
     * - Lowercase
     * - Trim
     * - Collapse repeated spaces
     */
    fun normalize(name: String): String {
        val nfc = Normalizer.normalize(name.trim(), Normalizer.Form.NFC)
        return nfc.replace(Regex("\\s+"), " ").lowercase()
    }

    /**
     * Normalizes for display/storage: NFC + trim + collapse spaces.
     */
    fun normalizeForDisplay(name: String): String {
        val nfc = Normalizer.normalize(name.trim(), Normalizer.Form.NFC)
        return nfc.replace(Regex("\\s+"), " ")
    }

    /**
     * Levenshtein distance for "similar name" hints.
     */
    fun editDistance(a: String, b: String): Int {
        val na = normalize(a)
        val nb = normalize(b)
        if (na == nb) return 0
        val dp = Array(na.length + 1) { IntArray(nb.length + 1) }
        for (i in 0..na.length) dp[i][0] = i
        for (j in 0..nb.length) dp[0][j] = j
        for (i in 1..na.length) {
            for (j in 1..nb.length) {
                dp[i][j] = if (na[i - 1] == nb[j - 1]) {
                    dp[i - 1][j - 1]
                } else {
                    1 + minOf(dp[i - 1][j], dp[i][j - 1], dp[i - 1][j - 1])
                }
            }
        }
        return dp[na.length][nb.length]
    }
}
