package com.otium.zoet.ui.components

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

@Composable
fun OfflineBanner(
    visible: Boolean,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    var wasOffline by remember { mutableStateOf(false) }
    var showReconnected by remember { mutableStateOf(false) }

    LaunchedEffect(visible) {
        if (visible) {
            wasOffline = true
            showReconnected = false
        } else if (wasOffline) {
            showReconnected = true
            delay(2_200L)
            showReconnected = false
        }
    }

    val isShown = visible || showReconnected
    val isOfflineMode = visible

    AnimatedVisibility(
        visible = isShown,
        enter = slideInVertically(
            initialOffsetY = { -it - 16 },
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioLowBouncy,
                stiffness = Spring.StiffnessMediumLow
            )
        ) + fadeIn(animationSpec = tween(durationMillis = 220)),
        exit = slideOutVertically(
            targetOffsetY = { -it - 16 },
            animationSpec = tween(durationMillis = 240)
        ) + fadeOut(animationSpec = tween(durationMillis = 180)),
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite }
    ) {
        val bgColor = if (isOfflineMode) Color(0xEB101010) else Color(0xEB0F1612)
        val borderColor = if (isOfflineMode) {
            Color.White.copy(alpha = 0.14f)
        } else {
            Color(0xFF86EFAC).copy(alpha = 0.28f)
        }

        Surface(
            color = bgColor,
            shape = RoundedCornerShape(999.dp),
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 6.dp
        ) {
            AnimatedContent(
                targetState = isOfflineMode,
                transitionSpec = {
                    fadeIn(tween(180)) togetherWith fadeOut(tween(140))
                },
                label = "offline_banner_state"
            ) { offline ->
                Row(
                    modifier = Modifier.padding(
                        start = 14.dp,
                        end = if (offline && onRetry != null) 8.dp else 14.dp,
                        top = 7.dp,
                        bottom = 7.dp
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = if (offline) Icons.Default.CloudOff else Icons.Default.Wifi,
                        contentDescription = null,
                        tint = if (offline) Color.White.copy(alpha = 0.86f) else Color(0xFF86EFAC),
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = if (offline) "لا يوجد اتصال — وضع التصفح المحلي" else "تمت استعادة الاتصال",
                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                        color = if (offline) Color.White.copy(alpha = 0.92f) else Color(0xFFE7F9EE),
                        maxLines = 1
                    )
                    if (offline && onRetry != null) {
                        Box(
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(Color.White.copy(alpha = 0.10f))
                                .clickable(onClick = onRetry)
                                .padding(horizontal = 10.dp, vertical = 4.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "إعادة التحقق من الاتصال",
                                    tint = Color.White.copy(alpha = 0.92f),
                                    modifier = Modifier.size(12.dp)
                                )
                                Text(
                                    text = "إعادة",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color.White.copy(alpha = 0.92f),
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
