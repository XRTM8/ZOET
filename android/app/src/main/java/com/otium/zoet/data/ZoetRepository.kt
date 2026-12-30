package com.otium.zoet.data

import com.krmzi.app.RustApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.intOrNull
import java.io.IOException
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
                Result.success(withTimeout(REQUEST_TIMEOUT_MS) { block() })
            } catch (_: TimeoutCancellationException) {
                Result.failure(IOException("انتهت مهلة الاتصال بالمصدر"))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                Result.failure(IOException(friendlyErrorMessage(e), e))
            }
        }

    private fun encodeParam(value: String): String =
        URLEncoder.encode(value, StandardCharsets.UTF_8.name()).replace("+", "%20")

    suspend fun fetchHome(kind: String, page: Int, sort: String = "desc", genre: String = "all"): Result<CataloguePage> = safeNetworkCall {
        val safePage = page.coerceAtLeast(1)
        val base = if (kind == "movies") "/api/episodes" else "/api/series"
        val sortParam = encodeParam(sort.ifBlank { "desc" })
        val genrePart = if (genre.isNotBlank() && genre != "all") "&genre=${encodeParam(genre)}" else ""
        val endpoint = "$base?page=$safePage&sort=$sortParam$genrePart"
        val raw = RustApi.request(endpoint)
        parseCataloguePage(raw, kind, safePage)
    }

    suspend fun search(query: String, page: Int = 1): Result<CataloguePage> = safeNetworkCall {
        val trimmed = query.trim()
        val safePage = page.coerceAtLeast(1)
        if (trimmed.isEmpty()) {
            return@safeNetworkCall CataloguePage(items = emptyList(), page = safePage, hasNext = false)
        }
        val encoded = encodeParam(trimmed)
        val raw = RustApi.request("/api/search?q=$encoded&page=$safePage")
        parseCataloguePage(raw, "series", safePage)
    }

    suspend fun fetchDetail(url: String, kind: String): Result<DetailData> = safeNetworkCall {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) error("رابط العمل غير صالح")
        val encoded = encodeParam(trimmed)
        val endpoint = if (kind == "movies" || kind == "movie") {
            "/api/episode/detail?url=$encoded"
        } else {
            "/api/series/detail?url=$encoded"
        }
        val raw = RustApi.request(endpoint)
        parseDetail(raw)
    }

    /**
     * Strictly resolves an opposite-edition counterpart (dubbed <-> subbed/original) for series ONLY.
     * Returns null unless a verified match is found by exact imdbId OR exact cleaned title + year delta <= 1.
     */
    suspend fun findEditionCounterpart(item: CatalogueItem): CatalogueItem? {
        if (item.kind == "movies" || item.kind == "movie") return null
        val cleanQuery = cleanEditionTitle(item.title)
        if (cleanQuery.length < 2) return null
        val isItemDubbed = isDubbedItem(item)
        val candidates = safeNetworkCall {
            val encoded = encodeParam(cleanQuery)
            val raw = RustApi.request("/api/search/title?q=$encoded")
            parseCataloguePage(raw, "series", 1).items
        }.getOrNull().orEmpty()
        val itemYear = item.year.toIntOrNull()
        val itemImdb = item.imdbId.trim().lowercase()

        return candidates.firstOrNull { cand ->
            if (cand.url == item.url || cand.kind == "movies" || cand.kind == "movie") return@firstOrNull false
            if (isDubbedItem(cand) == isItemDubbed) return@firstOrNull false
            val candImdb = cand.imdbId.trim().lowercase()
            if (itemImdb.isNotEmpty() && candImdb.isNotEmpty()) {
                return@firstOrNull itemImdb == candImdb
            }
            if (cleanEditionTitle(cand.title) != cleanQuery) return@firstOrNull false
            val candYear = cand.year.toIntOrNull()
            if (itemYear != null && candYear != null && kotlin.math.abs(itemYear - candYear) > 1) {
                return@firstOrNull false
            }
            true
        }
    }

    private fun isDubbedItem(item: CatalogueItem): Boolean {
        val ed = item.edition.trim().lowercase()
        val lang = item.audioLang.trim().lowercase()
        val t = item.title.lowercase()
        return ed == "dubbed" || ed == "dub" ||
            lang == "ar" || lang == "arabic" ||
            t.contains("مدبلج") || t.contains("دبلجة") || t.contains("dubbed")
    }

    private fun cleanEditionTitle(raw: String): String {
        return raw.lowercase()
            .replace(Regex("(مدبلج|مترجم|دبلجة|dubbed|subbed|subtitled|original|مسلسل|الموسم\\s*\\S+|الحلقة\\s*\\S+)"), " ")
            .replace(Regex("[\\-–—·:()\\[\\]|/]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    suspend fun fetchCategories(): Result<List<CategoryItem>> = safeNetworkCall {
        val raw = RustApi.request("/api/categories")
        val root = json.parseToJsonElement(raw).asObjectOrNull() ?: return@safeNetworkCall emptyList()
        val err = root.str("error")
        if (!err.isNullOrEmpty()) error(err)
        root["categories"].asArrayOrNull()?.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val id = obj.str("id").orEmpty()
            val name = obj.str("name").orEmpty()
            if (id.isNotEmpty() && name.isNotEmpty()) CategoryItem(id = id, name = name) else null
        }.orEmpty().distinctBy { it.id }
    }

    suspend fun fetchEpisodeMedia(url: String, fresh: Boolean = false): Result<EpisodeMedia> = safeNetworkCall {
        val trimmed = url.trim()
        if (trimmed.isEmpty()) error("رابط الحلقة غير صالح")
        val encoded = encodeParam(trimmed)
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
        val trimmed = url.trim()
        if (trimmed.isEmpty()) return@safeNetworkCall emptyList()
        val encoded = encodeParam(trimmed)
        val raw = RustApi.request("/api/similar?url=$encoded")
        parseCataloguePage(raw, defaultKind, 1).items.filterNot { it.url == trimmed }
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
            val mediaType = obj.str("mediaType")?.lowercase()
            val resolvedKind = when (mediaType) {
                "movie" -> "movies"
                "series" -> "series"
                else -> defaultKind
            }
            val poster = listOf(obj.str("thumbnail"), obj.str("artwork"), obj.str("poster"))
                .firstOrNull { !it.isNullOrBlank() && isSafeHttpUrl(it) }
                .orEmpty()
            CatalogueItem(
                id = url,
                title = title,
                poster = poster,
                url = url,
                source = "cinemana",
                kind = resolvedKind,
                year = obj.str("year")?.takeUnless { it == "0" || it.equals("null", true) }.orEmpty(),
                rating = obj.str("rating")?.takeUnless { isInvalidRating(it) }.orEmpty(),
                genres = obj["genres"].asArrayOrNull()
                    ?.mapNotNull { it.asPrimitiveOrNull()?.contentOrNull?.trim() }
                    ?.filter { it.isNotEmpty() }
                    ?.distinct()
                    .orEmpty(),
                edition = obj.str("edition").orEmpty(),
                imdbId = obj.str("imdbId").orEmpty(),
                audioLang = obj.str("audioLang").orEmpty()
            )
        }.distinctBy { it.url }

        val page = (root["page"].asPrimitiveOrNull()?.intOrNull ?: requestedPage).coerceAtLeast(1)
        val rawHasNext = root["hasNext"].asPrimitiveOrNull()?.booleanOrNull ?: false
        val rawNextPage = root["nextPage"].asPrimitiveOrNull()?.intOrNull
        val validNextPage = rawNextPage?.takeIf { it > page }
        val hasNext = rawHasNext && items.isNotEmpty() && (rawNextPage == null || validNextPage != null)
        return CataloguePage(
            items = items,
            page = page,
            hasNext = hasNext,
            nextPage = if (hasNext) validNextPage else null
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
            val seasonNum = (obj.str("season")?.toIntOrNull()
                ?: obj["season"].asPrimitiveOrNull()?.intOrNull
                ?: 1).coerceAtLeast(0)
            val poster = listOf(obj.str("artwork"), obj.str("thumbnail"))
                .firstOrNull { !it.isNullOrBlank() && isSafeHttpUrl(it) }
                .orEmpty()
            EpisodeItem(
                number = epNum.coerceAtLeast(0),
                season = seasonNum,
                title = obj.str("title")?.takeIf { it.isNotBlank() } ?: "الحلقة $epNum",
                url = url,
                poster = poster
            )
        }.orEmpty()
            .distinctBy { it.url }
            .sortedWith(compareBy({ it.season }, { it.number }, { it.url }))

        val genres = root["genres"].asArrayOrNull()
            ?.mapNotNull { it.asPrimitiveOrNull()?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            .orEmpty()

        val actors = root["actors"].asArrayOrNull()
            ?.mapNotNull { it.asPrimitiveOrNull()?.contentOrNull?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.distinct()
            ?.take(6)
            .orEmpty()

        val poster = listOf(root.str("poster"), root.str("artwork"))
            .firstOrNull { !it.isNullOrBlank() && isSafeHttpUrl(it) }
            .orEmpty()

        return DetailData(
            title = root.str("title").orEmpty(),
            poster = poster,
            description = root.str("story")
                ?: root.str("description").orEmpty(),
            year = root.str("year")?.takeUnless { it == "0" || it.equals("null", true) }.orEmpty(),
            rating = root.str("rating")?.takeUnless { isInvalidRating(it) }.orEmpty(),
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
        val parsed = arr.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val startSec = obj["start"].asPrimitiveOrNull()?.doubleOrNull
                ?: obj.str("start")?.toDoubleOrNull()
                ?: return@mapNotNull null
            val endSec = obj["end"].asPrimitiveOrNull()?.doubleOrNull
                ?: obj.str("end")?.toDoubleOrNull()
                ?: return@mapNotNull null
            val durationSec = endSec - startSec
            if (startSec.isFinite() && endSec.isFinite() &&
                startSec >= 0.0 && durationSec > 1.0 && durationSec <= MAX_INTRO_DURATION_SEC
            ) {
                IntroRange(startMs = (startSec * 1000.0).toLong(), endMs = (endSec * 1000.0).toLong())
            } else {
                null
            }
        }.sortedWith(compareBy({ it.startMs }, { it.endMs }))

        if (parsed.size <= 1) return parsed
        val merged = mutableListOf<IntroRange>()
        for (range in parsed) {
            val last = merged.lastOrNull()
            if (last != null && range.startMs <= last.endMs) {
                merged[merged.lastIndex] = last.copy(endMs = maxOf(last.endMs, range.endMs))
            } else {
                merged.add(range)
            }
        }
        return merged
    }

    private fun extractStreamList(root: JsonObject): List<StreamSource> {
        val arr = root["directStreams"].asArrayOrNull()
            ?: root["streams"].asArrayOrNull()
            ?: root["servers"].asArrayOrNull()
            ?: return emptyList()

        return arr.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val url = obj.str("url").orEmpty()
            if (!isSafeHttpUrl(url)) return@mapNotNull null
            val declaredKind = obj.str("type")?.lowercase().orEmpty()
            val resolvedKind = when {
                declaredKind.isNotEmpty() -> declaredKind
                url.substringBefore('?').substringBefore('#').endsWith(".m3u8", ignoreCase = true) -> "hls"
                else -> "mp4"
            }
            StreamSource(
                label = obj.str("quality")?.takeIf { it.isNotBlank() }
                    ?: obj.str("label")?.takeIf { it.isNotBlank() }
                    ?: "تلقائي",
                url = url,
                kind = resolvedKind,
                server = obj.str("provider")?.takeIf { it.isNotBlank() } ?: "cinemana"
            )
        }.distinctBy { it.url }
            .sortedWith(compareByDescending<StreamSource> { qualityRank(it.label) })
    }

    private fun extractSubtitles(root: JsonObject): List<SubtitleTrack> {
        val arr = root["subtitles"].asArrayOrNull() ?: return emptyList()
        return arr.mapNotNull { el ->
            val obj = el.asObjectOrNull() ?: return@mapNotNull null
            val url = obj.str("url").orEmpty()
            if (!isSafeHttpUrl(url)) return@mapNotNull null
            val lang = obj.str("lang")?.takeIf { it.isNotBlank() } ?: "ar"
            val label = obj.str("label")?.takeIf { it.isNotBlank() } ?: "العربية"
            SubtitleTrack(url = url, lang = lang, label = label)
        }.distinctBy { it.url }
            .sortedBy { sub -> subtitleLanguageRank(sub.lang) }
    }

    internal fun qualityRank(label: String): Int {
        val lower = label.lowercase()
        return when {
            "4k" in lower || "uhd" in lower || "2160" in lower -> 2160
            "2k" in lower || "qhd" in lower || "1440" in lower -> 1440
            "fhd" in lower || "1080" in lower -> 1080
            "hd" in lower && "720" in lower -> 720
            "sd" in lower && "480" in lower -> 480
            else -> Regex("\\d{3,4}").find(lower)?.value?.toIntOrNull()
                ?: if ("hd" in lower) 720 else if ("sd" in lower) 480 else 0
        }
    }

    internal fun friendlyErrorMessage(throwable: Throwable): String {
        val msg = throwable.message?.trim().orEmpty()
        if (msg.isNotEmpty() && containsArabic(msg) && msg.length <= 160) {
            return msg
        }
        val lower = msg.lowercase()
        return when {
            throwable is TimeoutCancellationException || "timed out" in lower || "timeout" in lower ->
                "انتهت مهلة الاتصال بالمصدر"
            throwable is SerializationException || "json" in lower || "unexpected" in lower ->
                "استجابة غير صالحة من المصدر"
            httpForbiddenRegex.containsMatchIn(lower) || "forbidden" in lower ->
                "تم رفض الوصول أو انتهت صلاحية الرابط"
            httpNotFoundRegex.containsMatchIn(lower) || "not found" in lower ->
                "المحتوى غير متوفر حالياً"
            httpRateLimitRegex.containsMatchIn(lower) || "rate limit" in lower || "too many" in lower ->
                "طلبات كثيرة جداً، حاول بعد لحظات"
            httpServerErrorRegex.containsMatchIn(lower) ->
                "المصدر غير متاح مؤقتاً، حاول لاحقاً"
            "unknown host" in lower || "dns" in lower || "connect" in lower || "network" in lower || "socket" in lower ->
                "تعذر الاتصال بالشبكة، تحقق من الإنترنت"
            throwable is UnsatisfiedLinkError ->
                "تعذر تحميل محرك التشغيل"
            else -> "تعذر الاتصال بالمصدر، حاول مرة أخرى"
        }
    }

    private fun subtitleLanguageRank(lang: String): Int {
        val base = lang.lowercase().substringBefore('-').substringBefore('_')
        return when (base) {
            "ar", "ara", "arabic" -> 0
            "en", "eng", "english" -> 1
            else -> 2
        }
    }

    private fun isSafeHttpUrl(url: String): Boolean =
        url.startsWith("https://", ignoreCase = true) || url.startsWith("http://", ignoreCase = true)

    private fun isInvalidRating(rating: String): Boolean =
        rating == "0" || rating == "0.0" || rating == "0.00" ||
            rating.equals("null", ignoreCase = true) || rating.equals("n/a", ignoreCase = true)

    private fun containsArabic(text: String): Boolean =
        text.any { it in '\u0600'..'\u06FF' || it in '\u0750'..'\u077F' || it in '\u08A0'..'\u08FF' }

    private fun JsonElement?.asObjectOrNull(): JsonObject? = this as? JsonObject
    private fun JsonElement?.asArrayOrNull(): JsonArray? = this as? JsonArray
    private fun JsonElement?.asPrimitiveOrNull(): JsonPrimitive? = this as? JsonPrimitive
    private fun JsonObject.str(key: String): String? =
        this[key].asPrimitiveOrNull()?.contentOrNull?.trim()

    private companion object {
        const val REQUEST_TIMEOUT_MS = 15_000L
        const val MAX_INTRO_DURATION_SEC = 600.0
        val httpForbiddenRegex = Regex("""\b(?:403|410)\b""")
        val httpNotFoundRegex = Regex("""\b404\b""")
        val httpRateLimitRegex = Regex("""\b429\b""")
        val httpServerErrorRegex = Regex("""\b(?:500|502|503|504)\b""")
    }
}
