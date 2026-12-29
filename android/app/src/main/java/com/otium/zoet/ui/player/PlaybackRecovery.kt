package com.otium.zoet.ui.player

object PlaybackRecovery {
    const val MAX_TRANSIENT_RETRIES = 2
    private const val BASE_RETRY_DELAY_MS = 500L
    private const val MAX_RETRY_DELAY_MS = 4_000L

    private val expiredStatusRegex = Regex("""\b(?:403|410)\b""")
    private val transientStatusRegex = Regex("""\b(?:429|500|502|503|504)\b""")

    fun nextFallbackIndex(
        streamCount: Int,
        triedIndices: Set<Int>,
        currentIndex: Int
    ): Pair<Set<Int>, Int?> {
        if (streamCount <= 0) return triedIndices to null
        val updated = if (currentIndex in 0 until streamCount) {
            triedIndices + currentIndex
        } else {
            triedIndices
        }
        val next = (0 until streamCount).firstOrNull { it !in updated }
        return updated to next
    }

    fun isExpiredLinkError(error: Throwable?, message: String? = null): Boolean {
        val combined = collectMessages(error, message)
        return expiredStatusRegex.containsMatchIn(combined) ||
            "forbidden" in combined ||
            "expired" in combined ||
            ("signature" in combined && "invalid" in combined)
    }

    fun isTransientError(error: Throwable?, message: String? = null): Boolean {
        val combined = collectMessages(error, message)
        return transientStatusRegex.containsMatchIn(combined) ||
            "timeout" in combined ||
            "timed out" in combined ||
            "connection reset" in combined ||
            "broken pipe" in combined ||
            "temporarily" in combined
    }

    fun shouldAttemptTransientRetry(attempt: Int, maxAttempts: Int = MAX_TRANSIENT_RETRIES): Boolean =
        attempt in 0 until maxAttempts

    fun retryDelayMs(attempt: Int): Long {
        val shift = attempt.coerceIn(0, 6)
        return (BASE_RETRY_DELAY_MS * (1L shl shift)).coerceAtMost(MAX_RETRY_DELAY_MS)
    }

    private fun collectMessages(error: Throwable?, extraMessage: String?): String {
        val sb = StringBuilder()
        if (!extraMessage.isNullOrBlank()) {
            sb.append(extraMessage).append(' ')
        }
        var cur = error
        var depth = 0
        while (cur != null && depth < 6) {
            cur.message?.let { sb.append(it).append(' ') }
            cur = cur.cause
            depth++
        }
        return sb.toString().lowercase()
    }
}
