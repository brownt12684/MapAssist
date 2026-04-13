package com.mapassist.shared

import org.json.JSONObject

object NavSocketProtocol {

    fun encode(instruction: NavInstruction): String {
        return JSONObject()
            .put("distanceText", instruction.distanceText)
            .put("primaryText", instruction.primaryText)
            .put("secondaryText", instruction.secondaryText ?: JSONObject.NULL)
            .put("maneuver", instruction.maneuver.name)
            .put("source", instruction.source)
            .put("timestampMs", instruction.timestampMs)
            .toString()
    }

    fun decode(json: String): NavInstruction? {
        return runCatching {
            val obj = JSONObject(json)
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
