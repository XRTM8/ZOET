package com.otium.zoet.ui.util

/**
 * BiDi-safe helpers for the hybrid LTR chrome + RTL Arabic content architecture.
 */
object ZoetBidi {
    private const val RLI = "\u2067"
    private const val PDI = "\u2069"

    fun formatDuration(raw: String): String {
        val trimmed = raw.trim().replace(RLI, "").replace(PDI, "")
        if (trimmed.isEmpty() || trimmed == "0") return ""
        if (trimmed.contains(':')) return trimmed
        if (trimmed.contains('س') || trimmed.contains('د')) return "$RLI$trimmed$PDI"
        val secs = trimmed.toDoubleOrNull() ?: return trimmed
        if (!secs.isFinite() || secs < 60.0) return ""
        val totalMins = (secs / 60.0).toInt()
        val hours = totalMins / 60
        val mins = totalMins % 60
        val core = when {
            hours > 0 && mins > 0 -> "$hours س $mins د"
            hours > 0 -> "$hours س"
            else -> "$mins د"
        }
        return "$RLI$core$PDI"
    }

    fun compactArabicKey(raw: String): String = buildString {
        for (ch in raw.lowercase()) {
            when (ch) {
                ' ', '\t', '\n', '\r', '-', '_', 'ـ' -> Unit
                'أ', 'إ', 'آ', 'ٱ' -> append('ا')
                'ة' -> append('ه')
                'ى', 'ئ' -> append('ي')
                'ؤ' -> append('و')
                in '\u064B'..'\u065F', '\u0670' -> Unit
                else -> append(ch)
            }
        }
    }

    private fun withinEditDistance(a: String, b: String, maxDist: Int): Boolean {
        if (a == b) return true
        val la = a.length
        val lb = b.length
        if (kotlin.math.abs(la - lb) > maxDist) return false
        var prev = IntArray(lb + 1) { it }
        var curr = IntArray(lb + 1)
        for (i in 1..la) {
            curr[0] = i
            var rowMin = curr[0]
            for (j in 1..lb) {
                val cost = if (a[i - 1] == b[j - 1]) 0 else 1
                curr[j] = minOf(prev[j] + 1, curr[j - 1] + 1, prev[j - 1] + cost)
                if (curr[j] < rowMin) rowMin = curr[j]
            }
            if (rowMin > maxDist) return false
            val tmp = prev; prev = curr; curr = tmp
        }
        return prev[lb] <= maxDist
    }

    fun dedupeRecentSearches(items: List<String>): List<String> {
        val result = mutableListOf<String>()
        val seenKeys = mutableListOf<String>()
        for (raw in items) {
            val clean = raw.trim().replace(Regex("\\s+"), " ")
            if (clean.isEmpty()) continue
            val key = compactArabicKey(clean)
            if (key.isEmpty()) continue
            val maxDist = if (key.length >= 7) 1 else 0
            val isDup = seenKeys.any { existing ->
                existing == key || (maxDist > 0 && withinEditDistance(existing, key, maxDist))
            }
            if (!isDup) {
                result.add(clean)
                seenKeys.add(key)
            }
        }
        return result
    }
}
