package com.personal.aivideostudio

import android.content.Context
import android.os.Build
import android.os.Process
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object ExportDiagnostics {
    @Volatile private var installed = false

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
        val folder = File(context.filesDir, "diagnostics").apply { mkdirs() }
        val target = File(folder, "last-export-crash.txt")
        val trace = StringWriter().also { writer -> error.printStackTrace(PrintWriter(writer)) }.toString()
        val stamp = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.US).format(Date())
        val report = buildString {
            appendLine("Vision Craft Studio export diagnostic")
            appendLine("Time: $stamp")
            appendLine("Stage: $stage")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android SDK: ${Build.VERSION.SDK_INT}")
            appendLine("Thread: ${Thread.currentThread().name}")
            appendLine("App: ${runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull()}")
            appendLine()
            append(trace)
        }
        if (target.exists() && target.length() > 1_000_000L) target.delete()
        target.writeText(report)
    }

    fun lastLog(context: Context): File = File(context.filesDir, "diagnostics/last-export-crash.txt")
}
