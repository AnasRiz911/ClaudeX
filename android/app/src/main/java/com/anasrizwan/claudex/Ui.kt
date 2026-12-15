package com.anasrizwan.claudex

import android.os.Build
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
import kotlin.math.cos
import kotlin.math.sin
import android.view.ViewGroup
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
    State.UNKNOWN -> "Loading"
}

private fun countdown(ms: Long): String {
    val s = (ms / 1000).coerceAtLeast(0)
    val h = s / 3600; val m = (s % 3600) / 60; val sec = s % 60
    return if (h > 0) "${h}h ${m}m" else "${m}m ${sec}s"
}

@Composable
fun App() {
    var tab by remember { mutableIntStateOf(0) }
    var showAdd by remember { mutableStateOf(false) }
    var showCompose by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { Hub.update = Updater.check() }

    val imeOpen = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    Box(Modifier.fillMaxSize().imePadding()) {
        Column(Modifier.fillMaxSize().statusBarsPadding()) {
            if (tab != 2) Switcher(onPick = { Hub.select(it); tab = 1 })
            AnimatedContent(
                targetState = tab,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                transitionSpec = {
                    val d = if (targetState > initialState) 1 else -1
                    (slideInHorizontally(spring<IntOffset>(0.62f, Spring.StiffnessMediumLow)) { it * d / 4 } +
                        fadeIn(tween(160)) + scaleIn(spring<Float>(0.7f, Spring.StiffnessMedium), 0.94f)) togetherWith
                        (slideOutHorizontally(spring<IntOffset>(0.8f, Spring.StiffnessMedium)) { -it * d / 4 } +
                            fadeOut(tween(110)) + scaleOut(spring<Float>(stiffness = Spring.StiffnessMedium), 0.96f))
                },
                label = "tab"
            ) { t ->
                when (t) {
                    0 -> Dashboard(onOpen = { Hub.select(it); tab = 1 })
                    1 -> Box(
                        Modifier.fillMaxSize()
                            .then(if (imeOpen) Modifier else Modifier.padding(bottom = 88.dp).navigationBarsPadding())
                    ) { Browser(onBack = { tab = 0 }) }
                    else -> SettingsScreen()
                }
            }
        }

        val fabVisible = !imeOpen && (tab == 0 || (tab == 1 && Hub.activeId != null))
        Box(Modifier.align(Alignment.BottomEnd).navigationBarsPadding().padding(end = 16.dp, bottom = 92.dp)) {
            AnimatedVisibility(
                visible = fabVisible,
                enter = scaleIn(spring<Float>(0.4f, Spring.StiffnessMedium)) + fadeIn(),
                exit = scaleOut() + fadeOut()
            ) {
                ExtendedFloatingActionButton(
                    onClick = { if (tab == 0) showAdd = true else showCompose = true },
                    icon = { Icon(if (tab == 0) Icons.Default.Add else Icons.Default.Edit, null) },
                    text = { Text(if (tab == 0) "Add account" else "Compose") },
                    shape = RoundedCornerShape(24.dp)
                )
            }
        }

        AnimatedVisibility(
            visible = !imeOpen,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(spring<IntOffset>(0.55f, Spring.StiffnessMediumLow)) { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) { Dock(tab) { tab = it } }
    }

    if (showAdd) NameDialog("Add account", "", "Add", { showAdd = false }) { Hub.add(it); showAdd = false; tab = 1 }
    if (showCompose) ComposeDialog({ showCompose = false }) { text ->
        Hub.activeId?.let { Hub.insertText(it, text) }; showCompose = false
    }
    Hub.update?.let { u ->
        val ctx = LocalContext.current
        AlertDialog(
            onDismissRequest = { Hub.update = null },
            title = { Text("Update ${u.version} available") },
            text = { Text(u.notes.ifBlank { "A new version of ClaudeX is ready to install." }.take(600)) },
            confirmButton = { Button({ Updater.download(ctx, u); Hub.update = null }) { Text("Download and install") } },
            dismissButton = { TextButton({ Hub.update = null }) { Text("Later") } }
        )
    }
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
            Row(
                Modifier.clip(RoundedCornerShape(24.dp))
                    .scale(animateFloatAsState(if (active) 1.06f else 1f, spring(0.38f, Spring.StiffnessMedium), label = "chip").value)
                    .background(animateColorAsState(if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh, spring(stiffness = Spring.StiffnessMedium), label = "chipc").value)
                    .clickable { onPick(a.id) }
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(stateColor(st)))
                Spacer(Modifier.width(8.dp))
                Text(a.name, fontWeight = if (active) FontWeight.Bold else FontWeight.Medium, maxLines = 1)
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

    if (Hub.accounts.isEmpty()) {
        Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
            Text("No accounts yet", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
            Spacer(Modifier.height(8.dp))
            Text("Add your first Claude account, then sign in to it once. Add as many as you like.")
        }
        return
    }
    LazyColumn(
        contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 170.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Text("Dashboard", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
        }
        items(Hub.accounts, key = { it.id }) { a ->
            val l = Hub.live[a.id] ?: Live()
            Card(
                modifier = Modifier.animateItem(placementSpec = spring<IntOffset>(0.6f, Spring.StiffnessMediumLow))
                    .animateContentSize(spring<IntSize>(0.6f, Spring.StiffnessMediumLow)),
                shape = RoundedCornerShape(28.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
            ) {
                Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                        Surface(shape = RoundedCornerShape(50), color = stateColor(l.state).copy(alpha = 0.18f)) {
                            Text(stateLabel(l.state), Modifier.padding(12.dp, 6.dp), color = stateColor(l.state), fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (l.title.isNotBlank() && l.state != State.SIGN_IN)
                        Text(l.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    } else if (l.sessionResetAt > now) {
                        ClockBlock(
                            "Session resets in", clock(l.sessionResetAt - now),
                            "at ${DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(l.sessionResetAt))}" +
                                if (l.usedPct >= 0) "  ·  ${l.usedPct}% used" else "",
                            ((l.sessionResetAt - now) / 18_000_000f).coerceIn(0f, 1f), l.sessionResetAt
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Auto-continue", Modifier.weight(1f))
                        Switch(a.autoContinue, { Hub.setAuto(a.id, it) })
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalButton({ onOpen(a.id) }, shape = RoundedCornerShape(20.dp)) { Text("Switch") }
                        TextButton({ config = a }) { Text("Automation") }
                        Spacer(Modifier.weight(1f))
                        IconButton({ rename = a }) { Icon(Icons.Default.Edit, "Rename") }
                        IconButton({ delete = a }) { Icon(Icons.Default.Delete, "Remove") }
                    }
                }
            }
        }
    }
    config?.let { a -> ConfigDialog(a.id) { config = null } }
    rename?.let { a -> NameDialog("Rename account", a.name, "Save", { rename = null }) { Hub.rename(a.id, it); rename = null } }
    delete?.let { a ->
        AlertDialog(
            onDismissRequest = { delete = null },
            title = { Text("Remove ${a.name}?") },
            text = { Text("This signs it out of ClaudeX and deletes its saved session on this phone. Your Claude account itself is not affected.") },
            confirmButton = { Button({ Hub.remove(a.id); delete = null }) { Text("Remove") } },
            dismissButton = { TextButton({ delete = null }) { Text("Cancel") } }
        )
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
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("About", fontWeight = FontWeight.Bold)
                Text("Created by Anas Rizwan")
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
    var picked by remember { mutableStateOf<android.net.Uri?>(null) }
    var err by remember { mutableStateOf("") }
    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) picked = uri }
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

            SectionCard("Prompts after reset") {
                Text("Saved on this phone until sent. When the session resets the first prompt is entered, then the rest follow one after another.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Press Send automatically", fontWeight = FontWeight.SemiBold)
                        Text("Off: only the first prompt is typed in and you press Send.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(a.resetSend, { Hub.edit(id) { a2 -> a2.copy(resetSend = it) } })
                }
                HorizontalDivider()
                if (a.prompts.isEmpty()) Text("No prompts yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                a.prompts.forEachIndexed { i, p ->
                    Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
                        Row(Modifier.padding(start = 16.dp, top = 6.dp, bottom = 6.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("${i + 1}. ${p.text.ifBlank { "(file only)" }}", maxLines = 3, overflow = TextOverflow.Ellipsis)
                                if (p.fileName.isNotBlank()) Text("Attached: ${p.fileName}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            IconButton({ Hub.removePrompt(id, p.id) }) { Icon(Icons.Default.Delete, "Delete") }
                        }
                    }
                }
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("New prompt (e.g. continue)") }, minLines = 2, shape = RoundedCornerShape(20.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton({ pick.launch(arrayOf("*/*")) }, Modifier.weight(1f)) {
                        Text(picked?.lastPathSegment?.substringAfterLast('/') ?: "Attach file", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    Button({
                        err = if (Hub.addPrompt(id, text, picked)) "" else "Could not use that file (max 3 MB)."
                        if (err.isEmpty()) { text = ""; picked = null }
                    }, Modifier.weight(1f), enabled = text.isNotBlank() || picked != null) { Text("Add to list") }
                }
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
    Surface(shape = RoundedCornerShape(28.dp), color = MaterialTheme.colorScheme.surfaceContainerHighest) {
        Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            ClockFace(fraction, handsAt, 104.dp)
            Spacer(Modifier.width(16.dp))
            Column {
                Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(digits, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** Analog clock face: ring shows the time left, hands show the time of day it ends. */
@Composable
private fun ClockFace(fraction: Float, handsAt: Long, size: Dp) {
    val ring = MaterialTheme.colorScheme.primary
    val track = MaterialTheme.colorScheme.outlineVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val accent = MaterialTheme.colorScheme.tertiary
    val sweep by animateFloatAsState(fraction, spring(0.6f, Spring.StiffnessLow), label = "sweep")
    Canvas(Modifier.size(size)) {
        val w = 7.dp.toPx()
        val arc = Size(this.size.width - w, this.size.height - w)
        val tl = Offset(w / 2, w / 2)
        drawArc(track, -90f, 360f, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
        drawArc(ring, -90f, 360f * sweep, false, tl, arc, style = Stroke(w, cap = StrokeCap.Round))
        val c = center
        val r = this.size.minDimension / 2 - w - 5.dp.toPx()
        for (i in 0 until 12) {
            val ang = Math.toRadians(i * 30.0 - 90)
            val len = if (i % 3 == 0) 8.dp.toPx() else 4.dp.toPx()
            drawLine(
                track, Offset(c.x + (r * cos(ang)).toFloat(), c.y + (r * sin(ang)).toFloat()),
                Offset(c.x + ((r - len) * cos(ang)).toFloat(), c.y + ((r - len) * sin(ang)).toFloat()),
                strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round
            )
        }
        val cal = Calendar.getInstance().apply { timeInMillis = handsAt }
        val min = cal.get(Calendar.MINUTE) + cal.get(Calendar.SECOND) / 60.0
        val hr = (cal.get(Calendar.HOUR) % 12) + min / 60.0
        fun hand(deg: Double, len: Float, col: Color, sw: Float) {
            val ang = Math.toRadians(deg - 90)
            drawLine(col, c, Offset(c.x + (len * cos(ang)).toFloat(), c.y + (len * sin(ang)).toFloat()), strokeWidth = sw, cap = StrokeCap.Round)
        }
        hand(hr * 30, r * 0.5f, ink, 4.dp.toPx())
        hand(min * 6, r * 0.78f, accent, 3.dp.toPx())
        drawCircle(ink, 3.dp.toPx(), c)
    }
}

@Composable
private fun Dock(tab: Int, onTab: (Int) -> Unit) {
    val items = listOf(
        Triple(Icons.Default.Home, "Dashboard", 0),
        Triple(Icons.Default.AccountCircle, "Claude", 1),
        Triple(Icons.Default.Settings, "Settings", 2)
    )
    Surface(
        modifier = Modifier.navigationBarsPadding().padding(bottom = 12.dp),
        shape = RoundedCornerShape(36.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp, shadowElevation = 14.dp
    ) {
        Row(
            Modifier.padding(8.dp).animateContentSize(spring(0.55f, Spring.StiffnessMediumLow)),
            horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically
        ) {
            items.forEach { (icon, label, i) ->
                val sel = tab == i
                val scale by animateFloatAsState(if (sel) 1.08f else 1f, spring(0.32f, Spring.StiffnessMedium), label = "dockScale")
                val bg by animateColorAsState(
                    if (sel) MaterialTheme.colorScheme.primaryContainer else Color.Transparent,
                    spring(stiffness = Spring.StiffnessMedium), label = "dockBg"
                )
                Row(
                    Modifier.scale(scale).clip(RoundedCornerShape(28.dp)).background(bg)
                        .clickable { onTab(i) }
                        .padding(horizontal = 18.dp, vertical = 14.dp)
                        .animateContentSize(spring(0.5f, Spring.StiffnessMedium)),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(icon, label, tint = if (sel) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant)
                    AnimatedVisibility(
                        sel,
                        enter = expandHorizontally(spring<IntSize>(0.5f, Spring.StiffnessMedium)) + fadeIn(),
                        exit = shrinkHorizontally(spring<IntSize>(stiffness = Spring.StiffnessMedium)) + fadeOut()
                    ) {
                        Text(label, Modifier.padding(start = 8.dp), fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onPrimaryContainer, maxLines = 1)
                    }
                }
            }
        }
    }
}
