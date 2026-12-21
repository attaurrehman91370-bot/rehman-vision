package com.personal.aivideostudio

import androidx.media3.common.util.UnstableApi
import androidx.media3.transformer.Transformer

@UnstableApi
internal object ExportCoordinator {
    @Volatile var transformer: Transformer? = null
}
