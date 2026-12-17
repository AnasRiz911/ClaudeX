package com.anasrizwan.claudex

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequest
import androidx.work.PeriodicWorkRequest
import androidx.work.WorkManager
import androidx.work.Worker
import androidx.work.WorkerParameters
import java.util.concurrent.TimeUnit

/** Runs the catch-up routine when Android restarts the app: every 15 minutes, and as soon as any network exists. */
class RecoverWorker(ctx: Context, p: WorkerParameters) : Worker(ctx, p) {
    override fun doWork(): Result {
        Hub.recover()
        return Result.success()
    }
}

object Scheduler {
    /** Keep-alive: survives process death and reboots. */
    fun ensure(ctx: Context) {
        runCatching {
            WorkManager.getInstance(ctx).enqueueUniquePeriodicWork(
                "claudex-keepalive", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequest.Builder(RecoverWorker::class.java, 15, TimeUnit.MINUTES).build()
            )
        }
    }

    /** Something is waiting: run the catch-up the moment a connected network is available, even from a killed app. */
    fun whenOnline(ctx: Context) {
        runCatching {
            val req = OneTimeWorkRequest.Builder(RecoverWorker::class.java)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(ctx).enqueueUniqueWork("claudex-online", ExistingWorkPolicy.KEEP, req)
        }
    }
}
