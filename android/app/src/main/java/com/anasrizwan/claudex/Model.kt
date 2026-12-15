package com.anasrizwan.claudex

enum class AlarmMode { OFF, ONCE, EVERY }

data class Account(
    val id: String,
    val name: String,
    val autoContinue: Boolean = false,
    val alarm: AlarmMode = AlarmMode.OFF,
    val resetSend: Boolean = false,  // press Send automatically and chain prompts one after another
    val prompts: List<Prompt> = emptyList(),  // saved on the device until sent
)

/** A saved prompt, optionally with one file (stored privately in the app until the prompt is sent). */
data class Prompt(val id: String, val text: String, val fileName: String = "", val fileMime: String = "")

enum class State { UNKNOWN, WORKING, READY, LIMIT, SIGN_IN }

data class Live(
    val state: State = State.UNKNOWN,
    val title: String = "",
    val resetAt: Long = 0L,
    val limitText: String = "",
    val sessionResetAt: Long = 0L,
    val usedPct: Int = -1,
    val limitSince: Long = 0L,
)
