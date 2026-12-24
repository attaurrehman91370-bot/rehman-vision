package com.personal.aivideostudio

import android.app.Activity
import android.content.Context
import android.os.PowerManager

/**
 * "Boost App" setting. When on, the window requests the highest refresh rate the display
 * offers and, where the device supports it, sustained-performance mode so the CPU is not
 * throttled during long editing sessions. The editor also pre-reads clip metadata off the
 * UI thread. It cannot make the device itself faster; it removes avoidable waiting.
 */
object PerformanceBoost {
    const val KEY = "performance.boost"
    private const val PREFS = "vcs_settings"

    fun isEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, true)

    fun apply(activity: Activity) {
        val enabled = isEnabled(activity)
        runCatching {
            val power = activity.getSystemService(Context.POWER_SERVICE) as? PowerManager
            if (power?.isSustainedPerformanceModeSupported == true) {
                activity.window.setSustainedPerformanceMode(enabled)
            }
        }
        runCatching {
            val params = activity.window.attributes
            params.preferredRefreshRate = if (enabled) {
                activity.display?.supportedModes?.maxOfOrNull { it.refreshRate } ?: 0f
            } else 0f
            activity.window.attributes = params
        }
    }
}
