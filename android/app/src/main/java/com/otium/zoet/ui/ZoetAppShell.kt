package com.otium.zoet.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.unit.dp
import com.otium.zoet.data.AppUpdateInfo
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.HistoryEntry
import com.otium.zoet.data.UpdateChecker
import com.otium.zoet.ui.components.OfflineBanner
import com.otium.zoet.ui.components.SettingsSheet
import com.otium.zoet.ui.components.TvNavRail
import com.otium.zoet.ui.components.ZoetTab
import com.otium.zoet.ui.screens.DetailScreen
import com.otium.zoet.ui.screens.HomeScreen
import com.otium.zoet.ui.screens.LibraryScreen
import com.otium.zoet.ui.screens.PlayerScreen
import com.otium.zoet.ui.screens.SearchScreen
import com.otium.zoet.ui.theme.ZoetBackground
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Composable
fun ZoetAppShell(viewModel: ZoetViewModel) {
    val homeState by viewModel.homeState.collectAsState()
    val searchState by viewModel.searchState.collectAsState()
    val detailState by viewModel.detailState.collectAsState()
    val playerState by viewModel.playerState.collectAsState()
    val favourites by viewModel.favourites.collectAsState()
    val history by viewModel.history.collectAsState()
    val episodeProgress by viewModel.episodeProgress.collectAsState()
    val preferredQuality by viewModel.preferredQuality.collectAsState()
    val preferredResizeMode by viewModel.preferredResizeMode.collectAsState()
    val subtitleSizePreset by viewModel.subtitleSizePreset.collectAsState()
    val subtitlePositionPreset by viewModel.subtitlePositionPreset.collectAsState()
    val recentSearches by viewModel.recentSearches.collectAsState()
    val isOnline by viewModel.isOnline.collectAsState()

    val seriesGridState = rememberLazyGridState()
    val moviesGridState = rememberLazyGridState()
    val activeHomeGridState = if (homeState.kind == "movies") moviesGridState else seriesGridState
    var currentTab by rememberSaveable { mutableStateOf(ZoetTab.HOME) }
    var searchFocusTrigger by remember { mutableIntStateOf(0) }
    var libraryFocusTrigger by remember { mutableIntStateOf(0) }
    val detailStack = remember { mutableStateListOf<CatalogueItem>() }
    val activeDetailItem = detailStack.lastOrNull()
    var lastFocusedHomeUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingRestoreHomeFocus by remember { mutableStateOf(false) }
    var initialHomeFocusDone by remember { mutableStateOf(false) }
    var availableUpdate by remember { mutableStateOf<AppUpdateInfo?>(null) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var restoreSettingsFocus by remember { mutableStateOf(false) }

    val tabFocusRequesters = remember { ZoetTab.entries.associateWith { FocusRequester() } }
    val settingsFocusRequester = remember { FocusRequester() }

    val scope = rememberCoroutineScope()

    fun openDetail(item: CatalogueItem, fromHome: Boolean = false) {
        if (fromHome) {
            lastFocusedHomeUrl = item.url
        }
        if (detailStack.lastOrNull()?.url != item.url) {
            detailStack.add(item)
        }
        viewModel.loadDetail(item)
    }

    fun popDetail() {
        if (detailStack.isNotEmpty()) {
            detailStack.removeAt(detailStack.lastIndex)
            val prev = detailStack.lastOrNull()
            if (prev != null) {
                viewModel.loadDetail(prev)
            } else if (currentTab == ZoetTab.HOME) {
                pendingRestoreHomeFocus = true
            }
        }
    }

    LaunchedEffect(Unit) {
        availableUpdate = UpdateChecker.checkForUpdate()
    }

    LaunchedEffect(restoreSettingsFocus, showSettings) {
        if (restoreSettingsFocus && !showSettings) {
            delay(60)
            runCatching { settingsFocusRequester.requestFocus() }
            restoreSettingsFocus = false
        }
    }

    if (playerState.isActive) {
        val savedPos = history.firstOrNull {
            it.url == playerState.item?.url && it.episodeNumber == playerState.episodeNumber
        }?.positionMs ?: 0L
        val sameSeriesDetail = detailState.item?.url == playerState.item?.url
        val episodes = if (sameSeriesDetail) detailState.detail?.episodes.orEmpty() else emptyList()
        val currentEpIdx = episodes.indexOfFirst { it.number == playerState.episodeNumber }
        val prevEp = if (currentEpIdx > 0) episodes[currentEpIdx - 1] else null
        val nextEp = if (currentEpIdx >= 0 && currentEpIdx + 1 < episodes.size) episodes[currentEpIdx + 1] else null

        PlayerScreen(
            title = playerState.title,
            streams = playerState.streams,
            subtitles = playerState.subtitles,
            introRanges = playerState.introRanges,
            onRefreshExpired = { viewModel.refreshExpiredMedia() },
            preferredQuality = preferredQuality,
            initialResizeMode = preferredResizeMode,
            subtitleSizePreset = subtitleSizePreset,
            subtitlePositionPreset = subtitlePositionPreset,
            initialPositionMs = savedPos,
            episodes = episodes,
            currentEpisodeNumber = playerState.episodeNumber,
            episodeProgress = episodeProgress,
            hasPreviousEpisode = prevEp != null,
            hasNextEpisode = nextEp != null,
            isLoading = playerState.isLoading,
            error = playerState.error,
            onBack = {
                viewModel.closePlayer()
                if (detailStack.isEmpty() && currentTab == ZoetTab.HOME) {
                    pendingRestoreHomeFocus = true
                }
            },
            onRetry = {
                val item = playerState.item
                if (item != null && playerState.episodeUrl.isNotEmpty()) {
                    viewModel.startPlayback(
                        item = item,
                        targetUrl = playerState.episodeUrl,
                        title = playerState.title,
                        epNum = playerState.episodeNumber,
                        epTitle = playerState.episodeTitle
                    )
                }
            },
            onPreviousEpisode = {
                val item = playerState.item
                if (item != null && prevEp != null) {
                    viewModel.startPlayback(
                        item = item,
                        targetUrl = prevEp.url,
                        title = "${item.title} - ${prevEp.title.ifEmpty { "الحلقة ${prevEp.number}" }}",
                        epNum = prevEp.number,
                        epTitle = prevEp.title
                    )
                }
            },
            onNextEpisode = {
                val item = playerState.item
                if (item != null && nextEp != null) {
                    viewModel.startPlayback(
                        item = item,
                        targetUrl = nextEp.url,
                        title = "${item.title} - ${nextEp.title.ifEmpty { "الحلقة ${nextEp.number}" }}",
                        epNum = nextEp.number,
                        epTitle = nextEp.title
                    )
                }
            },
            onSelectEpisode = { ep ->
                val item = playerState.item
                if (item != null) {
                    viewModel.startPlayback(
                        item = item,
                        targetUrl = ep.url,
                        title = "${item.title} - ${ep.title.ifEmpty { "الحلقة ${ep.number}" }}",
                        epNum = ep.number,
                        epTitle = ep.title
                    )
                }
            },
            onSelectQuality = { viewModel.savePreferredQuality(it) },
            onSelectResizeMode = { viewModel.savePreferredResizeMode(it) },
            onSelectSubtitleSize = { viewModel.saveSubtitleSizePreset(it) },
            onSelectSubtitlePosition = { viewModel.saveSubtitlePositionPreset(it) },
            onSavePosition = { pos, dur ->
                if (nextEp != null && dur > 0L && (dur - pos) in 1L..150_000L) {
                    viewModel.prefetchNextEpisode(nextEp.url)
                }
                playerState.item?.let { item ->
                    viewModel.saveHistory(
                        HistoryEntry(
                            id = item.id,
                            title = item.title,
                            poster = item.poster,
                            url = item.url,
                            kind = item.kind,
                            episodeNumber = playerState.episodeNumber,
                            episodeTitle = playerState.episodeTitle,
                            episodeUrl = playerState.episodeUrl,
                            positionMs = pos,
                            durationMs = dur
                        )
                    )
                }
            }
        )
        return
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ZoetBackground)
    ) {
        val detailItem = activeDetailItem
        AnimatedContent(
            targetState = detailItem,
            transitionSpec = {
                fadeIn(tween(190)).togetherWith(fadeOut(tween(140)))
            },
            label = "rootDetailSwitch",
            modifier = Modifier.fillMaxSize()
        ) { targetDetail ->
            if (targetDetail != null) {
                val isFav = favourites.any { it.url == targetDetail.url || it.id == targetDetail.id }
                val lastEp = history.firstOrNull { it.url == targetDetail.url || it.id == targetDetail.id }?.episodeNumber ?: 0
                DetailScreen(
                    state = detailState,
                    isFavourite = isFav,
                    lastWatchedEpisode = lastEp,
                    episodeProgress = episodeProgress,
                    onBack = { popDetail() },
                    onRetry = { viewModel.loadDetail(targetDetail) },
                    onToggleFavourite = { viewModel.toggleFavourite(it) },
                    onPlayMovie = { item ->
                        viewModel.startPlayback(
                            item = item,
                            targetUrl = item.url,
                            title = item.title,
                            preloadedStreams = detailState.detail?.streams.orEmpty(),
                            preloadedSubtitles = detailState.detail?.subtitles.orEmpty()
                        )
                    },
                    onPlayEpisode = { item, ep ->
                        viewModel.startPlayback(
                            item = item,
                            targetUrl = ep.url,
                            title = "${item.title} - ${ep.title.ifEmpty { "الحلقة ${ep.number}" }}",
                            epNum = ep.number,
                            epTitle = ep.title
                        )
                    },
                    onSelectSimilar = { sim -> openDetail(sim) }
                )
            } else {
                Row(modifier = Modifier.fillMaxSize()) {
                    BackHandler(enabled = currentTab != ZoetTab.HOME && !showSettings) {
                        currentTab = ZoetTab.HOME
                        pendingRestoreHomeFocus = true
                    }
                    TvNavRail(
                        currentTab = currentTab,
                        hasUpdateBadge = availableUpdate != null,
                        tabFocusRequesters = tabFocusRequesters,
                        settingsFocusRequester = settingsFocusRequester,
                        onSelectTab = { tab ->
                            currentTab = tab
                            when (tab) {
                                ZoetTab.SEARCH -> {
                                    searchFocusTrigger++
                                    viewModel.ensureCategoriesLoaded()
                                }
                                ZoetTab.LIBRARY -> {
                                    libraryFocusTrigger++
                                }
                                ZoetTab.HOME -> {
                                    pendingRestoreHomeFocus = true
                                }
                            }
                        },
                        onHomeReselect = { scope.launch { activeHomeGridState.animateScrollToItem(0) } },
                        onOpenSettings = { showSettings = true }
                    )

                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxHeight()
                    ) {
                        AnimatedContent(
                            targetState = currentTab,
                            transitionSpec = {
                                fadeIn(tween(170)).togetherWith(fadeOut(tween(120)))
                            },
                            label = "tabStage",
                            modifier = Modifier.fillMaxSize()
                        ) { tab ->
                            when (tab) {
                                ZoetTab.HOME -> HomeScreen(
                                    state = homeState,
                                    history = history,
                                    favourites = favourites,
                                    gridState = activeHomeGridState,
                                    requestInitialFocus = !initialHomeFocusDone && !showSettings,
                                    restoreFocusUrl = if (pendingRestoreHomeFocus && !showSettings) lastFocusedHomeUrl else null,
                                    onInitialFocusConsumed = { initialHomeFocusDone = true },
                                    onRestoreFocusConsumed = { pendingRestoreHomeFocus = false },
                                    onSwitchKind = { viewModel.switchKind(it) },
                                    onSelectSort = { viewModel.selectSort(it) },
                                    onSelectGenre = { viewModel.selectGenre(it) },
                                    onLoadMore = { viewModel.loadHome(reset = false) },
                                    onRetry = { viewModel.loadHome(reset = true) },
                                    onToggleFavourite = { viewModel.toggleFavourite(it) },
                                    onRemoveHistory = { viewModel.removeHistory(it) },
                                    onResumeHistory = { entry ->
                                        val item = CatalogueItem(
                                            id = entry.id,
                                            title = entry.title,
                                            poster = entry.poster,
                                            url = entry.url,
                                            kind = entry.kind
                                        )
                                        lastFocusedHomeUrl = entry.url
                                        if (entry.episodeUrl.isNotEmpty()) {
                                            if (item.kind != "movies") {
                                                if (detailStack.lastOrNull()?.url != item.url) {
                                                    detailStack.add(item)
                                                }
                                                if (detailState.item?.url != item.url) {
                                                    viewModel.loadDetail(item)
                                                }
                                            }
                                            val title = if (entry.episodeNumber > 0) {
                                                "${entry.title} - ${entry.episodeTitle.ifEmpty { "الحلقة ${entry.episodeNumber}" }}"
                                            } else entry.title
                                            viewModel.startPlayback(
                                                item = item,
                                                targetUrl = entry.episodeUrl,
                                                title = title,
                                                epNum = entry.episodeNumber,
                                                epTitle = entry.episodeTitle
                                            )
                                        } else {
                                            openDetail(item, fromHome = true)
                                        }
                                    },
                                    onItemClick = { item -> openDetail(item, fromHome = true) }
                                )
                                ZoetTab.SEARCH -> SearchScreen(
                                    state = searchState,
                                    categories = homeState.categories,
                                    favourites = favourites,
                                    recentSearches = recentSearches,
                                    focusRequestTrigger = searchFocusTrigger,
                                    onFocusRequestConsumed = { searchFocusTrigger = 0 },
                                    onQueryChange = { viewModel.updateSearchQuery(it) },
                                    onSearch = { viewModel.performSearch(it) },
                                    onLoadMore = { viewModel.loadMoreSearch() },
                                    onSelectCategory = { viewModel.selectSearchCategory(it) },
                                    onClearCategory = { viewModel.clearSearchCategory() },
                                    onSelectCategoryKind = { viewModel.setSearchCategoryKind(it) },
                                    onLoadMoreCategory = { viewModel.loadMoreSearchCategory() },
                                    onRetryCategories = { viewModel.ensureCategoriesLoaded(force = true) },
                                    onToggleFavourite = { viewModel.toggleFavourite(it) },
                                    onItemClick = { item -> openDetail(item) }
                                )
                                ZoetTab.LIBRARY -> LibraryScreen(
                                    favourites = favourites,
                                    history = history,
                                    focusRequestTrigger = libraryFocusTrigger,
                                    onFocusRequestConsumed = { libraryFocusTrigger = 0 },
                                    onToggleFavourite = { viewModel.toggleFavourite(it) },
                                    onRemoveHistory = { viewModel.removeHistory(it) },
                                    onExploreHome = {
                                        currentTab = ZoetTab.HOME
                                        pendingRestoreHomeFocus = true
                                    },
                                    onItemClick = { item -> openDetail(item) }
                                )
                            }
                        }
                    }
                }
            }
        }

        OfflineBanner(
            visible = !isOnline,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 12.dp),
            onRetry = { viewModel.refreshNetworkStatus() }
        )
    }

    if (showSettings) {
        SettingsSheet(
            availableUpdate = availableUpdate,
            preferredQuality = preferredQuality,
            hasHistory = history.isNotEmpty(),
            preferredResizeMode = preferredResizeMode,
            subtitleSizePreset = subtitleSizePreset,
            subtitlePositionPreset = subtitlePositionPreset,
            onUpdateFound = { availableUpdate = it },
            onSelectQuality = { q ->
                if (q == null) viewModel.clearPreferredQuality() else viewModel.savePreferredQuality(q)
            },
            onResetQuality = { viewModel.clearPreferredQuality() },
            onSelectResizeMode = { viewModel.savePreferredResizeMode(it) },
            onSelectSubtitleSize = { viewModel.saveSubtitleSizePreset(it) },
            onSelectSubtitlePosition = { viewModel.saveSubtitlePositionPreset(it) },
            onClearHistory = { viewModel.clearAllHistory() },
            onExportBackup = { viewModel.exportBackupJson() },
            onImportBackup = { viewModel.importBackupJson(it) },
            onDismiss = {
                showSettings = false
                restoreSettingsFocus = true
            }
        )
    }
}
