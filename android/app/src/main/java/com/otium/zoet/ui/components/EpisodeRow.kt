package com.otium.zoet.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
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
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetSurfaceSelected
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi
import java.util.Locale

private val EpisodeRowShape = RoundedCornerShape(11.dp)
private val EpisodeThumbShape = RoundedCornerShape(7.dp)
private val EpisodeCurrentBorder = Color.White.copy(alpha = 0.18f)
private val EpisodeIdleBorder = Color.White.copy(alpha = 0.06f)
private val EpisodeProgressTrack = Color.White.copy(alpha = 0.10f)

@Composable
fun EpisodeRow(
    episode: EpisodeItem,
    progress: Float,
    isCurrent: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val clamped = progress.coerceIn(0f, 1f)
    val isDone = clamped >= 0.9f
    var isFocused by remember { mutableStateOf(false) }
    val labelText = remember(episode.number, episode.title) {
        ZoetBidi.formatEpisodeLabel(episode.number, episode.title)
    }
    val isArabicLabel = remember(labelText) { ZoetBidi.containsArabic(labelText) }
    val numText = remember(episode.number) {
        if (episode.number > 0) String.format(Locale.US, "%02d", episode.number) else "•"
    }

    Surface(
        shape = EpisodeRowShape,
        color = when {
            isFocused -> ZoetSurfaceSelected
            isCurrent -> ZoetSurfaceRaised
            else -> Color(0xFF101010)
        },
        modifier = modifier
            .fillMaxWidth()
            .tvFocusableItem(
                shape = EpisodeRowShape,
                focusedScale = 1.02f,
                focusedBorderColor = Color(0xFFF2F2F0),
                focusedBorderWidth = 2.dp,
                unfocusedBorderColor = if (isCurrent) EpisodeCurrentBorder else EpisodeIdleBorder,
                elevateOnFocus = true,
                onFocusedChanged = { isFocused = it },
                onClick = onClick
            )
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (episode.poster.isNotBlank()) {
                    val req = remember(episode.poster) {
                        ImageRequest.Builder(context)
                            .data(episode.poster)
                            .memoryCacheKey("ep:${episode.poster}:220x124")
                            .diskCacheKey(episode.poster)
                            .size(220, 124)
                            .precision(Precision.INEXACT)
                            .crossfade(false)
                            .build()
                    }
                    Box(
                        modifier = Modifier
                            .width(92.dp)
                            .height(52.dp)
                            .clip(EpisodeThumbShape)
                            .background(ZoetSurfaceVariant)
                    ) {
                        AsyncImage(
                            model = req,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (isCurrent || isFocused) {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(Color.Black.copy(alpha = 0.32f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                } else {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(36.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(
                                if (isCurrent || isFocused) Color.White.copy(alpha = 0.14f)
                                else ZoetSurfaceVariant
                            )
                    ) {
                        Text(
                            text = numText,
                            style = MaterialTheme.typography.labelMedium.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            fontWeight = FontWeight.Bold,
                            color = if (isCurrent || isFocused) Color.White else ZoetTextSecondary
                        )
                    }
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = labelText,
                        style = MaterialTheme.typography.bodyMedium.copy(
                            textDirection = if (isArabicLabel) TextDirection.Rtl else TextDirection.Ltr
                        ),
                        fontWeight = if (isCurrent || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                        color = if (isDone && !isCurrent && !isFocused) ZoetTextSecondary else Color(0xFFF2F2F0),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isCurrent) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = if (isDone) "شوهدت مؤخراً" else "الحلقة الحالية",
                            style = MaterialTheme.typography.labelSmall.copy(
                                textDirection = TextDirection.Rtl
                            ),
                            color = Color.White.copy(alpha = 0.7f)
                        )
                    } else if (isDone) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "تمت المشاهدة",
                            style = MaterialTheme.typography.labelSmall.copy(
                                textDirection = TextDirection.Rtl
                            ),
                            color = ZoetTextSecondary.copy(alpha = 0.8f)
                        )
                    } else if (clamped > 0.02f) {
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "${(clamped * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFeatureSettings = "tnum"
                            ),
                            color = ZoetTextSecondary
                        )
                    }
                }

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            when {
                                isFocused -> Color.White
                                isCurrent -> Color.White.copy(alpha = 0.16f)
                                else -> Color.Transparent
                            }
                        )
                ) {
                    Icon(
                        imageVector = if (isDone && !isCurrent && !isFocused) Icons.Default.Check else Icons.Default.PlayArrow,
                        contentDescription = "تشغيل",
                        tint = when {
                            isFocused -> Color.Black
                            isDone && !isCurrent -> ZoetTextSecondary
                            else -> Color.White
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (clamped > 0.02f && !isDone) {
                Spacer(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(2.5.dp)
                        .drawBehind {
                            drawRect(EpisodeProgressTrack)
                            drawRect(
                                color = Color.White,
                                size = Size(size.width * clamped, size.height)
                            )
                        }
                )
            }
        }
    }
}
