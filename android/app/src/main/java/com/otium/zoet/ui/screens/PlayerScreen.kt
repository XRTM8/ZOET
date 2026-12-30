package com.otium.zoet.ui.screens

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.HttpDataSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.data.IntroRange
import com.otium.zoet.data.StreamSource
import com.otium.zoet.data.SubtitleTrack
import com.otium.zoet.ui.player.EpisodesSelectionSheet
import com.otium.zoet.ui.player.ExoPlayerFactory
import com.otium.zoet.ui.player.NextEpisodeOverlay
import com.otium.zoet.ui.player.PlaybackRecovery
import com.otium.zoet.ui.player.PlayerBottomBar
import com.otium.zoet.ui.player.PlayerCenterTransport
import com.otium.zoet.ui.player.PlayerErrorOverlay
import com.otium.zoet.ui.player.PlayerOptionsSheet
import com.otium.zoet.ui.player.PlayerOptionsTab
import com.otium.zoet.ui.player.PlayerSystemUi
import com.otium.zoet.ui.player.PlayerTopBar
import com.otium.zoet.ui.player.SkipIntroCapsule
import com.otium.zoet.ui.player.SubtitleController
import com.otium.zoet.ui.theme.ZoetBorderStrong
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetScrim
import com.otium.zoet.ui.util.ZoetBidi
import kotlinx.coroutines.delay

@OptIn(UnstableApi::class)
@Composable
fun PlayerScreen(
    title: String,
    streams: List<StreamSource>,
    subtitles: List<SubtitleTrack> = emptyList(),
    introRanges: List<IntroRange> = emptyList(),
    onRefreshExpired: () -> Unit = {},
    preferredQuality: String? = null,
    initialResizeMode: Int = 0,
    subtitleSizePreset: Int = 1,
    subtitlePositionPreset: Int = 0,
    initialPositionMs: Long = 0L,
    episodes: List<EpisodeItem> = emptyList(),
    currentEpisodeNumber: Int = 0,
    episodeProgress: Map<String, Float> = emptyMap(),
    hasPreviousEpisode: Boolean = false,
    hasNextEpisode: Boolean = false,
    isLoading: Boolean,
    error: String?,
    onBack: () -> Unit,
    onRetry: () -> Unit = {},
    onPreviousEpisode: () -> Unit = {},
    onNextEpisode: () -> Unit = {},
    onSelectEpisode: (EpisodeItem) -> Unit = {},
    onSelectQuality: (String) -> Unit = {},
    onSelectResizeMode: (Int) -> Unit = {},
    onSelectSubtitleSize: (Int) -> Unit = {},
    onSelectSubtitlePosition: (Int) -> Unit = {},
    onSavePosition: (Long, Long) -> Unit
) {
    val context = LocalContext.current
    val currentOnSavePosition by rememberUpdatedState(onSavePosition)
    val currentOnNextEpisode by rememberUpdatedState(onNextEpisode)
    val currentOnPreviousEpisode by rememberUpdatedState(onPreviousEpisode)
    val rootFocusRequester = remember { FocusRequester() }
    val playFocusRequester = remember { FocusRequester() }
    val retryFocusRequester = remember { FocusRequester() }

    val initialIdx = remember(streams, preferredQuality) {
        if (preferredQuality.isNullOrBlank()) 0
        else streams.indexOfFirst { it.label.equals(preferredQuality, ignoreCase = true) }
            .takeIf { it >= 0 }
            ?: streams.indexOfFirst { it.label.contains(preferredQuality, ignoreCase = true) }
                .coerceAtLeast(0)
    }
    var selectedIndex by remember(streams, title) { mutableIntStateOf(initialIdx) }
    var userSelectedQuality by remember(streams, title) { mutableStateOf(false) }
    var triedIndices by remember(streams, title) { mutableStateOf(emptySet<Int>()) }
    var refreshedExpired by remember(title) { mutableStateOf(false) }
    var resumePositionOverrideMs by remember(title) { mutableLongStateOf(-1L) }
    var activeIntroEndMs by remember(streams, title) { mutableStateOf<Long?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var optionsSheetTab by remember { mutableStateOf<PlayerOptionsTab?>(null) }
    var showEpisodesSheet by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var hudTouchNonce by remember { mutableIntStateOf(0) }
    var selectedSubtitleIndex by remember(subtitles) {
        mutableIntStateOf(if (subtitles.isNotEmpty()) 0 else -1)
    }
    val subtitlesEnabled = selectedSubtitleIndex >= 0
    var showNextOverlay by remember { mutableStateOf(false) }
    var nextOverlayDismissed by remember(streams, title) { mutableStateOf(false) }
    var resizeModeIndex by remember { mutableIntStateOf(initialResizeMode.coerceIn(0, 2)) }
    var userChangedResize by remember { mutableStateOf(false) }
    var audioBoostEnabled by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var nextCountdownSeconds by remember(streams, title) { mutableIntStateOf(10) }
    var playbackFailed by remember(streams, title) { mutableStateOf(false) }
    var appliedInitialSeek by remember(streams, title) { mutableStateOf(false) }
    var gestureHint by remember { mutableStateOf<String?>(null) }
    var hintNonce by remember { mutableIntStateOf(0) }

    // D-pad seek acceleration state
    var lastSeekWallMs by remember { mutableLongStateOf(0L) }
    var seekStreakCount by remember { mutableIntStateOf(0) }
    var accumulatedSeekMs by remember { mutableLongStateOf(0L) }

    var isPlayingState by remember { mutableStateOf(false) }
    var isBufferingState by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var bufferedPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var playerSubtreeHasFocus by remember { mutableStateOf(false) }

    val anySheetOpen = optionsSheetTab != null || showEpisodesSheet

    // Clean split for the cinema top bar: title vs subtle "S1 · E3" subtitle
    val headerTitle = remember(title, currentEpisodeNumber) {
        if (currentEpisodeNumber > 0 && title.contains(" - ")) {
            title.substringBefore(" - ").trim()
        } else {
            title
        }
    }
    val headerSubtitle = remember(episodes, currentEpisodeNumber, title) {
        if (currentEpisodeNumber > 0) {
            val ep = episodes.firstOrNull { it.number == currentEpisodeNumber }
            val prefix = if (ep != null && ep.season > 0) "S${ep.season} · E${ep.number}" else "E$currentEpisodeNumber"
            val epTitle = ep?.title?.trim().orEmpty()
            if (epTitle.isNotEmpty()) "$prefix  ·  $epTitle" else prefix
        } else {
            ""
        }
    }

    val nextEpisodeTitle = remember(episodes, currentEpisodeNumber) {
        val idx = episodes.indexOfFirst { it.number == currentEpisodeNumber }
        if (idx >= 0 && idx + 1 < episodes.size) {
            val ep = episodes[idx + 1]
            ZoetBidi.formatEpisodeLabel(ep.number, ep.title)
        } else ""
    }

    LaunchedEffect(initialIdx) {
        if (!userSelectedQuality && !appliedInitialSeek) {
            selectedIndex = initialIdx
        }
    }

    LaunchedEffect(initialResizeMode) {
        if (!userChangedResize) {
            resizeModeIndex = initialResizeMode.coerceIn(0, 2)
        }
    }

    val resizeModes = listOf(
        AspectRatioFrameLayout.RESIZE_MODE_FIT,
        AspectRatioFrameLayout.RESIZE_MODE_ZOOM,
        AspectRatioFrameLayout.RESIZE_MODE_FILL
    )

    BackHandler {
        when {
            optionsSheetTab != null -> optionsSheetTab = null
            showEpisodesSheet -> showEpisodesSheet = false
            controlsVisible -> controlsVisible = false
            else -> onBack()
        }
    }

    val exoPlayer = remember { ExoPlayerFactory.create(context) }
    var audioSessionId by remember(exoPlayer) { mutableIntStateOf(exoPlayer.audioSessionId) }

    PlayerSystemUi(
        exoPlayer = exoPlayer,
        keepScreenOn = isPlayingState || isBufferingState,
        onSavePosition = currentOnSavePosition
    )

    DisposableEffect(exoPlayer, audioBoostEnabled, audioSessionId) {
        val enhancer = if (audioBoostEnabled) {
            ExoPlayerFactory.attachLoudnessEnhancer(audioSessionId)
        } else null
        onDispose { ExoPlayerFactory.releaseLoudnessEnhancer(enhancer) }
    }

    LaunchedEffect(exoPlayer, playbackSpeed) {
        runCatching { exoPlayer.setPlaybackSpeed(playbackSpeed) }
    }

    // Guarantee focus on frame 0 so the very first remote key press is ALWAYS received.
    LaunchedEffect(Unit) {
        withFrameNanos { }
        runCatching { rootFocusRequester.requestFocus() }
    }

    // Focus retry button if playback fails; otherwise focus center Play/Pause when composed,
    // falling back to rootFocusRequester whenever transport controls are hidden, loading, or buffering.
    val showErrorUi = !isLoading && ((error != null && streams.isEmpty()) || playbackFailed)
    LaunchedEffect(controlsVisible, anySheetOpen, isLoading, isBufferingState, showErrorUi) {
        if (anySheetOpen) return@LaunchedEffect
        // Immediately anchor focus on root so keys during transitions are never dropped.
        if (!controlsVisible || isLoading || isBufferingState) {
            runCatching { rootFocusRequester.requestFocus() }
        }
        withFrameNanos { }
        delay(40)
        when {
            showErrorUi -> {
                val ok = runCatching { retryFocusRequester.requestFocus(); true }.getOrDefault(false)
                if (!ok) runCatching { rootFocusRequester.requestFocus() }
            }
            controlsVisible && !isLoading && !isBufferingState -> {
                var ok = false
                repeat(4) {
                    if (!ok) {
                        ok = runCatching { playFocusRequester.requestFocus(); true }.getOrDefault(false)
                        if (!ok) delay(45)
                    }
                }
                if (!ok) runCatching { rootFocusRequester.requestFocus() }
            }
            else -> runCatching { rootFocusRequester.requestFocus() }
        }
    }

    // Safety net: if focus ever drops out of the player subtree (e.g. a disappearing overlay), reclaim it.
    LaunchedEffect(playerSubtreeHasFocus, anySheetOpen, controlsVisible, isLoading, isBufferingState, showErrorUi) {
        if (!anySheetOpen && !playerSubtreeHasFocus) {
            delay(80)
            if (!anySheetOpen && !playerSubtreeHasFocus) {
                val focused = when {
                    showErrorUi -> runCatching { retryFocusRequester.requestFocus(); true }.getOrDefault(false)
                    controlsVisible && !isLoading && !isBufferingState ->
                        runCatching { playFocusRequester.requestFocus(); true }.getOrDefault(false)
                    else -> false
                }
                if (!focused) runCatching { rootFocusRequester.requestFocus() }
            }
        }
    }

    // Auto-hide HUD after inactivity while playing
    LaunchedEffect(controlsVisible, isPlayingState, anySheetOpen, hudTouchNonce) {
        if (controlsVisible && isPlayingState && !anySheetOpen) {
            delay(4500)
            controlsVisible = false
        }
    }

    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes > 0) {
            delay(sleepTimerMinutes * 60_000L)
            sleepTimerMinutes = 0
            exoPlayer.pause()
            currentOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            gestureHint = "تم إيقاف التشغيل بمؤقت النوم"
            hintNonce += 1
        }
    }

    LaunchedEffect(exoPlayer, introRanges) {
        while (introRanges.isNotEmpty()) {
            if (exoPlayer.playbackState != Player.STATE_IDLE) {
                val pos = exoPlayer.currentPosition
                activeIntroEndMs = introRanges
                    .firstOrNull { pos in it.startMs until it.endMs }
                    ?.endMs
            } else {
                activeIntroEndMs = null
            }
            delay(500)
        }
        activeIntroEndMs = null
    }

    LaunchedEffect(showNextOverlay, hasNextEpisode, nextOverlayDismissed) {
        if (showNextOverlay && hasNextEpisode && !nextOverlayDismissed) {
            nextCountdownSeconds = 10
            while (nextCountdownSeconds > 0) {
                delay(1000)
                nextCountdownSeconds -= 1
            }
            if (showNextOverlay && !nextOverlayDismissed) {
                currentOnNextEpisode()
            }
        }
    }

    LaunchedEffect(hintNonce) {
        if (gestureHint != null) {
            delay(1000)
            gestureHint = null
            accumulatedSeekMs = 0L
            seekStreakCount = 0
        }
    }

    LaunchedEffect(exoPlayer, hasNextEpisode, nextOverlayDismissed, isPlayingState, controlsVisible) {
        while (true) {
            if (exoPlayer.playbackState != Player.STATE_IDLE && (isPlayingState || controlsVisible)) {
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                val buf = exoPlayer.bufferedPosition.coerceAtLeast(pos)
                durationMs = dur
                currentPosMs = pos
                bufferedPosMs = buf
                isPlayingState = exoPlayer.isPlaying
                showNextOverlay = hasNextEpisode && !nextOverlayDismissed &&
                    dur > 30_000L && pos > 0L && (dur - pos) <= 15_000L
            } else if (exoPlayer.playbackState == Player.STATE_IDLE) {
                showNextOverlay = false
            }
            delay(if (controlsVisible) 400L else 1000L)
        }
    }

    LaunchedEffect(exoPlayer) {
        while (true) {
            delay(10_000)
            if (exoPlayer.isPlaying) {
                currentOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            }
        }
    }

    LaunchedEffect(selectedSubtitleIndex, subtitles) {
        SubtitleController.applySelection(exoPlayer, subtitles, selectedSubtitleIndex)
    }

    DisposableEffect(exoPlayer, hasNextEpisode, streams, subtitles) {
        val listener = object : Player.Listener {
            override fun onAudioSessionIdChanged(newSessionId: Int) {
                audioSessionId = newSessionId
            }

            override fun onTracksChanged(tracks: Tracks) {
                if (subtitles.isNotEmpty() && selectedSubtitleIndex >= 0) {
                    SubtitleController.applySelection(exoPlayer, subtitles, selectedSubtitleIndex)
                }
            }

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                isPlayingState = isPlaying
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBufferingState = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_READY) {
                    appliedInitialSeek = true
                    resumePositionOverrideMs = -1L
                }
                if (playbackState == Player.STATE_ENDED && hasNextEpisode) {
                    currentOnNextEpisode()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBufferingState = false
                val httpCode = (error.cause as? HttpDataSource.InvalidResponseCodeException)?.responseCode
                val isExpired = httpCode == 403 || httpCode == 410 ||
                    PlaybackRecovery.isExpiredLinkError(error, error.message)
                if (isExpired && !refreshedExpired) {
                    refreshedExpired = true
                    resumePositionOverrideMs = runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(-1L)
                    gestureHint = "جاري تجديد رابط البث…"
                    hintNonce += 1
                    onRefreshExpired()
                    return
                }
                val (updatedTried, nextIndex) = PlaybackRecovery.nextFallbackIndex(
                    streamCount = streams.size,
                    triedIndices = triedIndices,
                    currentIndex = selectedIndex
                )
                triedIndices = updatedTried
                if (nextIndex != null) {
                    resumePositionOverrideMs = runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(-1L)
                    selectedIndex = nextIndex
                    gestureHint = "تبديل تلقائي إلى ${streams[nextIndex].label}"
                    hintNonce += 1
                } else {
                    playbackFailed = true
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose { exoPlayer.removeListener(listener) }
    }

    LaunchedEffect(streams, subtitles, selectedIndex, retryNonce) {
        val source = streams.getOrNull(selectedIndex) ?: return@LaunchedEffect
        if (!source.url.startsWith("http", ignoreCase = true)) {
            playbackFailed = true
            return@LaunchedEffect
        }
        val pos = when {
            resumePositionOverrideMs >= 0L -> resumePositionOverrideMs
            !appliedInitialSeek -> initialPositionMs.coerceAtLeast(0L)
            else -> runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
        }
        val subConfigs = subtitles.mapIndexedNotNull { idx, sub ->
            if (!sub.url.startsWith("http", ignoreCase = true)) return@mapIndexedNotNull null
            val builder = MediaItem.SubtitleConfiguration.Builder(Uri.parse(sub.url))
                .setMimeType(SubtitleController.mimeType(sub.url))
                .setLanguage(sub.lang)
                .setLabel(sub.label)
            if (idx == 0) builder.setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            builder.build()
        }
        val mediaItem = MediaItem.Builder()
            .setUri(source.url)
            .setSubtitleConfigurations(subConfigs)
            .build()
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.prepare()
        if (pos > 0L) exoPlayer.seekTo(pos)
        exoPlayer.playWhenReady = true
    }

    fun showHint(text: String) {
        gestureHint = text
        hintNonce += 1
    }

    fun seekBy(deltaMs: Long, accelerate: Boolean = true) {
        val now = System.currentTimeMillis()
        val sameDirection = (accumulatedSeekMs >= 0L && deltaMs >= 0L) || (accumulatedSeekMs <= 0L && deltaMs <= 0L)
        val step = if (accelerate && sameDirection && (now - lastSeekWallMs) < 750L) {
            seekStreakCount += 1
            val mult = when {
                seekStreakCount >= 6 -> 3L
                seekStreakCount >= 3 -> 2L
                else -> 1L
            }
            deltaMs * mult
        } else {
            seekStreakCount = 0
            accumulatedSeekMs = 0L
            deltaMs
        }
        lastSeekWallMs = now
        accumulatedSeekMs += step

        val maxDuration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (exoPlayer.currentPosition + step).coerceIn(0L, maxDuration)
        exoPlayer.seekTo(target)
        currentPosMs = target
        val sign = if (accumulatedSeekMs >= 0L) "+" else "-"
        val totalSec = kotlin.math.abs(accumulatedSeekMs) / 1000L
        showHint("$sign${totalSec}ث  ·  ${ZoetBidi.formatTimeMs(target)}")
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            showHint("إيقاف مؤقت")
        } else {
            exoPlayer.play()
            showHint("تشغيل")
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .onFocusChanged { playerSubtreeHasFocus = it.hasFocus }
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                hudTouchNonce += 1
                val centerControlsMounted = controlsVisible && !isLoading && !isBufferingState && !showErrorUi
                when (event.key) {
                    Key.MediaPlayPause, Key.Spacebar -> {
                        togglePlayPause()
                        controlsVisible = true
                        true
                    }
                    Key.MediaPlay -> {
                        if (!exoPlayer.isPlaying) {
                            exoPlayer.play()
                            showHint("تشغيل")
                        }
                        controlsVisible = true
                        true
                    }
                    Key.MediaPause -> {
                        if (exoPlayer.isPlaying) {
                            exoPlayer.pause()
                            showHint("إيقاف مؤقت")
                        }
                        controlsVisible = true
                        true
                    }
                    Key.MediaFastForward -> {
                        seekBy(30_000L, accelerate = true)
                        true
                    }
                    Key.MediaRewind -> {
                        seekBy(-30_000L, accelerate = true)
                        true
                    }
                    Key.MediaNext, Key.ChannelUp -> {
                        if (hasNextEpisode) {
                            currentOnNextEpisode()
                            true
                        } else false
                    }
                    Key.MediaPrevious, Key.ChannelDown -> {
                        if (hasPreviousEpisode) {
                            currentOnPreviousEpisode()
                            true
                        } else false
                    }
                    Key.Menu -> {
                        if (episodes.isNotEmpty()) {
                            showEpisodesSheet = !showEpisodesSheet
                            true
                        } else false
                    }
                    Key.Captions -> {
                        if (subtitles.size > 1) {
                            optionsSheetTab = if (optionsSheetTab == PlayerOptionsTab.SUBTITLES) null else PlayerOptionsTab.SUBTITLES
                            true
                        } else if (subtitles.isNotEmpty()) {
                            val next = if (subtitlesEnabled) -1 else 0
                            selectedSubtitleIndex = next
                            showHint(if (next >= 0) "الترجمة مفعلة" else "الترجمة متوقفة")
                            true
                        } else false
                    }
                    Key.Info -> {
                        controlsVisible = !controlsVisible
                        true
                    }
                    Key.DirectionRight -> {
                        if (!controlsVisible || (!centerControlsMounted && !showErrorUi)) {
                            seekBy(10_000L, accelerate = true)
                            true
                        } else false
                    }
                    Key.DirectionLeft -> {
                        if (!controlsVisible || (!centerControlsMounted && !showErrorUi)) {
                            seekBy(-10_000L, accelerate = true)
                            true
                        } else false
                    }
                    Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                        if (!controlsVisible) {
                            togglePlayPause()
                            controlsVisible = true
                            true
                        } else if (!centerControlsMounted && !showErrorUi) {
                            togglePlayPause()
                            true
                        } else false
                    }
                    Key.DirectionUp, Key.DirectionDown -> {
                        if (!controlsVisible) {
                            controlsVisible = true
                            true
                        } else false
                    }
                    else -> false
                }
            }
    ) {
        if (streams.isNotEmpty()) {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        isFocusable = false
                        isFocusableInTouchMode = false
                        SubtitleController.configureSubtitleView(
                            subtitleView,
                            isTv = true,
                            resizeModeIndex = resizeModeIndex,
                            sizePreset = subtitleSizePreset,
                            positionPreset = subtitlePositionPreset,
                            controlsVisible = controlsVisible
                        )
                        layoutParams = FrameLayout.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                    }
                },
                update = { view ->
                    view.resizeMode = resizeModes[resizeModeIndex]
                    runCatching {
                        view.subtitleView?.apply {
                            setFractionalTextSize(SubtitleController.textSizeFraction(subtitleSizePreset))
                            setBottomPaddingFraction(
                                SubtitleController.bottomPaddingFraction(
                                    isTv = true,
                                    resizeModeIndex = resizeModeIndex,
                                    positionPreset = subtitlePositionPreset,
                                    controlsVisible = controlsVisible
                                )
                            )
                        }
                    }
                },
                onRelease = { view ->
                    view.player = null
                },
                modifier = Modifier.fillMaxSize()
            )
        }

        // Zone 1: Clean top bar
        AnimatedVisibility(
            visible = controlsVisible && !showErrorUi,
            enter = ZoetMotion.osdTopEnter,
            exit = ZoetMotion.osdTopExit,
            modifier = Modifier.align(Alignment.TopCenter)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PlayerTopBar(
                    title = headerTitle,
                    subtitle = headerSubtitle,
                    onBack = onBack
                )
            }
        }

        // Zone 2: Wide open center transport (hidden while buffering or showing hint)
        AnimatedVisibility(
            visible = controlsVisible && !showErrorUi && !isLoading && !isBufferingState,
            enter = fadeIn() + scaleIn(initialScale = 0.94f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier.align(Alignment.Center)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PlayerCenterTransport(
                    isPlaying = isPlayingState,
                    playFocusRequester = playFocusRequester,
                    onRewind = {
                        hudTouchNonce += 1
                        seekBy(-10_000L, accelerate = true)
                    },
                    onTogglePlayPause = {
                        hudTouchNonce += 1
                        togglePlayPause()
                    },
                    onForward = {
                        hudTouchNonce += 1
                        seekBy(10_000L, accelerate = true)
                    }
                )
            }
        }

        // Zone 3: Calm bottom dock
        AnimatedVisibility(
            visible = controlsVisible && !showErrorUi,
            enter = ZoetMotion.osdBottomEnter,
            exit = ZoetMotion.osdBottomExit,
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                PlayerBottomBar(
                    isPlaying = isPlayingState,
                    positionMs = currentPosMs,
                    durationMs = durationMs,
                    bufferedPositionMs = bufferedPosMs,
                    hasPreviousEpisode = hasPreviousEpisode,
                    hasNextEpisode = hasNextEpisode,
                    hasEpisodes = episodes.isNotEmpty(),
                    hasSubtitles = subtitles.isNotEmpty(),
                    subtitlesEnabled = subtitlesEnabled,
                    onRewind = {
                        hudTouchNonce += 1
                        seekBy(-10_000L, accelerate = true)
                    },
                    onTogglePlayPause = {
                        hudTouchNonce += 1
                        togglePlayPause()
                    },
                    onForward = {
                        hudTouchNonce += 1
                        seekBy(10_000L, accelerate = true)
                    },
                    onPreviousEpisode = currentOnPreviousEpisode,
                    onNextEpisode = currentOnNextEpisode,
                    onOpenEpisodesSheet = { showEpisodesSheet = true },
                    onOpenSubtitlesTab = {
                        if (subtitles.size > 1) {
                            optionsSheetTab = PlayerOptionsTab.SUBTITLES
                        } else {
                            val next = if (subtitlesEnabled) -1 else 0
                            selectedSubtitleIndex = next
                            showHint(if (next >= 0) "الترجمة مفعلة" else "الترجمة متوقفة")
                        }
                    },
                    onOpenOptionsSheet = {
                        optionsSheetTab = if (streams.size > 1) PlayerOptionsTab.QUALITY else PlayerOptionsTab.SPEED
                    }
                )
            }
        }

        // Contextual floating Skip Intro pill
        AnimatedVisibility(
            visible = activeIntroEndMs != null && !showErrorUi,
            enter = ZoetMotion.capsuleEnter,
            exit = ZoetMotion.capsuleExit,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                SkipIntroCapsule(
                    controlsVisible = controlsVisible,
                    onSkip = {
                        val targetEnd = activeIntroEndMs ?: return@SkipIntroCapsule
                        exoPlayer.seekTo(targetEnd)
                        activeIntroEndMs = null
                        showHint("تم تخطي الشارة")
                    }
                )
            }
        }

        // Contextual floating Next Episode countdown card
        AnimatedVisibility(
            visible = showNextOverlay && hasNextEpisode && !showErrorUi,
            enter = ZoetMotion.capsuleEnter,
            exit = ZoetMotion.capsuleExit,
            modifier = Modifier.fillMaxSize()
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                NextEpisodeOverlay(
                    countdownSeconds = nextCountdownSeconds,
                    nextEpisodeTitle = nextEpisodeTitle,
                    totalCountdownSeconds = 10,
                    controlsVisible = controlsVisible,
                    onNext = currentOnNextEpisode,
                    onDismiss = {
                        nextOverlayDismissed = true
                        showNextOverlay = false
                    }
                )
            }
        }

        // Subtle centered seek/action feedback pill
        AnimatedVisibility(
            visible = gestureHint != null,
            enter = fadeIn() + scaleIn(initialScale = 0.92f),
            exit = fadeOut() + scaleOut(targetScale = 0.94f),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 84.dp)
        ) {
            gestureHint?.let { hint ->
                Surface(
                    color = ZoetScrim,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ZoetBorderStrong)
                ) {
                    Text(
                        text = hint,
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
                    )
                }
            }
        }

        if (isLoading || (isBufferingState && !showErrorUi)) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 3.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(44.dp)
            )
        } else if (showErrorUi) {
            PlayerErrorOverlay(
                message = error ?: "تعذر تشغيل الفيديو",
                hasMultipleQualities = streams.size > 1,
                retryFocusRequester = retryFocusRequester,
                onRetry = {
                    playbackFailed = false
                    refreshedExpired = false
                    triedIndices = emptySet()
                    resumePositionOverrideMs = runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(-1L)
                    retryNonce += 1
                    onRetry()
                },
                onOpenQualitySheet = { optionsSheetTab = PlayerOptionsTab.QUALITY }
            )
        }
    }

    optionsSheetTab?.let { initialTab ->
        PlayerOptionsSheet(
            initialTab = initialTab,
            streams = streams,
            selectedStreamIndex = selectedIndex,
            subtitles = subtitles,
            selectedSubtitleIndex = selectedSubtitleIndex,
            subtitleSizePreset = subtitleSizePreset,
            subtitlePositionPreset = subtitlePositionPreset,
            playbackSpeed = playbackSpeed,
            resizeModeIndex = resizeModeIndex,
            audioBoostEnabled = audioBoostEnabled,
            sleepTimerMinutes = sleepTimerMinutes,
            onSelectStream = { idx, source ->
                userSelectedQuality = true
                playbackFailed = false
                resumePositionOverrideMs = runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(-1L)
                selectedIndex = idx
                onSelectQuality(source.label)
                showHint("الجودة: ${source.label}")
                optionsSheetTab = null
            },
            onSelectSubtitle = { idx ->
                selectedSubtitleIndex = idx
                showHint(
                    if (idx < 0) "الترجمة متوقفة"
                    else subtitles[idx].label.ifBlank { subtitles[idx].lang.ifBlank { "ترجمة ${idx + 1}" } }
                )
            },
            onChangeSubtitleSize = onSelectSubtitleSize,
            onChangeSubtitlePosition = onSelectSubtitlePosition,
            onSelectSpeed = { speed ->
                playbackSpeed = speed
                showHint(if (speed == 1.0f) "السرعة: 1×" else "السرعة: ${speed}×")
            },
            onSelectResizeMode = { mode ->
                userChangedResize = true
                resizeModeIndex = mode
                onSelectResizeMode(mode)
            },
            onToggleAudioBoost = {
                audioBoostEnabled = !audioBoostEnabled
                showHint(if (audioBoostEnabled) "تعزيز الصوت مفعل" else "الصوت القياسي")
            },
            onSelectSleepTimer = { mins ->
                sleepTimerMinutes = mins
                showHint(if (mins == 0) "إلغاء مؤقت النوم" else "مؤقت النوم: $mins دقيقة")
            },
            onDismiss = { optionsSheetTab = null }
        )
    }

    if (showEpisodesSheet && episodes.isNotEmpty()) {
        EpisodesSelectionSheet(
            episodes = episodes,
            currentEpisodeNumber = currentEpisodeNumber,
            episodeProgress = episodeProgress,
            onSelect = { ep ->
                showEpisodesSheet = false
                onSelectEpisode(ep)
            },
            onDismiss = { showEpisodesSheet = false }
        )
    }
}
