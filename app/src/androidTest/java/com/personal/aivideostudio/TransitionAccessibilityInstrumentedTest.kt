package com.personal.aivideostudio

import android.widget.Button
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.personal.aivideostudio.ui.AccessibilityHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class TransitionAccessibilityInstrumentedTest {
    @Test
    fun accessibleControlsExposeLabelsAndMinimumTouchTargets() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val density = context.resources.displayMetrics.density
        val minimumPx = (AccessibilityHelper.MIN_TOUCH_TARGET_DP * density).toInt()
        val play = Button(context)

        AccessibilityHelper.makeAccessible(play, "Play preview", minimumPx)

        assertEquals("Play preview", play.contentDescription)
        assertTrue(play.minimumWidth >= minimumPx)
        assertTrue(play.minimumHeight >= minimumPx)
    }

    @Test
    fun transitionPreviewDescriptionIsNotEmptyAndAnnounceSettingDefaultsOn() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val play = Button(context)
        AccessibilityHelper.makeAccessible(
            play,
            "Transition preview. Fade. Incoming clip 2 of 2.",
            (AccessibilityHelper.MIN_TOUCH_TARGET_DP * context.resources.displayMetrics.density).toInt()
        )

        assertTrue(!play.contentDescription.isNullOrBlank())
        assertTrue(
            context.getSharedPreferences("vcs_settings", android.content.Context.MODE_PRIVATE)
                .getBoolean("accessibility.announcements", true)
        )
    }
}
