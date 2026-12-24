package com.personal.aivideostudio

/**
 * Classifies source container tracks without confusing a failed metadata read
 * with a confirmed video that has no embedded audio.
 */
internal object EmbeddedAudioTrackInspector {
    enum class Status {
        AUDIO_PRESENT,
        NO_AUDIO,
        INSPECTION_FAILED
    }

    data class Inspection(
        val audioTrackIndices: List<Int>,
        val status: Status,
        val failureType: String? = null
    ) {
        val hasAudioTrack: Boolean get() = status == Status.AUDIO_PRESENT
        val audioTrackCount: Int get() = audioTrackIndices.size
    }

    fun inspect(trackMimeTypes: List<String?>): Inspection {
        val indices = trackMimeTypes.mapIndexedNotNull { index, mime ->
            index.takeIf { mime?.startsWith("audio/", ignoreCase = true) == true }
        }
        return Inspection(
            audioTrackIndices = indices,
            status = if (indices.isEmpty()) Status.NO_AUDIO else Status.AUDIO_PRESENT
        )
    }

    fun inspectionFailed(failureType: String): Inspection =
        Inspection(
            audioTrackIndices = emptyList(),
            status = Status.INSPECTION_FAILED,
            failureType = failureType.takeIf { it.isNotBlank() }
        )

    /** A split source must have a known audio-track result before export planning. */
    fun canSafelyProcessSplit(inspection: Inspection, hasInternalSplits: Boolean): Boolean =
        !hasInternalSplits || inspection.status != Status.INSPECTION_FAILED
}
