package com.anasrizwan.claudex

import android.Manifest
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.webkit.WebChromeClient
import androidx.fragment.app.FragmentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat

class MainActivity : FragmentActivity() {
    private val picker = registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        Hub.fileCallback?.onReceiveValue(WebChromeClient.FileChooserParams.parseResult(r.resultCode, r.data))
        Hub.fileCallback = null
    }
    private val notifPerm = registerForActivityResult(ActivityResultContracts.RequestPermission()) { startMonitor() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        Lock.applySecure(this, Lock.enabled && Lock.secure)
        Hub.chooser = { picker.launch(it) }
        handle(intent)
        if (Build.VERSION.SDK_INT >= 33) notifPerm.launch(Manifest.permission.POST_NOTIFICATIONS) else startMonitor()
        setContent { ClaudexTheme { App() } }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent?) {
        i?.getStringExtra("acc")?.let { id -> if (Hub.accounts.any { it.id == id }) Hub.select(id) }
    }

    private fun startMonitor() {
        if (Hub.monitor) ContextCompat.startForegroundService(this, Intent(this, MonitorService::class.java))
    }

    override fun onStart() {
        super.onStart()
        Lock.onForeground()
    }

    override fun onStop() {
        if (!isChangingConfigurations) Lock.onBackground()
        super.onStop()
    }

    override fun onDestroy() {
        Hub.chooser = null
        Hub.detachAll()
        super.onDestroy()
    }
}
