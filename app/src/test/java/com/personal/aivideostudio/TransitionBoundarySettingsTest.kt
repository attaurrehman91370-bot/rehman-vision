package com.personal.aivideostudio

import org.junit.Assert.assertEquals
import org.junit.Test

class TransitionBoundarySettingsTest {
    @Test
    fun clipAndSplitBoundariesHaveIndependentKeys() {
        assertEquals("0", TransitionBoundarySettings.clipKey(0))
        assertEquals("1", TransitionBoundarySettings.clipKey(1))
        assertEquals("segment:0:1200", TransitionBoundarySettings.splitKey(0, 1200L))
        assertEquals("segment:0:2400", TransitionBoundarySettings.splitKey(0, 2400L))
        assertEquals("segment:1:1200", TransitionBoundarySettings.splitKey(1, 1200L))
    }

    @Test
    fun durationOverrideWinsOnlyForItsOwnBoundary() {
        val firstKey = TransitionBoundarySettings.durationSettingKey(TransitionBoundarySettings.clipKey(0))
        val secondKey = TransitionBoundarySettings.durationSettingKey(TransitionBoundarySettings.clipKey(1))

        assertEquals("edit.auto_transition_duration.0", firstKey)
        assertEquals("edit.auto_transition_duration.1", secondKey)
        assertEquals(700L, TransitionBoundarySettings.resolveDurationMs(700L, 250L, 500L))
        assertEquals(1100L, TransitionBoundarySettings.resolveDurationMs(1100L, 250L, 500L))
    }

    @Test
    fun storedDurationAndGlobalDefaultAreFallbacks() {
        assertEquals(800L, TransitionBoundarySettings.resolveDurationMs(null, 800L, 250L))
        assertEquals(250L, TransitionBoundarySettings.resolveDurationMs(null, null, 250L))
    }

    @Test
    fun durationIsClampedToSupportedRange() {
        assertEquals(50L, TransitionBoundarySettings.resolveDurationMs(10L, null, 250L))
        assertEquals(3000L, TransitionBoundarySettings.resolveDurationMs(5000L, null, 250L))
    }

    @Test
    fun regenerationUsesLatestBoundaryDurationOverrideOrCurrentGlobalDefault() {
        assertEquals(900L, TransitionBoundarySettings.regeneratedDurationMs(900L, 400L))
        assertEquals(650L, TransitionBoundarySettings.regeneratedDurationMs(null, 650L))
        assertEquals(50L, TransitionBoundarySettings.regeneratedDurationMs(1L, 650L))
        assertEquals(3000L, TransitionBoundarySettings.regeneratedDurationMs(4000L, 650L))
    }

    @Test
    fun manualOverridesAreKeptWhileAutomaticEntriesCanBeRegenerated() {
        assertEquals(true, TransitionBoundarySettings.isManualOverride("manual"))
        assertEquals(false, TransitionBoundarySettings.shouldRegenerateBoundary("manual"))
        assertEquals(true, TransitionBoundarySettings.shouldRegenerateBoundary("auto"))
        assertEquals(true, TransitionBoundarySettings.shouldRegenerateBoundary(null))
    }

    @Test
    fun manualDurationOverridesRemainIsolatedAcrossAdjacentBoundaries() {
        val keys = listOf(
            TransitionBoundarySettings.clipKey(0),
            TransitionBoundarySettings.clipKey(1),
            TransitionBoundarySettings.splitKey(0, 1_500L)
        )
        assertEquals(3, keys.distinct().size)

        val resolved = keys.mapIndexed { index, key ->
            val override = if (index == 1) 900L else null
            TransitionBoundarySettings.resolveDurationMs(override, null, 250L)
        }
        assertEquals(listOf(250L, 900L, 250L), resolved)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeClipBoundaryIndex() {
        TransitionBoundarySettings.clipKey(-1)
    }

    @Test(expected = IllegalArgumentException::class)
    fun rejectsNegativeSplitTime() {
        TransitionBoundarySettings.splitKey(0, -1L)
    }
}
