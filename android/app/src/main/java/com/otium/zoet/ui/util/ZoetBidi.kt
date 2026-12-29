package com.otium.zoet.ui.util

import java.util.Locale
import kotlin.math.abs

/**
 * BiDi-safe helpers for the hybrid LTR chrome + RTL Arabic content architecture.
 */
object ZoetBidi {
    private const val RLI = "\u2067"
    private const val LRI = "\u2066"
    private const val PDI = "\u2069"

    fun isolateRtl(text: String): String =
        if (text.isEmpty()) "" else "$RLI$text$PDI"

    fun isolateLtr(text: String): String =
        if (text.isEmpty()) "" else "$LRI$text$PDI"

    fun containsArabic(text: String): Boolean {
        for (ch in text) {
            if (ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\uFB50'..'\uFEFF') {
                return true
            }
        }
        return false
    }

    fun formatDuration(raw: String): String {
        val trimmed = raw.trim().replace(RLI, "").replace(LRI, "").replace(PDI, "")
        if (trimmed.isEmpty() || trimmed == "0") return ""
        if (trimmed.contains(':')) return isolateLtr(trimmed)
        if (trimmed.contains('س') || trimmed.contains('د')) return isolateRtl(trimmed)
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
        return isolateRtl(core)
    }

    fun formatTimeMs(ms: Long): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val hours = totalSec / 3600L
        val mins = (totalSec % 3600L) / 60L
        val secs = totalSec % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, mins, secs)
        } else {
            String.format(Locale.US, "%02d:%02d", mins, secs)
        }
    }

    fun formatEpisodeLabel(
        number: Int,
        title: String,
        season: Int = 1,
        showSeason: Boolean = false
    ): String {
        val clean = title.trim()
        val core = when {
            clean.isNotEmpty() -> clean
            number > 0 -> "الحلقة $number"
            else -> "حلقة"
        }
        return if (showSeason && season > 0) {
            "${isolateRtl("م$season")} · ${if (containsArabic(core)) isolateRtl(core) else isolateLtr(core)}"
        } else {
            core
        }
    }

    fun is4kLabel(label: String): Boolean {
        val lower = label.lowercase(Locale.US)
        return lower.contains("4k") || lower.contains("2160") || lower.contains("uhd")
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
        if (abs(la - lb) > maxDist) return false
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
