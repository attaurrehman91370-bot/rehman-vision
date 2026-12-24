package com.personal.aivideostudio

import java.io.File

/** Deletes only expired, app-owned transition frame files from the cache directory. */
internal object ExportTempFileCleanup {
    const val TRANSITION_TAIL_PREFIX = "vcs-transition-tail-"
    private const val TRANSITION_TAIL_SUFFIX = ".png"
    const val DEFAULT_MAX_AGE_MS = 24L * 60L * 60L * 1000L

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

    fun cleanup(cacheDirectory: File, nowMs: Long, maxAgeMs: Long = DEFAULT_MAX_AGE_MS): Int {
        return cacheDirectory.listFiles()
            ?.count { file ->
                file.isFile &&
                    isExpiredTransitionTail(file.name, file.lastModified(), nowMs, maxAgeMs) &&
                    file.delete()
            } ?: 0
    }
}
