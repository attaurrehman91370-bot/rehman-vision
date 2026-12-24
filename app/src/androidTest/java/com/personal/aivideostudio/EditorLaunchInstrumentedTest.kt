package com.personal.aivideostudio

import android.content.Intent
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class EditorLaunchInstrumentedTest {

    @Test
    fun launcherActivityStartsOnDevice() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assertEquals("com.personal.aivideostudio", context.packageName)

        val launchIntent = context.packageManager.getLaunchIntentForPackage(context.packageName)
        assertNotNull("Launcher activity must be registered", launchIntent)

        val activity = instrumentation.startActivitySync(
            launchIntent!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
        instrumentation.waitForIdleSync()
        assertEquals(MainActivity::class.java, activity::class.java)
        instrumentation.runOnMainSync { activity.finish() }
    }

    @Test
    fun transitionCatalogLoadsOnAndroidRuntime() {
        assertEquals(400, TransitionCatalog.all.size)
        assertEquals(5, TransitionCatalog.categories.size)
        assertNotNull(TransitionCatalog.find("Flash · Balanced"))
    }
}
