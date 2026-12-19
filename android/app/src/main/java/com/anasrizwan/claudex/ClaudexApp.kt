package com.anasrizwan.claudex

import android.app.Application
import java.io.File

class ClaudexApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Save the last crash so the app can show it on the next start.
        val prev = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { t, e ->
            CrashLog.save(this, e, true)
            prev?.uncaughtException(t, e)
        }
        Lock.init(this)
        Hub.init(this)
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        Hub.trim(level)
    }
}
