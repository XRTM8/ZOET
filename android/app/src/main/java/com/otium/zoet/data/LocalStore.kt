package com.otium.zoet.data

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

@Serializable
data class ZoetBackup(
    val favourites: List<CatalogueItem> = emptyList(),
    val history: List<HistoryEntry> = emptyList()
)

private val Context.dataStore by preferencesDataStore(name = "zoet_store")

class LocalStore(private val context: Context) {
    private val db = ZoetDatabase.getInstance(context)
    private val dbMutex = Mutex()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true }
    private val preferredQualityKey = stringPreferencesKey("preferred_quality_v1")
    private val preferredResizeModeKey = intPreferencesKey("preferred_resize_mode_v1")
    private val subtitleSizeKey = intPreferencesKey("subtitle_size_v1")
    private val subtitlePositionKey = intPreferencesKey("subtitle_position_v1")
    private val recentSearchesKey = stringPreferencesKey("recent_searches_v1")

    private val _favourites = MutableStateFlow<List<CatalogueItem>>(emptyList())
    val favourites: Flow<List<CatalogueItem>> = _favourites.asStateFlow()

    private val _history = MutableStateFlow<List<HistoryEntry>>(emptyList())
    val history: Flow<List<HistoryEntry>> = _history.asStateFlow()

    private val _episodeProgress = MutableStateFlow<Map<String, Float>>(emptyMap())
    val episodeProgress: Flow<Map<String, Float>> = _episodeProgress.asStateFlow()

    private val safePrefsData = context.dataStore.data.catch { error ->
        if (error is IOException) {
            emit(emptyPreferences())
        } else {
            throw error
        }
    }

    init {
        ioScope.launch {
            runCatching {
                dbMutex.withLock {
                    _favourites.value = db.getFavourites()
                    _history.value = db.getHistory()
                    _episodeProgress.value = db.getEpisodeProgress()
                }
            }
        }
    }

    val preferredQuality: Flow<String?> = safePrefsData.map { prefs ->
        prefs[preferredQualityKey]
    }

    val preferredResizeMode: Flow<Int> = safePrefsData.map { prefs ->
        (prefs[preferredResizeModeKey] ?: 0).coerceIn(0, 2)
    }

    val subtitleSizePreset: Flow<Int> = safePrefsData.map { prefs ->
        (prefs[subtitleSizeKey] ?: 1).coerceIn(0, 2)
    }

    val subtitlePositionPreset: Flow<Int> = safePrefsData.map { prefs ->
        (prefs[subtitlePositionKey] ?: 0).coerceIn(0, 1)
    }

    private fun normalizeSearchKey(raw: String): String =
        raw.trim()
            .replace(Regex("[\\u064B-\\u065F\\u0670\\u0640]"), "")
            .replace(Regex("\\s+"), " ")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .lowercase()

    val recentSearches: Flow<List<String>> = safePrefsData.map { prefs ->
        val raw = prefs[recentSearchesKey] ?: return@map emptyList()
        val list = runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        list.map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinctBy { normalizeSearchKey(it) }
    }

    suspend fun toggleFavourite(item: CatalogueItem) = withContext(Dispatchers.IO) {
        if (item.url.isBlank()) return@withContext
        dbMutex.withLock {
            runCatching {
                db.toggleFavourite(item)
                _favourites.value = db.getFavourites()
            }
        }
    }

    suspend fun saveHistory(entry: HistoryEntry) = withContext(Dispatchers.IO) {
        if (entry.url.isBlank()) return@withContext
        val safeDuration = entry.durationMs.coerceAtLeast(0L)
        val safePos = if (safeDuration > 0L) {
            entry.positionMs.coerceIn(0L, safeDuration)
        } else {
            entry.positionMs.coerceAtLeast(0L)
        }
        val cleanEntry = entry.copy(
            episodeNumber = entry.episodeNumber.coerceAtLeast(0),
            positionMs = safePos,
            durationMs = safeDuration
        )
        dbMutex.withLock {
            runCatching {
                db.saveHistory(cleanEntry)
                _history.value = db.getHistory()
                _episodeProgress.value = db.getEpisodeProgress()
            }
        }
    }

    suspend fun removeHistory(url: String) = withContext(Dispatchers.IO) {
        if (url.isBlank()) return@withContext
        dbMutex.withLock {
            runCatching {
                db.removeHistory(url)
                _history.value = db.getHistory()
                _episodeProgress.value = db.getEpisodeProgress()
            }
        }
    }

    suspend fun clearAllHistory() = withContext(Dispatchers.IO) {
        dbMutex.withLock {
            runCatching {
                db.clearAllHistory()
                _history.value = emptyList()
                _episodeProgress.value = emptyMap()
            }
        }
    }

    private suspend inline fun safeEdit(
        crossinline transform: (androidx.datastore.preferences.core.MutablePreferences) -> Unit
    ) {
        try {
            context.dataStore.edit { prefs -> transform(prefs) }
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            // Keep app responsive if preferences storage is temporarily unavailable.
        }
    }

    suspend fun savePreferredQuality(quality: String) {
        val clean = quality.trim()
        if (clean.isEmpty()) return
        safeEdit { prefs ->
            prefs[preferredQualityKey] = clean
        }
    }

    suspend fun clearPreferredQuality() {
        safeEdit { prefs ->
            prefs.remove(preferredQualityKey)
        }
    }

    suspend fun savePreferredResizeMode(mode: Int) {
        safeEdit { prefs ->
            prefs[preferredResizeModeKey] = mode.coerceIn(0, 2)
        }
    }

    suspend fun saveSubtitleSizePreset(preset: Int) {
        safeEdit { prefs ->
            prefs[subtitleSizeKey] = preset.coerceIn(0, 2)
        }
    }

    suspend fun saveSubtitlePositionPreset(preset: Int) {
        safeEdit { prefs ->
            prefs[subtitlePositionKey] = preset.coerceIn(0, 1)
        }
    }

    suspend fun addSearchQuery(query: String) {
        val clean = query.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return
        val cleanKey = normalizeSearchKey(clean)
        safeEdit { prefs ->
            val current = prefs[recentSearchesKey]
                ?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
                .orEmpty()
                .map { it.trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotEmpty() && normalizeSearchKey(it) != cleanKey }
                .distinctBy { normalizeSearchKey(it) }
                .toMutableList()
            current.add(0, clean)
            prefs[recentSearchesKey] = json.encodeToString(current.take(MAX_RECENT_SEARCHES))
        }
    }

    suspend fun clearRecentSearches() {
        safeEdit { prefs ->
            prefs.remove(recentSearchesKey)
        }
    }

    suspend fun exportBackupJson(): String = withContext(Dispatchers.IO) {
        dbMutex.withLock {
            val backup = ZoetBackup(
                favourites = db.getFavourites(),
                history = db.getHistory(limit = 0)
            )
            json.encodeToString(backup)
        }
    }

    suspend fun importBackupJson(raw: String): Boolean = withContext(Dispatchers.IO) {
        if (raw.isBlank() || raw.length > MAX_BACKUP_CHARS) return@withContext false
        try {
            val backup = json.decodeFromString<ZoetBackup>(raw)
            val safeFavourites = backup.favourites.filter { it.url.isNotBlank() }
            val safeHistory = backup.history
                .filter { it.url.isNotBlank() }
                .map { entry ->
                    val safeDuration = entry.durationMs.coerceAtLeast(0L)
                    val safePos = if (safeDuration > 0L) {
                        entry.positionMs.coerceIn(0L, safeDuration)
                    } else {
                        entry.positionMs.coerceAtLeast(0L)
                    }
                    entry.copy(
                        episodeNumber = entry.episodeNumber.coerceAtLeast(0),
                        positionMs = safePos,
                        durationMs = safeDuration,
                        updatedAt = entry.updatedAt.coerceAtLeast(0L)
                    )
                }
            dbMutex.withLock {
                db.importBackup(safeFavourites, safeHistory)
                _favourites.value = db.getFavourites()
                _history.value = db.getHistory()
                _episodeProgress.value = db.getEpisodeProgress()
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            false
        }
    }

    private companion object {
        const val MAX_RECENT_SEARCHES = 6
        const val MAX_BACKUP_CHARS = 5 * 1024 * 1024
    }
}
