package com.otium.zoet.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.outlined.Bookmarks
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetRailSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetSurfaceSelected
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.theme.ZoetTextTertiary
import kotlinx.coroutines.launch

enum class ZoetTab(
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector
) {
    HOME("الرئيسية", Icons.Filled.Home, Icons.Outlined.Home),
    SEARCH("البحث", Icons.Filled.Search, Icons.Outlined.Search),
    LIBRARY("المكتبة", Icons.Filled.Bookmarks, Icons.Outlined.Bookmarks)
}

@Composable
fun TvNavRail(
    currentTab: ZoetTab,
    hasUpdateBadge: Boolean,
    onSelectTab: (ZoetTab) -> Unit,
    onHomeReselect: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    tabFocusRequesters: Map<ZoetTab, FocusRequester> = emptyMap(),
    settingsFocusRequester: FocusRequester? = null
) {
    val tabBounds = remember { mutableStateMapOf<ZoetTab, Pair<Float, Float>>() }
    val indicatorY = remember { Animatable(0f) }
    val indicatorH = remember { Animatable(0f) }
    var initialized by remember { mutableStateOf(false) }

    val targetBounds = tabBounds[currentTab]
    LaunchedEffect(currentTab, targetBounds) {
        if (targetBounds == null || targetBounds.second <= 0f) return@LaunchedEffect
        val (ty, th) = targetBounds
        if (!initialized) {
            indicatorY.snapTo(ty)
            indicatorH.snapTo(th)
            initialized = true
        } else {
            launch { indicatorY.animateTo(ty, ZoetMotion.railCapsuleSpringFloat()) }
            launch { indicatorH.animateTo(th, ZoetMotion.railCapsuleSpringFloat()) }
        }
    }

    Row(
        modifier = modifier
            .fillMaxHeight()
            .width(178.dp)
            .background(ZoetRailSurface)
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
                .padding(horizontal = 14.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column {
                // Refined monochrome brand lockup
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Text(
                        text = "ZOET",
                        style = MaterialTheme.typography.titleLarge.copy(
                            letterSpacing = 1.6.sp,
                            fontWeight = FontWeight.Black
                        ),
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.width(7.dp))
                    Surface(
                        color = ZoetSurfaceRaised,
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(1.dp, ZoetBorder)
                    ) {
                        Text(
                            text = "TV",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 10.sp,
                                letterSpacing = 0.8.sp,
                                fontWeight = FontWeight.Bold
                            ),
                            color = ZoetTextSecondary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(22.dp))

                // Primary tabs container with smoothly gliding vertical active capsule indicator
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .drawBehind {
                            val h = indicatorH.value
                            if (h > 0f) {
                                val r = 14.dp.toPx()
                                val y = indicatorY.value
                                val cr = CornerRadius(r, r)
                                drawRoundRect(
                                    color = ZoetSurfaceSelected,
                                    topLeft = Offset(0f, y),
                                    size = Size(size.width, h),
                                    cornerRadius = cr
                                )
                                drawRoundRect(
                                    color = Color.White.copy(alpha = 0.14f),
                                    topLeft = Offset(0f, y),
                                    size = Size(size.width, h),
                                    cornerRadius = cr,
                                    style = Stroke(width = 1.dp.toPx())
                                )
                                // Crisp vertical accent pill along the leading edge
                                val barW = 3.dp.toPx()
                                val barH = (h * 0.44f).coerceAtLeast(14.dp.toPx())
                                drawRoundRect(
                                    color = Color.White,
                                    topLeft = Offset(5.dp.toPx(), y + (h - barH) / 2f),
                                    size = Size(barW, barH),
                                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                                )
                            }
                        }
                ) {
                    ZoetTab.entries.forEach { tab ->
                        TvRailItem(
                            icon = if (currentTab == tab) tab.selectedIcon else tab.unselectedIcon,
                            label = tab.label,
                            selected = currentTab == tab,
                            drawOwnSelectionBg = false,
                            focusRequester = tabFocusRequesters[tab],
                            modifier = Modifier.onGloballyPositioned { coords ->
                                val y = coords.positionInParent().y
                                val h = coords.size.height.toFloat()
                                val prev = tabBounds[tab]
                                if (prev == null || prev.first != y || prev.second != h) {
                                    tabBounds[tab] = y to h
                                }
                            },
                            onClick = {
                                if (tab == ZoetTab.HOME && currentTab == ZoetTab.HOME) {
                                    onHomeReselect()
                                } else {
                                    onSelectTab(tab)
                                }
                            }
                        )
                    }
                }
            }

            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .padding(horizontal = 8.dp)
                        .background(Color.White.copy(alpha = 0.06f))
                )
                TvRailItem(
                    icon = if (hasUpdateBadge) Icons.Filled.Settings else Icons.Outlined.Settings,
                    label = "الإعدادات",
                    selected = false,
                    drawOwnSelectionBg = true,
                    showBadge = hasUpdateBadge,
                    focusRequester = settingsFocusRequester,
                    onClick = onOpenSettings
                )
            }
        }

        // Crisp 1dp hairline divider separating the rail from the AMOLED stage
        Box(
            modifier = Modifier
                .fillMaxHeight()
                .width(1.dp)
                .background(Color.White.copy(alpha = 0.07f))
        )
    }
}

@Composable
private fun TvRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    drawOwnSelectionBg: Boolean,
    showBadge: Boolean = false,
    focusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(
        targetValue = if (isFocused) 1.025f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "railItemScale"
    )
    val contentColor by animateColorAsState(
        targetValue = when {
            selected || isFocused -> Color.White
            else -> ZoetTextTertiary
        },
        animationSpec = ZoetMotion.colorTween(140),
        label = "railContentColor"
    )
    val focusBorderColor by animateColorAsState(
        targetValue = when {
            isFocused -> Color.White
            drawOwnSelectionBg && selected -> Color.White.copy(alpha = 0.25f)
            else -> Color.Transparent
        },
        animationSpec = ZoetMotion.colorTween(110),
        label = "railBorderColor"
    )
    val shape = RoundedCornerShape(14.dp)

    Box(
        contentAlignment = Alignment.CenterStart,
        modifier = modifier
            .fillMaxWidth()
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(shape)
            .background(
                when {
                    isFocused && !selected -> ZoetSurfaceVariant.copy(alpha = 0.9f)
                    drawOwnSelectionBg && selected -> ZoetSurfaceSelected
                    else -> Color.Transparent
                }
            )
            .then(
                if (focusBorderColor.alpha > 0.01f) {
                    Modifier.border(BorderStroke(if (isFocused) 2.dp else 1.dp, focusBorderColor), shape)
                } else {
                    Modifier
                }
            )
            .then(if (focusRequester != null) Modifier.focusRequester(focusRequester) else Modifier)
            .onFocusChanged { isFocused = it.isFocused }
            .focusable()
            .clickable(onClick = onClick)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = contentColor,
                    modifier = Modifier.size(20.dp)
                )
                if (showBadge) {
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(8.dp)
                            .clip(CircleShape)
                            .background(ZoetRailSurface)
                            .padding(1.5.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                    )
                }
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge.copy(
                    textDirection = TextDirection.Rtl
                ),
                fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Medium,
                color = contentColor,
                maxLines = 1
            )
        }
    }
}
