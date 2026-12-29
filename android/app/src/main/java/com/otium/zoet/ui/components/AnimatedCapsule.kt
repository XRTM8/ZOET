package com.otium.zoet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceSelected
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi
import kotlinx.coroutines.launch

enum class CapsuleStyle {
    /** Crisp solid white active capsule with dark text (high contrast TV primary switch). */
    SOLID_LIGHT,
    /** Restrained raised dark capsule with bright text & hairline edge (secondary chrome switch). */
    RAISED_DARK
}

/**
 * Reusable 10-foot TV segmented capsule with a GPU-drawn, damped-spring sliding active pill indicator.
 *
 * Distinct visual hierarchy for TV remotes:
 * - *Selected* segment sits atop the smoothly gliding active capsule background.
 * - *Focused* segment shows a crisp outer D-pad focus ring (with dark separator when focused over a solid
 *   white selected pill so the cursor never disappears!) plus subtle scale lift.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> TvSlidingSegmentedCapsule(
    options: List<T>,
    selectedIndex: Int,
    label: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    style: CapsuleStyle = CapsuleStyle.SOLID_LIGHT,
    icon: ((T) -> ImageVector)? = null,
    count: ((T) -> Int?)? = null,
    focusRequesters: List<FocusRequester>? = null,
    fillWidth: Boolean = false,
    horizontalPadding: Dp = 16.dp,
    verticalPadding: Dp = 8.dp,
    cornerRadius: Dp = 20.dp
) {
    if (options.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val itemBounds = remember(options.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val indicatorX = remember { Animatable(0f) }
    val indicatorW = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    val targetBounds = itemBounds[clampedIndex]
    LaunchedEffect(clampedIndex, targetBounds) {
        if (targetBounds == null || targetBounds.second <= 0f) return@LaunchedEffect
        val (tx, tw) = targetBounds
        if (!initialized) {
            indicatorX.snapTo(tx)
            indicatorW.snapTo(tw)
            initialized = true
        } else {
            launch { indicatorX.animateTo(tx, ZoetMotion.capsuleSpringFloat()) }
            launch { indicatorW.animateTo(tw, ZoetMotion.capsuleSpringFloat()) }
        }
    }

    val containerColor = ZoetSurface
    val activeCapsuleColor = when (style) {
        CapsuleStyle.SOLID_LIGHT -> Color.White
        CapsuleStyle.RAISED_DARK -> ZoetSurfaceSelected
    }
    val activeBorderColor = when (style) {
        CapsuleStyle.SOLID_LIGHT -> Color.Transparent
        CapsuleStyle.RAISED_DARK -> Color.White.copy(alpha = 0.20f)
    }
    val outerShape = RoundedCornerShape(cornerRadius + 4.dp)
    val pillShape = RoundedCornerShape(cornerRadius)

    Surface(
        color = containerColor,
        shape = outerShape,
        border = BorderStroke(1.dp, ZoetBorder),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier
                .padding(4.dp)
                .then(if (fillWidth) Modifier.fillMaxWidth() else Modifier)
                .drawBehind {
                    val w = indicatorW.value
                    if (w > 0f) {
                        val r = cornerRadius.toPx()
                        val cr = CornerRadius(r, r)
                        drawRoundRect(
                            color = activeCapsuleColor,
                            topLeft = Offset(indicatorX.value, 0f),
                            size = Size(w, size.height),
                            cornerRadius = cr
                        )
                        if (activeBorderColor != Color.Transparent) {
                            drawRoundRect(
                                color = activeBorderColor,
                                topLeft = Offset(indicatorX.value, 0f),
                                size = Size(w, size.height),
                                cornerRadius = cr,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            options.forEachIndexed { idx, option ->
                val isSelected = idx == clampedIndex
                var isFocused by remember { mutableStateOf(false) }
                val scale by animateFloatAsState(
                    targetValue = if (isFocused) 1.035f else 1f,
                    animationSpec = ZoetMotion.focusSpringFloat(),
                    label = "capsuleItemScale"
                )
                val targetTextColor = when {
                    isSelected && style == CapsuleStyle.SOLID_LIGHT -> Color.Black
                    isSelected && style == CapsuleStyle.RAISED_DARK -> Color.White
                    isFocused -> Color.White
                    else -> ZoetTextSecondary
                }
                val textColor by animateColorAsState(
                    targetValue = targetTextColor,
                    animationSpec = ZoetMotion.colorTween(130),
                    label = "capsuleTextColor"
                )
                val focusBorderColor by animateColorAsState(
                    targetValue = when {
                        isFocused && isSelected && style == CapsuleStyle.SOLID_LIGHT -> Color.White
                        isFocused -> Color.White
                        else -> Color.Transparent
                    },
                    animationSpec = ZoetMotion.colorTween(110),
                    label = "capsuleFocusBorder"
                )
                val itemText = label(option)
                val itemCount = count?.invoke(option)
                val requester = focusRequesters?.getOrNull(idx)

                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .then(if (fillWidth) Modifier.weight(1f) else Modifier)
                        .onGloballyPositioned { coords ->
                            val x = coords.positionInParent().x
                            val w = coords.size.width.toFloat()
                            val prev = itemBounds[idx]
                            if (prev == null || prev.first != x || prev.second != w) {
                                itemBounds[idx] = x to w
                            }
                        }
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .clip(pillShape)
                        .then(
                            if (isFocused && isSelected && style == CapsuleStyle.SOLID_LIGHT) {
                                Modifier
                                    .border(BorderStroke(2.5.dp, Color.White), pillShape)
                                    .padding(2.dp)
                                    .border(BorderStroke(1.5.dp, Color.Black.copy(alpha = 0.85f)), pillShape)
                            } else if (focusBorderColor.alpha > 0.01f) {
                                Modifier
                                    .border(BorderStroke(2.dp, focusBorderColor), pillShape)
                                    .padding(2.dp)
                            } else {
                                Modifier.padding(2.dp)
                            }
                        )
                        .background(
                            if (isFocused && !isSelected) ZoetSurfaceVariant.copy(alpha = 0.8f)
                            else Color.Transparent
                        )
                        .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                        .onFocusChanged { isFocused = it.isFocused }
                        .focusable()
                        .clickable { onSelect(idx, option) }
                        .padding(horizontal = horizontalPadding, vertical = verticalPadding)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (icon != null) {
                            Icon(
                                imageVector = icon(option),
                                contentDescription = null,
                                tint = textColor,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Text(
                            text = itemText,
                            style = MaterialTheme.typography.labelLarge.copy(
                                textDirection = if (ZoetBidi.containsArabic(itemText)) TextDirection.Rtl else TextDirection.Ltr
                            ),
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            color = textColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (itemCount != null && itemCount > 0) {
                            Text(
                                text = itemCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = textColor.copy(alpha = if (isSelected) 0.72f else 0.65f),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Scrollable horizontal pill bar for bounded TV filter sets (Home sort modes, Detail seasons, etc.).
 * Keeps all items in a single Row so the gliding active capsule smoothly traverses across the full strip,
 * and brings focused pills cleanly into view for D-pad remotes.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> TvScrollableSlidingPills(
    options: List<T>,
    selectedIndex: Int,
    label: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    contentPadding: PaddingValues = PaddingValues(horizontal = 24.dp),
    style: CapsuleStyle = CapsuleStyle.SOLID_LIGHT,
    pillSpacing: Dp = 8.dp,
    horizontalPadding: Dp = 15.dp,
    verticalPadding: Dp = 7.dp,
    cornerRadius: Dp = 18.dp
) {
    if (options.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()
    val itemBounds = remember(options.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val indicatorX = remember { Animatable(0f) }
    val indicatorW = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    val targetBounds = itemBounds[clampedIndex]
    LaunchedEffect(clampedIndex, targetBounds) {
        if (targetBounds == null || targetBounds.second <= 0f) return@LaunchedEffect
        val (tx, tw) = targetBounds
        if (!initialized) {
            indicatorX.snapTo(tx)
            indicatorW.snapTo(tw)
            initialized = true
        } else {
            launch { indicatorX.animateTo(tx, ZoetMotion.capsuleSpringFloat()) }
            launch { indicatorW.animateTo(tw, ZoetMotion.capsuleSpringFloat()) }
        }
    }

    val activeCapsuleColor = when (style) {
        CapsuleStyle.SOLID_LIGHT -> Color.White
        CapsuleStyle.RAISED_DARK -> ZoetSurfaceSelected
    }
    val pillShape = RoundedCornerShape(cornerRadius)

    Row(
        modifier = modifier
            .horizontalScroll(scrollState)
            .padding(contentPadding)
            .drawBehind {
                val w = indicatorW.value
                if (w > 0f) {
                    val r = cornerRadius.toPx()
                    drawRoundRect(
                        color = activeCapsuleColor,
                        topLeft = Offset(indicatorX.value, 0f),
                        size = Size(w, size.height),
                        cornerRadius = CornerRadius(r, r)
                    )
                }
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(pillSpacing)
    ) {
        options.forEachIndexed { idx, option ->
            val isSelected = idx == clampedIndex
            var isFocused by remember { mutableStateOf(false) }
            val bringIntoView = remember { BringIntoViewRequester() }
            val scale by animateFloatAsState(
                targetValue = if (isFocused) 1.045f else 1f,
                animationSpec = ZoetMotion.focusSpringFloat(),
                label = "scrollPillScale"
            )
            val textColor by animateColorAsState(
                targetValue = when {
                    isSelected && style == CapsuleStyle.SOLID_LIGHT -> Color.Black
                    isSelected -> Color.White
                    isFocused -> Color.White
                    else -> ZoetTextSecondary
                },
                animationSpec = ZoetMotion.colorTween(130),
                label = "scrollPillText"
            )
            val itemText = label(option)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .bringIntoViewRequester(bringIntoView)
                    .onGloballyPositioned { coords ->
                        val x = coords.positionInParent().x
                        val w = coords.size.width.toFloat()
                        val prev = itemBounds[idx]
                        if (prev == null || prev.first != x || prev.second != w) {
                            itemBounds[idx] = x to w
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                    }
                    .clip(pillShape)
                    .background(
                        when {
                            isSelected -> Color.Transparent
                            isFocused -> ZoetSurfaceVariant
                            else -> ZoetSurface
                        }
                    )
                    .border(
                        BorderStroke(
                            width = if (isFocused) 2.dp else 1.dp,
                            color = when {
                                isFocused && isSelected && style == CapsuleStyle.SOLID_LIGHT -> Color.Black.copy(alpha = 0.7f)
                                isFocused -> Color.White
                                isSelected -> Color.Transparent
                                else -> ZoetBorder
                            }
                        ),
                        pillShape
                    )
                    .onFocusChanged { state ->
                        val focused = state.isFocused
                        if (isFocused != focused) {
                            isFocused = focused
                            if (focused) {
                                scope.launch { bringIntoView.bringIntoView() }
                            }
                        }
                    }
                    .focusable()
                    .clickable { onSelect(idx, option) }
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding)
            ) {
                Text(
                    text = itemText,
                    style = MaterialTheme.typography.labelMedium.copy(
                        textDirection = if (ZoetBidi.containsArabic(itemText)) TextDirection.Rtl else TextDirection.Ltr
                    ),
                    fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                    color = textColor,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Single shared lightweight shimmer brush for TV loading skeletons — zero per-card infinite transitions.
 */
@Composable
fun rememberTvShimmerBrush(): Brush {
    val transition = rememberInfiniteTransition(label = "tvShimmer")
    val shift by transition.animateFloat(
        initialValue = -300f,
        targetValue = 900f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tvShimmerShift"
    )
    return Brush.linearGradient(
        colors = listOf(
            Color(0xFF101014),
            Color(0xFF1C1C23),
            Color(0xFF101014)
        ),
        start = Offset(shift, 0f),
        end = Offset(shift + 360f, 180f)
    )
}

@Composable
fun TvPosterGridSkeleton(
    modifier: Modifier = Modifier,
    count: Int = 12,
    contentPadding: PaddingValues = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 36.dp)
) {
    val brush = rememberTvShimmerBrush()
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 165.dp),
        userScrollEnabled = false,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
        modifier = modifier
    ) {
        items(count = count, key = { "skeleton_$it" }) {
            Column(modifier = Modifier.padding(4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(brush)
                        .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.04f)), RoundedCornerShape(12.dp))
                )
                Spacer(modifier = Modifier.height(8.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.76f)
                        .height(13.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(brush)
                )
                Spacer(modifier = Modifier.height(5.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.32f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(5.dp))
                        .background(brush)
                )
            }
        }
    }
}

@Composable
fun TvDetailSkeleton(modifier: Modifier = Modifier) {
    val brush = rememberTvShimmerBrush()
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 28.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            Box(
                modifier = Modifier
                    .width(188.dp)
                    .aspectRatio(2f / 3f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(brush)
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .padding(top = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.55f)
                        .height(26.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(brush)
                )
                Box(
                    modifier = Modifier
                        .fillMaxWidth(0.34f)
                        .height(16.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(brush)
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    repeat(3) {
                        Box(
                            modifier = Modifier
                                .width(72.dp)
                                .height(26.dp)
                                .clip(RoundedCornerShape(13.dp))
                                .background(brush)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Box(
                    modifier = Modifier
                        .width(168.dp)
                        .height(44.dp)
                        .clip(RoundedCornerShape(22.dp))
                        .background(brush)
                )
            }
        }
        Spacer(modifier = Modifier.height(6.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.85f)
                .height(14.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(brush)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth(0.68f)
                .height(14.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(brush)
        )
        Spacer(modifier = Modifier.height(8.dp))
        repeat(4) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(58.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(brush)
            )
        }
    }
}
