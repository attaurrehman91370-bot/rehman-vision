package com.personal.aivideostudio

import java.io.File

/** Deletes only expired, app-owned transition frames and incomplete silence-export temp files. */
internal object ExportTempFileCleanup {
    const val TRANSITION_TAIL_PREFIX = "vcs-transition-tail-"
    private const val TRANSITION_TAIL_SUFFIX = ".png"
    const val DEFAULT_MAX_AGE_MS = 24L * 60L * 60L * 1000L
    private const val SILENCE_TEMP_PREFIX = "silence-"
    private const val SILENCE_TEMP_SUFFIX = ".wav.tmp"
    private const val SILENCE_FILE_SUFFIX = ".wav"

    fun isExpiredTransitionTail(
        name: String,
        lastModifiedMs: Long,
        nowMs: Long,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS
    ): Boolean {
        if (!name.startsWith(TRANSITION_TAIL_PREFIX) || !name.endsWith(TRANSITION_TAIL_SUFFIX)) return false
        if (lastModifiedMs <= 0L || nowMs < lastModifiedMs || maxAgeMs < 0L) return false
        return nowMs - lastModifiedMs >= maxAgeMs
    }

    fun isExpiredOwnedExportTemp(
        name: String,
        lastModifiedMs: Long,
        nowMs: Long,
        maxAgeMs: Long = DEFAULT_MAX_AGE_MS
    ): Boolean {
        val ownedSilenceTemp = name.startsWith(SILENCE_TEMP_PREFIX) &&
            (name.endsWith(SILENCE_TEMP_SUFFIX) || name.endsWith(SILENCE_FILE_SUFFIX))
        if (!ownedSilenceTemp) return false
        if (lastModifiedMs <= 0L || nowMs < lastModifiedMs || maxAgeMs < 0L) return false
        return nowMs - lastModifiedMs >= maxAgeMs
    }

    fun cleanup(cacheDirectory: File, nowMs: Long, maxAgeMs: Long = DEFAULT_MAX_AGE_MS): Int {
        return cacheDirectory.listFiles()
            ?.count { file ->
                file.isFile &&
                    (isExpiredTransitionTail(file.name, file.lastModified(), nowMs, maxAgeMs) ||
                        isExpiredOwnedExportTemp(file.name, file.lastModified(), nowMs, maxAgeMs)) &&
                    file.delete()
            } ?: 0
    }
}
