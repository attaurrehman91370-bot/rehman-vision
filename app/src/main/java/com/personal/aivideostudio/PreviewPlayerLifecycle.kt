package com.personal.aivideostudio

/**
 * Owns the Activity-facing lifecycle transitions for editor preview players.
 * Pausing never releases the current media item, so returning to the editor
 * does not require rebuilding the preview. Destruction releases resources once.
 */
internal class PreviewPlayerLifecycle(
    private val pausePlayback: () -> Unit,
    private val releasePlayback: () -> Unit
) {
    private var paused = true
    private var destroyed = false

    fun onResume() {
        if (!destroyed) paused = false
    }

    fun onPause() {
        if (destroyed || paused) return
        paused = true
        pausePlayback()
    }

    fun onStop() = onPause()

    fun onDestroy() {
        if (destroyed) return
        if (!paused) {
            paused = true
            pausePlayback()
        }
        destroyed = true
        releasePlayback()
    }

    fun isPlaybackAllowed(): Boolean = !paused && !destroyed

    internal fun isDestroyed(): Boolean = destroyed
}
