package com.personal.aivideostudio

import androidx.media3.common.util.UnstableApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

@UnstableApi
class ContinuousSourceAudioEffectPolicyTest {
    @Test
    fun removesSilenceRemovalFromContinuousEmbeddedAudioLane() {
        val silenceRemoval = SilenceRemovalAudioProcessor(500)
        val tone = AudioToneProcessor(2f, 0f, 0f, 0f)

        val selection = ContinuousSourceAudioEffectPolicy.preserveVideoTimeline(
            listOf(silenceRemoval, tone)
        )

        assertEquals(listOf("Silence Remover"), selection.skippedEffectNames)
        assertEquals(1, selection.processors.size)
        assertSame(tone, selection.processors.single())
    }

    @Test
    fun leavesTimelinePreservingEffectsUnchanged() {
        val tone = AudioToneProcessor(1f, -1f, 2f, 0.2f)

        val selection = ContinuousSourceAudioEffectPolicy.preserveVideoTimeline(listOf(tone))

        assertEquals(emptyList<String>(), selection.skippedEffectNames)
        assertSame(tone, selection.processors.single())
    }

    @Test
    fun preservesOriginalClipVolumeAndOtherTimelineSafeEffects() {
        val originalVolume = androidx.media3.common.audio.ChannelMixingAudioProcessor()
        val tone = AudioToneProcessor(2f, -1f, 1f, 0.2f)
        val spatial = AudioSpatialProcessor(20, 10, 120)

        val selection = ContinuousSourceAudioEffectPolicy.preserveVideoTimeline(
            listOf(originalVolume, tone, spatial)
        )

        assertTrue(selection.skippedEffectNames.isEmpty())
        assertEquals(3, selection.processors.size)
        assertSame(originalVolume, selection.processors[0])
        assertSame(tone, selection.processors[1])
        assertSame(spatial, selection.processors[2])
    }

    @Test
    fun handlesAnEmptyEffectList() {
        val selection = ContinuousSourceAudioEffectPolicy.preserveVideoTimeline(emptyList())

        assertTrue(selection.processors.isEmpty())
        assertEquals(emptyList<String>(), selection.skippedEffectNames)
    }
}
