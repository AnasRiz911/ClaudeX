package com.anasrizwan.claudex

import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.IBinder
import androidx.core.app.NotificationCompat

/** Keeps the process alive so sessions keep being watched while the app is in the background. */
class MonitorService : Service() {
    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(this, Hub.CH_MONITOR)
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle("ClaudeX is watching your sessions")
            .setContentText("Tap to open the dashboard")
            .setContentIntent(open)
            .setOngoing(true)
            .build()
        // The system may restart this service while the app is in the background (for example right after an update).
        // Android 12+ then refuses foreground starts, which used to crash the app.
        try {
            startForeground(1, n)
        } catch (e: Exception) {
            stopSelf()
            return START_NOT_STICKY
        }
        Hub.catchUp()
        return START_STICKY
    }
}
