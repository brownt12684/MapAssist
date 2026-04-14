package com.mapassist.glasses

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.Log
import androidx.core.app.NotificationCompat
import com.mapassist.glasses.transport.NavBleServer
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavMessage
import com.mapassist.shared.NavSessionState
import org.json.JSONObject
import java.util.Base64

class NavBleService : Service() {

    private lateinit var bleServer: NavBleServer
    private var lastLaunchAttemptAtMs: Long = 0L

    override fun onCreate() {
        super.onCreate()
        startAsForegroundService()
        bleServer = NavBleServer(
            this,
            object : NavBleServer.Listener {
                override fun onStatus(message: String) {
                    Log.d(TAG, message)
                }

                override fun onInstruction(instruction: NavInstruction) {
                    // Message routing is handled centrally in onMessage().
                }

                override fun onMessage(message: NavMessage) {
                    handleIncomingMessage(message)
                }
            },
        )
        bleServer.start()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_RESTART_BLE_SERVER -> bleServer.restart()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        runCatching { bleServer.stop() }
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun handleIncomingMessage(message: NavMessage) {
        when (message) {
            is NavMessage.InstructionMessage -> {
                NavSessionCoordinator.updateSessionState(NavSessionState.NAV_ACTIVE)
                NavSessionCoordinator.updateInstruction(message.instruction)
                NavStateStore.saveSessionState(this, NavSessionState.NAV_ACTIVE)
                NavStateStore.saveInstruction(this, message.instruction)
                notifyActivityInstructionUpdated()
                ensureNavActivityVisible()
            }
            is NavMessage.SessionMessage -> {
                NavSessionCoordinator.updateSessionState(message.state)
                NavStateStore.saveSessionState(this, message.state)
                when (message.state) {
                    NavSessionState.NAV_ACTIVE -> {
                        notifyActivitySessionChanged(message.state)
                        ensureNavActivityVisible()
                    }
                    NavSessionState.NAV_IDLE -> {
                        notifyActivitySessionChanged(message.state)
                        Log.d(TAG, "NAV_IDLE received; activity will self-finish if visible")
                    }
                }
            }
        }
    }

    private fun ensureNavActivityVisible() {
        if (NavSessionCoordinator.activityVisible.value) {
            return
        }
        val now = SystemClock.elapsedRealtime()
        if (now - lastLaunchAttemptAtMs < LAUNCH_THROTTLE_MS) {
            Log.d(TAG, "Launch throttled")
            return
        }
        lastLaunchAttemptAtMs = now
        launchViaMercury()
    }

    private fun launchViaMercury() {
        val payload = JSONObject()
            .put("type", 1)
            .put("app_name", getString(R.string.app_name))
            .put("app_id", packageName)
            .put("width", 360)
            .put("height", 480)
            .put("path", JSONObject.NULL)
            .toString()
        val encoded = Base64.getEncoder().encodeToString(payload.toByteArray(Charsets.UTF_8))
        val uri = Uri.parse("mercury://com.ffalconxr.mercury.launcher/open_vision_app?$encoded")
        val intent = Intent(Intent.ACTION_VIEW, uri)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching {
            startActivity(intent)
            Log.d(TAG, "Requested Mercury nav launch")
        }.onFailure {
            Log.w(TAG, "Mercury nav launch failed", it)
        }
    }

    companion object {
        const val ACTION_NAV_SESSION_CHANGED = "com.mapassist.glasses.action.NAV_SESSION_CHANGED"
        const val ACTION_NAV_INSTRUCTION_UPDATED = "com.mapassist.glasses.action.NAV_INSTRUCTION_UPDATED"
        const val ACTION_RESTART_BLE_SERVER = "com.mapassist.glasses.action.RESTART_BLE_SERVER"
        const val EXTRA_SESSION_STATE = "session_state"
        private const val CHANNEL_ID = "mapassist_nav_service"
        private const val NOTIFICATION_ID = 1001
        private const val TAG = "MapAssistBleService"
        private const val LAUNCH_THROTTLE_MS = 3000L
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
            .setSmallIcon(R.drawable.ic_maneuver_straight)
            .setContentTitle(getString(R.string.nav_service_notification_title))
            .setContentText(getString(R.string.nav_service_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_MIN)
            .build()

        startForeground(NOTIFICATION_ID, notification)
    }

    private fun notifyActivitySessionChanged(state: NavSessionState) {
        sendBroadcast(
            Intent(ACTION_NAV_SESSION_CHANGED)
                .setPackage(packageName)
                .putExtra(EXTRA_SESSION_STATE, state.name),
        )
    }

    private fun notifyActivityInstructionUpdated() {
        sendBroadcast(
            Intent(ACTION_NAV_INSTRUCTION_UPDATED)
                .setPackage(packageName),
        )
    }
}
