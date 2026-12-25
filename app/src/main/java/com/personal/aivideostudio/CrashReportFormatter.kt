package com.personal.aivideostudio

internal object CrashReportFormatter {
    fun sanitize(value: String): String = value
        .replace(Regex("(?i)content://[^\\s)]+"), "<content-uri>")
        .replace(Regex("(?i)file://[^\\s)]+"), "<file-uri>")
        .replace(Regex("(?<![A-Za-z0-9])/(?:data|storage|sdcard|mnt)/[^\\s):]+"), "<private-path>")
        .replace(Regex("(?i)(token|password|secret|authorization)=([^\\s&]+)"), "$1=<redacted>")

    fun format(timestamp: String, appVersion: String, androidVersion: String, device: String,
        threadName: String, memory: String, playbackState: String, throwable: Throwable): String = buildString {
        appendLine("Vision Craft Studio diagnostic report")
        appendLine("Time: $timestamp")
        appendLine("App: $appVersion")
        appendLine("Android: $androidVersion")
        appendLine("Device: $device")
        appendLine("Thread: ${sanitize(threadName)}")
        appendLine("Memory: ${sanitize(memory)}")
        appendLine("Playback state: ${sanitize(playbackState)}")
        appendLine("Exception: ${throwable.javaClass.name}")
        appendLine("Message: ${sanitize(throwable.message.orEmpty())}")
        appendLine("Stack trace:")
        appendLine(sanitize(throwable.stackTraceToString()))
    }
}
