package com.mapassist.phone.mock

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Criteria
import android.location.Location
import android.location.LocationManager
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.mapassist.phone.R
import com.mapassist.phone.notification.MapAssistInstructionBus
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

class MockLocationRouteService : Service() {

    private val serviceJob = Job()
    private val serviceScope = CoroutineScope(serviceJob + Dispatchers.IO)
    private lateinit var locationManager: LocationManager
    private var routeJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        locationManager = getSystemService(Context.LOCATION_SERVICE) as LocationManager
        ensureNotificationChannel()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRoute()
            ACTION_STOP -> stopRoute("Mock route stopped.")
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        stopRoute("Mock route stopped.")
        serviceScope.cancel()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startRoute() {
        if (routeJob != null) {
            MapAssistInstructionBus.publishNavigationStatus("Mock route already running.")
            return
        }

        val origin = findSeedLocation()
        if (origin == null) {
            MapAssistInstructionBus.publishNavigationStatus("Mock route failed: no seed location available.")
            stopSelf()
            return
        }

        startForeground(NOTIFICATION_ID, buildNotification("Mock route running"))
        MapAssistInstructionBus.publishNavigationStatus(
            "Starting mock route at %.6f, %.6f".format(origin.latitude, origin.longitude),
        )

        routeJob = serviceScope.launch {
            try {
                installTestProvider()
                replayLongRoute(origin)
                MapAssistInstructionBus.publishNavigationStatus("Mock route completed.")
            } catch (t: Throwable) {
                MapAssistInstructionBus.publishNavigationStatus(
                    "Mock route failed: ${t.javaClass.simpleName}: ${t.message}",
                )
            } finally {
                routeJob = null
                removeTestProvider()
                stopForeground(STOP_FOREGROUND_REMOVE)
                stopSelf()
            }
        }
    }

    private fun stopRoute(status: String) {
        routeJob?.cancel()
        routeJob = null
        removeTestProvider()
        MapAssistInstructionBus.publishNavigationStatus(status)
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    @Suppress("DEPRECATION")
    private fun installTestProvider() {
        runCatching { locationManager.removeTestProvider(PROVIDER_NAME) }
        locationManager.addTestProvider(
            PROVIDER_NAME,
            false,
            false,
            false,
            false,
            true,
            true,
            true,
            Criteria.POWER_LOW,
            Criteria.ACCURACY_FINE,
        )
        locationManager.setTestProviderEnabled(PROVIDER_NAME, true)
    }

    @Suppress("DEPRECATION")
    private fun removeTestProvider() {
        runCatching {
            locationManager.setTestProviderEnabled(PROVIDER_NAME, false)
            locationManager.removeTestProvider(PROVIDER_NAME)
        }
    }

    private suspend fun replayLongRoute(origin: Location) {
        var current = origin
        val segments = listOf(
            Segment(18.0, 0.0, 0f, 18),
            Segment(18.0, 6.0, 15f, 8),
            Segment(0.0, 18.0, 90f, 18),
            Segment(0.0, 0.0, 90f, 6),
        )

        for (segment in segments) {
            repeat(segment.steps) {
                current = movedLocation(current, segment.northMeters, segment.eastMeters, segment.bearingDegrees)
                pushLocation(current)
                MapAssistInstructionBus.publishNavigationStatus(
                    "Mock route point %.6f, %.6f heading %.0f".format(
                        current.latitude,
                        current.longitude,
                        segment.bearingDegrees,
                    ),
                )
                delay(STEP_DELAY_MS)
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun pushLocation(location: Location) {
        locationManager.setTestProviderLocation(PROVIDER_NAME, location)
    }

    private fun findSeedLocation(): Location? {
        val providers = listOf(LocationManager.GPS_PROVIDER, LocationManager.FUSED_PROVIDER, LocationManager.NETWORK_PROVIDER)
        return providers.asSequence()
            .mapNotNull { provider -> runCatching { locationManager.getLastKnownLocation(provider) }.getOrNull() }
            .firstOrNull()
    }

    private fun movedLocation(origin: Location, northMeters: Double, eastMeters: Double, bearingDegrees: Float): Location {
        val latitudeDelta = northMeters / 111111.0
        val longitudeDelta = eastMeters / (111111.0 * kotlin.math.cos(Math.toRadians(origin.latitude)))
        return Location(PROVIDER_NAME).apply {
            latitude = origin.latitude + latitudeDelta
            longitude = origin.longitude + longitudeDelta
            accuracy = 5f
            altitude = origin.altitude
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = android.os.SystemClock.elapsedRealtimeNanos()
            speed = 7.5f
            bearing = bearingDegrees
        }
    }

    private fun ensureNotificationChannel() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
            return
        }
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "MapAssist mock route",
            NotificationManager.IMPORTANCE_LOW,
        )
        notificationManager.createNotificationChannel(channel)
    }

    private fun buildNotification(content: String): Notification {
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("MapAssist mock route")
            .setContentText(content)
            .setOngoing(true)
            .build()
    }

    private data class Segment(
        val northMeters: Double,
        val eastMeters: Double,
        val bearingDegrees: Float,
        val steps: Int,
    )

    companion object {
        private const val CHANNEL_ID = "mock_route"
        private const val NOTIFICATION_ID = 42
        private const val PROVIDER_NAME = LocationManager.GPS_PROVIDER
        private const val STEP_DELAY_MS = 1200L

        const val ACTION_START = "com.mapassist.phone.mock.START"
        const val ACTION_STOP = "com.mapassist.phone.mock.STOP"

        fun start(context: Context) {
            val intent = Intent(context, MockLocationRouteService::class.java).setAction(ACTION_START)
            androidx.core.content.ContextCompat.startForegroundService(context, intent)
        }

        fun stop(context: Context) {
            val intent = Intent(context, MockLocationRouteService::class.java).setAction(ACTION_STOP)
            context.startService(intent)
        }
    }
}
