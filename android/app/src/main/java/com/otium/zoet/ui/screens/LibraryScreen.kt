package com.otium.zoet.ui.screens

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmarks
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.HistoryEntry
import com.otium.zoet.data.WatchProgress
import com.otium.zoet.ui.components.CapsuleStyle
import com.otium.zoet.ui.components.PosterCard
import com.otium.zoet.ui.components.QuickActionSheet
import com.otium.zoet.ui.components.TvSlidingSegmentedCapsule
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetError
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi
import kotlinx.coroutines.delay

private val LIBRARY_TABS = listOf("history" to "السجل", "favourites" to "المفضلة")

@Composable
fun LibraryScreen(
    favourites: List<CatalogueItem>,
    history: List<HistoryEntry>,
    focusRequestTrigger: Int = 0,
    onFocusRequestConsumed: () -> Unit = {},
    onToggleFavourite: (CatalogueItem) -> Unit = {},
    onRemoveHistory: (String) -> Unit = {},
    onClearAllHistory: () -> Unit = {},
    onResumeHistory: ((HistoryEntry) -> Unit)? = null,
    onExploreHome: () -> Unit = {},
    onItemClick: (CatalogueItem) -> Unit
) {
    var selectedTab by rememberSaveable { mutableIntStateOf(0) }
    var quickActionItem by remember { mutableStateOf<Pair<CatalogueItem, Boolean>?>(null) }
    var confirmClearHistory by remember { mutableStateOf(false) }
    val tabFocusRequesters = remember { LIBRARY_TABS.map { FocusRequester() } }
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LaunchedEffect(focusRequestTrigger) {
        if (focusRequestTrigger > 0) {
            delay(70)
            runCatching { tabFocusRequesters[selectedTab.coerceIn(0, 1)].requestFocus() }
            onFocusRequestConsumed()
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "المكتبة",
                style = MaterialTheme.typography.headlineSmall.copy(textDirection = TextDirection.Rtl),
                color = Color.White
            )

            TvSlidingSegmentedCapsule(
                options = LIBRARY_TABS,
                selectedIndex = selectedTab,
                label = { it.second },
                icon = { (id, _) -> if (id == "history") Icons.Default.History else Icons.Default.Bookmarks },
                count = { (id, _) -> if (id == "history") history.size else favourites.size },
                focusRequesters = tabFocusRequesters,
                onSelect = { idx, _ -> selectedTab = idx },
                style = CapsuleStyle.SOLID_LIGHT,
                horizontalPadding = 16.dp,
                verticalPadding = 8.dp
            )
        }

        AnimatedContent(
            targetState = selectedTab,
            transitionSpec = {
                val dir = if (targetState > initialState) 1 else -1
                (fadeIn(tween(180)) + slideInHorizontally(tween(200)) { it / 16 * dir })
                    .togetherWith(fadeOut(tween(130)) + slideOutHorizontally(tween(150)) { -it / 16 * dir })
            },
            label = "libraryTabContent",
            modifier = Modifier.fillMaxSize()
        ) { tab ->
            val isHistory = tab == 0
            val isEmpty = if (isHistory) history.isEmpty() else favourites.isEmpty()

            if (isEmpty) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isHistory) Icons.Default.History else Icons.Default.Bookmarks,
                            contentDescription = null,
                            tint = ZoetTextSecondary.copy(alpha = 0.45f),
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = if (isHistory) "سجل المشاهدة فارغ" else "المفضلة فارغة",
                            style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Rtl),
                            color = ZoetTextSecondary
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Button(
                            onClick = onExploreHome,
                            shape = RoundedCornerShape(22.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(22.dp), darkGapRing = true)
                        ) {
                            Text("استكشف الرئيسية", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            } else if (isHistory) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 10.dp,
                        bottom = 32.dp + navBottom
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item(key = "history_actions", span = { GridItemSpan(maxLineSpan) }, contentType = "header") {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "اضغط على أي عمل للمتابعة مباشرة",
                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                color = ZoetTextSecondary
                            )
                            Surface(
                                color = if (confirmClearHistory) ZoetError.copy(alpha = 0.22f) else Color(0xFF1A1010),
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.tvFocusableItem(
                                    shape = RoundedCornerShape(18.dp),
                                    focusedScale = 1.04f,
                                    unfocusedBorderColor = if (confirmClearHistory) ZoetError else Color(0xFF3A1E1E),
                                    onClick = {
                                        if (!confirmClearHistory) {
                                            confirmClearHistory = true
                                        } else {
                                            confirmClearHistory = false
                                            onClearAllHistory()
                                        }
                                    }
                                )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                                ) {
                                    Icon(
                                        Icons.Default.DeleteOutline,
                                        contentDescription = "مسح السجل",
                                        tint = Color(0xFFF08A84),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = if (confirmClearHistory) "اضغط مجدداً للتأكيد" else "مسح السجل",
                                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
                                        color = Color(0xFFF08A84)
                                    )
                                }
                            }
                        }
                    }
                    items(history, key = { "hist:${it.url}" }, contentType = { "poster" }) { entry ->
                        val item = remember(entry) {
                            CatalogueItem(
                                id = entry.id,
                                title = entry.title,
                                poster = entry.poster,
                                url = entry.url,
                                kind = entry.kind
                            )
                        }
                        val progress = remember(entry.positionMs, entry.durationMs) {
                            WatchProgress.ratio(entry.positionMs, entry.durationMs)
                        }
                        val badge = remember(entry.episodeNumber) {
                            if (entry.episodeNumber > 0) "ح ${entry.episodeNumber}" else null
                        }
                        val subtitle = remember(entry.positionMs, entry.durationMs) {
                            when {
                                entry.durationMs > 0L && entry.positionMs in 1L until entry.durationMs ->
                                    "متبقي ${ZoetBidi.formatTimeMs((entry.durationMs - entry.positionMs).coerceAtLeast(0L))}"
                                entry.positionMs > 0L -> ZoetBidi.formatTimeMs(entry.positionMs)
                                else -> ""
                            }
                        }
                        PosterCard(
                            item = item,
                            progress = progress,
                            badgeOverride = badge,
                            subtitleOverride = subtitle.ifEmpty { null },
                            onClick = {
                                if (onResumeHistory != null && entry.episodeUrl.isNotEmpty()) {
                                    onResumeHistory(entry)
                                } else {
                                    onItemClick(item)
                                }
                            },
                            // Fixed inverted tab bug: History is tab 0, Favourites is tab 1.
                            onLongClick = { quickActionItem = item to true }
                        )
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(5),
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 10.dp,
                        bottom = 32.dp + navBottom
                    ),
                    horizontalArrangement = Arrangement.spacedBy(16.dp),
                    verticalArrangement = Arrangement.spacedBy(22.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(favourites, key = { "fav:${it.url}" }, contentType = { "poster" }) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            onLongClick = { quickActionItem = item to false }
                        )
                    }
                }
            }
        }
    }

    quickActionItem?.let { (item, fromHistory) ->
        QuickActionSheet(
            item = item,
            isFavourite = favourites.any { it.url == item.url || it.id == item.id },
            showRemoveHistory = fromHistory,
            onToggleFavourite = { onToggleFavourite(item) },
            onRemoveHistory = { onRemoveHistory(item.url) },
            onDismiss = { quickActionItem = null }
        )
    }
}
