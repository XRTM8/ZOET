package com.otium.zoet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.zIndex
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetTextPrimary

/**
 * Single-focus-node TV interactive modifier.
 * IMPORTANT: `combinedClickable` already creates a focus target internally, so do NOT add `.focusable()`
 * alongside it (which would create a duplicate focus node requiring two D-pad presses!).
 * `onFocusChanged` sits before `combinedClickable` so it observes the single focus node immediately.
 */
@OptIn(ExperimentalFoundationApi::class)
fun Modifier.tvFocusableItem(
    shape: Shape = RoundedCornerShape(14.dp),
    focusedScale: Float = 1.04f,
    focusedBorderColor: Color? = null,
    focusedBorderWidth: Dp = 2.dp,
    unfocusedBorderColor: Color = Color.Transparent,
    unfocusedBorderWidth: Dp = 1.dp,
    elevateOnFocus: Boolean = false,
    onFocusedChanged: ((Boolean) -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    onClick: () -> Unit
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "tvFocusScale"
    )
    val primaryColor = focusedBorderColor ?: ZoetTextPrimary
    val targetBorderColor = if (isFocused) primaryColor else unfocusedBorderColor
    val animatedBorderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = ZoetMotion.colorTween(100),
        label = "tvFocusBorder"
    )
    val borderWidth = if (isFocused) focusedBorderWidth else unfocusedBorderWidth
    val hasVisibleBorder = isFocused || unfocusedBorderColor != Color.Transparent || animatedBorderColor.alpha > 0.01f

    this
        .then(if (elevateOnFocus && isFocused) Modifier.zIndex(2f) else Modifier)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .clip(shape)
        .then(
            if (hasVisibleBorder) Modifier.border(BorderStroke(borderWidth, animatedBorderColor), shape)
            else Modifier
        )
        .onFocusChanged { state ->
            val focused = state.isFocused
            if (isFocused != focused) {
                isFocused = focused
                onFocusedChanged?.invoke(focused)
            }
        }
        .combinedClickable(
            onClick = onClick,
            onLongClick = onLongClick
        )
}

/**
 * Adds a crisp animated TV focus ring + damped GPU scale around standard interactive Material3 controls
 * (such as Button, OutlinedButton, TextButton, IconButton, OutlinedTextField) without adding a second focus node.
 */
fun Modifier.tvFocusRing(
    shape: Shape = RoundedCornerShape(20.dp),
    focusedScale: Float = 1.04f,
    focusedBorderColor: Color? = null,
    focusedBorderWidth: Dp = 2.dp,
    unfocusedBorderColor: Color = Color.Transparent,
    unfocusedBorderWidth: Dp = 1.dp,
    darkGapRing: Boolean = false,
    elevateOnFocus: Boolean = false,
    onFocusedChanged: ((Boolean) -> Unit)? = null
): Modifier = composed {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "tvFocusRingScale"
    )
    val primaryColor = focusedBorderColor ?: ZoetTextPrimary
    val targetBorderColor = if (isFocused) primaryColor else unfocusedBorderColor
    val animatedBorderColor by animateColorAsState(
        targetValue = targetBorderColor,
        animationSpec = ZoetMotion.colorTween(100),
        label = "tvFocusRingBorder"
    )
    val borderWidth = if (isFocused) focusedBorderWidth else unfocusedBorderWidth
    val hasVisibleBorder = isFocused || unfocusedBorderColor != Color.Transparent || animatedBorderColor.alpha > 0.01f

    this
        .then(if (elevateOnFocus && isFocused) Modifier.zIndex(2f) else Modifier)
        .graphicsLayer {
            scaleX = scale
            scaleY = scale
        }
        .then(
            if (isFocused && darkGapRing) {
                Modifier.border(BorderStroke(focusedBorderWidth + 1.5.dp, Color.Black.copy(alpha = 0.85f)), shape)
            } else {
                Modifier
            }
        )
        .then(
            if (hasVisibleBorder) Modifier.border(BorderStroke(borderWidth, animatedBorderColor), shape)
            else Modifier
        )
        .onFocusChanged { state ->
            val focused = state.isFocused
            if (isFocused != focused) {
                isFocused = focused
                onFocusedChanged?.invoke(focused)
            }
        }
}
