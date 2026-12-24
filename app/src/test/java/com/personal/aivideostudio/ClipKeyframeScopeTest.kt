package com.personal.aivideostudio

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ClipKeyframeScopeTest {
    @Test fun legacyFramesRemainVisibleToEveryClip() {
        assertTrue(ClipKeyframeScope.isVisible("", "clip-a"))
        assertTrue(ClipKeyframeScope.isVisible("", "clip-b"))
    }

    @Test fun clipScopedFramesDoNotLeakIntoOtherClips() {
        assertTrue(ClipKeyframeScope.isVisible("clip-a", "clip-a"))
        assertFalse(ClipKeyframeScope.isVisible("clip-a", "clip-b"))
    }

    @Test fun automaticRerunProtectsManualFramesOnly() {
        val entries = listOf(
            ClipKeyframeScope.Entry(100, "clip-a", "manual"),
            ClipKeyframeScope.Entry(100, "clip-a", "auto"),
            ClipKeyframeScope.Entry(100, "clip-b", "manual")
        )
        assertTrue(ClipKeyframeScope.hasManualAt(entries, 100, "clip-a"))
        assertFalse(ClipKeyframeScope.hasManualAt(entries, 200, "clip-a"))
    }
}
