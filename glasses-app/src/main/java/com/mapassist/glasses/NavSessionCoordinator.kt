package com.mapassist.glasses

import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSessionState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

object NavSessionCoordinator {
    private val _sessionState = MutableStateFlow(NavSessionState.NAV_IDLE)
    private val _latestInstruction = MutableStateFlow<NavInstruction?>(null)
    private val _activityVisible = MutableStateFlow(false)

    val sessionState = _sessionState.asStateFlow()
    val latestInstruction = _latestInstruction.asStateFlow()
    val activityVisible = _activityVisible.asStateFlow()

    fun updateSessionState(state: NavSessionState) {
        _sessionState.value = state
        if (state == NavSessionState.NAV_IDLE) {
            _latestInstruction.value = null
        }
    }

    fun updateInstruction(instruction: NavInstruction) {
        _latestInstruction.value = instruction
    }

    fun setActivityVisible(visible: Boolean) {
        _activityVisible.value = visible
    }
}
