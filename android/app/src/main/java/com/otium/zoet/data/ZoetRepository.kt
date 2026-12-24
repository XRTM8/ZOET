package com.otium.zoet.data

import com.krmzi.app.RustApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

class ZoetRepository {
    private val json = Json {
        ignoreUnknownKeys = true
        coerceInputValues = true
    }

    private suspend inline fun <T> safeNetworkCall(crossinline block: suspend () -> T): Result<T> =
        withContext(Dispatchers.IO) {
            try {
                Result.success(withTimeout(15_000L) { block() })
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(e)
            }
        }

    private fun encodeParam(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    suspend fun fetchHome(kind: String, page: Int, sort: String = "desc", genre: String = "all"): Result<CataloguePage> = safeNetworkCall {
        val base = if (kind == "movies") "/api/episodes" else "/api/series"
        val sortParam = encodeParam(sort.ifBlank { "desc" })
        val genrePart = if (genre.isNotBlank() && genre != "all") "&genre=${encodeParam(genre)}" else ""
        val endpoint = "$base?page=$page&sort=$sortParam$genrePart"
        val raw = RustApi.request(endpoint)
        parseCataloguePage(raw, kind, page)
    }

    suspend fun search(query: String, page: Int = 1): Result<CataloguePage> = safeNetworkCall {
        val encoded = encodeParam(query.trim())
        val raw = RustApi.request("/api/search?q=$encoded&page=$page")
        parseCataloguePage(raw, "series", page)
    }

    suspend fun fetchDetail(url: String, kind: String): Result<DetailData> = safeNetworkCall {
        val encoded = encodeParam(url)
        val endpoint = if (kind == "movies" || kind == "movie") {
            "/api/episode/detail?url=$encoded"
        } else {
            "/api/series/detail?url=$encoded"
        }
        val raw = RustApi.request(endpoint)
        parseDetail(raw)
    }

    suspend fun fetchCategories(): Result<List<CategoryItem>> = safeNetworkCall {
        val raw = RustApi.request("/api/categories")
        val root = json.parseToJsonElement(raw).asObjectOrNull() ?: return@safeNetworkCall emptyList()
        root["categories"].asArrayOrNull()?.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val id = obj.str("id").orEmpty()
            val name = obj.str("name").orEmpty()
            if (id.isNotEmpty() && name.isNotEmpty()) CategoryItem(id = id, name = name) else null
        }.orEmpty()
    }

    suspend fun fetchEpisodeMedia(url: String, fresh: Boolean = false): Result<EpisodeMedia> = safeNetworkCall {
        val encoded = encodeParam(url)
        val suffix = if (fresh) "&fresh=1" else ""
        val raw = RustApi.request("/api/episode/detail?url=$encoded$suffix")
        val root = json.parseToJsonElement(raw).asObjectOrNull()
            ?: error("استجابة غير صالحة من المصدر")
        val err = root.str("error")
        if (!err.isNullOrEmpty()) error(err)
        EpisodeMedia(
            streams = extractStreamList(root),
            subtitles = extractSubtitles(root),
            introRanges = extractIntroRanges(root)
        )
    }

    suspend fun fetchSimilar(url: String, defaultKind: String = "series"): Result<List<CatalogueItem>> = safeNetworkCall {
        val encoded = encodeParam(url)
        val raw = RustApi.request("/api/similar?url=$encoded")
        parseCataloguePage(raw, defaultKind, 1).items
    }

    internal fun parseCataloguePage(raw: String, defaultKind: String, requestedPage: Int): CataloguePage {
        val root = json.parseToJsonElement(raw).asObjectOrNull()
            ?: error("استجابة غير صالحة من المصدر")
        val err = root.str("error")
        if (!err.isNullOrEmpty()) error(err)

        val itemsArray = root["series"].asArrayOrNull()
            ?: root["episodes"].asArrayOrNull()
            ?: root["results"].asArrayOrNull()
            ?: root["items"].asArrayOrNull()
            ?: JsonArray(emptyList())

        val items = itemsArray.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val title = obj.str("title").orEmpty()
            val url = obj.str("url").orEmpty()
            if (title.isEmpty() || url.isEmpty()) return@mapNotNull null
            val mediaType = obj.str("mediaType")
            val resolvedKind = when (mediaType) {
                "movie" -> "movies"
                "series" -> "series"
                else -> defaultKind
            }
            CatalogueItem(
                id = url,
                title = title,
                poster = obj.str("thumbnail")
                    ?.takeIf { it.isNotBlank() }
                    ?: obj.str("artwork")
                    ?: obj.str("poster").orEmpty(),
                url = url,
                source = "cinemana",
                kind = resolvedKind,
                year = obj.str("year").orEmpty(),
                rating = obj.str("rating")
                    ?.takeIf { it != "0" && it != "0.0" }.orEmpty(),
                genres = obj["genres"].asArrayOrNull()
                    ?.mapNotNull { it.asPrimitiveOrNull()?.contentOrNull?.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    .orEmpty(),
                edition = obj.str("edition").orEmpty()
            )
        }

        val page = root["page"].asPrimitiveOrNull()?.intOrNull ?: requestedPage
        val hasNext = root["hasNext"].asPrimitiveOrNull()?.booleanOrNull ?: false
        val nextPage = root["nextPage"].asPrimitiveOrNull()?.intOrNull
        return CataloguePage(
            items = items.distinctBy { it.url },
            page = page,
            hasNext = hasNext,
            nextPage = nextPage
        )
    }

    internal fun parseDetail(raw: String): DetailData {
        val root = json.parseToJsonElement(raw).asObjectOrNull()
            ?: error("استجابة غير صالحة من المصدر")
        val err = root.str("error")
        if (!err.isNullOrEmpty()) error(err)

        val episodes = root["episodes"].asArrayOrNull()?.mapIndexedNotNull { idx, el ->
            val obj = el.asObjectOrNull() ?: return@mapIndexedNotNull null
            val url = obj.str("url").orEmpty()
            if (url.isEmpty()) return@mapIndexedNotNull null
            val epNum = obj.str("episodeNum")?.toIntOrNull()
                ?: obj["number"].asPrimitiveOrNull()?.intOrNull
                ?: (idx + 1)
            val seasonNum = obj.str("season")?.toIntOrNull()
                ?: obj["season"].asPrimitiveOrNull()?.intOrNull
                ?: 1
            EpisodeItem(
                number = epNum,
                season = seasonNum,
                title = obj.str("title") ?: "الحلقة $epNum",
                url = url,
                poster = obj.str("artwork")
                    ?: obj.str("thumbnail").orEmpty()
            )
        }.orEmpty().distinctBy { it.url }.sortedWith(compareBy({ it.season }, { it.number }))

        val genres = root["genres"].asArrayOrNull()
            ?.mapNotNull { it.asPrimitiveOrNull()?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val actors = root["actors"].asArrayOrNull()
            ?.mapNotNull { it.asPrimitiveOrNull()?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.take(6)
            .orEmpty()

        return DetailData(
            title = root.str("title").orEmpty(),
            poster = root.str("poster")
                ?: root.str("artwork").orEmpty(),
            description = root.str("story")
                ?: root.str("description").orEmpty(),
            year = root.str("year").orEmpty(),
            rating = root.str("rating").orEmpty(),
            duration = root.str("duration").orEmpty(),
            genres = genres,
            actors = actors,
            episodes = episodes,
            streams = extractStreamList(root),
            subtitles = extractSubtitles(root),
            introRanges = extractIntroRanges(root)
        )
    }

    private fun extractIntroRanges(root: JsonObject): List<IntroRange> {
        val arr = root["introRanges"].asArrayOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val startSec = obj.str("start")?.toDoubleOrNull()
                ?: obj["start"].asPrimitiveOrNull()?.contentOrNull?.toDoubleOrNull()
                ?: return@mapNotNull null
            val endSec = obj.str("end")?.toDoubleOrNull()
                ?: obj["end"].asPrimitiveOrNull()?.contentOrNull?.toDoubleOrNull()
                ?: return@mapNotNull null
            if (startSec >= 0.0 && endSec > startSec + 1.0) {
                IntroRange(startMs = (startSec * 1000.0).toLong(), endMs = (endSec * 1000.0).toLong())
            } else {
                null
            }
        }.sortedBy { it.startMs }
    }

    private fun extractStreamList(root: JsonObject): List<StreamSource> {
        val arr = root["directStreams"].asArrayOrNull()
            ?: root["streams"].asArrayOrNull()
            ?: root["servers"].asArrayOrNull()
            ?: return emptyList()

        return arr.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val url = obj.str("url").orEmpty()
            if (url.isEmpty()) return@mapNotNull null
            StreamSource(
                label = obj.str("quality")
                    ?: obj.str("label")
                    ?: "تلقائي",
                url = url,
                kind = obj.str("type") ?: "mp4",
                server = obj.str("provider") ?: "cinemana"
            )
        }.distinctBy { it.url }.sortedByDescending { src -> qualityRank(src.label) }
    }

    private fun extractSubtitles(root: JsonObject): List<SubtitleTrack> {
        val arr = root["subtitles"].asArrayOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val url = obj.str("url").orEmpty()
            if (url.isEmpty()) return@mapNotNull null
            SubtitleTrack(
                url = url,
                lang = obj.str("lang") ?: "ar",
                label = obj.str("label") ?: "العربية"
            )
        }.distinctBy { it.url }.sortedBy { sub ->
            when (sub.lang.lowercase()) {
                "ar", "ara" -> 0
                "en", "eng" -> 1
                else -> 2
            }
        }
    }

    internal fun qualityRank(label: String): Int {
        val lower = label.lowercase()
        return when {
            "4k" in lower || "uhd" in lower || "2160" in lower -> 2160
            "2k" in lower || "qhd" in lower || "1440" in lower -> 1440
            "fhd" in lower || "1080" in lower -> 1080
            "hd" in lower && "720" in lower -> 720
            else -> Regex("\\d+").find(lower)?.value?.toIntOrNull() ?: 0
        }
    }

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArrayOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asPrimitiveOrNull(): JsonPrimitive? = this as? JsonPrimitive
    private fun JsonObject.str(key: String): String? =
        this[key].asPrimitiveOrNull()?.contentOrNull?.trim()
}
