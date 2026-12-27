package com.personal.aivideostudio

import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Transformer
import java.lang.ref.WeakReference

@UnstableApi
internal object ExportCoordinator {
    @Volatile private var transformerRef: WeakReference<Transformer>? = null
    @Volatile private var cancellationGuardRef: WeakReference<ExportCancellationGuard>? = null

    var transformer: Transformer?
        get() = transformerRef?.get()
        set(value) {
            transformerRef = value?.let(::WeakReference)
        }

    var cancellationGuard: ExportCancellationGuard?
        get() = cancellationGuardRef?.get()
        set(value) {
            cancellationGuardRef = value?.let(::WeakReference)
        }

    fun cancelCurrentExport() {
        cancellationGuard?.cancel()
        transformer?.cancel()
    }
}
