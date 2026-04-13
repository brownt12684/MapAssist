package com.mapassist.phone.navigation

import android.app.Service
import android.content.Intent
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.util.Log
import com.google.android.libraries.mapsplatform.turnbyturn.TurnByTurnManager
import com.mapassist.phone.notification.MapAssistInstructionBus
import com.mapassist.phone.transport.NavTcpServer

class MapAssistNavInfoReceivingService : Service() {

    private lateinit var handlerThread: HandlerThread
    private lateinit var incomingMessenger: Messenger
    private lateinit var turnByTurnManager: TurnByTurnManager

    override fun onCreate() {
        super.onCreate()
        turnByTurnManager = TurnByTurnManager.createInstance()
        handlerThread = HandlerThread(SERVICE_NAME, Process.THREAD_PRIORITY_DEFAULT)
        handlerThread.start()
        incomingMessenger = Messenger(IncomingNavStepHandler(handlerThread.looper))
        MapAssistInstructionBus.publishNavigationStatus("Navigation SDK feed service created.")
    }

    override fun onBind(intent: Intent): IBinder {
        return incomingMessenger.binder
    }

    override fun onDestroy() {
        handlerThread.quitSafely()
        super.onDestroy()
    }

    private inner class IncomingNavStepHandler(looper: android.os.Looper) : Handler(looper) {
        override fun handleMessage(msg: Message) {
            if (msg.what != TurnByTurnManager.MSG_NAV_INFO) {
                super.handleMessage(msg)
                return
            }

            val navInfo = turnByTurnManager.readNavInfoFromBundle(msg.data)
            val dump = NavigationSdkInstructionMapper.summarize(navInfo)
            Log.d(TAG, dump)
            MapAssistInstructionBus.publishNavigationFeedDump(dump)

            val instruction = NavigationSdkInstructionMapper.toNavInstruction(navInfo) ?: return
            MapAssistInstructionBus.publishSdkInstruction(instruction)
            MapAssistInstructionBus.publishNavigationStatus(
                "Forwarding ${instruction.maneuver.name} ${instruction.distanceText}".trim(),
            )
            NavTcpServer.publish(instruction)
        }
    }

    companion object {
        private const val TAG = "MapAssistNavSdk"
        private const val SERVICE_NAME = "MapAssistNavInfoService"
    }
}
