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
    private val lock = Any()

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
                    val trace = throwable.stackTraceToString().takeLast(3800)
                    File(appContext.filesDir, FILE_NAME).writeText(header + trace)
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

    fun read(context: Context): String? {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.exists()) return null
        return runCatching { file.readText().takeIf { it.isNotBlank() } }.getOrNull()
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }
}
