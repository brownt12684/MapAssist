package com.mapassist.glasses

import android.content.Context
import com.mapassist.shared.NavControlProtocol
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSessionState

object NavStateStore {
    private const val PREFS_NAME = "mapassist_nav_state"
    private const val KEY_SESSION_STATE = "session_state"
    private const val KEY_INSTRUCTION_JSON = "instruction_json"

    fun saveSessionState(context: Context, state: NavSessionState) {
        prefs(context).edit().putString(KEY_SESSION_STATE, state.name).apply()
        if (state == NavSessionState.NAV_IDLE) {
            clearInstruction(context)
        }
    }

    fun loadSessionState(context: Context): NavSessionState {
        val raw = prefs(context).getString(KEY_SESSION_STATE, NavSessionState.NAV_IDLE.name)
        return runCatching { NavSessionState.valueOf(raw ?: NavSessionState.NAV_IDLE.name) }
            .getOrDefault(NavSessionState.NAV_IDLE)
    }

    fun saveInstruction(context: Context, instruction: NavInstruction) {
        prefs(context).edit()
            .putString(KEY_INSTRUCTION_JSON, NavControlProtocol.encodeInstruction(instruction))
            .apply()
    }

    fun loadInstruction(context: Context): NavInstruction? {
        val json = prefs(context).getString(KEY_INSTRUCTION_JSON, null) ?: return null
        return NavControlProtocol.decodeInstruction(json)
    }

    fun clearInstruction(context: Context) {
        prefs(context).edit().remove(KEY_INSTRUCTION_JSON).apply()
    }

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}
