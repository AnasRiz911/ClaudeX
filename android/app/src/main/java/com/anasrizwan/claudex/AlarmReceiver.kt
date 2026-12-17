package com.anasrizwan.claudex

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Fires at the exact reset time, even when the phone is asleep, and starts the reset handling. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        intent.getStringExtra("acc")?.let { Hub.onAlarm(it) }
    }
}
