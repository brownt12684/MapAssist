package com.mapassist.phone

import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.service.notification.NotificationListenerService
import com.mapassist.phone.bluetooth.NavBleClientBridge
import com.mapassist.phone.notification.GoogleMapsNotificationListenerService

class MapAssistPhoneBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                NavBleClientBridge.initialize(context.applicationContext)
                runCatching {
                    NotificationListenerService.requestRebind(
                        ComponentName(context, GoogleMapsNotificationListenerService::class.java),
                    )
                }
            }
        }
    }
}
