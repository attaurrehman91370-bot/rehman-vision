package com.personal.aivideostudio

/** Shared keyframe interpolation used by preview and export. */
internal object KeyframeInterpolator {
    data class Point(
        val timeMs: Long,
        val zoom: Int,
        val x: Int,
        val y: Int,
        val rotation: Int,
        val opacity: Int,
        val easing: String
    )

    data class Transform(
        val timeMs: Long,
        val zoom: Int,
        val x: Int,
        val y: Int,
        val rotation: Int,
        val opacity: Int,
        val easing: String
    )

    fun at(points: List<Point>, timeMs: Long): Transform? =
        atSorted(points.sortedBy { it.timeMs }, timeMs)

    /**
     * Interpolates an already time-sorted list without sorting or scanning it
     * on every playback frame. Callers must keep the list ordered by timeMs.
     */
    fun atSorted(ordered: List<Point>, timeMs: Long): Transform? {
        if (ordered.isEmpty()) return null

        var low = 0
        var high = ordered.size
        while (low < high) {
            val mid = (low + high) ushr 1
            if (ordered[mid].timeMs < timeMs) low = mid + 1 else high = mid
        }
        val firstAtOrAfter = low

        if (firstAtOrAfter < ordered.size && ordered[firstAtOrAfter].timeMs == timeMs) {
            var upperLow = firstAtOrAfter
            var upperHigh = ordered.size
            while (upperLow < upperHigh) {
                val mid = (upperLow + upperHigh) ushr 1
                if (ordered[mid].timeMs <= timeMs) upperLow = mid + 1 else upperHigh = mid
            }
            return ordered[upperLow - 1].toTransform()
        }

        val before = ordered.getOrNull(firstAtOrAfter - 1)
        val after = ordered.getOrNull(firstAtOrAfter)
        if (before == null && after != null) return after.toTransform()
        if (after == null && before != null) return before.toTransform()
        if (before == null || after == null || after.timeMs <= before.timeMs) {
            return (before ?: after)?.toTransform()
        }
        var progress = ((timeMs - before.timeMs).toFloat() /
            (after.timeMs - before.timeMs).toFloat()).coerceIn(0f, 1f)
        progress = when (before.easing) {
            "Ease In" -> progress * progress
            "Ease Out" -> 1f - (1f - progress) * (1f - progress)
            else -> progress
        }
        return Transform(
            timeMs,
            (before.zoom + (after.zoom - before.zoom) * progress).toInt(),
            (before.x + (after.x - before.x) * progress).toInt(),
            (before.y + (after.y - before.y) * progress).toInt(),
            (before.rotation + (after.rotation - before.rotation) * progress).toInt(),
            (before.opacity + (after.opacity - before.opacity) * progress).toInt(),
            before.easing
        )
    }

    private fun Point.toTransform() = Transform(timeMs, zoom, x, y, rotation, opacity, easing)
}
