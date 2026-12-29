package com.otium.zoet.data

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper

class ZoetDatabase private constructor(context: Context) :
    SQLiteOpenHelper(context.applicationContext, "zoet.db", null, 3) {

    companion object {
        @Volatile
        private var instance: ZoetDatabase? = null

        fun getInstance(context: Context): ZoetDatabase {
            return instance ?: synchronized(this) {
                instance ?: ZoetDatabase(context.applicationContext).also { instance = it }
            }
        }
    }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        runCatching { db.enableWriteAheadLogging() }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS favourites (
                url TEXT PRIMARY KEY,
                id TEXT NOT NULL,
                title TEXT NOT NULL,
                poster TEXT NOT NULL,
                source TEXT NOT NULL,
                kind TEXT NOT NULL,
                year TEXT NOT NULL,
                rating TEXT NOT NULL DEFAULT '',
                added_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS history (
                url TEXT PRIMARY KEY,
                id TEXT NOT NULL,
                title TEXT NOT NULL,
                poster TEXT NOT NULL,
                kind TEXT NOT NULL,
                episode_number INTEGER NOT NULL,
                episode_title TEXT NOT NULL,
                episode_url TEXT NOT NULL,
                position_ms INTEGER NOT NULL,
                duration_ms INTEGER NOT NULL,
                updated_at INTEGER NOT NULL
            )
            """.trimIndent()
        )
        db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS episode_progress (
                episode_url TEXT PRIMARY KEY,
                ratio REAL NOT NULL
            )
            """.trimIndent()
        )
        createIndices(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        if (oldVersion < 2 && !hasColumn(db, "favourites", "rating")) {
            db.execSQL("ALTER TABLE favourites ADD COLUMN rating TEXT NOT NULL DEFAULT ''")
        }
        if (oldVersion < 3) {
            createIndices(db)
        }
    }

    private fun createIndices(db: SQLiteDatabase) {
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_favourites_added_at ON favourites(added_at DESC)")
        db.execSQL("CREATE INDEX IF NOT EXISTS idx_history_updated_at ON history(updated_at DESC)")
    }

    private fun hasColumn(db: SQLiteDatabase, table: String, column: String): Boolean {
        db.rawQuery("PRAGMA table_info($table)", null).use { c ->
            val nameIdx = c.getColumnIndex("name")
            while (c.moveToNext()) {
                if (nameIdx >= 0 && c.getString(nameIdx) == column) return true
            }
        }
        return false
    }

    fun getFavourites(): List<CatalogueItem> {
        val list = mutableListOf<CatalogueItem>()
        readableDatabase.rawQuery(
            "SELECT url, id, title, poster, source, kind, year, rating FROM favourites ORDER BY added_at DESC",
            null
        ).use { c ->
            while (c.moveToNext()) {
                val url = c.safeString(0)
                if (url.isBlank()) continue
                list.add(
                    CatalogueItem(
                        url = url,
                        id = c.safeString(1).ifBlank { url },
                        title = c.safeString(2),
                        poster = c.safeString(3),
                        source = c.safeString(4),
                        kind = c.safeString(5).ifBlank { "series" },
                        year = c.safeString(6),
                        rating = c.safeString(7)
                    )
                )
            }
        }
        return list
    }

    fun toggleFavourite(item: CatalogueItem) {
        if (item.url.isBlank()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val exists = db.rawQuery("SELECT 1 FROM favourites WHERE url = ?", arrayOf(item.url)).use { it.moveToFirst() }
            if (exists) {
                db.delete("favourites", "url = ?", arrayOf(item.url))
            } else {
                db.insertWithOnConflict("favourites", null, favouriteValues(item), SQLiteDatabase.CONFLICT_REPLACE)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun favouriteValues(item: CatalogueItem): ContentValues = ContentValues().apply {
        put("url", item.url)
        put("id", item.id)
        put("title", item.title)
        put("poster", item.poster)
        put("source", item.source)
        put("kind", item.kind)
        put("year", item.year)
        put("rating", item.rating)
        put("added_at", System.currentTimeMillis())
    }

    fun getHistory(limit: Int = 60): List<HistoryEntry> {
        val list = mutableListOf<HistoryEntry>()
        val safeLimit = limit.coerceAtLeast(0)
        val sql = if (safeLimit > 0) {
            "SELECT url, id, title, poster, kind, episode_number, episode_title, episode_url, position_ms, duration_ms, updated_at FROM history ORDER BY updated_at DESC LIMIT ?"
        } else {
            "SELECT url, id, title, poster, kind, episode_number, episode_title, episode_url, position_ms, duration_ms, updated_at FROM history ORDER BY updated_at DESC"
        }
        val args = if (safeLimit > 0) arrayOf(safeLimit.toString()) else null
        readableDatabase.rawQuery(sql, args).use { c ->
            while (c.moveToNext()) {
                val url = c.safeString(0)
                if (url.isBlank()) continue
                val durationMs = c.getLong(9).coerceAtLeast(0L)
                val rawPos = c.getLong(8).coerceAtLeast(0L)
                val positionMs = if (durationMs > 0L) rawPos.coerceAtMost(durationMs) else rawPos
                list.add(
                    HistoryEntry(
                        url = url,
                        id = c.safeString(1).ifBlank { url },
                        title = c.safeString(2),
                        poster = c.safeString(3),
                        kind = c.safeString(4).ifBlank { "series" },
                        episodeNumber = c.getInt(5).coerceAtLeast(0),
                        episodeTitle = c.safeString(6),
                        episodeUrl = c.safeString(7),
                        positionMs = positionMs,
                        durationMs = durationMs,
                        updatedAt = c.getLong(10).coerceAtLeast(0L)
                    )
                )
            }
        }
        return list
    }

    fun saveHistory(entry: HistoryEntry, preserveTimestamp: Boolean = false) {
        if (entry.url.isBlank()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            saveHistoryInternal(db, entry, preserveTimestamp)
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    private fun saveHistoryInternal(
        db: SQLiteDatabase,
        entry: HistoryEntry,
        preserveTimestamp: Boolean
    ) {
        if (entry.url.isBlank()) return
        val timestamp = if (preserveTimestamp && entry.updatedAt > 0L) {
            entry.updatedAt
        } else {
            System.currentTimeMillis()
        }
        val safeDuration = entry.durationMs.coerceAtLeast(0L)
        val safePosition = if (safeDuration > 0L) {
            entry.positionMs.coerceIn(0L, safeDuration)
        } else {
            entry.positionMs.coerceAtLeast(0L)
        }
        val cv = ContentValues().apply {
            put("url", entry.url)
            put("id", entry.id.ifBlank { entry.url })
            put("title", entry.title)
            put("poster", entry.poster)
            put("kind", entry.kind.ifBlank { "series" })
            put("episode_number", entry.episodeNumber.coerceAtLeast(0))
            put("episode_title", entry.episodeTitle)
            put("episode_url", entry.episodeUrl)
            put("position_ms", safePosition)
            put("duration_ms", safeDuration)
            put("updated_at", timestamp)
        }
        db.insertWithOnConflict("history", null, cv, SQLiteDatabase.CONFLICT_REPLACE)

        if (entry.episodeUrl.isNotBlank() && safeDuration > 0L) {
            val ratio = (safePosition.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
            val pcv = ContentValues().apply {
                put("episode_url", entry.episodeUrl)
                put("ratio", if (ratio.isFinite()) ratio else 0f)
            }
            db.insertWithOnConflict("episode_progress", null, pcv, SQLiteDatabase.CONFLICT_REPLACE)
        }
    }

    fun importBackup(favourites: List<CatalogueItem>, history: List<HistoryEntry>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            favourites.asReversed().forEach { item ->
                if (item.url.isNotBlank()) {
                    db.insertWithOnConflict("favourites", null, favouriteValues(item), SQLiteDatabase.CONFLICT_IGNORE)
                }
            }
            history.asReversed().forEach { entry ->
                if (entry.url.isNotBlank()) {
                    saveHistoryInternal(db, entry, preserveTimestamp = true)
                }
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        runCatching { db.execSQL("PRAGMA optimize") }
    }

    fun removeHistory(url: String) {
        if (url.isBlank()) return
        writableDatabase.delete("history", "url = ?", arrayOf(url))
    }

    fun clearAllHistory() {
        val db = writableDatabase
        db.beginTransaction()
        try {
            db.execSQL("DELETE FROM history")
            db.execSQL("DELETE FROM episode_progress")
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        runCatching { db.execSQL("PRAGMA optimize") }
    }

    fun getEpisodeProgress(): Map<String, Float> {
        val map = mutableMapOf<String, Float>()
        readableDatabase.rawQuery("SELECT episode_url, ratio FROM episode_progress", null).use { c ->
            while (c.moveToNext()) {
                val url = c.safeString(0)
                if (url.isBlank()) continue
                val ratio = c.getFloat(1)
                map[url] = if (ratio.isFinite()) ratio.coerceIn(0f, 1f) else 0f
            }
        }
        return map
    }

    private fun android.database.Cursor.safeString(columnIndex: Int): String =
        if (isNull(columnIndex)) "" else getString(columnIndex).orEmpty()
}
