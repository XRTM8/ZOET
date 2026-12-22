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
    fun mimeType(url: String): String {
        val clean = url.substringBefore('?').lowercase()
        return when {
            clean.endsWith(".srt") -> MimeTypes.APPLICATION_SUBRIP
            clean.endsWith(".ass") || clean.endsWith(".ssa") -> MimeTypes.TEXT_SSA
            clean.endsWith(".ttml") || clean.endsWith(".dfxp") -> MimeTypes.APPLICATION_TTML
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
        return if (positionPreset == 1) (base + 0.04f).coerceAtMost(0.22f) else base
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
            val bgColor = if (backgroundAlpha > 0f) {
                Color.Black.copy(alpha = backgroundAlpha.coerceIn(0f, 0.9f)).toArgb()
            } else {
                Color.Transparent.toArgb()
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
                        CaptionStyleCompat.EDGE_TYPE_DROP_SHADOW,
                        Color.Black.toArgb(),
                        null
                    )
                )
            }
        }
    }

    @OptIn(UnstableApi::class)
    fun applySelection(player: ExoPlayer, subtitles: List<SubtitleTrack>, index: Int) {
        val builder = player.trackSelectionParameters.buildUpon()
            .clearOverridesOfType(C.TRACK_TYPE_TEXT)
        if (index < 0 || index >= subtitles.size) {
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, true)
        } else {
            val target = subtitles[index]
            builder.setTrackTypeDisabled(C.TRACK_TYPE_TEXT, false)
            val textGroups = player.currentTracks.groups.filter { it.type == C.TRACK_TYPE_TEXT }
            val matchedGroup = textGroups.firstOrNull { group ->
                val fmt = group.getTrackFormat(0)
                (target.label.isNotBlank() && fmt.label.equals(target.label, ignoreCase = true)) ||
                    (target.lang.isNotBlank() && fmt.language.equals(target.lang, ignoreCase = true))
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
