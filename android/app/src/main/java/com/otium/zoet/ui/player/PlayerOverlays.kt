package com.otium.zoet.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Subtitles
import androidx.compose.material.icons.filled.SubtitlesOff
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.focusable
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.data.StreamSource
import com.otium.zoet.data.SubtitleTrack
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetSurface
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun BoxScope.PlayerTopBar(
    title: String,
    audioBoostEnabled: Boolean,
    hasSubtitles: Boolean,
    subtitlesEnabled: Boolean,
    hasPreviousEpisode: Boolean,
    hasNextEpisode: Boolean,
    hasEpisodes: Boolean,
    hasMultipleQualities: Boolean,
    sleepTimerMinutes: Int = 0,
    onBack: () -> Unit,
    onToggleAudioBoost: () -> Unit,
    onCycleSleepTimer: () -> Unit = {},
    onToggleSubtitles: () -> Unit,
    onPreviousEpisode: () -> Unit,
    onNextEpisode: () -> Unit,
    onOpenEpisodesSheet: () -> Unit,
    onCycleResize: () -> Unit,
    onOpenQualitySheet: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.TopCenter)
            .background(
                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.82f), Color.Transparent))
            )
            .padding(horizontal = 28.dp, vertical = 18.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier.weight(1f)
        ) {
            TvPlayerIconButton(
                icon = Icons.AutoMirrored.Filled.ArrowBack,
                contentDescription = "رجوع",
                onClick = onBack
            )
            Text(
                text = title,
                color = Color.White,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            TvPlayerIconButton(
                icon = Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "تعزيز الصوت",
                tint = if (audioBoostEnabled) MaterialTheme.colorScheme.primary else Color.White,
                onClick = onToggleAudioBoost
            )
            TvPlayerIconButton(
                icon = Icons.Default.Bedtime,
                contentDescription = "مؤقت النوم",
                tint = if (sleepTimerMinutes > 0) MaterialTheme.colorScheme.primary else Color.White,
                onClick = onCycleSleepTimer
            )
            if (hasSubtitles) {
                TvPlayerIconButton(
                    icon = if (subtitlesEnabled) Icons.Default.Subtitles else Icons.Default.SubtitlesOff,
                    contentDescription = "الترجمة",
                    onClick = onToggleSubtitles
                )
            }
            if (hasPreviousEpisode) {
                TvPlayerIconButton(
                    icon = Icons.Default.SkipPrevious,
                    contentDescription = "الحلقة السابقة",
                    onClick = onPreviousEpisode
                )
            }
            if (hasEpisodes) {
                TvPlayerIconButton(
                    icon = Icons.AutoMirrored.Filled.List,
                    contentDescription = "قائمة الحلقات",
                    onClick = onOpenEpisodesSheet
                )
            }
            if (hasNextEpisode) {
                TvPlayerIconButton(
                    icon = Icons.Default.SkipNext,
                    contentDescription = "الحلقة التالية",
                    onClick = onNextEpisode
                )
            }
            TvPlayerIconButton(
                icon = Icons.Default.AspectRatio,
                contentDescription = "نسبة العرض",
                onClick = onCycleResize
            )
            if (hasMultipleQualities) {
                TvPlayerIconButton(
                    icon = Icons.Default.Settings,
                    contentDescription = "الجودة",
                    onClick = onOpenQualitySheet
                )
            }
        }
    }
}

@Composable
fun BoxScope.PlayerBottomBar(
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onRewind: () -> Unit,
    onTogglePlayPause: () -> Unit,
    onForward: () -> Unit
) {
    val playFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { playFocus.requestFocus() }
    }

    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .align(Alignment.BottomCenter)
            .background(
                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.86f)))
            )
            .padding(horizontal = 28.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = formatPlayerTime(positionMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White
            )
            var barFocused by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .height(24.dp)
                    .onFocusChanged { barFocused = it.isFocused }
                    .focusable()
                    .onPreviewKeyEvent { event ->
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when (event.key) {
                            Key.DirectionRight -> {
                                onForward()
                                true
                            }
                            Key.DirectionLeft -> {
                                onRewind()
                                true
                            }
                            Key.DirectionCenter, Key.Enter -> {
                                onTogglePlayPause()
                                true
                            }
                            else -> false
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                LinearProgressIndicator(
                    progress = { progress },
                    color = if (barFocused) Color.White else MaterialTheme.colorScheme.primary,
                    trackColor = if (barFocused) Color.White.copy(alpha = 0.45f) else Color.White.copy(alpha = 0.25f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(if (barFocused) 8.dp else 4.dp)
                )
            }
            Text(
                text = formatPlayerTime(durationMs),
                style = MaterialTheme.typography.labelMedium,
                color = Color.White.copy(alpha = 0.8f)
            )
        }

        val clockFmt = remember { SimpleDateFormat("HH:mm", Locale.US) }
        val nowMs = System.currentTimeMillis()
        val remainingMs = (durationMs - positionMs).coerceAtLeast(0L)
        val clockLabel = if (durationMs > 0L) {
            "${clockFmt.format(Date(nowMs))}  •  ينتهي ${clockFmt.format(Date(nowMs + remainingMs))}"
        } else {
            clockFmt.format(Date(nowMs))
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = clockLabel,
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.72f)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp), verticalAlignment = Alignment.CenterVertically) {
                TvPlayerIconButton(
                    icon = Icons.Default.Replay10,
                    contentDescription = "تأخير 10 ثوان",
                    onClick = onRewind
                )
                TvPlayerIconButton(
                    icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "إيقاف مؤقت" else "تشغيل",
                    sizeDp = 50,
                    containerColor = MaterialTheme.colorScheme.primary,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.focusRequester(playFocus),
                    onClick = onTogglePlayPause
                )
                TvPlayerIconButton(
                    icon = Icons.Default.Forward10,
                    contentDescription = "تقديم 10 ثوان",
                    onClick = onForward
                )
            }
            Spacer(modifier = Modifier.widthIn(min = 90.dp))
        }
    }
}

@Composable
private fun TvPlayerIconButton(
    icon: ImageVector,
    contentDescription: String,
    tint: Color = Color.White,
    containerColor: Color = Color.Black.copy(alpha = 0.68f),
    sizeDp: Int = 42,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        color = containerColor,
        shape = CircleShape,
        modifier = modifier
            .size(sizeDp.dp)
            .tvFocusableItem(
                shape = CircleShape,
                focusedScale = 1.12f,
                unfocusedBorderColor = Color.White.copy(alpha = 0.16f),
                onClick = onClick
            )
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = contentDescription, tint = tint)
        }
    }
}

@Composable
fun BoxScope.NextEpisodeOverlay(
    countdownSeconds: Int? = null,
    onNext: () -> Unit,
    onDismiss: () -> Unit
) {
    Surface(
        color = ZoetSurface.copy(alpha = 0.94f),
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .align(Alignment.BottomEnd)
            .padding(end = 28.dp, bottom = 104.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp))
            ) {
                Text("إلغاء", color = Color.Gray)
            }
            Button(
                onClick = onNext,
                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp))
            ) {
                val label = if (countdownSeconds != null && countdownSeconds > 0) {
                    "الحلقة التالية ($countdownSeconds)"
                } else {
                    "الحلقة التالية"
                }
                Text(label)
            }
        }
    }
}

@Composable
fun QualitySelectionSheet(
    streams: List<StreamSource>,
    selectedIndex: Int,
    onSelect: (Int, StreamSource) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { selectedFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = ZoetSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .widthIn(min = 280.dp, max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("اختر الجودة", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                streams.forEachIndexed { idx, source ->
                    val rowMod = if (idx == selectedIndex) {
                        Modifier.focusRequester(selectedFocus)
                    } else Modifier
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (idx == selectedIndex) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = rowMod
                            .fillMaxWidth()
                            .tvFocusableItem(
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = 1.02f,
                                onClick = { onSelect(idx, source) }
                            )
                    ) {
                        Text(
                            text = source.label.ifEmpty { "جودة ${idx + 1}" },
                            color = if (idx == selectedIndex) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(14.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun SubtitleSelectionSheet(
    subtitles: List<SubtitleTrack>,
    selectedIndex: Int,
    sizePreset: Int = 1,
    positionPreset: Int = 0,
    onChangeSize: (Int) -> Unit = {},
    onChangePosition: (Int) -> Unit = {},
    onSelect: (Int) -> Unit,
    onDismiss: () -> Unit
) {
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { selectedFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = ZoetSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .widthIn(min = 280.dp, max = 420.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("اختر الترجمة", style = MaterialTheme.typography.titleMedium)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val sizeLabel = when (sizePreset) {
                        0 -> "الحجم: صغير"
                        2 -> "الحجم: كبير"
                        else -> "الحجم: متوسط"
                    }
                    val posLabel = if (positionPreset == 1) "الموقع: مرتفع" else "الموقع: عادي"
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusableItem(
                                shape = RoundedCornerShape(10.dp),
                                focusedScale = 1.02f,
                                onClick = { onChangeSize((sizePreset + 1) % 3) }
                            )
                    ) {
                        Text(sizeLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(10.dp))
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier
                            .weight(1f)
                            .tvFocusableItem(
                                shape = RoundedCornerShape(10.dp),
                                focusedScale = 1.02f,
                                onClick = { onChangePosition(if (positionPreset == 0) 1 else 0) }
                            )
                    ) {
                        Text(posLabel, style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(10.dp))
                    }
                }
                Spacer(modifier = Modifier.height(2.dp))
                val offMod = if (selectedIndex < 0) Modifier.focusRequester(selectedFocus) else Modifier
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (selectedIndex < 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = offMod
                        .fillMaxWidth()
                        .tvFocusableItem(
                            shape = RoundedCornerShape(12.dp),
                            focusedScale = 1.02f,
                            onClick = { onSelect(-1) }
                        )
                ) {
                    Text(
                        text = "إيقاف الترجمة",
                        color = if (selectedIndex < 0) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(14.dp)
                    )
                }
                subtitles.forEachIndexed { idx, track ->
                    val isSelected = idx == selectedIndex
                    val rowMod = if (isSelected) Modifier.focusRequester(selectedFocus) else Modifier
                    val label = track.label.ifBlank { track.lang.ifBlank { "ترجمة ${idx + 1}" } }
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = rowMod
                            .fillMaxWidth()
                            .tvFocusableItem(
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = 1.02f,
                                onClick = { onSelect(idx) }
                            )
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(14.dp)
                        )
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
    val selectedFocus = remember { FocusRequester() }
    LaunchedEffect(Unit) {
        runCatching { selectedFocus.requestFocus() }
    }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            color = ZoetSurface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier
                .widthIn(min = 320.dp, max = 480.dp)
                .fillMaxWidth()
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("الحلقات", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                episodes.forEach { ep ->
                    val isCurrent = ep.number == currentEpisodeNumber
                    val rowMod = if (isCurrent) Modifier.focusRequester(selectedFocus) else Modifier
                    val label = if (ep.title.isNotBlank()) ep.title else "الحلقة ${ep.number}"
                    val pct = (episodeProgress[ep.url] ?: 0f).coerceIn(0f, 1f)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = rowMod
                            .fillMaxWidth()
                            .tvFocusableItem(
                                shape = RoundedCornerShape(12.dp),
                                focusedScale = 1.02f,
                                onClick = { onSelect(ep) }
                            )
                    ) {
                        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "م${ep.season} • $label",
                                    color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f)
                                )
                                if (pct > 0.02f) {
                                    Text(
                                        text = if (pct >= 0.95f) "✓" else "${(pct * 100).toInt()}%",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (isCurrent) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                        else MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            if (pct > 0.02f) {
                                LinearProgressIndicator(
                                    progress = { pct },
                                    color = if (isCurrent) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                    trackColor = Color.White.copy(alpha = 0.18f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(3.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return if (hrs > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hrs, mins, secs)
    } else {
        String.format(Locale.US, "%02d:%02d", mins, secs)
    }
}
