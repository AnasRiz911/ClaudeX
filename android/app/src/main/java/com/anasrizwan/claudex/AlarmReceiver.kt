package com.anasrizwan.claudex

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("acc")?.let { Hub.fireAlarm(it) }
    }
}
