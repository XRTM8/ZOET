package com.otium.zoet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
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
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bolt
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material.icons.outlined.Gavel
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Movie
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RocketLaunch
import androidx.compose.material.icons.outlined.SentimentSatisfied
import androidx.compose.material.icons.outlined.SportsSoccer
import androidx.compose.material.icons.outlined.TheaterComedy
import androidx.compose.material.icons.outlined.Visibility
import androidx.compose.material.icons.outlined.Whatshot
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Clear
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.CategoryItem
import com.otium.zoet.ui.SearchUiState
import com.otium.zoet.ui.components.CapsuleStyle
import com.otium.zoet.ui.components.PosterCard
import com.otium.zoet.ui.components.QuickActionSheet
import com.otium.zoet.ui.components.TvPosterGridSkeleton
import com.otium.zoet.ui.components.TvSlidingSegmentedCapsule
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetBorderStrong
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetSurfaceSelected
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.theme.ZoetTextTertiary
import com.otium.zoet.ui.util.ZoetBidi
import kotlinx.coroutines.delay
import kotlin.math.abs

private val CATEGORY_KINDS = listOf("series" to "المسلسلات", "movies" to "الأفلام")

@Composable
fun SearchScreen(
    state: SearchUiState,
    categories: List<CategoryItem> = emptyList(),
    favourites: List<CatalogueItem> = emptyList(),
    recentSearches: List<String> = emptyList(),
    focusRequestTrigger: Int = 0,
    onFocusRequestConsumed: () -> Unit = {},
    onQueryChange: (String) -> Unit,
    onSearch: (String?) -> Unit,
    onClearRecentSearches: () -> Unit = {},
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
    val categoryBackFocus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val resultsGridState = rememberLazyGridState()
    val categoryGridState = rememberLazyGridState()
    var quickActionItem by remember { mutableStateOf<CatalogueItem?>(null) }

    val activeCategory = state.selectedCategory
    val browsingCategory = state.query.isBlank() && activeCategory != null

    // Back inside a browsed category pops back to category cards instead of leaving Search
    BackHandler(enabled = browsingCategory) {
        onClearCategory()
        runCatching { focusRequester.requestFocus() }
    }

    LaunchedEffect(browsingCategory, activeCategory?.id) {
        if (browsingCategory) {
            delay(50)
            runCatching { categoryBackFocus.requestFocus() }
        }
    }

    val dedupedRecents = remember(recentSearches) {
        ZoetBidi.dedupeRecentSearches(recentSearches)
    }

    val shouldLoadMore by remember(
        state.items.size,
        state.hasNext,
        state.isAppending,
        state.error,
        state.categoryItems.size,
        state.categoryHasNext,
        state.isCategoryAppending,
        state.categoryError,
        browsingCategory
    ) {
        derivedStateOf {
            val info = if (browsingCategory) categoryGridState.layoutInfo else resultsGridState.layoutInfo
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            if (browsingCategory) {
                state.categoryHasNext &&
                    !state.isCategoryAppending &&
                    !state.isCategoryLoading &&
                    state.categoryError == null &&
                    state.categoryItems.isNotEmpty() &&
                    info.totalItemsCount > 0 &&
                    lastVisible >= (info.totalItemsCount - 10).coerceAtLeast(0)
            } else {
                state.hasNext &&
                    !state.isAppending &&
                    !state.isLoading &&
                    state.error == null &&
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
            // Focus the search bar without forcing the TV IME keyboard open immediately;
            // user can press OK/Enter to type or Down to browse categories right away.
            runCatching { focusRequester.requestFocus() }
            onFocusRequestConsumed()
        }
    }

    LaunchedEffect(state.query) {
        val trimmed = state.query.trim()
        if (trimmed.isEmpty()) {
            lastAutoSearched = ""
        } else if (trimmed.length >= 2 && trimmed != lastAutoSearched) {
            delay(450)
            lastAutoSearched = trimmed
            onSearch(null)
        }
    }

    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(modifier = Modifier.fillMaxSize()) {
        OutlinedTextField(
            value = state.query,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "ابحث عن فيلم أو مسلسل…",
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    color = ZoetTextTertiary,
                    style = MaterialTheme.typography.bodyMedium.copy(
                        textDirection = TextDirection.Rtl
                    )
                )
            },
            textStyle = MaterialTheme.typography.bodyLarge.copy(
                color = Color.White,
                textDirection = if (ZoetBidi.containsArabic(state.query)) TextDirection.Rtl else TextDirection.Ltr
            ),
            singleLine = true,
            shape = RoundedCornerShape(26.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedContainerColor = ZoetSurfaceRaised,
                unfocusedContainerColor = ZoetSurface,
                focusedBorderColor = Color.White,
                unfocusedBorderColor = ZoetBorder,
                cursorColor = Color.White
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                keyboardController?.hide()
                lastAutoSearched = state.query.trim()
                onSearch(null)
            }),
            leadingIcon = {
                Icon(
                    Icons.Default.Search,
                    contentDescription = null,
                    tint = ZoetTextSecondary,
                    modifier = Modifier.size(20.dp)
                )
            },
            trailingIcon = {
                if (state.query.isNotEmpty()) {
                    IconButton(
                        onClick = { onQueryChange("") },
                        modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
                    ) {
                        Icon(
                            Icons.Default.Clear,
                            contentDescription = "مسح",
                            tint = ZoetTextSecondary
                        )
                    }
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp, vertical = 14.dp)
                .focusRequester(focusRequester)
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        when (event.key) {
                            Key.DirectionDown -> {
                                keyboardController?.hide()
                                focusManager.moveFocus(FocusDirection.Down)
                                true
                            }
                            Key.DirectionCenter, Key.Enter, Key.NumPadEnter -> {
                                keyboardController?.show()
                                false
                            }
                            else -> false
                        }
                    } else false
                }
        )

        if (dedupedRecents.isNotEmpty() && state.query.isBlank() && !browsingCategory && !state.isLoading) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 12.dp)
            ) {
                item(key = "clear_recents") {
                    Surface(
                        color = Color(0xFF1A1010),
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.tvFocusableItem(
                            shape = RoundedCornerShape(18.dp),
                            focusedScale = 1.04f,
                            unfocusedBorderColor = Color(0xFF3A1E1E),
                            onClick = onClearRecentSearches
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp),
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                Icons.Default.DeleteOutline,
                                contentDescription = "مسح سجل البحث",
                                tint = Color(0xFFF08A84),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "مسح السجل",
                                style = MaterialTheme.typography.labelMedium.copy(textDirection = TextDirection.Rtl),
                                color = Color(0xFFF08A84),
                                maxLines = 1
                            )
                        }
                    }
                }
                items(dedupedRecents, key = { "recent:${it.lowercase()}" }) { q ->
                    Surface(
                        color = ZoetSurfaceRaised,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.tvFocusableItem(
                            shape = RoundedCornerShape(18.dp),
                            focusedScale = 1.04f,
                            unfocusedBorderColor = ZoetBorder,
                            onClick = {
                                keyboardController?.hide()
                                lastAutoSearched = q
                                onSearch(q)
                            }
                        )
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                        ) {
                            Icon(
                                Icons.Default.History,
                                contentDescription = null,
                                tint = ZoetTextTertiary,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = q,
                                style = MaterialTheme.typography.labelMedium.copy(
                                    textDirection = if (ZoetBidi.containsArabic(q)) TextDirection.Rtl else TextDirection.Ltr
                                ),
                                color = Color.White,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        when {
            browsingCategory -> {
                val catKindIdx = CATEGORY_KINDS.indexOfFirst { it.first == state.categoryKind }.coerceAtLeast(0)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            color = ZoetSurface,
                            shape = CircleShape,
                            modifier = Modifier
                                .size(38.dp)
                                .focusRequester(categoryBackFocus)
                                .tvFocusableItem(
                                    shape = CircleShape,
                                    focusedScale = 1.08f,
                                    unfocusedBorderColor = ZoetBorder,
                                    onClick = {
                                        onClearCategory()
                                        runCatching { focusRequester.requestFocus() }
                                    }
                                )
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.AutoMirrored.Filled.ArrowBack,
                                    contentDescription = "رجوع للفئات",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = activeCategory.name,
                            style = MaterialTheme.typography.titleLarge.copy(textDirection = TextDirection.Rtl),
                            color = Color.White
                        )
                    }
                    TvSlidingSegmentedCapsule(
                        options = CATEGORY_KINDS,
                        selectedIndex = catKindIdx,
                        label = { it.second },
                        onSelect = { _, pair -> onSelectCategoryKind(pair.first) },
                        style = CapsuleStyle.SOLID_LIGHT,
                        horizontalPadding = 16.dp,
                        verticalPadding = 7.dp,
                        cornerRadius = 18.dp
                    )
                }

                when {
                    state.isCategoryLoading -> {
                        TvPosterGridSkeleton(
                            count = 10,
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 12.dp,
                                bottom = 48.dp + navBottom
                            ),
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    state.categoryError != null && state.categoryItems.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Text(
                                    text = state.categoryError,
                                    style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                                    color = ZoetTextSecondary
                                )
                                Button(
                                    onClick = { onSelectCategory(activeCategory) },
                                    shape = RoundedCornerShape(22.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = Color.White,
                                        contentColor = Color.Black
                                    ),
                                    modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(22.dp), darkGapRing = true)
                                ) {
                                    Text("إعادة المحاولة", fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                    state.categoryItems.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                text = "لا توجد أعمال في هذه الفئة",
                                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                                color = ZoetTextSecondary
                            )
                        }
                    }
                    else -> {
                        LazyVerticalGrid(
                            state = categoryGridState,
                            columns = GridCells.Fixed(5),
                            contentPadding = PaddingValues(
                                start = 24.dp,
                                end = 24.dp,
                                top = 12.dp,
                                bottom = 52.dp + navBottom
                            ),
                            horizontalArrangement = Arrangement.spacedBy(16.dp),
                            verticalArrangement = Arrangement.spacedBy(22.dp),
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
                                item(
                                    key = "cat_append",
                                    span = { GridItemSpan(maxLineSpan) },
                                    contentType = "footer"
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(16.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        CircularProgressIndicator(
                                            color = Color.White,
                                            strokeWidth = 2.5.dp,
                                            modifier = Modifier.size(26.dp)
                                        )
                                    }
                                }
                            } else if (state.categoryError != null) {
                                item(
                                    key = "cat_error",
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
                                                onClick = onLoadMoreCategory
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
            state.isLoading -> {
                TvPosterGridSkeleton(
                    count = 10,
                    contentPadding = PaddingValues(
                        start = 24.dp,
                        end = 24.dp,
                        top = 12.dp,
                        bottom = 48.dp + navBottom
                    ),
                    modifier = Modifier.fillMaxSize()
                )
            }
            state.error != null && state.items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                            color = ZoetTextSecondary
                        )
                        Button(
                            onClick = { onSearch(null) },
                            shape = RoundedCornerShape(22.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color.White,
                                contentColor = Color.Black
                            ),
                            modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(22.dp), darkGapRing = true)
                        ) {
                            Text("إعادة المحاولة", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }
            state.hasSearched && state.items.isEmpty() -> {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = ZoetTextTertiary,
                            modifier = Modifier.size(40.dp)
                        )
                        Text(
                            text = "لا توجد نتائج لـ «${state.query.trim()}»",
                            style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                            color = ZoetTextSecondary
                        )
                    }
                }
            }
            state.query.isBlank() -> {
                if (categories.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text(
                                text = "تعذر تحميل الفئات حالياً",
                                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl),
                                color = ZoetTextSecondary
                            )
                            OutlinedButton(
                                onClick = onRetryCategories,
                                shape = RoundedCornerShape(22.dp),
                                modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(22.dp))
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
                            top = 6.dp,
                            bottom = 48.dp + navBottom
                        ),
                        horizontalArrangement = Arrangement.spacedBy(14.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(
                            key = "cats_header",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "header"
                        ) {
                            Text(
                                text = "تصفّح حسب الفئة",
                                style = MaterialTheme.typography.titleSmall.copy(textDirection = TextDirection.Rtl),
                                color = ZoetTextSecondary,
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        items(categories, key = { "cat:${it.id}" }, contentType = { "category" }) { cat ->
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
                    state = resultsGridState,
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
                    items(state.items, key = { it.url }, contentType = { "poster" }) { item ->
                        PosterCard(
                            item = item,
                            onClick = { onItemClick(item) },
                            onLongClick = { quickActionItem = item }
                        )
                    }
                    if (state.isAppending) {
                        item(
                            key = "search_append",
                            span = { GridItemSpan(maxLineSpan) },
                            contentType = "footer"
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(16.dp),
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
                            key = "search_append_err",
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
private fun TvMinimalPatternCategoryCard(
    category: CategoryItem,
    onClick: () -> Unit
) {
    val shape = remember { RoundedCornerShape(14.dp) }
    var isFocused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1.045f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "categoryScale"
    )
    val borderColor = if (isFocused) Color(0xFFF2F2F0) else Color.White.copy(alpha = 0.08f)

    Box(
        modifier = Modifier
            .zIndex(if (isFocused) 2f else 0f)
            .fillMaxWidth()
            .height(82.dp)
            .graphicsLayer {
                val s = scaleState.value
                scaleX = s
                scaleY = s
            }
            .clip(shape)
            .background(if (isFocused) Color(0xFF1F1F1F) else Color(0xFF101010))
            .border(BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor), shape)
            .onFocusChanged { state ->
                val f = state.isFocused
                if (isFocused != f) isFocused = f
            }
            .clickable(onClick = onClick)
    ) {
        Icon(
            imageVector = tvCategoryIconForName(category.name),
            contentDescription = null,
            tint = if (isFocused) Color(0xFFF2F2F0).copy(alpha = 0.75f) else Color(0xFFC4C4C0).copy(alpha = 0.30f),
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 18.dp)
                .size(24.dp)
        )
        Text(
            text = category.name,
            style = MaterialTheme.typography.titleMedium.copy(
                textDirection = TextDirection.Rtl
            ),
            fontWeight = if (isFocused) FontWeight.Bold else FontWeight.SemiBold,
            color = if (isFocused) Color.White else Color(0xFFF2F2F0),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(horizontal = 18.dp)
        )
    }
}

private fun tvCategoryIconForName(name: String): androidx.compose.ui.graphics.vector.ImageVector {
    val n = name.trim()
    return when {
        n.contains("اكشن") || n.contains("أكشن") -> androidx.compose.material.icons.Icons.Outlined.Bolt
        n.contains("اثارة") || n.contains("إثارة") -> androidx.compose.material.icons.Icons.Outlined.Whatshot
        n.contains("جريمة") -> androidx.compose.material.icons.Icons.Outlined.Gavel
        n.contains("دراما") -> androidx.compose.material.icons.Icons.Outlined.TheaterComedy
        n.contains("رعب") -> androidx.compose.material.icons.Icons.Outlined.NightsStay
        n.contains("رومانسي") -> androidx.compose.material.icons.Icons.Outlined.FavoriteBorder
        n.contains("خيال علمي") -> androidx.compose.material.icons.Icons.Outlined.RocketLaunch
        n.contains("خيالي") -> androidx.compose.material.icons.Icons.Outlined.AutoAwesome
        n.contains("كوميدي") -> androidx.compose.material.icons.Icons.Outlined.SentimentSatisfied
        n.contains("مغامرة") -> androidx.compose.material.icons.Icons.Outlined.Explore
        n.contains("غموض") -> androidx.compose.material.icons.Icons.Outlined.Visibility
        n.contains("وثائقي") -> androidx.compose.material.icons.Icons.AutoMirrored.Outlined.MenuBook
        n.contains("رسوم") -> androidx.compose.material.icons.Icons.Outlined.Palette
        n.contains("رياضي") -> androidx.compose.material.icons.Icons.Outlined.SportsSoccer
        else -> androidx.compose.material.icons.Icons.Outlined.Movie
    }
}
