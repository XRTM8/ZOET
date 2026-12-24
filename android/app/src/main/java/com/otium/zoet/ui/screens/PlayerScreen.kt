package com.otium.zoet.ui.screens

import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.data.IntroRange
import com.otium.zoet.data.StreamSource
import com.otium.zoet.data.SubtitleTrack
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.player.EpisodesSelectionSheet
import com.otium.zoet.ui.player.ExoPlayerFactory
import com.otium.zoet.ui.player.NextEpisodeOverlay
import com.otium.zoet.ui.player.PlaybackRecovery
import com.otium.zoet.ui.player.PlayerBottomBar
import com.otium.zoet.ui.player.PlayerSystemUi
import com.otium.zoet.ui.player.PlayerTopBar
import com.otium.zoet.ui.player.QualitySelectionSheet
import com.otium.zoet.ui.player.SubtitleController
import com.otium.zoet.ui.player.SubtitleSelectionSheet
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
    val retryFocusRequester = remember { FocusRequester() }

    val initialIdx = remember(streams, preferredQuality) {
        if (preferredQuality.isNullOrBlank()) 0
        else streams.indexOfFirst { it.label.equals(preferredQuality, ignoreCase = true) }.coerceAtLeast(0)
    }
    var selectedIndex by remember(streams) { mutableIntStateOf(initialIdx) }
    var userSelectedQuality by remember(streams) { mutableStateOf(false) }
    var triedIndices by remember(streams) { mutableStateOf(emptySet<Int>()) }
    var refreshedExpired by remember(title) { mutableStateOf(false) }
    var activeIntroEndMs by remember(streams, title) { mutableStateOf<Long?>(null) }
    var retryNonce by remember { mutableIntStateOf(0) }
    var showQualitySheet by remember { mutableStateOf(false) }
    var showSubtitleSheet by remember { mutableStateOf(false) }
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
    var sleepTimerMinutes by remember { mutableIntStateOf(0) }
    var nextCountdownSeconds by remember(streams, title) { mutableIntStateOf(10) }
    var playbackFailed by remember(streams) { mutableStateOf(false) }
    var appliedInitialSeek by remember(streams) { mutableStateOf(false) }
    var gestureHint by remember { mutableStateOf<String?>(null) }

    var isPlayingState by remember { mutableStateOf(false) }
    var currentPosMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }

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
    val resizeLabels = listOf("ملاءمة", "ملء الشاشة", "تمديد")

    BackHandler {
        when {
            showEpisodesSheet -> showEpisodesSheet = false
            showSubtitleSheet -> showSubtitleSheet = false
            showQualitySheet -> showQualitySheet = false
            controlsVisible -> controlsVisible = false
            else -> onBack()
        }
    }

    val exoPlayer = remember { ExoPlayerFactory.create(context) }
    var audioSessionId by remember(exoPlayer) { mutableIntStateOf(exoPlayer.audioSessionId) }

    PlayerSystemUi(
        exoPlayer = exoPlayer,
        keepScreenOn = isPlayingState,
        onSavePosition = currentOnSavePosition
    )

    DisposableEffect(exoPlayer, audioBoostEnabled, audioSessionId) {
        val enhancer = if (audioBoostEnabled) {
            ExoPlayerFactory.attachLoudnessEnhancer(audioSessionId)
        } else null
        onDispose { runCatching { enhancer?.release() } }
    }

    // Restore root focus whenever HUD hides so remote keys keep working reliably
    LaunchedEffect(controlsVisible) {
        if (!controlsVisible) {
            runCatching { rootFocusRequester.requestFocus() }
        }
    }

    // Auto-hide HUD after inactivity while playing
    LaunchedEffect(controlsVisible, isPlayingState, showQualitySheet, showSubtitleSheet, showEpisodesSheet, hudTouchNonce) {
        if (controlsVisible && isPlayingState && !showQualitySheet && !showSubtitleSheet && !showEpisodesSheet) {
            delay(4500)
            controlsVisible = false
        }
    }

    // Focus retry button if playback fails
    val showErrorUi = !isLoading && ((error != null && streams.isEmpty()) || playbackFailed)
    LaunchedEffect(showErrorUi) {
        if (showErrorUi) {
            runCatching { retryFocusRequester.requestFocus() }
        }
    }

    LaunchedEffect(sleepTimerMinutes) {
        if (sleepTimerMinutes > 0) {
            delay(sleepTimerMinutes * 60_000L)
            sleepTimerMinutes = 0
            exoPlayer.pause()
            currentOnSavePosition(exoPlayer.currentPosition, exoPlayer.duration.coerceAtLeast(0L))
            gestureHint = "تم إيقاف التشغيل بمؤقت النوم"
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

    LaunchedEffect(gestureHint) {
        if (gestureHint != null) {
            delay(900)
            gestureHint = null
        }
    }

    LaunchedEffect(exoPlayer, hasNextEpisode, nextOverlayDismissed, isPlayingState, controlsVisible) {
        while (true) {
            if (exoPlayer.playbackState != Player.STATE_IDLE && (isPlayingState || controlsVisible)) {
                val dur = exoPlayer.duration.coerceAtLeast(0L)
                val pos = exoPlayer.currentPosition.coerceAtLeast(0L)
                durationMs = dur
                currentPosMs = pos
                isPlayingState = exoPlayer.isPlaying
                showNextOverlay = hasNextEpisode && !nextOverlayDismissed &&
                    dur > 30_000L && pos > 0L && (dur - pos) <= 15_000L
            } else if (exoPlayer.playbackState == Player.STATE_IDLE) {
                showNextOverlay = false
            }
            delay(1000)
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
                if (playbackState == Player.STATE_READY) {
                    appliedInitialSeek = true
                }
                if (playbackState == Player.STATE_ENDED && hasNextEpisode) {
                    currentOnNextEpisode()
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                val is403 = error.cause?.message?.contains("403") == true ||
                    error.message?.contains("403") == true
                if (is403 && !refreshedExpired) {
                    refreshedExpired = true
                    gestureHint = "جاري تجديد رابط البث..."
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
                    selectedIndex = nextIndex
                    gestureHint = "تبديل تلقائي إلى ${streams[nextIndex].label}"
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
        val pos = if (!appliedInitialSeek) {
            initialPositionMs.coerceAtLeast(0L)
        } else {
            runCatching { exoPlayer.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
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

    fun seekBy(deltaMs: Long, label: String) {
        val maxDuration = exoPlayer.duration.takeIf { it > 0L } ?: Long.MAX_VALUE
        val target = (exoPlayer.currentPosition + deltaMs).coerceIn(0L, maxDuration)
        exoPlayer.seekTo(target)
        currentPosMs = target
        gestureHint = label
    }

    fun togglePlayPause() {
        if (exoPlayer.isPlaying) {
            exoPlayer.pause()
            gestureHint = "إيقاف مؤقت"
        } else {
            exoPlayer.play()
            gestureHint = "تشغيل"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .focusRequester(rootFocusRequester)
            .focusable()
            .onPreviewKeyEvent { event ->
                if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                hudTouchNonce += 1
                when (event.key) {
                    Key.MediaPlayPause, Key.Spacebar -> {
                        togglePlayPause()
                        controlsVisible = true
                        true
                    }
                    Key.MediaFastForward -> {
                        seekBy(30_000L, "+30ث")
                        true
                    }
                    Key.MediaRewind -> {
                        seekBy(-30_000L, "-30ث")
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
                            showSubtitleSheet = !showSubtitleSheet
                            true
                        } else if (subtitles.isNotEmpty()) {
                            val next = if (subtitlesEnabled) -1 else 0
                            selectedSubtitleIndex = next
                            gestureHint = if (next >= 0) "الترجمة مفعلة" else "الترجمة متوقفة"
                            true
                        } else false
                    }
                    Key.DirectionRight -> {
                        if (!controlsVisible) {
                            seekBy(10_000L, "+10ث")
                            true
                        } else false
                    }
                    Key.DirectionLeft -> {
                        if (!controlsVisible) {
                            seekBy(-10_000L, "-10ث")
                            true
                        } else false
                    }
                    Key.DirectionCenter, Key.Enter -> {
                        if (!controlsVisible) {
                            togglePlayPause()
                            controlsVisible = true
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

        if (controlsVisible && !showErrorUi) {
            PlayerTopBar(
                title = title,
                audioBoostEnabled = audioBoostEnabled,
                hasSubtitles = subtitles.isNotEmpty(),
                subtitlesEnabled = subtitlesEnabled,
                hasPreviousEpisode = hasPreviousEpisode,
                hasNextEpisode = hasNextEpisode,
                hasEpisodes = episodes.isNotEmpty(),
                hasMultipleQualities = streams.size > 1,
                sleepTimerMinutes = sleepTimerMinutes,
                onBack = onBack,
                onToggleAudioBoost = {
                    audioBoostEnabled = !audioBoostEnabled
                    gestureHint = if (audioBoostEnabled) "تعزيز الصوت مفعل" else "الصوت القياسي"
                },
                onCycleSleepTimer = {
                    val options = listOf(0, 15, 30, 60)
                    val next = options[(options.indexOf(sleepTimerMinutes) + 1) % options.size]
                    sleepTimerMinutes = next
                    gestureHint = if (next == 0) "إلغاء مؤقت النوم" else "مؤقت النوم: $next دقيقة"
                },
                onToggleSubtitles = {
                    if (subtitles.size > 1) {
                        showSubtitleSheet = true
                    } else {
                        val next = if (subtitlesEnabled) -1 else 0
                        selectedSubtitleIndex = next
                        gestureHint = if (next >= 0) "الترجمة مفعلة" else "الترجمة متوقفة"
                    }
                },
                onPreviousEpisode = currentOnPreviousEpisode,
                onNextEpisode = currentOnNextEpisode,
                onOpenEpisodesSheet = { showEpisodesSheet = true },
                onCycleResize = {
                    val next = (resizeModeIndex + 1) % resizeModes.size
                    userChangedResize = true
                    resizeModeIndex = next
                    onSelectResizeMode(next)
                    gestureHint = resizeLabels[next]
                },
                onOpenQualitySheet = { showQualitySheet = true }
            )

            PlayerBottomBar(
                isPlaying = isPlayingState,
                positionMs = currentPosMs,
                durationMs = durationMs,
                onRewind = {
                    hudTouchNonce += 1
                    seekBy(-10_000L, "-10ث")
                },
                onTogglePlayPause = {
                    hudTouchNonce += 1
                    togglePlayPause()
                },
                onForward = {
                    hudTouchNonce += 1
                    seekBy(10_000L, "+10ث")
                }
            )
        }

        if (activeIntroEndMs != null) {
            val targetEnd = activeIntroEndMs!!
            Button(
                onClick = {
                    exoPlayer.seekTo(targetEnd)
                    activeIntroEndMs = null
                },
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 28.dp, bottom = 96.dp)
                    .tvFocusRing(shape = RoundedCornerShape(18.dp))
            ) {
                Text("تخطي الشارة")
            }
        }

        if (showNextOverlay && hasNextEpisode) {
            NextEpisodeOverlay(
                countdownSeconds = nextCountdownSeconds,
                onNext = currentOnNextEpisode,
                onDismiss = {
                    nextOverlayDismissed = true
                    showNextOverlay = false
                }
            )
        }

        gestureHint?.let { hint ->
            Surface(
                color = Color.Black.copy(alpha = 0.78f),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Text(
                    text = hint,
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                )
            }
        }

        if (isLoading) {
            CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
        } else if (showErrorUi) {
            Column(
                modifier = Modifier.align(Alignment.Center),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(text = error ?: "تعذر تشغيل الفيديو", color = Color.White)
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = {
                        playbackFailed = false
                        triedIndices = emptySet()
                        retryNonce += 1
                        onRetry()
                    },
                    modifier = Modifier
                        .focusRequester(retryFocusRequester)
                        .tvFocusRing(shape = RoundedCornerShape(24.dp))
                ) {
                    Text("إعادة المحاولة")
                }
            }
        }
    }

    if (showQualitySheet) {
        QualitySelectionSheet(
            streams = streams,
            selectedIndex = selectedIndex,
            onSelect = { idx, source ->
                userSelectedQuality = true
                selectedIndex = idx
                onSelectQuality(source.label)
                showQualitySheet = false
            },
            onDismiss = { showQualitySheet = false }
        )
    }

    if (showSubtitleSheet) {
        SubtitleSelectionSheet(
            subtitles = subtitles,
            selectedIndex = selectedSubtitleIndex,
            sizePreset = subtitleSizePreset,
            positionPreset = subtitlePositionPreset,
            onChangeSize = onSelectSubtitleSize,
            onChangePosition = onSelectSubtitlePosition,
            onSelect = { idx ->
                selectedSubtitleIndex = idx
                gestureHint = if (idx < 0) {
                    "الترجمة متوقفة"
                } else {
                    subtitles[idx].label.ifBlank { subtitles[idx].lang.ifBlank { "ترجمة ${idx + 1}" } }
                }
                showSubtitleSheet = false
            },
            onDismiss = { showSubtitleSheet = false }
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
