package com.personal.aivideostudio

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchSmokeTest {
    @Test
    fun launchesAmoledBlackHomeWithNewProjectAction() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)
                val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0)
                assertEquals(Color.BLACK, (root.background as ColorDrawable).color)
                assertEquals(activity.getString(R.string.app_name), root.contentDescription)
                val content = (root as ViewGroup).getChildAt(0) as FrameLayout
                assertTrue(content.childCount > 0)
                assertNotNull(content.getChildAt(0))
                assertEquals(View.VISIBLE, root.visibility)
            }
        }
    }
}