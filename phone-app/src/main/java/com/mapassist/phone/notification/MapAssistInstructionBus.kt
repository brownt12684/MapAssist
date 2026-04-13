package com.mapassist.phone.notification

import com.mapassist.shared.NavInstruction
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

object MapAssistInstructionBus {
    private val _activeInstruction = MutableStateFlow<NavInstruction?>(null)
    val activeInstruction: StateFlow<NavInstruction?> = _activeInstruction.asStateFlow()
    private val _sdkInstruction = MutableStateFlow<NavInstruction?>(null)
    val sdkInstruction: StateFlow<NavInstruction?> = _sdkInstruction.asStateFlow()
    private val _notificationInstruction = MutableStateFlow<NavInstruction?>(null)
    val notificationInstruction: StateFlow<NavInstruction?> = _notificationInstruction.asStateFlow()
    private val _inspectionDump = MutableStateFlow("No Google Maps notification captured yet.")
    val inspectionDump: StateFlow<String> = _inspectionDump.asStateFlow()
    private val _navigationFeedDump = MutableStateFlow("No Navigation SDK update received yet.")
    val navigationFeedDump: StateFlow<String> = _navigationFeedDump.asStateFlow()
    private val _navigationStatus = MutableStateFlow("Navigation SDK not initialized.")
    val navigationStatus: StateFlow<String> = _navigationStatus.asStateFlow()
    private val _validationSummary = MutableStateFlow("No comparison yet.")
    val validationSummary: StateFlow<String> = _validationSummary.asStateFlow()

    fun publishSdkInstruction(instruction: NavInstruction) {
        _sdkInstruction.value = instruction
        if (_notificationInstruction.value == null) {
            _activeInstruction.value = instruction
        }
        recomputeValidation()
    }

    fun publishNotificationInstruction(instruction: NavInstruction) {
        _notificationInstruction.value = instruction
        _activeInstruction.value = instruction
        recomputeValidation()
    }

    fun publishInspectionDump(dump: String) {
        _inspectionDump.value = dump
    }

    fun publishNavigationFeedDump(dump: String) {
        _navigationFeedDump.value = dump
    }

    fun publishNavigationStatus(status: String) {
        _navigationStatus.value = status
    }

    private fun recomputeValidation() {
        val sdk = _sdkInstruction.value
        val notification = _notificationInstruction.value
        _validationSummary.value = when {
            sdk == null && notification == null -> "No comparison yet."
            sdk == null -> "Waiting for Navigation SDK feed. Notification parser only: ${notification?.summary().orEmpty()}"
            notification == null -> "Waiting for Google Maps notification update. SDK feed only: ${sdk.summary()}"
            else -> buildComparison(sdk, notification)
        }
    }

    private fun buildComparison(
        sdk: NavInstruction,
        notification: NavInstruction,
    ): String {
        val maneuverMatch = sdk.maneuver == notification.maneuver
        val primaryMatch = normalize(sdk.primaryText) == normalize(notification.primaryText)
        val distanceMatch = normalizeDistance(sdk.distanceText) == normalizeDistance(notification.distanceText)

        val verdict = when {
            maneuverMatch && primaryMatch && distanceMatch -> "MATCH"
            maneuverMatch && primaryMatch -> "CLOSE"
            else -> "DRIFT"
        }

        return buildString {
            appendLine("Validation: $verdict")
            appendLine("SDK: ${sdk.summary()}")
            appendLine("Notification: ${notification.summary()}")
            appendLine("maneuverMatch=$maneuverMatch primaryMatch=$primaryMatch distanceMatch=$distanceMatch")
        }.trim()
    }

    private fun NavInstruction.summary(): String {
        val distance = distanceText.ifBlank { "no distance" }
        return "${maneuver.name} | $distance | $primaryText"
    }

    private fun normalize(value: String): String {
        return value.trim().lowercase()
    }

    private fun normalizeDistance(value: String): String {
        return value.replace(" ", "").trim().lowercase()
    }
}
