package com.mapassist.shared

enum class NavSessionState {
    NAV_ACTIVE,
    NAV_IDLE,
}

sealed interface NavMessage {
    data class InstructionMessage(val instruction: NavInstruction) : NavMessage

    data class SessionMessage(
        val state: NavSessionState,
        val timestampMs: Long = System.currentTimeMillis(),
    ) : NavMessage
}
