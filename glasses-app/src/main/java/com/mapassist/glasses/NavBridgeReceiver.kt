package com.mapassist.glasses

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.mapassist.shared.NavBridge
import com.mapassist.shared.NavControlProtocol
import com.mapassist.shared.NavSessionState

class NavBridgeReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            NavBridge.ACTION_NAV_INSTRUCTION_UPDATED -> {
                val json = intent.getStringExtra(NavBridge.EXTRA_NAV_INSTRUCTION_JSON) ?: return
                val instruction = NavControlProtocol.decodeInstruction(json) ?: return
                NavStateStore.saveInstruction(context, instruction)
                NavStateStore.saveSessionState(context, NavSessionState.NAV_ACTIVE)
                NavSessionCoordinator.updateSessionState(NavSessionState.NAV_ACTIVE)
                NavSessionCoordinator.updateInstruction(instruction)
                GlassesDisplayCoordinator.show(context)
            }

            NavBridge.ACTION_NAV_SESSION_CHANGED -> {
                val stateName = intent.getStringExtra(NavBridge.EXTRA_SESSION_STATE) ?: return
                val state = runCatching { NavSessionState.valueOf(stateName) }.getOrNull() ?: return
                NavStateStore.saveSessionState(context, state)
                NavSessionCoordinator.updateSessionState(state)
                if (state == NavSessionState.NAV_ACTIVE) {
                    GlassesDisplayCoordinator.show(context)
                } else {
                    GlassesDisplayCoordinator.hide()
                }
            }
        }
    }
}
