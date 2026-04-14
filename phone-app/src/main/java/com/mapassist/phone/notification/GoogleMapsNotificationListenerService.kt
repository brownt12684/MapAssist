package com.mapassist.phone.notification

import android.app.Notification
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import android.content.pm.PackageManager
import android.os.Handler
import android.os.Looper
import com.mapassist.phone.bluetooth.NavBleClientBridge
import com.mapassist.shared.GoogleMapsNavParser
import com.mapassist.shared.NavSessionState

class GoogleMapsNotificationListenerService : NotificationListenerService() {

    private val parser = GoogleMapsNavParser()
    private val handler = Handler(Looper.getMainLooper())
    private var lastPublishedSignature: String? = null
    private var navSessionState: NavSessionState = NavSessionState.NAV_IDLE
    private val idlePublishRunnable = Runnable {
        if (!hasActiveNavigationNotification()) {
            lastPublishedSignature = null
            publishSessionState(NavSessionState.NAV_IDLE)
        }
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        Log.d(TAG, "Notification listener connected")
        val notifications = activeNotifications.orEmpty()
        Log.d(
            TAG,
            "Active notifications on connect: count=${notifications.size} packages=${
                notifications.joinToString(",") { it.packageName }
            }",
        )
        notifications
            .firstOrNull { it.packageName == GOOGLE_MAPS_PACKAGE }
            ?.let { inspectNotification(it) }
        if (!hasActiveNavigationNotification()) {
            scheduleIdlePublish()
        }
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        Log.d(TAG, "Notification listener disconnected")
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        if (sbn.packageName != GOOGLE_MAPS_PACKAGE) {
            return
        }
        inspectNotification(sbn)
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (sbn.packageName != GOOGLE_MAPS_PACKAGE) {
            return
        }
        if (!hasActiveNavigationNotification()) {
            scheduleIdlePublish()
        }
    }

    private fun inspectNotification(sbn: StatusBarNotification) {
        val notification = sbn.notification
        val extras = notification.extras
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)
        val subText = extras.getCharSequence(Notification.EXTRA_SUB_TEXT)
        val shortCriticalText = extras.getCharSequence("android.shortCriticalText")
        val instruction = parser.parse(title, text, shortCriticalText)

        val dump = buildInspectionDump(
            sbn,
            notification,
            extras,
            title,
            text,
            subText,
            shortCriticalText,
            instruction?.toString(),
        )
        Log.d(TAG, dump)
        MapAssistInstructionBus.publishInspectionDump(dump)

        if (instruction != null && isMapsNavigationNotification(sbn)) {
            cancelPendingIdle()
            publishSessionState(NavSessionState.NAV_ACTIVE)
        }

        instruction?.let {
            val signature = buildInstructionSignature(it)
            if (signature == lastPublishedSignature) {
                Log.d(TAG, "Skipping duplicate Maps instruction: $it")
                return
            }
            lastPublishedSignature = signature
            Log.d(TAG, "Parsed Maps instruction: $it")
            MapAssistInstructionBus.publishNotificationInstruction(it)
            NavBleClientBridge.initialize(applicationContext)
            NavBleClientBridge.publish(it)
        }
    }

    private fun scheduleIdlePublish() {
        cancelPendingIdle()
        handler.postDelayed(idlePublishRunnable, IDLE_DEBOUNCE_MS)
    }

    private fun cancelPendingIdle() {
        handler.removeCallbacks(idlePublishRunnable)
    }

    private fun hasActiveNavigationNotification(): Boolean =
        activeNotifications.orEmpty().any { sbn ->
            sbn.packageName == GOOGLE_MAPS_PACKAGE &&
                isMapsNavigationNotification(sbn) &&
                parser.parse(
                    sbn.notification.extras.getCharSequence(Notification.EXTRA_TITLE),
                    sbn.notification.extras.getCharSequence(Notification.EXTRA_TEXT),
                    sbn.notification.extras.getCharSequence("android.shortCriticalText"),
                ) != null
        }

    private fun isMapsNavigationNotification(sbn: StatusBarNotification): Boolean {
        val notification = sbn.notification
        return notification.category == Notification.CATEGORY_NAVIGATION &&
            (sbn.isOngoing || notification.flags and Notification.FLAG_ONGOING_EVENT != 0)
    }

    private fun publishSessionState(state: NavSessionState) {
        if (navSessionState == state) {
            return
        }
        navSessionState = state
        NavBleClientBridge.initialize(applicationContext)
        NavBleClientBridge.publishSessionState(state)
        Log.d(TAG, "Published nav session state: $state")
    }

    private fun buildInspectionDump(
        sbn: StatusBarNotification,
        notification: Notification,
        extras: Bundle,
        title: CharSequence?,
        text: CharSequence?,
        subText: CharSequence?,
        shortCriticalText: CharSequence?,
        parsedInstruction: String?
    ): String {
        val largeIconSummary = summarizeIcon(notification.getLargeIcon())
        val trackerIconSummary = summarizeIcon(getParcelableCompat(extras, "android.progressTrackerIcon"))
        val progressSegments = summarizeProgressSegments(extras)
        val progressPoints = summarizeProgressPoints(extras)
        val extrasSummary = IMPORTANT_EXTRA_KEYS.joinToString("\n") { key ->
            "$key: ${formatBundleValue(extras.get(key))}"
        }
        val actionSummary = notification.actions?.mapIndexed { index, action ->
            "[$index] ${action.title ?: "<no title>"}"
        }?.joinToString("\n").orEmpty().ifBlank { "none" }

        return buildString {
            appendLine("Maps notification captured")
            appendLine("postedAt: ${sbn.postTime}")
            appendLine("package: ${sbn.packageName}")
            appendLine("category: ${notification.category ?: "none"}")
            appendLine("channelId: ${notification.channelId ?: "none"}")
            appendLine("title: ${title ?: "null"}")
            appendLine("text: ${text ?: "null"}")
            appendLine("subText: ${subText ?: "null"}")
            appendLine("shortCriticalText: ${shortCriticalText ?: "null"}")
            appendLine("parsedInstruction: ${parsedInstruction ?: "none"}")
            appendLine("largeIcon: $largeIconSummary")
            appendLine("progressTrackerIcon: $trackerIconSummary")
            appendLine("progressSegments: $progressSegments")
            appendLine("progressPoints: $progressPoints")
            appendLine("actions:")
            appendLine(actionSummary)
            appendLine("importantExtras:")
            appendLine(extrasSummary)
            appendLine("allExtraKeys: ${extras.keySet().sorted().joinToString(", ")}")
        }.trim()
    }

    private fun summarizeProgressSegments(extras: Bundle): String {
        val segments = getParcelableArrayListCompat(extras, "android.progressSegments")
        if (segments.isNullOrEmpty()) {
            return "none"
        }
        return segments.mapIndexed { index, bundle ->
            val details = bundle.keySet()
                .sorted()
                .joinToString(", ") { key -> "$key=${formatBundleValue(bundle.get(key))}" }
            "#$index {$details}"
        }.joinToString("; ")
    }

    private fun summarizeProgressPoints(extras: Bundle): String {
        val points = getParcelableArrayListCompat(extras, "android.progressPoints")
        if (points.isNullOrEmpty()) {
            return "none"
        }
        return points.mapIndexed { index, bundle ->
            val details = bundle.keySet()
                .sorted()
                .joinToString(", ") { key -> "$key=${formatBundleValue(bundle.get(key))}" }
            "#$index {$details}"
        }.joinToString("; ")
    }

    private fun summarizeIcon(icon: Icon?): String {
        if (icon == null) {
            return "none"
        }

        val drawableSummary = runCatching {
            summarizeDrawable(icon.loadDrawable(this))
        }.getOrElse { "unavailable (${it.javaClass.simpleName})" }

        val typeLabel = when (icon.type) {
            Icon.TYPE_BITMAP -> "BITMAP"
            Icon.TYPE_RESOURCE -> "RESOURCE"
            Icon.TYPE_DATA -> "DATA"
            Icon.TYPE_URI -> "URI"
            Icon.TYPE_ADAPTIVE_BITMAP -> "ADAPTIVE_BITMAP"
            Icon.TYPE_URI_ADAPTIVE_BITMAP -> "URI_ADAPTIVE_BITMAP"
            else -> "UNKNOWN(${icon.type})"
        }

        val details = when (icon.type) {
            Icon.TYPE_RESOURCE -> {
                val resPackage = icon.resPackage ?: "none"
                val resolvedName = resolveResourceName(resPackage, icon.resId)
                "resPackage=$resPackage resId=${icon.resId} resName=$resolvedName"
            }
            Icon.TYPE_BITMAP,
            Icon.TYPE_ADAPTIVE_BITMAP -> "bitmapBacked=true"
            Icon.TYPE_DATA -> "dataBacked=true"
            Icon.TYPE_URI,
            Icon.TYPE_URI_ADAPTIVE_BITMAP -> "uri=${icon.uri ?: "none"}"
            else -> "details=unavailable"
        }

        return "type=$typeLabel $details drawable=$drawableSummary"
    }

    private fun summarizeDrawable(drawable: Drawable?): String {
        drawable ?: return "none"
        return when (drawable) {
            is BitmapDrawable -> {
                val bitmap = drawable.bitmap
                "bitmap ${bitmap.width}x${bitmap.height}"
            }
            else -> "${drawable.javaClass.simpleName} ${drawable.intrinsicWidth}x${drawable.intrinsicHeight}"
        }
    }

    private fun resolveResourceName(packageName: String, resId: Int): String {
        return try {
            val packageContext = createPackageContext(packageName, 0)
            val resources = packageContext.resources
            "${resources.getResourceTypeName(resId)}/${resources.getResourceEntryName(resId)}"
        } catch (_: PackageManager.NameNotFoundException) {
            "unavailable(name-not-found)"
        } catch (_: Exception) {
            "unavailable"
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableCompat(extras: Bundle, key: String): Icon? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelable(key, Icon::class.java)
        } else {
            extras.getParcelable(key) as? Icon
        }
    }

    @Suppress("DEPRECATION")
    private fun getParcelableArrayListCompat(extras: Bundle, key: String): ArrayList<Bundle>? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            extras.getParcelableArrayList(key, Bundle::class.java)
        } else {
            extras.getParcelableArrayList(key)
        }
    }

    private fun formatBundleValue(value: Any?): String {
        return when (value) {
            null -> "null"
            is CharSequence -> value.toString()
            is Icon -> summarizeIcon(value)
            is ArrayList<*> -> "ArrayList(size=${value.size})"
            is Bundle -> "Bundle(keys=${value.keySet().sorted().joinToString(", ")})"
            else -> value.toString()
        }
    }

    private fun buildInstructionSignature(instruction: com.mapassist.shared.NavInstruction): String {
        return listOf(
            instruction.distanceText,
            instruction.primaryText,
            instruction.secondaryText.orEmpty(),
            instruction.maneuver.name,
            instruction.source,
        ).joinToString("|")
    }

    companion object {
        private const val TAG = "MapAssistNotif"
        private const val GOOGLE_MAPS_PACKAGE = "com.google.android.apps.maps"
        private const val IDLE_DEBOUNCE_MS = 4_000L
        private val IMPORTANT_EXTRA_KEYS = listOf(
            Notification.EXTRA_TITLE,
            Notification.EXTRA_TEXT,
            Notification.EXTRA_SUB_TEXT,
            "android.shortCriticalText",
            "android.progress",
            "android.progressMax",
            "android.progressIndeterminate",
            "android.progressPoints",
            "android.progressSegments",
            "android.progressTrackerIcon",
            "android.largeIcon",
            "android.showWhen",
            "android.requestPromotedOngoing"
        )
    }
}
