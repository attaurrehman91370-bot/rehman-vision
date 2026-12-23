package com.personal.aivideostudio

import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.util.UnstableApi

/**
 * Selects effects that can safely run on one continuous embedded-audio lane.
 *
 * Silence removal deletes PCM frames without changing the video clock. It must
 * not run on a continuous split-video source lane, because that would move every
 * later audio sample earlier than its matching video frame. Speed processors
 * are retained: the matching video speed effect uses the same source clock.
 */
@UnstableApi
internal object ContinuousSourceAudioEffectPolicy {
    data class Selection(
        val processors: List<AudioProcessor>,
        val skippedEffectNames: List<String>
    )

    fun preserveVideoTimeline(effects: List<AudioProcessor>): Selection {
        val skipped = effects.filterIsInstance<SilenceRemovalAudioProcessor>()
        val retained = effects.filterNot { it is SilenceRemovalAudioProcessor }
        return Selection(
            processors = retained,
            skippedEffectNames = List(skipped.size) { "Silence Remover" }
        )
    }
}
