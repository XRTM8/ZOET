package com.otium.zoet.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceVariant

enum class ZoetTab(val label: String) {
    HOME("الرئيسية"),
    SEARCH("البحث"),
    LIBRARY("المكتبة")
}

@Composable
fun TvNavRail(
    currentTab: ZoetTab,
    hasUpdateBadge: Boolean,
    onSelectTab: (ZoetTab) -> Unit,
    onHomeReselect: () -> Unit,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .width(168.dp)
            .background(Color(0xFF080808))
            .padding(horizontal = 14.dp, vertical = 22.dp),
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp)
            ) {
                Text(
                    text = "ZOET",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(modifier = Modifier.width(6.dp))
                Surface(
                    color = ZoetSurfaceVariant,
                    shape = RoundedCornerShape(6.dp)
                ) {
                    Text(
                        text = "TV",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            TvRailItem(
                icon = Icons.Default.Home,
                label = ZoetTab.HOME.label,
                selected = currentTab == ZoetTab.HOME,
                onClick = {
                    if (currentTab == ZoetTab.HOME) onHomeReselect() else onSelectTab(ZoetTab.HOME)
                }
            )
            TvRailItem(
                icon = Icons.Default.Search,
                label = ZoetTab.SEARCH.label,
                selected = currentTab == ZoetTab.SEARCH,
                onClick = { onSelectTab(ZoetTab.SEARCH) }
            )
            TvRailItem(
                icon = Icons.Default.Bookmarks,
                label = ZoetTab.LIBRARY.label,
                selected = currentTab == ZoetTab.LIBRARY,
                onClick = { onSelectTab(ZoetTab.LIBRARY) }
            )
        }

        TvRailItem(
            icon = Icons.Default.Settings,
            label = "الإعدادات",
            selected = false,
            showBadge = hasUpdateBadge,
            onClick = onOpenSettings
        )
    }
}

@Composable
private fun TvRailItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    showBadge: Boolean = false,
    onClick: () -> Unit
) {
    var isFocused by remember { mutableStateOf(false) }
    val bgColor = when {
        selected -> MaterialTheme.colorScheme.primary
        isFocused -> ZoetSurfaceVariant
        else -> ZoetSurface
    }
    val contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface

    Surface(
        color = bgColor,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .onFocusChanged { isFocused = it.isFocused }
            .tvFocusableItem(
                shape = RoundedCornerShape(14.dp),
                focusedScale = 1.02f,
                unfocusedBorderColor = if (selected) androidx.compose.ui.graphics.Color.Transparent
                else ZoetBorder.copy(alpha = 0.35f),
                onClick = onClick
            )
    ) {
        Box(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                BadgedBox(
                    badge = {
                        if (showBadge) {
                            Badge(
                                containerColor = if (selected) MaterialTheme.colorScheme.onPrimary
                                else MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = contentColor,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = if (selected || isFocused) FontWeight.SemiBold else FontWeight.Normal,
                    color = contentColor
                )
            }
        }
    }
}
