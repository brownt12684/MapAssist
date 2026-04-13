package com.mapassist.phone.navigation

import com.google.android.libraries.mapsplatform.turnbyturn.model.Maneuver
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavInfo
import com.google.android.libraries.mapsplatform.turnbyturn.model.NavState
import com.google.android.libraries.mapsplatform.turnbyturn.model.StepInfo
import com.mapassist.shared.NavInstruction
import java.util.Locale
import kotlin.math.roundToInt

object NavigationSdkInstructionMapper {

    fun toNavInstruction(navInfo: NavInfo): NavInstruction? {
        val step = navInfo.getCurrentStep() ?: navInfo.getRemainingSteps()?.firstOrNull() ?: return null
        val primary = step.getFullInstructionText().orEmpty().ifBlank {
            step.getFullRoadName().orEmpty().ifBlank { "Continue" }
        }
        val secondary = step.getFullRoadName().orEmpty().ifBlank { null }
        val distanceMeters = step.getDistanceFromPrevStepMeters()

        return NavInstruction(
            distanceText = formatDistance(distanceMeters),
            primaryText = primary,
            secondaryText = secondary,
            maneuver = mapManeuver(step.getManeuver(), primary),
            source = "google_navigation_sdk",
        )
    }

    fun summarize(navInfo: NavInfo): String {
        val step = navInfo.getCurrentStep() ?: navInfo.getRemainingSteps()?.firstOrNull()
        return buildString {
            appendLine("Navigation SDK update")
            appendLine("navState: ${describeNavState(navInfo.getNavState())}")
            appendLine("routeChanged: ${navInfo.getRouteChanged()}")
            appendLine("timeToCurrentStepSec: ${navInfo.getTimeToCurrentStepSeconds()}")
            appendLine("distanceToCurrentStepMeters: ${navInfo.getDistanceToCurrentStepMeters()}")
            appendLine("timeToDestinationSec: ${navInfo.getTimeToDestinationSeconds()}")
            appendLine("distanceToDestinationMeters: ${navInfo.getDistanceToDestinationMeters()}")
            appendLine("timeToFinalDestinationSec: ${navInfo.getTimeToFinalDestinationSeconds()}")
            appendLine("distanceToFinalDestinationMeters: ${navInfo.getDistanceToFinalDestinationMeters()}")
            appendLine("currentRoad: ${step?.getFullRoadName() ?: "none"}")
            appendLine("instruction: ${step?.getFullInstructionText() ?: "none"}")
            appendLine("distanceToStepMeters: ${step?.getDistanceFromPrevStepMeters() ?: "none"}")
            appendLine("maneuver: ${describeManeuver(step?.getManeuver())}")
            appendLine("exitNumber: ${step?.getExitNumber() ?: "none"}")
            appendLine("roundaboutTurnNumber: ${step?.getRoundaboutTurnNumber() ?: "none"}")
            appendLine("lanes: ${step?.getLanes()?.size ?: 0}")
        }.trim()
    }

    private fun mapManeuver(@Maneuver maneuver: Int, instructionText: String): com.mapassist.shared.Maneuver {
        return when (maneuver) {
            Maneuver.STRAIGHT,
            Maneuver.DEPART,
            Maneuver.NAME_CHANGE,
            Maneuver.ON_RAMP_UNSPECIFIED,
            Maneuver.OFF_RAMP_UNSPECIFIED -> com.mapassist.shared.Maneuver.STRAIGHT

            Maneuver.TURN_LEFT,
            Maneuver.MERGE_LEFT,
            Maneuver.FORK_LEFT -> com.mapassist.shared.Maneuver.LEFT

            Maneuver.TURN_KEEP_LEFT -> com.mapassist.shared.Maneuver.KEEP_LEFT
            Maneuver.ON_RAMP_LEFT,
            Maneuver.ON_RAMP_SLIGHT_LEFT,
            Maneuver.ON_RAMP_SHARP_LEFT -> com.mapassist.shared.Maneuver.RAMP_LEFT
            Maneuver.OFF_RAMP_LEFT,
            Maneuver.OFF_RAMP_SLIGHT_LEFT,
            Maneuver.OFF_RAMP_SHARP_LEFT -> com.mapassist.shared.Maneuver.EXIT_LEFT

            Maneuver.TURN_RIGHT,
            Maneuver.MERGE_RIGHT,
            Maneuver.FORK_RIGHT -> com.mapassist.shared.Maneuver.RIGHT

            Maneuver.TURN_KEEP_RIGHT -> com.mapassist.shared.Maneuver.KEEP_RIGHT
            Maneuver.ON_RAMP_RIGHT,
            Maneuver.ON_RAMP_SLIGHT_RIGHT,
            Maneuver.ON_RAMP_SHARP_RIGHT -> com.mapassist.shared.Maneuver.RAMP_RIGHT
            Maneuver.OFF_RAMP_RIGHT,
            Maneuver.OFF_RAMP_SLIGHT_RIGHT,
            Maneuver.OFF_RAMP_SHARP_RIGHT -> com.mapassist.shared.Maneuver.EXIT_RIGHT

            Maneuver.TURN_SLIGHT_LEFT -> com.mapassist.shared.Maneuver.SLIGHT_LEFT

            Maneuver.TURN_SLIGHT_RIGHT -> com.mapassist.shared.Maneuver.SLIGHT_RIGHT

            Maneuver.TURN_SHARP_LEFT -> com.mapassist.shared.Maneuver.SHARP_LEFT

            Maneuver.TURN_SHARP_RIGHT -> com.mapassist.shared.Maneuver.SHARP_RIGHT

            Maneuver.TURN_U_TURN_CLOCKWISE -> com.mapassist.shared.Maneuver.UTURN_RIGHT
            Maneuver.TURN_U_TURN_COUNTERCLOCKWISE -> com.mapassist.shared.Maneuver.UTURN_LEFT

            Maneuver.ROUNDABOUT_CLOCKWISE,
            Maneuver.ROUNDABOUT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_EXIT_CLOCKWISE,
            Maneuver.ROUNDABOUT_EXIT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_LEFT_CLOCKWISE,
            Maneuver.ROUNDABOUT_LEFT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_RIGHT_CLOCKWISE,
            Maneuver.ROUNDABOUT_RIGHT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_SHARP_LEFT_CLOCKWISE,
            Maneuver.ROUNDABOUT_SHARP_LEFT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_SHARP_RIGHT_CLOCKWISE,
            Maneuver.ROUNDABOUT_SHARP_RIGHT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_SLIGHT_LEFT_CLOCKWISE,
            Maneuver.ROUNDABOUT_SLIGHT_LEFT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_SLIGHT_RIGHT_CLOCKWISE,
            Maneuver.ROUNDABOUT_SLIGHT_RIGHT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_STRAIGHT_CLOCKWISE,
            Maneuver.ROUNDABOUT_STRAIGHT_COUNTERCLOCKWISE,
            Maneuver.ROUNDABOUT_U_TURN_CLOCKWISE,
            Maneuver.ROUNDABOUT_U_TURN_COUNTERCLOCKWISE -> com.mapassist.shared.Maneuver.ROUNDABOUT

            Maneuver.DESTINATION,
            Maneuver.DESTINATION_LEFT,
            Maneuver.DESTINATION_RIGHT -> com.mapassist.shared.Maneuver.ARRIVE

            else -> fallbackFromText(instructionText)
        }
    }

    private fun fallbackFromText(text: String): com.mapassist.shared.Maneuver {
        val normalized = text.lowercase(Locale.US)
        return when {
            "arrive" in normalized || "destination" in normalized -> com.mapassist.shared.Maneuver.ARRIVE
            "u-turn right" in normalized -> com.mapassist.shared.Maneuver.UTURN_RIGHT
            "u-turn" in normalized -> com.mapassist.shared.Maneuver.UTURN_LEFT
            "sharp left" in normalized -> com.mapassist.shared.Maneuver.SHARP_LEFT
            "sharp right" in normalized -> com.mapassist.shared.Maneuver.SHARP_RIGHT
            "keep left" in normalized || "bear left" in normalized -> com.mapassist.shared.Maneuver.KEEP_LEFT
            "keep right" in normalized || "bear right" in normalized -> com.mapassist.shared.Maneuver.KEEP_RIGHT
            "exit" in normalized && "left" in normalized -> com.mapassist.shared.Maneuver.EXIT_LEFT
            "exit" in normalized && "right" in normalized -> com.mapassist.shared.Maneuver.EXIT_RIGHT
            "ramp" in normalized && "left" in normalized -> com.mapassist.shared.Maneuver.RAMP_LEFT
            "ramp" in normalized && "right" in normalized -> com.mapassist.shared.Maneuver.RAMP_RIGHT
            "slight left" in normalized -> com.mapassist.shared.Maneuver.SLIGHT_LEFT
            "slight right" in normalized -> com.mapassist.shared.Maneuver.SLIGHT_RIGHT
            "left" in normalized -> com.mapassist.shared.Maneuver.LEFT
            "right" in normalized -> com.mapassist.shared.Maneuver.RIGHT
            "roundabout" in normalized -> com.mapassist.shared.Maneuver.ROUNDABOUT
            "continue" in normalized || "head" in normalized || "merge" in normalized -> com.mapassist.shared.Maneuver.STRAIGHT
            else -> com.mapassist.shared.Maneuver.UNKNOWN
        }
    }

    private fun describeNavState(@NavState navState: Int): String {
        return when (navState) {
            NavState.ENROUTE -> "ENROUTE"
            NavState.REROUTING -> "REROUTING"
            NavState.STOPPED -> "STOPPED"
            NavState.UNKNOWN -> "UNKNOWN"
            else -> "UNKNOWN($navState)"
        }
    }

    private fun describeManeuver(@Maneuver maneuver: Int?): String {
        if (maneuver == null) {
            return "none"
        }
        return when (maneuver) {
            Maneuver.DEPART -> "DEPART"
            Maneuver.STRAIGHT -> "STRAIGHT"
            Maneuver.TURN_LEFT -> "TURN_LEFT"
            Maneuver.TURN_RIGHT -> "TURN_RIGHT"
            Maneuver.TURN_SLIGHT_LEFT -> "TURN_SLIGHT_LEFT"
            Maneuver.TURN_SLIGHT_RIGHT -> "TURN_SLIGHT_RIGHT"
            Maneuver.TURN_SHARP_LEFT -> "TURN_SHARP_LEFT"
            Maneuver.TURN_SHARP_RIGHT -> "TURN_SHARP_RIGHT"
            Maneuver.TURN_U_TURN_COUNTERCLOCKWISE -> "TURN_U_TURN_COUNTERCLOCKWISE"
            Maneuver.TURN_U_TURN_CLOCKWISE -> "TURN_U_TURN_CLOCKWISE"
            Maneuver.ROUNDABOUT_CLOCKWISE -> "ROUNDABOUT_CLOCKWISE"
            Maneuver.ROUNDABOUT_COUNTERCLOCKWISE -> "ROUNDABOUT_COUNTERCLOCKWISE"
            Maneuver.DESTINATION -> "DESTINATION"
            Maneuver.DESTINATION_LEFT -> "DESTINATION_LEFT"
            Maneuver.DESTINATION_RIGHT -> "DESTINATION_RIGHT"
            else -> "MANEUVER_$maneuver"
        }
    }

    private fun formatDistance(distanceMeters: Int?): String {
        if (distanceMeters == null || distanceMeters <= 0) {
            return ""
        }

        val feet = distanceMeters * 3.28084
        if (feet < 1000) {
            val roundedFeet = (feet / 10.0).roundToInt() * 10
            return "$roundedFeet ft"
        }

        val miles = distanceMeters / 1609.344
        return if (miles >= 10) {
            "${miles.roundToInt()} mi"
        } else {
            String.format(Locale.US, "%.1f mi", miles)
        }
    }
}
