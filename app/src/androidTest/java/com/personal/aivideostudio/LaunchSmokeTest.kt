package com.personal.aivideostudio

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchSmokeTest {

    private fun countByDescription(activity: MainActivity, text: String): Int {
        val found = ArrayList<View>()
        activity.window.decorView.findViewsWithText(found, text, View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION)
        return found.size
    }

    @Test
    fun launchesPureBlackPortraitHomeWithThreeTabs() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content = activity.findViewById<ViewGroup>(android.R.id.content)
                val shell = content.getChildAt(0)

                assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)
                assertEquals(Color.BLACK, (shell.background as ColorDrawable).color)
                assertEquals(activity.getString(R.string.app_name), shell.contentDescription)

                assertTrue(countByDescription(activity, "New project. Create a video or photo project.") >= 1)
                assertEquals(1, countByDescription(activity, "Projects tab, selected"))
                assertEquals(1, countByDescription(activity, "Recent projects tab"))
                assertEquals(1, countByDescription(activity, "Settings tab"))
            }
        }
    }
}
