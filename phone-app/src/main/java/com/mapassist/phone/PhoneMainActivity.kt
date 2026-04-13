package com.mapassist.phone

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.provider.Settings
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
import com.mapassist.phone.databinding.ActivityPhoneMainBinding
import com.mapassist.phone.mock.MockLocationRouteService
import com.mapassist.phone.navigation.MapAssistNavInfoReceivingService
import com.mapassist.phone.notification.MapAssistInstructionBus
import com.mapassist.phone.transport.NavTcpServer
import com.mapassist.phone.transport.PhoneNetworkInfo
import kotlinx.coroutines.launch

class PhoneMainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPhoneMainBinding
    private var navigator: Navigator? = null
    private var navFeedRegistered = false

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

        NavTcpServer.start()
        binding.serverStatusText.text = buildServerMessage()

        binding.openNotificationAccessButton.setOnClickListener {
            startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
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
            NavTcpServer.status.collect { status ->
                binding.serverStatusText.text = buildServerMessage(status)
            }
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
        if (hasLocationPermission() && BuildConfig.NAVIGATION_SDK_API_KEY_CONFIGURED) {
            initializeNavigationSdk()
        }
    }

    override fun onDestroy() {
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

    private fun buildServerMessage(status: String = "Waiting"): String {
        val ip = PhoneNetworkInfo.getLocalIpAddress(this) ?: "unknown"
        return "Phone server: $ip:${NavTcpServer.DEFAULT_PORT}\n$status"
    }

    private fun hasLocationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.ACCESS_FINE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
    }

    companion object {
        private const val PREVIEW_STEPS = 2
    }
}
