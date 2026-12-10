package com.krmzi.app

import android.annotation.SuppressLint
import android.app.PictureInPictureParams
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Color
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.util.Rational
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.webkit.*
import android.widget.FrameLayout
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.webkit.WebViewAssetLoader
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL
import org.json.JSONObject
import android.provider.Settings
import android.widget.Toast
import androidx.core.content.FileProvider
import java.io.File
import java.security.MessageDigest

class MainActivity : AppCompatActivity() {

    private companion object {
        const val TAG = "KrmziMainActivity"
        const val APP_URL = "https://appassets.androidplatform.net/assets/public/index.html"
        const val FALLBACK_VERSION_NAME = "4.0.2"
        const val FALLBACK_VERSION_CODE = 47L
        const val EXPECTED_CERT_SHA256 = "2c6d74a5251577fcdfd8a9df651d52fb2641ff4ef1be6686c8266abed0a0cbf3"
        const val MAX_UPDATE_BYTES = 200L * 1024L * 1024L
        val TRUSTED_UPDATE_HOSTS = setOf(
            "github.com",
            "objects.githubusercontent.com",
            "release-assets.githubusercontent.com",
            "github-releases.githubusercontent.com"
        )
    }

    private lateinit var webView: WebView
    private lateinit var container: FrameLayout
    private lateinit var assetLoader: WebViewAssetLoader
    private var customView: View? = null
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null
    private var isVideoPlaying = false
    private var isDestroyed = false
    private var appChromeClient: WebChromeClient? = null
    private var mediaSession: MediaSession? = null
    private var isNoisyReceiverRegistered = false
    private var pendingInstallApk: File? = null
    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) {
                if (isVideoPlaying && ::webView.isInitialized) {
                    webView.evaluateJavascript("if (window.zoetSetPlaying) window.zoetSetPlaying(false); else if (window.zoetTogglePlayer) window.zoetTogglePlayer();", null)
                }
            }
        }
    }

    private fun isTelevisionDevice(): Boolean {
        val uiMode = (resources.configuration.uiMode and Configuration.UI_MODE_TYPE_MASK) == Configuration.UI_MODE_TYPE_TELEVISION
        val leanback = packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
        val tvFeature = packageManager.hasSystemFeature("android.hardware.type.television")
        val fireTv = packageManager.hasSystemFeature("amazon.hardware.fire_tv")
        val isLeanbackLaunch = intent?.categories?.contains(Intent.CATEGORY_LEANBACK_LAUNCHER) == true
        val isBoxWithoutTouch = !packageManager.hasSystemFeature(PackageManager.FEATURE_TOUCHSCREEN) &&
            (resources.configuration.navigation == Configuration.NAVIGATION_DPAD || resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE)
        return uiMode || leanback || tvFeature || fireTv || isLeanbackLaunch || isBoxWithoutTouch
    }

    /* ------------------------------------------------------------------ */
    /*  JavaScript bridge                                                  */
    /* ------------------------------------------------------------------ */

    inner class KrmziBridge {
        @JavascriptInterface
        fun isTelevision(): Boolean = isTelevisionDevice()

        @JavascriptInterface
        fun setVideoPlaying(playing: Boolean) {
            runOnUiThread {
                isVideoPlaying = playing
                try {
                    if (playing) {
                        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        hideSystemBars(true)
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                            setPictureInPictureParams(
                                PictureInPictureParams.Builder()
                                    .setAspectRatio(Rational(16, 9))
                                    .build()
                            )
                        }
                        // Note: Chromium WebView manages audio focus internally for HTML5 video.
                        // Do not request manual audio focus here to prevent Xiaomi/MIUI focus collision pausing.
                        registerNoisyReceiver()
                        mediaSession?.let {
                            it.isActive = true
                            val state = PlaybackState.Builder()
                                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND)
                                .setState(PlaybackState.STATE_PLAYING, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1.0f)
                                .build()
                            it.setPlaybackState(state)
                        }
                    } else {
                        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                        hideSystemBars(false)
                        unregisterNoisyReceiver()
                        mediaSession?.let {
                            val state = PlaybackState.Builder()
                                .setActions(PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or PlaybackState.ACTION_FAST_FORWARD or PlaybackState.ACTION_REWIND)
                                .setState(PlaybackState.STATE_PAUSED, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 0.0f)
                                .build()
                            it.setPlaybackState(state)
                        }
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Unable to update playback flags: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun updateMediaMetadata(title: String, series: String) {
            runOnUiThread {
                try {
                    mediaSession?.let {
                        val meta = MediaMetadata.Builder()
                            .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                            .putString(MediaMetadata.METADATA_KEY_ALBUM, series)
                            .putString(MediaMetadata.METADATA_KEY_ARTIST, "ZOET")
                            .build()
                        it.setMetadata(meta)
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Metadata update error: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun setLandscape(enable: Boolean) {
            runOnUiThread {
                try {
                    requestedOrientation = if (enable) {
                        hideSystemBars(true)
                        ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                    } else {
                        hideSystemBars(false)
                        if (isTelevisionDevice()) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_USER_PORTRAIT
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "Orientation error: ${e.message}")
                }
            }
        }

        @JavascriptInterface
        fun isNative(): Boolean = true

        @JavascriptInterface
        fun getAppVersion(): String {
            return try {
                val info = packageManager.getPackageInfo(packageName, 0)
                val versionName = info.versionName ?: FALLBACK_VERSION_NAME
                val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
                JSONObject().apply {
                    put("versionName", versionName)
                    put("versionCode", versionCode)
                }.toString()
            } catch (_: Exception) {
                """{"versionName":"$FALLBACK_VERSION_NAME","versionCode":$FALLBACK_VERSION_CODE}"""
            }
        }

        @JavascriptInterface
        fun checkForUpdates(): String {
            var connection: HttpURLConnection? = null
            return try {
                val url = URL("https://api.github.com/repos/XRTM8/ZOET/releases/latest")
                val conn = (url.openConnection() as HttpURLConnection).apply {
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    setRequestProperty("User-Agent", "ZOET-Android")
                    setRequestProperty("Accept", "application/vnd.github.v3+json")
                }
                connection = conn
                val code = conn.responseCode
                if (code != 200) {
                    return JSONObject().apply {
                        put("hasUpdate", false)
                        put("error", "HTTP $code")
                        put("isSuccess", false)
                    }.toString()
                }

                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val tagName = json.optString("tag_name", "").replace("v", "").trim()
                val releaseName = json.optString("name", "تحديث جديد")
                val releaseNotes = json.optString("body", "")

                var apkUrl = ""
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val asset = assets.optJSONObject(i) ?: continue
                        val name = asset.optString("name", "")
                        if (name.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = asset.optString("browser_download_url", "")
                            break
                        }
                    }
                }
                if (apkUrl.isEmpty()) {
                    apkUrl = json.optString(
                        "html_url",
                        "https://github.com/XRTM8/ZOET/releases/latest"
                    )
                }

                val info = packageManager.getPackageInfo(packageName, 0)
                val currentVersion = (info.versionName ?: FALLBACK_VERSION_NAME)
                    .replace("v", "")
                    .trim()

                JSONObject().apply {
                    put("hasUpdate", isNewerVersion(currentVersion, tagName))
                    put("currentVersion", currentVersion)
                    put("latestVersion", tagName)
                    put("releaseName", releaseName)
                    put("changelog", releaseNotes)
                    put("downloadUrl", apkUrl)
                    put("isSuccess", true)
                }.toString()
            } catch (e: Exception) {
                Log.e(TAG, "Update check error: ${e.message}")
                JSONObject().apply {
                    put("hasUpdate", false)
                    put("error", e.message)
                    put("isSuccess", false)
                }.toString()
            } finally {
                connection?.disconnect()
            }
        }

        @JavascriptInterface
        fun openExternalPlayer(videoUrl: String, title: String) {
            runOnUiThread {
                try {
                    val cleanUrl = videoUrl.trim()
                    if (cleanUrl.isEmpty()) return@runOnUiThread
                    val uri = Uri.parse(cleanUrl)
                    val intent = Intent(Intent.ACTION_VIEW).apply {
                        setDataAndType(uri, "video/*")
                        putExtra(Intent.EXTRA_TITLE, title)
                        putExtra("title", title)
                        val referer = if ((uri.host ?: "").contains("shabakaty.com", ignoreCase = true)) {
                            "https://cinemana.shabakaty.com/"
                        } else {
                            "https://ok.ru/"
                        }
                        val headers = arrayOf(
                            "User-Agent", "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36",
                            "Referer", referer
                        )
                        putExtra("headers", headers)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    val chooser = Intent.createChooser(intent, "تشغيل عبر مشغل خارجي ($title)").apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(chooser)
                } catch (e: Exception) {
                    Log.e(TAG, "External player launch failed: ${e.message}")
                    Toast.makeText(this@MainActivity, "تعذر تشغيل المشغل الخارجي", Toast.LENGTH_SHORT).show()
                }
            }
        }

        @JavascriptInterface
        fun openDownloadUrl(downloadUrl: String) {
            downloadAndInstall(downloadUrl, "")
        }

        @JavascriptInterface
        fun downloadAndInstall(downloadUrl: String) {
            downloadAndInstall(downloadUrl, "")
        }

        @JavascriptInterface
        fun downloadAndInstall(downloadUrl: String, expectedSha256: String) {
            runOnUiThread {
                try {
                    if (!isTrustedUpdateUrl(downloadUrl)) {
                        Toast.makeText(this@MainActivity, "رابط التحديث غير موثوق", Toast.LENGTH_SHORT).show()
                        return@runOnUiThread
                    }
                    val uri = Uri.parse(downloadUrl)

                    if (!(uri.path ?: "").endsWith(".apk", ignoreCase = true)) {
                        startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        })
                        return@runOnUiThread
                    }

                    Toast.makeText(this@MainActivity, "جارٍ تنزيل التحديث والتحقق منه...", Toast.LENGTH_LONG).show()
                    val cleanSha = expectedSha256.trim().removePrefix("sha256:").lowercase()

                    Thread {
                        var finalConn: HttpURLConnection? = null
                        val updateFile = File(cacheDir, "zoet-update.apk")
                        try {
                            var currentUrl = downloadUrl
                            var redirects = 0
                            while (redirects < 5) {
                                if (!isTrustedUpdateUrl(currentUrl)) {
                                    throw SecurityException("Untrusted update redirect")
                                }
                                val conn = (URL(currentUrl).openConnection() as HttpURLConnection).apply {
                                    connectTimeout = 15_000
                                    readTimeout = 60_000
                                    instanceFollowRedirects = false
                                    setRequestProperty("User-Agent", "ZOET-Android")
                                }
                                val code = conn.responseCode
                                if (code in 300..399) {
                                    val location = conn.getHeaderField("Location")
                                    if (location.isNullOrBlank()) {
                                        conn.disconnect()
                                        break
                                    }
                                    val resolved = URL(URL(currentUrl), location).toString()
                                    conn.disconnect()
                                    currentUrl = resolved
                                    redirects++
                                } else {
                                    finalConn = conn
                                    break
                                }
                            }

                            val conn = finalConn
                            if (conn != null && conn.responseCode in 200..299) {
                                val totalBytes = conn.contentLengthLong
                                if (totalBytes > MAX_UPDATE_BYTES) {
                                    throw SecurityException("APK exceeds maximum allowed size")
                                }
                                if (updateFile.exists()) updateFile.delete()
                                val digest = MessageDigest.getInstance("SHA-256")
                                var downloaded = 0L
                                var lastPercent = -1
                                conn.inputStream.use { input ->
                                    updateFile.outputStream().use { output ->
                                        val buf = ByteArray(16384)
                                        while (true) {
                                            val n = input.read(buf)
                                            if (n <= 0) break
                                            downloaded += n
                                            if (downloaded > MAX_UPDATE_BYTES) {
                                                throw SecurityException("APK stream exceeded maximum allowed size")
                                            }
                                            digest.update(buf, 0, n)
                                            output.write(buf, 0, n)
                                            if (totalBytes > 0) {
                                                val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                                                if (pct != lastPercent && (pct % 5 == 0 || pct == 100)) {
                                                    lastPercent = pct
                                                    reportUpdateProgress(pct)
                                                }
                                            }
                                        }
                                    }
                                }
                                val actualSha = digest.digest().joinToString("") { "%02x".format(it) }
                                if (cleanSha.length == 64 && !actualSha.equals(cleanSha, ignoreCase = true)) {
                                    updateFile.delete()
                                    runOnUiThread {
                                        reportUpdateProgress(-1)
                                        Toast.makeText(this@MainActivity, "فشل التحقق من سلامة ملف التحديث (SHA-256)", Toast.LENGTH_LONG).show()
                                    }
                                    return@Thread
                                }
                                if (!verifyApkCertificate(updateFile)) {
                                    updateFile.delete()
                                    runOnUiThread {
                                        reportUpdateProgress(-1)
                                        Toast.makeText(this@MainActivity, "توقيع ملف التحديث غير مطابق للشهادة المعتمدة", Toast.LENGTH_LONG).show()
                                    }
                                    return@Thread
                                }
                                runOnUiThread {
                                    reportUpdateProgress(100)
                                    installApkFile(updateFile)
                                }
                            } else {
                                runOnUiThread {
                                    reportUpdateProgress(-1)
                                    fallbackBrowserDownload("https://github.com/XRTM8/ZOET/releases/latest")
                                }
                            }
                        } catch (e: Exception) {
                            Log.e(TAG, "In-app download failed: ${e.message}", e)
                            if (updateFile.exists()) updateFile.delete()
                            runOnUiThread {
                                reportUpdateProgress(-1)
                                Toast.makeText(this@MainActivity, "تعذر تنزيل التحديث بشكل آمن", Toast.LENGTH_SHORT).show()
                            }
                        } finally {
                            finalConn?.disconnect()
                        }
                    }.start()
                } catch (e: Exception) {
                    Log.e(TAG, "Failed to launch download URL: ${e.message}")
                }
            }
        }
    }

    private fun isTrustedUpdateUrl(rawUrl: String): Boolean {
        return try {
            val uri = Uri.parse(rawUrl.trim())
            val host = uri.host?.lowercase() ?: return false
            uri.scheme.equals("https", ignoreCase = true) &&
                TRUSTED_UPDATE_HOSTS.any { host == it || host.endsWith(".$it") }
        } catch (_: Exception) {
            false
        }
    }

    private fun reportUpdateProgress(percent: Int) {
        runOnUiThread {
            if (::webView.isInitialized && !isDestroyed) {
                webView.evaluateJavascript("if (window.zoetUpdateProgress) window.zoetUpdateProgress($percent);", null)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun verifyApkCertificate(file: File): Boolean {
        return try {
            val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                PackageManager.GET_SIGNING_CERTIFICATES
            } else {
                PackageManager.GET_SIGNATURES
            }
            val info = packageManager.getPackageArchiveInfo(file.absolutePath, flags) ?: return false
            if (info.packageName != packageName) return false
            val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                info.signingInfo?.apkContentsSigners
            } else {
                info.signatures
            } ?: return false
            signatures.any { sig ->
                val sha = MessageDigest.getInstance("SHA-256")
                    .digest(sig.toByteArray())
                    .joinToString("") { "%02x".format(it) }
                sha.equals(EXPECTED_CERT_SHA256, ignoreCase = true)
            }
        } catch (e: Exception) {
            Log.e(TAG, "APK signature check failed: ${e.message}")
            false
        }
    }

    private fun isNewerVersion(current: String, latest: String): Boolean {
        if (latest.isEmpty()) return false
        val currentParts = current.split(".").mapNotNull { it.toIntOrNull() }
        val latestParts = latest.split(".").mapNotNull { it.toIntOrNull() }
        val maxLength = maxOf(currentParts.size, latestParts.size)
        for (i in 0 until maxLength) {
            val c = currentParts.getOrElse(i) { 0 }
            val l = latestParts.getOrElse(i) { 0 }
            if (l > c) return true
            if (l < c) return false
        }
        return false
    }

    private fun installApkFile(file: File) {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                if (!packageManager.canRequestPackageInstalls()) {
                    pendingInstallApk = file
                    Toast.makeText(this, "يرجى السماح بتثبيت التطبيقات لتحديث ZOET", Toast.LENGTH_LONG).show()
                    val settingsIntent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:$packageName")
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    startActivity(settingsIntent)
                    return
                }
            }
            pendingInstallApk = null
            val apkUri = FileProvider.getUriForFile(this, "$packageName.fileprovider", file)
            val installIntent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(apkUri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            startActivity(installIntent)
        } catch (e: Exception) {
            Log.e(TAG, "Install failed: ${e.message}", e)
            Toast.makeText(this, "تعذر فتح مثبت الحزمة تلقائياً", Toast.LENGTH_SHORT).show()
        }
    }

    private fun fallbackBrowserDownload(url: String) {
        try {
            if (!url.startsWith("http://") && !url.startsWith("https://")) {
                Toast.makeText(this, "تعذر تثبيت حزمة التحديث", Toast.LENGTH_SHORT).show()
                return
            }
            val uri = Uri.parse(url)
            startActivity(Intent(Intent.ACTION_VIEW, uri).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            })
        } catch (e: Exception) {
            Log.e(TAG, "Browser fallback failed: ${e.message}")
        }
    }

    /* ------------------------------------------------------------------ */
    /*  Lifecycle                                                          */
    /* ------------------------------------------------------------------ */

    @SuppressLint("SetJavaScriptEnabled")
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        if (isTelevisionDevice()) {
            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE
        }
        configureWindow()

        container = FrameLayout(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.parseColor("#08090f"))
        }

        assetLoader = WebViewAssetLoader.Builder()
            .setDomain("appassets.androidplatform.net")
            .addPathHandler("/assets/", WebViewAssetLoader.AssetsPathHandler(this))
            .build()

        createWebView()
        container.addView(webView)
        setContentView(container)

        configureWebView()
        setupMediaSession()
        setupBackHandler()
        webView.loadUrl(APP_URL)
        webView.requestFocus()
    }

    private fun configureWindow() {
        try {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.BLACK
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            window.setFlags(
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,
                WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED
            )
            @Suppress("DEPRECATION")
            window.setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)

            // Utilize full display under cutout/notch
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                window.attributes.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }

            // Enable 120Hz / 90Hz High Refresh Rate on supported displays
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val display = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    display
                } else {
                    @Suppress("DEPRECATION")
                    windowManager.defaultDisplay
                }
                val modes = display?.supportedModes
                val currentMode = display?.mode
                val highestMode = modes?.filter { it.physicalWidth == currentMode?.physicalWidth && it.physicalHeight == currentMode.physicalHeight }?.maxByOrNull { it.refreshRate }
                if (highestMode != null && highestMode.refreshRate > 60f) {
                    val params = window.attributes
                    params.preferredDisplayModeId = highestMode.modeId
                    window.attributes = params
                    Log.d(TAG, "Display set to high refresh rate: ${highestMode.refreshRate}Hz")
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Window configuration failed: ${e.message}")
        }
    }

    private fun setupMediaSession() {
        try {
            mediaSession = MediaSession(this, "ZOET_Playback").apply {
                @Suppress("DEPRECATION")
                setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS or MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS)
                setCallback(object : MediaSession.Callback() {
                    override fun onPlay() {
                        runOnUiThread {
                            if (::webView.isInitialized) {
                                webView.evaluateJavascript("if (window.zoetSetPlaying) window.zoetSetPlaying(true); else if (window.zoetTogglePlayer) window.zoetTogglePlayer(); else if (window.krmziTogglePlayer) window.krmziTogglePlayer();", null)
                            }
                        }
                    }
                    override fun onPause() {
                        runOnUiThread {
                            if (::webView.isInitialized) {
                                webView.evaluateJavascript("if (window.zoetSetPlaying) window.zoetSetPlaying(false); else if (window.zoetTogglePlayer) window.zoetTogglePlayer(); else if (window.krmziTogglePlayer) window.krmziTogglePlayer();", null)
                            }
                        }
                    }
                    override fun onFastForward() {
                        runOnUiThread {
                            if (::webView.isInitialized) {
                                webView.evaluateJavascript("if (window.zoetSeekPlayer) window.zoetSeekPlayer(10); else if (window.krmziSeekPlayer) window.krmziSeekPlayer(10);", null)
                            }
                        }
                    }
                    override fun onRewind() {
                        runOnUiThread {
                            if (::webView.isInitialized) {
                                webView.evaluateJavascript("if (window.zoetSeekPlayer) window.zoetSeekPlayer(-10); else if (window.krmziSeekPlayer) window.krmziSeekPlayer(-10);", null)
                            }
                        }
                    }
                })
            }
        } catch (e: Exception) {
            Log.w(TAG, "MediaSession setup failed: ${e.message}")
        }
    }

    private fun registerNoisyReceiver() {
        if (!isNoisyReceiverRegistered) {
            try {
                registerReceiver(noisyReceiver, IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY))
                isNoisyReceiverRegistered = true
            } catch (e: Exception) {
                Log.w(TAG, "Noisy receiver registration failed: ${e.message}")
            }
        }
    }

    private fun unregisterNoisyReceiver() {
        if (isNoisyReceiverRegistered) {
            try {
                unregisterReceiver(noisyReceiver)
            } catch (_: Exception) {
            }
            isNoisyReceiverRegistered = false
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun createWebView() {
        webView = WebView(this).apply {
            layoutParams = ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
            setBackgroundColor(Color.TRANSPARENT)
            setLayerType(View.LAYER_TYPE_NONE, null)
            overScrollMode = View.OVER_SCROLL_NEVER
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            isFocusable = true
            isFocusableInTouchMode = true
        }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun configureWebView() {
        val settings = webView.settings
        settings.javaScriptEnabled = true
        settings.domStorageEnabled = true
        settings.databaseEnabled = true
        settings.allowFileAccess = false
        settings.allowContentAccess = false
        settings.loadsImagesAutomatically = true
        settings.blockNetworkImage = false
        settings.mediaPlaybackRequiresUserGesture = false
        settings.setSupportMultipleWindows(false)
        settings.javaScriptCanOpenWindowsAutomatically = false
        settings.cacheMode = WebSettings.LOAD_DEFAULT
        settings.useWideViewPort = true
        settings.loadWithOverviewMode = true
        settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        settings.builtInZoomControls = false
        settings.displayZoomControls = false
        settings.setSupportZoom(false)
        settings.setGeolocationEnabled(false)
        settings.setNeedInitialFocus(false)
        if (KrmziBridge().isTelevision()) {
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; Large Screen; Android TV) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
            settings.textZoom = 105
        } else {
            settings.textZoom = 100
            settings.userAgentString = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Mobile Safari/537.36"
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            settings.offscreenPreRaster = true
        }

        try {
            val debugBuild = (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0
            WebView.setWebContentsDebuggingEnabled(debugBuild)
        } catch (_: Exception) {
        }

        try {
            val cookieManager = CookieManager.getInstance()
            cookieManager.setAcceptCookie(true)
            cookieManager.setAcceptThirdPartyCookies(webView, false)
        } catch (e: Exception) {
            Log.w(TAG, "Cookie configuration failed: ${e.message}")
        }

        webView.addJavascriptInterface(KrmziBridge(), "KrmziBridge")

        val chromeClient = object : WebChromeClient() {
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: android.os.Message?
            ): Boolean {
                // Third-party ad networks must never open popups.
                return false
            }

            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null) {
                    callback?.onCustomViewHidden()
                    return
                }
                if (customView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                customView = view
                customViewCallback = callback
                webView.visibility = View.GONE
                (view.parent as? ViewGroup)?.removeView(view)
                container.addView(
                    view,
                    FrameLayout.LayoutParams(
                        FrameLayout.LayoutParams.MATCH_PARENT,
                        FrameLayout.LayoutParams.MATCH_PARENT
                    )
                )
                hideSystemBars(true)
            }

            override fun onHideCustomView() {
                val view = customView ?: return
                webView.visibility = View.VISIBLE
                container.removeView(view)
                customView = null
                customViewCallback?.onCustomViewHidden()
                customViewCallback = null
                hideSystemBars(false)
            }

            override fun onConsoleMessage(message: ConsoleMessage?): Boolean {
                val msg = message ?: return true
                if (msg.messageLevel() == ConsoleMessage.MessageLevel.ERROR) {
                    Log.w(TAG, "WebView console: ${msg.message()} @${msg.lineNumber()}")
                }
                return true
            }
        }

        webView.webChromeClient = chromeClient
        appChromeClient = chromeClient
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(
                view: WebView?,
                request: WebResourceRequest?
            ): WebResourceResponse? {
                val requestUri = request?.url ?: return null
                val host = requestUri.host?.lowercase() ?: ""
                val path = requestUri.path ?: ""
                val isLocalApp = host == "appassets.androidplatform.net" ||
                    host == "localhost" ||
                    host == "127.0.0.1"

                if (isLocalApp && path == "/assets/public/wasm/otium_ui_bg.wasm") {
                    return WebResourceResponse("application/wasm", null, assets.open("public/wasm/otium_ui_bg.wasm"))
                }

                if (isLocalApp && path.startsWith("/api/") && request.method.equals("OPTIONS", ignoreCase = true)) {
                    return corsResponse(204, "No Content", "")
                }

                if (isLocalApp && path == "/api/cinemana/subtitle") {
                    return RustApi.response(requestUri.toString())
                }
                if (isLocalApp && path == "/api/media") {
                    return RustApi.response(requestUri.toString(), request.requestHeaders["Range"] ?: request.requestHeaders["range"] ?: "")
                }

                if (isLocalApp && path.startsWith("/api/")) {
                    return try {
                        val json = RustApi.request(requestUri.toString())
                        WebResourceResponse(
                            "application/json",
                            "UTF-8",
                            200,
                            "OK",
                            corsHeaders(),
                            json.byteInputStream(Charsets.UTF_8)
                        )
                    } catch (e: Exception) {
                        Log.e(TAG, "Scraper interception error: ${e.message}", e)
                        val body = JSONObject()
                            .put("error", e.message ?: "Internal error")
                            .toString()
                        WebResourceResponse(
                            "application/json",
                            "UTF-8",
                            500,
                            "Internal Error",
                            corsHeaders(),
                            body.byteInputStream(Charsets.UTF_8)
                        )
                    }
                }

                // Block intrusive ad networks and tracker domains in subframes
                val isAdHost = host.contains("adsterra") ||
                    host.contains("propeller") ||
                    host.contains("popcash") ||
                    host.contains("popads") ||
                    host.contains("bet365") ||
                    host.contains("1xbet") ||
                    host.contains("monetag") ||
                    host.contains("hilltopads") ||
                    host.contains("ad-maven") ||
                    host.contains("trafficjunky") ||
                    host.contains("exoclick") ||
                    host.contains("doubleclick") ||
                    host.contains("googlesyndication")
                if (isAdHost) {
                    return WebResourceResponse(
                        "text/plain",
                        "UTF-8",
                        200,
                        "OK",
                        emptyMap(),
                        ByteArrayInputStream(ByteArray(0))
                    )
                }

                val assetResponse = assetLoader.shouldInterceptRequest(requestUri)
                if (assetResponse != null) return assetResponse

                return super.shouldInterceptRequest(view, request)
            }

            override fun shouldOverrideUrlLoading(
                view: WebView?,
                request: WebResourceRequest?
            ): Boolean {
                val url = request?.url?.toString()?.lowercase() ?: return true

                if (url.startsWith("https://appassets.androidplatform.net") ||
                    url.startsWith("file://") ||
                    url.startsWith("about:blank")
                ) {
                    return false
                }

                // Block external app intent schemes and unsafe URIs
                if (url.startsWith("intent:") ||
                    url.startsWith("market:") ||
                    url.startsWith("tg:") ||
                    url.startsWith("whatsapp:") ||
                    url.startsWith("tel:") ||
                    url.startsWith("sms:") ||
                    url.startsWith("data:")
                ) {
                    return true
                }

                // Video players and CDNs live in subframes; never block legitimate CDNs.
                if (!request.isForMainFrame) {
                    val subHost = request.url.host?.lowercase() ?: ""
                    if (subHost.contains("adsterra") || subHost.contains("bet") || subHost.contains("pop")) {
                        return true
                    }
                    return false
                }

                Log.d(TAG, "Prevented external navigation on main frame: $url")
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                view?.evaluateJavascript(
                    "document.documentElement.classList.add('krmzi-native');",
                    null
                )
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    Log.w(TAG, "Main frame error: ${error?.description}")
                }
            }

            override fun onReceivedHttpError(
                view: WebView?,
                request: WebResourceRequest?,
                errorResponse: WebResourceResponse?
            ) {
                super.onReceivedHttpError(view, request, errorResponse)
                if (request?.isForMainFrame == true) {
                    Log.w(TAG, "Main frame HTTP ${errorResponse?.statusCode} for ${request.url}")
                }
            }

            override fun onRenderProcessGone(
                view: WebView?,
                detail: RenderProcessGoneDetail?
            ): Boolean {
                val crashed = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) detail?.didCrash() else null
                Log.e(TAG, "WebView renderer gone (crashed=$crashed)")
                if (!isDestroyed) recreateWebView()
                return true
            }
        }
    }

    private fun corsHeaders(): MutableMap<String, String> = mutableMapOf(
        "Access-Control-Allow-Origin" to "https://appassets.androidplatform.net",
        "Access-Control-Allow-Methods" to "GET, OPTIONS",
        "Access-Control-Allow-Headers" to "Content-Type, Range",
        "Cache-Control" to "no-store",
        "X-Krmzi-Native" to "1"
    )

    private fun corsResponse(status: Int, reason: String, body: String): WebResourceResponse =
        WebResourceResponse(
            "application/json",
            "UTF-8",
            status,
            reason,
            corsHeaders(),
            ByteArrayInputStream(body.toByteArray(Charsets.UTF_8))
        )

    private fun recreateWebView() {
        try {
            container.removeView(webView)
            webView.stopLoading()
            webView.removeJavascriptInterface("KrmziBridge")
            webView.destroy()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to destroy crashed WebView: ${e.message}")
        }

        customView = null
        customViewCallback = null
        isVideoPlaying = false

        createWebView()
        container.addView(webView)
        configureWebView()
        webView.loadUrl(APP_URL)
    }

    /* ------------------------------------------------------------------ */
    /*  Navigation & Key Dispatch                                          */
    /* ------------------------------------------------------------------ */

    private var lastBackPressTime: Long = 0L

    private fun setupBackHandler() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (customView != null) {
                    appChromeClient?.onHideCustomView()
                    return
                }
                if (!::webView.isInitialized || isDestroyed) {
                    finish()
                    return
                }

                webView.evaluateJavascript(
                    """
                    (function() {
                        if (window.zoetHandleBack && window.zoetHandleBack()) return true;
                        if (window.krmziHandleBack && window.krmziHandleBack()) return true;
                        if (window.krmziIsSheetOpen && window.krmziIsSheetOpen()) {
                            window.krmziCloseSheet();
                            return true;
                        }
                        if (window.krmziIsPlayerOpen && window.krmziIsPlayerOpen()) {
                            window.krmziClosePlayer();
                            return true;
                        }
                        if (window.krmziIsSearchOpen && window.krmziIsSearchOpen()) {
                            window.krmziCloseSearch();
                            return true;
                        }
                        return false;
                    })()
                    """.trimIndent()
                ) { result ->
                    if (result != "true") {
                        val currentTime = System.currentTimeMillis()
                        if (currentTime - lastBackPressTime < 2000L) {
                            finish()
                        } else {
                            lastBackPressTime = currentTime
                            Toast.makeText(this@MainActivity, "اضغط مرة أخرى للخروج", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
        })
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.action == KeyEvent.ACTION_DOWN) {
            when (event.keyCode) {
                KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE -> {
                    if (isVideoPlaying && ::webView.isInitialized) {
                        webView.evaluateJavascript("if (window.zoetTogglePlayer) window.zoetTogglePlayer(); else if (window.krmziTogglePlayer) window.krmziTogglePlayer();", null)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PLAY -> {
                    if (isVideoPlaying && ::webView.isInitialized) {
                        webView.evaluateJavascript("if (window.zoetSetPlaying) window.zoetSetPlaying(true); else if (window.zoetTogglePlayer) window.zoetTogglePlayer();", null)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_PAUSE -> {
                    if (isVideoPlaying && ::webView.isInitialized) {
                        webView.evaluateJavascript("if (window.zoetSetPlaying) window.zoetSetPlaying(false); else if (window.zoetTogglePlayer) window.zoetTogglePlayer();", null)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_FAST_FORWARD,
                KeyEvent.KEYCODE_MEDIA_STEP_FORWARD -> {
                    if (isVideoPlaying && ::webView.isInitialized) {
                        webView.evaluateJavascript("if (window.zoetSeekPlayer) window.zoetSeekPlayer(10); else if (window.krmziSeekPlayer) window.krmziSeekPlayer(10);", null)
                        return true
                    }
                }
                KeyEvent.KEYCODE_MEDIA_REWIND,
                KeyEvent.KEYCODE_MEDIA_STEP_BACKWARD -> {
                    if (isVideoPlaying && ::webView.isInitialized) {
                        webView.evaluateJavascript("if (window.zoetSeekPlayer) window.zoetSeekPlayer(-10); else if (window.krmziSeekPlayer) window.krmziSeekPlayer(-10);", null)
                        return true
                    }
                }
            }
        }
        return super.dispatchKeyEvent(event)
    }

    /* ------------------------------------------------------------------ */
    /*  Picture-in-picture, insets and memory                              */
    /* ------------------------------------------------------------------ */

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        if (isVideoPlaying && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            try {
                if (!isInPictureInPictureMode) {
                    enterPictureInPictureMode(
                        PictureInPictureParams.Builder()
                            .setAspectRatio(Rational(16, 9))
                            .build()
                    )
                }
            } catch (e: Exception) {
                Log.w(TAG, "PiP error: ${e.message}")
            }
        }
    }

    override fun onPictureInPictureModeChanged(
        isInPictureInPictureMode: Boolean,
        newConfig: Configuration
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        if (!::webView.isInitialized || isDestroyed) return
        val script = if (isInPictureInPictureMode) {
            "document.getElementById('playerHudTop')?.classList.add('hud-hidden');" +
                "document.getElementById('hudCenter')?.classList.add('hud-hidden');" +
                "document.getElementById('playerHudBottom')?.classList.add('hud-hidden');"
        } else {
            "document.getElementById('playerHudTop')?.classList.remove('hud-hidden');" +
                "document.getElementById('hudCenter')?.classList.remove('hud-hidden');" +
                "document.getElementById('playerHudBottom')?.classList.remove('hud-hidden');"
        }
        webView.evaluateJavascript(script, null)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) hideSystemBars(isVideoPlaying || customView != null)
    }

    private fun hideSystemBars(fullscreen: Boolean) {
        try {
            val controller = WindowCompat.getInsetsController(window, window.decorView)
            controller.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (fullscreen) {
                controller.hide(WindowInsetsCompat.Type.systemBars())
            } else {
                controller.hide(WindowInsetsCompat.Type.statusBars())
                controller.show(WindowInsetsCompat.Type.navigationBars())
            }
        } catch (e: Exception) {
            Log.w(TAG, "Unable to update system bars: ${e.message}")
        }
    }

    override fun onPause() {
        val inPip = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && isInPictureInPictureMode
        if (::webView.isInitialized && !inPip) {
            webView.onPause()
            webView.pauseTimers()
        }
        try {
            CookieManager.getInstance().flush()
        } catch (_: Exception) {
        }
        super.onPause()
    }

    override fun onResume() {
        super.onResume()
        if (::webView.isInitialized) {
            webView.onResume()
            webView.resumeTimers()
        }
        val pending = pendingInstallApk
        if (pending != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && packageManager.canRequestPackageInstalls()) {
            pendingInstallApk = null
            if (pending.exists()) {
                installApkFile(pending)
            }
        }
    }

    override fun onLowMemory() {
        super.onLowMemory()
        if (::webView.isInitialized) webView.clearCache(false)
        RustApi.trimMemory()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) {
            if (::webView.isInitialized) webView.clearCache(false)
            RustApi.trimMemory()
        }
    }

    override fun onDestroy() {
        isDestroyed = true
        unregisterNoisyReceiver()
        try {
            mediaSession?.isActive = false
            mediaSession?.release()
            mediaSession = null
        } catch (_: Exception) {}
        try {
            if (::webView.isInitialized) {
                webView.stopLoading()
                webView.removeJavascriptInterface("KrmziBridge")
                webView.loadUrl("about:blank")
                webView.clearHistory()
                webView.removeAllViews()
                webView.destroy()
            }
        } catch (e: Exception) {
            Log.w(TAG, "WebView cleanup failed: ${e.message}")
        }
        RustApi.clearMemoryCache()
        super.onDestroy()
    }
}
