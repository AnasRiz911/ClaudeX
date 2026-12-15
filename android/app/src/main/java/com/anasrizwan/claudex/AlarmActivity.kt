package com.anasrizwan.claudex

import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.app.NotificationManagerCompat

/** Full-screen alarm shown over the lock screen when a session resets. */
class AlarmActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        val id = intent.getStringExtra("acc") ?: ""
        val name = Hub.accounts.firstOrNull { it.id == id }?.name ?: "Claude"
        setContent {
            ClaudexTheme {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().padding(32.dp),
                        Arrangement.Center, Alignment.CenterHorizontally
                    ) {
                        Text("Session reset", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                        Spacer(Modifier.height(8.dp))
                        Text(name, style = MaterialTheme.typography.titleLarge)
                        Spacer(Modifier.height(32.dp))
                        Button({ stop(id); finish() }, Modifier.fillMaxWidth()) { Text("Dismiss") }
                        Spacer(Modifier.height(12.dp))
                        FilledTonalButton({
                            stop(id)
                            startActivity(Intent(this@AlarmActivity, MainActivity::class.java).putExtra("acc", id))
                            finish()
                        }, Modifier.fillMaxWidth()) { Text("Open account") }
                    }
                }
            }
        }
    }

    private fun stop(id: String) = NotificationManagerCompat.from(this).cancel(("al$id").hashCode())
}
