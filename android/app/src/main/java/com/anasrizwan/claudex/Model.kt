package com.anasrizwan.claudex

enum class AlarmMode { OFF, ONCE, EVERY }

data class Account(
    val id: String,
    val name: String,
    val autoContinue: Boolean = false,
    val alarm: AlarmMode = AlarmMode.OFF,
    val resetText: String = "",      // typed into the chat box when the limit resets (empty = nothing)
    val resetSend: Boolean = false,  // also press Send
    val fileName: String = "",       // file attached when the limit resets (stored privately in the app)
    val fileMime: String = "",
)

enum class State { UNKNOWN, WORKING, READY, LIMIT, SIGN_IN }

data class Live(
    val state: State = State.UNKNOWN,
    val title: String = "",
    val resetAt: Long = 0L,
    val limitText: String = "",
    val sessionResetAt: Long = 0L,
    val usedPct: Int = -1,
)
