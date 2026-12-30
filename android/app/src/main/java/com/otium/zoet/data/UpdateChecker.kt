package com.otium.zoet.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.content.FileProvider
import com.otium.zoet.BuildConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.longOrNull
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

data class AppUpdateInfo(
    val versionName: String,
    val downloadUrl: String,
    val releaseNotes: String = "",
    val sizeBytes: Long = 0L,
    val sha256: String = ""
)

data class UpdateDownloadState(
    val isDownloading: Boolean = false,
    val progress: Float = 0f,
    val statusMessage: String? = null
)

object UpdateChecker {
    private const val RELEASES_URL = "https://api.github.com/repos/XRTM8/ZOET/releases/latest"
    private val json = Json { ignoreUnknownKeys = true }
    private val downloadScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var downloadJob: Job? = null

    private val _downloadState = MutableStateFlow(UpdateDownloadState())
    val downloadState: StateFlow<UpdateDownloadState> = _downloadState.asStateFlow()

    fun startDownload(context: Context, url: String, expectedSha256: String = "") {
        if (downloadJob?.isActive == true) return
        val appContext = context.applicationContext
        _downloadState.value = UpdateDownloadState(isDownloading = true, progress = 0f, statusMessage = null)
        downloadJob = downloadScope.launch {
            val err = downloadAndInstallDetailed(
                context = appContext,
                url = url,
                expectedSha256 = expectedSha256,
                onProgress = { p ->
                    _downloadState.value = _downloadState.value.copy(progress = p)
                }
            )
            _downloadState.value = UpdateDownloadState(
                isDownloading = false,
                progress = 0f,
                statusMessage = err
            )
        }
    }

    suspend fun checkForUpdate(): AppUpdateInfo? = checkForUpdateResult().getOrNull()

    suspend fun checkForUpdateResult(): Result<AppUpdateInfo?> = withContext(Dispatchers.IO) {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(RELEASES_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 10000
                readTimeout = 10000
                setRequestProperty("Accept", "application/vnd.github+json")
                setRequestProperty("User-Agent", "ZOET-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                runCatching { conn.errorStream?.close() }
                return@withContext Result.failure(IllegalStateException("GitHub HTTP $code"))
            }
            val body = conn.inputStream.bufferedReader().use { it.readText() }
            val root = json.parseToJsonElement(body).jsonObject
            val tag = root["tag_name"]?.jsonPrimitive?.contentOrNull?.removePrefix("v")?.trim().orEmpty()
            if (tag.isEmpty() || !isNewerVersion(tag, BuildConfig.VERSION_NAME)) {
                return@withContext Result.success(null)
            }

            val primaryAbi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
            val preferredName = when {
                primaryAbi == "arm64-v8a" && Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() -> "arm64-v8a"
                primaryAbi == "armeabi-v7a" -> "armeabi-v7a"
                primaryAbi == "x86_64" && Build.SUPPORTED_64_BIT_ABIS.isNotEmpty() -> "x86_64"
                primaryAbi == "x86" -> "x86"
                else -> "universal"
            }
            val assets = root["assets"]?.jsonArray.orEmpty()
            val matched = assets.firstOrNull {
                val name = it.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk") && name.contains(preferredName, ignoreCase = true)
            } ?: assets.firstOrNull {
                val name = it.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk") && name.contains("universal", ignoreCase = true)
            } ?: assets.firstOrNull {
                val name = it.jsonObject["name"]?.jsonPrimitive?.contentOrNull.orEmpty()
                name.endsWith(".apk")
            }

            val assetObj = matched?.jsonObject
            val url = assetObj?.get("browser_download_url")?.jsonPrimitive?.contentOrNull.orEmpty()
            val size = assetObj?.get("size")?.jsonPrimitive?.longOrNull ?: 0L
            val sha256 = parseSha256Digest(assetObj?.get("digest")?.jsonPrimitive?.contentOrNull)
            val notes = root["body"]?.jsonPrimitive?.contentOrNull?.trim().orEmpty()
            val info = if (!isTrustedDownloadUrl(url)) null else AppUpdateInfo(
                versionName = tag,
                downloadUrl = url,
                releaseNotes = notes,
                sizeBytes = size,
                sha256 = sha256
            )
            Result.success(info)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            Result.failure(e)
        } finally {
            conn?.disconnect()
        }
    }

    suspend fun downloadAndInstall(
        context: Context,
        url: String,
        expectedSha256: String = "",
        onProgress: (Float) -> Unit = {}
    ): Boolean = downloadAndInstallDetailed(context, url, expectedSha256, onProgress) == null

    private suspend fun downloadAndInstallDetailed(
        context: Context,
        url: String,
        expectedSha256: String = "",
        onProgress: (Float) -> Unit = {}
    ): String? = withContext(Dispatchers.IO) {
        if (!isTrustedDownloadUrl(url)) return@withContext "تم رفض رابط التحميل (غير موثوق)"

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            val openedSettings = withContext(Dispatchers.Main) {
                val unknownSources = Intent(
                    Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val appDetails = Intent(
                    Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:${context.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                val securitySettings = Intent(Settings.ACTION_SECURITY_SETTINGS)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(unknownSources) }.isSuccess ||
                    runCatching { context.startActivity(appDetails) }.isSuccess ||
                    runCatching { context.startActivity(securitySettings) }.isSuccess
            }
            return@withContext if (openedSettings) {
                "فعّل صلاحية تثبيت التطبيقات من مصادر غير معروفة لـ ZOET ثم أعد المحاولة"
            } else {
                "تعذر فتح إعدادات الصلاحيات تلقائياً. افتح: إعدادات التلفاز ← التطبيقات ← وصول خاص ← تثبيت تطبيقات غير معروفة ← ZOET"
            }
        }

        val dir = File(context.cacheDir, "updates").apply { mkdirs() }
        val outFile = File(dir, "zoet-update.apk")
        var conn: HttpURLConnection? = null
        try {
            if (outFile.exists()) outFile.delete()

            conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 15000
                readTimeout = 30000
                instanceFollowRedirects = true
                setRequestProperty("User-Agent", "ZOET-Android/${BuildConfig.VERSION_NAME}")
            }
            val code = conn.responseCode
            if (code !in 200..299) {
                runCatching { conn.errorStream?.close() }
                return@withContext "فشل تحميل التحديث (HTTP $code)"
            }

            val total = conn.contentLengthLong
            val buffer = ByteArray(16 * 1024)
            var downloaded = 0L
            var lastReported = -1f

            conn.inputStream.use { input ->
                outFile.outputStream().use { output ->
                    while (true) {
                        ensureActive()
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        if (total > 0L) {
                            val progress = (downloaded.toFloat() / total.toFloat()).coerceIn(0f, 1f)
                            if (progress - lastReported >= 0.02f || progress >= 1f) {
                                lastReported = progress
                                withContext(Dispatchers.Main) { onProgress(progress) }
                            }
                        }
                    }
                }
            }

            val normalizedHash = parseSha256Digest(expectedSha256)
            if (normalizedHash.isNotEmpty() && !verifyFileSha256(outFile, normalizedHash)) {
                outFile.delete()
                return@withContext "ملف التحديث غير مطابق (SHA-256)"
            }

            val verifyError = verifyApkPackageAndSignerError(context, outFile)
            if (verifyError != null) {
                outFile.delete()
                return@withContext verifyError
            }

            val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", outFile)
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            withContext(Dispatchers.Main) {
                runCatching { context.startActivity(intent) }
                    .exceptionOrNull()?.let { e -> "تعذر فتح مثبّت أندرويد: ${e.message ?: e.javaClass.simpleName}" }
            }
        } catch (e: CancellationException) {
            outFile.delete()
            throw e
        } catch (e: Throwable) {
            outFile.delete()
            "خطأ أثناء التحديث: ${e.javaClass.simpleName}${e.message?.let { ": $it" }.orEmpty()}"
        } finally {
            conn?.disconnect()
        }
    }

    internal fun parseSha256Digest(raw: String?): String {
        val cleaned = raw?.trim()?.lowercase()?.removePrefix("sha256:").orEmpty()
        return if (cleaned.length == 64 && cleaned.all { it in '0'..'9' || it in 'a'..'f' }) cleaned else ""
    }

    private fun verifyFileSha256(file: File, expectedHex: String): Boolean {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buf = ByteArray(16 * 1024)
            while (true) {
                val read = input.read(buf)
                if (read == -1) break
                digest.update(buf, 0, read)
            }
        }
        val actual = digest.digest().joinToString("") { "%02x".format(it) }
        return actual.equals(expectedHex, ignoreCase = true)
    }

    private fun verifyApkPackageAndSignerError(context: Context, apkFile: File): String? {
        val pm = context.packageManager
        val installedSigner = getInstalledSignerSha256(pm, context.packageName)
            ?: return "تعذر قراءة توقيع النسخة المثبّتة"
        val archiveFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val archiveInfo = pm.getPackageArchiveInfo(apkFile.absolutePath, archiveFlags)
            ?: return "تعذر قراءة ملف APK المحمّل"
        if (archiveInfo.packageName != context.packageName) {
            return "معرّف الحزمة غير مطابق (${archiveInfo.packageName})"
        }
        val archiveSigner = extractSingleSignerSha256(archiveInfo)
            ?: return "تعذر قراءة توقيع ملف التحديث"
        return if (installedSigner.equals(archiveSigner, ignoreCase = true)) {
            null
        } else {
            "توقيع التحديث يختلف عن توقيع النسخة المثبّتة"
        }
    }

    private fun getInstalledSignerSha256(pm: PackageManager, packageName: String): String? {
        val flags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            PackageManager.GET_SIGNING_CERTIFICATES
        } else {
            @Suppress("DEPRECATION")
            PackageManager.GET_SIGNATURES
        }
        val pkgInfo = runCatching { pm.getPackageInfo(packageName, flags) }.getOrNull() ?: return null
        return extractSingleSignerSha256(pkgInfo)
    }

    private fun extractSingleSignerSha256(info: android.content.pm.PackageInfo): String? {
        val bytes = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return null
            if (signingInfo.hasMultipleSigners()) return null
            signingInfo.apkContentsSigners?.singleOrNull()?.toByteArray()
        } else {
            @Suppress("DEPRECATION")
            info.signatures?.singleOrNull()?.toByteArray()
        } ?: return null
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { "%02x".format(it) }
    }

    internal fun isTrustedDownloadUrl(rawUrl: String): Boolean {
        if (!rawUrl.startsWith("https://", ignoreCase = true)) return false
        val host = runCatching { URL(rawUrl).host.lowercase() }.getOrNull() ?: return false
        return host == "github.com" ||
            host.endsWith(".github.com") ||
            host.endsWith(".githubusercontent.com")
    }

    internal fun isNewerVersion(remote: String, local: String): Boolean {
        val remoteCore = remote.substringBefore('-').substringBefore('+')
        val localCore = local.substringBefore('-').substringBefore('+')
        val r = remoteCore.split(".").map { it.toIntOrNull() ?: 0 }
        val l = localCore.split(".").map { it.toIntOrNull() ?: 0 }
        val max = maxOf(r.size, l.size)
        for (i in 0 until max) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        val remotePre = remote.substringAfter('-', "").substringBefore('+')
        val localPre = local.substringAfter('-', "").substringBefore('+')
        if (remotePre.isEmpty() && localPre.isNotEmpty()) return true
        if (remotePre.isNotEmpty() && localPre.isEmpty()) return false
        return remotePre > localPre
    }
}
