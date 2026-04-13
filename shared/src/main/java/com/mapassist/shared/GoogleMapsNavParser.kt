package com.mapassist.shared

class GoogleMapsNavParser {

    fun parse(title: CharSequence?, text: CharSequence?): NavInstruction? {
        val cleanTitle = title?.toString()?.normalizeField()
        val cleanText = text?.toString()?.normalizeField()
        val combined = buildString {
            cleanTitle?.takeIf { it.isNotBlank() }?.let {
                append(it)
                append(' ')
            }
            cleanText?.takeIf { it.isNotBlank() }?.let {
                append(it)
            }
        }.trim()

        if (combined.isBlank()) {
            return null
        }

        val distance = DISTANCE_REGEX.find(combined)?.value ?: ""
        val maneuver = inferManeuver(combined)
        val primary = cleanTitle
            ?.removeDistancePrefix(distance)
            ?.takeIf { it.isNotBlank() }
            ?: summarize(combined)
        val secondary = cleanText?.takeIf { it.isNotBlank() && it != primary }

        return NavInstruction(
            distanceText = distance,
            primaryText = primary,
            secondaryText = secondary,
            maneuver = maneuver,
            source = "google_maps_notification",
        )
    }

    private fun summarize(input: String): String {
        val withoutDistance = input.removeDistancePrefix(DISTANCE_REGEX.find(input)?.value.orEmpty())
        return withoutDistance.split('.').firstOrNull()?.trim().orEmpty().ifBlank { "Continue" }
    }

    private fun inferManeuver(input: String): Maneuver {
        val normalized = input.lowercase()
        val hasLeft = "left" in normalized
        val hasRight = "right" in normalized
        val hasLane = "lane" in normalized || "lanes" in normalized
        val hasExit = "exit" in normalized
        val hasKeep = "keep" in normalized || "bear" in normalized
        val hasSlight = "slight" in normalized || "slightly" in normalized
        val hasRamp = " ramp" in normalized || " ramp " in normalized || normalized.endsWith(" ramp")
        val hasMerge = "merge" in normalized
        val hasFork = "fork" in normalized
        val hasTake = "take" in normalized
        return when {
            "arrive" in normalized || "destination" in normalized -> Maneuver.ARRIVE
            "u-turn right" in normalized -> Maneuver.UTURN_RIGHT
            "u-turn left" in normalized -> Maneuver.UTURN_LEFT
            "u-turn" in normalized -> Maneuver.UTURN_LEFT
            "sharp left" in normalized -> Maneuver.SHARP_LEFT
            "sharp right" in normalized -> Maneuver.SHARP_RIGHT
            hasExit && hasLeft -> Maneuver.EXIT_LEFT
            hasExit && hasRight -> Maneuver.EXIT_RIGHT
            hasRamp && hasLeft -> Maneuver.RAMP_LEFT
            hasRamp && hasRight -> Maneuver.RAMP_RIGHT
            hasKeep && hasLeft -> Maneuver.KEEP_LEFT
            hasKeep && hasRight -> Maneuver.KEEP_RIGHT
            hasFork && hasLeft -> Maneuver.KEEP_LEFT
            hasFork && hasRight -> Maneuver.KEEP_RIGHT
            hasMerge && hasLeft -> Maneuver.SLIGHT_LEFT
            hasMerge && hasRight -> Maneuver.SLIGHT_RIGHT
            hasLane && hasLeft && hasTake -> Maneuver.EXIT_LEFT
            hasLane && hasRight && hasTake -> Maneuver.EXIT_RIGHT
            hasSlight && hasLeft -> Maneuver.SLIGHT_LEFT
            hasSlight && hasRight -> Maneuver.SLIGHT_RIGHT
            hasLane && hasLeft -> Maneuver.LEFT
            hasLane && hasRight -> Maneuver.RIGHT
            "slight left" in normalized ||
                "bear left" in normalized ||
                "keep left" in normalized ||
                "left fork" in normalized -> Maneuver.KEEP_LEFT
            "slight right" in normalized ||
                "bear right" in normalized ||
                "keep right" in normalized ||
                "right fork" in normalized -> Maneuver.KEEP_RIGHT
            "turn left" in normalized ||
                "left onto" in normalized ||
                "take the left" in normalized ||
                "use the left" in normalized ||
                "left lane" in normalized ||
                "left lanes" in normalized ||
                "left exit" in normalized ||
                "exit left" in normalized -> Maneuver.LEFT
            "turn right" in normalized ||
                "right onto" in normalized ||
                "take the right" in normalized ||
                "use the right" in normalized ||
                "right lane" in normalized ||
                "right lanes" in normalized ||
                "right exit" in normalized ||
                "exit right" in normalized -> Maneuver.RIGHT
            "roundabout" in normalized || "traffic circle" in normalized -> Maneuver.ROUNDABOUT
            "continue" in normalized || "head" in normalized || "merge" in normalized -> Maneuver.STRAIGHT
            else -> Maneuver.UNKNOWN
        }
    }

    private fun String.normalizeField(): String? {
        val cleaned = replace('\u00a0', ' ').trim()
        return cleaned.takeUnless { it.isBlank() || it.equals("null", ignoreCase = true) }
    }

    private fun String.removeDistancePrefix(distance: String): String {
        val stripped = replaceFirst(DISTANCE_PREFIX_REGEX, "").trim()
        if (stripped != this.trim()) {
            return stripped
        }
        if (distance.isBlank()) {
            return stripped
        }
        return replaceFirst(
            Regex("^\\Q$distance\\E\\s*[·•:.-]?\\s*", RegexOption.IGNORE_CASE),
            "",
        ).trim()
    }

    companion object {
        private val DISTANCE_REGEX =
            Regex("""\b\d+(?:\.\d+)?\s?(?:mi|ft|m|km)\b""", RegexOption.IGNORE_CASE)
        private val DISTANCE_PREFIX_REGEX =
            Regex("""^\s*\d+(?:\.\d+)?\s?(?:mi|ft|m|km)\s*[·•:.-]?\s*""", RegexOption.IGNORE_CASE)
    }
}
