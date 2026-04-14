package com.mapassist.phone

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Looper
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.content.ComponentName
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.android.libraries.navigation.ListenableResultFuture
import com.google.android.libraries.navigation.NavigationApi
import com.google.android.libraries.navigation.Navigator
import com.google.android.libraries.navigation.RoutingOptions
import com.google.android.libraries.navigation.SimulationOptions
import com.google.android.libraries.navigation.Waypoint
import com.mapassist.phone.bluetooth.MercuryBleManager
import com.mapassist.phone.bluetooth.NavBleClientBridge
import com.mapassist.phone.databinding.ActivityPhoneMainBinding
import com.mapassist.phone.mock.MockLocationRouteService
import com.mapassist.phone.navigation.MapAssistNavInfoReceivingService
import com.mapassist.phone.notification.GoogleMapsNotificationListenerService
import com.mapassist.phone.notification.MapAssistInstructionBus
import com.mapassist.shared.Maneuver
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSessionState
import kotlinx.coroutines.launch

class PhoneMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPhoneMainBinding
    private lateinit var mercuryBleManager: MercuryBleManager
    private var navigator: Navigator? = null
    private var navFeedRegistered = false
    private var pendingBleProbeOnConnect = false

    private val blePermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { grants ->
            val granted = grants.values.all { it }
            appendBleLog(if (granted) "BLE permissions granted." else "BLE permissions denied.")
            renderBleState()
        }

    private val locationPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                MapAssistInstructionBus.publishNavigationStatus("Location permission granted.")
                initializeNavigationSdk()
            } else {
                MapAssistInstructionBus.publishNavigationStatus("Location permission denied.")
            }
            renderConfigState()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPhoneMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        mercuryBleManager = MercuryBleManager(
            this,
            object : MercuryBleManager.Listener {
                override fun onConnectionStateChanged(connected: Boolean, detail: String) {
                    renderBleState(detail)
                    appendBleLog("BLE state: $detail")
                    if (connected && pendingBleProbeOnConnect) {
                        pendingBleProbeOnConnect = false
                        runMercuryProbeSequence()
                    }
                }

                override fun onIncomingMessage(uri: String, cmd: String?, data: String?) {
                    appendBleLog(
                        buildString {
                            append("BLE RX ").append(uri.ifBlank { "message" })
                            cmd?.let { append(" / ").append(it) }
                            data?.takeIf { it.isNotBlank() }?.let { append(": ").append(it) }
                        },
                    )
                }

                override fun onLog(message: String) {
                    appendBleLog(message)
                }
            },
        )
        NavBleClientBridge.initialize(this)

        runCatching {
            NotificationListenerService.requestRebind(
                ComponentName(this, GoogleMapsNotificationListenerService::class.java),
            )
        }
        binding.serverStatusText.text = "Transport: BLE"
        renderBleState()

        binding.openNotificationAccessButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
        }
        binding.requestBleButton.setOnClickListener {
            blePermissionLauncher.launch(MercuryBleManager.REQUIRED_PERMISSIONS)
        }
        binding.connectBleButton.setOnClickListener {
            connectBle()
        }
        binding.probeBleButton.setOnClickListener {
            startProbeFlow(includeNav = false)
        }
        binding.probeNavButton.setOnClickListener {
            startProbeFlow(includeNav = true)
        }
        binding.requestLocationButton.setOnClickListener {
            requestLocationPermission()
        }
        binding.initializeNavigationButton.setOnClickListener {
            initializeNavigationSdk()
        }
        binding.registerFeedButton.setOnClickListener {
            registerTurnByTurnFeed()
        }
        binding.startRouteButton.setOnClickListener {
            startRouteFromInputs()
        }
        binding.stopGuidanceButton.setOnClickListener {
            stopGuidance()
        }
        binding.startMockRouteButton.setOnClickListener {
            MockLocationRouteService.start(this)
        }
        binding.stopMockRouteButton.setOnClickListener {
            MockLocationRouteService.stop(this)
        }

        lifecycleScope.launch {
            MapAssistInstructionBus.activeInstruction.collect { instruction ->
                binding.parsedInstructionText.text = instruction?.toString() ?: getString(R.string.no_parsed_instruction)
            }
        }

        lifecycleScope.launch {
            MapAssistInstructionBus.notificationInstruction.collect { instruction ->
                binding.notificationInstructionText.text =
                    instruction?.toString() ?: getString(R.string.no_notification_instruction)
            }
        }

        lifecycleScope.launch {
            MapAssistInstructionBus.inspectionDump.collect { dump ->
                binding.notificationDumpText.text = dump
            }
        }

        lifecycleScope.launch {
            MapAssistInstructionBus.navigationFeedDump.collect { dump ->
                binding.navigationFeedText.text = dump
            }
        }

        lifecycleScope.launch {
            MapAssistInstructionBus.navigationStatus.collect { status ->
                binding.navigationStatusText.text = status
            }
        }

        lifecycleScope.launch {
            MapAssistInstructionBus.validationSummary.collect { summary ->
                binding.validationSummaryText.text = summary
            }
        }

        renderConfigState()
        handleAutomationIntent()
        if (hasLocationPermission() && BuildConfig.NAVIGATION_SDK_API_KEY_CONFIGURED) {
            initializeNavigationSdk()
        }
    }

    override fun onNewIntent(intent: Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutomationIntent()
    }

    override fun onDestroy() {
        mercuryBleManager.disconnect()
        NavBleClientBridge.disconnect()
        navigator?.unregisterServiceForNavUpdates()
        super.onDestroy()
    }

    private fun requestLocationPermission() {
        if (hasLocationPermission()) {
            MapAssistInstructionBus.publishNavigationStatus("Location permission already granted.")
            return
        }
        locationPermissionLauncher.launch(Manifest.permission.ACCESS_FINE_LOCATION)
    }

    private fun initializeNavigationSdk() {
        if (!BuildConfig.NAVIGATION_SDK_API_KEY_CONFIGURED) {
            MapAssistInstructionBus.publishNavigationStatus(
                "Navigation SDK API key missing. Add MAPASSIST_NAV_API_KEY to gradle.properties or %USERPROFILE%\\.gradle\\gradle.properties.",
            )
            return
        }
        if (!hasLocationPermission()) {
            MapAssistInstructionBus.publishNavigationStatus("Grant fine location before initializing Navigation SDK.")
            return
        }
        if (navigator != null) {
            MapAssistInstructionBus.publishNavigationStatus("Navigator already initialized.")
            return
        }

        MapAssistInstructionBus.publishNavigationStatus("Initializing Navigation SDK...")
        NavigationApi.getNavigator(
            this,
            object : NavigationApi.NavigatorListener {
                override fun onNavigatorReady(readyNavigator: Navigator) {
                    navigator = readyNavigator
                    MapAssistInstructionBus.publishNavigationStatus("Navigator ready.")
                    registerTurnByTurnFeed()
                }

                override fun onError(@NavigationApi.ErrorCode errorCode: Int) {
                    MapAssistInstructionBus.publishNavigationStatus("Navigation SDK init failed: $errorCode")
                }
            },
        )
    }

    private fun registerTurnByTurnFeed() {
        val activeNavigator = navigator
        if (activeNavigator == null) {
            MapAssistInstructionBus.publishNavigationStatus("Initialize the Navigation SDK first.")
            return
        }
        if (navFeedRegistered) {
            MapAssistInstructionBus.publishNavigationStatus("Turn-by-turn feed already registered.")
            return
        }

        val registered = activeNavigator.registerServiceForNavUpdates(
            packageName,
            MapAssistNavInfoReceivingService::class.java.name,
            PREVIEW_STEPS,
        )
        navFeedRegistered = registered
        MapAssistInstructionBus.publishNavigationStatus(
            if (registered) {
                "Turn-by-turn feed registered."
            } else {
                "Turn-by-turn feed registration failed."
            },
        )
    }

    private fun startRouteFromInputs() {
        val activeNavigator = navigator
        if (activeNavigator == null) {
            MapAssistInstructionBus.publishNavigationStatus("Initialize the Navigation SDK first.")
            return
        }
        if (!navFeedRegistered) {
            registerTurnByTurnFeed()
        }

        val latitude = binding.destinationLatitudeInput.text?.toString()?.toDoubleOrNull()
        val longitude = binding.destinationLongitudeInput.text?.toString()?.toDoubleOrNull()
        val title = binding.destinationLabelInput.text?.toString().orEmpty().trim()
        if (latitude == null || longitude == null) {
            MapAssistInstructionBus.publishNavigationStatus("Enter a valid destination latitude and longitude.")
            return
        }

        val waypointBuilder = Waypoint.builder()
            .setLatLng(latitude, longitude)
        if (title.isNotBlank()) {
            waypointBuilder.setTitle(title)
        }
        val waypoint = waypointBuilder.build()
        val routingOptions = RoutingOptions()
        val pendingRoute = activeNavigator.setDestination(waypoint, routingOptions)
        MapAssistInstructionBus.publishNavigationStatus("Computing route...")

        pendingRoute.setOnResultListener(
            object : ListenableResultFuture.OnResultListener<Navigator.RouteStatus> {
                override fun onResult(code: Navigator.RouteStatus) {
                    when (code) {
                        Navigator.RouteStatus.OK -> {
                            if (BuildConfig.DEBUG && binding.simulateRouteCheckbox.isChecked) {
                                activeNavigator.getSimulator().simulateLocationsAlongExistingRoute(
                                    SimulationOptions().speedMultiplier(5f),
                                )
                            }
                            activeNavigator.startGuidance()
                            MapAssistInstructionBus.publishNavigationStatus("Navigation started.")
                        }
                        Navigator.RouteStatus.NO_ROUTE_FOUND -> {
                            MapAssistInstructionBus.publishNavigationStatus("No route found.")
                        }
                        Navigator.RouteStatus.NETWORK_ERROR -> {
                            MapAssistInstructionBus.publishNavigationStatus("Route request failed: network error.")
                        }
                        Navigator.RouteStatus.ROUTE_CANCELED -> {
                            MapAssistInstructionBus.publishNavigationStatus("Route request canceled.")
                        }
                        else -> {
                            MapAssistInstructionBus.publishNavigationStatus("Route request failed: $code")
                        }
                    }
                }
            },
        )
    }

    private fun stopGuidance() {
        val activeNavigator = navigator
        if (activeNavigator == null) {
            return
        }
        activeNavigator.stopGuidance()
        MapAssistInstructionBus.publishNavigationStatus("Navigation stopped.")
    }

    private fun renderConfigState() {
        val apiKeyState = if (BuildConfig.NAVIGATION_SDK_API_KEY_CONFIGURED) {
            "configured"
        } else {
            "missing"
        }
        val permissionState = if (hasLocationPermission()) "granted" else "missing"
        binding.sdkConfigText.text = getString(R.string.navigation_config_value, apiKeyState, permissionState)
    }

    private fun renderBleState(detailOverride: String? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { renderBleState(detailOverride) }
            return
        }
        val detail = detailOverride ?: when {
            !mercuryBleManager.hasPermissions() -> "BLE permissions missing."
            !mercuryBleManager.isBluetoothEnabled() -> "Bluetooth disabled."
            mercuryBleManager.isConnected() -> "BLE connected."
            else -> "BLE ready."
        }
        binding.bleStatusText.text = detail
    }

    private fun appendBleLog(message: String) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            runOnUiThread { appendBleLog(message) }
            return
        }
        val existing = binding.bleLogText.text?.toString().orEmpty()
        val updated = buildString {
            if (existing.isNotBlank() && existing != getString(R.string.ble_log_placeholder)) {
                append(existing)
                append("\n\n")
            }
            append(message)
        }.takeLast(7000)
        binding.bleLogText.text = updated
    }

    private fun connectBle(): Boolean {
        if (!mercuryBleManager.hasPermissions()) {
            appendBleLog("BLE permissions missing.")
            blePermissionLauncher.launch(MercuryBleManager.REQUIRED_PERMISSIONS)
            return false
        }
        val started = mercuryBleManager.connectPreferred()
        if (!started) {
            appendBleLog("BLE connect did not start.")
        }
        return started
    }

    private fun startProbeFlow(includeNav: Boolean) {
        if (mercuryBleManager.isConnected()) {
            runMercuryProbeSequence(includeNav)
            return
        }
        pendingBleProbeOnConnect = true
        if (includeNav) {
            intent.putExtra(EXTRA_INCLUDE_NAV_PROBE, true)
        }
        connectBle()
    }

    private fun runMercuryProbeSequence(includeNav: Boolean = intent.getBooleanExtra(EXTRA_INCLUDE_NAV_PROBE, false)) {
        appendBleLog("Running Mercury probe sequence${if (includeNav) " + nav" else ""}.")
        mercuryBleManager.requestBluetoothState()
        window.decorView.postDelayed({ mercuryBleManager.probeCameraConfig() }, 300L)
        window.decorView.postDelayed({ mercuryBleManager.probeGeneralStatus() }, 600L)
        window.decorView.postDelayed({ mercuryBleManager.probeServiceData() }, 900L)
        if (includeNav) {
            window.decorView.postDelayed({ mercuryBleManager.probeNav() }, 1200L)
        }
    }

    private fun handleAutomationIntent() {
        when (intent?.getStringExtra(EXTRA_AUTOMATION_ACTION)) {
            ACTION_BLE_CONNECT_ONLY -> {
                intent?.removeExtra(EXTRA_AUTOMATION_ACTION)
                connectBle()
            }
            ACTION_BLE_NAV_SAMPLE -> {
                intent?.removeExtra(EXTRA_AUTOMATION_ACTION)
                NavBleClientBridge.publish(
                    NavInstruction(
                        distanceText = "450 ft",
                        primaryText = "Turn right onto Maple Ave",
                        secondaryText = "Toward downtown",
                        maneuver = Maneuver.RIGHT,
                        source = "ble-sample",
                    ),
                )
            }
            ACTION_BLE_NAV_IDLE -> {
                intent?.removeExtra(EXTRA_AUTOMATION_ACTION)
                NavBleClientBridge.publishSessionState(NavSessionState.NAV_IDLE)
            }
            ACTION_BLE_PROBE -> {
                intent?.removeExtra(EXTRA_AUTOMATION_ACTION)
                startProbeFlow(includeNav = false)
            }
            ACTION_BLE_PROBE_NAV -> {
                intent?.putExtra(EXTRA_INCLUDE_NAV_PROBE, true)
                intent?.removeExtra(EXTRA_AUTOMATION_ACTION)
                startProbeFlow(includeNav = true)
            }
        }
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val PREVIEW_STEPS = 2
        private const val EXTRA_AUTOMATION_ACTION = "automation_action"
        private const val EXTRA_INCLUDE_NAV_PROBE = "include_nav_probe"
        private const val ACTION_BLE_CONNECT_ONLY = "ble-connect-only"
        private const val ACTION_BLE_NAV_SAMPLE = "ble-nav-sample"
        private const val ACTION_BLE_NAV_IDLE = "ble-nav-idle"
        private const val ACTION_BLE_PROBE = "ble-probe"
        private const val ACTION_BLE_PROBE_NAV = "ble-probe-nav"
    }
}
