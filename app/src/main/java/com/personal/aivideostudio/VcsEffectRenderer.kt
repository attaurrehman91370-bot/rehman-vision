package com.personal.aivideostudio

import androidx.media3.common.Effect
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Contrast
import androidx.media3.effect.GaussianBlur
import androidx.media3.effect.HslAdjustment
import androidx.media3.effect.RgbFilter

/**
 * Maps catalog entries to real Media3 frame effects. Only families with a real
 * renderer are included in the catalog; no name-only aliases are exposed.
 */
@OptIn(UnstableApi::class)
internal object VcsEffectRenderer {
    fun effectivePresetId(projectId: String?, clipId: String?, previewId: String? = null): String {
        return listOf(previewId, clipId, projectId)
            .firstOrNull { !it.isNullOrBlank() && VcsEffectCatalog.find(it) != null }
            .orEmpty()
    }

    fun effectsFor(preset: VcsEffectCatalog.Preset): List<Effect> {
        val amount = preset.intensity.coerceIn(0.12f, 0.95f)
        val secondary = preset.secondary.coerceIn(-0.7f, 0.7f)
        return when (preset.family) {
            VcsEffectCatalog.Family.CONTRAST ->
                listOf(Contrast((amount * 0.85f).coerceIn(0.08f, 0.8f)))
            VcsEffectCatalog.Family.SOFT_BLUR ->
                listOf(GaussianBlur((1.5f + amount * 18f).coerceIn(1.5f, 19f)))
            VcsEffectCatalog.Family.MONOCHROME ->
                listOf(RgbFilter.createGrayscaleFilter())
            VcsEffectCatalog.Family.COLOR_GRADE -> buildList {
                add(HslAdjustment.Builder()
                    .adjustSaturation((secondary * 55f + amount * 18f).coerceIn(-60f, 70f))
                    .adjustLightness((secondary * 14f).coerceIn(-12f, 12f))
                    .build())
                add(Contrast((amount * 0.45f).coerceIn(0.05f, 0.45f)))
            }
            else -> emptyList()
        }
    }
}
