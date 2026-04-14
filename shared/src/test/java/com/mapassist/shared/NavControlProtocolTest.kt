package com.mapassist.shared

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NavControlProtocolTest {

    @Test
    fun `encodes and decodes instruction messages`() {
        val instruction = NavInstruction(
            distanceText = "250 ft",
            primaryText = "Turn right onto Skyline Blvd",
            secondaryText = "Arrive 10:12 AM",
            maneuver = Maneuver.RIGHT,
            source = "google_maps_notification",
            timestampMs = 1234L,
        )

        val decoded = NavControlProtocol.decodeMessage(NavControlProtocol.encodeInstruction(instruction))

        assertTrue(decoded is NavMessage.InstructionMessage)
        assertEquals(instruction, (decoded as NavMessage.InstructionMessage).instruction)
    }

    @Test
    fun `encodes and decodes session messages`() {
        val decoded = NavControlProtocol.decodeMessage(
            NavControlProtocol.encodeSessionState(NavSessionState.NAV_ACTIVE),
        )

        assertTrue(decoded is NavMessage.SessionMessage)
        assertEquals(NavSessionState.NAV_ACTIVE, (decoded as NavMessage.SessionMessage).state)
    }

    @Test
    fun `legacy instruction payloads still decode`() {
        val legacyPayload = """
            {
              "distanceText": "450 ft",
              "primaryText": "Turn left onto Market St",
              "secondaryText": null,
              "maneuver": "LEFT",
              "source": "legacy",
              "timestampMs": 99
            }
        """.trimIndent()

        val decoded = NavControlProtocol.decodeInstruction(legacyPayload)

        assertNotNull(decoded)
        assertEquals("450 ft", decoded?.distanceText)
        assertEquals("Turn left onto Market St", decoded?.primaryText)
        assertEquals(Maneuver.LEFT, decoded?.maneuver)
    }
}
