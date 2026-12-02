package com.example.backdemo

import android.app.Application

class BackDemoApp : Application() {
    override fun onCreate() {
        super.onCreate()
        CrashLogger.install(this)
    }
}
