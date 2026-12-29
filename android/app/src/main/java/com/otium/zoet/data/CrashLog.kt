package com.otium.zoet.data

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import com.otium.zoet.BuildConfig
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashLog {
    private const val FILE_NAME = "last_crash.txt"
    private const val MAX_TRACE_CHARS = 4000
    private const val HEAD_TRACE_CHARS = 1200
    private const val TAIL_TRACE_CHARS = 2600
    private const val MAX_READ_BYTES = 16_384
    private val lock = Any()

    private val querySecretRegex = Regex(
        """([?&](?:token|sig|signature|key|api_key|apikey|auth|authorization|password|secret|expires|hmac|cookie|session|jwt)=)[^&\s"'<>]+""",
        RegexOption.IGNORE_CASE
    )
    private val headerSecretRegex = Regex(
        """((?:Authorization|Cookie|Set-Cookie|X-Api-Key)\s*:\s*)[^\r\n]+""",
        RegexOption.IGNORE_CASE
    )
    private val bearerRegex = Regex(
        """(Bearer\s+)[A-Za-z0-9._\-+/=]+""",
        RegexOption.IGNORE_CASE
    )

    fun install(context: Context) {
        val appContext = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            synchronized(lock) {
                runCatching {
                    val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US).format(Date())
                    val abi = Build.SUPPORTED_ABIS.firstOrNull().orEmpty()
                    val isTv = runCatching {
                        appContext.packageManager.hasSystemFeature(PackageManager.FEATURE_LEANBACK)
                    }.getOrDefault(false)
                    val device = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
                    val header = buildHeader(
                        versionName = BuildConfig.VERSION_NAME,
                        versionCode = BuildConfig.VERSION_CODE,
                        time = time,
                        threadName = thread.name,
                        sdkInt = Build.VERSION.SDK_INT,
                        abi = abi,
                        device = device,
                        isTv = isTv
                    )
                    val trace = formatTrace(throwable.stackTraceToString())
                    writeAtomic(File(appContext.filesDir, FILE_NAME), header + trace)
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
    }

    internal fun buildHeader(
        versionName: String,
        versionCode: Int,
        time: String,
        threadName: String,
        sdkInt: Int,
        abi: String,
        device: String,
        isTv: Boolean
    ): String {
        val form = if (isTv) "TV" else "Phone"
        val abiLabel = abi.ifBlank { "unknown" }
        val deviceLabel = device.ifBlank { "unknown" }
        return "ZOET $versionName ($versionCode) | $form | API $sdkInt | $abiLabel | $deviceLabel | $time | $threadName\n"
    }

    internal fun sanitizeTrace(raw: String): String =
        raw
            .replace(querySecretRegex, "$1<redacted>")
            .replace(headerSecretRegex, "$1<redacted>")
            .replace(bearerRegex, "$1<redacted>")

    internal fun formatTrace(raw: String): String {
        val sanitized = sanitizeTrace(raw)
        if (sanitized.length <= MAX_TRACE_CHARS) return sanitized
        return sanitized.take(HEAD_TRACE_CHARS) + "\n... [truncated] ...\n" + sanitized.takeLast(TAIL_TRACE_CHARS)
    }

    fun read(context: Context): String? = synchronized(lock) {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return null
        runCatching {
            file.inputStream().use { input ->
                val buffer = ByteArray(MAX_READ_BYTES)
                val read = input.read(buffer)
                if (read <= 0) return@runCatching null
                String(buffer, 0, read, Charsets.UTF_8).takeIf { it.isNotBlank() }
            }
        }.getOrNull()
    }

    fun clear(context: Context) = synchronized(lock) {
        val dir = context.applicationContext.filesDir
        runCatching { File(dir, FILE_NAME).delete() }
        runCatching { File(dir, "$FILE_NAME.tmp").delete() }
    }

    private fun writeAtomic(target: File, content: String) {
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(content, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(content, Charsets.UTF_8)
            tmp.delete()
        }
    }
}
