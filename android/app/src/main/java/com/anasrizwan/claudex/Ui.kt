package com.anasrizwan.claudex

import android.os.Build
import androidx.activity.result.PickVisualMediaRequest
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.foundation.BorderStroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import java.util.Calendar
import androidx.compose.ui.graphics.toArgb
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.DateFormat
import java.util.Date

@Composable
fun ClaudexTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 -> if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFFE8A27F))
        else -> lightColorScheme(primary = Color(0xFFC15F3C))
    }
    MaterialTheme(
        colorScheme = scheme,
        shapes = Shapes(
            small = RoundedCornerShape(16.dp), medium = RoundedCornerShape(24.dp),
            large = RoundedCornerShape(32.dp), extraLarge = RoundedCornerShape(40.dp)
        ),
        content = content
    )
}

@Composable
private fun stateColor(s: State): Color = when (s) {
    State.WORKING -> MaterialTheme.colorScheme.tertiary
    State.READY -> MaterialTheme.colorScheme.primary
    State.LIMIT -> MaterialTheme.colorScheme.error
    else -> MaterialTheme.colorScheme.outline
}

private fun stateLabel(s: State) = when (s) {
    State.WORKING -> "Working"
    State.READY -> "Ready"
    State.LIMIT -> "Limit reached"
    State.SIGN_IN -> "Sign in needed"
    State.UNKNOWN -> if (Hub.isOnline) "Loading" else "Offline"
}

private fun countdown(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m ${sec}s"
}

@Composable
fun App() {
    val actv = LocalContext.current.findFragmentActivity()
    val sec = Lock.enabled && Lock.secure
    SideEffect { Lock.applySecure(actv, sec) }
    if (Lock.locked) { LockScreen(); return }
    AppBody()
}

@Composable
private fun AppBody() {
    var tab by remember { mutableIntStateOf(0) }
    var dir by remember { mutableIntStateOf(1) }
    var showAdd by remember { mutableStateOf(false) }
    var showCompose by remember { mutableStateOf(false) }
    fun go(t: Int) { if (t != tab) { dir = if (t > tab) 1 else -1; tab = t } }

    LaunchedEffect(Unit) { Hub.update = Updater.check() }
    val themePrimary = MaterialTheme.colorScheme.primary.toArgb()
    val themeOutline = MaterialTheme.colorScheme.outline.toArgb()
    LaunchedEffect(themePrimary, themeOutline) { Hub.setTheme(themePrimary, themeOutline) }

    val ctx0 = LocalContext.current
    var crash by remember { mutableStateOf(java.io.File(ctx0.filesDir, "crash.txt").takeIf { it.exists() }?.readText()) }
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    val uriH = LocalUriHandler.current

    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background, contentColor = MaterialTheme.colorScheme.onBackground) {
        Box(Modifier.fillMaxSize().imePadding()) {
            Column(Modifier.fillMaxSize().statusBarsPadding()) {
                if (tab == 1) Switcher(onPick = { Hub.tapAccount(it, tab == 1); go(1) })
                Springy(tab, dir, Modifier.weight(1f).fillMaxWidth()) {
                    when (tab) {
                        0 -> Dashboard(onOpen = { Hub.tapAccount(it, false); go(1) })
                        1 -> {
                            // The strip behind the floating dock takes Claude's own page colour, so the page seems to continue under it.
                            val pageBg by animateColorAsState(
                                Hub.pageBgMap[Hub.activeId]?.let { Color(it) } ?: MaterialTheme.colorScheme.background,
                                tween(250), label = "pageBg"
                            )
                            Box(Modifier.fillMaxSize().background(pageBg)) {
                                Box(
                                    Modifier.fillMaxSize()
                                        .then(if (imeOpen) Modifier else Modifier.padding(bottom = 88.dp).navigationBarsPadding())
                                ) { Browser(onBack = { go(0) }) }
                            }
                        }
                        else -> SettingsScreen()
                    }
                }
            }
            AnimatedVisibility(
                visible = !imeOpen,
                modifier = Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring<IntOffset>(0.55f, Spring.StiffnessMediumLow)) { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                Row(
                    Modifier.navigationBarsPadding().padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically
                ) {
                    Dock(tab) { go(it) }
                    AnimatedVisibility(
                        visible = tab == 0 || (tab == 1 && Hub.activeId != null),
                        enter = scaleIn(spring<Float>(0.4f, Spring.StiffnessMedium)) + fadeIn(),
                        exit = scaleOut() + fadeOut()
                    ) {
                        FloatingActionButton(
                            onClick = { if (tab == 0) showAdd = true else showCompose = true },
                            shape = CircleShape
                        ) { Icon(if (tab == 0) Icons.Default.Add else Icons.Default.Edit, if (tab == 0) "Add account" else "Compose") }
                    }
                }
            }
        }
    }

    crash?.let { t ->
        AlertDialog(
            onDismissRequest = { },
            title = { Text("ClaudeX had a problem") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Please send this report to the developer so it can be fixed. It contains only the error, app version and phone model, no chats or accounts.", style = MaterialTheme.typography.bodySmall)
                    Button({
                        runCatching { ctx0.startActivity(CrashLog.emailIntent(t)) }
                            .onFailure { clip.setText(androidx.compose.ui.text.AnnotatedString(t)) }
                    }, Modifier.fillMaxWidth()) { Text("Email to developer") }
                    OutlinedButton({ uriH.openUri(CrashLog.githubUrl(t)) }, Modifier.fillMaxWidth()) { Text("Report on GitHub") }
                    TextButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(t)) }, Modifier.fillMaxWidth()) { Text("Copy report") }
                    Text(t.take(900), style = MaterialTheme.typography.bodySmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace)
                }
            },
            confirmButton = { TextButton({ CrashLog.file(ctx0).delete(); crash = null }) { Text("Dismiss") } }
        )
    }

    if (showAdd) NameDialog("Add account", "", "Add", { showAdd = false }) { Hub.add(it); showAdd = false; tab = 1 }
    if (showCompose) ComposeDialog({ showCompose = false }) { text ->
        Hub.activeId?.let { Hub.insertText(it, text) }; showCompose = false
    }
    Hub.update?.let { u -> UpdateDialog(u) }
    Hub.chooserReq?.let { FileSheet(it) }
    Hub.external?.let { ExternalDialog(it) }
}

@Composable
private fun Switcher(onPick: (String) -> Unit) {
    if (Hub.accounts.isEmpty()) return
    LazyRow(
        Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(Hub.accounts, key = { it.id }) { a ->
            val active = a.id == Hub.activeId
            val st = Hub.live[a.id]?.state ?: State.UNKNOWN
            val pct = (Hub.live[a.id]?.let { if (it.fivePct >= 0f) it.fivePct else it.usedPct.toFloat() } ?: -1f).let { if (it >= 0f) it else Hub.meterPct(a.id) }
            Column(
                Modifier.clip(RoundedCornerShape(24.dp))
                    .scale(animateFloatAsState(if (active) 1.06f else 1f, spring(0.38f, Spring.StiffnessMedium), label = "chip").value)
                    .background(animateColorAsState(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, spring(stiffness = Spring.StiffnessMedium), label = "chipc").value)
                    .clickable { onPick(a.id) }
                    .padding(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(stateColor(st)))
                Spacer(Modifier.width(8.dp))
                Text(a.name, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
                    val mc = Hub.meterCount(a.id)
                    if (pct < 0f && mc > 0) Text("  $mc msg", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(6.dp))
                UsageBar(maxOf(pct, 0f), Modifier.fillMaxWidth().height(5.dp))
            }
        }
    }
}

@Composable
private fun Dashboard(onOpen: (String) -> Unit) {
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(1000) } }
    var rename by remember { mutableStateOf<Account?>(null) }
    var delete by remember { mutableStateOf<Account?>(null) }
    var config by remember { mutableStateOf<Account?>(null) }
    var filter by remember { mutableIntStateOf(0) }
    var capFor by remember { mutableStateOf<Account?>(null) }

    if (Hub.accounts.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("No accounts yet", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            Text("Tap + to add your first Claude account, then sign in to it once. Add as many as you like.", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        return
    }
    val shown = Hub.accounts.filter { a ->
        val st = Hub.live[a.id]?.state ?: State.UNKNOWN
        when (filter) { 1 -> st == State.READY; 2 -> st == State.WORKING; 3 -> st == State.LIMIT; else -> true }
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp, 12.dp, 16.dp, 170.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item { Text("Dashboard", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold) }
        item { BatteryBanner(now) }
        item { Overview(now) }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("All", "Ready", "Working", "Limited").forEachIndexed { i, l ->
                    FilterChip(filter == i, { filter = i }, { Text(l) }, shape = RoundedCornerShape(50))
                }
            }
        }
        if (shown.isEmpty()) item {
            Text("No accounts match this filter.", color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(8.dp))
        }
        items(shown, key = { it.id }) { a ->
            AccountCard(
                a, Hub.live[a.id] ?: Live(), now,
                Modifier.animateItem(placementSpec = spring<IntOffset>(0.6f, Spring.StiffnessMediumLow))
                    .animateContentSize(spring<IntSize>(0.6f, Spring.StiffnessMediumLow)),
                onOpen = { onOpen(a.id) }, onAutomation = { config = a },
                onRename = { rename = a }, onReload = { Hub.reload(a.id) }, onDelete = { delete = a }, onClearLimit = { Hub.clearLimit(a.id) }, onSetCap = { capFor = a }
            )
        }
    }
    config?.let { a -> ConfigDialog(a.id) { config = null } }
    capFor?.let { a ->
        NameDialog(
            "Messages per window (blank = learn it)",
            (Hub.meter[a.id]?.manualCap ?: 0).let { if (it > 0) "$it" else "" }, "Save", { capFor = null }
        ) { Hub.setManualCap(a.id, it.trim().toIntOrNull() ?: 0); capFor = null }
    }
    rename?.let { a -> NameDialog("Rename account", a.name, "Save", { rename = null }) { Hub.rename(a.id, it); rename = null } }
    delete?.let { a ->
        ConfirmDialog(
            "Remove ${a.name}?",
            "This signs ${a.name} out on this phone and deletes its saved session, " +
                (if (a.prompts.isNotEmpty()) "${a.prompts.size} saved workflow step(s), " else "") +
                "alarms and limit data. Your Claude account itself is not affected. This can't be undone.",
            "Remove", { delete = null }
        ) { Hub.remove(a.id); delete = null }
    }
}

@Composable
private fun Overview(now: Long) {
    val lives = Hub.accounts.map { it to (Hub.live[it.id] ?: Live()) }
    val ready = lives.count { it.second.state == State.READY }
    val working = lives.count { it.second.state == State.WORKING }
    val limited = lives.count { it.second.state == State.LIMIT }
    val signIn = lives.count { it.second.state == State.SIGN_IN }
    val next = lives.mapNotNull { (a, l) ->
        val t = if (l.state == State.LIMIT && l.resetAt > now) l.resetAt else if (l.fiveAt > now) l.fiveAt else 0L
        if (t > 0) a.name to t else null
    }.minByOrNull { it.second }
    val usages = lives.map { (a, l) -> if (l.fivePct >= 0f) l.fivePct else if (l.usedPct >= 0) l.usedPct.toFloat() else Hub.meterPct(a.id) }.filter { it >= 0f }
    val msgs = lives.sumOf { Hub.meterCount(it.first.id) }
    Card(shape = RoundedCornerShape(32.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${lives.size} account${if (lives.size == 1) "" else "s"}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (Hub.isOnline) "Online" else "Offline, timers keep running",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Box(Modifier.size(12.dp).clip(CircleShape).background(if (Hub.isOnline) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Stat("Ready", ready, MaterialTheme.colorScheme.primary, Modifier.weight(1f))
                Stat("Working", working, MaterialTheme.colorScheme.tertiary, Modifier.weight(1f))
                Stat("Limited", limited, MaterialTheme.colorScheme.error, Modifier.weight(1f))
                if (signIn > 0) Stat("Sign in", signIn, MaterialTheme.colorScheme.outline, Modifier.weight(1f))
            }
            if (next != null) Text(
                "Next reset: ${next.first} in ${countdown(next.second - now)}",
                fontWeight = FontWeight.SemiBold
            )
            if (usages.isNotEmpty()) UsageRow("Average usage (figures and estimates)", usages.average().toFloat(), 0L, now)
            if (msgs > 0) Text("Messages counted this window: $msgs", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                FilledTonalButton({ Hub.checkNow() }, enabled = !Hub.checking && Hub.isOnline, shape = RoundedCornerShape(50)) {
                    Text(if (Hub.checking) "Checking..." else "Check all now")
                }
                val seen = Hub.accounts.mapNotNull { Hub.lastSeen[it.id] }
                Text(
                    when {
                        !Hub.isOnline -> "Offline: showing saved details"
                        seen.isEmpty() -> "Not checked yet"
                        else -> "Oldest check ${countdown(now - seen.min())} ago"
                    },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Stat(label: String, n: Int, color: Color, modifier: Modifier) {
    Surface(modifier, shape = RoundedCornerShape(20.dp), color = color.copy(alpha = 0.16f)) {
        Column(Modifier.padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text("$n", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold, color = color)
            Text(label, style = MaterialTheme.typography.labelSmall, color = color)
        }
    }
}

@Composable
private fun Pill(text: String) {
    Surface(shape = RoundedCornerShape(50), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 5.dp), style = MaterialTheme.typography.labelSmall, maxLines = 1)
    }
}

@Composable
private fun AccountCard(
    a: Account, l: Live, now: Long, modifier: Modifier,
    onOpen: () -> Unit, onAutomation: () -> Unit, onRename: () -> Unit, onReload: () -> Unit, onDelete: () -> Unit, onClearLimit: () -> Unit, onSetCap: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    val sc = stateColor(l.state)
    Card(modifier, shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(sc.copy(alpha = 0.2f)), contentAlignment = Alignment.Center) {
                    Text(a.name.take(1).uppercase(), fontWeight = FontWeight.ExtraBold, color = sc, style = MaterialTheme.typography.titleMedium)
                }
                Column(Modifier.weight(1f)) {
                    Text(a.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        when {
                            l.state == State.SIGN_IN -> "Open it and sign in to Claude"
                            l.title.isNotBlank() -> l.title
                            else -> "No chat open"
                        },
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
                Surface(shape = RoundedCornerShape(50), color = sc.copy(alpha = 0.18f)) {
                    Text(stateLabel(l.state) + if (!Hub.isOnline && l.state != State.UNKNOWN && l.state != State.LIMIT) " · saved" else "", Modifier.padding(10.dp, 5.dp), color = sc, fontWeight = FontWeight.SemiBold, style = MaterialTheme.typography.labelMedium)
                }
                Box {
                    IconButton({ menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                    DropdownMenu(menu, { menu = false }) {
                        DropdownMenuItem({ Text("Rename") }, { menu = false; onRename() })
                        DropdownMenuItem({ Text("Reload page") }, { menu = false; onReload() })
                        if (l.state == State.LIMIT) DropdownMenuItem({ Text("Clear limit (mark ready)") }, { menu = false; onClearLimit() })
                        DropdownMenuItem({ Text("Set message limit") }, { menu = false; onSetCap() })
                        DropdownMenuItem({ Text("Automation") }, { menu = false; onAutomation() })
                        DropdownMenuItem({ Text("Remove account", color = MaterialTheme.colorScheme.error) }, { menu = false; onDelete() })
                    }
                }
            }
            val si = Hub.sessionInfo[a.id]
            val (sTxt, sCol) = when {
                si == null -> "Session not verified yet" to MaterialTheme.colorScheme.outline
                si.first -> "Session active" to MaterialTheme.colorScheme.primary
                else -> "Session expired, sign in" to MaterialTheme.colorScheme.error
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(sCol))
                Text(
                    sTxt + (si?.let { "  ·  checked ${countdown(now - it.second)} ago" + if (!Hub.isOnline) " (saved)" else "" } ?: ""),
                    style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (l.fivePct < 0f && l.weekPct < 0f && l.usedPct < 0) MeterPanel(a.id, now, Hub.usageNote[a.id].orEmpty(), l.state == State.LIMIT, l.resetAt)
            else UsageBars(
                if (l.fivePct < 0f && l.usedPct >= 0) l.copy(fivePct = l.usedPct.toFloat(), fiveAt = l.sessionResetAt) else l,
                now, Hub.usageNote[a.id].orEmpty()
            )
            if (l.state == State.LIMIT) {
                if (l.resetAt > 0) ClockBlock(
                    "Resets in", clock(l.resetAt - now),
                    "at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(l.resetAt))}",
                    ((l.resetAt - now) / 18_000_000f).coerceIn(0f, 1f), l.resetAt
                ) else ClockBlock(
                    "Limit hit", clock((now - l.limitSince).coerceAtLeast(0)) + " ago",
                    "Claude did not show a reset time",
                    (((now - l.limitSince).coerceAtLeast(0)) % 3_600_000L) / 3_600_000f, now
                )
            } else if (l.sessionResetAt > now && l.fivePct < 0f) {
                ClockBlock(
                    "Session resets in", clock(l.sessionResetAt - now),
                    "at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(l.sessionResetAt))}",
                    ((l.sessionResetAt - now) / 18_000_000f).coerceIn(0f, 1f), l.sessionResetAt
                )
            }
            Hub.autoNote[a.id]?.let { Text("Automation: $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            val pills = buildList {
                if (a.prompts.isNotEmpty()) add("${a.prompts.size} step${if (a.prompts.size == 1) "" else "s"} queued")
                if (Hub.isRunning(a.id)) add("Workflow running")
                if (a.chainAlways) add("Auto-send when ready")
                when (a.alarm) { AlarmMode.ONCE -> add("Alarm once"); AlarmMode.EVERY -> add("Alarm every reset"); else -> {} }
            }
            if (pills.isNotEmpty()) {
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) { pills.forEach { Pill(it) } }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Auto-continue", Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                Switch(a.autoContinue, { Hub.setAuto(a.id, it) })
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilledTonalButton(onOpen, shape = RoundedCornerShape(50)) { Text("Open") }
                OutlinedButton(onAutomation, shape = RoundedCornerShape(50)) { Text("Automation") }
                Spacer(Modifier.weight(1f))
                Text(
                    Hub.lastSeen[a.id]?.let { "Checked ${countdown(now - it)} ago" } ?: "Not checked yet",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun Browser(onBack: () -> Unit) {
    val acc = Hub.accounts.firstOrNull { it.id == Hub.activeId }
    if (acc == null) {
        Box(Modifier.fillMaxSize(), Alignment.Center) { Text("Add an account to get started") }
        return
    }
    BackHandler {
        val w = Hub.view(acc)
        if (w.canGoBack()) w.goBack() else onBack()
    }
    Column(Modifier.fillMaxSize()) {
        if (!Hub.isolated) Text(
            "Your WebView is too old for separate sessions. Update Android System WebView so each account stays signed in separately.",
            Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error
        )
        AndroidView(
            factory = { android.widget.FrameLayout(it) },
            update = { fl ->
                @Suppress("UNUSED_VARIABLE") val r = Hub.rev
                val w = Hub.view(acc)
                if (w.parent !== fl) {
                    (w.parent as? ViewGroup)?.removeView(w)
                    fl.removeAllViews()
                    Hub.attach(w, fl.context)
                    fl.addView(w, ViewGroup.LayoutParams(-1, -1))
                    w.requestFocus()
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}

@Composable
private fun SettingsScreen() {
    val ctx = LocalContext.current
    val uri = LocalUriHandler.current
    val scope = rememberCoroutineScope()
    var msg by remember { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("Settings", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
        LockSettingsCard()
        BackgroundSafetyCard()
        Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Diagnostics", fontWeight = FontWeight.Bold)
                Text(if (Hub.isOnline) "Phone is online." else "Phone is offline: timers keep running from saved limits.", style = MaterialTheme.typography.bodySmall)
                Text(
                    if (Hub.batteryOk()) "Battery: unrestricted (automation can run with the screen off)."
                    else "Battery: RESTRICTED. Automation may not run with the screen off. Use Allow on the dashboard banner.",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (Hub.batteryOk()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                )
                if (Hub.accounts.isEmpty()) Text("No accounts yet.", style = MaterialTheme.typography.bodySmall)
                Hub.accounts.forEach { a ->
                    Column {
                        Text(a.name, fontWeight = FontWeight.SemiBold)
                        Text(Hub.diag[a.id] ?: "waiting for the page to load (open this account once)", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Hub.autoNote[a.id]?.let { Text("automation: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        Text(Hub.meterText(a.id), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Hub.probeNote[a.id]?.let { Text("usage page: $it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    }
                }
                Text("If the usage bars stay empty, send this to the developer.", style = MaterialTheme.typography.bodySmall)
            }
        }
        Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("ClaudeX ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text("Multi-account switcher and live dashboard for Claude.")
                Button({
                    msg = "Checking..."
                    scope.launch {
                        val u = Updater.latest()
                        if (u != null && Updater.newer(u.version, BuildConfig.VERSION_NAME)) { Hub.update = u; msg = "" }
                        else msg = if (u == null) "Could not reach GitHub." else "You are on the latest version."
                    }
                }, shape = RoundedCornerShape(20.dp)) { Text("Check for updates") }
                if (msg.isNotEmpty()) Text(msg)
            }
        }
        Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Background monitoring", fontWeight = FontWeight.Bold)
                    Text("Keeps watching sessions so you get reset and finished notifications.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(Hub.monitor, { Hub.toggleMonitor(it) })
            }
        }
        Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Match Claude to the app", fontWeight = FontWeight.Bold)
                    Text("Rounds and softens the message box and tints the page with the app colour. Turn off if Claude looks wrong.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(Hub.styling, { Hub.toggleStyling(it) })
            }
        }
        Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("About", fontWeight = FontWeight.Bold)
                Text("Created by Anas Rizwan")
                Text("Usage bars read the same numbers Claude reports, using the approach of Claude Counter (MIT) by she-llac.", style = MaterialTheme.typography.bodySmall)
                TextButton({ uri.openUri("mailto:anasrizz@proton.me") }) { Text("Legal contact: anasrizz@proton.me") }
                TextButton({ uri.openUri("https://github.com/AnasRiz911/ClaudeX") }) { Text("Source code on GitHub") }
                Text(
                    "Unofficial tool, not affiliated with or endorsed by Anthropic. ClaudeX never sees or stores your password: you sign in inside Claude's own page. Use it in line with Anthropic's terms and usage policies.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

@Composable
private fun NameDialog(title: String, initial: String, ok: String, onDismiss: () -> Unit, onOk: (String) -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(v, { v = it }, label = { Text("Name (e.g. Work, Personal)") }, singleLine = true) },
        confirmButton = { Button({ onOk(v) }) { Text(ok) } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ComposeDialog(onDismiss: () -> Unit, onInsert: (String) -> Unit) {
    var v by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Compose") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(v, { v = it }, Modifier.fillMaxWidth().heightIn(min = 160.dp), label = { Text("Message") })
                Text("Inserted into the chat box. To attach files, tap the + / paperclip in Claude, which opens your phone's file picker.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = { Button({ onInsert(v) }, enabled = v.isNotBlank()) { Text("Insert in chat") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun SectionCard(title: String, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            content()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ConfigDialog(id: String, onDismiss: () -> Unit) {
    val a = Hub.accounts.firstOrNull { it.id == id } ?: return
    var text by remember { mutableStateOf("") }
    var picked by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    var err by remember { mutableStateOf("") }
    var delStep by remember { mutableStateOf<Prompt?>(null) }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { l -> if (l.isNotEmpty()) picked = (picked + l).distinct().take(6) }
    delStep?.let { p ->
        ConfirmDialog(
            "Delete this step?",
            "\"${p.text.take(60).ifBlank { "files only" }}\"${if (p.files.isNotEmpty()) " and its ${p.files.size} attached file(s)" else ""} will be deleted from this phone. This can't be undone.",
            "Delete", { delStep = null }
        ) { Hub.removePrompt(id, p.id); delStep = null }
    }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).imePadding().navigationBarsPadding()
                .padding(horizontal = 16.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Column(Modifier.padding(horizontal = 4.dp)) {
                Text(a.name, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Text("Alerts and automation", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SectionCard("Alarm when the session resets") {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AlarmMode.values().forEach { m ->
                        FilterChip(
                            selected = a.alarm == m,
                            onClick = { Hub.edit(id) { it.copy(alarm = m) } },
                            label = { Text(when (m) { AlarmMode.OFF -> "Off"; AlarmMode.ONCE -> "Once"; AlarmMode.EVERY -> "Every time" }, Modifier.fillMaxWidth(), textAlign = androidx.compose.ui.text.style.TextAlign.Center) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
                Text("Rings like a system alarm and shows over the lock screen. Once switches itself off after ringing.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }

            SectionCard("Workflow steps") {
                val sub = MaterialTheme.colorScheme.onSurfaceVariant
                Text("Steps are sent one after another and stay on this phone until sent. They start when the session resets, or tap Run now.", style = MaterialTheme.typography.bodySmall, color = sub)
                val running = Hub.isRunning(id)
                if (running) {
                    OutlinedButton({ Hub.stopWorkflow(id) }, Modifier.fillMaxWidth()) { Text("Stop workflow") }
                    Text("Running: each next step is sent when Claude finishes the current one.", style = MaterialTheme.typography.bodySmall, color = sub)
                } else {
                    Button({ Hub.startWorkflow(id) }, Modifier.fillMaxWidth(), enabled = a.prompts.isNotEmpty()) { Text("Run now") }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Press Send automatically", fontWeight = FontWeight.SemiBold)
                        Text("Off: after a reset only the first step is typed in and you press Send.", style = MaterialTheme.typography.bodySmall, color = sub)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(a.resetSend, { Hub.edit(id) { a2 -> a2.copy(resetSend = it) } })
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Send steps whenever the session is ready", fontWeight = FontWeight.SemiBold)
                        Text("Starts on its own when Claude is idle (and nothing is being typed), then continues after each finished task. No reset needed.", style = MaterialTheme.typography.bodySmall, color = sub)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(a.chainAlways, { Hub.edit(id) { a2 -> a2.copy(chainAlways = it) } })
                }
                HorizontalDivider()
                if (a.prompts.isEmpty()) Text("No steps yet.", color = sub)
                a.prompts.forEachIndexed { i, p ->
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Step ${i + 1}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                                Text(p.text.ifBlank { "(files only)" }, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (p.files.isNotEmpty()) Text("${p.files.size} file(s): ${p.files.joinToString { it.name }}", style = MaterialTheme.typography.bodySmall, color = sub, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton({ Hub.movePrompt(id, p.id, -1) }, enabled = i > 0) { Text("▲") }
                            IconButton({ Hub.movePrompt(id, p.id, 1) }, enabled = i < a.prompts.lastIndex) { Text("▼") }
                            IconButton({ delStep = p }) { Icon(Icons.Default.Delete, "Delete step") }
                        }
                    }
                }
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("New step (e.g. continue)") }, minLines = 2, shape = RoundedCornerShape(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton({ Lock.beginExternal(); pick.launch(arrayOf("*/*")) }, Modifier.weight(1f)) {
                        Text(if (picked.isEmpty()) "Attach files" else "${picked.size} file(s)", maxLines = 1)
                    }
                    Button({
                        err = if (Hub.addPrompt(id, text, picked)) "" else "Could not use those files (max 6, 3 MB each)."
                        if (err.isEmpty()) { text = ""; picked = emptyList() }
                    }, Modifier.weight(1f), enabled = text.isNotBlank() || picked.isNotEmpty()) { Text("Add step") }
                }
                if (picked.isNotEmpty()) TextButton({ picked = emptyList() }) { Text("Clear attached files") }
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }

            Button(onDismiss, Modifier.fillMaxWidth().height(52.dp)) { Text("Done") }
        }
    }
}

private fun clock(ms: Long): String {
    val t = (ms / 1000).coerceAtLeast(0)
    val h = t / 3600; val m = (t % 3600) / 60; val sec = t % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, sec) else "%02d:%02d".format(m, sec)
}

@Composable
private fun ClockBlock(label: String, digits: String, sub: String, fraction: Float, handsAt: Long) {
    Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        ClockFace(fraction, handsAt, 52.dp)
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(digits, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** Small animated clock: ring = time left, hands = time of day it ends, thin hand sweeps live. */
@Composable
private fun ClockFace(fraction: Float, handsAt: Long, size: Dp) {
    val ring = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.tertiary
    val sweep by animateFloatAsState(fraction, spring(0.6f, Spring.StiffnessLow), label = "sweep")
    val sec by rememberInfiniteTransition(label = "sec").animateFloat(
        0f, 360f, infiniteRepeatable(tween(60_000, easing = LinearEasing)), label = "secHand"
    )
    val u = size.value
    Canvas(Modifier.size(size)) {
        val w = (u / 12f).dp.toPx()
        val arc = Size(this.size.width - w, this.size.height - w)
        val tl = Offset(w / 2, w / 2)
        drawArc(track, -90f, 360f, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
        drawArc(ring, -90f, 360f * sweep, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
        val c = center
        val r = this.size.minDimension / 2 - w - (u / 16f).dp.toPx()
        for (i in 0 until 12 step 3) {
            val ang = Math.toRadians(i * 30.0 - 90)
            val len = (u / 12f).dp.toPx()
            drawLine(
                track, Offset(c.x + (r * cos(ang)).toFloat(), c.y + (r * sin(ang)).toFloat()),
                Offset(c.x + ((r - len) * cos(ang)).toFloat(), c.y + ((r - len) * sin(ang)).toFloat()),
                strokeWidth = (u / 36f).dp.toPx(), cap = StrokeCap.Round
            )
        }
        val cal = Calendar.getInstance().apply { timeInMillis = handsAt }
        val min = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60.0
        val hr = (cal.get(Calendar.HOUR) % 12) + min / 60.0
        fun hand(deg: Double, len: Float, col: Color, sw: Float) {
            val ang = Math.toRadians(deg - 90)
            drawLine(col, c, Offset(c.x + (len * cos(ang)).toFloat(), c.y + (len * sin(ang)).toFloat()), strokeWidth = sw, cap = StrokeCap.Round)
        }
        hand(hr * 30, r * 0.5f, ink, (u / 24f).dp.toPx())
        hand(min * 6, r * 0.78f, ink, (u / 32f).dp.toPx())
        hand(sec.toDouble(), r * 0.9f, accent, (u / 48f).dp.toPx())
        drawCircle(ink, (u / 28f).dp.toPx(), c)
    }
}

/** Plays a springy entrance when the tab changes. Only one tab exists at a time, so the WebView never has two parents. */
@Composable
private fun Springy(key: Int, dir: Int, modifier: Modifier, content: @Composable () -> Unit) {
    val p = remember(key) { Animatable(0f) }
    LaunchedEffect(key) { p.animateTo(1f, spring(0.55f, Spring.StiffnessMediumLow)) }
    Box(
        modifier.graphicsLayer {
            alpha = p.value.coerceIn(0f, 1f)
            translationX = (1f - p.value) * dir * 56.dp.toPx()
            val sc = 0.94f + 0.06f * p.value
            scaleX = sc; scaleY = sc
        }
    ) { content() }
}

@Composable
private fun Dock(tab: Int, onTab: (Int) -> Unit) {
    val items = listOf(
        Triple(Icons.Default.Home, "Dashboard", 0),
        Triple(Icons.Default.AccountCircle, "Claude", 1),
        Triple(Icons.Default.Settings, "Settings", 2)
    )
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 3.dp, shadowElevation = 16.dp,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(
            Modifier.padding(6.dp).animateContentSize(spring(0.6f, Spring.StiffnessMediumLow)),
            horizontalArrangement = Arrangement.spacedBy(2.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (icon, label, i) ->
                val sel = tab == i
                val scale by animateFloatAsState(if (sel) 1f else 0.94f, spring(0.3f, Spring.StiffnessMedium), label = "dockScale")
                val bg by animateColorAsState(if (sel) MaterialTheme.colorScheme.primary else Color.Transparent, spring(stiffness = Spring.StiffnessMedium), label = "dockBg")
                val fg by animateColorAsState(if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant, spring(stiffness = Spring.StiffnessMedium), label = "dockFg")
                Row(
                    Modifier.scale(scale).clip(CircleShape).background(bg)
                        .clickable { onTab(i) }
                        .padding(horizontal = if (sel) 18.dp else 14.dp, vertical = 12.dp)
                        .animateContentSize(spring(0.5f, Spring.StiffnessMedium)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, label, tint = fg)
                    AnimatedVisibility(
                        sel,
                        enter = expandHorizontally(spring<IntSize>(0.5f, Spring.StiffnessMedium)) + fadeIn(),
                        exit = shrinkHorizontally(spring<IntSize>(stiffness = Spring.StiffnessMedium)) + fadeOut()
                    ) {
                        Text(label, Modifier.padding(start = 8.dp), color = fg, fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                }
            }
        }
    }
}

@Composable
private fun UpdateDialog(u: Updater.Rel) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var progress by remember { mutableFloatStateOf(-1f) }
    var file by remember { mutableStateOf<java.io.File?>(null) }
    var msg by remember { mutableStateOf("") }
    var failed by remember { mutableStateOf(false) }
    val busy = progress >= 0f && file == null
    val needPerm = "Allow ClaudeX to install apps on the screen that opened, then come back and tap Install."
    AlertDialog(
        onDismissRequest = { if (!busy) Hub.update = null },
        title = { Text("Update ${u.version} available") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(u.notes.ifBlank { "A new version of ClaudeX is ready to install." }.take(500))
                if (busy) {
                    LinearProgressIndicator(progress = { progress }, Modifier.fillMaxWidth())
                    Text("Downloading ${(progress * 100).toInt()}%")
                }
                if (msg.isNotEmpty()) Text(msg, color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant)
            }
        },
        confirmButton = {
            Button(enabled = !busy, onClick = {
                val f = file
                if (f != null) {
                    if (Updater.installFile(ctx, f)) Hub.update = null else { failed = false; msg = needPerm }
                } else scope.launch {
                    msg = ""; failed = false; progress = 0f
                    try {
                        val d = Updater.fetch(ctx, u) { progress = it }
                        file = d; progress = 1f
                        if (Updater.installFile(ctx, d)) Hub.update = null else msg = needPerm
                    } catch (e: Exception) {
                        progress = -1f; failed = true; msg = "Download failed. Check your connection and try again."
                    }
                }
            }) { Text(if (file != null) "Install" else if (failed) "Retry" else "Download and install") }
        },
        dismissButton = { TextButton({ Hub.update = null }, enabled = !busy) { Text("Later") } }
    )
}

/** Our own attach sheet, shown instead of the system file dialog when Claude asks for a file. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun FileSheet(r: Hub.ChooserReq) {
    val multi = r.params.mode == android.webkit.WebChromeClient.FileChooserParams.MODE_OPEN_MULTIPLE
    fun finish(list: List<android.net.Uri>) {
        if (Hub.chooserReq !== r) return
        Hub.chooserReq = null
        val l = if (multi) list else list.take(1)
        r.cb.onReceiveValue(if (l.isEmpty()) null else l.toTypedArray())
    }
    val types = r.params.acceptTypes.filter { it.isNotBlank() }.ifEmpty { listOf("*/*") }.toTypedArray()
    val files = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { finish(it) }
    val media = rememberLauncherForActivityResult(ActivityResultContracts.PickMultipleVisualMedia()) { finish(it) }
    ModalBottomSheet(onDismissRequest = { finish(emptyList()) }) {
        Column(Modifier.navigationBarsPadding().padding(horizontal = 20.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Attach to Claude", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
            FilledTonalButton(
                { Lock.beginExternal(); media.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)) },
                Modifier.fillMaxWidth().height(56.dp), shape = CircleShape
            ) { Text("Photos and videos", fontWeight = FontWeight.SemiBold) }
            FilledTonalButton({ Lock.beginExternal(); files.launch(types) }, Modifier.fillMaxWidth().height(56.dp), shape = CircleShape) {
                Text("Files and documents", fontWeight = FontWeight.SemiBold)
            }
            TextButton({ finish(emptyList()) }, Modifier.fillMaxWidth()) { Text("Cancel") }
        }
    }
}

@Composable
private fun ExternalDialog(url: String) {
    val ctx = LocalContext.current
    val host = runCatching { android.net.Uri.parse(url).host }.getOrNull() ?: url
    AlertDialog(
        onDismissRequest = { Hub.external = null },
        title = { Text("Leave Claude?") },
        text = { Text("This link goes to $host, which is outside Claude. Stay here to keep your sessions safe, or open it in your browser instead.") },
        confirmButton = { Button({ Hub.external = null }) { Text("Stay on Claude") } },
        dismissButton = {
            TextButton({
                runCatching {
                    ctx.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(url)).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                Hub.external = null
            }) { Text("Open in browser") }
        }
    )
}

@Composable
private fun UsageBars(l: Live, now: Long, note: String = "") {
    if (l.fivePct < 0f && l.weekPct < 0f) {
        Text(
            when {
                !Hub.isOnline -> "Usage: offline, no saved numbers yet"
                note.isNotBlank() -> note
                else -> "Usage: waiting for data (Settings, Diagnostics shows why)"
            },
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        return
    }
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (l.fivePct >= 0f) UsageRow("Session (5h)", l.fivePct, l.fiveAt, now)
            if (l.weekPct >= 0f) UsageRow("Weekly (7d)", l.weekPct, l.weekAt, now)
            if (l.usageAt > 0) Text(
                "Updated ${countdown(now - l.usageAt)} ago" + if (!Hub.isOnline) " · saved" else "",
                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun UsageRow(label: String, pct: Float, resetAt: Long, now: Long) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${pct.roundToInt()}%" + when {
                    resetAt > now -> "  ·  resets in ${countdown(resetAt - now)} (${resetStamp(resetAt, now)})"
                    resetAt > 0 -> "  ·  reset at ${resetStamp(resetAt, now)}, refreshing"
                    else -> ""
                },
                style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold
            )
        }
        UsageBar(pct, Modifier.fillMaxWidth().height(8.dp))
    }
}

/** A rounded progress bar: normal colour, then warm as usage climbs, red near the limit. */
@Composable
private fun UsageBar(pct: Float, modifier: Modifier) {
    val p by animateFloatAsState((pct / 100f).coerceIn(0f, 1f), spring(0.7f, Spring.StiffnessLow), label = "usage")
    val col by animateColorAsState(
        when {
            pct >= 90f -> MaterialTheme.colorScheme.error
            pct >= 70f -> MaterialTheme.colorScheme.tertiary
            else -> MaterialTheme.colorScheme.primary
        },
        label = "usageColor"
    )
    Box(modifier.clip(CircleShape).background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.28f))) {
        Box(Modifier.fillMaxHeight().fillMaxWidth(p).clip(CircleShape).background(col))
    }
}

@Composable
private fun ConfirmDialog(title: String, text: String, confirm: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            Button(onConfirm, colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError)) { Text(confirm) }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } }
    )
}

/** Exact reset time: just the clock time today, otherwise date and time. */
private fun resetStamp(t: Long, now: Long): String {
    val day = java.text.SimpleDateFormat("yyyyMMdd", java.util.Locale.US)
    return if (day.format(Date(t)) == day.format(Date(now))) DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(t))
    else DateFormat.getDateTimeInstance(DateFormat.SHORT, DateFormat.SHORT).format(Date(t))
}

@Composable
private fun BatteryBanner(now: Long) {
    val ctx = LocalContext.current
    val ok = remember(now / 2000) { Hub.batteryOk() }
    if (ok) return
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
        Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Allow background running", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onErrorContainer)
            Text(
                "Android is limiting ClaudeX while the screen is off, so reset alarms and automation can be late or never run. Tap Allow and choose Unrestricted / Don't optimise.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onErrorContainer
            )
            Button({
                Lock.beginExternal()
                runCatching {
                    ctx.startActivity(
                        android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + ctx.packageName))
                            .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    )
                }
            }) { Text("Allow") }
        }
    }
}

@Composable
private fun CheckRow(label: String, ok: Boolean, fix: String?, onFix: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(if (ok) "OK" else "FIX", fontWeight = FontWeight.ExtraBold, style = MaterialTheme.typography.labelMedium,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error, modifier = Modifier.width(30.dp))
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
        if (!ok && fix != null) TextButton(onFix) { Text(fix) }
    }
}

@Composable
private fun BackgroundSafetyCard() {
    val ctx = LocalContext.current
    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(2000) } }
    val battery = remember(now) { Hub.batteryOk() }
    val notif = remember(now) { androidx.core.app.NotificationManagerCompat.from(ctx).areNotificationsEnabled() }
    val exact = remember(now) { Build.VERSION.SDK_INT < 31 || ctx.getSystemService(android.app.AlarmManager::class.java).canScheduleExactAlarms() }
    val hbAge = now - Hub.heartbeat
    fun open(i: android.content.Intent) { Lock.beginExternal(); runCatching { ctx.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) } }
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Background safety", fontWeight = FontWeight.Bold)
            Text("What automation needs to keep working with the screen off, offline or after a restart.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            CheckRow("Runs without battery limits", battery, "Allow") {
                open(android.content.Intent(android.provider.Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, android.net.Uri.parse("package:" + ctx.packageName)))
            }
            CheckRow("Notifications allowed", notif, "Open") {
                open(android.content.Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            CheckRow("Exact alarms allowed", exact, "Allow") {
                open(android.content.Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, android.net.Uri.parse("package:" + ctx.packageName)))
            }
            CheckRow("Background monitor on", Hub.monitor, null) {}
            CheckRow(
                "Monitor alive (last beat " + (if (Hub.heartbeat == 0L) "none yet" else countdown(hbAge) + " ago") + ")",
                Hub.heartbeat != 0L && hbAge < 30_000, null
            ) {}
            Text(Hub.pendingSummary(), style = MaterialTheme.typography.bodySmall)
            Text(
                "Safety net: a keep-alive job runs every 15 minutes, the app restarts itself after a reboot or update, steps wait up to 12 hours for the network, and nothing is sent twice.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            HorizontalDivider()
            Text("Automation log", fontWeight = FontWeight.SemiBold)
            val tail = Hub.logLines.takeLast(12)
            if (tail.isEmpty()) Text("Nothing yet.", style = MaterialTheme.typography.bodySmall)
            tail.forEach { Text(it, style = MaterialTheme.typography.labelSmall, fontFamily = androidx.compose.ui.text.font.FontFamily.Monospace) }
            if (tail.isNotEmpty()) TextButton({ clip.setText(androidx.compose.ui.text.AnnotatedString(Hub.logLines.joinToString("\n"))) }) { Text("Copy log") }
        }
    }
}

/** Usage estimate for accounts where Claude reports no figures (free plans): counts your messages per window. */
@Composable
private fun MeterPanel(id: String, now: Long, note: String, limited: Boolean, resetAt: Long) {
    val m = Hub.meter[id] ?: Meter()
    val active = m.start > 0 && now <= m.start + m.windowMs
    val count = if (active || limited) m.count else 0
    val cap = Hub.cap(m)
    val pct = if (limited) 100f else if (cap > 0) (count * 100f / cap).coerceIn(0f, 100f) else -1f
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Messages this window (estimate)", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = muted)
                Text(
                    when { limited -> "Limit reached"; cap > 0 -> "$count of ~$cap"; else -> "$count sent" },
                    style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold,
                    color = if (limited) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                )
            }
            if (pct >= 0f) UsageBar(pct, Modifier.fillMaxWidth().height(8.dp))
            Text(
                buildString {
                    if (limited) {
                        append(if (count > 0) "Reached after $count messages" else "Reached (messages before this were not counted)")
                        append(if (resetAt > now) ", resets at ${resetStamp(resetAt, now)} (in ${countdown(resetAt - now)})" else ", reset time not shown")
                    } else {
                        if (active) append("Started ${countdown(now - m.start)} ago, est. reset in ${countdown(m.start + m.windowMs - now)}")
                        else append("No messages counted in this window yet")
                        if (cap <= 0) append(". The limit is learned the next time you hit it, or set it in the card menu.")
                        else if (m.manualCap == 0) append(". Limit learned from your past limit hits.")
                    }
                },
                style = MaterialTheme.typography.labelSmall, color = muted
            )
            if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.labelSmall, color = muted)
        }
    }
}
