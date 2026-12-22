package com.otium.zoet.ui.player

object PlaybackRecovery {
    fun nextFallbackIndex(
        streamCount: Int,
        triedIndices: Set<Int>,
        currentIndex: Int
    ): Pair<Set<Int>, Int?> {
        val updated = triedIndices + currentIndex
        val next = (0 until streamCount).firstOrNull { it !in updated }
        return updated to next
    }
}
