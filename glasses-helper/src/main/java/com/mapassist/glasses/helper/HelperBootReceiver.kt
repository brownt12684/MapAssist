package com.mapassist.glasses.helper

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class HelperBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        when (intent?.action) {
            Intent.ACTION_LOCKED_BOOT_COMPLETED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_USER_UNLOCKED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            ACTION_START_SERVICE -> HelperServiceStarter.start(context)
        }
    }

    companion object {
        const val ACTION_START_SERVICE = "com.mapassist.glasses.helper.action.START_SERVICE"
    }
}
