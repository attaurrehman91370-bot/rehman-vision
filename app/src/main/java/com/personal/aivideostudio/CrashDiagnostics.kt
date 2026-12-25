package com.personal.aivideostudio

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object CrashDiagnostics {
    private const val MAX_REPORT_BYTES = 384 * 1024L
    private const val PREVIOUS_REPORT = "crash-report.previous.txt"
    private val lock = Any()
    @Volatile private var playbackState: String = "Not reported"

    fun install(context: Context) {
        val app = context.applicationContext
        val current = Thread.getDefaultUncaughtExceptionHandler()
        if (current !is DiagnosticsExceptionHandler) {
            Thread.setDefaultUncaughtExceptionHandler(DiagnosticsExceptionHandler(app, current))
        }
    }

    fun updatePlaybackState(state: String) {
        playbackState = CrashReportFormatter.sanitize(state.take(240))
    }

    fun recordNonFatal(context: Context, source: String, error: Throwable) {
        append(context.applicationContext, buildReport(context.applicationContext, Thread.currentThread(), error, "Non-fatal: ${source.take(80)}"))
    }

    fun latestReport(context: Context): File? {
        val current = File(context.filesDir, "diagnostics/crash-report.txt")
        if (current.isFile && current.length() > 0L) return current
        return File(context.filesDir, "diagnostics/$PREVIOUS_REPORT").takeIf { it.isFile && it.length() > 0L }
    }

    private fun buildReport(context: Context, thread: Thread, error: Throwable, kind: String): String {
        val memory = runCatching {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val info = ActivityManager.MemoryInfo()
            manager.getMemoryInfo(info)
            "available=${info.availMem / (1024 * 1024)}MB total=${info.totalMem / (1024 * 1024)}MB lowMemory=${info.lowMemory}"
        }.getOrDefault("unavailable")
        val time = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date())
        val wrapped = RuntimeException(kind, error)
        return CrashReportFormatter.format(time, "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            "${Build.VERSION.RELEASE} API ${Build.VERSION.SDK_INT}", "${Build.MANUFACTURER} ${Build.MODEL}",
            thread.name, memory, playbackState, wrapped)
    }

    private fun append(context: Context, report: String) {
        synchronized(lock) {
            runCatching {
                val directory = File(context.filesDir, "diagnostics").apply { mkdirs() }
                val file = File(directory, "crash-report.txt")
                if (file.exists() && file.length() + report.toByteArray(Charsets.UTF_8).size > MAX_REPORT_BYTES) {
                    val previous = File(directory, PREVIOUS_REPORT)
                    if (previous.exists()) previous.delete()
                    file.renameTo(previous)
                }
                file.appendText("\n\n--- REPORT ---\n$report", Charsets.UTF_8)
            }
        }
    }

    private class DiagnosticsExceptionHandler(private val context: Context,
        private val delegate: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            runCatching { append(context, buildReport(context, thread, error, "FATAL CRASH")) }
            delegate?.uncaughtException(thread, error)
        }
    }
}
