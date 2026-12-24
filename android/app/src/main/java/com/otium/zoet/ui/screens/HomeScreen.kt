package com.otium.zoet.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.HistoryEntry
import com.otium.zoet.ui.HomeUiState
import com.otium.zoet.ui.components.PosterCard
import com.otium.zoet.ui.components.QuickActionSheet
import com.otium.zoet.ui.components.ResumeWatchPill
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    state: HomeUiState,
    history: List<HistoryEntry>,
    favourites: List<CatalogueItem>,
    gridState: LazyGridState,
    onSwitchKind: (String) -> Unit,
    onSelectSort: (String) -> Unit = {},
    onSelectGenre: (String) -> Unit = {},
    onLoadMore: () -> Unit,
    onRetry: () -> Unit,
    onToggleFavourite: (CatalogueItem) -> Unit,
    onRemoveHistory: (String) -> Unit,
    onResumeHistory: (HistoryEntry) -> Unit,
    onItemClick: (CatalogueItem) -> Unit
) {
    val scope = rememberCoroutineScope()
    var quickActionItem by remember { mutableStateOf<Pair<CatalogueItem, Boolean>?>(null) }

    val shouldLoadMore by remember(state.items.size, state.hasNext, state.isAppending) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.hasNext &&
                !state.isAppending &&
                state.items.isNotEmpty() &&
                info.totalItemsCount > 0 &&
                lastVisible >= (info.totalItemsCount - 10).coerceAtLeast(0)
        }
    }

    val showScrollTop by remember {
        derivedStateOf { gridState.firstVisibleItemIndex >= 4 }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = ZoetSurface,
                    shape = RoundedCornerShape(24.dp),
                    border = BorderStroke(1.dp, ZoetBorder)
                ) {
                    Row(modifier = Modifier.padding(4.dp)) {
                        SegmentTab("المسلسلات", state.kind == "series") { onSwitchKind("series") }
                        SegmentTab("الأفلام", state.kind == "movies") { onSwitchKind("movies") }
                    }
                }

                Surface(
                    color = ZoetSurface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.tvFocusableItem(
                        shape = RoundedCornerShape(20.dp),
                        focusedScale = 1.04f,
                        unfocusedBorderColor = ZoetBorder,
                        onClick = onRetry
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Refresh,
                            contentDescription = "تحديث",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "تحديث",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.padding(bottom = 8.dp)
            ) {
                val sorts = listOf(
                    "desc" to "الأحدث إضافة",
                    "r_desc" to "الأحدث إصداراً",
                    "views_desc" to "الأكثر مشاهدة",
                    "stars_desc" to "الأعلى تقييماً"
                )
                items(sorts, key = { it.first }) { (code, label) ->
                    val selected = state.selectedSort == code
                    Surface(
                        color = if (selected) MaterialTheme.colorScheme.primary else ZoetSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.tvFocusableItem(
                            shape = RoundedCornerShape(18.dp),
                            focusedScale = 1.05f,
                            unfocusedBorderColor = if (selected) MaterialTheme.colorScheme.primary else ZoetBorder,
                            onClick = { onSelectSort(code) }
                        )
                    ) {
                        Text(
                            text = label,
                            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                            style = MaterialTheme.typography.labelMedium,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            if (state.categories.isNotEmpty()) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(bottom = 8.dp)
                ) {
                    item(key = "all") {
                        val selected = state.selectedGenre == "all"
                        Surface(
                            color = if (selected) ZoetSurfaceVariant else Color.Transparent,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.tvFocusableItem(
                                shape = RoundedCornerShape(16.dp),
                                focusedScale = 1.05f,
                                unfocusedBorderColor = if (selected) MaterialTheme.colorScheme.onSurface else ZoetBorder,
                                onClick = { onSelectGenre("all") }
                            )
                        ) {
                            Text(
                                text = "الكل",
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    items(state.categories, key = { it.id }) { cat ->
                        val selected = state.selectedGenre == cat.id
                        Surface(
                            color = if (selected) ZoetSurfaceVariant else Color.Transparent,
                            shape = RoundedCornerShape(16.dp),
                            modifier = Modifier.tvFocusableItem(
                                shape = RoundedCornerShape(16.dp),
                                focusedScale = 1.05f,
                                unfocusedBorderColor = if (selected) MaterialTheme.colorScheme.onSurface else ZoetBorder,
                                onClick = { onSelectGenre(cat.id) }
                            )
                        ) {
                            Text(
                                text = cat.name,
                                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                style = MaterialTheme.typography.labelSmall,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    state.isLoading && state.items.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.error != null && state.items.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(text = state.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                Spacer(modifier = Modifier.height(12.dp))
                                Button(
                                    onClick = onRetry,
                                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(24.dp))
                                ) { Text("إعادة المحاولة") }
                            }
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 165.dp),
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 6.dp,
                                bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(16.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            val recentHistory = history.take(3)
                            if (recentHistory.size == 1) {
                                val latest = recentHistory.first()
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    ResumeWatchPill(
                                        entry = latest,
                                        onClick = { onResumeHistory(latest) },
                                        onLongClick = {
                                            quickActionItem = CatalogueItem(
                                                id = latest.id,
                                                title = latest.title,
                                                poster = latest.poster,
                                                url = latest.url,
                                                kind = latest.kind
                                            ) to true
                                        }
                                    )
                                }
                            } else if (recentHistory.size > 1) {
                                item(span = { GridItemSpan(maxLineSpan) }) {
                                    LazyRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        items(recentHistory, key = { it.url }) { entry ->
                                            ResumeWatchPill(
                                                entry = entry,
                                                onClick = { onResumeHistory(entry) },
                                                onLongClick = {
                                                    quickActionItem = CatalogueItem(
                                                        id = entry.id,
                                                        title = entry.title,
                                                        poster = entry.poster,
                                                        url = entry.url,
                                                        kind = entry.kind
                                                    ) to true
                                                },
                                                modifier = Modifier.width(290.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            items(state.items, key = { it.url }, contentType = { "poster" }) { item ->
                                PosterCard(
                                    item = item,
                                    onClick = { onItemClick(item) },
                                    onLongClick = { quickActionItem = item to false }
                                )
                            }

                            if (state.isAppending) {
                                item(span = { GridItemSpan(maxLineSpan) }, contentType = "footer") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator()
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = showScrollTop,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 24.dp, bottom = 24.dp)
        ) {
            SmallFloatingActionButton(
                onClick = { scope.launch { gridState.animateScrollToItem(0) } },
                shape = CircleShape,
                containerColor = ZoetSurfaceVariant,
                contentColor = MaterialTheme.colorScheme.primary,
                modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
            ) {
                Icon(Icons.Default.KeyboardArrowUp, contentDescription = "للأعلى")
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

@Composable
private fun SegmentTab(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        color = if (selected) ZoetSurfaceVariant else Color.Transparent,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.tvFocusableItem(
            shape = RoundedCornerShape(20.dp),
            focusedScale = 1.03f,
            onClick = onClick
        )
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 9.dp)
        )
    }
}
