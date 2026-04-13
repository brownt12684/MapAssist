package com.mapassist.phone.transport

import android.content.Context
import android.net.wifi.WifiManager
import androidx.core.content.getSystemService

object PhoneNetworkInfo {
    fun getLocalIpAddress(context: Context): String? {
        val wifiManager = context.getSystemService<WifiManager>() ?: return null
        val ipAddress = wifiManager.connectionInfo?.ipAddress ?: return null
        if (ipAddress == 0) {
            return null
        }

        return "${ipAddress and 0xFF}.${ipAddress shr 8 and 0xFF}." +
            "${ipAddress shr 16 and 0xFF}.${ipAddress shr 24 and 0xFF}"
    }
}
