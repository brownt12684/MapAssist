package com.mapassist.shared

import org.json.JSONObject

object NavControlProtocol {
    private const val TYPE = "type"
    private const val TYPE_INSTRUCTION = "instruction"
    private const val TYPE_SESSION = "session"

    fun encodeInstruction(instruction: NavInstruction): String =
        encodeMessage(NavMessage.InstructionMessage(instruction))

    fun encodeSessionState(state: NavSessionState): String =
        encodeMessage(NavMessage.SessionMessage(state))

    fun encodeMessage(message: NavMessage): String {
        return when (message) {
            is NavMessage.InstructionMessage -> encodeInstructionObject(message.instruction)
            is NavMessage.SessionMessage -> JSONObject()
                .put(TYPE, TYPE_SESSION)
                .put("state", message.state.name)
                .put("timestampMs", message.timestampMs)
                .toString()
        }
    }

    fun decodeMessage(json: String): NavMessage? {
        return runCatching {
            val obj = JSONObject(json)
            when (obj.optString(TYPE)) {
                TYPE_SESSION -> NavMessage.SessionMessage(
                    state = obj.optString("state")
                        .takeIf { it.isNotBlank() }
                        ?.let { NavSessionState.valueOf(it) }
                        ?: NavSessionState.NAV_IDLE,
                    timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
                )
                TYPE_INSTRUCTION,
                "" -> decodeInstructionObject(obj)?.let { NavMessage.InstructionMessage(it) }
                else -> null
            }
        }.getOrNull()
    }

    fun decodeInstruction(json: String): NavInstruction? =
        when (val message = decodeMessage(json)) {
            is NavMessage.InstructionMessage -> message.instruction
            else -> null
        }

    private fun encodeInstructionObject(instruction: NavInstruction): String {
        return JSONObject()
            .put(TYPE, TYPE_INSTRUCTION)
            .put("distanceText", instruction.distanceText)
            .put("primaryText", instruction.primaryText)
            .put("secondaryText", instruction.secondaryText ?: JSONObject.NULL)
            .put("maneuver", instruction.maneuver.name)
            .put("source", instruction.source)
            .put("timestampMs", instruction.timestampMs)
            .toString()
    }

    private fun decodeInstructionObject(obj: JSONObject): NavInstruction? {
        return runCatching {
            NavInstruction(
                distanceText = obj.optString("distanceText"),
                primaryText = obj.optString("primaryText"),
                secondaryText = obj.optString("secondaryText")
                    .takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) },
                maneuver = obj.optString("maneuver")
                    .takeIf { it.isNotBlank() }
                    ?.let { Maneuver.valueOf(it) }
                    ?: Maneuver.UNKNOWN,
                source = obj.optString("source", "socket"),
                timestampMs = obj.optLong("timestampMs", System.currentTimeMillis()),
            )
        }.getOrNull()
    }
}
