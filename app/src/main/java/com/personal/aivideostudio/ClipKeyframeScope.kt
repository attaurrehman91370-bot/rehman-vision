package com.personal.aivideostudio

/** Keeps newly-created keyframes isolated to their clip while retaining legacy project-wide frames. */
internal object ClipKeyframeScope {
    data class Entry(val timeMs: Long, val clipId: String, val origin: String)

    fun isVisible(frameClipId: String, selectedClipId: String): Boolean =
        frameClipId.isBlank() || frameClipId == selectedClipId

    fun hasManualAt(entries: List<Entry>, timeMs: Long, selectedClipId: String): Boolean =
        entries.any {
            it.timeMs == timeMs &&
                (it.clipId.isBlank() || it.clipId == selectedClipId) &&
                it.origin == "manual"
        }
}
