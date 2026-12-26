package com.otium.zoet.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.CategoryItem
import com.otium.zoet.ui.SearchUiState
import com.otium.zoet.ui.components.PosterCard
import com.otium.zoet.ui.components.QuickActionSheet
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import kotlinx.coroutines.delay
import kotlin.math.abs

@Composable
fun SearchScreen(
    state: SearchUiState,
    categories: List<CategoryItem> = emptyList(),
    favourites: List<CatalogueItem> = emptyList(),
    recentSearches: List<String> = emptyList(),
    focusRequestTrigger: Int = 0,
    onQueryChange: (String) -> Unit,
    onSearch: (String?) -> Unit,
    onLoadMore: () -> Unit = {},
    onSelectCategory: (CategoryItem) -> Unit = {},
    onClearCategory: () -> Unit = {},
    onSelectCategoryKind: (String) -> Unit = {},
    onLoadMoreCategory: () -> Unit = {},
    onRetryCategories: () -> Unit = {},
    onToggleFavourite: (CatalogueItem) -> Unit = {},
    onItemClick: (CatalogueItem) -> Unit
) {
    val focusRequester = remember { FocusRequester() }
    val keyboardController = LocalSoftwareKeyboardController.current
    val gridState = rememberLazyGridState()
    var quickActionItem by remember { mutableStateOf<CatalogueItem?>(null) }

    val activeCategory = state.selectedCategory
    val browsingCategory = state.query.isBlank() && activeCategory != null

    val dedupedRecents = remember(recentSearches) {
        com.otium.zoet.ui.util.ZoetBidi.dedupeRecentSearches(recentSearches)
    }

    val shouldLoadMore by remember(
        state.items.size,
        state.hasNext,
        state.isAppending,
        state.categoryItems.size,
        state.categoryHasNext,
        state.isCategoryAppending,
        browsingCategory
    ) {
        derivedStateOf {
            val info = gridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (browsingCategory) {
                state.categoryHasNext &&
                    !state.isCategoryAppending &&
                    state.categoryItems.isNotEmpty() &&
                    info.totalItemsCount > 0 &&
                    lastVisible >= (info.totalItemsCount - 10).coerceAtLeast(0)
            } else {
                state.hasNext &&
                    !state.isAppending &&
                    state.items.isNotEmpty() &&
                    info.totalItemsCount > 0 &&
                    lastVisible >= (info.totalItemsCount - 10).coerceAtLeast(0)
            }
        }
    }

    var lastAutoSearched by remember { mutableStateOf(state.query.trim()) }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore) {
            if (browsingCategory) onLoadMoreCategory() else onLoadMore()
        }
    }

    LaunchedEffect(focusRequestTrigger) {
        if (focusRequestTrigger > 0) {
            delay(80)
            runCatching { focusRequester.requestFocus() }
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
            placeholder = {
                Text(
                    text = "ابحث عن فيلم أو مسلسل…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDirection = androidx.compose.ui.text.style.TextDirection.Rtl
                    )
                )
            },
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
            leadingIcon = {
                Icon(Icons.Default.Search, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
            },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
                    ) {
                        Icon(Icons.Default.Clear, contentDescription = "مسح")
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .focusRequester(focusRequester)
        )

        if (dedupedRecents.isNotEmpty() && state.query.isBlank() && !browsingCategory && !state.isLoading) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp)
            ) {
                items(dedupedRecents, key = { it.lowercase() }) { q ->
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
            browsingCategory && activeCategory != null -> {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = onClearCategory,
                            modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "رجوع للفئات",
                                tint = Color.White
                            )
                        }
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = activeCategory.name,
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = Color.White
                        )
                    }
                    Surface(
                        color = ZoetSurface,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, ZoetBorder)
                    ) {
                        Row(modifier = Modifier.padding(3.dp)) {
                            TvCategoryKindTab("المسلسلات", state.categoryKind == "series") {
                                onSelectCategoryKind("series")
                            }
                            TvCategoryKindTab("الأفلام", state.categoryKind == "movies") {
                                onSelectCategoryKind("movies")
                            }
                        }
                    }
                }

                when {
                    state.isCategoryLoading -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    state.categoryError != null && state.categoryItems.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(text = state.categoryError, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    state.categoryItems.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(text = "لا توجد أعمال في هذه الفئة", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            state = gridState,
                            columns = GridCells.Adaptive(minSize = 165.dp),
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 10.dp,
                                bottom = 48.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                            ),
                            horizontalArrangement = Arrangement.spacedBy(14.dp),
                            verticalArrangement = Arrangement.spacedBy(20.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            items(state.categoryItems, key = { it.url }, contentType = { "poster" }) { item ->
                                PosterCard(
                                    item = item,
                                    onClick = { onItemClick(item) },
                                    onLongClick = { quickActionItem = item }
                                )
                            }
                            if (state.isCategoryAppending) {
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
            state.query.isBlank() -> {
                if (categories.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text(
                                text = "جاري تحميل الفئات...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Button(
                                onClick = onRetryCategories,
                                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(20.dp))
                            ) {
                                Text("إعادة المحاولة")
                            }
                        }
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(4),
                        contentPadding = PaddingValues(
                            start = 24.dp,
                            end = 24.dp,
                            top = 8.dp,
                            bottom = 48.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Text(
                                text = "تصفّح حسب الفئة",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        items(categories, key = { "cat:${it.id}" }) { cat ->
                            TvMinimalPatternCategoryCard(
                                category = cat,
                                onClick = {
                                    keyboardController?.hide()
                                    onSelectCategory(cat)
                                }
                            )
                        }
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
                        top = 10.dp,
                        bottom = 48.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    ),
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(state.items, key = { it.url }, contentType = { "poster" }) { item ->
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

@Composable
private fun TvCategoryKindTab(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) Color.White else Color.Transparent,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.tvFocusableItem(
            shape = RoundedCornerShape(16.dp),
            focusedScale = 1.04f,
            onClick = onClick
        )
    ) {
        Text(
            text = label,
            color = if (selected) Color.Black else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
        )
    }
}

@Composable
private fun TvMinimalPatternCategoryCard(
    category: CategoryItem,
    onClick: () -> Unit
) {
    val seed = remember(category.id, category.name) {
        (category.id.toIntOrNull() ?: category.name.hashCode()).let { abs(it) }
    }
    val accentTint = remember(seed) {
        val palette = listOf(
            Color(0xFF231417),
            Color(0xFF131A24),
            Color(0xFF111F21),
            Color(0xFF1B1524),
            Color(0xFF221B12),
            Color(0xFF151E16),
            Color(0xFF161626)
        )
        palette[seed % palette.size]
    }
    val patternType = seed % 4
    val shape = RoundedCornerShape(16.dp)

    Surface(
        shape = shape,
        color = Color(0xFF121215),
        modifier = Modifier
            .fillMaxWidth()
            .height(92.dp)
            .tvFocusableItem(
                shape = shape,
                focusedScale = 1.04f,
                unfocusedBorderColor = Color.White.copy(alpha = 0.08f),
                onClick = onClick
            )
            .clip(shape)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF111114), accentTint)
                    )
                )
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = Color.White.copy(alpha = 0.055f)
                val dot = Color.White.copy(alpha = 0.07f)
                when (patternType) {
                    0 -> {
                        val step = 18.dp.toPx()
                        var x = -size.height
                        while (x < size.width + size.height) {
                            drawLine(
                                color = stroke,
                                start = Offset(x, size.height),
                                end = Offset(x + size.height, 0f),
                                strokeWidth = 1.dp.toPx()
                            )
                            x += step
                        }
                    }
                    1 -> {
                        val center = Offset(size.width * 0.85f, size.height * 0.2f)
                        listOf(28f, 52f, 76f, 100f).forEach { r ->
                            drawCircle(
                                color = stroke,
                                radius = r.dp.toPx(),
                                center = center,
                                style = Stroke(width = 1.dp.toPx())
                            )
                        }
                    }
                    2 -> {
                        val step = 16.dp.toPx()
                        val radius = 1.15.dp.toPx()
                        var y = step / 2f
                        while (y < size.height) {
                            var x = step / 2f
                            while (x < size.width) {
                                drawCircle(color = dot, radius = radius, center = Offset(x, y))
                                x += step
                            }
                            y += step
                        }
                    }
                    else -> {
                        val w = size.width * 0.34f
                        val h = size.height * 0.68f
                        drawRect(
                            color = stroke,
                            topLeft = Offset(size.width - w - 10.dp.toPx(), -14.dp.toPx()),
                            size = Size(w, h),
                            style = Stroke(width = 1.dp.toPx())
                        )
                        drawRect(
                            color = stroke,
                            topLeft = Offset(size.width - w * 0.72f - 28.dp.toPx(), 10.dp.toPx()),
                            size = Size(w * 0.72f, h * 0.75f),
                            style = Stroke(width = 1.dp.toPx())
                        )
                    }
                }
            }

            Text(
                text = category.name,
                style = MaterialTheme.typography.titleMedium.copy(
                    textDirection = androidx.compose.ui.text.style.TextDirection.Rtl
                ),
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFFF4F4F5),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(horizontal = 16.dp, vertical = 14.dp)
            )
        }
    }
}
