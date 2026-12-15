package com.anasrizwan.claudex

data class Account(val id: String, val name: String, val autoContinue: Boolean = false)

enum class State { UNKNOWN, WORKING, READY, LIMIT, SIGN_IN }

data class Live(
    val state: State = State.UNKNOWN,
    val title: String = "",
    val resetAt: Long = 0L,
    val limitText: String = "",
)
