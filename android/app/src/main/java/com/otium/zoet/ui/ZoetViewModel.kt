package com.otium.zoet.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import coil.imageLoader
import coil.request.ImageRequest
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
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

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

data class DetailUiState(
    val item: CatalogueItem? = null,
    val detail: DetailData? = null,
    val similar: List<CatalogueItem> = emptyList(),
    val isLoading: Boolean = false,
    val error: String? = null
)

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
    private var detailJob: Job? = null
    private var playJob: Job? = null
    private var categoriesJob: Job? = null
    private val cachedHome = mutableMapOf<String, HomeUiState>()
    private val offlineSeededKinds = mutableSetOf<String>()

    init {
        val cachedCats = offlineCache.loadCategories()
        val cachedSeries = offlineCache.loadHome("series")
        if (cachedSeries.isNotEmpty()) {
            val seed = HomeUiState(kind = "series", categories = cachedCats, items = cachedSeries, page = 1, hasNext = true, isLoading = false)
            cachedHome["series"] = seed
            offlineSeededKinds.add("series")
            _homeState.value = seed
        } else if (cachedCats.isNotEmpty()) {
            _homeState.value = _homeState.value.copy(categories = cachedCats)
        }
        val cachedMovies = offlineCache.loadHome("movies")
        if (cachedMovies.isNotEmpty()) {
            cachedHome["movies"] = HomeUiState(kind = "movies", categories = cachedCats, items = cachedMovies, page = 1, hasNext = true, isLoading = false)
            offlineSeededKinds.add("movies")
        }
        loadHome("series", reset = true)
        ensureCategoriesLoaded(force = true)
        viewModelScope.launch {
            delay(1200)
            if (_homeState.value.kind == "movies") return@launch
            if (cachedHome.containsKey("movies") && "movies" !in offlineSeededKinds) return@launch
            repo.fetchHome("movies", 1).onSuccess { pageData ->
                if (pageData.items.isNotEmpty()) {
                    offlineSeededKinds.remove("movies")
                    offlineCache.saveHome("movies", pageData.items)
                    if (_homeState.value.kind != "movies") {
                        cachedHome["movies"] = HomeUiState(
                            kind = "movies",
                            categories = _homeState.value.categories,
                            items = pageData.items,
                            page = pageData.page,
                            hasNext = pageData.hasNext,
                            isLoading = false
                        )
                    }
                }
            }
        }
    }

    fun ensureCategoriesLoaded(force: Boolean = false) {
        if (!force && _homeState.value.categories.isNotEmpty()) return
        if (categoriesJob?.isActive == true) return
        categoriesJob = viewModelScope.launch {
            repo.fetchCategories().onSuccess { cats ->
                if (cats.isNotEmpty()) {
                    offlineCache.saveCategories(cats)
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
        if (!current.isLoading && !current.isAppending && current.error == null && current.items.isNotEmpty() && current.selectedSort == "desc" && current.selectedGenre == "all") {
            cachedHome[current.kind] = current
        }
        homeJob?.cancel()
        val cached = cachedHome[kind]
        if (cached != null && cached.items.isNotEmpty()) {
            _homeState.value = cached.copy(
                categories = current.categories.ifEmpty { cached.categories },
                selectedSort = "desc",
                selectedGenre = "all"
            )
            // Always refresh live data if this cache came from disk seed
            if (kind in offlineSeededKinds) {
                loadHome(kind, reset = true)
            }
            return
        }
        loadHome(kind, reset = true)
    }

    fun selectSort(sort: String) {
        if (_homeState.value.selectedSort == sort) return
        _homeState.value = _homeState.value.copy(selectedSort = sort)
        loadHome(_homeState.value.kind, reset = true)
    }

    fun selectGenre(genre: String) {
        if (_homeState.value.selectedGenre == genre) return
        _homeState.value = _homeState.value.copy(selectedGenre = genre)
        loadHome(_homeState.value.kind, reset = true)
    }

    fun loadHome(kind: String = _homeState.value.kind, reset: Boolean = false) {
        val current = _homeState.value
        if (!reset && (current.isLoading || current.isAppending || !current.hasNext)) return
        homeJob?.cancel()
        val targetPage = if (reset) 1 else (current.page + 1)
        val sort = current.selectedSort
        val genre = current.selectedGenre
        val cats = current.categories

        _homeState.value = if (reset) {
            HomeUiState(kind = kind, selectedSort = sort, selectedGenre = genre, categories = cats, isLoading = true)
        } else {
            current.copy(isAppending = true, error = null)
        }

        homeJob = viewModelScope.launch {
            repo.fetchHome(kind, targetPage, sort = sort, genre = genre)
                .onSuccess { pageData ->
                    val latest = _homeState.value
                    val merged = if (reset || latest.kind != kind) {
                        pageData.items
                    } else {
                        (latest.items + pageData.items).distinctBy { it.url }
                    }
                    val nextState = HomeUiState(
                        kind = kind,
                        selectedSort = sort,
                        selectedGenre = genre,
                        categories = latest.categories,
                        items = merged,
                        page = pageData.page,
                        hasNext = pageData.hasNext,
                        isLoading = false,
                        isAppending = false,
                        error = null
                    )
                    if (sort == "desc" && genre == "all") {
                        offlineSeededKinds.remove(kind)
                        cachedHome[kind] = nextState
                    }
                    _homeState.value = nextState
                    if (sort == "desc" && genre == "all" && (reset || targetPage == 1)) {
                        offlineCache.saveHome(kind, merged)
                    }
                    prefetchPosters(pageData.items.map { it.poster })
                }
                .onFailure { err ->
                    val fallback = if (reset && sort == "desc" && genre == "all") offlineCache.loadHome(kind) else emptyList()
                    _homeState.value = if (fallback.isNotEmpty() && _homeState.value.items.isEmpty()) {
                        HomeUiState(kind = kind, selectedSort = sort, selectedGenre = genre, categories = _homeState.value.categories, items = fallback, page = 1, hasNext = false, isLoading = false)
                    } else {
                        _homeState.value.copy(
                            isLoading = false,
                            isAppending = false,
                            error = err.message ?: "تعذر الاتصال بالمصدر"
                        )
                    }
                }
        }
    }

    fun selectSearchCategory(category: CategoryItem) {
        val kind = _searchState.value.categoryKind
        _searchState.value = _searchState.value.copy(
            query = "",
            hasSearched = false,
            items = emptyList(),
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
        if (_searchState.value.categoryKind == kind) return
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
        searchJob?.cancel()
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
        val nextPage = cur.categoryPage + 1
        _searchState.value = cur.copy(isCategoryAppending = true, categoryError = null)
        loadCategoryPage(cat, cur.categoryKind, page = nextPage, reset = false)
    }

    private fun loadCategoryPage(category: CategoryItem, kind: String, page: Int, reset: Boolean) {
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            repo.fetchHome(kind = kind, page = page, sort = "desc", genre = category.id)
                .onSuccess { pageData ->
                    val latest = _searchState.value
                    if (latest.selectedCategory?.id != category.id || latest.categoryKind != kind) return@onSuccess
                    val merged = if (reset) pageData.items else (latest.categoryItems + pageData.items).distinctBy { it.url }
                    _searchState.value = latest.copy(
                        categoryItems = merged,
                        categoryPage = pageData.page,
                        categoryHasNext = pageData.hasNext,
                        isCategoryLoading = false,
                        isCategoryAppending = false,
                        categoryError = null
                    )
                }
                .onFailure { err ->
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
        _searchState.value = _searchState.value.copy(
            query = query,
            selectedCategory = if (query.isNotBlank()) null else _searchState.value.selectedCategory
        )
    }

    fun performSearch(overrideQuery: String? = null) {
        val q = (overrideQuery ?: _searchState.value.query).trim()
        if (q.isEmpty()) return
        _searchState.value = SearchUiState(query = q, isLoading = true, hasSearched = true)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            store.addSearchQuery(q)
            repo.search(q, page = 1)
                .onSuccess { page ->
                    _searchState.value = _searchState.value.copy(
                        items = page.items,
                        page = page.page,
                        hasNext = page.hasNext,
                        isLoading = false,
                        error = null
                    )
                }
                .onFailure { err ->
                    _searchState.value = _searchState.value.copy(
                        isLoading = false,
                        error = err.message ?: "فشل البحث"
                    )
                }
        }
    }

    fun loadMoreSearch() {
        val current = _searchState.value
        if (current.isLoading || current.isAppending || !current.hasNext || current.query.isBlank()) return
        val activeQuery = current.query.trim()
        val nextPage = current.page + 1
        _searchState.value = current.copy(isAppending = true, error = null)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            repo.search(activeQuery, page = nextPage)
                .onSuccess { pageData ->
                    val latest = _searchState.value
                    if (latest.query.trim() != activeQuery) return@onSuccess
                    _searchState.value = latest.copy(
                        items = (latest.items + pageData.items).distinctBy { it.url },
                        page = pageData.page,
                        hasNext = pageData.hasNext,
                        isAppending = false,
                        error = null
                    )
                }
                .onFailure { err ->
                    _searchState.value = _searchState.value.copy(
                        isAppending = false,
                        error = err.message ?: "تعذر تحميل المزيد"
                    )
                }
        }
    }

    fun loadDetail(item: CatalogueItem) {
        detailJob?.cancel()
        _detailState.value = DetailUiState(item = item, isLoading = true)
        detailJob = viewModelScope.launch {
            repo.fetchDetail(item.url, item.kind)
                .onSuccess { detail ->
                    offlineCache.saveDetail(item.url, detail)
                    _detailState.value = DetailUiState(
                        item = item,
                        detail = detail,
                        isLoading = false,
                        error = null
                    )
                    repo.fetchSimilar(item.url, item.kind)
                        .onSuccess { similarItems ->
                            val current = _detailState.value
                            if (current.item?.url == item.url) {
                                _detailState.value = current.copy(similar = similarItems)
                            }
                        }
                }
                .onFailure { err ->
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
        playJob?.cancel()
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
                    _playerState.value = _playerState.value.copy(
                        streams = media.streams,
                        subtitles = media.subtitles,
                        introRanges = media.introRanges,
                        isLoading = false,
                        error = if (media.streams.isEmpty()) "لا توجد مصادر متاحة" else null
                    )
                }
                .onFailure { err ->
                    _playerState.value = _playerState.value.copy(
                        isLoading = false,
                        error = err.message ?: "تعذر تشغيل الفيديو"
                    )
                }
        }
    }

    fun refreshExpiredMedia() {
        val targetUrl = _playerState.value.episodeUrl
        if (targetUrl.isBlank()) return
        playJob?.cancel()
        playJob = viewModelScope.launch {
            repo.fetchEpisodeMedia(targetUrl, fresh = true)
                .onSuccess { media ->
                    if (media.streams.isNotEmpty()) {
                        _playerState.value = _playerState.value.copy(
                            streams = media.streams,
                            subtitles = media.subtitles,
                            introRanges = media.introRanges,
                            error = null
                        )
                    }
                }
        }
    }

    fun closePlayer() {
        playJob?.cancel()
        _playerState.value = PlayerUiState()
    }

    fun toggleFavourite(item: CatalogueItem) {
        viewModelScope.launch { store.toggleFavourite(item) }
    }

    fun saveHistory(entry: HistoryEntry) {
        viewModelScope.launch { store.saveHistory(entry) }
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

    private var lastPrefetchedEpisodeUrl: String = ""

    fun prefetchNextEpisode(episodeUrl: String) {
        if (episodeUrl.isBlank() || episodeUrl == lastPrefetchedEpisodeUrl) return
        lastPrefetchedEpisodeUrl = episodeUrl
        viewModelScope.launch {
            runCatching { repo.fetchEpisodeMedia(episodeUrl) }
        }
    }

    private fun prefetchPosters(urls: List<String>) {
        val app = getApplication<Application>()
        val isTv = app.packageManager.hasSystemFeature(android.content.pm.PackageManager.FEATURE_LEANBACK)
        val count = if (isTv) 12 else 24
        val width = if (isTv) 300 else 420
        val height = if (isTv) 450 else 630
        val loader = app.imageLoader
        urls.asSequence()
            .filter { it.isNotBlank() }
            .take(count)
            .forEach { url ->
                loader.enqueue(
                    ImageRequest.Builder(app)
                        .data(url)
                        .size(width, height)
                        .build()
                )
            }
    }

    override fun onCleared() {
        networkMonitor.release()
        super.onCleared()
    }
}
