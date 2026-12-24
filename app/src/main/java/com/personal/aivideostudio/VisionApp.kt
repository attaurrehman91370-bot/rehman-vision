package com.personal.aivideostudio

import android.app.Application

class VisionApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashReporter.install(this)
    }
}
