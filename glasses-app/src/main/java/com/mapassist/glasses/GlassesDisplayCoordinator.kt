package com.mapassist.glasses

import android.content.Context
import android.content.Intent
import java.lang.ref.WeakReference

object GlassesDisplayCoordinator {
    private var activityRef: WeakReference<GlassesMainActivity>? = null

    fun register(activity: GlassesMainActivity) {
        activityRef = WeakReference(activity)
    }

    fun unregister(activity: GlassesMainActivity) {
        val current = activityRef?.get()
        if (current === activity) {
            activityRef = null
        }
    }

    fun show(context: Context) {
        val activity = activityRef?.get()
        if (activity != null) {
            activity.runOnUiThread { activity.syncFromPersistedState() }
            return
        }

        val intent = Intent(context, GlassesMainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        context.startActivity(intent)
    }

    fun hide() {
        activityRef?.get()?.runOnUiThread { activityRef?.get()?.finish() }
    }
}
