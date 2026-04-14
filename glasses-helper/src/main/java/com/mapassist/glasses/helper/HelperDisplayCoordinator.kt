package com.mapassist.glasses.helper

import android.content.Context
import android.content.Intent
import android.util.Log
import com.mapassist.shared.NavInstruction
import java.lang.ref.WeakReference

object HelperDisplayCoordinator {
    private var activityRef: WeakReference<HelperDisplayActivity>? = null
    var lastInstruction: NavInstruction? = null
        private set

    fun register(activity: HelperDisplayActivity) {
        activityRef = WeakReference(activity)
    }

    fun unregister(activity: HelperDisplayActivity) {
        val current = activityRef?.get()
        if (current === activity) {
            activityRef = null
        }
    }

    fun show(context: Context, instruction: NavInstruction) {
        lastInstruction = instruction
        val current = activityRef?.get()
        if (current != null) {
            Log.d(TAG, "Updating existing HelperDisplayActivity")
            current.runOnUiThread { current.render(instruction) }
            return
        }
        val intent = Intent(context, HelperDisplayActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        runCatching {
            Log.d(TAG, "Starting HelperDisplayActivity")
            context.startActivity(intent)
        }.onFailure {
            Log.w(TAG, "Failed to start HelperDisplayActivity", it)
        }
    }

    fun hide() {
        Log.d(TAG, "Hiding HelperDisplayActivity")
        activityRef?.get()?.runOnUiThread { activityRef?.get()?.finish() }
    }

    private const val TAG = "MapAssistDisplay"
}
