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

    fun saveHome(kind: String, items: List<CatalogueItem>) {
        if (items.isEmpty()) return
        runCatching {
            val safeKind = if (kind == "movies") "movies" else "series"
            File(dir, "home_$safeKind.json").writeText(json.encodeToString(items.take(60)))
        }
    }

    fun loadHome(kind: String): List<CatalogueItem> {
        val safeKind = if (kind == "movies") "movies" else "series"
        val file = File(dir, "home_$safeKind.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CatalogueItem>>(file.readText())
        }.getOrDefault(emptyList())
    }

    fun saveCategories(items: List<CategoryItem>) {
        if (items.isEmpty()) return
        runCatching {
            File(dir, "categories.json").writeText(json.encodeToString(items))
        }
    }

    fun loadCategories(): List<CategoryItem> {
        val file = File(dir, "categories.json")
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString<List<CategoryItem>>(file.readText())
        }.getOrDefault(emptyList())
    }

    fun saveDetail(url: String, detail: DetailData) {
        if (url.isBlank()) return
        runCatching {
            val file = File(detailsDir, "${sha256Key(url)}.json")
            file.writeText(json.encodeToString(detail))
            pruneOldDetails(maxFiles = 20)
        }
    }

    fun loadDetail(url: String): DetailData? {
        if (url.isBlank()) return null
        val file = File(detailsDir, "${sha256Key(url)}.json")
        if (!file.exists()) return null
        return runCatching {
            json.decodeFromString<DetailData>(file.readText())
        }.getOrNull()
    }

    private fun pruneOldDetails(maxFiles: Int) {
        val files = detailsDir.listFiles()?.sortedByDescending { it.lastModified() }.orEmpty()
        if (files.size > maxFiles) {
            files.drop(maxFiles).forEach { runCatching { it.delete() } }
        }
    }

    private fun sha256Key(raw: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(raw.toByteArray())
            .take(12)
            .joinToString("") { "%02x".format(it) }
}
