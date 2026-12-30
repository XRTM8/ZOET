package com.otium.zoet.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SubtitlesOff
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.data.StreamSource
import com.otium.zoet.data.SubtitleTrack
import com.otium.zoet.ui.components.CapsuleStyle
import com.otium.zoet.ui.components.TvSlidingSegmentedCapsule
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetBorderStrong
import com.otium.zoet.ui.theme.ZoetError
import com.otium.zoet.ui.theme.ZoetHairline
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetSurfaceSelected
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi
import kotlinx.coroutines.delay
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

private val SPEED_OPTIONS = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
private val RESIZE_LABELS = listOf("ملاءمة", "ملء", "تمديد")
private val SUBTITLE_SIZE_LABELS = listOf("صغير", "متوسط", "كبير")
private val SUBTITLE_POS_LABELS = listOf("عادي", "مرتفع")
private val SLEEP_TIMER_OPTIONS = listOf(0, 15, 30, 60)

private fun formatSpeed(speed: Float): String = when (speed) {
    1.0f -> "1×"
    2.0f -> "2×"
    else -> "${String.format(Locale.US, "%.2f", speed).trimEnd('0').trimEnd('.')}×"
}

enum class PlayerOptionsTab(val label: String) {
    QUALITY("الجودة"),
    SUBTITLES("الترجمة"),
    SPEED("السرعة"),
    ASPECT("العرض"),
    MORE("المزيد")
}

/**
 * Zone 1 — Minimal cinema top bar: Back button + Title (+ optional subtle episode line).
 * No status badge sprawl, no duplicate clock/quality pills.
 */
@Composable
fun BoxScope.PlayerTopBar(
    title: String,
    subtitle: String = "",
    sleepTimerRemainingMinutes: Int = 0,
    onBack: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.TopCenter)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Black.copy(alpha = 0.80f),
                        Color.Black.copy(alpha = 0.28f),
                        Color.Transparent
                    )
                )
            )
            .padding(horizontal = 36.dp, vertical = 24.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        TvGhostIconButton(
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = "رجوع",
            sizeDp = 42,
            onClick = onBack
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleLarge.copy(
                    textDirection = if (ZoetBidi.containsArabic(title)) TextDirection.Rtl else TextDirection.Ltr
                ),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = subtitle,
                    color = Color.White.copy(alpha = 0.68f),
                    style = MaterialTheme.typography.bodySmall.copy(
                        textDirection = if (ZoetBidi.containsArabic(subtitle)) TextDirection.Rtl else TextDirection.Ltr,
                        fontFeatureSettings = "tnum"
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (sleepTimerRemainingMinutes > 0) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color.Black.copy(alpha = 0.60f))
                    .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Icon(
                    Icons.Default.Bedtime,
                    contentDescription = "مؤقت النوم",
                    tint = Color(0xFFF2F2F0),
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = "${sleepTimerRemainingMinutes}د",
                    style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                    color = Color(0xFFF2F2F0)
                )
            }
        }
    }
}

/**
 * Zone 2 — Calm centered cinema transport: -10s / Play-Pause / +10s floating in open breathing room.
 */
@Composable
fun BoxScope.PlayerCenterTransport(
    isPlaying: Boolean,
    playFocusRequester: FocusRequester,
    onRewind: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward: () -> Unit
) {
    Row(
        modifier = Modifier.align(Alignment.Center),
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TvGhostIconButton(
            icon = Icons.Default.Replay10,
            contentDescription = "تأخير 10 ثوان",
            sizeDp = 50,
            onClick = onRewind
        )
        TvPrimaryPlayButton(
            isPlaying = isPlaying,
            modifier = Modifier.focusRequester(playFocusRequester),
            onClick = onTogglePlayPause
        )
        TvGhostIconButton(
            icon = Icons.Default.Forward10,
            contentDescription = "تقديم 10 ثوان",
            sizeDp = 50,
            onClick = onForward
        )
    }
}

/**
 * Zone 3 — Calm bottom dock: full-width sleek seekbar with strictly 2 tabular timestamps
 * (elapsed left, remaining `-MM:SS` right) + ONE balanced single-line control bar.
 */
@Composable
fun BoxScope.PlayerBottomBar(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    bufferedPositionMs: Long = 0L,
    scrubPreviewMs: Long = -1L,
    seekBarFocusRequester: FocusRequester = remember { FocusRequester() },
    onSeekBarFocusChanged: (Boolean) -> Unit = {},
    onScrubStep: (Int) -> Unit = {},
    onCommitScrub: () -> Unit = {},
    hasPreviousEpisode: Boolean = false,
    hasNextEpisode: Boolean = false,
    hasEpisodes: Boolean = false,
    hasSubtitles: Boolean = false,
    subtitlesEnabled: Boolean = false,
    onRewind: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward: () -> Unit,
    onPreviousEpisode: () -> Unit = {},
    onNextEpisode: () -> Unit = {},
    onOpenEpisodesSheet: () -> Unit = {},
    onOpenSubtitlesTab: () -> Unit = {},
    onOpenOptionsSheet: () -> Unit = {}
) {
    val isScrubbing = scrubPreviewMs >= 0L
    val effectivePosMs = if (isScrubbing) scrubPreviewMs else positionMs
    val playProgress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val rawProgress = if (durationMs > 0L) (effectivePosMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val rawBuffered = if (durationMs > 0L) (bufferedPositionMs.toFloat() / durationMs.toFloat()).coerceIn(playProgress, 1f) else 0f
    val remainingMs = (durationMs - effectivePosMs).coerceAtLeast(0L)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color.Transparent,
                        Color.Black.copy(alpha = 0.45f),
                        Color.Black.copy(alpha = 0.88f)
                    )
                )
            )
            .padding(start = 36.dp, end = 36.dp, top = 28.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Sleek seekbar with only 2 tabular timestamps: elapsed left, remaining right
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = ZoetBidi.formatTimeMs(effectivePosMs),
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = Color.White,
                fontWeight = if (isScrubbing) FontWeight.Bold else FontWeight.Medium
            )

            var barFocused by remember { mutableStateOf(false) }
            var barWidthPx by remember { mutableIntStateOf(0) }
            val trackHeightState = animateDpAsState(
                targetValue = if (barFocused || isScrubbing) 8.dp else 4.dp,
                animationSpec = tween(110),
                label = "seekTrackHeight"
            )
            val thumbSizeState = animateDpAsState(
                targetValue = when {
                    isScrubbing -> 18.dp
                    barFocused -> 16.dp
                    else -> 10.dp
                },
                animationSpec = tween(110),
                label = "seekThumbSize"
            )
            val trackBg = Color.White.copy(alpha = if (barFocused || isScrubbing) 0.28f else 0.20f)
            val bufferBg = Color.White.copy(alpha = 0.34f)
            val playGhostBg = Color.White.copy(alpha = 0.45f)
            val thumbRingColor = Color.Black.copy(alpha = 0.65f)

            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(30.dp)
                    .onSizeChanged { barWidthPx = it.width },
                contentAlignment = Alignment.CenterStart
            ) {
                // Single Canvas draw pass — zero child layout passes per playback/scrub tick.
                Canvas(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(30.dp)
                        .focusRequester(seekBarFocusRequester)
                        .onFocusChanged { state ->
                            val f = state.isFocused
                            if (barFocused != f) {
                                barFocused = f
                                onSeekBarFocusChanged(f)
                            }
                        }
                        .focusable()
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionRight -> {
                                    onScrubStep(1)
                                    true
                                }
                                Key.DirectionLeft -> {
                                    onScrubStep(-1)
                                    true
                                }
                                Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                    if (isScrubbing) {
                                        onCommitScrub()
                                    } else {
                                        onTogglePlayPause()
                                    }
                                    true
                                }
                                else -> false
                            }
                        }
                ) {
                    val th = trackHeightState.value.toPx()
                    val ty = (size.height - th) / 2f
                    val tr = CornerRadius(th / 2f, th / 2f)
                    drawRoundRect(
                        color = trackBg,
                        topLeft = Offset(0f, ty),
                        size = Size(size.width, th),
                        cornerRadius = tr
                    )
                    if (rawBuffered > 0f) {
                        drawRoundRect(
                            color = bufferBg,
                            topLeft = Offset(0f, ty),
                            size = Size(size.width * rawBuffered, th),
                            cornerRadius = tr
                        )
                    }
                    if (isScrubbing && playProgress > 0f) {
                        // Subtle ghost showing actual current playback position while thumb scrubs freely
                        drawRoundRect(
                            color = playGhostBg,
                            topLeft = Offset(0f, ty),
                            size = Size(size.width * playProgress, th),
                            cornerRadius = tr
                        )
                    }
                    if (rawProgress > 0f) {
                        drawRoundRect(
                            color = Color.White,
                            topLeft = Offset(0f, ty),
                            size = Size(size.width * rawProgress, th),
                            cornerRadius = tr
                        )
                    }
                    val thumbRadius = thumbSizeState.value.toPx() / 2f
                    val cx = (thumbRadius + (size.width - thumbRadius * 2f) * rawProgress)
                        .coerceIn(thumbRadius, (size.width - thumbRadius).coerceAtLeast(thumbRadius))
                    val cy = size.height / 2f
                    drawCircle(color = Color.White, radius = thumbRadius, center = Offset(cx, cy))
                    if (barFocused || isScrubbing) {
                        drawCircle(
                            color = thumbRingColor,
                            radius = thumbRadius,
                            center = Offset(cx, cy),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }

                // Floating preview pill right above the thumb while scrubbing freely
                if (isScrubbing && barWidthPx > 0) {
                    val pillHalfPx = with(LocalDensity.current) { 38.dp.toPx() }
                    val offsetX = ((barWidthPx * rawProgress) - pillHalfPx)
                        .coerceIn(0f, (barWidthPx - pillHalfPx * 2f).coerceAtLeast(0f))
                        .roundToInt()
                    val offsetY = with(LocalDensity.current) { (-34).dp.roundToPx() }
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(offsetX, offsetY) }
                            .clip(RoundedCornerShape(8.dp))
                            .background(Color(0xF0101010))
                            .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.25f)), RoundedCornerShape(8.dp))
                            .padding(horizontal = 9.dp, vertical = 4.dp)
                    ) {
                        Text(
                            text = ZoetBidi.formatTimeMs(effectivePosMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = Color.White,
                            maxLines = 1
                        )
                    }
                }
            }

            Text(
                text = if (durationMs > 0L) "-${ZoetBidi.formatTimeMs(remainingMs)}" else "--:--",
                style = MaterialTheme.typography.labelLarge.copy(fontFeatureSettings = "tnum"),
                color = Color.White.copy(alpha = 0.78f)
            )
        }

        // Single calm, balanced control bar (max 4–5 clean actions; secondary toggles live in Options)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasPreviousEpisode) {
                    TvGhostIconButton(
                        icon = Icons.Default.SkipPrevious,
                        contentDescription = "الحلقة السابقة",
                        sizeDp = 38,
                        onClick = onPreviousEpisode
                    )
                }
                if (hasEpisodes) {
                    TvGhostActionPill(
                        icon = Icons.AutoMirrored.Filled.List,
                        label = "الحلقات",
                        onClick = onOpenEpisodesSheet
                    )
                }
                if (hasNextEpisode) {
                    TvGhostIconButton(
                        icon = Icons.Default.SkipNext,
                        contentDescription = "الحلقة التالية",
                        sizeDp = 38,
                        onClick = onNextEpisode
                    )
                }
                if (!hasEpisodes && !hasPreviousEpisode && !hasNextEpisode) {
                    TvGhostActionPill(
                        icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        label = if (isPlaying) "إيقاف" else "تشغيل",
                        onClick = onTogglePlayPause
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (hasSubtitles) {
                    TvGhostActionPill(
                        icon = if (subtitlesEnabled) Icons.Default.Subtitles else Icons.Default.SubtitlesOff,
                        label = "الترجمة",
                        active = subtitlesEnabled,
                        onClick = onOpenSubtitlesTab
                    )
                }
                TvGhostActionPill(
                    icon = Icons.Default.Tune,
                    label = "الإعدادات",
                    onClick = onOpenOptionsSheet
                )
            }
        }
    }
}

@Composable
private fun TvPrimaryPlayButton(
    isPlaying: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1.09f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "playBtnScale"
    )
    val bg = if (isFocused) Color(0xFFF2F2F0) else Color(0xFF0A0A0A).copy(alpha = 0.78f)
    val tint = if (isFocused) Color(0xFF050505) else Color(0xFFF2F2F0)
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(68.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(bg)
            .then(
                if (!isFocused) Modifier.border(BorderStroke(1.25.dp, Color.White.copy(alpha = 0.28f)), CircleShape)
                else Modifier
            )
            .onFocusChanged { state ->
                val f = state.isFocused
                if (isFocused != f) isFocused = f
            }
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
            contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
            tint = tint,
            modifier = Modifier.size(34.dp)
        )
    }
}

@Composable
private fun TvGhostIconButton(
    icon: ImageVector,
    contentDescription: String,
    sizeDp: Int = 44,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1.08f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "ghostIconScale"
    )
    val bg = if (isFocused) Color(0xFFF2F2F0) else Color.Black.copy(alpha = 0.58f)
    val tint = if (isFocused) Color(0xFF050505) else Color(0xFFF2F2F0)
    val borderColor = if (isFocused) Color.Transparent else Color.White.copy(alpha = 0.22f)

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(sizeDp.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .background(bg)
            .then(
                if (borderColor.alpha > 0.01f) Modifier.border(BorderStroke(1.dp, borderColor), CircleShape)
                else Modifier
            )
            .onFocusChanged { state ->
                val f = state.isFocused
                if (isFocused != f) isFocused = f
            }
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size((sizeDp * 0.50f).dp)
        )
    }
}

@Composable
private fun TvGhostActionPill(
    icon: ImageVector,
    label: String,
    active: Boolean = false,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "ghostPillScale"
    )
    val bg = when {
        isFocused -> Color(0xFFF2F2F0)
        active -> Color.Black.copy(alpha = 0.68f)
        else -> Color.Black.copy(alpha = 0.46f)
    }
    val fg = when {
        isFocused -> Color(0xFF050505)
        active -> Color(0xFFF2F2F0)
        else -> Color(0xFFF2F2F0).copy(alpha = 0.88f)
    }
    val shape = remember { RoundedCornerShape(20.dp) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(7.dp),
        modifier = modifier
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .background(bg)
            .then(
                if (!isFocused) Modifier.border(
                    BorderStroke(1.dp, Color.White.copy(alpha = if (active) 0.28f else 0.14f)),
                    shape
                ) else Modifier
            )
            .onFocusChanged { state ->
                val f = state.isFocused
                if (isFocused != f) isFocused = f
            }
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp)
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Rtl),
            color = fg,
            fontWeight = if (isFocused || active) FontWeight.Bold else FontWeight.Medium,
            maxLines = 1
        )
    }
}

@Composable
fun BoxScope.SkipIntroCapsule(
    controlsVisible: Boolean = false,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier
) {
    val bottomPadding by animateDpAsState(
        targetValue = if (controlsVisible) 132.dp else 44.dp,
        animationSpec = tween(180),
        label = "skipIntroOffset"
    )
    Surface(
        color = ZoetSurface.copy(alpha = 0.92f),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.22f)),
        modifier = modifier
            .align(Alignment.BottomEnd)
            .padding(end = 36.dp, bottom = bottomPadding)
            .tvFocusableItem(
                shape = RoundedCornerShape(22.dp),
                focusedScale = 1.05f,
                unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                onClick = onSkip
            )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(7.dp)
        ) {
            Icon(
                Icons.Default.SkipNext,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "تخطي الشارة",
                style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Rtl),
                fontWeight = FontWeight.Bold,
                color = Color.White
            )
        }
    }
}

@Composable
fun BoxScope.NextEpisodeOverlay(
    countdownSeconds: Int? = null,
    onNext: () -> Unit,
    onDismiss: () -> Unit,
    nextEpisodeTitle: String = "",
    totalCountdownSeconds: Int = 10,
    controlsVisible: Boolean = false
) {
    val bottomPadding by animateDpAsState(
        targetValue = if (controlsVisible) 132.dp else 44.dp,
        animationSpec = tween(180),
        label = "nextEpOffset"
    )
    val targetFill = if (countdownSeconds != null && totalCountdownSeconds > 0) {
        (countdownSeconds.toFloat() / totalCountdownSeconds.toFloat()).coerceIn(0f, 1f)
    } else 0f
    val animatedFill by animateFloatAsState(
        targetValue = targetFill,
        animationSpec = tween(durationMillis = 900),
        label = "nextEpCountdownFill"
    )

    Surface(
        color = ZoetSurface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(18.dp),
        border = BorderStroke(1.dp, ZoetBorderStrong),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 36.dp, bottom = bottomPadding)
            .widthIn(min = 270.dp, max = 390.dp)
    ) {
        Column(modifier = Modifier.clip(RoundedCornerShape(18.dp))) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (countdownSeconds != null && countdownSeconds > 0) {
                            "التالية خلال $countdownSeconds ث"
                        } else {
                            "الحلقة التالية"
                        },
                        style = MaterialTheme.typography.labelLarge.copy(
                            textDirection = TextDirection.Rtl,
                            fontFeatureSettings = "tnum"
                        ),
                        color = Color.White
                    )
                    if (nextEpisodeTitle.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = nextEpisodeTitle,
                            style = MaterialTheme.typography.labelSmall.copy(
                                textDirection = if (ZoetBidi.containsArabic(nextEpisodeTitle)) TextDirection.Rtl else TextDirection.Ltr
                            ),
                            color = ZoetTextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, ZoetBorderStrong),
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(18.dp))
                ) {
                    Text("إلغاء", color = ZoetTextSecondary)
                }
                Button(
                    onClick = onNext,
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(18.dp), darkGapRing = true)
                ) {
                    Text("تشغيل", fontWeight = FontWeight.Bold)
                }
            }
            if (countdownSeconds != null && totalCountdownSeconds > 0) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.14f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedFill)
                            .height(3.dp)
                            .background(Color.White)
                    )
                }
            }
        }
    }
}

@Composable
fun BoxScope.PlayerErrorOverlay(
    message: String,
    hasMultipleQualities: Boolean,
    retryFocusRequester: FocusRequester,
    onRetry: () -> Unit,
    onOpenQualitySheet: () -> Unit
) {
    Surface(
        color = ZoetSurface.copy(alpha = 0.96f),
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, ZoetBorderStrong),
        modifier = Modifier
            .align(Alignment.Center)
            .widthIn(min = 320.dp, max = 460.dp)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                Icons.Default.ErrorOutline,
                contentDescription = null,
                tint = ZoetError,
                modifier = Modifier.size(36.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Rtl),
                color = Color.White
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Button(
                    onClick = onRetry,
                    shape = RoundedCornerShape(22.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White,
                        contentColor = Color.Black
                    ),
                    modifier = Modifier
                        .focusRequester(retryFocusRequester)
                        .tvFocusRing(shape = RoundedCornerShape(22.dp), darkGapRing = true)
                ) {
                    Text("إعادة المحاولة", fontWeight = FontWeight.Bold)
                }
                if (hasMultipleQualities) {
                    OutlinedButton(
                        onClick = onOpenQualitySheet,
                        shape = RoundedCornerShape(22.dp),
                        border = BorderStroke(1.dp, ZoetBorderStrong),
                        modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(22.dp))
                    ) {
                        Text("تبديل الجودة", color = Color.White)
                    }
                }
            }
        }
    }
}

/**
 * Unified AMOLED Player Settings sheet with animated sliding capsule tabs.
 * Keeps Quality, Subtitles (track + style), Speed, Aspect Fit, Audio Boost, and Sleep Timer
 * cleanly organized out of the video OSD.
 */
@Composable
fun PlayerOptionsSheet(
    initialTab: PlayerOptionsTab,
    streams: List<StreamSource>,
    selectedStreamIndex: Int,
    subtitles: List<SubtitleTrack>,
    selectedSubtitleIndex: Int,
    subtitleSizePreset: Int,
    subtitlePositionPreset: Int,
    playbackSpeed: Float,
    resizeModeIndex: Int,
    audioBoostEnabled: Boolean,
    sleepTimerMinutes: Int,
    sleepTimerRemainingMinutes: Int = 0,
    onSelectStream: (Int, StreamSource) -> Unit,
    onSelectSubtitle: (Int) -> Unit,
    onChangeSubtitleSize: (Int) -> Unit,
    onChangeSubtitlePosition: (Int) -> Unit,
    onSelectSpeed: (Float) -> Unit,
    onSelectResizeMode: (Int) -> Unit,
    onToggleAudioBoost: () -> Unit,
    onSelectSleepTimer: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val tabs = remember(streams.size, subtitles.size) {
        buildList {
            if (streams.size > 1) add(PlayerOptionsTab.QUALITY)
            if (subtitles.isNotEmpty()) add(PlayerOptionsTab.SUBTITLES)
            add(PlayerOptionsTab.SPEED)
            add(PlayerOptionsTab.ASPECT)
            add(PlayerOptionsTab.MORE)
        }
    }
    var activeTab by remember(tabs, initialTab) {
        mutableStateOf(if (initialTab in tabs) initialTab else tabs.first())
    }
    val tabIndex = tabs.indexOf(activeTab).coerceAtLeast(0)
    val tabFocusRequesters = remember(tabs.size) { tabs.map { FocusRequester() } }

    LaunchedEffect(Unit) {
        delay(30)
        runCatching { tabFocusRequesters[tabIndex].requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ZoetSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, ZoetBorderStrong),
            modifier = Modifier
                .widthIn(min = 420.dp, max = 560.dp)
                .fillMaxWidth(0.76f)
                .heightIn(max = 520.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "إعدادات المشغل",
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Rtl),
                        color = Color.White
                    )
                    TvGhostIconButton(
                        icon = Icons.Default.Close,
                        contentDescription = "إغلاق",
                        sizeDp = 34,
                        onClick = onDismiss
                    )
                }

                TvSlidingSegmentedCapsule(
                    options = tabs,
                    selectedIndex = tabIndex,
                    label = { it.label },
                    focusRequesters = tabFocusRequesters,
                    onSelect = { _, tab -> activeTab = tab },
                    style = CapsuleStyle.SOLID_LIGHT,
                    fillWidth = true,
                    horizontalPadding = 8.dp,
                    verticalPadding = 8.dp,
                    cornerRadius = 15.dp
                )

                AnimatedContent(
                    targetState = activeTab,
                    transitionSpec = { fadeIn(tween(150)).togetherWith(fadeOut(tween(100))) },
                    label = "playerOptionsTab"
                ) { tab ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 120.dp, max = 330.dp)
                            .verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        when (tab) {
                            PlayerOptionsTab.QUALITY -> {
                                streams.forEachIndexed { idx, source ->
                                    val isSelected = idx == selectedStreamIndex
                                    val label = source.label.ifEmpty { "جودة ${idx + 1}" }
                                    val is4k = ZoetBidi.is4kLabel(label)
                                    val kindTag = source.kind.uppercase(Locale.US)
                                        .takeIf { it == "HLS" || it == "MP4" }.orEmpty()
                                    SheetOptionRow(
                                        label = label,
                                        subtitle = source.server.takeUnless {
                                            it.isBlank() || it.equals("cinemana", ignoreCase = true)
                                        },
                                        badge = if (is4k) "4K" else kindTag.ifBlank { null },
                                        selected = isSelected,
                                        onClick = { onSelectStream(idx, source) }
                                    )
                                }
                            }
                            PlayerOptionsTab.SUBTITLES -> {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Column(
                                        modifier = Modifier.weight(1.3f),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "الحجم",
                                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                            color = ZoetTextSecondary
                                        )
                                        TvSlidingSegmentedCapsule(
                                            options = listOf(0, 1, 2),
                                            selectedIndex = subtitleSizePreset.coerceIn(0, 2),
                                            label = { SUBTITLE_SIZE_LABELS[it] },
                                            onSelect = { _, p -> onChangeSubtitleSize(p) },
                                            style = CapsuleStyle.RAISED_DARK,
                                            fillWidth = true,
                                            horizontalPadding = 6.dp,
                                            verticalPadding = 7.dp,
                                            cornerRadius = 13.dp
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.weight(1f),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = "الموقع",
                                            style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                            color = ZoetTextSecondary
                                        )
                                        TvSlidingSegmentedCapsule(
                                            options = listOf(0, 1),
                                            selectedIndex = subtitlePositionPreset.coerceIn(0, 1),
                                            label = { SUBTITLE_POS_LABELS[it] },
                                            onSelect = { _, p -> onChangeSubtitlePosition(p) },
                                            style = CapsuleStyle.RAISED_DARK,
                                            fillWidth = true,
                                            horizontalPadding = 6.dp,
                                            verticalPadding = 7.dp,
                                            cornerRadius = 13.dp
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 2.dp)
                                        .height(1.dp)
                                        .background(ZoetHairline)
                                )
                                SheetOptionRow(
                                    label = "إيقاف الترجمة",
                                    selected = selectedSubtitleIndex < 0,
                                    onClick = { onSelectSubtitle(-1) }
                                )
                                subtitles.forEachIndexed { idx, track ->
                                    val isSelected = idx == selectedSubtitleIndex
                                    val label = track.label.ifBlank { track.lang.ifBlank { "ترجمة ${idx + 1}" } }
                                    SheetOptionRow(
                                        label = label,
                                        badge = track.lang.uppercase(Locale.US)
                                            .takeIf { it.isNotBlank() && !label.equals(it, ignoreCase = true) },
                                        selected = isSelected,
                                        onClick = { onSelectSubtitle(idx) }
                                    )
                                }
                            }
                            PlayerOptionsTab.SPEED -> {
                                val selectedIdx = SPEED_OPTIONS.indexOfFirst { abs(it - playbackSpeed) < 0.05f }
                                    .coerceAtLeast(1)
                                Text(
                                    text = "اختر سرعة التشغيل",
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                    color = ZoetTextSecondary
                                )
                                TvSlidingSegmentedCapsule(
                                    options = SPEED_OPTIONS,
                                    selectedIndex = selectedIdx,
                                    label = ::formatSpeed,
                                    onSelect = { _, s -> onSelectSpeed(s) },
                                    style = CapsuleStyle.RAISED_DARK,
                                    fillWidth = true,
                                    horizontalPadding = 8.dp,
                                    verticalPadding = 10.dp,
                                    cornerRadius = 15.dp
                                )
                            }
                            PlayerOptionsTab.ASPECT -> {
                                Text(
                                    text = "نسبة عرض الفيديو",
                                    style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                    color = ZoetTextSecondary
                                )
                                TvSlidingSegmentedCapsule(
                                    options = listOf(0, 1, 2),
                                    selectedIndex = resizeModeIndex.coerceIn(0, 2),
                                    label = { RESIZE_LABELS[it] },
                                    onSelect = { _, mode -> onSelectResizeMode(mode) },
                                    style = CapsuleStyle.RAISED_DARK,
                                    fillWidth = true,
                                    horizontalPadding = 10.dp,
                                    verticalPadding = 10.dp,
                                    cornerRadius = 15.dp
                                )
                            }
                            PlayerOptionsTab.MORE -> {
                                SheetOptionRow(
                                    label = "تعزيز الصوت",
                                    subtitle = if (audioBoostEnabled) "مفعّل (+6 dB)" else "الصوت القياسي",
                                    icon = Icons.AutoMirrored.Filled.VolumeUp,
                                    selected = audioBoostEnabled,
                                    onClick = onToggleAudioBoost
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Bedtime,
                                        contentDescription = null,
                                        tint = ZoetTextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (sleepTimerRemainingMinutes > 0) {
                                            "مؤقت النوم  ·  متبقي ${sleepTimerRemainingMinutes}د"
                                        } else {
                                            "مؤقت النوم"
                                        },
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            textDirection = TextDirection.Rtl,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = ZoetTextSecondary
                                    )
                                }
                                val timerIdx = SLEEP_TIMER_OPTIONS.indexOf(sleepTimerMinutes).coerceAtLeast(0)
                                TvSlidingSegmentedCapsule(
                                    options = SLEEP_TIMER_OPTIONS,
                                    selectedIndex = timerIdx,
                                    label = { mins -> if (mins == 0) "إيقاف" else "${mins}د" },
                                    onSelect = { _, mins -> onSelectSleepTimer(mins) },
                                    style = CapsuleStyle.RAISED_DARK,
                                    fillWidth = true,
                                    horizontalPadding = 8.dp,
                                    verticalPadding = 9.dp,
                                    cornerRadius = 14.dp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun EpisodesSelectionSheet(
    episodes: List<EpisodeItem>,
    currentEpisodeNumber: Int,
    episodeProgress: Map<String, Float> = emptyMap(),
    onSelect: (EpisodeItem) -> Unit,
    onDismiss: () -> Unit
) {
    val currentIndex = remember(episodes, currentEpisodeNumber) {
        episodes.indexOfFirst { it.number == currentEpisodeNumber }.coerceAtLeast(0)
    }
    val listState = rememberLazyListState(initialFirstVisibleItemIndex = (currentIndex - 1).coerceAtLeast(0))
    val selectedFocus = remember { FocusRequester() }

    LaunchedEffect(Unit) {
        delay(30)
        runCatching { selectedFocus.requestFocus() }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            color = ZoetSurface,
            shape = RoundedCornerShape(22.dp),
            border = BorderStroke(1.dp, ZoetBorderStrong),
            modifier = Modifier
                .widthIn(min = 360.dp, max = 540.dp)
                .fillMaxWidth(0.80f)
                .heightIn(max = 540.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(22.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "الحلقات",
                        style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Rtl),
                        color = Color.White
                    )
                    Text(
                        text = "${episodes.size}",
                        style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
                        color = ZoetTextSecondary
                    )
                }

                LazyColumn(
                    state = listState,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    itemsIndexed(episodes, key = { _, it -> "sheet_ep:${it.url}" }, contentType = { _, _ -> "ep" }) { idx, ep ->
                        val isCurrent = ep.number == currentEpisodeNumber
                        val rowMod = if (idx == currentIndex) Modifier.focusRequester(selectedFocus) else Modifier
                        val label = ZoetBidi.formatEpisodeLabel(
                            number = ep.number,
                            title = ep.title,
                            season = ep.season,
                            showSeason = true
                        )
                        val pct = (episodeProgress[ep.url] ?: 0f).coerceIn(0f, 1f)
                        val shape = RoundedCornerShape(13.dp)
                        Surface(
                            shape = shape,
                            color = if (isCurrent) Color.White else ZoetSurfaceRaised,
                            modifier = rowMod
                                .fillMaxWidth()
                                .tvFocusableItem(
                                    shape = shape,
                                    focusedScale = 1.02f,
                                    unfocusedBorderColor = if (isCurrent) Color.Transparent else ZoetHairline,
                                    onClick = { onSelect(ep) }
                                )
                        ) {
                            Column(modifier = Modifier.clip(shape)) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 12.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = label,
                                        style = MaterialTheme.typography.bodyMedium.copy(
                                            textDirection = TextDirection.Rtl
                                        ),
                                        fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                                        color = if (isCurrent) Color.Black else Color.White,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    if (pct > 0.02f) {
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = if (pct >= 0.9f) "✓" else "${(pct * 100).toInt()}%",
                                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                                            color = if (isCurrent) Color.Black.copy(alpha = 0.7f) else ZoetTextSecondary
                                        )
                                    }
                                }
                                if (pct > 0.02f) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(2.5.dp)
                                            .background(
                                                if (isCurrent) Color.Black.copy(alpha = 0.14f)
                                                else Color.White.copy(alpha = 0.14f)
                                            )
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(pct)
                                                .height(2.5.dp)
                                                .background(if (isCurrent) Color.Black else Color.White)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun SheetOptionRow(
    label: String,
    selected: Boolean,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    badge: String? = null,
    icon: ImageVector? = null,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val bg by animateColorAsState(
        targetValue = when {
            isFocused -> Color(0xFF2E2E2E)
            selected -> Color(0xFF242424)
            else -> ZoetSurfaceRaised
        },
        animationSpec = ZoetMotion.colorTween(110),
        label = "sheetOptBg"
    )
    val fg = Color(0xFFF2F2F0)
    val shape = RoundedCornerShape(13.dp)

    Surface(
        shape = shape,
        color = bg,
        modifier = modifier
            .fillMaxWidth()
            .tvFocusableItem(
                shape = shape,
                focusedScale = 1.02f,
                unfocusedBorderColor = if (selected) Color.White.copy(alpha = 0.24f) else ZoetHairline,
                onFocusedChanged = { isFocused = it },
                onClick = onClick
            )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 15.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.weight(1f)
            ) {
                if (icon != null) {
                    Icon(icon, contentDescription = null, tint = fg, modifier = Modifier.size(18.dp))
                }
                Column {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDirection = if (ZoetBidi.containsArabic(label)) TextDirection.Rtl else TextDirection.Ltr
                        ),
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (!subtitle.isNullOrBlank()) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.labelSmall,
                            color = fg.copy(alpha = 0.65f),
                            maxLines = 1
                        )
                    }
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (!badge.isNullOrBlank()) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(6.dp))
                            .background(Color.White.copy(alpha = if (selected) 0.16f else 0.10f))
                            .padding(horizontal = 7.dp, vertical = 2.dp)
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                            fontWeight = FontWeight.Bold,
                            color = fg
                        )
                    }
                }
                if (selected) {
                    Icon(
                        Icons.Default.Check,
                        contentDescription = null,
                        tint = Color(0xFFF2F2F0),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}
