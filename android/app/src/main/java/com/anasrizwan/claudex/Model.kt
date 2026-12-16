package com.anasrizwan.claudex

enum class AlarmMode { OFF, ONCE, EVERY }

data class Account(
    val id: String,
    val name: String,
    val autoContinue: Boolean = false,
    val alarm: AlarmMode = AlarmMode.OFF,
    val resetSend: Boolean = false,  // press Send automatically and chain prompts one after another
    val prompts: List<Prompt> = emptyList(),  // saved on the device until sent
    val chainAlways: Boolean = false,  // send the next step whenever Claude finishes, no reset needed
)

/** One attached file, stored privately in the app until its prompt has been sent. */
data class PFile(val id: String, val name: String, val mime: String)

/** One workflow step: text plus any number of files. */
data class Prompt(val id: String, val text: String, val files: List<PFile> = emptyList())

enum class State { UNKNOWN, WORKING, READY, LIMIT, SIGN_IN }

data class Live(
    val state: State = State.UNKNOWN,
    val title: String = "",
    val resetAt: Long = 0L,
    val limitText: String = "",
    val sessionResetAt: Long = 0L,
    val usedPct: Int = -1,
    val limitSince: Long = 0L,
    val fivePct: Float = -1f,   // 5-hour session usage, percent (-1 = unknown)
    val fiveAt: Long = 0L,
    val weekPct: Float = -1f,   // 7-day usage, percent (-1 = unknown)
    val weekAt: Long = 0L,
    val usageAt: Long = 0L,     // when the usage numbers were last read from Claude
)
