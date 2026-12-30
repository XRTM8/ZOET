package com.otium.zoet.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.HistoryEntry
import com.otium.zoet.ui.HomeUiState
import com.otium.zoet.ui.components.CapsuleStyle
import com.otium.zoet.ui.components.PosterCard
import com.otium.zoet.ui.components.QuickActionSheet
import com.otium.zoet.ui.components.ResumeWatchPill
import com.otium.zoet.ui.components.TvPosterGridSkeleton
import com.otium.zoet.ui.components.TvSlidingSegmentedCapsule
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetBorderStrong
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetTextSecondary
import kotlinx.coroutines.launch

private val HOME_KINDS = listOf("series" to "المسلسلات", "movies" to "الأفلام")
private val HOME_SORTS = listOf(
    "desc" to "الأحدث",
    "r_desc" to "الإصدار",
    "views_desc" to "الأكثر مشاهدة",
    "stars_desc" to "الأعلى تقييماً"
)

@Composable
fun HomeScreen(
    state: HomeUiState,
    history: List<HistoryEntry>,
    favourites: List<CatalogueItem>,
    gridState: LazyGridState,
    requestInitialFocus: Boolean = false,
    restoreFocusUrl: String? = null,
    onInitialFocusConsumed: () -> Unit = {},
    onRestoreFocusConsumed: () -> Unit = {},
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
    val retryFocus = remember { FocusRequester() }
    val firstResumeFocus = remember { FocusRequester() }
    val firstPosterFocus = remember { FocusRequester() }
    val restorePosterFocus = remember { FocusRequester() }
    val sortTriggerFocus = remember { FocusRequester() }
    var quickActionItem by remember { mutableStateOf<Pair<CatalogueItem, Boolean>?>(null) }
    val recentHistory = remember(history) { history.take(4) }

    val shouldLoadMore by remember(state.items.size, state.hasNext, state.isAppending, state.error) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.hasNext &&
                !state.isAppending &&
                !state.isLoading &&
                state.error == null &&
                state.items.isNotEmpty() &&
                info.totalItemsCount > 0 &&
                lastVisible >= (info.totalItemsCount - 10).coerceAtLeast(0)
        }
    }

    var headerHasFocus by remember { mutableStateOf(false) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    // Reclaims ~58dp (~11% of 540dp TV viewport) while scrolling down through posters; stays visible if focused.
    val headerVisible by remember {
        derivedStateOf {
            headerHasFocus || sortMenuExpanded || gridState.firstVisibleItemIndex < 5
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    val hasEmptyError = state.error != null && state.items.isEmpty() && !state.isLoading
    LaunchedEffect(hasEmptyError) {
        if (hasEmptyError) {
            runCatching { retryFocus.requestFocus() }
        }
    }

    LaunchedEffect(requestInitialFocus, state.isLoading, state.items.isNotEmpty(), recentHistory.isNotEmpty()) {
        if (requestInitialFocus && !state.isLoading && state.items.isNotEmpty()) {
            delay(60)
            val ok = if (recentHistory.isNotEmpty()) {
                runCatching { firstResumeFocus.requestFocus(); true }.getOrDefault(false)
            } else {
                false
            }
            if (!ok) {
                runCatching { firstPosterFocus.requestFocus() }
            }
            onInitialFocusConsumed()
        }
    }

    LaunchedEffect(restoreFocusUrl, state.items.isNotEmpty()) {
        if (restoreFocusUrl != null && !state.isLoading) {
            delay(70)
            val inResume = recentHistory.firstOrNull()?.url == restoreFocusUrl
            val restored = when {
                inResume -> runCatching { firstResumeFocus.requestFocus(); true }.getOrDefault(false)
                state.items.any { it.url == restoreFocusUrl } ->
                    runCatching { restorePosterFocus.requestFocus(); true }.getOrDefault(false)
                else -> false
            }
            if (!restored) {
                if (recentHistory.isNotEmpty()) {
                    runCatching { firstResumeFocus.requestFocus() }
                } else {
                    runCatching { firstPosterFocus.requestFocus() }
                }
            }
            onRestoreFocusConsumed()
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val selectedKindIdx = HOME_KINDS.indexOfFirst { it.first == state.kind }.coerceAtLeast(0)
    val selectedSortIdx = HOME_SORTS.indexOfFirst { it.first == state.selectedSort }.coerceAtLeast(0)

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Unified TV capsule header: collapses smoothly while scrolling deep into posters to free vertical space.
            val currentSortLabel = HOME_SORTS.getOrNull(selectedSortIdx)?.second ?: "الأحدث"
            AnimatedVisibility(
                visible = headerVisible,
                enter = expandVertically(expandFrom = Alignment.Top) + fadeIn(),
                exit = shrinkVertically(shrinkTowards = Alignment.Top) + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .onFocusChanged { state ->
                            val f = state.hasFocus
                            if (headerHasFocus != f) headerHasFocus = f
                        }
                        .padding(horizontal = 22.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TvSlidingSegmentedCapsule(
                        options = HOME_KINDS,
                        selectedIndex = selectedKindIdx,
                        label = { it.second },
                        onSelect = { _, pair -> onSwitchKind(pair.first) },
                        style = CapsuleStyle.SOLID_LIGHT,
                        horizontalPadding = 18.dp,
                        verticalPadding = 7.dp,
                        cornerRadius = 18.dp
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (state.items.size > 1) {
                            Surface(
                                color = ZoetSurface,
                                shape = RoundedCornerShape(18.dp),
                                modifier = Modifier.tvFocusableItem(
                                    shape = RoundedCornerShape(18.dp),
                                    focusedScale = 1.05f,
                                    unfocusedBorderColor = ZoetBorder,
                                    onClick = {
                                        val pick = state.items.random()
                                        onItemClick(pick)
                                    }
                                )
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Shuffle,
                                        contentDescription = "فاجئني",
                                        tint = ZoetTextSecondary,
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "فاجئني",
                                        style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
                                        color = Color(0xFFF2F2F0)
                                    )
                                }
                            }
                        }

                        Box {
                        val selectedSortFocus = remember { FocusRequester() }
                        LaunchedEffect(sortMenuExpanded) {
                            if (sortMenuExpanded) {
                                delay(40)
                                runCatching { selectedSortFocus.requestFocus() }
                            }
                        }
                        Surface(
                            color = ZoetSurface,
                            shape = RoundedCornerShape(18.dp),
                            modifier = Modifier
                                .focusRequester(sortTriggerFocus)
                                .tvFocusableItem(
                                    shape = RoundedCornerShape(18.dp),
                                    focusedScale = 1.04f,
                                    unfocusedBorderColor = ZoetBorder,
                                    onClick = { sortMenuExpanded = true }
                                )
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                Text(
                                    text = currentSortLabel,
                                    style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
                                    color = Color(0xFFF2F2F0)
                                )
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowDown,
                                    contentDescription = null,
                                    tint = ZoetTextSecondary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        androidx.compose.material3.DropdownMenu(
                            expanded = sortMenuExpanded,
                            onDismissRequest = {
                                sortMenuExpanded = false
                                scope.launch {
                                    delay(30)
                                    runCatching { sortTriggerFocus.requestFocus() }
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            containerColor = Color(0xFF0E0E0E),
                            border = BorderStroke(1.dp, Color(0xFF262626)),
                            modifier = Modifier.width(174.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                HOME_SORTS.forEach { (code, label) ->
                                    val active = code == state.selectedSort
                                    var rowFocused by remember { mutableStateOf(false) }
                                    val itemShape = RoundedCornerShape(10.dp)
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .then(if (active) Modifier.focusRequester(selectedSortFocus) else Modifier)
                                            .clip(itemShape)
                                            .background(
                                                when {
                                                    rowFocused -> Color(0xFFF2F2F0)
                                                    active -> Color(0xFF1F1F1F)
                                                    else -> Color.Transparent
                                                }
                                            )
                                            .tvFocusableItem(
                                                shape = itemShape,
                                                focusedScale = 1.02f,
                                                focusedBorderColor = Color.Transparent,
                                                onFocusedChanged = { rowFocused = it },
                                                onClick = {
                                                    sortMenuExpanded = false
                                                    onSelectSort(code)
                                                    scope.launch {
                                                        delay(40)
                                                        runCatching { sortTriggerFocus.requestFocus() }
                                                    }
                                                }
                                            )
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                    ) {
                                        if (active) {
                                            Icon(
                                                imageVector = Icons.Default.Check,
                                                contentDescription = null,
                                                tint = if (rowFocused) Color(0xFF050505) else Color(0xFFF2F2F0),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        } else {
                                            Spacer(modifier = Modifier.size(16.dp))
                                        }
                                        Text(
                                            text = label,
                                            style = MaterialTheme.typography.bodyMedium.copy(textDirection = TextDirection.Rtl),
                                            color = when {
                                                rowFocused -> Color(0xFF050505)
                                                active -> Color(0xFFF2F2F0)
                                                else -> Color(0xFFC4C4C0)
                                            },
                                            fontWeight = if (active || rowFocused) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Surface(
                        color = ZoetSurface,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.tvFocusableItem(
                            shape = RoundedCornerShape(18.dp),
                            focusedScale = 1.05f,
                            unfocusedBorderColor = ZoetBorder,
                            onClick = onRetry
                        )
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.padding(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "تحديث",
                                tint = ZoetTextSecondary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                    }
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                when {
                    state.isLoading && state.items.isEmpty() -> {
                        TvPosterGridSkeleton(
                            count = 12,
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 12.dp,
                                bottom = 48.dp + navBottom
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    hasEmptyError -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.WifiOff,
                                    contentDescription = null,
                                    tint = ZoetTextSecondary.copy(alpha = 0.6f),
                                    modifier = Modifier.size(40.dp)
                                )
                                Text(
                                    text = state.error ?: "تعذر تحميل المحتوى",
                                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                                    color = ZoetTextSecondary
                                )
                                Button(
                                    onClick = onRetry,
                                    shape = RoundedCornerShape(22.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier
                                        .focusRequester(retryFocus)
                                        .tvFocusRing(shape = RoundedCornerShape(22.dp), darkGapRing = true)
                                ) {
                                    Text("إعادة المحاولة", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    !state.isLoading && state.items.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = "لا توجد أعمال متاحة حالياً",
                                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                                    color = ZoetTextSecondary
                                )
                                OutlinedButton(
                                    onClick = onRetry,
                                    shape = RoundedCornerShape(22.dp),
                                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(22.dp))
                                ) {
                                    Text("تحديث القائمة")
                                }
                            }
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Fixed(5),
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 10.dp,
                                bottom = 52.dp + navBottom
                            ),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (recentHistory.isNotEmpty()) {
                                item(
                                    key = "resume_strip",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "resume"
                                ) {
                                    if (recentHistory.size == 1) {
                                        val latest = recentHistory.first()
                                        ResumeWatchPill(
                                            entry = latest,
                                            modifier = Modifier.focusRequester(firstResumeFocus),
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
                                    } else {
                                        LazyRow(
                                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            itemsIndexed(
                                                recentHistory,
                                                key = { _, it -> "resume:${it.url}" },
                                                contentType = { _, _ -> "resume_pill" }
                                            ) { idx, entry ->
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
                                                    modifier = Modifier
                                                        .width(326.dp)
                                                        .then(if (idx == 0) Modifier.focusRequester(firstResumeFocus) else Modifier)
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            itemsIndexed(
                                items = state.items,
                                key = { _, it -> it.url },
                                contentType = { _, _ -> "poster" }
                            ) { idx, item ->
                                val isRestoreTarget = restoreFocusUrl != null && item.url == restoreFocusUrl
                                val cardMod = when {
                                    isRestoreTarget -> Modifier.focusRequester(restorePosterFocus)
                                    idx == 0 -> Modifier.focusRequester(firstPosterFocus)
                                    else -> Modifier
                                }
                                PosterCard(
                                    item = item,
                                    modifier = cardMod,
                                    onClick = { onItemClick(item) },
                                    onLongClick = { quickActionItem = item to false }
                                )
                            }

                            if (state.isAppending) {
                                item(
                                    key = "append_loading",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "footer"
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(18.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                            } else if (state.error != null) {
                                item(
                                    key = "append_error",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "footer_error"
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(12.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Surface(
                                            color = ZoetSurfaceRaised,
                                            shape = RoundedCornerShape(18.dp),
                                            modifier = Modifier.tvFocusableItem(
                                                shape = RoundedCornerShape(18.dp),
                                                unfocusedBorderColor = ZoetBorderStrong,
                                                onClick = onLoadMore
                                            )
                                        ) {
                                            Text(
                                                text = "تعذر تحميل المزيد  ·  إعادة المحاولة",
                                                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
                                                color = Color.White,
                                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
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
