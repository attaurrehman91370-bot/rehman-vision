package com.personal.aivideostudio

import kotlin.math.max

internal object AutoReframeTracker {
    data class Point(val timeMs: Long, val x: Float, val y: Float)
    data class Crop(val scale: Float, val translateX: Float, val translateY: Float)

    fun smooth(points: List<Point>, follow: Float = 0.35f): List<Point> {
        if (points.isEmpty()) return emptyList()
        val factor = follow.coerceIn(0.05f, 1f)
        val sorted = points.sortedBy { it.timeMs }
        val result = ArrayList<Point>(sorted.size)
        var x = sorted.first().x.coerceIn(0f, 1f)
        var y = sorted.first().y.coerceIn(0f, 1f)
        result.add(Point(sorted.first().timeMs, x, y))
        for (point in sorted.drop(1)) {
            x += (point.x.coerceIn(0f, 1f) - x) * factor
            y += (point.y.coerceIn(0f, 1f) - y) * factor
            result.add(Point(point.timeMs, x, y))
        }
        return result
    }

    fun at(points: List<Point>, timeMs: Long): Point? {
        if (points.isEmpty()) return null
        val before = points.lastOrNull { it.timeMs <= timeMs }
        val after = points.firstOrNull { it.timeMs >= timeMs }
        if (before == null) return after
        if (after == null || after.timeMs <= before.timeMs) return before
        val t = ((timeMs - before.timeMs).toFloat() / (after.timeMs - before.timeMs)).coerceIn(0f, 1f)
        return Point(timeMs, before.x + (after.x - before.x) * t, before.y + (after.y - before.y) * t)
    }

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
