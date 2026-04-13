package com.mapassist.shared

enum class Maneuver {
    STRAIGHT,
    SLIGHT_LEFT,
    KEEP_LEFT,
    LEFT,
    EXIT_LEFT,
    RAMP_LEFT,
    SHARP_LEFT,
    SLIGHT_RIGHT,
    KEEP_RIGHT,
    RIGHT,
    EXIT_RIGHT,
    RAMP_RIGHT,
    SHARP_RIGHT,
    UTURN_LEFT,
    UTURN_RIGHT,
    ROUNDABOUT,
    ARRIVE,
    UNKNOWN,
}

data class NavInstruction(
    val distanceText: String,
    val primaryText: String,
    val secondaryText: String? = null,
    val maneuver: Maneuver = Maneuver.UNKNOWN,
    val source: String = "unknown",
    val timestampMs: Long = System.currentTimeMillis(),
)
