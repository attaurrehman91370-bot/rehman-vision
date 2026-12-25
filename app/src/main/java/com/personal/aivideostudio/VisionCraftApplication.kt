package com.personal.aivideostudio

import android.app.Application

class VisionCraftApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashDiagnostics.install(this)
    }
}
