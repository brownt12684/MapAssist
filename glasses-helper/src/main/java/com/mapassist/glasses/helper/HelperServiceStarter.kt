package com.mapassist.glasses.helper

import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.content.ContextCompat

object HelperServiceStarter {
    fun start(context: Context) {
        val intent = Intent(context, NavLaunchService::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            ContextCompat.startForegroundService(context, intent)
        } else {
            context.startService(intent)
        }
    }
}
