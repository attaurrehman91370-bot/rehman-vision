package com.personal.aivideostudio

import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Transformer

/**
 * Holds the active export engine independently of EditorActivity.
 *
 * The foreground service and notification actions must keep the Transformer and
 * cancellation guard strongly reachable if Android destroys the editor Activity
 * while an export is running. Every terminal export path clears these references.
 */
@UnstableApi
internal object ExportCoordinator {
    @Volatile
    var transformer: Transformer? = null

    @Volatile
    var cancellationGuard: ExportCancellationGuard? = null

    fun cancelCurrentExport() {
        cancellationGuard?.cancel()
        transformer?.cancel()
    }
}
