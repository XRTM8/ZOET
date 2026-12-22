package com.otium.zoet.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvFocusableItem(
    shape: Shape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.04f,
    unfocusedBorderColor: Color = Color.Transparent,
    unfocusedBorderWidth: Dp = 1.dp,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "tvFocusScale"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val borderStroke = remember(isFocused, primaryColor, unfocusedBorderColor, unfocusedBorderWidth) {
        if (isFocused) {
            BorderStroke(2.5.dp, primaryColor)
        } else if (unfocusedBorderColor != Color.Transparent) {
            BorderStroke(unfocusedBorderWidth, unfocusedBorderColor)
        } else {
            null
        }
    }

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier)
        .onFocusChanged { isFocused = it.isFocused }
        .focusable()
        .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
}

/**
 * Adds a visible TV focus ring + subtle scale around standard interactive Material3 controls
 * (such as Button, OutlinedButton, TextButton, IconButton, FilterChip) without duplicating click handlers.
 */
fun Modifier.tvFocusRing(
    shape: Shape = RoundedCornerShape(20.dp),
    focusedScale: Float = 1.04f,
    unfocusedBorderColor: Color = Color.Transparent,
    unfocusedBorderWidth: Dp = 1.dp
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = tween(durationMillis = 90),
        label = "tvFocusRingScale"
    )
    val primaryColor = MaterialTheme.colorScheme.primary
    val borderStroke = remember(isFocused, primaryColor, unfocusedBorderColor, unfocusedBorderWidth) {
        if (isFocused) {
            BorderStroke(2.5.dp, primaryColor)
        } else if (unfocusedBorderColor != Color.Transparent) {
            BorderStroke(unfocusedBorderWidth, unfocusedBorderColor)
        } else {
            null
        }
    }

    this
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(if (borderStroke != null) Modifier.border(borderStroke, shape) else Modifier)
        .onFocusChanged { isFocused = it.isFocused }
}
