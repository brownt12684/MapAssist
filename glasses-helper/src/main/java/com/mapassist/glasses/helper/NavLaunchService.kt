package com.mapassist.glasses.helper

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ComponentName
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mapassist.shared.NavBridge
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavMessage
import com.mapassist.shared.NavControlProtocol
import com.mapassist.shared.NavSessionState

class NavLaunchService : Service() {
    private val healthCheckRunnable = object : Runnable {
        override fun run() {
            if (::bleServer.isInitialized && !bleServer.isReady()) {
                Log.d(TAG, "BLE server not ready; restarting")
                bleServer.restart()
            }
            handler.postDelayed(this, BLE_HEALTH_CHECK_MS)
        }
    }

    private lateinit var bleServer: NavBleServer
    private val handler = Handler(Looper.getMainLooper())
    private var lastInstruction: NavInstruction? = null

    override fun onCreate() {
        super.onCreate()
        startAsForegroundService()
        bleServer = NavBleServer(
            this,
            object : NavBleServer.Listener {
                override fun onStatus(message: String) {
                    Log.d(TAG, message)
                }

                override fun onInstruction(instruction: NavInstruction) = Unit

                override fun onMessage(message: NavMessage) {
                    handleMessage(message)
                }
            },
        )
        bleServer.start()
        handler.postDelayed(healthCheckRunnable, BLE_HEALTH_CHECK_MS)
    }

    override fun onDestroy() {
        handler.removeCallbacks(healthCheckRunnable)
        runCatching { bleServer.stop() }
        HelperDisplayCoordinator.hide()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        return START_STICKY
    }

    private fun handleMessage(message: NavMessage) {
        when (message) {
            is NavMessage.InstructionMessage -> {
                lastInstruction = message.instruction
                Log.d(TAG, "Forwarding instruction to glasses app: ${message.instruction}")
                sendInstructionToDisplayApp(message.instruction)
            }

            is NavMessage.SessionMessage -> {
                Log.d(TAG, "Session state received: ${message.state}")
                if (message.state == NavSessionState.NAV_ACTIVE) {
                    lastInstruction?.let { instruction ->
                        handler.postDelayed({
                            Log.d(TAG, "Re-forwarding instruction after NAV_ACTIVE")
                            sendInstructionToDisplayApp(instruction)
                        }, 250L)
                    }
                } else {
                    Log.d(TAG, "Sending idle to glasses app")
                    sendSessionStateToDisplayApp(NavSessionState.NAV_IDLE)
                }
            }
        }
    }

    private fun sendInstructionToDisplayApp(instruction: NavInstruction) {
        val intent = Intent(NavBridge.ACTION_NAV_INSTRUCTION_UPDATED)
            .setComponent(ComponentName(NavBridge.GLASSES_APP_PACKAGE, NavBridge.GLASSES_ACTIVITY))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
            .putExtra(
                NavBridge.EXTRA_NAV_INSTRUCTION_JSON,
                NavControlProtocol.encodeInstruction(instruction),
            )
        startActivity(intent)
    }

    private fun sendSessionStateToDisplayApp(state: NavSessionState) {
        sendBroadcast(
            Intent(NavBridge.ACTION_NAV_SESSION_CHANGED)
                .setPackage(NavBridge.GLASSES_APP_PACKAGE)
                .putExtra(NavBridge.EXTRA_SESSION_STATE, state.name),
        )
    }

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
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(getString(R.string.nav_service_notification_title))
            .setContentText(getString(R.string.nav_service_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val TAG = "MapAssistLaunchSvc"
        private const val CHANNEL_ID = "mapassist_helper_service"
        private const val NOTIFICATION_ID = 2001
        private const val BLE_HEALTH_CHECK_MS = 5_000L
    }
}
