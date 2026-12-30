package com.otium.zoet.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.ui.theme.ZoetHairline
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetRatingStar
import com.otium.zoet.ui.theme.ZoetScrim
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import com.otium.zoet.ui.theme.ZoetTextPrimary
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.theme.ZoetTextTertiary
import com.otium.zoet.ui.util.ZoetBidi

const val POSTER_TV_DECODE_WIDTH = 240
const val POSTER_TV_DECODE_HEIGHT = 360

private val PosterShape = RoundedCornerShape(10.dp)
private val PosterBadgeShape = RoundedCornerShape(6.dp)
private val PosterBorderFocused = BorderStroke(2.25.dp, Color(0xFFF2F2F0))
private val PosterBorderUnfocused = BorderStroke(1.dp, ZoetHairline)
private val PosterBottomScrim = Brush.verticalGradient(
    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.76f))
)
private val PosterTitleUnfocusedColor = ZoetTextPrimary.copy(alpha = 0.88f)
private val PosterFallbackIconTint = ZoetTextTertiary.copy(alpha = 0.5f)
private val PosterProgressTrackColor = Color.White.copy(alpha = 0.20f)
private val PosterBoneColor = Color(0xFFF2F2F0)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun PosterCard(
    item: CatalogueItem,
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier,
    progress: Float = 0f,
    badgeOverride: String? = null,
    subtitleOverride: String? = null
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    var showFallback by remember(item.poster) { mutableStateOf(item.poster.isBlank()) }
    var isFocused by remember { mutableStateOf(false) }

    // GPU-only scale read inside graphicsLayer{} prevents 60Hz recomposition during D-pad moves.
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1.055f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "posterScale"
    )
    val topBadge = remember(badgeOverride, item.edition) {
        badgeOverride ?: if (item.edition == "dubbed") "مدبلج" else null
    }
    val hasValidRating = remember(item.rating) {
        item.rating.isNotBlank() && item.rating != "0" && item.rating != "0.0"
    }
    val clampedProgress = progress.coerceIn(0f, 1f)
    val bottomMeta = subtitleOverride ?: item.year
    val isArabicTitle = remember(item.title) { ZoetBidi.containsArabic(item.title) }
    val isArabicBadge = remember(topBadge) { !topBadge.isNullOrBlank() && ZoetBidi.containsArabic(topBadge) }

    Column(
        modifier = modifier
            .zIndex(if (isFocused) 2f else 0f)
            .onFocusChanged { state ->
                val f = state.isFocused
                if (isFocused != f) isFocused = f
            }
            .combinedClickable(
                onClick = onClick,
                onLongClick = if (onLongClick != null) {
                    {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onLongClick()
                    }
                } else null
            )
            .padding(2.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(PosterShape)
                .background(ZoetSurfaceVariant)
                .border(
                    if (isFocused) PosterBorderFocused else PosterBorderUnfocused,
                    PosterShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (showFallback) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = PosterFallbackIconTint,
                    modifier = Modifier.size(34.dp)
                )
            }
            if (item.poster.isNotBlank()) {
                val request = remember(item.poster) {
                    ImageRequest.Builder(context)
                        .data(item.poster)
                        .memoryCacheKey("poster:${item.poster}:${POSTER_TV_DECODE_WIDTH}x$POSTER_TV_DECODE_HEIGHT")
                        .diskCacheKey(item.poster)
                        .size(POSTER_TV_DECODE_WIDTH, POSTER_TV_DECODE_HEIGHT)
                        .precision(Precision.INEXACT)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    onError = { if (!showFallback) showFallback = true },
                    onSuccess = { if (showFallback) showFallback = false },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Crisp dark bottom scrim whenever a rating badge or progress bar sits at the foot
            if (hasValidRating || clampedProgress > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(50.dp)
                        .background(PosterBottomScrim)
                )
            }

            if (!topBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                        .clip(PosterBadgeShape)
                        .background(ZoetScrim)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = topBadge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            textDirection = if (isArabicBadge) TextDirection.Rtl else TextDirection.Ltr,
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = PosterBoneColor,
                        maxLines = 1
                    )
                }
            }

            if (hasValidRating) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 6.dp, bottom = if (clampedProgress > 0.02f) 9.dp else 6.dp)
                        .clip(PosterBadgeShape)
                        .background(ZoetScrim)
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(
                        text = "★",
                        style = MaterialTheme.typography.labelSmall,
                        color = ZoetRatingStar
                    )
                    Spacer(modifier = Modifier.width(3.dp))
                    Text(
                        text = item.rating,
                        style = MaterialTheme.typography.labelSmall.copy(
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = PosterBoneColor,
                        maxLines = 1
                    )
                }
            }

            if (clampedProgress > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(3.dp)
                        .background(PosterProgressTrackColor)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedProgress)
                            .height(3.dp)
                            .background(PosterBoneColor)
                    )
                }
            }
        }

        Text(
            text = item.title,
            style = MaterialTheme.typography.bodyMedium.copy(
                textDirection = if (isArabicTitle) TextDirection.Rtl else TextDirection.Ltr
            ),
            fontWeight = if (isFocused) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isFocused) Color.White else PosterTitleUnfocusedColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 9.dp, start = 2.dp, end = 2.dp)
                .then(
                    if (isFocused) Modifier.basicMarquee(iterations = 2, repeatDelayMillis = 2500)
                    else Modifier
                )
        )
        if (bottomMeta.isNotBlank()) {
            Text(
                text = bottomMeta,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum",
                    textDirection = if (isArabicTitle) TextDirection.Rtl else TextDirection.Ltr
                ),
                textAlign = if (isArabicTitle) TextAlign.Right else TextAlign.Left,
                color = if (isFocused) ZoetTextSecondary else ZoetTextTertiary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, start = 2.dp, end = 2.dp)
            )
        }
    }
}
