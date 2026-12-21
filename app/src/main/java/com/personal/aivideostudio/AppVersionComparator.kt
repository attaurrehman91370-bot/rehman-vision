package com.personal.aivideostudio

internal object AppVersionComparator {
    fun isNewer(remote: String, local: String): Boolean {
        val a = parts(remote)
        val b = parts(local)
        for (index in 0 until maxOf(a.size, b.size)) {
            val left = a.getOrElse(index) { 0 }
            val right = b.getOrElse(index) { 0 }
            if (left != right) return left > right
        }
        return false
    }

    private fun parts(value: String): List<Int> =
        value.trim().removePrefix("v").substringBefore("-").split(".").map { it.toIntOrNull() ?: 0 }
}
