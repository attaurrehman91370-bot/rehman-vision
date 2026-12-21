package com.personal.aivideostudio.ui

import android.view.HapticFeedbackConstants
import android.view.View

/**
 * Accessibility foundation shared by every screen.
 *
 * Rules for all future interactive elements:
 *  - minimum touch target is [MIN_TOUCH_TARGET_DP] x [MIN_TOUCH_TARGET_DP] dp
 *  - every interactive view must have a contentDescription
 *  - state changes are spoken with [announce] and confirmed with [tick]
 */
object AccessibilityHelper {

    /** Minimum touch target size token, in dp. Mirrors R.dimen.min_touch_target. */
    const val MIN_TOUCH_TARGET_DP = 48

    /** Speaks [message] through TalkBack (no-op when no screen reader is active). */
    fun announce(view: View, message: CharSequence) {
        @Suppress("DEPRECATION")
        view.announceForAccessibility(message)
    }

    /** Light haptic tick. Works even if the system haptic setting for touch is off for the view. */
    fun tick(view: View) {
        view.performHapticFeedback(
            HapticFeedbackConstants.CLOCK_TICK,
            HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
        )
    }

    /** Applies the minimum touch target and a mandatory content description to [view]. */
    fun makeAccessible(view: View, description: CharSequence, minSizePx: Int) {
        view.contentDescription = description
        view.minimumWidth = maxOf(view.minimumWidth, minSizePx)
        view.minimumHeight = maxOf(view.minimumHeight, minSizePx)
    }
}
