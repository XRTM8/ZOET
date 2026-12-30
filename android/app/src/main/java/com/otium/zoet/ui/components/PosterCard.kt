package com.otium.zoet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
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
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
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
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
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

    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.055f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "posterScale"
    )
    val frameBorderColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else ZoetHairline,
        animationSpec = ZoetMotion.colorTween(110),
        label = "posterBorder"
    )
    val titleColor by animateColorAsState(
        targetValue = if (isFocused) Color.White else ZoetTextPrimary.copy(alpha = 0.88f),
        animationSpec = ZoetMotion.colorTween(110),
        label = "posterTitle"
    )
    val yearColor by animateColorAsState(
        targetValue = if (isFocused) ZoetTextSecondary else ZoetTextTertiary,
        animationSpec = ZoetMotion.colorTween(110),
        label = "posterYear"
    )
    val posterShape = remember { RoundedCornerShape(12.dp) }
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
            .then(if (isFocused) Modifier.zIndex(2f) else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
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
                    scaleX = scale
                    scaleY = scale
                }
                .clip(posterShape)
                .background(ZoetSurfaceVariant)
                .border(
                    BorderStroke(if (isFocused) 2.25.dp else 1.dp, frameBorderColor),
                    posterShape
                ),
            contentAlignment = Alignment.Center
        ) {
            if (showFallback) {
                Icon(
                    imageVector = Icons.Default.Movie,
                    contentDescription = null,
                    tint = ZoetTextTertiary.copy(alpha = 0.5f),
                    modifier = Modifier.size(34.dp)
                )
            }
            if (item.poster.isNotBlank()) {
                val request = remember(item.poster) {
                    ImageRequest.Builder(context)
                        .data(item.poster)
                        .size(240, 360)
                        .crossfade(false)
                        .build()
                }
                AsyncImage(
                    model = request,
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    onError = { showFallback = true },
                    onSuccess = { showFallback = false },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // Crisp dark bottom scrim whenever a rating badge or progress bar sits at the foot
            if (hasValidRating || clampedProgress > 0.02f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(52.dp)
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.72f))
                            )
                        )
                )
            }

            if (!topBadge.isNullOrBlank()) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(7.dp)
                        .clip(RoundedCornerShape(7.dp))
                        .background(ZoetScrim)
                        .padding(horizontal = 7.dp, vertical = 3.dp)
                ) {
                    Text(
                        text = topBadge,
                        style = MaterialTheme.typography.labelSmall.copy(
                            textDirection = if (isArabicBadge) TextDirection.Rtl else TextDirection.Ltr,
                            fontFeatureSettings = "tnum"
                        ),
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFFF2F2F0),
                        maxLines = 1
                    )
                }
            }

            if (hasValidRating) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(start = 7.dp, bottom = if (clampedProgress > 0.02f) 10.dp else 7.dp)
                        .clip(RoundedCornerShape(7.dp))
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
                        color = Color(0xFFF2F2F0),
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
                        .background(Color.White.copy(alpha = 0.20f))
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(clampedProgress)
                            .height(3.dp)
                            .background(Color(0xFFF2F2F0))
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
            color = titleColor,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .padding(top = 10.dp, start = 2.dp, end = 2.dp)
                .then(if (isFocused) Modifier.basicMarquee(iterations = Int.MAX_VALUE) else Modifier)
        )
        if (bottomMeta.isNotBlank()) {
            Text(
                text = bottomMeta,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontFeatureSettings = "tnum",
                    textDirection = if (isArabicTitle) TextDirection.Rtl else TextDirection.Ltr
                ),
                textAlign = if (isArabicTitle) androidx.compose.ui.text.style.TextAlign.Right else androidx.compose.ui.text.style.TextAlign.Left,
                color = yearColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp, start = 2.dp, end = 2.dp)
            )
        }
    }
}
