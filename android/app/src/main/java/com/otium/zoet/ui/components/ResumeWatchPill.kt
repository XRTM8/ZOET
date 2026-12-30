package com.otium.zoet.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.otium.zoet.data.HistoryEntry
import com.otium.zoet.data.WatchProgress
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetSurfaceSelected
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi

@Composable
fun ResumeWatchPill(
    entry: HistoryEntry,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    var isFocused by remember { mutableStateOf(false) }

    val targetProgress = WatchProgress.ratio(entry.positionMs, entry.durationMs)
    val animatedProgress by animateFloatAsState(
        targetValue = targetProgress,
        animationSpec = tween(durationMillis = 360),
        label = "resumeProgress"
    )
    val shape = RoundedCornerShape(18.dp)
    val titleDisplay = remember(entry.title, entry.episodeNumber) {
        val core = if (ZoetBidi.containsArabic(entry.title)) ZoetBidi.isolateRtl(entry.title) else ZoetBidi.isolateLtr(entry.title)
        if (entry.episodeNumber > 0) "$core  ·  ${ZoetBidi.isolateRtl("الحلقة ${entry.episodeNumber}")}" else entry.title
    }
    val timePill = remember(entry.positionMs, entry.durationMs) {
        when {
            entry.durationMs > 0L && entry.positionMs in 1L until entry.durationMs -> {
                val leftMs = (entry.durationMs - entry.positionMs).coerceAtLeast(0L)
                ZoetBidi.formatTimeMs(leftMs)
            }
            entry.positionMs > 0L -> ZoetBidi.formatTimeMs(entry.positionMs)
            else -> ""
        }
    }
    val timePrefix = if (entry.durationMs > 0L && entry.positionMs in 1L until entry.durationMs) "متبقي " else ""

    Surface(
        color = if (isFocused) ZoetSurfaceSelected else ZoetSurface,
        shape = shape,
        modifier = modifier
            .fillMaxWidth()
            .tvFocusableItem(
                shape = shape,
                focusedScale = 1.02f,
                unfocusedBorderColor = ZoetBorder,
                elevateOnFocus = true,
                onFocusedChanged = { isFocused = it },
                onLongClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                },
                onClick = onClick
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.56f))
                            .border(
                                1.dp,
                                Color.White.copy(alpha = 0.28f),
                                CircleShape
                            )
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "متابعة",
                            tint = Color(0xFFF2F2F0),
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "متابعة المشاهدة",
                            style = MaterialTheme.typography.labelSmall.copy(
                                textDirection = TextDirection.Rtl
                            ),
                            color = ZoetTextSecondary
                        )
                        Spacer(modifier = Modifier.height(1.dp))
                        Text(
                            text = titleDisplay,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                textDirection = if (ZoetBidi.containsArabic(entry.title)) TextDirection.Rtl else TextDirection.Ltr
                            ),
                            fontWeight = FontWeight.SemiBold,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
                if (timePill.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(10.dp))
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (isFocused) Color.White.copy(alpha = 0.14f) else ZoetSurfaceRaised)
                            .padding(horizontal = 9.dp, vertical = 5.dp)
                    ) {
                        Text(
                            text = "$timePrefix$timePill",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum",
                                textDirection = TextDirection.Rtl
                            ),
                            color = if (isFocused) Color.White else ZoetTextSecondary,
                            maxLines = 1
                        )
                    }
                }
            }

            if (animatedProgress > 0.01f) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .background(Color.White.copy(alpha = 0.10f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(animatedProgress)
                            .height(2.5.dp)
                            .background(Color(0xFF5FA69B))
                    )
                }
            }
        }
    }
}
