package com.mapassist.glasses

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class MapAssistBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            ACTION_START_NAV_BLE_SERVICE -> {
                ServiceStarter.startNavBleService(context)
            }
        }
    }

    companion object {
        const val ACTION_START_NAV_BLE_SERVICE = "com.mapassist.glasses.action.START_NAV_BLE_SERVICE"
    }
}
