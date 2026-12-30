package com.otium.zoet.ui.components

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
 * Single-focus-node TV interactive modifier tuned for low-power TV GPUs (e.g. Mali-G31 MP2).
 * Reads scale exclusively inside `graphicsLayer {}` so D-pad focus changes animate purely on
 * the GPU render node with zero per-frame recomposition.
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
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "tvFocusScale"
    )
    val primaryColor = focusedBorderColor ?: ZoetTextPrimary
    val borderColor = if (isFocused) primaryColor else unfocusedBorderColor
    val borderWidth = if (isFocused) focusedBorderWidth else unfocusedBorderWidth

    this
        .zIndex(if (elevateOnFocus && isFocused) 2f else 0f)
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .clip(shape)
        .border(BorderStroke(borderWidth, borderColor), shape)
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
 * Adds a crisp animated TV focus ring + GPU-only damped scale around standard interactive Material3 controls
 * without adding a second focus node or recomposing per animation frame.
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
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) focusedScale else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "tvFocusRingScale"
    )
    val primaryColor = focusedBorderColor ?: ZoetTextPrimary
    val borderColor = if (isFocused) primaryColor else unfocusedBorderColor
    val borderWidth = if (isFocused) focusedBorderWidth else unfocusedBorderWidth

    this
        .zIndex(if (elevateOnFocus && isFocused) 2f else 0f)
        .graphicsLayer {
            val s = scaleState.value
            scaleX = s
            scaleY = s
        }
        .then(
            if (isFocused && darkGapRing) {
                Modifier.border(BorderStroke(focusedBorderWidth + 1.5.dp, Color.Black.copy(alpha = 0.85f)), shape)
            } else {
                Modifier
            }
        )
        .border(BorderStroke(borderWidth, borderColor), shape)
        .onFocusChanged { state ->
            val focused = state.isFocused
            if (isFocused != focused) {
                isFocused = focused
                onFocusedChanged?.invoke(focused)
            }
        }
}
