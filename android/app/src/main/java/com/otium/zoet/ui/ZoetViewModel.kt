package com.otium.zoet.ui

import android.app.Application
import androidx.compose.runtime.Immutable
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import coil.request.ImageRequest
import coil.size.Precision
import com.otium.zoet.ui.components.POSTER_TV_DECODE_HEIGHT
import com.otium.zoet.ui.components.POSTER_TV_DECODE_WIDTH
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.CategoryItem
import com.otium.zoet.data.DetailData
import com.otium.zoet.data.HistoryEntry
import com.otium.zoet.data.IntroRange
import com.otium.zoet.data.LocalStore
import com.otium.zoet.data.NetworkMonitor
import com.otium.zoet.data.OfflineCache
import com.otium.zoet.data.StreamSource
import com.otium.zoet.data.SubtitleTrack
import com.otium.zoet.data.ZoetRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

@Immutable
data class HomeUiState(
    val kind: String = "series",
    val selectedSort: String = "desc",
    val selectedGenre: String = "all",
    val categories: List<CategoryItem> = emptyList(),
    val items: List<CatalogueItem> = emptyList(),
    val page: Int = 1,
    val hasNext: Boolean = false,
    val isLoading: Boolean = false,
    val isAppending: Boolean = false,
    val error: String? = null
)

@Immutable
data class SearchUiState(
    val query: String = "",
    val hasSearched: Boolean = false,
    val items: List<CatalogueItem> = emptyList(),
    val page: Int = 1,
    val hasNext: Boolean = false,
    val isLoading: Boolean = false,
    val isAppending: Boolean = false,
    val error: String? = null,
    val selectedCategory: CategoryItem? = null,
    val categoryKind: String = "series",
    val categoryItems: List<CatalogueItem> = emptyList(),
    val categoryPage: Int = 1,
    val categoryHasNext: Boolean = false,
    val isCategoryLoading: Boolean = false,
    val isCategoryAppending: Boolean = false,
    val categoryError: String? = null
)

@Immutable
data class DetailUiState(
    val item: CatalogueItem? = null,
    val detail: DetailData? = null,
    val similar: List<CatalogueItem> = emptyList(),
    val counterpart: CatalogueItem? = null,
    val isLoading: Boolean = false,
    val error: String? = null
)

@Immutable
data class PlayerUiState(
    val isActive: Boolean = false,
    val item: CatalogueItem? = null,
    val title: String = "",
    val episodeNumber: Int = 0,
    val episodeTitle: String = "",
    val episodeUrl: String = "",
    val streams: List<StreamSource> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val introRanges: List<IntroRange> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

class ZoetViewModel(application: Application) : AndroidViewModel(application) {
    private val repo = ZoetRepository()
    private val store = LocalStore(application)
    private val offlineCache = OfflineCache(application)
    private val networkMonitor = NetworkMonitor(application)

    val isOnline: StateFlow<Boolean> = networkMonitor.isOnline

    val favourites: StateFlow<List<CatalogueItem>> = store.favourites
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val history: StateFlow<List<HistoryEntry>> = store.history
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val episodeProgress: StateFlow<Map<String, Float>> = store.episodeProgress
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyMap())

    val preferredQuality: StateFlow<String?> = store.preferredQuality
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val preferredResizeMode: StateFlow<Int> = store.preferredResizeMode
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val subtitleSizePreset: StateFlow<Int> = store.subtitleSizePreset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 1)

    val subtitlePositionPreset: StateFlow<Int> = store.subtitlePositionPreset
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), 0)

    val recentSearches: StateFlow<List<String>> = store.recentSearches
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _homeState = MutableStateFlow(HomeUiState(isLoading = true))
    val homeState: StateFlow<HomeUiState> = _homeState.asStateFlow()

    private val _searchState = MutableStateFlow(SearchUiState())
    val searchState: StateFlow<SearchUiState> = _searchState.asStateFlow()

    private val _detailState = MutableStateFlow(DetailUiState())
    val detailState: StateFlow<DetailUiState> = _detailState.asStateFlow()

    private val _playerState = MutableStateFlow(PlayerUiState())
    val playerState: StateFlow<PlayerUiState> = _playerState.asStateFlow()

    private var homeJob: Job? = null
    private var searchJob: Job? = null
    private var searchDebounceJob: Job? = null
    private var detailJob: Job? = null
    private var playJob: Job? = null
    private var refreshExpiredJob: Job? = null
    private var prefetchJob: Job? = null
    private var categoriesJob: Job? = null

    private var homeToken = 0L
    private var searchToken = 0L
    private var detailToken = 0L
    private var playToken = 0L
    private var lastRefreshUrl = ""
    private var lastRefreshAttemptMs = 0L

    private val cachedHome = mutableMapOf<String, HomeUiState>()
    private val homeNextPage = mutableMapOf<String, Int?>()
    private val offlineSeededKinds = mutableSetOf<String>()
    private val detailMemCache = object : LinkedHashMap<String, DetailUiState>(MAX_DETAIL_MEM_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DetailUiState>?): Boolean =
            size > MAX_DETAIL_MEM_ENTRIES
    }
    private var searchNextPage: Int? = null
    private var categoryNextPage: Int? = null

    private val prefetchedEpisodes = object : LinkedHashMap<String, Long>(MAX_PREFETCH_ENTRIES, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Long>?): Boolean =
            size > MAX_PREFETCH_ENTRIES
    }

    init {
        val cachedCats = offlineCache.loadCategories()
        val cachedSeries = offlineCache.loadHome("series")
        if (cachedSeries.isNotEmpty()) {
            val seed = HomeUiState(
                kind = "series",
                categories = cachedCats,
                items = cachedSeries,
                page = 1,
                hasNext = true,
                isLoading = false
            )
            cachedHome["series"] = seed
            offlineSeededKinds.add("series")
            _homeState.value = seed
        } else if (cachedCats.isNotEmpty()) {
            _homeState.value = _homeState.value.copy(categories = cachedCats)
        }
        val cachedMovies = offlineCache.loadHome("movies")
        if (cachedMovies.isNotEmpty()) {
            cachedHome["movies"] = HomeUiState(
                kind = "movies",
                categories = cachedCats,
                items = cachedMovies,
                page = 1,
                hasNext = true,
                isLoading = false
            )
            offlineSeededKinds.add("movies")
        }

        loadHome("series", reset = true)
        ensureCategoriesLoaded(force = true)

        // Quietly refresh cached screen when connectivity returns.
        viewModelScope.launch {
            var wasOffline = !networkMonitor.isOnline.value
            networkMonitor.isOnline.collect { online ->
                if (online && wasOffline) {
                    val cur = _homeState.value
                    if (cur.items.isEmpty() || cur.error != null || cur.kind in offlineSeededKinds) {
                        loadHome(cur.kind, reset = true)
                    }
                    if (_homeState.value.categories.isEmpty()) {
                        ensureCategoriesLoaded(force = true)
                    }
                }
                wasOffline = !online
            }
        }

        // Warm movies catalogue in background once startup settles.
        viewModelScope.launch {
            delay(1200)
            if (!networkMonitor.isOnline.value) return@launch
            if (_homeState.value.kind == "movies") return@launch
            if (cachedHome.containsKey("movies") && "movies" !in offlineSeededKinds) return@launch
            repo.fetchHome("movies", 1).onSuccess { pageData ->
                if (pageData.items.isNotEmpty()) {
                    offlineSeededKinds.remove("movies")
                    viewModelScope.launch(Dispatchers.IO) {
                        offlineCache.saveHome("movies", pageData.items)
                    }
                    if (_homeState.value.kind != "movies" &&
                        (!cachedHome.containsKey("movies") || "movies" in offlineSeededKinds)
                    ) {
                        cachedHome["movies"] = HomeUiState(
                            kind = "movies",
                            categories = _homeState.value.categories,
                            items = pageData.items,
                            page = pageData.page,
                            hasNext = pageData.hasNext,
                            isLoading = false
                        )
                        homeNextPage["movies"] = pageData.nextPage
                    }
                }
            }
        }
    }

    fun refreshNetworkStatus() {
        val online = networkMonitor.refresh()
        if (online) {
            val cur = _homeState.value
            if (cur.items.isEmpty() || cur.error != null || cur.kind in offlineSeededKinds) {
                loadHome(cur.kind, reset = true)
            }
            if (cur.categories.isEmpty()) {
                ensureCategoriesLoaded(force = true)
            }
        }
    }

    fun ensureCategoriesLoaded(force: Boolean = false) {
        if (!force && _homeState.value.categories.isNotEmpty()) return
        if (categoriesJob?.isActive == true) return
        categoriesJob = viewModelScope.launch {
            repo.fetchCategories().onSuccess { cats ->
                if (cats.isNotEmpty()) {
                    viewModelScope.launch(Dispatchers.IO) {
                        offlineCache.saveCategories(cats)
                    }
                    _homeState.value = _homeState.value.copy(categories = cats)
                    cachedHome.keys.toList().forEach { k ->
                        cachedHome[k]?.let { cachedHome[k] = it.copy(categories = cats) }
                    }
                }
            }
        }
    }

    fun switchKind(kind: String) {
        val current = _homeState.value
        if (current.kind == kind && (current.items.isNotEmpty() || current.isLoading)) {
            if (kind in offlineSeededKinds) loadHome(kind, reset = true)
            return
        }
        if (!current.isLoading && !current.isAppending && current.error == null &&
            current.items.isNotEmpty() && current.selectedSort == "desc" && current.selectedGenre == "all"
        ) {
            cachedHome[current.kind] = current
        }
        homeToken++
        homeJob?.cancel()
        val cached = cachedHome[kind]
        if (cached != null && cached.items.isNotEmpty()) {
            _homeState.value = cached.copy(
                categories = current.categories.ifEmpty { cached.categories },
                selectedSort = "desc",
                selectedGenre = "all",
                isLoading = false,
                isAppending = false,
                error = null
            )
            if (kind in offlineSeededKinds) {
                loadHome(kind, reset = true)
            }
            return
        }
        loadHome(kind, reset = true)
    }

    fun selectSort(sort: String) {
        val current = _homeState.value
        if (current.selectedSort == sort && current.error == null) return
        _homeState.value = current.copy(selectedSort = sort)
        loadHome(current.kind, reset = true)
    }

    fun selectGenre(genre: String) {
        val current = _homeState.value
        if (current.selectedGenre == genre && current.error == null) return
        _homeState.value = current.copy(selectedGenre = genre)
        loadHome(current.kind, reset = true)
    }

    fun loadHome(kind: String = _homeState.value.kind, reset: Boolean = false) {
        val current = _homeState.value
        if (!reset && (current.isLoading || current.isAppending || !current.hasNext)) return
        val token = ++homeToken
        homeJob?.cancel()
        val targetPage = if (reset) {
            1
        } else {
            val savedNext = if (current.selectedSort == "desc" && current.selectedGenre == "all") {
                homeNextPage[kind]
            } else {
                null
            }
            savedNext ?: (current.page + 1)
        }
        val sort = current.selectedSort
        val genre = current.selectedGenre
        val cats = current.categories
        val isDefaultFeed = sort == "desc" && genre == "all"

        _homeState.value = if (reset) {
            HomeUiState(
                kind = kind,
                selectedSort = sort,
                selectedGenre = genre,
                categories = cats,
                isLoading = true
            )
        } else {
            current.copy(isAppending = true, error = null)
        }

        homeJob = viewModelScope.launch {
            repo.fetchHome(kind, targetPage, sort = sort, genre = genre)
                .onSuccess { pageData ->
                    if (token != homeToken) return@onSuccess
                    val latest = _homeState.value
                    if (latest.kind != kind || latest.selectedSort != sort || latest.selectedGenre != genre) {
                        return@onSuccess
                    }
                    val previousSize = if (reset) 0 else latest.items.size
                    val merged = if (reset) {
                        pageData.items
                    } else {
                        (latest.items + pageData.items).distinctBy { it.url }
                    }
                    val madeProgress = reset || merged.size > previousSize
                    val hasMore = pageData.hasNext && madeProgress
                    val nextState = HomeUiState(
                        kind = kind,
                        selectedSort = sort,
                        selectedGenre = genre,
                        categories = latest.categories,
                        items = merged,
                        page = pageData.page,
                        hasNext = hasMore,
                        isLoading = false,
                        isAppending = false,
                        error = null
                    )
                    if (isDefaultFeed) {
                        offlineSeededKinds.remove(kind)
                        cachedHome[kind] = nextState
                        homeNextPage[kind] = if (hasMore) pageData.nextPage else null
                        if (reset || targetPage == 1) {
                            val snapshot = merged
                            viewModelScope.launch(Dispatchers.IO) {
                                offlineCache.saveHome(kind, snapshot)
                            }
                        }
                    }
                    _homeState.value = nextState
                    prefetchPosters(pageData.items.map { it.poster })
                }
                .onFailure { err ->
                    if (token != homeToken) return@onFailure
                    val latest = _homeState.value
                    val fallback = if (reset && isDefaultFeed) offlineCache.loadHome(kind) else emptyList()
                    _homeState.value = if (fallback.isNotEmpty() && latest.items.isEmpty()) {
                        offlineSeededKinds.add(kind)
                        HomeUiState(
                            kind = kind,
                            selectedSort = sort,
                            selectedGenre = genre,
                            categories = latest.categories,
                            items = fallback,
                            page = 1,
                            hasNext = false,
                            isLoading = false
                        )
                    } else {
                        latest.copy(
                            isLoading = false,
                            isAppending = false,
                            error = err.message ?: "تعذر الاتصال بالمصدر"
                        )
                    }
                }
        }
    }

    fun selectSearchCategory(category: CategoryItem) {
        searchDebounceJob?.cancel()
        searchToken++
        searchJob?.cancel()
        categoryNextPage = null
        val kind = _searchState.value.categoryKind
        _searchState.value = _searchState.value.copy(
            query = "",
            hasSearched = false,
            items = emptyList(),
            page = 1,
            hasNext = false,
            isLoading = false,
            isAppending = false,
            error = null,
            selectedCategory = category,
            categoryItems = emptyList(),
            categoryPage = 1,
            categoryHasNext = false,
            isCategoryLoading = true,
            isCategoryAppending = false,
            categoryError = null
        )
        loadCategoryPage(category, kind, page = 1, reset = true)
    }

    fun setSearchCategoryKind(kind: String) {
        val cat = _searchState.value.selectedCategory ?: return
        if (_searchState.value.categoryKind == kind && _searchState.value.categoryError == null) return
        categoryNextPage = null
        _searchState.value = _searchState.value.copy(
            categoryKind = kind,
            categoryItems = emptyList(),
            categoryPage = 1,
            categoryHasNext = false,
            isCategoryLoading = true,
            isCategoryAppending = false,
            categoryError = null
        )
        loadCategoryPage(cat, kind, page = 1, reset = true)
    }

    fun clearSearchCategory() {
        searchToken++
        searchJob?.cancel()
        categoryNextPage = null
        _searchState.value = _searchState.value.copy(
            selectedCategory = null,
            categoryItems = emptyList(),
            categoryPage = 1,
            categoryHasNext = false,
            isCategoryLoading = false,
            isCategoryAppending = false,
            categoryError = null
        )
    }

    fun loadMoreSearchCategory() {
        val cur = _searchState.value
        val cat = cur.selectedCategory ?: return
        if (cur.isCategoryLoading || cur.isCategoryAppending || !cur.categoryHasNext) return
        val nextPage = categoryNextPage ?: (cur.categoryPage + 1)
        _searchState.value = cur.copy(isCategoryAppending = true, categoryError = null)
        loadCategoryPage(cat, cur.categoryKind, page = nextPage, reset = false)
    }

    private fun loadCategoryPage(category: CategoryItem, kind: String, page: Int, reset: Boolean) {
        val token = ++searchToken
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            repo.fetchHome(kind = kind, page = page, sort = "desc", genre = category.id)
                .onSuccess { pageData ->
                    if (token != searchToken) return@onSuccess
                    val latest = _searchState.value
                    if (latest.selectedCategory?.id != category.id || latest.categoryKind != kind) return@onSuccess
                    val previousSize = if (reset) 0 else latest.categoryItems.size
                    val merged = if (reset) {
                        pageData.items
                    } else {
                        (latest.categoryItems + pageData.items).distinctBy { it.url }
                    }
                    val madeProgress = reset || merged.size > previousSize
                    val hasMore = pageData.hasNext && madeProgress
                    categoryNextPage = if (hasMore) pageData.nextPage else null
                    _searchState.value = latest.copy(
                        categoryItems = merged,
                        categoryPage = pageData.page,
                        categoryHasNext = hasMore,
                        isCategoryLoading = false,
                        isCategoryAppending = false,
                        categoryError = null
                    )
                }
                .onFailure { err ->
                    if (token != searchToken) return@onFailure
                    val latest = _searchState.value
                    if (latest.selectedCategory?.id != category.id || latest.categoryKind != kind) return@onFailure
                    _searchState.value = latest.copy(
                        isCategoryLoading = false,
                        isCategoryAppending = false,
                        categoryError = err.message ?: "تعذر تحميل الفئة"
                    )
                }
        }
    }

    fun updateSearchQuery(query: String) {
        val isCleared = query.isBlank()
        if (isCleared) {
            searchDebounceJob?.cancel()
            if (_searchState.value.selectedCategory == null) {
                searchToken++
                searchJob?.cancel()
                searchNextPage = null
            }
        }
        val cur = _searchState.value
        _searchState.value = cur.copy(
            query = query,
            selectedCategory = if (!isCleared) null else cur.selectedCategory,
            hasSearched = if (isCleared) false else cur.hasSearched,
            items = if (isCleared) emptyList() else cur.items,
            page = if (isCleared) 1 else cur.page,
            hasNext = if (isCleared) false else cur.hasNext,
            isLoading = if (isCleared) false else cur.isLoading,
            isAppending = if (isCleared) false else cur.isAppending,
            error = if (isCleared) null else cur.error
        )
    }

    fun scheduleSearch(query: String, delayMs: Long = 350L) {
        updateSearchQuery(query)
        searchDebounceJob?.cancel()
        val trimmed = query.trim()
        if (trimmed.length < 2) return
        searchDebounceJob = viewModelScope.launch {
            delay(delayMs.coerceAtLeast(150L))
            if (_searchState.value.query.trim() == trimmed) {
                performSearch(trimmed)
            }
        }
    }

    fun performSearch(overrideQuery: String? = null) {
        searchDebounceJob?.cancel()
        val q = (overrideQuery ?: _searchState.value.query).trim()
        if (q.isEmpty()) return
        val token = ++searchToken
        searchJob?.cancel()
        searchNextPage = null
        _searchState.value = SearchUiState(query = q, isLoading = true, hasSearched = true)
        searchJob = viewModelScope.launch {
            store.addSearchQuery(q)
            repo.search(q, page = 1)
                .onSuccess { page ->
                    if (token != searchToken) return@onSuccess
                    val latest = _searchState.value
                    if (latest.query.trim() != q) return@onSuccess
                    searchNextPage = if (page.hasNext) page.nextPage else null
                    _searchState.value = latest.copy(
                        items = page.items,
                        page = page.page,
                        hasNext = page.hasNext,
                        isLoading = false,
                        isAppending = false,
                        error = null
                    )
                }
                .onFailure { err ->
                    if (token != searchToken) return@onFailure
                    val latest = _searchState.value
                    if (latest.query.trim() != q) return@onFailure
                    _searchState.value = latest.copy(
                        isLoading = false,
                        isAppending = false,
                        error = err.message ?: "فشل البحث"
                    )
                }
        }
    }

    fun clearRecentSearches() {
        viewModelScope.launch { store.clearRecentSearches() }
    }

    fun loadMoreSearch() {
        val current = _searchState.value
        if (current.isLoading || current.isAppending || !current.hasNext || current.query.isBlank()) return
        val activeQuery = current.query.trim()
        val nextPage = searchNextPage ?: (current.page + 1)
        val token = ++searchToken
        _searchState.value = current.copy(isAppending = true, error = null)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            repo.search(activeQuery, page = nextPage)
                .onSuccess { pageData ->
                    if (token != searchToken) return@onSuccess
                    val latest = _searchState.value
                    if (latest.query.trim() != activeQuery) return@onSuccess
                    val merged = (latest.items + pageData.items).distinctBy { it.url }
                    val hasMore = pageData.hasNext && merged.size > latest.items.size
                    searchNextPage = if (hasMore) pageData.nextPage else null
                    _searchState.value = latest.copy(
                        items = merged,
                        page = pageData.page,
                        hasNext = hasMore,
                        isAppending = false,
                        error = null
                    )
                }
                .onFailure { err ->
                    if (token != searchToken) return@onFailure
                    val latest = _searchState.value
                    if (latest.query.trim() != activeQuery) return@onFailure
                    _searchState.value = latest.copy(
                        isAppending = false,
                        error = err.message ?: "تعذر تحميل المزيد"
                    )
                }
        }
    }

    fun loadDetail(item: CatalogueItem, preferCache: Boolean = false) {
        val token = ++detailToken
        detailJob?.cancel()
        if (preferCache) {
            val cachedState = synchronized(detailMemCache) { detailMemCache[item.url] }
            if (cachedState?.detail != null) {
                _detailState.value = cachedState.copy(item = item, isLoading = false, error = null)
                return
            }
        }
        _detailState.value = DetailUiState(item = item, isLoading = true)
        detailJob = viewModelScope.launch {
            repo.fetchDetail(item.url, item.kind)
                .onSuccess { detail ->
                    if (token != detailToken) return@onSuccess
                    viewModelScope.launch(Dispatchers.IO) {
                        offlineCache.saveDetail(item.url, detail)
                    }
                    val loaded = DetailUiState(
                        item = item,
                        detail = detail,
                        isLoading = false,
                        error = null
                    )
                    synchronized(detailMemCache) { detailMemCache[item.url] = loaded }
                    _detailState.value = loaded
                    repo.fetchSimilar(item.url, item.kind)
                        .onSuccess { similarItems ->
                            if (token != detailToken) return@onSuccess
                            val current = _detailState.value
                            if (current.item?.url == item.url) {
                                val updated = current.copy(
                                    similar = similarItems
                                        .filterNot { it.url == item.url }
                                        .distinctBy { it.url }
                                )
                                synchronized(detailMemCache) { detailMemCache[item.url] = updated }
                                _detailState.value = updated
                            }
                        }
                    if (item.kind != "movies" && item.kind != "movie") {
                        val cp = runCatching { repo.findEditionCounterpart(item) }.getOrNull()
                        if (token == detailToken && cp != null && _detailState.value.item?.url == item.url) {
                            val updated = _detailState.value.copy(counterpart = cp)
                            synchronized(detailMemCache) { detailMemCache[item.url] = updated }
                            _detailState.value = updated
                        }
                    }
                }
                .onFailure { err ->
                    if (token != detailToken) return@onFailure
                    val cached = offlineCache.loadDetail(item.url)
                    _detailState.value = if (cached != null) {
                        DetailUiState(
                            item = item,
                            detail = cached,
                            isLoading = false,
                            error = null
                        )
                    } else {
                        DetailUiState(
                            item = item,
                            isLoading = false,
                            error = err.message ?: "تعذر تحميل التفاصيل"
                        )
                    }
                }
        }
    }

    fun startPlayback(
        item: CatalogueItem,
        targetUrl: String,
        title: String,
        epNum: Int = 0,
        epTitle: String = "",
        preloadedStreams: List<StreamSource> = emptyList(),
        preloadedSubtitles: List<SubtitleTrack> = emptyList()
    ) {
        val token = ++playToken
        playJob?.cancel()
        refreshExpiredJob?.cancel()
        lastRefreshUrl = ""
        lastRefreshAttemptMs = 0L
        if (targetUrl.isBlank()) {
            _playerState.value = PlayerUiState(
                isActive = true,
                item = item,
                title = title,
                error = "رابط الحلقة غير صالح"
            )
            return
        }
        if (preloadedStreams.isNotEmpty()) {
            _playerState.value = PlayerUiState(
                isActive = true,
                item = item,
                title = title,
                episodeNumber = epNum,
                episodeTitle = epTitle,
                episodeUrl = targetUrl,
                streams = preloadedStreams,
                subtitles = preloadedSubtitles,
                isLoading = false
            )
            return
        }
        _playerState.value = PlayerUiState(
            isActive = true,
            item = item,
            title = title,
            episodeNumber = epNum,
            episodeTitle = epTitle,
            episodeUrl = targetUrl,
            isLoading = true
        )
        playJob = viewModelScope.launch {
            repo.fetchEpisodeMedia(targetUrl)
                .onSuccess { media ->
                    if (token != playToken) return@onSuccess
                    val latest = _playerState.value
                    if (!latest.isActive || latest.episodeUrl != targetUrl) return@onSuccess
                    _playerState.value = latest.copy(
                        streams = media.streams,
                        subtitles = media.subtitles,
                        introRanges = media.introRanges,
                        isLoading = false,
                        error = if (media.streams.isEmpty()) "لا توجد مصادر متاحة" else null
                    )
                }
                .onFailure { err ->
                    if (token != playToken) return@onFailure
                    val latest = _playerState.value
                    if (!latest.isActive || latest.episodeUrl != targetUrl) return@onFailure
                    _playerState.value = latest.copy(
                        isLoading = false,
                        error = err.message ?: "تعذر تشغيل الفيديو"
                    )
                }
        }
    }

    fun refreshExpiredMedia() {
        val targetUrl = _playerState.value.episodeUrl
        if (targetUrl.isBlank() || !_playerState.value.isActive) return
        val now = System.currentTimeMillis()
        if (targetUrl == lastRefreshUrl && now - lastRefreshAttemptMs < REFRESH_COOLDOWN_MS) return
        lastRefreshUrl = targetUrl
        lastRefreshAttemptMs = now

        val token = ++playToken
        playJob?.cancel()
        refreshExpiredJob?.cancel()
        refreshExpiredJob = viewModelScope.launch {
            repo.fetchEpisodeMedia(targetUrl, fresh = true)
                .onSuccess { media ->
                    if (token != playToken) return@onSuccess
                    val latest = _playerState.value
                    if (!latest.isActive || latest.episodeUrl != targetUrl) return@onSuccess
                    if (media.streams.isNotEmpty()) {
                        _playerState.value = latest.copy(
                            streams = media.streams,
                            subtitles = media.subtitles,
                            introRanges = media.introRanges,
                            isLoading = false,
                            error = null
                        )
                    } else {
                        lastRefreshAttemptMs = 0L
                        _playerState.value = latest.copy(
                            isLoading = false,
                            error = "انتهت صلاحية رابط البث، أعد المحاولة"
                        )
                    }
                }
                .onFailure { err ->
                    if (token != playToken) return@onFailure
                    val latest = _playerState.value
                    if (!latest.isActive || latest.episodeUrl != targetUrl) return@onFailure
                    lastRefreshAttemptMs = 0L
                    _playerState.value = latest.copy(
                        isLoading = false,
                        error = err.message ?: "تعذر تجديد رابط البث"
                    )
                }
        }
    }

    fun closePlayer() {
        playToken++
        playJob?.cancel()
        refreshExpiredJob?.cancel()
        lastRefreshUrl = ""
        lastRefreshAttemptMs = 0L
        _playerState.value = PlayerUiState()
    }

    fun toggleFavourite(item: CatalogueItem) {
        viewModelScope.launch { store.toggleFavourite(item) }
    }

    fun saveHistory(entry: HistoryEntry) {
        if (entry.url.isBlank()) return
        val safeDuration = entry.durationMs.coerceAtLeast(0L)
        val safePos = if (safeDuration > 0L) {
            entry.positionMs.coerceIn(0L, safeDuration)
        } else {
            entry.positionMs.coerceAtLeast(0L)
        }
        val clean = entry.copy(
            episodeNumber = entry.episodeNumber.coerceAtLeast(0),
            positionMs = safePos,
            durationMs = safeDuration
        )
        viewModelScope.launch { store.saveHistory(clean) }
    }

    fun removeHistory(url: String) {
        viewModelScope.launch { store.removeHistory(url) }
    }

    fun clearAllHistory() {
        viewModelScope.launch { store.clearAllHistory() }
    }

    fun savePreferredQuality(quality: String) {
        viewModelScope.launch { store.savePreferredQuality(quality) }
    }

    fun clearPreferredQuality() {
        viewModelScope.launch { store.clearPreferredQuality() }
    }

    fun savePreferredResizeMode(mode: Int) {
        viewModelScope.launch { store.savePreferredResizeMode(mode) }
    }

    fun saveSubtitleSizePreset(preset: Int) {
        viewModelScope.launch { store.saveSubtitleSizePreset(preset) }
    }

    fun saveSubtitlePositionPreset(preset: Int) {
        viewModelScope.launch { store.saveSubtitlePositionPreset(preset) }
    }

    suspend fun exportBackupJson(): String = store.exportBackupJson()

    suspend fun importBackupJson(raw: String): Boolean = store.importBackupJson(raw)

    fun prefetchNextEpisode(episodeUrl: String) {
        val trimmed = episodeUrl.trim()
        if (trimmed.isEmpty() || !networkMonitor.isOnline.value) return
        val now = System.currentTimeMillis()
        synchronized(prefetchedEpisodes) {
            val lastTs = prefetchedEpisodes[trimmed]
            if (lastTs != null && now - lastTs < PREFETCH_TTL_MS) return
            prefetchedEpisodes[trimmed] = now
        }
        prefetchJob?.cancel()
        prefetchJob = viewModelScope.launch {
            val result = repo.fetchEpisodeMedia(trimmed)
            if (result.isFailure) {
                synchronized(prefetchedEpisodes) { prefetchedEpisodes.remove(trimmed) }
            }
        }
    }

    private fun prefetchPosters(urls: List<String>) {
        runCatching {
            val app = getApplication<Application>()
            val isTv = app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
            // Must match PosterCard exact decode size & cache key; otherwise Coil decodes every poster twice.
            val count = if (isTv) 6 else 16
            val width = POSTER_TV_DECODE_WIDTH
            val height = POSTER_TV_DECODE_HEIGHT
            val loader = app.imageLoader
            urls.asSequence()
                .filter { it.startsWith("http://", ignoreCase = true) || it.startsWith("https://", ignoreCase = true) }
                .distinct()
                .take(count)
                .forEach { url ->
                    loader.enqueue(
                        ImageRequest.Builder(app)
                            .data(url)
                            .memoryCacheKey("poster:$url:${width}x$height")
                            .diskCacheKey(url)
                            .size(width, height)
                            .precision(Precision.INEXACT)
                            .crossfade(false)
                            .build()
                    )
                }
        }
    }

    override fun onCleared() {
        homeToken++
        searchToken++
        detailToken++
        playToken++
        networkMonitor.release()
        super.onCleared()
    }

    private companion object {
        const val REFRESH_COOLDOWN_MS = 3_000L
        const val MAX_PREFETCH_ENTRIES = 12
        const val MAX_DETAIL_MEM_ENTRIES = 8
        const val PREFETCH_TTL_MS = 5 * 60 * 1000L
    }
}
