package com.otium.zoet.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.filled.WifiOff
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.size.Precision
import com.otium.zoet.ui.components.POSTER_TV_DECODE_HEIGHT
import com.otium.zoet.ui.components.POSTER_TV_DECODE_WIDTH
import kotlinx.coroutines.delay
import com.otium.zoet.data.CatalogueItem
import com.otium.zoet.data.EpisodeItem
import com.otium.zoet.ui.DetailUiState
import com.otium.zoet.ui.components.CapsuleStyle
import com.otium.zoet.ui.components.EpisodeRow
import com.otium.zoet.ui.components.TvDetailSkeleton
import com.otium.zoet.ui.components.TvFloatingHairlineTabs
import com.otium.zoet.ui.components.tvFocusRing
import com.otium.zoet.ui.components.tvFocusableItem
import com.otium.zoet.ui.theme.ZoetBackground
import com.otium.zoet.ui.theme.ZoetBorder
import com.otium.zoet.ui.theme.ZoetHairline
import com.otium.zoet.ui.theme.ZoetMotion
import com.otium.zoet.ui.theme.ZoetRatingStar
import com.otium.zoet.ui.theme.ZoetScrim
import com.otium.zoet.ui.theme.ZoetSurface
import com.otium.zoet.ui.theme.ZoetSurfaceRaised
import com.otium.zoet.ui.theme.ZoetSurfaceVariant
import com.otium.zoet.ui.theme.ZoetTextSecondary
import com.otium.zoet.ui.util.ZoetBidi

@OptIn(ExperimentalLayoutApi::class)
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
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val playFocus = remember { FocusRequester() }
    val retryFocus = remember { FocusRequester() }
    BackHandler(onBack = onBack)

    LaunchedEffect(state.isLoading, state.error, item.url) {
        delay(45)
        if (!state.isLoading && state.error == null) {
            runCatching { playFocus.requestFocus() }
        } else if (!state.isLoading && state.error != null) {
            runCatching { retryFocus.requestFocus() }
        }
    }

    val backdropUrl = state.detail?.poster?.ifEmpty { item.poster } ?: item.poster
    val backdropRequest = remember(backdropUrl) {
        ImageRequest.Builder(context)
            .data(backdropUrl)
            .memoryCacheKey("backdrop:$backdropUrl:640x360")
            .diskCacheKey(backdropUrl)
            .size(640, 360)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }
    val heroPosterRequest = remember(backdropUrl) {
        ImageRequest.Builder(context)
            .data(backdropUrl)
            .memoryCacheKey("hero:$backdropUrl:380x570")
            .diskCacheKey(backdropUrl)
            .size(380, 570)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ZoetBackground)
    ) {
        // Ambient cinema backdrop: direct alpha avoids offscreen saveLayer; single drawWithCache merges both gradients.
        if (backdropUrl.isNotBlank()) {
            AsyncImage(
                model = backdropRequest,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alpha = 0.28f,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(460.dp)
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(460.dp)
                    .drawWithCache {
                        val vertical = Brush.verticalGradient(
                            colors = listOf(
                                Color(0xFF050505).copy(alpha = 0.25f),
                                Color(0xFF050505).copy(alpha = 0.68f),
                                ZoetBackground
                            )
                        )
                        val horizontal = Brush.horizontalGradient(
                            colors = listOf(
                                ZoetBackground.copy(alpha = 0.88f),
                                Color.Transparent,
                                ZoetBackground.copy(alpha = 0.70f)
                            )
                        )
                        onDrawBehind {
                            drawRect(vertical)
                            drawRect(horizontal)
                        }
                    }
            )
        }

        Column(modifier = Modifier.fillMaxSize()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    color = ZoetScrim,
                    shape = CircleShape,
                    modifier = Modifier
                        .size(40.dp)
                        .tvFocusableItem(
                            shape = CircleShape,
                            focusedScale = 1.08f,
                            unfocusedBorderColor = ZoetBorder,
                            onClick = onBack
                        )
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "رجوع",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }

            when {
                state.isLoading -> {
                    TvDetailSkeleton(modifier = Modifier.fillMaxSize())
                }
                state.error != null -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(
                                Icons.Default.WifiOff,
                                contentDescription = null,
                                tint = ZoetTextSecondary.copy(alpha = 0.6f),
                                modifier = Modifier.size(40.dp)
                            )
                            Text(
                                text = state.error,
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
                else -> {
                    val detail = state.detail
                    val episodes = detail?.episodes.orEmpty()
                    val seasons = remember(episodes) { episodes.map { it.season }.distinct().sorted() }
                    var selectedSeason by rememberSaveable(seasons) { mutableIntStateOf(seasons.firstOrNull() ?: 1) }
                    var sortDescending by rememberSaveable { mutableStateOf(false) }
                    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                    val displayTitle = detail?.title?.ifEmpty { item.title } ?: item.title
                    val has4kStream = remember(detail?.streams) {
                        detail?.streams.orEmpty().any { ZoetBidi.is4kLabel(it.label) }
                    }

                    LazyColumn(
                        contentPadding = PaddingValues(
                            start = 32.dp,
                            end = 32.dp,
                            top = 12.dp,
                            bottom = 36.dp + navBottom
                        ),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                        modifier = Modifier.fillMaxSize()
                    ) {
                        item(key = "hero", contentType = "hero") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(26.dp),
                                verticalAlignment = Alignment.Top
                            ) {
                                AsyncImage(
                                    model = heroPosterRequest,
                                    contentDescription = displayTitle,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .width(190.dp)
                                        .aspectRatio(2f / 3f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(ZoetSurfaceVariant)
                                        .border(BorderStroke(1.dp, Color.White.copy(alpha = 0.12f)), RoundedCornerShape(14.dp))
                                )

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .padding(top = 6.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = displayTitle,
                                        style = MaterialTheme.typography.headlineSmall.copy(
                                            textDirection = if (ZoetBidi.containsArabic(displayTitle)) TextDirection.Rtl else TextDirection.Ltr
                                        ),
                                        color = Color.White,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )

                                    // Clean factual metadata pills (only honest loaded data)
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        val year = detail?.year?.ifEmpty { item.year } ?: item.year
                                        if (year.isNotBlank()) {
                                            DetailMetaPill(text = year)
                                        }
                                        val rating = detail?.rating.orEmpty()
                                        if (rating.isNotBlank() && rating != "0" && rating != "0.0") {
                                            DetailRatingPill(rating = rating)
                                        }
                                        val dur = ZoetBidi.formatDuration(detail?.duration.orEmpty())
                                        if (dur.isNotEmpty()) {
                                            DetailMetaPill(text = dur)
                                        }
                                        if (item.edition == "dubbed") {
                                            DetailMetaPill(text = "مدبلج", emphasized = true)
                                        }
                                        if (has4kStream) {
                                            DetailMetaPill(text = "4K", emphasized = true)
                                        }
                                    }

                                    val genres = detail?.genres.orEmpty()
                                    if (genres.isNotEmpty()) {
                                        FlowRow(
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            genres.take(4).forEach { g ->
                                                Box(
                                                    modifier = Modifier
                                                        .clip(RoundedCornerShape(10.dp))
                                                        .background(Color.White.copy(alpha = 0.07f))
                                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                                ) {
                                                    Text(
                                                        text = g,
                                                        style = MaterialTheme.typography.labelSmall.copy(
                                                            textDirection = if (ZoetBidi.containsArabic(g)) TextDirection.Rtl else TextDirection.Ltr
                                                        ),
                                                        color = ZoetTextSecondary
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(6.dp))

                                    // Primary CTA + inline Favourite pill
                                    Row(
                                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        val resumeEp = if (episodes.isNotEmpty()) {
                                            episodes.firstOrNull { it.number == lastWatchedEpisode } ?: episodes.first()
                                        } else null
                                        val btnLabel = when {
                                            resumeEp == null -> "تشغيل الآن"
                                            lastWatchedEpisode > 0 -> "متابعة الحلقة $lastWatchedEpisode"
                                            else -> "بدء المشاهدة"
                                        }
                                        Button(
                                            onClick = {
                                                if (resumeEp == null) onPlayMovie(item)
                                                else onPlayEpisode(item, resumeEp)
                                            },
                                            shape = RoundedCornerShape(24.dp),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = Color.White,
                                                contentColor = Color.Black
                                            ),
                                            contentPadding = PaddingValues(horizontal = 24.dp, vertical = 12.dp),
                                            modifier = Modifier
                                                .focusRequester(playFocus)
                                                .tvFocusRing(
                                                    shape = RoundedCornerShape(24.dp),
                                                    focusedScale = 1.04f,
                                                    darkGapRing = true
                                                )
                                        ) {
                                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(20.dp))
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text(
                                                text = btnLabel,
                                                style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Rtl),
                                                fontWeight = FontWeight.Bold
                                            )
                                        }

                                        Surface(
                                            color = ZoetSurfaceRaised,
                                            shape = RoundedCornerShape(24.dp),
                                            modifier = Modifier.tvFocusableItem(
                                                shape = RoundedCornerShape(24.dp),
                                                focusedScale = 1.04f,
                                                unfocusedBorderColor = ZoetBorder,
                                                onClick = {
                                                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                                    onToggleFavourite(item)
                                                }
                                            )
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 12.dp)
                                            ) {
                                                Icon(
                                                    imageVector = if (isFavourite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                                    contentDescription = null,
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = if (isFavourite) "في المفضلة" else "إضافة للمفضلة",
                                                    style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Rtl),
                                                    color = Color.White
                                                )
                                            }
                                        }
                                        state.counterpart?.let { cp ->
                                            val cpIsDubbed = cp.edition.equals("dubbed", ignoreCase = true) ||
                                                cp.audioLang.equals("ar", ignoreCase = true) ||
                                                cp.title.contains("مدبلج") || cp.title.contains("دبلجة")
                                            Surface(
                                                color = Color(0xFF141414),
                                                shape = RoundedCornerShape(24.dp),
                                                modifier = Modifier
                                                    .height(46.dp)
                                                    .tvFocusableItem(
                                                        shape = RoundedCornerShape(24.dp),
                                                        focusedScale = 1.04f,
                                                        unfocusedBorderColor = Color(0xFFF2F2F0).copy(alpha = 0.36f),
                                                        onClick = { onSelectSimilar(cp) }
                                                    )
                                            ) {
                                                Box(
                                                    contentAlignment = Alignment.Center,
                                                    modifier = Modifier.padding(horizontal = 18.dp)
                                                ) {
                                                    Text(
                                                        text = if (cpIsDubbed) "النسخة المدبلجة" else "النسخة المترجمة",
                                                        style = MaterialTheme.typography.labelLarge.copy(textDirection = TextDirection.Rtl),
                                                        color = Color(0xFFC4C4C0),
                                                        maxLines = 1
                                                    )
                                                }
                                            }
                                        }
                                    }

                                    val desc = detail?.description?.trim().orEmpty()
                                    if (desc.isNotEmpty()) {
                                        var expanded by rememberSaveable { mutableStateOf(false) }
                                        Text(
                                            text = desc,
                                            style = MaterialTheme.typography.bodySmall.copy(
                                                textDirection = TextDirection.Rtl
                                            ),
                                            color = ZoetTextSecondary,
                                            maxLines = if (expanded) Int.MAX_VALUE else 3,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(top = 4.dp)
                                                .tvFocusableItem(
                                                    shape = RoundedCornerShape(10.dp),
                                                    focusedScale = 1.01f,
                                                    onClick = { expanded = !expanded }
                                                )
                                                .padding(horizontal = 6.dp, vertical = 4.dp)
                                        )
                                    }

                                    val actors = detail?.actors.orEmpty()
                                    if (actors.isNotEmpty()) {
                                        Text(
                                            text = "طاقم العمل: ${actors.take(6).joinToString("، ")}",
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                textDirection = TextDirection.Rtl
                                            ),
                                            color = ZoetTextSecondary.copy(alpha = 0.8f),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }

                        if (seasons.size > 1) {
                            item(key = "seasons", contentType = "seasons") {
                                val seasonIdx = seasons.indexOf(selectedSeason).coerceAtLeast(0)
                                TvFloatingHairlineTabs(
                                    options = seasons,
                                    selectedIndex = seasonIdx,
                                    label = { "الموسم $it" },
                                    onSelect = { _, s -> selectedSeason = s },
                                    scrollable = true,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp)
                                )
                            }
                        }

                        val baseEpisodes = if (seasons.size > 1) {
                            episodes.filter { it.season == selectedSeason }
                        } else {
                            episodes
                        }
                        val visibleEpisodes = if (sortDescending) baseEpisodes.reversed() else baseEpisodes

                        if (visibleEpisodes.isNotEmpty()) {
                            item(key = "episodes_header", contentType = "header") {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 4.dp),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "الحلقات (${visibleEpisodes.size})",
                                        style = MaterialTheme.typography.titleMedium.copy(
                                            textDirection = TextDirection.Rtl,
                                            fontFeatureSettings = "tnum"
                                        ),
                                        color = Color.White
                                    )
                                    Surface(
                                        color = ZoetSurface,
                                        shape = RoundedCornerShape(16.dp),
                                        modifier = Modifier.tvFocusableItem(
                                            shape = RoundedCornerShape(16.dp),
                                            focusedScale = 1.04f,
                                            unfocusedBorderColor = ZoetBorder,
                                            onClick = { sortDescending = !sortDescending }
                                        )
                                    ) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                                        ) {
                                            Icon(
                                                Icons.Default.SwapVert,
                                                contentDescription = "عكس الترتيب",
                                                tint = ZoetTextSecondary,
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Text(
                                                text = if (sortDescending) "الأحدث أولاً" else "الأقدم أولاً",
                                                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Rtl),
                                                color = ZoetTextSecondary
                                            )
                                        }
                                    }
                                }
                            }
                            items(
                                visibleEpisodes.chunked(2),
                                key = { pair -> "ep_pair:${pair.first().url}" },
                                contentType = { "episode_pair" }
                            ) { pair ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    pair.forEach { ep ->
                                        Box(modifier = Modifier.weight(1f)) {
                                            EpisodeRow(
                                                episode = ep,
                                                progress = episodeProgress[ep.url] ?: 0f,
                                                isCurrent = ep.number == lastWatchedEpisode,
                                                onClick = { onPlayEpisode(item, ep) }
                                            )
                                        }
                                    }
                                    if (pair.size == 1) {
                                        Spacer(modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }

                        if (state.similar.isNotEmpty()) {
                            item(key = "similar_header", contentType = "header") {
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "أعمال مشابهة",
                                    style = MaterialTheme.typography.titleMedium.copy(textDirection = TextDirection.Rtl),
                                    color = Color.White
                                )
                            }
                            item(key = "similar_row", contentType = "similar_row") {
                                LazyRow(
                                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                                    contentPadding = PaddingValues(vertical = 4.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    items(state.similar, key = { "sim:${it.url}" }, contentType = { "similar_card" }) { sim ->
                                        SimilarPosterCard(
                                            item = sim,
                                            onClick = { onSelectSimilar(sim) }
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

@Composable
private fun DetailMetaPill(text: String, emphasized: Boolean = false) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(if (emphasized) Color.White.copy(alpha = 0.14f) else ZoetSurfaceRaised)
            .border(
                BorderStroke(1.dp, if (emphasized) Color.White.copy(alpha = 0.25f) else ZoetHairline),
                RoundedCornerShape(10.dp)
            )
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium.copy(
                fontFeatureSettings = "tnum"
            ),
            fontWeight = if (emphasized) FontWeight.Bold else FontWeight.Medium,
            color = if (emphasized) Color.White else ZoetTextSecondary
        )
    }
}

@Composable
private fun DetailRatingPill(rating: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .background(ZoetSurfaceRaised)
            .border(BorderStroke(1.dp, ZoetHairline), RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Text(text = "★", style = MaterialTheme.typography.labelMedium, color = ZoetRatingStar)
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = rating,
            style = MaterialTheme.typography.labelMedium.copy(fontFeatureSettings = "tnum"),
            fontWeight = FontWeight.SemiBold,
            color = Color.White
        )
    }
}

@Composable
private fun SimilarPosterCard(
    item: CatalogueItem,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    var isFocused by remember { mutableStateOf(false) }
    val scaleState = animateFloatAsState(
        targetValue = if (isFocused) 1.05f else 1f,
        animationSpec = ZoetMotion.focusSpringFloat(),
        label = "similarScale"
    )
    val borderColor = if (isFocused) Color(0xFFF2F2F0) else ZoetHairline
    val shape = remember { RoundedCornerShape(10.dp) }
    val posterRequest = remember(item.poster) {
        ImageRequest.Builder(context)
            .data(item.poster)
            .memoryCacheKey("poster:${item.poster}:${POSTER_TV_DECODE_WIDTH}x$POSTER_TV_DECODE_HEIGHT")
            .diskCacheKey(item.poster)
            .size(POSTER_TV_DECODE_WIDTH, POSTER_TV_DECODE_HEIGHT)
            .precision(Precision.INEXACT)
            .crossfade(false)
            .build()
    }

    Column(
        modifier = Modifier
            .zIndex(if (isFocused) 2f else 0f)
            .width(126.dp)
            .onFocusChanged { state ->
                val f = state.isFocused
                if (isFocused != f) isFocused = f
            }
            .clickable(onClick = onClick)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(2f / 3f)
                .graphicsLayer {
                    val s = scaleState.value
                    scaleX = s
                    scaleY = s
                }
                .clip(shape)
                .background(ZoetSurface)
                .border(BorderStroke(if (isFocused) 2.dp else 1.dp, borderColor), shape)
        ) {
            AsyncImage(
                model = posterRequest,
                contentDescription = item.title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
            if (item.rating.isNotBlank() && item.rating != "0") {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(6.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .background(ZoetScrim)
                        .padding(horizontal = 5.dp, vertical = 2.dp)
                ) {
                    Text("★", style = MaterialTheme.typography.labelSmall, color = ZoetRatingStar)
                    Spacer(modifier = Modifier.width(2.dp))
                    Text(
                        text = item.rating,
                        style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"),
                        color = Color.White
                    )
                }
            }
        }
        Spacer(modifier = Modifier.height(7.dp))
        Text(
            text = item.title,
            style = MaterialTheme.typography.labelMedium.copy(
                textDirection = if (ZoetBidi.containsArabic(item.title)) TextDirection.Rtl else TextDirection.Ltr
            ),
            color = if (isFocused) Color.White else Color(0xFFDADAE0),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.then(
                if (isFocused) Modifier.basicMarquee(iterations = 2, repeatDelayMillis = 2500)
                else Modifier
            )
        )
    }
}
