package com.otium.zoet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import com.otium.zoet.ui.components.tvFocusRing
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.otium.zoet.ui.components.tvFocusableItem
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.ui.SearchUiState
import com.otium.zoet.ui.components.PosterCard
import com.otium.zoet.ui.components.QuickActionSheet
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import kotlinx.coroutines.delay

@Composable
fun SearchScreen(
    state: SearchUiState,
    suggestedItems: List<CatalogueItem> = emptyList(),
    favourites: List<CatalogueItem> = emptyList(),
    recentSearches: List<String> = emptyList(),
    focusRequestTrigger: Int = 0,
    onQueryChange: (String) -> Unit,
    onSearch: (String?) -> Unit,
    onLoadMore: () -> Unit = {},
    onToggleFavourite: (CatalogueItem) -> Unit = {},
    onItemClick: (CatalogueItem) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val gridState = rememberLazyGridState()
    var quickActionItem by remember { mutableStateOf<CatalogueItem?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var extraCategoryPool by remember { mutableStateOf<List<CatalogueItem>>(emptyList()) }
    var isLoadingCategory by remember { mutableStateOf(false) }

    LaunchedEffect(selectedCategory) {
        if (selectedCategory != null && extraCategoryPool.isEmpty() && !isLoadingCategory) {
            isLoadingCategory = true
            val repo = com.otium.zoet.data.ZoetRepository()
            val fetched = mutableListOf<CatalogueItem>()
            for (kind in listOf("series", "movies")) {
                for (page in 1..3) {
                    val res = repo.fetchHome(kind, page).getOrNull() ?: break
                    if (res.items.isEmpty()) break
                    fetched.addAll(res.items)
                    if (res.nextPage == null) break
                }
            }
            if (fetched.isNotEmpty()) {
                extraCategoryPool = fetched.distinctBy { it.url }
            }
            isLoadingCategory = false
        }
    }

    val combinedPool = remember(suggestedItems, extraCategoryPool) {
        (suggestedItems + extraCategoryPool).distinctBy { it.url }
    }
    val categoryCounts = remember(combinedPool) {
        combinedPool.flatMap { it.genres }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedByDescending { it.value }
            .take(12)
    }

    val shouldLoadMore by remember(state.items.size, state.hasNext, state.isAppending) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            state.hasNext &&
                !state.isAppending &&
                state.items.isNotEmpty() &&
                info.totalItemsCount > 0 &&
                lastVisible >= (info.totalItemsCount - 6).coerceAtLeast(0)
        }
    }

    var lastAutoSearched by remember { mutableStateOf(state.query.trim()) }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) onLoadMore()
    }

    LaunchedEffect(focusRequestTrigger) {
        if (focusRequestTrigger > 0) {
            delay(80)
            focusRequester.requestFocus()
            keyboardController?.show()
        }
    }

    LaunchedEffect(state.query) {
        val trimmed = state.query.trim()
        if (trimmed.length >= 2 && trimmed != lastAutoSearched) {
            delay(450)
            lastAutoSearched = trimmed
            onSearch(null)
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = { Text("ابحث عن مسلسل أو فيلم...") },
            singleLine = true,
            shape = RoundedCornerShape(24.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ZoetSurface,
                unfocusedContainerColor = ZoetSurface,
                focusedBorderColor = MaterialTheme.colorScheme.primary,
                unfocusedBorderColor = ZoetBorder
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboardController?.hide()
                onSearch(null)
            }),
            trailingIcon = {
                Row {
                    if (state.query.isNotEmpty()) {
                        IconButton(
                            onClick = { onQueryChange("") },
                            modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
                        ) {
                            Icon(Icons.Default.Clear, contentDescription = "مسح")
                        }
                    }
                    IconButton(
                        onClick = {
                            keyboardController?.hide()
                            onSearch(null)
                        },
                        modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
                    ) {
                        Icon(Icons.Default.Search, contentDescription = "بحث")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .focusRequester(focusRequester)
        )

        if (recentSearches.isNotEmpty() && state.query.isBlank() && !state.isLoading) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                items(recentSearches, key = { it }) { q ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            keyboardController?.hide()
                            onSearch(q)
                        },
                        label = { Text(q) },
                        shape = RoundedCornerShape(18.dp),
                        colors = FilterChipDefaults.filterChipColors(containerColor = ZoetSurfaceVariant),
                        modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(18.dp))
                    )
                }
            }
        }

        when {
            state.isLoading -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
            }
            state.error != null -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = state.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            state.hasSearched && state.items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(text = "لا توجد نتائج", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            else -> {
                val browsingCategory = state.query.isBlank() && selectedCategory != null
                val showBrowseHome = state.query.isBlank() && state.items.isEmpty() && !browsingCategory && suggestedItems.isNotEmpty()
                val displayItems = when {
                    browsingCategory -> combinedPool.filter {
                        it.genres.any { g -> g.equals(selectedCategory, ignoreCase = true) }
                    }
                    showBrowseHome -> suggestedItems.take(6)
                    else -> state.items
                }

                LazyVerticalGrid(
                    state = gridState,
                    columns = GridCells.Adaptive(minSize = 165.dp),
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 8.dp,
                        bottom = 24.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    ),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    if (browsingCategory) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = if (isLoadingCategory) {
                                        "الفئة: $selectedCategory (${displayItems.size}) • جاري تحميل المزيد..."
                                    } else {
                                        "الفئة: $selectedCategory (${displayItems.size})"
                                    },
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    color = Color.White
                                )
                                FilterChip(
                                    selected = false,
                                    onClick = { selectedCategory = null },
                                    label = { Text("عرض كل الفئات") },
                                    shape = RoundedCornerShape(18.dp),
                                    colors = FilterChipDefaults.filterChipColors(containerColor = ZoetSurfaceVariant),
                                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(18.dp))
                                )
                            }
                        }
                    }
                    if (showBrowseHome && categoryCounts.isNotEmpty()) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = "الفئات",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        items(categoryCounts, key = { "cat:${it.key}" }) { (genre, count) ->
                            Surface(
                                color = Color(0xFF0D0D0D),
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(52.dp)
                                    .tvFocusableItem(
                                        shape = RoundedCornerShape(12.dp),
                                        focusedScale = 1.03f,
                                        unfocusedBorderColor = Color(0xFF242424),
                                        onClick = { selectedCategory = genre }
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = genre,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.SemiBold,
                                        color = Color.White,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "$count",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    if (showBrowseHome) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = "مقترح لك",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    items(displayItems, key = { it.url }, contentType = { "poster" }) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            onLongClick = { quickActionItem = item }
                        )
                    }
                    if (state.isAppending) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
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

    quickActionItem?.let { item ->
        QuickActionSheet(
            item = item,
            isFavourite = favourites.any { it.url == item.url || it.id == item.id },
            showRemoveHistory = false,
            onToggleFavourite = { onToggleFavourite(item) },
            onRemoveHistory = {},
            onDismiss = { quickActionItem = null }
        )
    }
}
