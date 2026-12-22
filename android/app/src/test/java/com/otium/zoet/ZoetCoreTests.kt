package com.otium.zoet

import com.otium.zoet.data.CrashLog
import com.otium.zoet.data.UpdateChecker
import com.otium.zoet.data.ZoetRepository
import com.otium.zoet.ui.player.PlaybackRecovery
import com.otium.zoet.ui.player.SubtitleController
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ZoetCoreTests {

    @Test
    fun `version comparison handles patch and minor bumps`() {
        assertTrue(UpdateChecker.isNewerVersion("1.3.0", "1.2.4"))
        assertTrue(UpdateChecker.isNewerVersion("1.2.5", "1.2.4"))
        assertFalse(UpdateChecker.isNewerVersion("1.2.4", "1.2.4"))
        assertFalse(UpdateChecker.isNewerVersion("1.2.3", "1.2.4"))
    }

    @Test
    fun `cinemana series catalogue parsing maps artwork, rating, and url`() {
        val raw = """
            {
              "page": 1,
              "hasNext": true,
              "series": [
                {
                  "url": "cinemana:1310480",
                  "title": "الخليفة",
                  "artwork": "https://cdn.example.com/poster.jpg",
                  "mediaType": "series",
                  "year": "2025",
                  "rating": "7.4"
                }
              ]
            }
        """.trimIndent()

        val page = ZoetRepository().parseCataloguePage(raw, "series", 1)
        assertTrue(page.hasNext)
        assertEquals(1, page.items.size)
        assertEquals("cinemana:1310480", page.items[0].url)
        assertEquals("https://cdn.example.com/poster.jpg", page.items[0].poster)
        assertEquals("7.4", page.items[0].rating)
    }

    @Test
    fun `cinemana movies catalogue parsing handles episodes key`() {
        val raw = """
            {
              "page": 1,
              "hasNext": false,
              "episodes": [
                {
                  "url": "cinemana:999",
                  "title": "فيلم تجريبي",
                  "thumbnail": "https://cdn.example.com/movie.jpg",
                  "mediaType": "movie",
                  "year": "2024",
                  "rating": "0"
                }
              ]
            }
        """.trimIndent()

        val page = ZoetRepository().parseCataloguePage(raw, "movies", 1)
        assertFalse(page.hasNext)
        assertEquals(1, page.items.size)
        assertEquals("movies", page.items[0].kind)
        assertEquals("", page.items[0].rating)
    }

    @Test(expected = IllegalStateException::class)
    fun `repository throws on upstream error json`() {
        ZoetRepository().parseCataloguePage("""{"error":"Unknown endpoint"}""", "series", 1)
    }

    @Test
    fun `cinemana detail sorts episodes, qualities, and extracts subtitles`() {
        val raw = """
            {
              "title": "تحت الارض",
              "rating": "8.5",
              "episodes": [
                {"url": "cinemana:20", "episodeNum": "1", "season": "2", "title": "الحلقة 1"},
                {"url": "cinemana:10", "episodeNum": "10", "season": "1", "title": "الحلقة 10"},
                {"url": "cinemana:2", "episodeNum": "2", "season": "1", "title": "الحلقة 2"}
              ],
              "directStreams": [
                {"quality": "360p", "url": "https://cdn.example.com/360.mp4"},
                {"quality": "1080p", "url": "https://cdn.example.com/1080.mp4"},
                {"quality": "720p", "url": "https://cdn.example.com/720.mp4"}
              ],
              "subtitles": [
                {"url": "https://cdn.example.com/ar.vtt", "lang": "ar", "label": "العربية"}
              ]
            }
        """.trimIndent()

        val detail = ZoetRepository().parseDetail(raw)
        assertEquals(listOf(1, 1, 2), detail.episodes.map { it.season })
        assertEquals(listOf(2, 10, 1), detail.episodes.map { it.number })
        assertEquals(listOf("1080p", "720p", "360p"), detail.streams.map { it.label })
        assertEquals(1, detail.subtitles.size)
        assertEquals("العربية", detail.subtitles[0].label)
    }

    @Test
    fun `version comparison handles prerelease tags`() {
        assertTrue(UpdateChecker.isNewerVersion("1.3.1-beta1", "1.3.0"))
        assertTrue(UpdateChecker.isNewerVersion("1.3.6", "1.3.6-rc1"))
        assertFalse(UpdateChecker.isNewerVersion("1.3.6-rc1", "1.3.6"))
    }

    @Test
    fun `trusted download url allows only github https hosts`() {
        assertTrue(UpdateChecker.isTrustedDownloadUrl("https://github.com/XRTM8/ZOETX/releases/download/v1.3.6/app.apk"))
        assertTrue(UpdateChecker.isTrustedDownloadUrl("https://objects.githubusercontent.com/some/path.apk"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("http://github.com/XRTM8/ZOETX/releases/download/v1.3.6/app.apk"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://evil.example.com/app.apk"))
    }

    @Test
    fun `4k and uhd streams sort above 1080p`() {
        val raw = """
            {
              "title": "فيلم 4K",
              "directStreams": [
                {"quality": "720p", "url": "https://cdn.example.com/720.mp4"},
                {"quality": "4K", "url": "https://cdn.example.com/4k.mp4"},
                {"quality": "1080p", "url": "https://cdn.example.com/1080.mp4"}
              ]
            }
        """.trimIndent()
        val detail = ZoetRepository().parseDetail(raw)
        assertEquals(listOf("4K", "1080p", "720p"), detail.streams.map { it.label })
    }

    @Test
    fun `catalogue parsing skips malformed entries and preserves series mediaType`() {
        val raw = """
            {
              "page": 1,
              "hasNext": false,
              "results": [
                null,
                "invalid",
                {"url": "cinemana:10", "title": "مسلسل", "mediaType": "series"}
              ]
            }
        """.trimIndent()
        val page = ZoetRepository().parseCataloguePage(raw, "movies", 1)
        assertEquals(1, page.items.size)
        assertEquals("series", page.items[0].kind)
    }

    @Test
    fun `sha256 digest parser validates prefixed and rejects malformed hashes`() {
        val valid = "a".repeat(64)
        assertEquals(valid, UpdateChecker.parseSha256Digest("sha256:$valid"))
        assertEquals(valid, UpdateChecker.parseSha256Digest("SHA256:${valid.uppercase()}"))
        assertEquals(valid, UpdateChecker.parseSha256Digest(valid))
        assertEquals("", UpdateChecker.parseSha256Digest("sha256:short"))
        assertEquals("", UpdateChecker.parseSha256Digest("z".repeat(64)))
        assertEquals("", UpdateChecker.parseSha256Digest(null))
    }

    @Test
    fun `crash log header includes form factor, api, abi, and device`() {
        val header = CrashLog.buildHeader(
            versionName = "4.1.2",
            versionCode = 50,
            time = "2026-12-22 09:00:00",
            threadName = "main",
            sdkInt = 30,
            abi = "armeabi-v7a",
            device = "Xiaomi MiTV",
            isTv = true
        )
        assertTrue(header.contains("ZOET 4.1.2 (50)"))
        assertTrue(header.contains("| TV |"))
        assertTrue(header.contains("API 30"))
        assertTrue(header.contains("armeabi-v7a"))
        assertTrue(header.contains("Xiaomi MiTV"))
        assertTrue(header.endsWith("\n"))
    }

    @Test
    fun `trusted download url rejects spoofed github suffix and empty urls`() {
        assertFalse(UpdateChecker.isTrustedDownloadUrl(""))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://notgithub.com/app.apk"))
        assertFalse(UpdateChecker.isTrustedDownloadUrl("https://github.com.evil.com/app.apk"))
    }

    @Test
    fun `catalogue parsing extracts distinct genres`() {
        val raw = """
            {
              "page": 1,
              "hasNext": false,
              "series": [
                {
                  "url": "cinemana:77",
                  "title": "مسلسل أكشن",
                  "genres": ["أكشن", "دراما", "أكشن", " "]
                }
              ]
            }
        """.trimIndent()
        val page = ZoetRepository().parseCataloguePage(raw, "series", 1)
        assertEquals(listOf("أكشن", "دراما"), page.items[0].genres)
    }

    @Test
    fun `playback recovery iterates untried streams without repeats`() {
        val (tried1, next1) = PlaybackRecovery.nextFallbackIndex(3, emptySet(), 0)
        assertEquals(setOf(0), tried1)
        assertEquals(1, next1)

        val (tried2, next2) = PlaybackRecovery.nextFallbackIndex(3, tried1, 1)
        assertEquals(setOf(0, 1), tried2)
        assertEquals(2, next2)

        val (tried3, next3) = PlaybackRecovery.nextFallbackIndex(3, tried2, 2)
        assertEquals(setOf(0, 1, 2), tried3)
        assertEquals(null, next3)
    }

    @Test
    fun `subtitle controller uses safer bottom margin in zoom mode and tv`() {
        assertTrue(SubtitleController.bottomPaddingFraction(isTv = true, resizeModeIndex = 1) >
            SubtitleController.bottomPaddingFraction(isTv = true, resizeModeIndex = 0))
        assertTrue(SubtitleController.bottomPaddingFraction(isTv = false, resizeModeIndex = 1) >
            SubtitleController.bottomPaddingFraction(isTv = false, resizeModeIndex = 0))
        assertTrue(SubtitleController.bottomPaddingFraction(isTv = true, resizeModeIndex = 0) >
            SubtitleController.bottomPaddingFraction(isTv = false, resizeModeIndex = 0))
        assertTrue(SubtitleController.bottomPaddingFraction(isTv = true, resizeModeIndex = 0, positionPreset = 1) >
            SubtitleController.bottomPaddingFraction(isTv = true, resizeModeIndex = 0, positionPreset = 0))
        assertTrue(SubtitleController.textSizeFraction(2) > SubtitleController.textSizeFraction(1))
        assertTrue(SubtitleController.textSizeFraction(1) > SubtitleController.textSizeFraction(0))
        assertTrue(
            SubtitleController.bottomPaddingFraction(isTv = true, resizeModeIndex = 0, controlsVisible = true) >
                SubtitleController.bottomPaddingFraction(isTv = true, resizeModeIndex = 0, controlsVisible = false)
        )
    }
}
