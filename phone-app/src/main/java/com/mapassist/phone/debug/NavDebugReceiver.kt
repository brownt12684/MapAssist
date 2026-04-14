package com.mapassist.phone.debug

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.mapassist.phone.bluetooth.NavBleClientBridge
import com.mapassist.shared.Maneuver
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSessionState

class NavDebugReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val pendingResult = goAsync()
        val timeoutHandler = Handler(Looper.getMainLooper())
        NavBleClientBridge.initialize(context.applicationContext)
        when (intent?.action) {
            ACTION_SAMPLE_ACTIVE -> {
                NavBleClientBridge.publish(
                    NavInstruction(
                        distanceText = "450 ft",
                        primaryText = "Turn right onto Maple Ave",
                        secondaryText = "Toward downtown",
                        maneuver = Maneuver.RIGHT,
                        source = "ble-debug-receiver",
                    ),
                )
                Log.d(TAG, "Published sample instruction via debug receiver")
            }
            ACTION_SAMPLE_IDLE -> {
                NavBleClientBridge.publishSessionState(NavSessionState.NAV_IDLE)
                Log.d(TAG, "Published NAV_IDLE via debug receiver")
            }
        }
        timeoutHandler.postDelayed({
            runCatching { pendingResult.finish() }
        }, DEBUG_HOLD_MS)
    }

    companion object {
        const val ACTION_SAMPLE_ACTIVE = "com.mapassist.phone.action.BLE_SAMPLE_ACTIVE"
        const val ACTION_SAMPLE_IDLE = "com.mapassist.phone.action.BLE_SAMPLE_IDLE"
        private const val DEBUG_HOLD_MS = 5_000L
        private const val TAG = "MapAssistBleDebug"
    }
}
