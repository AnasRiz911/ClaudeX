package com.anasrizwan.claudex

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL

/** Checks GitHub Releases (tags "android-vX.Y.Z") and installs the new APK. */
object Updater {
    data class Rel(val version: String, val apkUrl: String, val notes: String)

    private const val API = "https://api.github.com/repos/AnasRiz911/ClaudeX/releases?per_page=20"

    suspend fun latest(): Rel? = withContext(Dispatchers.IO) {
        runCatching {
            val c = URL(API).openConnection() as HttpURLConnection
            c.setRequestProperty("Accept", "application/vnd.github+json")
            c.connectTimeout = 10_000; c.readTimeout = 10_000
            val arr = JSONArray(c.inputStream.bufferedReader().readText())
            for (i in 0 until arr.length()) {
                val r = arr.getJSONObject(i)
                val tag = r.getString("tag_name")
                if (r.optBoolean("draft") || !tag.startsWith("android-v")) continue
                val assets = r.getJSONArray("assets")
                for (j in 0 until assets.length()) {
                    val a = assets.getJSONObject(j)
                    if (a.getString("name").endsWith(".apk")) {
                        return@runCatching Rel(tag.removePrefix("android-v"), a.getString("browser_download_url"), r.optString("body"))
                    }
                }
            }
            null
        }.getOrNull()
    }

    /** Returns the release only when it is newer than the installed version. */
    suspend fun check(): Rel? = latest()?.takeIf { newer(it.version, BuildConfig.VERSION_NAME) }

    fun newer(a: String, b: String): Boolean {
        val x = a.split(".").map { it.toIntOrNull() ?: 0 }
        val y = b.split(".").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val d = (x.getOrElse(i) { 0 }) - (y.getOrElse(i) { 0 })
            if (d != 0) return d > 0
        }
        return false
    }

    fun download(ctx: Context, rel: Rel) {
        val dm = ctx.getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
        val id = dm.enqueue(
            DownloadManager.Request(Uri.parse(rel.apkUrl))
                .setTitle("ClaudeX ${rel.version}")
                .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                .setDestinationInExternalFilesDir(ctx, Environment.DIRECTORY_DOWNLOADS, "ClaudeX-${rel.version}.apk")
        )
        val rx = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return
                runCatching { c.applicationContext.unregisterReceiver(this) }
                install(c, dm.getUriForDownloadedFile(id))
            }
        }
        ContextCompat.registerReceiver(
            ctx.applicationContext, rx, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED
        )
    }

    private fun install(c: Context, uri: Uri?) {
        if (uri == null) return
        if (!c.packageManager.canRequestPackageInstalls()) {
            c.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${c.packageName}"))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
            return
        }
        c.startActivity(
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}
