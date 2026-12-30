package com.otium.zoet.ui.player

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.audiofx.LoudnessEnhancer
import androidx.annotation.OptIn
import androidx.core.content.ContextCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.SeekParameters
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.trackselection.DefaultTrackSelector
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy

object ExoPlayerFactory {

    @OptIn(UnstableApi::class)
    fun create(context: Context): ExoPlayer {
        val renderersFactory = DefaultRenderersFactory(context)
            .setEnableDecoderFallback(true)
        val trackSelector = DefaultTrackSelector(context)
        // Sized for 2 GB RAM Android TV SoCs (e.g. TCL P725 / RTD2851) so 1080p/4K streams never trigger GC stalls or OOM.
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 15_000,
                /* maxBufferMs = */ 35_000,
                /* bufferForPlaybackMs = */ 1_500,
                /* bufferForPlaybackAfterRebufferMs = */ 2_500
            )
            .setTargetBufferBytes(16 * 1024 * 1024)
            .setBackBuffer(10_000, true)
            .setPrioritizeTimeOverSizeThresholds(false)
            .build()
        val httpFactory = DefaultHttpDataSource.Factory()
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 Chrome/126.0 Mobile Safari/537.36")
            .setDefaultRequestProperties(mapOf("Referer" to "https://cinemana.shabakaty.com/"))
            .setConnectTimeoutMs(12_000)
            .setReadTimeoutMs(20_000)
            .setAllowCrossProtocolRedirects(true)
        val mediaSourceFactory = DefaultMediaSourceFactory(httpFactory)
            .setLoadErrorHandlingPolicy(DefaultLoadErrorHandlingPolicy(4))

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        val wakeMode = if (
            ContextCompat.checkSelfPermission(context, Manifest.permission.WAKE_LOCK) ==
            PackageManager.PERMISSION_GRANTED
        ) C.WAKE_MODE_NETWORK else C.WAKE_MODE_NONE

        return ExoPlayer.Builder(context, renderersFactory)
            .setTrackSelector(trackSelector)
            .setLoadControl(loadControl)
            .setMediaSourceFactory(mediaSourceFactory)
            .setSeekParameters(SeekParameters.CLOSEST_SYNC)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(wakeMode)
            .build()
    }

    @OptIn(UnstableApi::class)
    fun attachLoudnessEnhancer(audioSessionId: Int, targetGainMb: Int = 600): LoudnessEnhancer? {
        if (audioSessionId == C.AUDIO_SESSION_ID_UNSET || audioSessionId <= 0) return null
        return runCatching {
            LoudnessEnhancer(audioSessionId).apply {
                setTargetGain(targetGainMb.coerceIn(0, 1200))
                enabled = true
            }
        }.getOrNull()
    }

    fun releaseLoudnessEnhancer(enhancer: LoudnessEnhancer?) {
        enhancer ?: return
        runCatching {
            enhancer.enabled = false
            enhancer.release()
        }
    }
}
