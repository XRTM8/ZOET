package com.otium.zoet.data

import android.content.Context
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.File
import java.security.MessageDigest

class OfflineCache(context: Context) {
    private val dir = File(context.applicationContext.filesDir, "offline_cache").apply { mkdirs() }
    private val detailsDir = File(dir, "details").apply { mkdirs() }
    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private val homeMemCache = mutableMapOf<String, List<CatalogueItem>>()
    private var categoriesMemCache: List<CategoryItem>? = null
    private val detailMemCache = object : LinkedHashMap<String, DetailData>(MAX_MEM_DETAILS, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, DetailData>?): Boolean =
            size > MAX_MEM_DETAILS
    }

    fun saveHome(kind: String, items: List<CatalogueItem>) {
        if (items.isEmpty()) return
        val safeKind = if (kind == "movies") "movies" else "series"
        val trimmed = items.distinctBy { it.url }.take(MAX_HOME_ITEMS)
        synchronized(lock) {
            homeMemCache[safeKind] = trimmed
            runCatching {
                writeAtomic(File(dir, "home_$safeKind.json"), json.encodeToString(trimmed))
            }
        }
    }

    fun loadHome(kind: String): List<CatalogueItem> {
        val safeKind = if (kind == "movies") "movies" else "series"
        synchronized(lock) {
            homeMemCache[safeKind]?.let { if (it.isNotEmpty()) return it }
            val file = File(dir, "home_$safeKind.json")
            if (!file.exists()) return emptyList()
            val loaded = runCatching {
                json.decodeFromString<List<CatalogueItem>>(file.readText(Charsets.UTF_8))
            }.getOrElse {
                runCatching { file.delete() }
                emptyList()
            }
            if (loaded.isNotEmpty()) homeMemCache[safeKind] = loaded
            return loaded
        }
    }

    fun saveCategories(items: List<CategoryItem>) {
        if (items.isEmpty()) return
        val trimmed = items.distinctBy { it.id }.take(MAX_CATEGORIES)
        synchronized(lock) {
            categoriesMemCache = trimmed
            runCatching {
                writeAtomic(File(dir, "categories.json"), json.encodeToString(trimmed))
            }
        }
    }

    fun loadCategories(): List<CategoryItem> = synchronized(lock) {
        categoriesMemCache?.let { if (it.isNotEmpty()) return it }
        val file = File(dir, "categories.json")
        if (!file.exists()) return emptyList()
        val loaded = runCatching {
            json.decodeFromString<List<CategoryItem>>(file.readText(Charsets.UTF_8))
        }.getOrElse {
            runCatching { file.delete() }
            emptyList()
        }
        if (loaded.isNotEmpty()) categoriesMemCache = loaded
        loaded
    }

    fun saveDetail(url: String, detail: DetailData) {
        if (url.isBlank()) return
        val key = sha256Key(url)
        synchronized(lock) {
            detailMemCache[key] = detail
            runCatching {
                val file = File(detailsDir, "$key.json")
                writeAtomic(file, json.encodeToString(detail))
                pruneOldDetails(maxFiles = MAX_DETAIL_FILES, maxBytes = MAX_DETAIL_CACHE_BYTES)
            }
        }
    }

    fun loadDetail(url: String): DetailData? {
        if (url.isBlank()) return null
        val key = sha256Key(url)
        synchronized(lock) {
            detailMemCache[key]?.let { return it }
            val file = File(detailsDir, "$key.json")
            if (!file.exists()) return null
            val loaded = runCatching {
                json.decodeFromString<DetailData>(file.readText(Charsets.UTF_8))
            }.getOrElse {
                runCatching { file.delete() }
                null
            }
            if (loaded != null) detailMemCache[key] = loaded
            return loaded
        }
    }

    private fun pruneOldDetails(maxFiles: Int, maxBytes: Long) {
        val allFiles = detailsDir.listFiles().orEmpty()
        allFiles.filter { it.name.endsWith(".tmp") }.forEach { runCatching { it.delete() } }
        val jsonFiles = allFiles
            .filter { it.isFile && it.name.endsWith(".json") }
            .sortedByDescending { it.lastModified() }
        var totalBytes = 0L
        jsonFiles.forEachIndexed { index, file ->
            val size = file.length()
            if (index >= maxFiles || totalBytes + size > maxBytes) {
                runCatching { file.delete() }
            } else {
                totalBytes += size
            }
        }
    }

    private fun writeAtomic(target: File, content: String) {
        target.parentFile?.mkdirs()
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }

    private fun sha256Key(raw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray(Charsets.UTF_8))
            .take(12)
            .joinToString("") { "%02x".format(it) }

    private companion object {
        const val MAX_HOME_ITEMS = 60
        const val MAX_CATEGORIES = 100
        const val MAX_MEM_DETAILS = 8
        const val MAX_DETAIL_FILES = 20
        const val MAX_DETAIL_CACHE_BYTES = 4L * 1024L * 1024L
    }
}
