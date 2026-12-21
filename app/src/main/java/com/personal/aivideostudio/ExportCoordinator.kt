package com.personal.aivideostudio

import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Transformer

@UnstableApi
internal object ExportCoordinator {
    @Volatile var transformer: Transformer? = null
    @Volatile var isExporting: Boolean = false
        private set
    @Volatile var cancellationRequested: Boolean = false
        private set

    @Synchronized fun tryBegin(): Boolean {
        if (isExporting || transformer != null) return false
        cancellationRequested = false
        isExporting = true
        return true
    }

    @Synchronized fun requestCancel() {
        cancellationRequested = true
    }

    @Synchronized fun finish() {
        transformer = null
        isExporting = false
        cancellationRequested = false
    }
}
