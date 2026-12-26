package com.otium.zoet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.ui.DetailUiState
import com.otium.zoet.ui.components.EpisodeRow
import com.otium.zoet.ui.theme.ZoetSurface

@Composable
fun DetailScreen(
    state: DetailUiState,
    isFavourite: Boolean,
    lastWatchedEpisode: Int = 0,
    episodeProgress: Map<String, Float> = emptyMap(),
    onBack: () -> Unit,
    onRetry: () -> Unit = {},
    onToggleFavourite: (CatalogueItem) -> Unit,
    onPlayMovie: (CatalogueItem) -> Unit,
    onPlayEpisode: (CatalogueItem, EpisodeItem) -> Unit,
    onSelectSimilar: (CatalogueItem) -> Unit = {}
) {
    val item = state.item ?: return
    val haptic = LocalHapticFeedback.current
    val playFocus = remember { FocusRequester() }
    BackHandler(onBack = onBack)

    LaunchedEffect(state.isLoading, state.error, item.url) {
        if (!state.isLoading && state.error == null) {
            runCatching { playFocus.requestFocus() }
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "رجوع",
                    tint = androidx.compose.ui.graphics.Color.White
                )
            }
            IconButton(
                onClick = {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    onToggleFavourite(item)
                },
                modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
            ) {
                Icon(
                    imageVector = if (isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "المفضلة",
                    tint = MaterialTheme.colorScheme.onBackground
                )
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
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(text = state.error, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = onRetry,
                            modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(24.dp))
                        ) {
                            Text("إعادة المحاولة")
                        }
                    }
                }
            }
            else -> {
                val detail = state.detail
                val episodes = detail?.episodes.orEmpty()
                val seasons = episodes.map { it.season }.distinct().sorted()
                var selectedSeason by rememberSaveable(seasons) { mutableIntStateOf(seasons.firstOrNull() ?: 1) }
                var sortDescending by rememberSaveable { mutableStateOf(false) }
                val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

                LazyColumn(
                    contentPadding = PaddingValues(start = 28.dp, end = 28.dp, top = 20.dp, bottom = 24.dp + navBottom),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(20.dp)
                        ) {
                            AsyncImage(
                                model = detail?.poster?.ifEmpty { item.poster } ?: item.poster,
                                contentDescription = item.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .width(170.dp)
                                    .aspectRatio(2f / 3f)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(ZoetSurface)
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = detail?.title?.ifEmpty { item.title } ?: item.title,
                                    style = MaterialTheme.typography.titleMedium,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                val metaParts = buildList {
                                    val y = detail?.year?.ifEmpty { item.year } ?: item.year
                                    if (y.isNotEmpty()) add(y)
                                    val r = detail?.rating.orEmpty()
                                    if (r.isNotEmpty() && r != "0") add("★ $r")
                                    val d = detail?.duration.orEmpty()
                                    val formattedDuration = com.otium.zoet.ui.util.ZoetBidi.formatDuration(d)
                                    if (formattedDuration.isNotEmpty()) add(formattedDuration)
                                }
                                if (metaParts.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = metaParts.joinToString("  •  "),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                val genres = detail?.genres.orEmpty()
                                if (genres.isNotEmpty()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = genres.take(3).joinToString(" • "),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Spacer(modifier = Modifier.height(12.dp))
                                if (episodes.isEmpty()) {
                                    Button(
                                        onClick = { onPlayMovie(item) },
                                        modifier = Modifier
                                            .focusRequester(playFocus)
                                            .tvFocusRing(shape = RoundedCornerShape(24.dp))
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("تشغيل")
                                    }
                                } else {
                                    val resumeEp = episodes.firstOrNull { it.number == lastWatchedEpisode } ?: episodes.first()
                                    val btnLabel = if (lastWatchedEpisode > 0) "متابعة الحلقة $lastWatchedEpisode" else "بدء المشاهدة"
                                    Button(
                                        onClick = { onPlayEpisode(item, resumeEp) },
                                        modifier = Modifier
                                            .focusRequester(playFocus)
                                            .tvFocusRing(shape = RoundedCornerShape(24.dp))
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(btnLabel)
                                    }
                                }
                            }
                        }
                    }

                    val desc = detail?.description?.trim().orEmpty()
                    if (desc.isNotEmpty()) {
                        item {
                            var expanded by rememberSaveable { mutableStateOf(false) }
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall.copy(
                                    textDirection = androidx.compose.ui.text.style.TextDirection.Rtl,
                                    textAlign = androidx.compose.ui.text.style.TextAlign.Right
                                ),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = if (expanded) Int.MAX_VALUE else 3,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .tvFocusableItem(
                                        shape = RoundedCornerShape(8.dp),
                                        focusedScale = 1.01f,
                                        onClick = { expanded = !expanded }
                                    )
                                    .padding(6.dp)
                            )
                        }
                    }

                    val actors = detail?.actors.orEmpty()
                    if (actors.isNotEmpty()) {
                        item {
                            Text(
                                text = "طاقم العمل: ${actors.joinToString("، ")}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (seasons.size > 1) {
                        item {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(seasons, key = { it }) { s ->
                                    FilterChip(
                                        selected = selectedSeason == s,
                                        onClick = { selectedSeason = s },
                                        label = {
                                            Text(
                                                text = "الموسم $s",
                                                color = if (selectedSeason == s) {
                                                    androidx.compose.ui.graphics.Color.Black
                                                } else {
                                                    androidx.compose.ui.graphics.Color.White
                                                }
                                            )
                                        },
                                        shape = RoundedCornerShape(18.dp),
                                        colors = FilterChipDefaults.filterChipColors(
                                            containerColor = ZoetSurface,
                                            labelColor = androidx.compose.ui.graphics.Color.White,
                                            selectedContainerColor = androidx.compose.ui.graphics.Color.White,
                                            selectedLabelColor = androidx.compose.ui.graphics.Color.Black
                                        ),
                                        modifier = Modifier.tvFocusRing(shape = RoundedCornerShape(18.dp))
                                    )
                                }
                            }
                        }
                    }

                    val baseEpisodes = if (seasons.size > 1) {
                        episodes.filter { it.season == selectedSeason }
                    } else {
                        episodes
                    }
                    val visibleEpisodes = if (sortDescending) baseEpisodes.reversed() else baseEpisodes

                    if (visibleEpisodes.isNotEmpty()) {
                        item {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "الحلقات (${visibleEpisodes.size})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onBackground
                                )
                                IconButton(
                                    onClick = { sortDescending = !sortDescending },
                                    modifier = Modifier.tvFocusRing(shape = CircleShape, focusedScale = 1.08f)
                                ) {
                                    Icon(
                                        Icons.Default.SwapVert,
                                        contentDescription = "عكس الترتيب",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                        items(visibleEpisodes, key = { it.url }) { ep ->
                            EpisodeRow(
                                episode = ep,
                                progress = episodeProgress[ep.url] ?: 0f,
                                isCurrent = ep.number == lastWatchedEpisode,
                                onClick = { onPlayEpisode(item, ep) }
                            )
                        }
                    }

                    if (state.similar.isNotEmpty()) {
                        item {
                            Spacer(modifier = Modifier.height(12.dp))
                            Text(
                                text = "أعمال مشابهة",
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                        }
                        item {
                            LazyRow(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                items(state.similar, key = { it.url }) { sim ->
                                    Column(
                                        modifier = Modifier
                                            .width(120.dp)
                                            .tvFocusRing(shape = RoundedCornerShape(10.dp), focusedScale = 1.04f)
                                            .clickable { onSelectSimilar(sim) }
                                    ) {
                                        AsyncImage(
                                            model = sim.poster,
                                            contentDescription = sim.title,
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .aspectRatio(2f / 3f)
                                                .clip(RoundedCornerShape(10.dp))
                                                .background(ZoetSurface)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = sim.title,
                                            style = MaterialTheme.typography.labelMedium,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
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

private fun formatDetailDuration(raw: String): String {
    val trimmed = raw.trim()
    if (trimmed.isEmpty() || trimmed == "0") return ""
    if (trimmed.contains(':') || trimmed.contains('س') || trimmed.contains('د')) return trimmed
    val secs = trimmed.toDoubleOrNull() ?: return trimmed
    if (!secs.isFinite() || secs < 60.0) return ""
    val totalMins = (secs / 60.0).toInt()
    val hours = totalMins / 60
    val mins = totalMins % 60
    return when {
        hours > 0 && mins > 0 -> "$hours س $mins د"
        hours > 0 -> "$hours س"
        else -> "$mins د"
    }
}
