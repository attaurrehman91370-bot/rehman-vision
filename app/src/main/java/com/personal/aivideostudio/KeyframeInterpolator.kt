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

    fun at(points: List<Point>, timeMs: Long): Transform? {
        if (points.isEmpty()) return null
        val ordered = points.sortedBy { it.timeMs }
        val before = ordered.lastOrNull { it.timeMs <= timeMs }
        val after = ordered.firstOrNull { it.timeMs >= timeMs }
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
