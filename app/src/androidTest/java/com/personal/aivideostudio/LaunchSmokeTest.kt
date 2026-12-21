package com.personal.aivideostudio

import android.content.pm.ActivityInfo
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.core.app.ActivityScenario
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class LaunchSmokeTest {

    @Test
    fun launchesAmoledBlackPortraitHomeShell() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val content = activity.findViewById<ViewGroup>(android.R.id.content)
                val shell = content.getChildAt(0)

                assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, activity.requestedOrientation)
                assertEquals(Color.BLACK, (shell.background as ColorDrawable).color)
                assertEquals(
                    activity.getString(R.string.app_name),
                    shell.contentDescription
                )
                assertEquals(
                    activity.getString(R.string.home_title),
                    (shell as ViewGroup).getChildAt(0).let { (it as TextView).text.toString() }
                )
                assertEquals(View.VISIBLE, shell.visibility)
            }
        }
    }
}
