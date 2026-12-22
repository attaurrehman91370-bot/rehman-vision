package com.personal.aivideostudio

internal object SceneChangeDetector {
    data class Sample(val timeMs: Long, val difference: Float)

    fun detect(
        samples: List<Sample>,
        minSceneDurationMs: Long = 700L,
        threshold: Float = 0.38f
    ): List<Long> {
        if (samples.size < 3) return emptyList()
        val ordered = samples.filter { it.timeMs > 0L && it.difference.isFinite() }
            .sortedBy { it.timeMs }
        if (ordered.size < 3) return emptyList()
        val candidates = mutableListOf<Sample>()
        for (index in 1 until ordered.lastIndex) {
            val current = ordered[index]
            val before = ordered[index - 1].difference
            val after = ordered[index + 1].difference
            if (current.difference >= threshold &&
                current.difference >= before &&
                current.difference >= after
            ) candidates.add(current)
        }
        val selected = mutableListOf<Sample>()
        for (candidate in candidates.sortedByDescending { it.difference }) {
            val nearby = selected.indexOfFirst {
                kotlin.math.abs(it.timeMs - candidate.timeMs) < minSceneDurationMs
            }
            if (nearby < 0) selected.add(candidate)
            else if (candidate.difference > selected[nearby].difference) selected[nearby] = candidate
        }
        return selected.map { it.timeMs }.sorted()
    }
}
