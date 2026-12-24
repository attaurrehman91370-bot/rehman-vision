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
    @Test fun rerunRemovesOnlyAutomaticFramesFromSelectedClip() {
        assertTrue(ClipKeyframeScope.isAutoFrameForClip("clip-a", "auto", "clip-a"))
        assertFalse(ClipKeyframeScope.isAutoFrameForClip("clip-a", "manual", "clip-a"))
        assertFalse(ClipKeyframeScope.isAutoFrameForClip("clip-b", "auto", "clip-a"))
    }

    @Test fun generatedFrameNeverReplacesManualFrameAtSameTime() {
        val entries = listOf(
            ClipKeyframeScope.Entry(250, "clip-a", "manual"),
            ClipKeyframeScope.Entry(500, "clip-a", "auto")
        )
        assertFalse(ClipKeyframeScope.shouldAddGeneratedFrame(entries, 250, "clip-a"))
        assertTrue(ClipKeyframeScope.shouldAddGeneratedFrame(entries, 500, "clip-a"))
        assertTrue(ClipKeyframeScope.shouldAddGeneratedFrame(entries, 750, "clip-a"))
    }

}
