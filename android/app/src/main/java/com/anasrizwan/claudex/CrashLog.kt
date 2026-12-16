package com.anasrizwan.claudex

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Saves crash reports on the device and builds the email / GitHub issue for sending them to the developer. */
object CrashLog {
    const val EMAIL = "anasrizz@proton.me"

    fun file(c: Context) = File(c.filesDir, "crash.txt")

    private fun header() =
        "ClaudeX ${BuildConfig.VERSION_NAME} (code ${BuildConfig.VERSION_CODE})\n" +
            "Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})\n" +
            "Device ${Build.MANUFACTURER} ${Build.MODEL}\n" +
            "Time ${SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.US).format(Date())}\n"

    fun save(c: Context, e: Throwable, fatal: Boolean) {
        runCatching {
            file(c).writeText(header() + (if (fatal) "Type: crash\n\n" else "Type: handled error\n\n") + e.stackTraceToString().take(7000))
        }
    }

    /** Keeps the first handled error only, so one bug does not bury the report. */
    fun saveOnce(c: Context, e: Throwable) { if (!file(c).exists()) save(c, e, false) }

    fun emailIntent(report: String): Intent =
        Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:"))
            .putExtra(Intent.EXTRA_EMAIL, arrayOf(EMAIL))
            .putExtra(Intent.EXTRA_SUBJECT, "ClaudeX crash report ${BuildConfig.VERSION_NAME}")
            .putExtra(Intent.EXTRA_TEXT, report)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

    fun githubUrl(report: String): String =
        "https://github.com/AnasRiz911/ClaudeX/issues/new?title=" + Uri.encode("Crash report ${BuildConfig.VERSION_NAME}") +
            "&body=" + Uri.encode("```\n" + report.take(3500) + "\n```")
}
