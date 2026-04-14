package com.mapassist.glasses

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.mapassist.shared.NavBridge
import com.mapassist.shared.NavControlProtocol
import com.mapassist.shared.NavSessionState

class NavRenderService : Service() {

    private lateinit var overlayController: NavOverlayController

    override fun onCreate() {
        super.onCreate()
        overlayController = NavOverlayController(this)
        startAsForegroundService()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            NavBridge.ACTION_NAV_INSTRUCTION_UPDATED -> {
                val json = intent.getStringExtra(NavBridge.EXTRA_NAV_INSTRUCTION_JSON)
                val instruction = json?.let(NavControlProtocol::decodeInstruction) ?: return START_STICKY
                NavStateStore.saveInstruction(this, instruction)
                NavStateStore.saveSessionState(this, NavSessionState.NAV_ACTIVE)
                overlayController.show(instruction)
            }

            NavBridge.ACTION_NAV_SESSION_CHANGED -> {
                val stateName = intent.getStringExtra(NavBridge.EXTRA_SESSION_STATE) ?: return START_STICKY
                val state = runCatching { NavSessionState.valueOf(stateName) }.getOrNull() ?: return START_STICKY
                NavStateStore.saveSessionState(this, state)
                if (state == NavSessionState.NAV_IDLE) {
                    overlayController.hide()
                    stopSelf()
                }
            }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { overlayController.hide() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startAsForegroundService() {
        val notificationManager = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.nav_service_channel_name),
                NotificationManager.IMPORTANCE_MIN,
            ).apply {
                description = getString(R.string.nav_service_notification_text)
                setShowBadge(false)
            }
            notificationManager.createNotificationChannel(serviceChannel)
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_maneuver_straight)
            .setContentTitle(getString(R.string.nav_service_notification_title))
            .setContentText(getString(R.string.nav_service_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val CHANNEL_ID = "mapassist_render_service"
        private const val NOTIFICATION_ID = 2101
    }
}
