package com.otium.zoet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.otium.zoet.data.HistoryEntry
import com.otium.zoet.data.WatchProgress
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetRatingStar
import com.otium.zoet.ui.util.ZoetBidi

@Composable
fun ResumeWatchPill(
    entry: HistoryEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var isFocused by remember { mutableStateOf(false) }

    val targetProgress = remember(entry.positionMs, entry.durationMs) {
        WatchProgress.ratio(entry.positionMs, entry.durationMs)
    }
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 320),
        label = "resumeProgress"
    )
    val playBg by animateColorAsState(
        targetValue = if (isFocused) Color(0xFFF2F2F0) else Color.Black.copy(alpha = 0.58f),
        animationSpec = ZoetMotion.colorTween(110),
        label = "resumePlayBg"
    )
    val playTint by animateColorAsState(
        targetValue = if (isFocused) Color(0xFF050505) else Color(0xFFF2F2F0),
        animationSpec = ZoetMotion.colorTween(110),
        label = "resumePlayTint"
    )
    val shape = remember { RoundedCornerShape(16.dp) }
    val isArabicTitle = remember(entry.title) { ZoetBidi.containsArabic(entry.title) }
    val kicker = remember(entry.episodeNumber) {
        if (entry.episodeNumber > 0) "المتابعة · ح ${entry.episodeNumber}" else "متابعة المشاهدة"
    }
    val timeLabel = remember(entry.positionMs, entry.durationMs) {
        when {
            entry.durationMs > 0L && entry.positionMs in 1L until entry.durationMs -> {
                val leftMs = (entry.durationMs - entry.positionMs).coerceAtLeast(0L)
                "متبقي ${ZoetBidi.formatTimeMs(leftMs)}"
            }
            entry.positionMs > 0L -> ZoetBidi.formatTimeMs(entry.positionMs)
            else -> ""
        }
    }

    Surface(
        color = Color(0xFF0E0E0E),
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .height(86.dp)
            .tvFocusableItem(
                shape = shape,
                focusedScale = 1.025f,
                focusedBorderColor = Color(0xFFF2F2F0),
                focusedBorderWidth = 2.dp,
                unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                elevateOnFocus = true,
                onFocusedChanged = { isFocused = it },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onClick = onClick
            )
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            // Subtle ambient cinema artwork bleeding cleanly from the start edge (inspired by ZOETX)
            if (entry.poster.isNotBlank()) {
                val req = remember(entry.poster) {
                    ImageRequest.Builder(context)
                        .data(entry.poster)
                        .size(320, 180)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = req,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .fillMaxWidth(0.56f)
                        .fillMaxHeight()
                        .align(Alignment.CenterStart)
                        .graphicsLayer { alpha = if (isFocused) 0.62f else 0.48f }
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                0.0f to Color.Black.copy(alpha = 0.24f),
                                0.34f to Color(0xFF0C0C0C).copy(alpha = 0.86f),
                                0.56f to Color(0xFF101010),
                                1.0f to Color(0xFF101010)
                            )
                        )
                )
            }

            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(playBg)
                        .then(
                            if (!isFocused) {
                                Modifier.border(1.dp, Color.White.copy(alpha = 0.26f), CircleShape)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "متابعة",
                        tint = playTint,
                        modifier = Modifier.size(21.dp)
                    )
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = kicker,
                        style = MaterialTheme.typography.labelSmall.copy(
                            textDirection = TextDirection.Rtl,
                            fontFeatureSettings = "tnum"
                        ),
                        color = Color(0xFFC4C4C0),
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleSmall.copy(
                            textDirection = if (isArabicTitle) TextDirection.Rtl else TextDirection.Ltr
                        ),
                        fontWeight = FontWeight.Bold,
                        color = Color(0xFFF2F2F0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (timeLabel.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = timeLabel,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                                textDirection = TextDirection.Rtl
                            ),
                            color = Color(0xFFD6D6D2),
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    }
                }
            }

            if (targetProgress > 0.01f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(Color.White.copy(alpha = 0.12f))
                ) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .fillMaxWidth(animatedProgress)
                            .height(3.dp)
                            .background(ZoetRatingStar)
                    )
                }
            }
        }
    }
}
