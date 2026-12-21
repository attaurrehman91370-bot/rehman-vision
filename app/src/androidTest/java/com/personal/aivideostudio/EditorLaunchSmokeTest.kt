package com.personal.aivideostudio

import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorLaunchSmokeTest {
    @Test
    fun editorRendersPreviewTimelineAndExportActionWithoutMedia() {
        ActivityScenario.launch(EditorActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                val root = activity.findViewById<ViewGroup>(android.R.id.content).getChildAt(0) as ViewGroup
                assertNotNull(root)
                assertTrue(root.contentDescription.toString().contains("editor", ignoreCase = true))
                assertNotNull(findText(root, "Export"))
                assertNotNull(findText(root, "Main Video"))
                assertNotNull(findText(root, "VIDEO PREVIEW"))
            }
        }
    }

    private fun findText(view: View, expected: String): TextView? {
        if (view is TextView && view.text.toString().contains(expected, ignoreCase = true)) return view
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                findText(view.getChildAt(index), expected)?.let { return it }
            }
        }
        return null
    }
}
