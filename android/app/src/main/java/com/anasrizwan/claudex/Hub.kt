package com.anasrizwan.claudex

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.MutableContextWrapper
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.PowerManager
import android.net.NetworkCapabilities
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.OpenableColumns
import android.util.Base64
import android.view.ViewGroup
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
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
import java.io.File
import java.util.Calendar
import java.util.UUID

/** Owns every account, its isolated WebView session, live status polling, alarms and automation. */
object Hub {
    const val CH_EVENTS = "events"
    const val CH_MONITOR = "monitor"
    const val CH_ALARM = "alarm"
    private const val HOME = "https://claude.ai/"
    private const val USAGE_URL = "https://claude.ai/settings/usage"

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

    class ChooserReq(val params: WebChromeClient.FileChooserParams, val cb: ValueCallback<Array<Uri>>)
    var chooserReq by mutableStateOf<ChooserReq?>(null)
    var fileCallback: ValueCallback<Array<Uri>>? = null
    var chooser: ((Intent) -> Unit)? = null

    private val views = HashMap<String, WebView>()
    private val probes = HashMap<String, WebView>()
    private val lastClick = HashMap<String, Long>()
    private val lastReload = HashMap<String, Long>()
    private val lastAlarm = HashMap<String, Long>()
    private val scheduled = HashMap<String, Long>()
    private val handler = Handler(Looper.getMainLooper())

    fun init(a: Application) {
        if (started) return
        started = true
        app = a
        prefs = a.getSharedPreferences("claudex", 0)
        val mirror = File(a.filesDir, "accounts.json")
        val arr = JSONArray(prefs.getString("accounts", null) ?: runCatching { mirror.readText() }.getOrNull() ?: "[]")
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            val id = o.getString("id")
            val ps = ArrayList<Prompt>()
            val pa = o.optJSONArray("prompts")
            if (pa != null) {
                for (j in 0 until pa.length()) {
                    val q = pa.getJSONObject(j)
                    val fl = ArrayList<PFile>()
                    val fa = q.optJSONArray("files")
                    if (fa != null) {
                        for (k in 0 until fa.length()) {
                            val f = fa.getJSONObject(k)
                            fl.add(PFile(f.getString("id"), f.optString("name"), f.optString("mime")))
                        }
                    } else if (q.optString("file").isNotBlank()) {
                        fl.add(PFile(q.getString("id"), q.optString("file"), q.optString("mime")))  // single-file format of 1.1.x
                    }
                    ps.add(Prompt(q.getString("id"), q.optString("text"), fl))
                }
            } else if (o.optString("text").isNotBlank() || o.optString("file").isNotBlank()) {
                // migrate the single text/file of version 1.0.x into the prompt list
                val pid = UUID.randomUUID().toString().replace("-", "")
                val old = File(a.filesDir, "auto_$id")
                if (old.exists()) old.renameTo(File(a.filesDir, "auto_${id}_$pid"))
                ps.add(Prompt(pid, o.optString("text"), if (o.optString("file").isBlank()) emptyList() else listOf(PFile(pid, o.optString("file"), o.optString("mime")))))
            }
            accounts.add(
                Account(
                    id = id, name = o.getString("name"), autoContinue = o.optBoolean("auto"),
                    alarm = runCatching { AlarmMode.valueOf(o.optString("alarm", "OFF")) }.getOrDefault(AlarmMode.OFF),
                    resetSend = o.optBoolean("send"), prompts = ps, chainAlways = o.optBoolean("always")
                )
            )
        }
        activeId = prefs.getString("active", null)?.takeIf { id -> accounts.any { it.id == id } }
            ?: accounts.firstOrNull()?.id
        monitor = prefs.getBoolean("monitor", true)
        styling = prefs.getBoolean("style", true)
        // Remember everything between runs: usage and reset times, last known state and chat, sign-in check.
        accounts.forEach { ac ->
            var l = Live()
            prefs.getString("usg_${ac.id}", null)?.split("|")?.takeIf { it.size >= 4 }?.let { p ->
                l = l.copy(
                    fivePct = p[0].toFloatOrNull() ?: -1f, fiveAt = p[1].toLongOrNull() ?: 0L,
                    weekPct = p[2].toFloatOrNull() ?: -1f, weekAt = p[3].toLongOrNull() ?: 0L,
                    usageAt = p.getOrNull(4)?.toLongOrNull() ?: 0L
                )
            }
            prefs.getString("st_${ac.id}", null)?.let { js ->
                runCatching { JSONObject(js) }.getOrNull()?.let { o ->
                    val st = runCatching { State.valueOf(o.optString("s")) }.getOrDefault(State.UNKNOWN)
                    // A saved limit comes back from its own record; a saved "working" cannot be trusted after a restart.
                    l = l.copy(state = if (st == State.WORKING || st == State.LIMIT) State.READY else st, title = o.optString("t"))
                    val at = o.optLong("at")
                    if (at > 0) lastSeen[ac.id] = at
                }
            }
            live[ac.id] = l
            prefs.getString("sess_${ac.id}", null)?.split("|")?.takeIf { it.size == 2 }?.let {
                sessionInfo[ac.id] = (it[0] == "1") to (it[1].toLongOrNull() ?: 0L)
            }
        }
        isolated = WebViewFeature.isFeatureSupported(WebViewFeature.MULTI_PROFILE)
        val nm = a.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CH_EVENTS, "Session events", NotificationManager.IMPORTANCE_HIGH))
        nm.createNotificationChannel(NotificationChannel(CH_MONITOR, "Background monitor", NotificationManager.IMPORTANCE_LOW))
        nm.createNotificationChannel(
            NotificationChannel(CH_ALARM, "Reset alarm", NotificationManager.IMPORTANCE_HIGH).apply {
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM),
                    AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build()
                )
                enableVibration(true)
                lockscreenVisibility = Notification.VISIBILITY_PUBLIC
            }
        )
        // Reset actions that were waiting when the app last stopped.
        accounts.forEach { ac ->
            val t = prefs.getLong("pend_${ac.id}", 0L)
            if (t > 0L) pendingFire[ac.id] = t
        }
        logLines = runCatching { File(a.filesDir, "automation.log").readLines().takeLast(40) }.getOrDefault(emptyList())
        accounts.forEach { ac -> loadMeter(ac.id)?.let { meter[ac.id] = it } }
        accounts.forEach { ac -> if (prefs.getBoolean("chain_${ac.id}", false)) chain.add(ac.id) }  // running workflows continue after a restart
        // As soon as a working (validated) connection appears, catch up on everything that was waiting.
        runCatching {
            app.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                private var ok = false
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val good = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) && caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                    if (good && !ok) {
                        wakeFor(3 * 60_000)
                        handler.post {
                            isOnline = true
                            logThrottled("back", 60_000L, "connection is back, catching up")
                            catchUp()
                            handler.postDelayed({ checkNow() }, 3000)
                        }
                    }
                    ok = good
                }
                override fun onLost(network: Network) { ok = false; handler.post { isOnline = online() } }
            })
        }
        Scheduler.ensure(app)
        handler.postDelayed({ catchUp() }, 2500)
        hydrateLive()
        handler.postDelayed(tick, 4000)
        handler.postDelayed(usageTick, 12_000)
    }

    private fun save() {
        val arr = JSONArray()
        accounts.forEach {
            arr.put(
                JSONObject().put("id", it.id).put("name", it.name).put("auto", it.autoContinue)
                    .put("alarm", it.alarm.name).put("send", it.resetSend).put("always", it.chainAlways)
                    .put("prompts", JSONArray().also { pa -> it.prompts.forEach { q -> pa.put(JSONObject().put("id", q.id).put("text", q.text).put("files", JSONArray().also { fa -> q.files.forEach { f -> fa.put(JSONObject().put("id", f.id).put("name", f.name).put("mime", f.mime)) } })) } })
            )
        }
        prefs.edit().putString("accounts", arr.toString()).putString("active", activeId).commit()
        runCatching {
            val tmp = File(app.filesDir, "accounts.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(File(app.filesDir, "accounts.json"))
        }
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

    fun edit(id: String, f: (Account) -> Account) {
        val i = accounts.indexOfFirst { it.id == id }
        if (i < 0) return
        val n = f(accounts[i])
        accounts[i] = n
        if (n.alarm == AlarmMode.OFF) cancelAlarm(id)
        save()
    }

    fun rename(id: String, name: String) { if (name.isNotBlank()) edit(id) { it.copy(name = name.trim()) } }
    fun setAuto(id: String, on: Boolean) = edit(id) { it.copy(autoContinue = on) }

    /** Adds a step with text and up to 6 files (3 MB each). Everything stays on the device until the step is sent. */
    fun addPrompt(id: String, text: String, uris: List<Uri>): Boolean {
        if (uris.size > 6) return false
        val written = ArrayList<File>()
        val files = ArrayList<PFile>()
        val cr = app.contentResolver
        for (uri in uris) {
            val fid = UUID.randomUUID().toString().replace("-", "")
            val mime = cr.getType(uri) ?: "application/octet-stream"
            var name = "file"
            cr.query(uri, null, null, null, null)?.use { c ->
                if (c.moveToFirst()) {
                    val i = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (i >= 0) name = c.getString(i)
                }
            }
            val bytes = runCatching { cr.openInputStream(uri)?.use { it.readBytes() } }.getOrNull()
            if (bytes == null || bytes.size > 3 * 1024 * 1024) { written.forEach { it.delete() }; return false }
            val f = File(app.filesDir, "auto_${id}_$fid")
            f.writeBytes(bytes); written.add(f)
            files.add(PFile(fid, name, mime))
        }
        edit(id) { it.copy(prompts = it.prompts + Prompt(UUID.randomUUID().toString().replace("-", ""), text.trim(), files)) }
        return true
    }

    fun removePrompt(id: String, pid: String) {
        prefs.edit().remove("sent_$pid").apply()
        accounts.firstOrNull { it.id == id }?.prompts?.firstOrNull { it.id == pid }?.files?.forEach {
            File(app.filesDir, "auto_${id}_${it.id}").delete()
        }
        edit(id) { it.copy(prompts = it.prompts.filter { p -> p.id != pid }) }
    }

    fun movePrompt(id: String, pid: String, delta: Int) = edit(id) { a ->
        val l = a.prompts.toMutableList()
        val i = l.indexOfFirst { it.id == pid }
        val j = i + delta
        if (i < 0 || j !in l.indices) a else { val t = l[i]; l[i] = l[j]; l[j] = t; a.copy(prompts = l) }
    }

    fun remove(id: String) {
        lastUsed.remove(id); deaths.remove(id); setLim(id, null); pendingFire.remove(id)
        prefs.edit().remove("st_$id").remove("sess_$id").remove("usg_$id").remove("pend_$id").remove("meter_$id").remove("mh_$id").remove("mw_$id").apply(); sessionInfo.remove(id)
        cancelAlarm(id)
        app.filesDir.listFiles()?.filter { it.name.startsWith("auto_$id") }?.forEach { it.delete() }
        prefs.edit().remove("url_$id").apply()
        probes.remove(id)?.destroy()
        views.remove(id)?.let { w ->
            (w.parent as? ViewGroup)?.removeView(w)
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
    private const val MAX_LIVE = 3
    private val lastUsed = HashMap<String, Long>()
    private val deaths = HashMap<String, MutableList<Long>>()
    private var lowMemUntil = 0L
    private var ticks = 0
    /** Bumped when a WebView is destroyed so the screen re-attaches a fresh one. */
    var rev by mutableIntStateOf(0)
        private set

    /** Per-account page background colour (ARGB), so the area behind the dock matches Claude's page. */
    val pageBgMap = mutableStateMapOf<String, Int>()
    /** What the app sees per account (page state, usage request result), shown in Settings > Diagnostics. */
    val diag = mutableStateMapOf<String, String>()
    /** What the usage screen text looked like when read as a backup. */
    val probeNote = mutableStateMapOf<String, String>()
    /** Why an account has no usage figure yet, shown on its card. */
    val usageNote = mutableStateMapOf<String, String>()
    /** When each account's page was last read successfully. */
    val lastSeen = mutableStateMapOf<String, Long>()
    /** Result of the last sign-in check per account: (session active, when checked). Saved on the device. */
    val sessionInfo = mutableStateMapOf<String, Pair<Boolean, Long>>()
    var checking by mutableStateOf(false)
        private set
    var isOnline by mutableStateOf(true)
        private set
    var styling by mutableStateOf(true)
        private set
    private var themeCss = ""

    fun toggleStyling(on: Boolean) { styling = on; prefs.edit().putBoolean("style", on).apply() }

    /** Builds the CSS that restyles Claude's page with the app's colours (Material Expressive: big radii, tonal, soft shadow). */
    fun setTheme(primary: Int, outline: Int) {
        fun hex(c: Int) = String.format("#%06X", c and 0xFFFFFF)
        themeCss = """:root{--cx-primary:${hex(primary)};--cx-outline:${hex(outline)};}
::selection{background:color-mix(in srgb,var(--cx-primary) 35%,transparent)!important}
*{-webkit-tap-highlight-color:transparent;scrollbar-width:none}
::-webkit-scrollbar{display:none}
html{overscroll-behavior:none}
[contenteditable="true"],textarea{caret-color:var(--cx-primary)}
.cx-composer{border-radius:28px!important;border:1px solid color-mix(in srgb,var(--cx-outline) 55%,transparent)!important;box-shadow:0 8px 28px rgba(0,0,0,.28)!important;transition:box-shadow .25s,border-color .25s}
.cx-composer:focus-within{border-color:var(--cx-primary)!important;box-shadow:0 10px 34px rgba(0,0,0,.38)!important}"""
    }

    private fun styleJs(css: String): String = """(function(css){
var st=document.getElementById('cx-style');
if(!st){st=document.createElement('style');st.id='cx-style';(document.head||document.documentElement).appendChild(st);}
if(st.textContent!==css)st.textContent=css;
var ed=document.querySelector('div[contenteditable="true"],textarea');
var tag=null;
if(ed){var el=ed;for(var i=0;i<8&&el&&el!==document.body;i++){el=el.parentElement;if(!el)break;var cs=getComputedStyle(el);
if(parseFloat(cs.borderTopLeftRadius)>=8&&(cs.boxShadow!=='none'||parseFloat(cs.borderTopWidth)>0)){tag=el;break;}}}
[].slice.call(document.querySelectorAll('.cx-composer')).forEach(function(x){if(x!==tag)x.classList.remove('cx-composer');});
if(tag)tag.classList.add('cx-composer');
})(${JSONObject.quote(css)})"""

    private val UNSTYLE_JS = """(function(){var st=document.getElementById('cx-style');if(st)st.remove();
[].slice.call(document.querySelectorAll('.cx-composer')).forEach(function(x){x.classList.remove('cx-composer');});})()"""

    private fun applyStyle(w: WebView) {
        w.evaluateJavascript(if (styling && themeCss.isNotBlank()) styleJs(themeCss) else UNSTYLE_JS, null)
    }

    private fun parseBg(c: String): Int? {
        val m = Regex("rgba?\\((\\d+),\\s*(\\d+),\\s*(\\d+)(?:,\\s*([\\d.]+))?\\)").find(c) ?: return null
        if ((m.groupValues[4].toFloatOrNull() ?: 1f) < 0.5f) return null
        return android.graphics.Color.rgb(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
    }

    /** A link that leaves claude.ai, waiting for the user to choose Stay or Open in browser. */
    var external by mutableStateOf<String?>(null)

    private fun isClaudeHost(h: String?): Boolean {
        val x = h?.lowercase() ?: return false
        return x == "claude.ai" || x.endsWith(".claude.ai")
    }

    fun isClaudeUrl(u: String?): Boolean {
        if (u == null) return false
        val p = Uri.parse(u)
        return p.scheme == "https" && isClaudeHost(p.host)
    }

    /**
     * Tapping an account name always lands on Claude: if the page is anywhere else (error, other site) it goes to
     * the main Claude page, and tapping the already-open account again returns to the main page too.
     */
    /** Reloads an account's page, waking it first if it was put to sleep. */
    fun reload(id: String) {
        val w = views[id]
        if (w != null) reloadPage(id, w) else accounts.firstOrNull { it.id == id }?.let { view(it) }
    }

    fun tapAccount(id: String, onClaudeTab: Boolean) {
        val wasActive = activeId == id
        select(id)
        val w = views[id] ?: return  // a new page opens on the last chat or the main page
        if (!isClaudeUrl(w.url) || (wasActive && onClaudeTab)) w.loadUrl(HOME)
    }

    fun view(a: Account): WebView {
        lastUsed[a.id] = System.currentTimeMillis()
        val had = views.containsKey(a.id)
        val w = build(a)
        if (!had) handler.post { enforceCap() }
        return w
    }

    private fun destroyView(id: String) {
        views.remove(id)?.let { w ->
            (w.parent as? android.view.ViewGroup)?.removeView(w)
            runCatching { w.destroy() }
        }
        rev++
    }

    /** Many WebViews at once run the phone out of memory, so only a few stay loaded; the rest sleep and take turns. */
    private fun enforceCap() {
        while (views.size > MAX_LIVE) {
            val victim = views.keys.filter { it != activeId && live[it]?.state != State.WORKING }.minByOrNull { lastUsed[it] ?: 0L } ?: return
            destroyView(victim)
        }
    }

    /** Called by the system when memory is low: keep only the account on screen. */
    fun trim(level: Int) {
        if (level < 15) return
        lowMemUntil = System.currentTimeMillis() + 120_000
        views.keys.filter { it != activeId }.forEach { destroyView(it) }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun build(a: Account): WebView = views.getOrPut(a.id) {
        val w = WebView(MutableContextWrapper(app))
        suppressFinish[a.id] = System.currentTimeMillis() + 30_000
        // Each account gets its own cookie jar / storage, so every sign-in stays separate.
        if (isolated) WebViewCompat.setProfile(w, profile(a.id))
        w.settings.javaScriptEnabled = true
        w.settings.domStorageEnabled = true
        w.settings.mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
        w.isFocusable = true
        w.isFocusableInTouchMode = true
        w.webViewClient = object : WebViewClient() {
            override fun onPageFinished(v: WebView, url: String) { rememberUrl(a.id, url); applyStyle(v) }

            // Only claude.ai opens inside the app. Anything else asks first; odd schemes are blocked.
            override fun shouldOverrideUrlLoading(v: WebView, request: WebResourceRequest): Boolean {
                if (!request.isForMainFrame) return false
                val u = request.url
                if (u.scheme != "https" && u.scheme != "http") return true
                if (isClaudeHost(u.host)) return false
                external = u.toString()
                return true
            }

            // The WebView's renderer process was killed (usually out of memory). Returning true keeps the app alive.
            override fun onRenderProcessGone(v: WebView, detail: android.webkit.RenderProcessGoneDetail): Boolean {
                val now = System.currentTimeMillis()
                val l = deaths.getOrPut(a.id) { mutableListOf() }
                l.add(now); l.removeAll { now - it > 60_000 }
                lowMemUntil = now + 120_000
                destroyView(a.id)
                return true
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onShowFileChooser(
                v: WebView, cb: ValueCallback<Array<Uri>>, p: FileChooserParams
            ): Boolean {
                chooserReq?.cb?.onReceiveValue(null)
                chooserReq = ChooserReq(p, cb)
                return true
            }
        }
        w.loadUrl(prefs.getString("url_${a.id}", null)?.takeIf { it.startsWith("https://claude.ai/") } ?: HOME)
        w
    }

    /** Gives the WebView the Activity context while it is on screen (needed for keyboard and dialogs). */
    fun attach(w: WebView, ctx: Context) { (w.context as? MutableContextWrapper)?.baseContext = ctx }

    fun detachAll() {
        views.values.forEach {
            (it.parent as? ViewGroup)?.removeView(it)
            (it.context as? MutableContextWrapper)?.baseContext = app
        }
    }

    /** Types text into the chat box of an account. */
    fun insertText(id: String, text: String) {
        val w = views[id] ?: return
        val js = "(function(t){var e=document.querySelector('div[contenteditable=\"true\"]')||" +
            "document.querySelector('textarea');if(!e)return;e.focus();" +
            "if(e.tagName==='TEXTAREA'){e.value=t}else{document.execCommand('insertText',false,t)}" +
            "e.dispatchEvent(new Event('input',{bubbles:true}));})(${JSONObject.quote(text)})"
        w.evaluateJavascript(js, null)
    }

    private fun attachFile(id: String, pf: PFile) {
        val f = File(app.filesDir, "auto_${id}_${pf.id}")
        if (!f.exists()) return
        val b64 = Base64.encodeToString(f.readBytes(), Base64.NO_WRAP)
        val js = """(function(n,m,b){try{var s=atob(b),u=new Uint8Array(s.length);
for(var k=0;k<s.length;k++)u[k]=s.charCodeAt(k);
var file=new File([u],n,{type:m});var dt=new DataTransfer();dt.items.add(file);
var inp=document.querySelector('input[type=file]');if(!inp)return 'nofile';
inp.files=dt.files;inp.dispatchEvent(new Event('change',{bubbles:true}));return 'ok';}catch(e){return 'err';}})(
${JSONObject.quote(pf.name)},${JSONObject.quote(pf.mime)},'$b64')"""
        views[id]?.evaluateJavascript(js, null)
    }

    /** Remembers where each account's chat was, so a restart reopens it instead of the default page. */
    private fun rememberUrl(id: String, url: String) {
        if (!url.startsWith("https://claude.ai/") || url.contains("/login") || url.contains("/logout")) return
        if (prefs.getString("url_$id", null) != url) prefs.edit().putString("url_$id", url).apply()
    }

    // ---------- polling ----------

    private val tick = object : Runnable {
        override fun run() {
            val wasOnline = isOnline
            isOnline = online()
            if (!wasOnline && isOnline) handler.postDelayed({ checkNow() }, 2500)  // back online: re-check everything
            runCatching { checkLimits(); hydrateLive(); runPending(); chainResume(); updateWake(); heartbeat = System.currentTimeMillis() }.onFailure { CrashLog.saveOnce(app, it) }
            accounts.toList().forEach { a -> runCatching { poll(a.id) }.onFailure { CrashLog.saveOnce(app, it) } }
            ticks++
            // Every ~45 s wake the account checked longest ago, so sleeping accounts are still monitored.
            if (ticks % 9 == 0 && System.currentTimeMillis() > lowMemUntil) {
                val sleeper = accounts.filter { it.id !in views }.minByOrNull { lastUsed[it.id] ?: 0L }
                if (sleeper != null) view(sleeper)
            }
            handler.postDelayed(this, 5000)
        }
    }

    private val usageTick = object : Runnable {
        override fun run() {
            accounts.toList().forEach { probeUsage(it.id) }
            handler.postDelayed(this, 300_000)
        }
    }

    // ---------- limit tracking (kept on the device, independent of the page and the connection) ----------

    private class Lim(val since: Long, val resetAt: Long, val text: String)

    private val absent = HashMap<String, Int>()

    // ---------- local usage meter (accounts where Claude reports no usage figures, e.g. free plans) ----------
    val meter = mutableStateMapOf<String, Meter>()
    private val lastUm = HashMap<String, Int>()
    private val lastChat = HashMap<String, String>()
    private val usesDom = HashSet<String>()

    private fun saveMeter(id: String, m: Meter) {
        meter[id] = m
        prefs.edit().putString("meter_$id", JSONObject().put("c", m.count).put("s", m.start).put("mc", m.manualCap)
            .put("lc", m.learnedCap).put("w", m.windowMs).put("wr", m.warned).toString()).apply()
    }

    private fun loadMeter(id: String): Meter? = prefs.getString("meter_$id", null)?.let { js ->
        runCatching { JSONObject(js).let { o -> Meter(o.optInt("c"), o.optLong("s"), o.optInt("mc"), o.optInt("lc"), o.optLong("w", 5 * 3600_000L), o.optBoolean("wr")) } }.getOrNull()
    }

    /** Messages counted in the current window (0 when no window is open). */
    fun meterCount(id: String): Int {
        val m = meter[id] ?: return 0
        return if (m.start > 0 && System.currentTimeMillis() <= m.start + m.windowMs) m.count else 0
    }

    fun cap(m: Meter) = if (m.manualCap > 0) m.manualCap else m.learnedCap

    /** Percent of the estimated limit used in the current window, or -1 when there is no estimate yet. */
    fun meterPct(id: String): Float {
        val m = meter[id] ?: return -1f
        val c = cap(m)
        if (c <= 0) return -1f
        if (m.start == 0L || System.currentTimeMillis() > m.start + m.windowMs) return 0f
        return (m.count * 100f / c).coerceIn(0f, 100f)
    }

    fun meterText(id: String): String {
        val m = meter[id] ?: return "meter: no messages counted yet"
        return "meter: ${m.count} msg in window · limit ${if (cap(m) > 0) "~" + cap(m) + (if (m.manualCap > 0) " (set by you)" else " (learned)") else "unknown"} · window ${m.windowMs / 60_000} min"
    }

    private fun histOf(key: String): List<Long> = prefs.getString(key, "")?.split(",")?.mapNotNull { it.toLongOrNull() } ?: emptyList()
    private fun histAdd(key: String, v: Long) { prefs.edit().putString(key, (histOf(key) + v).takeLast(8).joinToString(",")).apply() }
    private fun median(l: List<Long>): Long = if (l.isEmpty()) 0L else l.sorted()[l.size / 2]

    /**
     * Counts messages sent from this account. The page's own count of your messages is used when available: only a rise of
     * 1 or 2 on an already-loaded chat counts, so reloads and old chats loading in are ignored. A new chat's first message
     * (the /new page turning into /chat/id) also counts. Without that marker, each start of a reply counts as one message.
     */
    private fun trackMessages(id: String, um: Int, chat: String, replyStarted: Boolean, now: Long) {
        var add = 0
        if (um > 0) usesDom.add(id)
        val pc = lastChat[id]
        val pu = lastUm[id]
        if (id in usesDom) {
            if (pc != null && pu != null) {
                if (chat == pc) { if (um > pu && pu > 0 && um - pu <= 2) add = um - pu }
                else if ((pc.startsWith("/new") || pc == "/") && um in 1..2) add = um
            }
        } else if (replyStarted) add = 1
        lastChat[id] = chat
        lastUm[id] = um
        if (add > 0) addMessages(id, add, now)
    }

    private fun addMessages(id: String, n: Int, now: Long) {
        var m = meter[id] ?: Meter()
        if (m.start > 0 && now > m.start + m.windowMs) m = m.copy(count = 0, start = 0L, warned = false)
        if (m.start == 0L) m = m.copy(start = now)
        m = m.copy(count = m.count + n)
        val c = cap(m)
        if (c >= 3 && !m.warned && m.count * 10 >= c * 8) {
            m = m.copy(warned = true)
            accounts.firstOrNull { it.id == id }?.let { notify(it, "${it.name}: about ${m.count} of ~$c messages used", "Estimated from your messages. The limit may be close.") }
        }
        saveMeter(id, m)
    }

    /** A real limit was just hit: remember how many messages it took, so the estimate improves. */
    private fun meterLimitHit(id: String, resetAt: Long, now: Long) {
        val m = meter[id] ?: return
        if (m.start == 0L || m.count < 1 || now > m.start + m.windowMs + 3600_000L) return
        histAdd("mh_$id", m.count.toLong())
        var w = m.windowMs
        if (resetAt > m.start) {
            val d = resetAt - m.start
            if (d in 3_600_000L..43_200_000L) { histAdd("mw_$id", d); w = median(histOf("mw_$id")) }
        }
        saveMeter(id, m.copy(learnedCap = median(histOf("mh_$id")).toInt(), windowMs = w))
        logLine((accounts.firstOrNull { it.id == id }?.name ?: id) + ": limit hit after ${m.count} messages (learning)")
    }

    private fun meterLimitEnd(id: String) {
        val m = meter[id] ?: return
        saveMeter(id, m.copy(count = 0, start = 0L, warned = false))
    }

    fun setManualCap(id: String, n: Int) { saveMeter(id, (meter[id] ?: Meter()).copy(manualCap = n.coerceIn(0, 1000))) }
    private val limitHits = HashMap<String, Int>()
    private val lastSave = HashMap<String, Long>()
    private val idle = HashMap<String, Int>()
    private val suppressFinish = HashMap<String, Long>()
    private val waitTries = HashMap<String, Int>()

    /** Reloading or recreating a page makes it look idle, so "task finished" is ignored for a while afterwards. */
    private fun reloadPage(id: String, w: WebView) {
        suppressFinish[id] = System.currentTimeMillis() + 30_000
        w.reload()
    }
    private val healthyAt = HashMap<String, Long>()
    private val pendingFire = HashMap<String, Long>()
    private var wakeLock: PowerManager.WakeLock? = null
    private var wakeUntil = 0L
    /** Last thing automation did or is waiting for, per account (shown on the card and in Diagnostics). */
    val autoNote = mutableStateMapOf<String, String>()

    private val lastAutoMsg = HashMap<String, String>()
    private val busyUntil = HashMap<String, Long>()
    private var lastWorkReq = 0L

    /** Seconds-resolution time of the last background tick, shown in Settings so you can see the monitor is alive. */
    var heartbeat by mutableLongStateOf(0L)
        private set

    /** The last lines of the automation log (also kept in a file on the phone). */
    var logLines by mutableStateOf<List<String>>(emptyList())
        private set

    fun logLine(msg: String) {
        val line = java.text.SimpleDateFormat("MM-dd HH:mm:ss", java.util.Locale.US).format(java.util.Date()) + " " + msg
        logLines = (logLines + line).takeLast(40)
        runCatching {
            val f = File(app.filesDir, "automation.log")
            f.appendText(line + "\n")
            if (f.length() > 60_000) f.writeText(f.readLines().takeLast(200).joinToString("\n") + "\n")
        }
    }

    private val lastLogAt = HashMap<String, Long>()

    private fun logThrottled(key: String, ms: Long, msg: String) {
        val now = System.currentTimeMillis()
        if (now - (lastLogAt[key] ?: 0L) < ms) return
        lastLogAt[key] = now
        logLine(msg)
    }

    private fun autoLog(id: String, msg: String) {
        if (lastAutoMsg[id] == msg) return
        lastAutoMsg[id] = msg
        autoNote[id] = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date()) + " " + msg
        logLine((accounts.firstOrNull { it.id == id }?.name ?: id) + ": " + msg)
    }

    fun pendingSummary(): String = "Waiting: ${pendingFire.size} reset action(s), ${chain.size} workflow(s) running"
    private val ended = HashMap<String, Pair<String, Long>>()

    private fun lim(id: String): Lim? {
        val s = prefs.getLong("lim_since_$id", 0L)
        return if (s == 0L) null else Lim(s, prefs.getLong("lim_at_$id", 0L), prefs.getString("lim_text_$id", "") ?: "")
    }

    private fun setLim(id: String, l: Lim?) {
        val e = prefs.edit()
        if (l == null) e.remove("lim_since_$id").remove("lim_at_$id").remove("lim_text_$id")
        else e.putLong("lim_since_$id", l.since).putLong("lim_at_$id", l.resetAt).putString("lim_text_$id", l.text)
        e.apply()
    }

    private fun online(): Boolean {
        val cm = app.getSystemService(ConnectivityManager::class.java) ?: return true
        val n = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(n) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Shows each account's saved limit (and its timer) on the dashboard even when the page cannot be read, e.g. offline. */
    private fun hydrateLive() {
        for (a in accounts.toList()) {
            val l = lim(a.id) ?: continue
            val c = live[a.id] ?: Live()
            if (c.state == State.SIGN_IN) continue
            if (c.state != State.LIMIT || c.resetAt != l.resetAt || c.limitSince != l.since) {
                live[a.id] = c.copy(state = State.LIMIT, resetAt = l.resetAt, limitText = l.text, limitSince = l.since)
            }
        }
    }

    /** A limit with a known reset time ends exactly then, with or without internet. */
    private fun checkLimits() {
        val now = System.currentTimeMillis()
        for (a in accounts.toList()) {
            val l = lim(a.id) ?: continue
            if (l.resetAt in 1..now) endLimit(a.id, l)
        }
    }

    private fun endLimit(id: String, l: Lim) {
        setLim(id, null)
        meterLimitEnd(id)
        absent.remove(id)
        ended[id] = l.text to System.currentTimeMillis()
        live[id]?.let {
            live[id] = it.copy(state = if (it.state == State.LIMIT) State.READY else it.state, resetAt = 0L, limitText = "", limitSince = 0L)
        }
        views[id]?.let { reloadPage(id, it) }
        onReset(id)
    }

    /** Prompt actions wait until the phone is online and the account page has loaded properly again. */
    private fun runPending() {
        if (pendingFire.isEmpty() || !online()) return
        val now = System.currentTimeMillis()
        for ((id, since) in pendingFire.toMap()) {
            if (now - since > 12 * 3600_000L) { clearPending(id); autoLog(id, "gave up after 12 hours"); continue }
            if (views[id] == null) { accounts.firstOrNull { it.id == id }?.let { view(it) }; continue }
            if ((healthyAt[id] ?: 0L) > since + 4000) { clearPending(id); runResetActions(id) }
            else autoLog(id, "waiting for the Claude page to load")
        }
    }

    private class Win(val pct: Float, val at: Long, val tag: String, val hours: Double)

    private val sessionRe = Regex("five.?hour|(^|[^a-z0-9])5h([^a-z0-9]|\$)|session|5.?hr")
    private val weekRe = Regex("seven.?day|(^|[^a-z0-9])7d([^a-z0-9]|\$)|week")
    private val variantRe = Regex("opus|sonnet|haiku|oauth|cowork|omelette|scoped|apps")

    /** Walks the whole reply (objects and lists) and collects everything that looks like a usage window. */
    private fun scanWindows(o: Any?, path: String, out: MutableList<Win>, depth: Int = 0) {
        if (depth > 6) return
        if (o is JSONObject) {
            winFrom(o, path)?.let { out.add(it) }
            val ks = o.keys()
            while (ks.hasNext()) { val k = ks.next(); scanWindows(o.opt(k), "$path.$k", out, depth + 1) }
        } else if (o is JSONArray) {
            for (i in 0 until o.length()) scanWindows(o.opt(i), "$path.$i", out, depth + 1)
        }
    }

    private fun winFrom(o: JSONObject, path: String): Win? {
        var pct = Double.NaN
        for (k in listOf("utilization", "used_percentage", "used_percent", "percent_used", "percentage", "percent", "usage_percent", "pct")) {
            val x = o.optDouble(k, Double.NaN)
            if (!x.isNaN()) { pct = x; break }
        }
        if (pct.isNaN()) {
            val used = o.optDouble("used", Double.NaN)
            val lim = o.optDouble("limit", Double.NaN)
            if (used.isNaN() || lim.isNaN() || lim <= 0) return null
            pct = used / lim * 100
        } else if (pct <= 1.0 && (o.has("fraction") || path.contains("fraction", true) || path.contains("windows", true))) pct *= 100
        val tag = StringBuilder(path.lowercase())
        for (k in listOf("id", "name", "type", "kind", "window", "period", "label", "scope", "key", "title")) {
            val t = o.optString(k, "")
            if (t.isNotBlank() && t != "null") tag.append(' ').append(t.lowercase())
        }
        var hours = Double.NaN
        for ((k, f) in listOf("window_hours" to 1.0, "duration_hours" to 1.0, "window_minutes" to 1.0 / 60, "window_seconds" to 1.0 / 3600)) {
            val x = o.optDouble(k, Double.NaN)
            if (!x.isNaN()) { hours = x * f; break }
        }
        val r = o.opt("resets_at") ?: o.opt("reset_at") ?: o.opt("resets_at_epoch") ?: o.opt("resets") ?: o.opt("ends_at")
        val at = when (r) {
            is Number -> r.toLong().let { if (it > 1_000_000_000_000L) it else it * 1000 }
            is String -> isoMs(r)
            else -> 0L
        }
        if (pct < 0.0 || pct > 100.0) return null
        return Win(pct.toFloat(), at, tag.toString(), hours)
    }

    private fun pickSession(ws: List<Win>): Win? =
        ws.firstOrNull { sessionRe.containsMatchIn(it.tag) && !variantRe.containsMatchIn(it.tag) }
            ?: ws.firstOrNull { it.hours in 4.0..6.0 }

    private fun pickWeek(ws: List<Win>): Win? =
        ws.firstOrNull { weekRe.containsMatchIn(it.tag) && !variantRe.containsMatchIn(it.tag) }
            ?: ws.firstOrNull { it.hours in 150.0..180.0 }

    /** Reads one usage window: a percentage (or a 0..1 fraction) and a reset time given as text or epoch seconds. */
    private fun winOf(o: JSONObject, fraction: Boolean): Pair<Float, Long>? {
        var v = Double.NaN
        for (k in listOf("utilization", "used_percentage", "used_percent", "percent_used", "percentage", "percent")) {
            val x = o.optDouble(k, Double.NaN)
            if (!x.isNaN()) { v = x; break }
        }
        if (v.isNaN()) return null
        val raw = if (fraction) v * 100 else v
        if (raw < 0.0 || raw > 100.0) return null  // a value like 1.7e9 is a timestamp leaking into the percent field
        val pct = raw.toFloat()
        val r = o.opt("resets_at") ?: o.opt("resets_at_epoch") ?: o.opt("reset_at") ?: o.opt("resets")
        val at = when (r) {
            is Number -> r.toLong().let { if (it > 1_000_000_000_000L) it else it * 1000 }
            is String -> isoMs(r)
            else -> 0L
        }
        return pct to at
    }

    private fun findWindow(o: JSONObject, names: List<String>, depth: Int = 0, fraction: Boolean = false): Pair<Float, Long>? {
        for (n in names) o.optJSONObject(n)?.let { w -> winOf(w, fraction)?.let { return it } }
        if (depth >= 4) return null
        val keys = o.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            val child = o.optJSONObject(k) ?: continue
            findWindow(child, names, depth + 1, fraction || k == "windows")?.let { return it }
        }
        return null
    }

    private fun setSession(id: String, active: Boolean, at: Long) {
        sessionInfo[id] = active to at
        prefs.edit().putString("sess_$id", (if (active) "1" else "0") + "|" + at).apply()
    }

    /** Checks every account now, one after another: sign-in status, usage and exact reset times. */
    fun checkNow() {
        if (!online() || checking) return
        checking = true
        val list = accounts.toList()
        list.forEachIndexed { i, a ->
            handler.postDelayed({
                val w = views[a.id] ?: view(a)
                w.evaluateJavascript("window.__cxAt=0;window.__cxS=0;", null)
                handler.postDelayed({ runCatching { poll(a.id) } }, 3500)
                handler.postDelayed({ runCatching { poll(a.id) } }, 6000)
            }, i * 6500L)
        }
        handler.postDelayed({ checking = false }, list.size * 6500L + 3000)
    }

    private fun isoMs(t: String): Long =
        runCatching { java.time.OffsetDateTime.parse(t).toInstant().toEpochMilli() }.getOrDefault(0L)

    private fun poll(id: String) {
        val w = views[id] ?: return
        if (!online()) return  // offline: keep the last known state; limit timers keep running on their own
        w.evaluateJavascript(STATUS_JS) { raw ->
            val txt = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull() ?: return@evaluateJavascript
            val s = runCatching { JSONObject(txt) }.getOrNull() ?: return@evaluateJavascript
            val a = accounts.firstOrNull { it.id == id } ?: return@evaluateJavascript
            val now = System.currentTimeMillis()
            val prev = live[id] ?: Live()
            val url = s.optString("url")
            val login = s.optBoolean("login")
            if (s.optBoolean("err") && now - (lastReload[id] ?: 0L) > 30_000) { lastReload[id] = now; reloadPage(id, w) }
            // An error page, a blank page or a page still loading says nothing about limits: change nothing.
            val healthy = url.startsWith("https://claude.ai/") && !s.optBoolean("err") && (s.optBoolean("ok") || login)
            val d = s.optJSONObject("diag")
            diag[id] = (if (healthy) "page ok" else "page not ready") +
                " · org cookie " + (if (d?.optBoolean("org") == true) "found" else "missing (using org list)") +
                " · usage HTTP " + (d?.optInt("st") ?: 0) +
                (d?.optString("keys")?.takeIf { it.isNotBlank() }?.let { " · fields: ${it.take(90)}" } ?: "") +
                (d?.optString("err")?.takeIf { it.isNotBlank() }?.let { " · error: $it" } ?: "") +
                (d?.optString("f")?.takeIf { it.isNotBlank() }?.let { " · non-null: $it" } ?: "") +
                (d?.optString("m")?.takeIf { it.isNotBlank() }?.let { " · message_limit=$it" } ?: "")
            // Sign-in check: the usage request only succeeds for a signed-in session.
            val httpSt = d?.optInt("st") ?: 0
            if (httpSt == 200) setSession(id, true, now) else if (httpSt == 401 || (login && healthy)) setSession(id, false, now)
            if (!healthy) return@evaluateJavascript
            healthyAt[id] = now
            lastSeen[id] = now
            parseBg(s.optString("bg"))?.let { pageBgMap[id] = it }
            applyStyle(w)
            rememberUrl(id, url)

            val limit = s.optString("limit")
            var cur = lim(id)
            val e = ended[id]
            val stale = e != null && (now - e.second < 120_000 || (e.first == limit && now - e.second < 15 * 60_000))
            if (limit.isBlank()) limitHits.remove(id)
            if (limit.isNotBlank() && !login && !stale) {
                absent[id] = 0
                val hits = (limitHits[id] ?: 0) + 1
                limitHits[id] = hits
                // A new limit must be seen on two checks in a row; a one-off flash of text is ignored.
                if ((cur == null && hits >= 2) || (cur != null && cur.text != limit)) {
                    val firstHit = cur == null
                    var at = parseReset(limit, now)
                    if (at == 0L && cur != null) at = cur.resetAt
                    if (at == 0L && prev.sessionResetAt > now) at = prev.sessionResetAt
                    cur = Lim(cur?.since ?: now, at, limit)
                    setLim(id, cur)
                    if (firstHit) meterLimitHit(id, at, now)
                }
            } else if (cur != null && cur.resetAt == 0L && !login) {
                // No reset time is known, so trust the page, but only after several clean checks in a row.
                val n = (absent[id] ?: 0) + 1
                absent[id] = n
                if (n >= 4) { endLimit(id, cur); cur = null }
            }
            if (cur != null && cur.resetAt == 0L && prev.sessionResetAt > now) {
                cur = Lim(cur.since, prev.sessionResetAt, cur.text)
                setLim(id, cur)
            }
            val ra = cur?.resetAt ?: 0L
            val workingNow = s.optBoolean("working")
            idle[id] = if (workingNow) 0 else (idle[id] ?: 0) + 1
            trackMessages(id, s.optInt("um", 0), s.optString("chat"), workingNow && prev.state != State.WORKING, now)
            // Claude can briefly show no stop button between steps, so WORKING is held for 3 quiet checks (~15 s).
            val stillWorking = prev.state == State.WORKING && !workingNow && (idle[id] ?: 0) < 3
            val state = when {
                login -> State.SIGN_IN
                cur != null -> State.LIMIT
                workingNow || stillWorking -> State.WORKING
                else -> State.READY
            }
            // Usage numbers read from claude.ai's own usage endpoint by the page itself (approach of Claude Counter, MIT).
            if (s.optJSONObject("usage") == null) usageNote[id] = if (httpSt == 0) "Waiting for Claude's usage reply..." else "Claude's usage reply failed (HTTP $httpSt)"
            var fivePct = prev.fivePct; var fiveAt = prev.fiveAt; var weekPct = prev.weekPct; var weekAt = prev.weekAt; var usageAt = prev.usageAt
            s.optJSONObject("usage")?.let { u0 ->
                val u = u0.optJSONObject("usage") ?: u0
                // Look for the windows everywhere the reply might keep them (five_hour / seven_day, or message_limit.windows).
                var f5 = findWindow(u, listOf("five_hour", "5h"))
                var f7 = findWindow(u, listOf("seven_day", "7d"))
                if (f5 == null || f7 == null) {
                    // The reply may keep its windows in lists or in newer fields: scan all of it.
                    val ws = ArrayList<Win>()
                    scanWindows(u, "", ws)
                    if (f5 == null) { val w5 = pickSession(ws); if (w5 != null) f5 = w5.pct to w5.at }
                    if (f7 == null) { val w7 = pickWeek(ws); if (w7 != null) f7 = w7.pct to w7.at }
                }
                if (f5 != null) { fivePct = f5.first; fiveAt = f5.second }
                if (f7 != null) { weekPct = f7.first; weekAt = f7.second }
                val showFrom = u.optJSONObject("meter")?.optInt("show_from", 0) ?: 0
                val noWindows = u.optJSONArray("limits")?.length() == 0
                usageNote[id] = when {
                    f5 != null || f7 != null -> ""
                    showFrom > 0 && noWindows -> "Claude shows its own usage meter only from $showFrom% and reports no usage window now, so usage is likely below that."
                    else -> "Claude returned no usage figures for this account (often the case on free plans). Limit timers still work."
                }
                val tt = d?.optLong("t", 0L) ?: 0L
                if (tt > 0L) usageAt = tt
                if (fivePct != prev.fivePct || weekPct != prev.weekPct || fiveAt != prev.fiveAt || weekAt != prev.weekAt || usageAt != prev.usageAt) {
                    prefs.edit().putString("usg_$id", "$fivePct|$fiveAt|$weekPct|$weekAt|$usageAt").apply()
                }
            }
            val sess = if (fiveAt > now) fiveAt else prev.sessionResetAt
            live[id] = Live(state, s.optString("title"), ra, cur?.text ?: "", sess,
                if (fivePct >= 0f) fivePct.toInt() else prev.usedPct, cur?.since ?: 0L, fivePct, fiveAt, weekPct, weekAt, usageAt)
            if (state == State.READY) { if (prev.state != State.READY || readySince[id] == null) readySince[id] = now } else readySince.remove(id)

            if (state != prev.state || s.optString("title") != prev.title || now - (lastSave[id] ?: 0L) > 60_000) {
                lastSave[id] = now
                prefs.edit().putString("st_$id", JSONObject().put("s", state.name).put("t", s.optString("title")).put("at", now).toString()).apply()
            }
            if (prev.state == State.WORKING && state == State.READY && now > (suppressFinish[id] ?: 0L)) {
                notify(a, "${a.name}: task finished", s.optString("title").ifBlank { "Claude stopped working." })
                if (chain.contains(id) || (a.chainAlways && a.prompts.isNotEmpty())) handler.postDelayed({ sendNext(id, 1000) }, 3000)
            }
            if (state == State.LIMIT && ra > now && (a.alarm != AlarmMode.OFF || a.prompts.isNotEmpty() || a.chainAlways) && scheduled[id] != ra) scheduleAlarm(id, ra, a.alarm != AlarmMode.OFF)
            if (a.autoContinue && s.optBoolean("cont") && now - (lastClick[id] ?: 0L) > 15_000) {
                lastClick[id] = now
                w.evaluateJavascript(CLICK_CONTINUE_JS, null)
            }
        }
    }

    /** A hidden second page of the same account that reads claude.ai/settings/usage for the session timer. */
    @SuppressLint("SetJavaScriptEnabled")
    private var probing = false

    private fun probeUsage(id: String) {
        if (probing) return
        val cur0 = live[id] ?: return
        if (cur0.fivePct >= 0f && cur0.weekPct >= 0f) return  // exact numbers already come from the usage reply
        if (cur0.state == State.SIGN_IN || cur0.state == State.UNKNOWN || !online()) return
        probing = true
        val p = WebView(MutableContextWrapper(app))
        try {
            if (isolated) WebViewCompat.setProfile(p, profile(id))
            p.settings.javaScriptEnabled = true
            p.settings.domStorageEnabled = true
            p.webViewClient = WebViewClient()
            p.loadUrl(USAGE_URL)
        } catch (e: Exception) {
            runCatching { p.destroy() }
            probing = false
            return
        }
        handler.postDelayed({
            p.evaluateJavascript(USAGE_JS) { raw ->
                try {
                    val txt = runCatching { JSONTokener(raw).nextValue() as? String }.getOrNull() ?: return@evaluateJavascript
                    val o = runCatching { JSONObject(txt) }.getOrNull() ?: return@evaluateJavascript
                    if (o.optBoolean("login")) return@evaluateJavascript
                    val now = System.currentTimeMillis()
                    val dump = o.optJSONArray("dump")
                    val lines = ArrayList<String>()
                    if (dump != null) for (i in 0 until dump.length()) lines.add(dump.getString(i).take(50))
                    probeNote[id] = if (lines.isEmpty()) "no % or reset text found" else lines.take(4).joinToString(" | ")
                    var cur = live[id] ?: return@evaluateJavascript
                    val sj = o.optJSONObject("s")
                    if (sj != null) {
                        val v = sj.optDouble("p", Double.NaN)
                        if (!v.isNaN()) cur = cur.copy(usedPct = v.toInt())
                        val at = parseReset(sj.optString("r"), now)
                        if (at > 0) cur = cur.copy(sessionResetAt = at)
                    }
                    val wj = o.optJSONObject("w")
                    if (wj != null) {
                        val v = wj.optDouble("p", Double.NaN)
                        if (!v.isNaN() && cur.weekPct < 0f) cur = cur.copy(weekPct = v.toFloat().coerceIn(0f, 100f))
                    }
                    live[id] = cur
                } finally {
                    runCatching { p.destroy() }
                    probing = false
                }
            }
        }, 9000)
    }

    // ---------- reset handling ----------

    /** Keeps the CPU awake while something time-critical waits: an active limit with automation, a queued reset action, a running workflow. */
    private fun updateWake() {
        val now = System.currentTimeMillis()
        val need = pendingFire.isNotEmpty() || chain.isNotEmpty() || now < wakeUntil ||
            accounts.any { lim(it.id) != null && (it.prompts.isNotEmpty() || it.alarm != AlarmMode.OFF || it.chainAlways) }
        val wl = wakeLock ?: app.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "claudex:monitor").also { it.setReferenceCounted(false); wakeLock = it }
        if (need) {
            wl.acquire(10 * 60_000L)
            // Something is waiting: also ask the system to wake the app as soon as any network exists, even if the app was killed.
            if (now - lastWorkReq > 5 * 60_000L) { lastWorkReq = now; Scheduler.whenOnline(app) }
        } else if (wl.isHeld) wl.release()
    }

    private fun wakeFor(ms: Long) {
        wakeUntil = maxOf(wakeUntil, System.currentTimeMillis() + ms)
        handler.post { runCatching { updateWake() } }
    }

    /** True when Android lets ClaudeX run freely in the background (needed for automation with the screen off). */
    fun batteryOk(): Boolean =
        runCatching { app.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(app.packageName) }.getOrDefault(true)

    /** Continues a running workflow when Claude is idle, even if the "finished" moment was missed (offline, killed, asleep). */
    private val readySince = HashMap<String, Long>()

    /**
     * Sends queued steps when the session is ready. Covers a workflow that is already running (even if the "finished"
     * moment was missed) and accounts with "Send steps whenever the session is ready" switched on, which now start by
     * themselves when Claude is idle instead of waiting for a task to finish.
     */
    private fun chainResume() {
        if (!online()) return
        val now = System.currentTimeMillis()
        val ids = (chain.toList() + accounts.filter { it.chainAlways && it.prompts.isNotEmpty() }.map { it.id }).distinct()
        for (id in ids) {
            val a = accounts.firstOrNull { it.id == id } ?: continue
            if (a.prompts.isEmpty()) continue
            if (live[id]?.state != State.READY) continue
            if (now < (busyUntil[id] ?: 0L) || now < (suppressFinish[id] ?: 0L)) continue
            if ((healthyAt[id] ?: 0L) < now - 15_000) continue  // the page must have been read very recently
            val explicit = chain.contains(id)
            val since = readySince[id] ?: continue
            if (now - since < (if (explicit) 8_000L else 20_000L)) {
                if (!explicit) autoLog(id, "session ready, starting in a few seconds")
                continue
            }
            if (explicit) { sendNext(id, 1000); continue }
            // Started on its own because the session is ready: never write over something being typed.
            val w = views[id] ?: continue
            busyUntil[id] = now + 8_000  // one check at a time
            w.evaluateJavascript(DRAFT_JS) { r ->
                when (r?.trim('"')) {
                    "0" -> { busyUntil[id] = 0L; autoLog(id, "session ready, sending queued steps"); sendNext(id, 1000) }
                    "-1" -> autoLog(id, "waiting: message box not found on the page")
                    else -> autoLog(id, "waiting: there is text in the message box")
                }
            }
        }
    }

    /** Alarms are lost on reboot: put them back from the saved limits. */
    private fun rescheduleAlarms() {
        val now = System.currentTimeMillis()
        for (a in accounts.toList()) {
            val l = lim(a.id) ?: continue
            val need = a.alarm != AlarmMode.OFF || a.prompts.isNotEmpty() || a.chainAlways
            if (need && l.resetAt > now && scheduled[a.id] != l.resetAt) scheduleAlarm(a.id, l.resetAt, a.alarm != AlarmMode.OFF)
        }
    }

    /** One routine that every wake-up path runs (start, network back, alarm, keep-alive job, boot, update): it misses nothing. */
    fun catchUp() {
        runCatching {
            rescheduleAlarms()
            // Steps that were already sent before the app was stopped must not be sent again.
            accounts.toList().forEach { a ->
                a.prompts.filter { prefs.getBoolean("sent_${it.id}", false) }.forEach { removePrompt(a.id, it.id) }
            }
            checkLimits(); hydrateLive(); runPending(); chainResume()
        }.onFailure { CrashLog.saveOnce(app, it) }
    }

    /** Entry point for the keep-alive job, boot and app updates: restart the monitor and catch up. */
    fun recover() {
        wakeFor(3 * 60_000)
        if (monitor) runCatching { ContextCompat.startForegroundService(app, Intent(app, MonitorService::class.java)) }
        Scheduler.ensure(app)
        handler.post { logThrottled("recover", 10 * 60_000L, "recovery run (boot, update or keep-alive)"); catchUp() }
    }

    /** Called by the exact-time alarm: wakes the app and ends the limit right on time. */
    fun onAlarm(id: String) {
        logLine((accounts.firstOrNull { it.id == id }?.name ?: id) + ": reset-time alarm fired")
        wakeFor(5 * 60_000)
        runCatching { ContextCompat.startForegroundService(app, Intent(app, MonitorService::class.java)) }
        handler.post {
            val l = lim(id)
            if (l != null && l.resetAt in 1..(System.currentTimeMillis() + 3000)) endLimit(id, l)
            fireAlarm(id)
        }
    }

    private fun clearPending(id: String) {
        pendingFire.remove(id)
        prefs.edit().remove("pend_$id").apply()
    }

    private fun onReset(id: String) {
        val a = accounts.firstOrNull { it.id == id } ?: return
        notify(a, "${a.name}: limit reset", "This account can be used again.")
        fireAlarm(id)
        if (a.prompts.isNotEmpty()) {
            val now = System.currentTimeMillis()
            pendingFire[id] = now
            prefs.edit().putLong("pend_$id", now).apply()  // survives restarts
            autoLog(id, "limit ended, waiting for phone online and page loaded to send step 1")
            wakeFor(3 * 60_000)
        }
    }

    private val chain = HashSet<String>()
    private var chainRev by mutableIntStateOf(0)

    private fun chainAdd(id: String) { chain.add(id); chainRev++; prefs.edit().putBoolean("chain_$id", true).apply() }
    private fun chainDel(id: String) { if (chain.remove(id)) chainRev++; prefs.edit().remove("chain_$id").apply() }

    /** True while a workflow is running for this account (observable from the UI). */
    fun isRunning(id: String): Boolean { chainRev; return chain.contains(id) }

    /** Starts sending the steps now, one after another, each when Claude finishes the previous one. */
    fun startWorkflow(id: String) {
        val a = accounts.firstOrNull { it.id == id } ?: return
        if (a.prompts.isEmpty()) return
        chainAdd(id)
        sendNext(id, 1500)
    }

    fun stopWorkflow(id: String) = chainDel(id)

    /** For a false or stuck limit: mark the account ready and ignore the same banner for 15 minutes. */
    fun clearLimit(id: String) {
        val l = lim(id) ?: return
        setLim(id, null)
        absent.remove(id); limitHits.remove(id)
        ended[id] = l.text to System.currentTimeMillis()
        live[id]?.let { live[id] = it.copy(state = State.READY, resetAt = 0L, limitText = "", limitSince = 0L) }
        // a false limit must not teach the meter a wrong capacity
        val h = histOf("mh_$id")
        if (h.isNotEmpty()) {
            prefs.edit().putString("mh_$id", h.dropLast(1).joinToString(",")).apply()
            meter[id]?.let { saveMeter(id, it.copy(learnedCap = median(histOf("mh_$id")).toInt())) }
        }
        autoLog(id, "limit cleared manually")
    }

    private fun runResetActions(id: String) {
        val a = accounts.firstOrNull { it.id == id } ?: return
        if (a.prompts.isEmpty()) return
        if (a.resetSend) chainAdd(id) else chainDel(id)
        sendNext(id, 4000)
    }

    /** Sends the first step (files, then text, then Send), removes it from the list, and continues when Claude finishes. */
    private fun sendNext(id: String, lead: Long) {
        val a = accounts.firstOrNull { it.id == id } ?: return
        val p = a.prompts.firstOrNull()
        if (p == null) { chainDel(id); return }
        if (System.currentTimeMillis() < (busyUntil[id] ?: 0L)) return  // a step is already being sent
        wakeFor(90_000 + lead + p.files.size * 3000L)
        if (live[id]?.state == State.LIMIT) { autoLog(id, "waiting: account still shows a limit"); return }
        if (live[id]?.state == State.WORKING) {
            val n = (waitTries[id] ?: 0) + 1
            waitTries[id] = n
            autoLog(id, "waiting: Claude is still working")
            if (n < 240) handler.postDelayed({ sendNext(id, lead) }, 5000)  // wait for Claude to finish (up to ~20 min)
            return
        }
        waitTries.remove(id)
        autoLog(id, "sending step: " + p.text.take(30).ifBlank { "files" } + if (a.resetSend || chain.contains(id) || a.chainAlways) "" else " (typed only, press Send)")
        val send = a.resetSend || chain.contains(id) || a.chainAlways
        if (!send) chainDel(id)
        p.files.forEachIndexed { i, f -> handler.postDelayed({ attachFile(id, f) }, lead + i * 3000L) }
        val t0 = lead + p.files.size * 3000L + 1500
        busyUntil[id] = System.currentTimeMillis() + t0 + 3500 + 6000
        handler.postDelayed({ if (p.text.isNotBlank()) insertText(id, p.text) }, t0)
        if (send) handler.postDelayed({
            views[id]?.evaluateJavascript(SEND_JS, null)
            prefs.edit().putBoolean("sent_${p.id}", true).apply()  // if the app dies now, this step is not sent twice
        }, t0 + 3500)
        else handler.postDelayed({ prefs.edit().putBoolean("sent_${p.id}", true).apply() }, t0 + 500)
        handler.postDelayed({ removePrompt(id, p.id) }, t0 + 4500)
    }

    private fun alarmPi(id: String): PendingIntent = PendingIntent.getBroadcast(
        app, id.hashCode(), Intent(app, AlarmReceiver::class.java).putExtra("acc", id),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun scheduleAlarm(id: String, at: Long, ring: Boolean = true) {
        val open = PendingIntent.getActivity(
            app, 0, Intent(app, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val am = app.getSystemService(AlarmManager::class.java)
        try {
            if (ring) am.setAlarmClock(AlarmManager.AlarmClockInfo(at, open), alarmPi(id))
            else am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmPi(id))
        } catch (e: SecurityException) {
            // Exact alarms not allowed on this device: fall back to a normal alarm instead of crashing.
            runCatching { am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmPi(id)) }
        }
        scheduled[id] = at
    }

    private fun cancelAlarm(id: String) {
        app.getSystemService(AlarmManager::class.java).cancel(alarmPi(id))
        scheduled.remove(id)
    }

    /** Rings like a system alarm. ONCE switches itself off after ringing. */
    @SuppressLint("MissingPermission")
    fun fireAlarm(id: String) {
        val a = accounts.firstOrNull { it.id == id } ?: return
        if (a.alarm == AlarmMode.OFF) return
        val now = System.currentTimeMillis()
        if (now - (lastAlarm[id] ?: 0L) < 300_000) return
        lastAlarm[id] = now
        scheduled.remove(id)
        if (a.alarm == AlarmMode.ONCE) edit(id) { it.copy(alarm = AlarmMode.OFF) }
        if (!canNotify()) return
        val i = Intent(app, AlarmActivity::class.java).putExtra("acc", id)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        val pi = PendingIntent.getActivity(
            app, ("al$id").hashCode(), i, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n = NotificationCompat.Builder(app, CH_ALARM)
            .setSmallIcon(R.drawable.ic_fg)
            .setContentTitle("${a.name}: session reset")
            .setContentText("The limit is over. Tap to open.")
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setFullScreenIntent(pi, true)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        n.flags = n.flags or Notification.FLAG_INSISTENT
        NotificationManagerCompat.from(app).notify(("al$id").hashCode(), n)
    }

    private fun canNotify() = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(app, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    @SuppressLint("MissingPermission")
    private fun notify(a: Account, title: String, text: String) {
        if (!canNotify()) return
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

    /**
     * Reads Claude's wording: "resets in 2 hr 10 min", "resets at 5:00 PM", "until 3pm", "resets 5pm".
     * Returns epoch millis or 0 when nothing usable is found.
     */
    fun parseReset(t: String, now: Long): Long {
        val rel = Regex(
            "(?:reset\\w*|available again|try again)\\s+in\\s+(?:about\\s+)?(?:(\\d+)\\s*(?:h|hr|hrs|hour|hours)\\b)?[\\s,]*(?:and\\s+)?(?:(\\d+)\\s*(?:m|min|mins|minute|minutes)\\b)?",
            RegexOption.IGNORE_CASE
        ).find(t)
        if (rel != null && (rel.groupValues[1].isNotEmpty() || rel.groupValues[2].isNotEmpty())) {
            val h = rel.groupValues[1].toLongOrNull() ?: 0
            val m = rel.groupValues[2].toLongOrNull() ?: 0
            return now + (h * 60 + m) * 60_000
        }
        val at = Regex(
            "(?:reset\\w*|until|available again|try again)\\s+(?:at\\s+)?(\\d{1,2})(?::(\\d{2}))?\\s*([ap])\\.?m\\.?|" +
                "(?:reset\\w*|until|available again|try again)\\s+(?:at\\s+)?(\\d{1,2}):(\\d{2})",
            RegexOption.IGNORE_CASE
        ).find(t) ?: return 0L
        val g = at.groupValues
        var h = (if (g[1].isNotEmpty()) g[1] else g[4]).toInt()
        val m = (if (g[1].isNotEmpty()) g[2] else g[5]).toIntOrNull() ?: 0
        val ap = g[3].lowercase()
        if (ap == "p" && h < 12) h += 12
        if (ap == "a" && h == 12) h = 0
        if (h > 23 || m > 59) return 0L
        val c = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, h); set(Calendar.MINUTE, m); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
        }
        if (c.timeInMillis <= now) c.add(Calendar.DAY_OF_YEAR, 1)
        return c.timeInMillis
    }

    private val STATUS_JS = """(function(){
var t=(document.body&&document.body.innerText)||'';
var bs=[].slice.call(document.querySelectorAll('button'));
function lab(b){return ((b.getAttribute('aria-label')||'')+' '+(b.innerText||'')).trim();}
var working=bs.some(function(b){return /^stop( response| generating)?/i.test(lab(b))||/\bstop\b/i.test(b.getAttribute('aria-label')||'');})||!!document.querySelector('[data-is-streaming="true"]');
var cont=bs.some(function(b){return /^continue${'$'}/i.test((b.innerText||'').trim());});
var lim=(function(){
var re=/usage limit|limit reached|hit your (usage )?limit|reached (your|the) [^\n]{0,20}limit|out of (free )?messages/i;
var skip='[data-testid="user-message"],[class*="font-claude"],[class*="font-user"],[class*="markdown"],[class*="prose"],[data-is-streaming],pre,code,textarea,[contenteditable="true"],[role="textbox"]';
var w=document.createTreeWalker(document.body,NodeFilter.SHOW_TEXT,null),n,best='';
while((n=w.nextNode())){var tx=n.nodeValue||'';if(tx.length>300||!re.test(tx))continue;var p=n.parentElement;if(!p||p.closest(skip))continue;
var txt=(p.innerText||tx).trim();
if(!/reset|until|try again/i.test(txt)){var a=p.parentElement,k=0;while(a&&k<3){var at=(a.innerText||'').trim();if(at.length<400&&/reset|until|try again/i.test(at)){txt=at;break;}a=a.parentElement;k++;}}
best=txt.slice(0,300);}
return best;})();
var ok=!!document.querySelector('[contenteditable="true"],textarea')||t.length>400;
var err=t.length<1500&&/web page not available|this site can.t be reached|err_[a-z_]+|no internet|check your connection/i.test(t);
var cxbg=(function(){var el=document.elementFromPoint(Math.floor(window.innerWidth/2),Math.max(0,window.innerHeight-6));while(el){var c=getComputedStyle(el).backgroundColor;if(c&&c!=='transparent'&&!/,\s*0\)$/.test(c))return c;el=el.parentElement;}return '';})();
function cxFetch(o){fetch('/api/organizations/'+o+'/usage',{credentials:'include'}).then(function(r){window.__cxS=r.status;return r.json();}).then(function(j){window.__cxU=j;window.__cxK=Object.keys(j||{}).join(',');window.__cxT=Date.now();window.__cxF=(function(o){var a=[];for(var k in o){var v=o[k];if(v!==null&&v!==undefined){var s=JSON.stringify(v);a.push(k+'='+(s.length>70?s.slice(0,70)+'...':s));}}return a.join(' | ').slice(0,600);})(j||{});window.__cxM=JSON.stringify(j&&j.message_limit).slice(0,160);}).catch(function(e){window.__cxE=String(e).slice(0,80);});}
var org=((document.cookie.split('; ').filter(function(r){return r.indexOf('lastActiveOrg=')===0;})[0])||'').split('=')[1];
if(location.hostname==='claude.ai'&&(!window.__cxAt||Date.now()-window.__cxAt>45000)){window.__cxAt=Date.now();
if(org){cxFetch(org);}else{fetch('/api/organizations',{credentials:'include'}).then(function(r){return r.json();}).then(function(l){var o=l&&l[0]&&l[0].uuid;if(o){cxFetch(o);}else{window.__cxE='no org';}}).catch(function(e){window.__cxE=String(e).slice(0,80);});}}
return JSON.stringify({um:document.querySelectorAll('[data-testid="user-message"]').length,chat:location.pathname,bg:cxbg,usage:window.__cxU||null,diag:{org:!!org,st:window.__cxS||0,t:window.__cxT||0,f:window.__cxF||'',m:window.__cxM||'',keys:window.__cxK||'',err:window.__cxE||''},url:location.href,title:document.title,working:working,cont:cont,ok:ok,err:err,limit:lim,login:/^\/(login|logout)/.test(location.pathname)});
})()"""

    private val USAGE_JS = """(function(){
var t=(document.body&&document.body.innerText)||'';
var L=t.split('\n').map(function(x){return x.trim();}).filter(Boolean);
function sec(re){var i=-1;for(var k=0;k<L.length;k++){if(re.test(L[k])){i=k;break;}}if(i<0)return null;var blk=L.slice(i,i+6);var p=null,r=null;for(var j=0;j<blk.length;j++){var m=blk[j].match(/(\d{1,3}(?:\.\d+)?)\s*%/);if(m&&p===null)p=parseFloat(m[1]);if(/reset/i.test(blk[j])&&r===null)r=blk[j];}return {p:p,r:r};}
return JSON.stringify({s:sec(/current session|^session/i),w:sec(/weekly|all models|7.?day/i),dump:L.filter(function(x){return /%|reset/i.test(x);}).slice(0,10),login:/^\/(login|logout)/.test(location.pathname)});
})()"""

    private val CLICK_CONTINUE_JS = """(function(){
var b=[].slice.call(document.querySelectorAll('button')).filter(function(x){return /^continue${'$'}/i.test((x.innerText||'').trim());})[0];
if(b)b.click();})()"""

    private val DRAFT_JS = """(function(){var e=document.querySelector('div[contenteditable="true"],textarea');if(!e)return '-1';var t=(e.innerText||e.value||'').trim();return String(t.length>0?1:0);})()"""

    private val SEND_JS = """(function(){
var b=[].slice.call(document.querySelectorAll('button')).filter(function(x){return /send/i.test(x.getAttribute('aria-label')||'')&&!x.disabled;})[0];
if(b)b.click();})()"""
}
