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
import com.otium.zoet.ui.theme.ZoetHairline
import com.otium.zoet.ui.theme.ZoetHairlineStrong
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetSurfaceSelected
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import com.otium.zoet.ui.theme.ZoetTextPrimary
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi
import kotlinx.coroutines.launch

enum class CapsuleStyle {
    /** Obsidian frosted raised pill (`#222222` + subtle top hairline) — calm, secondary switchers. */
    OBSIDIAN_FROSTED,
    /** Restrained raised dark capsule (`#1B1B1B`) for secondary chrome switches. */
    RAISED_DARK,
    /** Crisp Bone sliding pill (`#F2F2F0` fill, `#050505` label/icon) — primary TV switchers. */
    SOLID_LIGHT
}

/**
 * Floating Hairline Underline tabs: zero heavy outer capsule boxes!
 * Renders clean text tabs with a smoothly gliding 3dp rounded underline indicator beneath the active tab,
 * plus crisp D-pad focus highlight.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun <T> TvFloatingHairlineTabs(
    options: List<T>,
    selectedIndex: Int,
    label: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    icon: ((T) -> ImageVector)? = null,
    count: ((T) -> Int?)? = null,
    focusRequesters: List<FocusRequester>? = null,
    scrollable: Boolean = false,
    tabSpacing: Dp = 6.dp,
    horizontalPadding: Dp = 14.dp,
    verticalPadding: Dp = 9.dp
) {
    if (options.isEmpty()) return
    val clampedIndex = selectedIndex.coerceIn(0, options.lastIndex)
    val itemBounds = remember(options.size) { mutableStateMapOf<Int, Pair<Float, Float>>() }
    val indicatorX = remember { Animatable(0f) }
    val indicatorW = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }
    val scrollState = rememberScrollState()
    val scope = rememberCoroutineScope()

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

    val rowModifier = modifier
        .then(if (scrollable) Modifier.horizontalScroll(scrollState) else Modifier)
        .drawBehind {
            val w = indicatorW.value
            if (w > 0f) {
                val barH = 3.dp.toPx()
                val inset = 10.dp.toPx().coerceAtMost(w * 0.22f)
                val drawW = (w - inset * 2f).coerceAtLeast(12.dp.toPx())
                val drawX = indicatorX.value + (w - drawW) / 2f
                drawRoundRect(
                    color = ZoetTextPrimary,
                    topLeft = Offset(drawX, size.height - barH),
                    size = Size(drawW, barH),
                    cornerRadius = CornerRadius(barH / 2f, barH / 2f)
                )
            }
        }
        .padding(bottom = 5.dp)

    Row(
        modifier = rowModifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(tabSpacing)
    ) {
        options.forEachIndexed { idx, option ->
            val isSelected = idx == clampedIndex
            var isFocused by remember { mutableStateOf(false) }
            val bringIntoView = remember { BringIntoViewRequester() }
            val scaleState = animateFloatAsState(
                targetValue = if (isFocused) 1.03f else 1f,
                animationSpec = ZoetMotion.focusSpringFloat(),
                label = "hairlineTabScale"
            )
            val textColor = if (isSelected || isFocused) ZoetTextPrimary else ZoetTextSecondary
            val itemText = label(option)
            val itemCount = count?.invoke(option)
            val requester = focusRequesters?.getOrNull(idx)
            val pillShape = remember { RoundedCornerShape(12.dp) }

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .then(if (scrollable) Modifier.bringIntoViewRequester(bringIntoView) else Modifier)
                    .onGloballyPositioned { coords ->
                        val x = coords.positionInParent().x
                        val w = coords.size.width.toFloat()
                        val prev = itemBounds[idx]
                        if (prev == null || prev.first != x || prev.second != w) {
                            itemBounds[idx] = x to w
                        }
                    }
                    .graphicsLayer {
                        val s = scaleState.value
                        scaleX = s
                        scaleY = s
                    }
                    .clip(pillShape)
                    .background(if (isFocused) ZoetSurfaceVariant else Color.Transparent)
                    .then(
                        if (isFocused) Modifier.border(BorderStroke(1.75.dp, ZoetTextPrimary), pillShape)
                        else Modifier
                    )
                    .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                    .onFocusChanged { state ->
                        val focused = state.isFocused
                        if (isFocused != focused) {
                            isFocused = focused
                            if (focused && scrollable) {
                                scope.launch { bringIntoView.bringIntoView() }
                            }
                        }
                    }
                    .clickable { onSelect(idx, option) }
                    .padding(horizontal = horizontalPadding, vertical = verticalPadding)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    if (icon != null) {
                        Icon(
                            imageVector = icon(option),
                            contentDescription = null,
                            tint = textColor,
                            modifier = Modifier.size(17.dp)
                        )
                    }
                    Text(
                        text = itemText,
                        style = MaterialTheme.typography.titleSmall.copy(
                            textDirection = if (ZoetBidi.containsArabic(itemText)) TextDirection.Rtl else TextDirection.Ltr
                        ),
                        fontWeight = if (isSelected || isFocused) FontWeight.Bold else FontWeight.Medium,
                        color = textColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (itemCount != null && itemCount > 0) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .background(if (isSelected) ZoetSurfaceSelected else ZoetSurfaceRaised)
                                .padding(horizontal = 6.dp, vertical = 1.dp)
                        ) {
                            Text(
                                text = itemCount.toString(),
                                style = MaterialTheme.typography.labelSmall.copy(
                                    fontFeatureSettings = "tnum"
                                ),
                                color = if (isSelected) ZoetTextPrimary else ZoetTextSecondary,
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
 * Reusable 10-foot TV segmented capsule with a GPU-drawn, damped-spring sliding Obsidian Frosted pill.
 * Single focus node per option (`clickable` without duplicate `.focusable()`).
 */
@Composable
fun <T> TvSlidingSegmentedCapsule(
    options: List<T>,
    selectedIndex: Int,
    label: (T) -> String,
    onSelect: (Int, T) -> Unit,
    modifier: Modifier = Modifier,
    style: CapsuleStyle = CapsuleStyle.OBSIDIAN_FROSTED,
    icon: ((T) -> ImageVector)? = null,
    count: ((T) -> Int?)? = null,
    focusRequesters: List<FocusRequester>? = null,
    fillWidth: Boolean = false,
    horizontalPadding: Dp = 14.dp,
    verticalPadding: Dp = 8.dp,
    cornerRadius: Dp = 16.dp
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

    val isSolidLight = style == CapsuleStyle.SOLID_LIGHT
    val activeCapsuleColor = when (style) {
        CapsuleStyle.SOLID_LIGHT -> Color(0xFFF2F2F0)
        CapsuleStyle.OBSIDIAN_FROSTED -> ZoetSurfaceSelected
        CapsuleStyle.RAISED_DARK -> ZoetSurfaceVariant
    }
    val activeBorderColor = if (isSolidLight) Color.Transparent else ZoetHairlineStrong
    val outerShape = RoundedCornerShape(cornerRadius + 4.dp)
    val pillShape = RoundedCornerShape(cornerRadius)

    Surface(
        color = Color(0xFF0E0E0E),
        shape = outerShape,
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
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
                        if (activeBorderColor.alpha > 0.01f) {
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
                val scaleState = animateFloatAsState(
                    targetValue = if (isFocused) 1.03f else 1f,
                    animationSpec = ZoetMotion.focusSpringFloat(),
                    label = "capsuleItemScale"
                )
                val textColor = when {
                    isSelected && isSolidLight -> Color(0xFF050505)
                    isSelected || isFocused -> ZoetTextPrimary
                    else -> ZoetTextSecondary
                }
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
                            val s = scaleState.value
                            scaleX = s
                            scaleY = s
                        }
                        .clip(pillShape)
                        .then(
                            if (isFocused) {
                                Modifier.border(
                                    BorderStroke(2.dp, if (isSelected && isSolidLight) Color(0xFF050505) else ZoetTextPrimary),
                                    pillShape
                                )
                            } else {
                                Modifier
                            }
                        )
                        .background(
                            when {
                                isFocused && !isSelected -> Color(0xFF222222)
                                else -> Color.Transparent
                            }
                        )
                        .then(if (requester != null) Modifier.focusRequester(requester) else Modifier)
                        .onFocusChanged { state ->
                            val f = state.isFocused
                            if (isFocused != f) isFocused = f
                        }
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
                                color = textColor.copy(alpha = 0.72f),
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
 * Single shared lightweight shimmer brush for TV loading skeletons — strictly neutral Obsidian.
 */
@Composable
fun rememberTvShimmerBrush(): Brush {
    // Calm static Obsidian placeholder prevents continuous GPU/CPU contention on TV cold start.
    return remember {
        Brush.linearGradient(
            colors = listOf(
                Color(0xFF101010),
                Color(0xFF161616),
                Color(0xFF101010)
            )
        )
    }
}

@Composable
fun TvPosterGridSkeleton(
    modifier: Modifier = Modifier,
    columns: Int = 5,
    count: Int = 10,
    contentPadding: PaddingValues = PaddingValues(start = 24.dp, end = 24.dp, top = 12.dp, bottom = 36.dp)
) {
    val brush = rememberTvShimmerBrush()
    LazyVerticalGrid(
        columns = GridCells.Fixed(columns),
        userScrollEnabled = false,
        contentPadding = contentPadding,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalArrangement = Arrangement.spacedBy(22.dp),
        modifier = modifier
    ) {
        items(count = count, key = { "skeleton_$it" }) {
            Column(modifier = Modifier.padding(2.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(2f / 3f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(brush)
                        .border(BorderStroke(1.dp, ZoetHairline), RoundedCornerShape(12.dp))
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
