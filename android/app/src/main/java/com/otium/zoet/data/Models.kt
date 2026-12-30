package com.otium.zoet.data

import androidx.compose.runtime.Immutable
import kotlinx.serialization.Serializable

@Immutable
@Serializable
data class CatalogueItem(
    val id: String = "",
    val title: String = "",
    val poster: String = "",
    val url: String = "",
    val source: String = "",
    val kind: String = "series",
    val year: String = "",
    val rating: String = "",
    val genres: List<String> = emptyList(),
    val edition: String = "",
    val imdbId: String = "",
    val audioLang: String = ""
)

@Immutable
@Serializable
data class CataloguePage(
    val items: List<CatalogueItem> = emptyList(),
    val page: Int = 1,
    val hasNext: Boolean = false,
    val nextPage: Int? = null
)

@Immutable
@Serializable
data class EpisodeItem(
    val number: Int = 0,
    val season: Int = 1,
    val title: String = "",
    val url: String = "",
    val poster: String = ""
)

@Immutable
@Serializable
data class StreamSource(
    val label: String = "",
    val url: String = "",
    val kind: String = "hls",
    val server: String = ""
)

@Immutable
@Serializable
data class SubtitleTrack(
    val url: String = "",
    val lang: String = "ar",
    val label: String = "العربية"
)

@Immutable
@Serializable
data class IntroRange(
    val startMs: Long = 0L,
    val endMs: Long = 0L
)

@Immutable
@Serializable
data class CategoryItem(
    val id: String = "",
    val name: String = ""
)

@Immutable
data class EpisodeMedia(
    val streams: List<StreamSource> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val introRanges: List<IntroRange> = emptyList()
)

@Immutable
@Serializable
data class DetailData(
    val title: String = "",
    val poster: String = "",
    val description: String = "",
    val year: String = "",
    val rating: String = "",
    val duration: String = "",
    val genres: List<String> = emptyList(),
    val actors: List<String> = emptyList(),
    val episodes: List<EpisodeItem> = emptyList(),
    val streams: List<StreamSource> = emptyList(),
    val subtitles: List<SubtitleTrack> = emptyList(),
    val introRanges: List<IntroRange> = emptyList()
)

@Immutable
@Serializable
data class HistoryEntry(
    val id: String,
    val title: String,
    val poster: String,
    val url: String,
    val kind: String,
    val episodeNumber: Int = 0,
    val episodeTitle: String = "",
    val episodeUrl: String = "",
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val updatedAt: Long = System.currentTimeMillis()
)

object WatchProgress {
    const val RESUME_THRESHOLD_MS = 10_000L
    const val FINISHED_RATIO = 0.92f

    fun ratio(positionMs: Long, durationMs: Long): Float {
        if (durationMs <= 0L || positionMs <= 0L) return 0f
        return (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
    }

    fun isFinished(entry: HistoryEntry): Boolean =
        entry.durationMs > 0L && ratio(entry.positionMs, entry.durationMs) >= FINISHED_RATIO

    fun isResumable(entry: HistoryEntry): Boolean =
        entry.positionMs >= RESUME_THRESHOLD_MS && !isFinished(entry)
}
