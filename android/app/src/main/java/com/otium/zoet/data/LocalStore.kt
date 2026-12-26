package com.otium.zoet.data

import android.content.Context
import androidx.datastore.preferences.core.edit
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
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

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

    init {
        ioScope.launch {
            dbMutex.withLock {
                _favourites.value = db.getFavourites()
                _history.value = db.getHistory()
                _episodeProgress.value = db.getEpisodeProgress()
            }
        }
    }

    val preferredQuality: Flow<String?> = context.dataStore.data.map { prefs ->
        prefs[preferredQualityKey]
    }

    val preferredResizeMode: Flow<Int> = context.dataStore.data.map { prefs ->
        (prefs[preferredResizeModeKey] ?: 0).coerceIn(0, 2)
    }

    val subtitleSizePreset: Flow<Int> = context.dataStore.data.map { prefs ->
        (prefs[subtitleSizeKey] ?: 1).coerceIn(0, 2)
    }

    val subtitlePositionPreset: Flow<Int> = context.dataStore.data.map { prefs ->
        (prefs[subtitlePositionKey] ?: 0).coerceIn(0, 1)
    }

    private fun normalizeSearchKey(raw: String): String =
        raw.trim()
            .replace(Regex("\\s+"), " ")
            .replace('أ', 'ا')
            .replace('إ', 'ا')
            .replace('آ', 'ا')
            .replace('ة', 'ه')
            .replace('ى', 'ي')
            .lowercase()

    val recentSearches: Flow<List<String>> = context.dataStore.data.map { prefs ->
        val raw = prefs[recentSearchesKey] ?: return@map emptyList()
        val list = runCatching { json.decodeFromString<List<String>>(raw) }.getOrDefault(emptyList())
        list.map { it.trim().replace(Regex("\\s+"), " ") }
            .filter { it.isNotEmpty() }
            .distinctBy { normalizeSearchKey(it) }
    }

    suspend fun toggleFavourite(item: CatalogueItem) = withContext(Dispatchers.IO) {
        dbMutex.withLock {
            db.toggleFavourite(item)
            _favourites.value = db.getFavourites()
        }
    }

    suspend fun saveHistory(entry: HistoryEntry) = withContext(Dispatchers.IO) {
        dbMutex.withLock {
            db.saveHistory(entry)
            _history.value = db.getHistory()
            _episodeProgress.value = db.getEpisodeProgress()
        }
    }

    suspend fun removeHistory(url: String) = withContext(Dispatchers.IO) {
        dbMutex.withLock {
            db.removeHistory(url)
            _history.value = db.getHistory()
        }
    }

    suspend fun clearAllHistory() = withContext(Dispatchers.IO) {
        dbMutex.withLock {
            db.clearAllHistory()
            _history.value = emptyList()
            _episodeProgress.value = emptyMap()
        }
    }

    suspend fun savePreferredQuality(quality: String) {
        context.dataStore.edit { prefs ->
            prefs[preferredQualityKey] = quality
        }
    }

    suspend fun clearPreferredQuality() {
        context.dataStore.edit { prefs ->
            prefs.remove(preferredQualityKey)
        }
    }

    suspend fun savePreferredResizeMode(mode: Int) {
        context.dataStore.edit { prefs ->
            prefs[preferredResizeModeKey] = mode.coerceIn(0, 2)
        }
    }

    suspend fun saveSubtitleSizePreset(preset: Int) {
        context.dataStore.edit { prefs ->
            prefs[subtitleSizeKey] = preset.coerceIn(0, 2)
        }
    }

    suspend fun saveSubtitlePositionPreset(preset: Int) {
        context.dataStore.edit { prefs ->
            prefs[subtitlePositionKey] = preset.coerceIn(0, 1)
        }
    }

    suspend fun addSearchQuery(query: String) {
        val clean = query.trim().replace(Regex("\\s+"), " ")
        if (clean.isEmpty()) return
        val cleanKey = normalizeSearchKey(clean)
        context.dataStore.edit { prefs ->
            val current = prefs[recentSearchesKey]
                ?.let { runCatching { json.decodeFromString<List<String>>(it) }.getOrNull() }
                .orEmpty()
                .map { it.trim().replace(Regex("\\s+"), " ") }
                .filter { it.isNotEmpty() && normalizeSearchKey(it) != cleanKey }
                .distinctBy { normalizeSearchKey(it) }
                .toMutableList()
            current.add(0, clean)
            prefs[recentSearchesKey] = json.encodeToString(current.take(6))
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
        try {
            val backup = json.decodeFromString<ZoetBackup>(raw)
            dbMutex.withLock {
                db.importBackup(backup.favourites, backup.history)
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
}
