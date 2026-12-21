package com.personal.aivideostudio

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.view.ViewCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat

class MainActivity : Activity() {

    private enum class Screen {
        HOME,
        EDITOR,
        SETTINGS
    }

    private lateinit var screenContainer: LinearLayout
    private var currentScreen = Screen.HOME

    companion object {
        private const val MIN_TOUCH_TARGET_DP = 48
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        window.statusBarColor = Color.BLACK
        window.navigationBarColor = Color.BLACK
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isStatusBarContrastEnforced = false
            window.isNavigationBarContrastEnforced = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val attributes = window.attributes
            attributes.layoutInDisplayCutoutMode =
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            window.attributes = attributes
        }

        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = false
            isAppearanceLightNavigationBars = false
        }

        screenContainer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.BLACK)
            setPadding(dp(24), dp(24), dp(24), dp(24))
            contentDescription = getString(R.string.app_name)
        }

        setContentView(screenContainer)

        ViewCompat.setOnApplyWindowInsetsListener(screenContainer) { view, insets ->
            val safeInsets = insets.getInsets(
                WindowInsetsCompat.Type.systemBars() or
                    WindowInsetsCompat.Type.displayCutout()
            )
            view.setPadding(
                dp(24) + safeInsets.left,
                dp(24) + safeInsets.top,
                dp(24) + safeInsets.right,
                dp(24) + safeInsets.bottom
            )
            insets
        }

        renderScreen()
    }

    private fun renderScreen() {
        screenContainer.removeAllViews()

        val titleText = when (currentScreen) {
            Screen.HOME -> getString(R.string.home_title)
            Screen.EDITOR -> getString(R.string.editor_title)
            Screen.SETTINGS -> getString(R.string.settings_title)
        }

        val placeholderText = when (currentScreen) {
            Screen.HOME -> getString(R.string.home_placeholder)
            Screen.EDITOR -> getString(R.string.editor_placeholder)
            Screen.SETTINGS -> getString(R.string.settings_placeholder)
        }

        val title = TextView(this).apply {
            text = titleText
            textSize = 24f
            setTextColor(Color.WHITE)
            contentDescription = titleText
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }

        val placeholder = TextView(this).apply {
            text = placeholderText
            textSize = 16f
            setTextColor(Color.LTGRAY)
            contentDescription = placeholderText
            setPadding(0, dp(20), 0, dp(20))
        }

        screenContainer.addView(
            title,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )
        screenContainer.addView(
            placeholder,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        )

        when (currentScreen) {
            Screen.HOME -> {
                addActionButton(R.string.open_editor, "Open Editor") {
                    navigateTo(Screen.EDITOR)
                }
                addActionButton(R.string.open_settings, "Open Settings") {
                    navigateTo(Screen.SETTINGS)
                }
            }
            Screen.EDITOR, Screen.SETTINGS -> {
                addActionButton(R.string.back_to_home, "Back to Home") {
                    navigateTo(Screen.HOME)
                }
            }
        }

        screenContainer.announceForAccessibility(titleText)
    }

    private fun addActionButton(
        labelResource: Int,
        accessibilityLabel: String,
        action: () -> Unit
    ) {
        val button = Button(this).apply {
            text = getString(labelResource)
            contentDescription = accessibilityLabel
            isAllCaps = false
            minHeight = dp(MIN_TOUCH_TARGET_DP)
            minWidth = dp(MIN_TOUCH_TARGET_DP)
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                setColor(Color.BLACK)
                setStroke(dp(1), Color.DKGRAY)
                cornerRadius = dp(8).toFloat()
            }
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                action()
            }
        }

        val params = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            dp(MIN_TOUCH_TARGET_DP)
        )
        params.topMargin = dp(12)
        screenContainer.addView(button, params)
    }

    private fun navigateTo(screen: Screen) {
        currentScreen = screen
        renderScreen()
    }

    @Deprecated("Deprecated in Android API 33; retained for broad platform compatibility.")
    override fun onBackPressed() {
        if (currentScreen != Screen.HOME) {
            navigateTo(Screen.HOME)
        } else {
            super.onBackPressed()
        }
    }

    private fun dp(value: Int): Int =
        (value * resources.displayMetrics.density).toInt()
}
