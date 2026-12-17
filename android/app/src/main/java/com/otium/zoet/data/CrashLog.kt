package com.otium.zoet.data

import android.content.Context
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
                    val header = "ZOET ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE}) | $time | ${thread.name}\n"
                    val trace = throwable.stackTraceToString().takeLast(3800)
                    File(appContext.filesDir, FILE_NAME).writeText(header + trace)
                }
            }
            previous?.uncaughtException(thread, throwable)
        }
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
