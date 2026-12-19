package com.anasrizwan.claudex

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Full-screen lock shown instead of the whole app while it is locked. */
@Composable
fun LockScreen() {
    val ctx = LocalContext.current
    val act = ctx.findFragmentActivity()
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    var entered by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var layout by remember { mutableStateOf(Lock.layout()) }
    var shakes by remember { mutableIntStateOf(0) }
    var busy by remember { mutableStateOf(false) }
    val now by produceState(System.currentTimeMillis()) { while (true) { value = System.currentTimeMillis(); delay(500) } }
    val waitSec = Lock.waitSeconds(now)
    val bioReady = Lock.bio && Lock.bioAvailable(ctx)

    fun tryBio() {
        if (act != null && bioReady) Lock.promptBio(act, { Lock.unlock() }, { m -> if (m.isNotBlank()) message = m })
    }
    LaunchedEffect(Unit) { tryBio() }

    fun submit(pin: String) {
        busy = true
        scope.launch {
            val r = withContext(Dispatchers.Default) { Lock.verify(pin) }
            busy = false
            when (r) {
                Lock.Result.Ok -> Lock.unlock()
                is Lock.Result.Wrong -> { message = "Wrong PIN. ${r.left} tries left before a waiting time."; shakes++; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                is Lock.Result.Locked -> { message = ""; shakes++; haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
            }
            entered = ""
            if (Lock.scramble) layout = Lock.layout()
        }
    }

    PinScreen(
        title = "ClaudeX is locked",
        subtitle = if (waitSec > 0) "Too many tries. Try again in ${waitSec}s" else message.ifBlank { "Enter your 6-digit PIN" },
        filled = entered.length, shakeKey = shakes, layout = layout, enabled = !busy && waitSec == 0L,
        onDigit = { c -> if (entered.length < 6) { entered += c; if (entered.length == 6) submit(entered) } },
        onBackspace = { entered = entered.dropLast(1) },
        onBio = if (bioReady) ({ tryBio() }) else null
    )
}

@Composable
private fun PinScreen(
    title: String, subtitle: String, filled: Int, shakeKey: Int, layout: List<Char>, enabled: Boolean,
    onDigit: (Char) -> Unit, onBackspace: () -> Unit, onBio: (() -> Unit)?, onCancel: (() -> Unit)? = null
) {
    val shake = remember { Animatable(0f) }
    LaunchedEffect(shakeKey) {
        if (shakeKey > 0) for (x in listOf(24f, -24f, 16f, -16f, 8f, 0f)) shake.animateTo(x, tween(55))
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxSize().systemBarsPadding().padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.SpaceBetween
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Spacer(Modifier.height(16.dp))
                Surface(shape = CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(72.dp)) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Lock, null, tint = MaterialTheme.colorScheme.onPrimaryContainer, modifier = Modifier.size(34.dp))
                    }
                }
                Text(title, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
                Row(Modifier.graphicsLayer { translationX = shake.value }.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                    repeat(6) { i -> PinDot(i < filled) }
                }
            }
            Pad(layout, enabled, onDigit, onBackspace, onBio)
            if (onCancel != null) TextButton(onCancel) { Text("Cancel") } else Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun PinDot(on: Boolean) {
    val s by animateFloatAsState(if (on) 1.15f else 0.75f, spring(0.35f, Spring.StiffnessMedium), label = "dot")
    val c by animateColorAsState(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant, label = "dotColor")
    Box(Modifier.size(18.dp).scale(s).clip(CircleShape).background(c))
}

@Composable
private fun Pad(layout: List<Char>, enabled: Boolean, onDigit: (Char) -> Unit, onBackspace: () -> Unit, onBio: (() -> Unit)?) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        for (r in 0 until 3) {
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                for (c in 0 until 3) {
                    val ch = layout[r * 3 + c]
                    PinKey(enabled, { onDigit(ch) }) { Text(ch.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            if (onBio != null) PinKey(enabled, onBio, soft = true) { FingerprintGlyph() } else Spacer(Modifier.size(80.dp))
            PinKey(enabled, { onDigit(layout[9]) }) { Text(layout[9].toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold) }
            PinKey(enabled, onBackspace, soft = true) { Text("\u232B", style = MaterialTheme.typography.headlineSmall) }
        }
    }
}

/** A round key that squishes into a rounded square and bounces when pressed. */
@Composable
private fun PinKey(enabled: Boolean, onClick: () -> Unit, soft: Boolean = false, content: @Composable () -> Unit) {
    val src = remember { MutableInteractionSource() }
    val pressed by src.collectIsPressedAsState()
    val corner by animateIntAsState(if (pressed) 28 else 50, spring(0.45f, Spring.StiffnessMedium), label = "keyCorner")
    val scale by animateFloatAsState(if (pressed) 0.9f else 1f, spring(0.35f, Spring.StiffnessMedium), label = "keyScale")
    Surface(
        onClick = onClick, enabled = enabled, interactionSource = src,
        shape = RoundedCornerShape(corner),
        color = if (pressed) MaterialTheme.colorScheme.primaryContainer else if (soft) Color.Transparent else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(80.dp).scale(scale)
    ) { Box(contentAlignment = Alignment.Center) { content() } }
}

@Composable
private fun FingerprintGlyph() {
    val c = MaterialTheme.colorScheme.primary
    Canvas(Modifier.size(34.dp)) {
        val w = 2.4.dp.toPx()
        val cx = size.width / 2
        val cy = size.height / 2
        for ((i, r) in listOf(0.14f, 0.26f, 0.38f, 0.5f).withIndex()) {
            val rad = size.minDimension * r
            drawArc(
                c, startAngle = 200f + i * 12f, sweepAngle = 250f - i * 10f, useCenter = false,
                topLeft = Offset(cx - rad, cy - rad), size = Size(rad * 2, rad * 2), style = Stroke(w, cap = StrokeCap.Round)
            )
        }
    }
}

private enum class LockFlow { NONE, SETUP, CHANGE, OFF }

@Composable
private fun ToggleRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.SemiBold)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked, onChange)
    }
}

/** Settings card for the app lock. */
@Composable
fun LockSettingsCard() {
    val ctx = LocalContext.current
    val act = ctx.findFragmentActivity()
    var flow by remember { mutableStateOf(LockFlow.NONE) }
    var note by remember { mutableStateOf("") }
    val bioOk = remember { Lock.bioAvailable(ctx) }
    Card(shape = RoundedCornerShape(28.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            ToggleRow(
                "App lock",
                "Protects ClaudeX with a 6-digit PIN and optional fingerprint. Accounts keep running in the background while it is locked.",
                Lock.enabled
            ) { on -> flow = if (on) LockFlow.SETUP else LockFlow.OFF }
            if (Lock.enabled) {
                HorizontalDivider()
                if (bioOk) ToggleRow("Unlock with fingerprint", "Your PIN always works as the backup.", Lock.bio) { on ->
                    if (on && act != null) Lock.promptBio(act, { Lock.changeBio(true); note = "" }, { m -> if (m.isNotBlank()) note = m })
                    else Lock.changeBio(false)
                } else Text("No fingerprint is set up on this phone, so unlocking uses the PIN.", style = MaterialTheme.typography.bodySmall)
                Text("Lock after leaving the app", fontWeight = FontWeight.SemiBold)
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0 to "Immediately", 30 to "30 s", 60 to "1 min", 300 to "5 min", 900 to "15 min").forEach { (s, l) ->
                        FilterChip(Lock.timeout == s, { Lock.changeTimeout(s) }, { Text(l) })
                    }
                }
                ToggleRow("Scramble keypad", "The digits change places every time, so smudges and watching fingers reveal nothing.", Lock.scramble) { Lock.changeScramble(it) }
                ToggleRow("Hide in recent apps and block screenshots", "The screen is blanked in the app switcher and cannot be captured.", Lock.secure) { Lock.changeSecure(it) }
                OutlinedButton({ flow = LockFlow.CHANGE }) { Text("Change PIN") }
                if (note.isNotBlank()) Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (flow != LockFlow.NONE) PinFlowDialog(flow) { flow = LockFlow.NONE }
}

private fun obvious(pin: String): Boolean =
    pin.all { it == pin[0] } || "0123456789".contains(pin) || "9876543210".contains(pin)

@Composable
private fun PinFlowDialog(flow: LockFlow, onClose: () -> Unit) {
    var step by remember { mutableIntStateOf(if (flow == LockFlow.SETUP) 1 else 0) }  // 0 current PIN, 1 new PIN, 2 repeat it
    var first by remember { mutableStateOf("") }
    var entered by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }
    var shakes by remember { mutableIntStateOf(0) }
    var layout by remember { mutableStateOf(Lock.layout()) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    fun wrong(m: String) { message = m; shakes++ }

    fun advance(pin: String) {
        when (step) {
            0 -> {
                busy = true
                scope.launch {
                    val r = withContext(Dispatchers.Default) { Lock.verify(pin) }
                    busy = false
                    if (r === Lock.Result.Ok) {
                        if (flow == LockFlow.OFF) { Lock.turnOff(); onClose() } else { step = 1; message = "" }
                    } else if (r is Lock.Result.Locked) wrong("Too many tries. Wait ${r.seconds}s.")
                    else wrong("Wrong PIN")
                }
            }
            1 -> if (obvious(pin)) wrong("Choose a less obvious PIN") else { first = pin; step = 2; message = "" }
            else -> if (pin == first) {
                busy = true
                scope.launch {
                    withContext(Dispatchers.Default) { Lock.setPin(first) }
                    busy = false
                    onClose()
                }
            } else { first = ""; step = 1; wrong("The PINs did not match. Start again.") }
        }
    }

    Dialog(onDismissRequest = onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        PinScreen(
            title = when (step) { 0 -> if (flow == LockFlow.OFF) "Turn off app lock" else "Enter current PIN"; 1 -> if (flow == LockFlow.SETUP) "Create a PIN" else "New PIN"; else -> "Repeat the PIN" },
            subtitle = message.ifBlank { when (step) { 0 -> "Confirm it is you"; 1 -> "Choose 6 digits you will remember"; else -> "Enter the same 6 digits again" } },
            filled = entered.length, shakeKey = shakes, layout = layout, enabled = !busy,
            onDigit = { c ->
                if (entered.length < 6) {
                    entered += c
                    if (entered.length == 6) { val pin = entered; entered = ""; layout = Lock.layout(); advance(pin) }
                }
            },
            onBackspace = { entered = entered.dropLast(1) }, onBio = null, onCancel = onClose
        )
    }
}
