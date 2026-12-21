package com.personal.aivideostudio

import android.content.Context
import android.os.Build
import android.os.Process
import android.app.ActivityManager
import android.os.StatFs
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object ExportDiagnostics {
    @Volatile private var installed = false
    @Volatile private var exportContext: String = "Export settings: unavailable"

    fun setExportContext(context: Context, value: String) {
        exportContext = value.take(4000)
        runCatching { File(context.filesDir, "export_context.txt").writeText(exportContext) }
    }

    @Synchronized
    fun install(context: Context) {
        if (installed) return
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { write(app, "UNCAUGHT PROCESS CRASH", error) }
            if (previous != null) previous.uncaughtException(thread, error)
            else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
        installed = true
    }

    fun write(context: Context, stage: String, error: Throwable) {
        val target = File(context.filesDir, "export_crash_log.txt")
        val trace = try {
            StringWriter().also { writer -> error.printStackTrace(PrintWriter(writer)) }.toString()
        } catch (_: Throwable) {
            "${error.javaClass.name}: ${error.message ?: "Stack trace unavailable (low memory)."}"
        }
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
        val memory = runCatching { (context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager).let { info -> ActivityManager.MemoryInfo().also { info.getMemoryInfo(it) } } }.getOrNull()
        val storage = runCatching { StatFs(context.filesDir.absolutePath) }.getOrNull()
        val persistedExportContext = runCatching { File(context.filesDir, "export_context.txt").takeIf { it.exists() }?.readText() }.getOrNull()
            ?: exportContext
        val report = buildString {
            appendLine("Vision Craft Studio export diagnostic")
            appendLine("Time: $stamp")
            appendLine("Stage: $stage")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android SDK: ${Build.VERSION.SDK_INT}")
            appendLine("Thread: ${Thread.currentThread().name}")
            appendLine("Exception: ${error.javaClass.name}")
            appendLine("Message: ${error.message ?: "(no message)"}")
            appendLine("Available RAM: ${memory?.availMem ?: -1} bytes")
            appendLine("Low RAM device: ${memory?.lowMemory ?: false}")
            appendLine("Available storage: ${storage?.availableBytes ?: -1} bytes")
            appendLine(persistedExportContext)
            appendLine("App: ${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()}")
            appendLine()
            append(trace)
        }
        if (target.exists() && target.length() > 1_000_000L) target.delete()
        target.writeText(report)
    }

    fun capturePreviousProcessExit(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < 30) return false
        try {
            val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val exit = manager.getHistoricalProcessExitReasons(context.packageName, 0, 8)
                .firstOrNull {
                    it.reason == android.app.ApplicationExitInfo.REASON_CRASH_NATIVE ||
                        it.reason == android.app.ApplicationExitInfo.REASON_CRASH ||
                        it.reason == android.app.ApplicationExitInfo.REASON_LOW_MEMORY ||
                        it.reason == android.app.ApplicationExitInfo.REASON_ANR
                } ?: return false
            val prefs = context.getSharedPreferences("export_diagnostics", Context.MODE_PRIVATE)
            if (exit.timestamp <= prefs.getLong("last_exit_timestamp", 0L)) return false
            val trace = runCatching {
                exit.traceInputStream?.use { input ->
                    val buffer = ByteArray(65_536)
                    val count = input.read(buffer)
                    if (count > 0) android.util.Base64.encodeToString(buffer.copyOf(count), android.util.Base64.NO_WRAP) else ""
                }.orEmpty()
            }.getOrDefault("")
            val target = lastLog(context)
            target.appendText(buildString {
                appendLine()
                appendLine("Previous process exit captured on next launch")
                appendLine("Exit timestamp: ${exit.timestamp}")
                appendLine("Exit reason: ${exit.reason}")
                appendLine("Description: ${exit.description ?: "(none)"}")
                appendLine("Importance: ${exit.importance}")
                appendLine("Process ID: ${exit.pid}")
                appendLine("Last PSS: ${exit.pss} kB")
                appendLine("Last RSS: ${exit.rss} kB")
                appendLine("Exit status: ${exit.status}")
                val savedContext = runCatching { File(context.filesDir, "export_context.txt").takeIf { it.exists() }?.readText() }.getOrNull()
                if (!savedContext.isNullOrBlank()) appendLine("Last export settings: $savedContext")
                if (trace.isNotBlank()) {
                    appendLine("System trace (Base64; Android native tombstone/ANR trace):")
                    appendLine(trace)
                }
            })
            prefs.edit().putLong("last_exit_timestamp", exit.timestamp).apply()
            return true
        } catch (failure: Throwable) {
            runCatching { write(context, "PREVIOUS PROCESS EXIT CAPTURE", failure) }
            return false
        }
    }

    fun lastLog(context: Context): File = File(context.filesDir, "export_crash_log.txt")
}
