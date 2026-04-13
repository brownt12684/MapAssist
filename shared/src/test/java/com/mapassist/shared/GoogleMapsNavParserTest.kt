package com.mapassist.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class GoogleMapsNavParserTest {

    private val parser = GoogleMapsNavParser()

    @Test
    fun parsesRightLaneExitAsRight() {
        val instruction = parser.parse(
            "0.8 mi Use the right lane to take exit 2B for I-580 W toward San Francisco",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.EXIT_RIGHT, instruction.maneuver)
        assertEquals("0.8 mi", instruction.distanceText)
        assertEquals("Use the right lane to take exit 2B for I-580 W toward San Francisco", instruction.primaryText)
    }

    @Test
    fun parsesLeftLaneExitAsLeft() {
        val instruction = parser.parse(
            "7.9 mi Use the left 3 lanes to take the I-680 N exit toward Sacramento/Concord",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.EXIT_LEFT, instruction.maneuver)
    }

    @Test
    fun parsesSlightRightRampAsRampRight() {
        val instruction = parser.parse(
            "450 ft Use the right 2 lanes to turn slightly right onto the I-580 W ramp to San Francisco",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.RAMP_RIGHT, instruction.maneuver)
    }

    @Test
    fun parsesKeepLeftAsKeepLeft() {
        val instruction = parser.parse(
            "Keep left to stay on I-80 E toward Sacramento",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.KEEP_LEFT, instruction.maneuver)
    }

    @Test
    fun parsesKeepRightAsKeepRight() {
        val instruction = parser.parse(
            "Keep right to continue on US-101 S",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.KEEP_RIGHT, instruction.maneuver)
    }

    @Test
    fun stripsNullSecondaryField() {
        val instruction = parser.parse(
            "73 mi Use the right 2 lanes to take the I-80 E exit toward Reno",
            "null",
        )

        requireNotNull(instruction)
        assertNull(instruction.secondaryText)
    }

    @Test
    fun parsesDistanceFromCriticalText() {
        val instruction = parser.parse(
            "Turn right onto Skyline Blvd",
            null,
            "250ft",
        )

        requireNotNull(instruction)
        assertEquals("250 ft", instruction.distanceText)
        assertEquals("Turn right onto Skyline Blvd", instruction.primaryText)
        assertEquals(Maneuver.RIGHT, instruction.maneuver)
    }

    @Test
    fun parsesDistanceFromBulletSeparatedTitle() {
        val instruction = parser.parse(
            "250 ft · Turn right onto Skyline Blvd",
            null,
        )

        requireNotNull(instruction)
        assertEquals("250 ft", instruction.distanceText)
        assertEquals("Turn right onto Skyline Blvd", instruction.primaryText)
        assertEquals(Maneuver.RIGHT, instruction.maneuver)
    }

    @Test
    fun parsesTurnLeftTowardAsLeft() {
        val instruction = parser.parse(
            "Turn left toward Redwood Rd",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.LEFT, instruction.maneuver)
    }

    @Test
    fun parsesParkingLotExitTowardAsStraight() {
        val instruction = parser.parse(
            "Exit the parking lot toward Redwood Rd",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.STRAIGHT, instruction.maneuver)
    }

    @Test
    fun parsesReroutingAsStraight() {
        val instruction = parser.parse(
            "Rerouting...",
            null,
        )

        requireNotNull(instruction)
        assertEquals(Maneuver.STRAIGHT, instruction.maneuver)
    }
}
