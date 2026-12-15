package com.anasrizwan.claudex

import android.Manifest
import android.annotation.SuppressLint
import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.webkit.ProfileStore
import androidx.webkit.WebViewCompat
import androidx.webkit.WebViewFeature
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.util.Calendar
import java.util.UUID

/** Owns every account, its isolated WebView session, live status polling and notifications. */
object Hub {
    const val CH_EVENTS = "events"
    const val CH_MONITOR = "monitor"
    private const val HOME = "https://claude.ai/"

    private lateinit var app: Application
    private lateinit var prefs: SharedPreferences
    private var started = false

    val accounts = mutableStateListOf<Account>()
    val live = mutableStateMapOf<String, Live>()
    var activeId by mutableStateOf<String?>(null)
    var monitor by mutableStateOf(true)
    var update by mutableStateOf<Updater.Rel?>(null)
    var isolated = true
        private set

    var fileCallback: ValueCallback<Array<Uri>>? = null
    var chooser: ((Intent) -> Unit)? = null

    private val views = HashMap<String, WebView>()
    private val lastClick = HashMap<String, Long>()
    private val handler = Handler(Looper.getMainLooper())

    fun init(a: Application) {
        if (started) return
        started = true
        app = a
        prefs = a.getSharedPreferences("claudex", 0)
        val arr = JSONArray(prefs.getString("accounts", "[]"))
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            accounts.add(Account(o.getString("id"), o.getString("name"), o.optBoolean("auto")))
        }
        activeId = prefs.getString("active", null)?.takeIf { id -> accounts.any { it.id == id } }
            ?: accounts.firstOrNull()?.id
        monitor = prefs.getBoolean("monitor", true)
        isolated = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        val nm = a.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CH_EVENTS, "Session events", NotificationManager.IMPORTANCE_HIGH)
        )
        nm.createNotificationChannel(
            NotificationChannel(CH_MONITOR, "Background monitor", NotificationManager.IMPORTANCE_LOW)
        )
        handler.postDelayed(tick, 4000)
    }

    private fun save() {
        val arr = JSONArray()
        accounts.forEach {
            arr.put(JSONObject().put("id", it.id).put("name", it.name).put("auto", it.autoContinue))
        }
        prefs.edit().putString("accounts", arr.toString()).putString("active", activeId).apply()
    }

    fun toggleMonitor(on: Boolean) {
        monitor = on
        prefs.edit().putBoolean("monitor", on).apply()
        val i = Intent(app, MonitorService::class.java)
        if (on) ContextCompat.startForegroundService(app, i) else app.stopService(i)
    }

    fun add(name: String) {
        val id = UUID.randomUUID().toString().replace("-", "")
        accounts.add(Account(id, name.trim().ifBlank { "Account ${accounts.size + 1}" }))
        activeId = id
        save()
    }

    fun select(id: String) { activeId = id; save() }

    fun rename(id: String, name: String) {
        val i = accounts.indexOfFirst { it.id == id }
        if (i >= 0 && name.isNotBlank()) { accounts[i] = accounts[i].copy(name = name.trim()); save() }
    }

    fun setAuto(id: String, on: Boolean) {
        val i = accounts.indexOfFirst { it.id == id }
        if (i >= 0) { accounts[i] = accounts[i].copy(autoContinue = on); save() }
    }

    fun remove(id: String) {
        views.remove(id)?.let { w ->
            (w.parent as? android.view.ViewGroup)?.removeView(w)
            w.destroy()
        }
        if (isolated) runCatching { ProfileStore.getInstance().deleteProfile(profile(id)) }
        accounts.removeAll { it.id == id }
        live.remove(id)
        if (activeId == id) activeId = accounts.firstOrNull()?.id
        save()
    }

    private fun profile(id: String) = "acc_$id"

    @SuppressLint("SetJavaScriptEnabled")
    fun view(a: Account): WebView = views.getOrPut(a.id) {
        val w = WebView(app)
        // Each account gets its own cookie jar / storage, so every sign-in stays separate.
        if (isolated) WebViewCompat.setProfile(w, profile(a.id))
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        w.webViewClient = WebViewClient()
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams
            ): Boolean {
                val c = chooser
                if (c == null) { cb.onReceiveValue(null); return true }
                fileCallback?.onReceiveValue(null)
                fileCallback = cb
                c(p.createIntent())
                return true
            }
        }
        w.loadUrl(HOME)
        w
    }

    /** Types text into the chat box of an account. The user still presses Send. */
    fun insertText(id: String, text: String) {
        val w = views[id] ?: return
        val js = "(function(t){var e=document.querySelector('div[contenteditable=\"true\"]')||" +
            "document.querySelector('textarea');if(!e)return;e.focus();" +
            "if(e.tagName==='TEXTAREA'){e.value=t}else{document.execCommand('insertText',false,t)}" +
            "e.dispatchEvent(new Event('input',{bubbles:true}));})(${JSONObject.quote(text)})"
        w.evaluateJavascript(js, null)
    }

    private val tick = object : Runnable {
        override fun run() {
            accounts.toList().forEach { poll(it) }
            handler.postDelayed(this, 5000)
        }
    }

    private fun poll(a: Account) {
        val w = views[a.id] ?: return
        w.evaluateJavascript(STATUS_JS) { raw ->
            val txt = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull() ?: return@evaluateJavascript
            val s = runCatching { JSONObject(txt) }.getOrNull() ?: return@evaluateJavascript
            val now = System.currentTimeMillis()
            val prev = live[a.id] ?: Live()
            val limit = s.optString("limit")
            val state = when {
                s.optString("url").isBlank() -> State.UNKNOWN
                s.optBoolean("login") -> State.SIGN_IN
                limit.isNotBlank() -> State.LIMIT
                s.optBoolean("working") -> State.WORKING
                else -> State.READY
            }
            var resetAt = 0L
            if (state == State.LIMIT) {
                resetAt = parseReset(limit, now)
                if (resetAt == 0L && prev.state == State.LIMIT) resetAt = prev.resetAt
            }
            live[a.id] = Live(state, s.optString("title"), resetAt, limit)

            if (prev.state == State.LIMIT && (state == State.READY || state == State.WORKING)) {
                notify(a, "${a.name}: limit reset", "This account can be used again.")
            }
            if (prev.state == State.WORKING && state == State.READY) {
                notify(a, "${a.name}: task finished", s.optString("title").ifBlank { "Claude stopped working." })
            }
            if (a.autoContinue && s.optBoolean("cont") && now - (lastClick[a.id] ?: 0L) > 15_000) {
                lastClick[a.id] = now
                w.evaluateJavascript(CLICK_CONTINUE_JS, null)
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun notify(a: Account, title: String, text: String) {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val i = Intent(app, MainActivity::class.java)
            .putExtra("acc", a.id)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(
            app, a.id.hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(app, CH_EVENTS)
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle(title).setContentText(text)
            .setContentIntent(pi).setAutoCancel(true).build()
        NotificationManagerCompat.from(app).notify((a.id + title).hashCode(), n)
    }

    /** Reads "resets in 2 hours 10 minutes" or "resets at 5:00 PM" from Claude's own message. */
    fun parseReset(t: String, now: Long): Long {
        val rel = Regex("reset\\w*\\s+in\\s+(?:(\\d+)\\s*h\\w*)?\\s*(?:and\\s+)?(?:(\\d+)\\s*m\\w*)?", RegexOption.IGNORE_CASE).find(t)
        if (rel != null && (rel.groupValues[1].isNotEmpty() || rel.groupValues[2].isNotEmpty())) {
            val h = rel.groupValues[1].toLongOrNull() ?: 0
            val m = rel.groupValues[2].toLongOrNull() ?: 0
            return now + (h * 60 + m) * 60_000
        }
        val at = Regex("reset\\w*\\s+(?:at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*([ap]m)?", RegexOption.IGNORE_CASE).find(t)
        if (at != null) {
            var h = at.groupValues[1].toInt()
            val m = at.groupValues[2].toIntOrNull() ?: 0
            val ap = at.groupValues[3].lowercase()
            if (ap == "pm" && h < 12) h += 12
            if (ap == "am" && h == 12) h = 0
            if (h > 23) return 0L
            val c = Calendar.getInstance().apply {
                timeInMillis = now
                set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0)
            }
            if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
            return c.timeInMillis
        }
        return 0L
    }

    private val STATUS_JS = """(function(){
var t=(document.body&&document.body.innerText)||'';
var bs=[].slice.call(document.querySelectorAll('button'));
function lab(b){return ((b.getAttribute('aria-label')||'')+' '+(b.innerText||'')).trim();}
var working=bs.some(function(b){return /^stop( response| generating)?/i.test(lab(b));});
var cont=bs.some(function(b){return /^continue${'$'}/i.test((b.innerText||'').trim());});
var m=t.match(/[^\n]*(usage limit|limit reached|reached (your|the) [^\n]{0,20}limit|out of (free )?messages)[^\n]*(\n[^\n]*reset[^\n]*)?/i);
return JSON.stringify({url:location.href,title:document.title,working:working,cont:cont,limit:m?m[0].slice(0,300):'',login:/^\/(login|logout)/.test(location.pathname)});
})()"""

    private val CLICK_CONTINUE_JS = """(function(){
var b=[].slice.call(document.querySelectorAll('button')).filter(function(x){return /^continue${'$'}/i.test((x.innerText||'').trim());})[0];
if(b)b.click();})()"""
}
