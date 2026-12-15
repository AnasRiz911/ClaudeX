package com.anasrizwan.claudex

import android.app.Application

class ClaudexApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Hub.init(this)
    }
}
