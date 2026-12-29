package com.otium.zoet.ui.player

import androidx.annotation.OptIn
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.media3.common.C
import androidx.media3.common.MimeTypes
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.SubtitleView
import com.otium.zoet.data.SubtitleTrack

object SubtitleController {
    private const val RLI = '\u2067'
    private const val PDI = '\u2069'

    fun mimeType(url: String): String {
        val clean = url.substringBefore('?').substringBefore('#').lowercase()
        return when {
            clean.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            clean.endsWith(".ass") || clean.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            clean.endsWith(".ttml") || clean.endsWith(".dfxp") || clean.endsWith(".xml") -> MimeTypes.APPLICATION_TTML
            clean.endsWith(".vtt") || clean.endsWith(".webvtt") -> MimeTypes.TEXT_VTT
            else -> MimeTypes.TEXT_VTT
        }
    }

    fun textSizeFraction(sizePreset: Int): Float = when (sizePreset) {
        0 -> 0.036f
        2 -> 0.052f
        else -> 0.044f
    }

    fun bottomPaddingFraction(
        isTv: Boolean,
        resizeModeIndex: Int,
        positionPreset: Int = 0,
        controlsVisible: Boolean = false
    ): Float {
        if (controlsVisible) {
            return if (isTv) 0.32f else 0.22f
        }
        val base = when {
            isTv && resizeModeIndex == 1 -> 0.13f
            isTv -> 0.10f
            resizeModeIndex == 1 -> 0.12f
            else -> 0.09f
        }
        val lifted = if (positionPreset == 1) base + 0.04f else base
        return lifted.coerceIn(0.06f, 0.24f)
    }

    fun formatCueForRtl(raw: String): String {
        if (raw.isEmpty()) return raw
        val hasArabic = raw.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\u08A0'..'\u08FF' }
        return if (hasArabic && raw.first() != RLI) "$RLI$raw$PDI" else raw
    }

    fun findPreferredTrackIndex(subtitles: List<SubtitleTrack>, preferredLang: String = "ar"): Int {
        if (subtitles.isEmpty()) return -1
        val target = canonicalLang(preferredLang)
        val exact = subtitles.indexOfFirst { canonicalLang(it.lang) == target }
        return if (exact >= 0) exact else 0
    }

    @OptIn(UnstableApi::class)
    fun configureSubtitleView(
        view: SubtitleView?,
        isTv: Boolean,
        resizeModeIndex: Int,
        sizePreset: Int = 1,
        positionPreset: Int = 0,
        controlsVisible: Boolean = false,
        textColor: Color = Color.White,
        backgroundAlpha: Float = 0f
    ) {
        view ?: return
        runCatching {
            val safeBgAlpha = backgroundAlpha.coerceIn(0f, 0.9f)
            val bgColor = if (safeBgAlpha > 0f) {
                Color.Black.copy(alpha = safeBgAlpha).toArgb()
            } else {
                Color.Transparent.toArgb()
            }
            val edgeType = if (safeBgAlpha > 0.05f) {
                CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW
            } else {
                CaptionStyleCompat.EDGE_TYPE_OUTLINE
            }
            view.apply {
                setApplyEmbeddedStyles(false)
                setApplyEmbeddedFontSizes(false)
                setFractionalTextSize(textSizeFraction(sizePreset))
                setBottomPaddingFraction(
                    bottomPaddingFraction(isTv, resizeModeIndex, positionPreset, controlsVisible)
                )
                setStyle(
                    CaptionStyleCompat(
                        textColor.toArgb(),
                        bgColor,
                        Color.Transparent.toArgb(),
                        edgeType,
                        Color.Black.toArgb(),
                        null
                    )
                )
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun applySelection(player: ExoPlayer, subtitles: List<SubtitleTrack>, index: Int) {
        runCatching {
            val builder = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
            if (index < 0 || index >= subtitles.size) {
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
            } else {
                val target = subtitles[index]
                val targetLang = canonicalLang(target.lang)
                builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
                val textGroups = player.currentTracks.groups
                    .filter { it.type == C.TRACK_TYPE_TEXT && it.length > 0 }
                val matchedGroup = textGroups.firstOrNull { group ->
                    val fmt = group.getTrackFormat(0)
                    target.label.isNotBlank() && fmt.label.equals(target.label, ignoreCase = true)
                } ?: textGroups.firstOrNull { group ->
                    val fmt = group.getTrackFormat(0)
                    targetLang.isNotEmpty() && canonicalLang(fmt.language) == targetLang
                } ?: textGroups.getOrNull(index)

                if (matchedGroup != null) {
                    builder.setOverrideForType(TrackSelectionOverride(matchedGroup.mediaTrackGroup, 0))
                } else if (target.lang.isNotBlank()) {
                    builder.setPreferredTextLanguage(target.lang)
                }
            }
            player.trackSelectionParameters = builder.build()
        }
    }

    @OptIn(UnstableApi::class)
    fun clearSelection(player: ExoPlayer?) {
        player ?: return
        runCatching {
            player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
                .clearOverridesOfType(C.TRACK_TYPE_TEXT)
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
                .build()
        }
    }

    private fun canonicalLang(raw: String?): String {
        val base = raw?.trim()?.lowercase()?.substringBefore('-')?.substringBefore('_').orEmpty()
        return when (base) {
            "ar", "ara", "arabic", "العربية" -> "ar"
            "en", "eng", "english", "الإنجليزية", "الانجليزية" -> "en"
            else -> base
        }
    }
}
