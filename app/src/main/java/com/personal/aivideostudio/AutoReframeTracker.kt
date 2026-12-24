package com.personal.aivideostudio

import kotlin.math.max

internal object AutoReframeTracker {
    data class Point(val timeMs: Long, val x: Float, val y: Float)
    data class Crop(val scale: Float, val translateX: Float, val translateY: Float)

    fun smooth(points: List<Point>, follow: Float = 0.35f): List<Point> {
        if (points.isEmpty()) return emptyList()
        val factor = follow.coerceIn(0.05f, 1f)
        val sorted = points.sortedBy { it.timeMs }
        // A three-sample median rejects isolated segmentation jumps before temporal smoothing.
        val filtered = sorted.mapIndexed { index, point ->
            if (index == 0 || index == sorted.lastIndex) point else {
                val previous = sorted[index - 1]
                val next = sorted[index + 1]
                Point(
                    point.timeMs,
                    median(previous.x, point.x, next.x),
                    median(previous.y, point.y, next.y)
                )
            }
        }
        val result = ArrayList<Point>(filtered.size)
        var x = filtered.first().x.coerceIn(0f, 1f)
        var y = filtered.first().y.coerceIn(0f, 1f)
        result.add(Point(filtered.first().timeMs, x, y))
        for (point in filtered.drop(1)) {
            x += (point.x.coerceIn(0f, 1f) - x) * factor
            y += (point.y.coerceIn(0f, 1f) - y) * factor
            result.add(Point(point.timeMs, x, y))
        }
        return result
    }

    private fun median(a: Float, b: Float, c: Float): Float =
        listOf(a, b, c).sorted()[1]

    fun at(points: List<Point>, timeMs: Long): Point? {
        if (points.isEmpty()) return null
        val before = points.lastOrNull { it.timeMs <= timeMs }
        val after = points.firstOrNull { it.timeMs >= timeMs }
        if (before == null) return after
        if (after == null || after.timeMs <= before.timeMs) return before
        val t = ((timeMs - before.timeMs).toFloat() / (after.timeMs - before.timeMs)).coerceIn(0f, 1f)
        return Point(timeMs, before.x + (after.x - before.x) * t, before.y + (after.y - before.y) * t)
    }

    /** Returns no crop when segmentation found no subject, preserving the complete source frame. */
    fun cropForSubject(subject: Point?, sourceRatio: Float, targetRatio: Float): Crop? =
        subject?.let { crop(it.x, it.y, sourceRatio, targetRatio) }

    fun crop(centerX: Float, centerY: Float, sourceRatio: Float, targetRatio: Float): Crop {
        require(sourceRatio.isFinite() && sourceRatio > 0f)
        require(targetRatio.isFinite() && targetRatio > 0f)
        val scale = max(targetRatio / sourceRatio, sourceRatio / targetRatio)
        val cropWidth = if (sourceRatio > targetRatio) 1f / scale else 1f
        val cropHeight = if (sourceRatio < targetRatio) 1f / scale else 1f
        val x = if (cropWidth < 1f) centerX.coerceIn(cropWidth / 2f, 1f - cropWidth / 2f) else 0.5f
        val y = if (cropHeight < 1f) centerY.coerceIn(cropHeight / 2f, 1f - cropHeight / 2f) else 0.5f
        return Crop(scale, (0.5f - x) * 2f * scale, (0.5f - y) * 2f * scale)
    }
}
