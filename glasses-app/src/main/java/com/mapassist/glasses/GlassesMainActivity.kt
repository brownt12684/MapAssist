package com.mapassist.glasses

import android.os.Bundle
import android.util.Log
import android.view.View
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ffalcon.mercury.android.sdk.api.MobileState
import com.ffalcon.mercury.android.sdk.core.make3DEffectForSide
import com.ffalcon.mercury.android.sdk.focus.reqFocus
import com.ffalcon.mercury.android.sdk.touch.TempleAction
import com.ffalcon.mercury.android.sdk.ui.activity.BaseMirrorActivity
import com.ffalcon.mercury.android.sdk.ui.util.FixPosFocusTracker
import com.ffalcon.mercury.android.sdk.ui.util.FocusHolder
import com.ffalcon.mercury.android.sdk.ui.util.FocusInfo
import com.ffalconxr.mercury.ipc.Launcher
import com.ffalconxr.mercury.ipc.helpers.GPSIPCHelper
import com.mapassist.glasses.databinding.ActivityGlassesMainBinding
import com.mapassist.glasses.transport.GlassesBootstrapLoader
import com.mapassist.glasses.transport.NavTcpClient
import com.mapassist.shared.Maneuver
import com.mapassist.shared.NavInstruction
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import org.json.JSONObject

class GlassesMainActivity : BaseMirrorActivity<ActivityGlassesMainBinding>() {

    companion object {
        private const val TAG = "MapAssistProbe"
        private const val EXTRA_AUTOMATION_ACTION = "automation_action"
        private const val ACTION_REGISTER_GPS = "register-gps"
        private const val ACTION_CLEAR_LOG = "clear-log"
    }

    private lateinit var launcher: Launcher
    private lateinit var tcpClient: NavTcpClient
    private var focusTracker: FixPosFocusTracker? = null

    private val responseListener = Launcher.OnResponseListener { response ->
        val raw = response?.data ?: return@OnResponseListener
        Log.d(TAG, "IPC payload: $raw")
        runOnUiThread {
            appendLog(raw)
            updateLastPayloadSummary(raw)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        tcpClient = NavTcpClient(::handleInstruction)
        launcher = Launcher.getInstance(applicationContext)
        launcher.enableLog()
        launcher.addOnResponseListener(responseListener)

        bindButtons()
        initFocusTargets()
        observeTempleActions()
        mBindingPair.updateView {
            titleText.text = "MapAssist Nav Display"
        }

        MobileState.isMobileConnected()
            .onEach { connected ->
                mBindingPair.updateView {
                    connectionText.text = if (connected) {
                        "Phone link: connected"
                    } else {
                        "Phone link: disconnected"
                    }
                }
            }
            .launchIn(lifecycleScope)

        tcpClient.status
            .onEach { status ->
                mBindingPair.updateView {
                    tcpStatusText.text = "TCP: $status"
                }
                appendLog("TCP $status")
            }
            .launchIn(lifecycleScope)

        appendLog("IPC probe ready")
        startTcpClient()
        handleAutomationIntent()
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutomationIntent()
    }

    override fun onDestroy() {
        runCatching { tcpClient.close() }
        runCatching { launcher.removeOnResponseListener(responseListener) }
        runCatching { launcher.disConnect() }
        super.onDestroy()
    }

    private fun bindButtons() {
        mBindingPair.updateView {
            registerGpsButton.setOnClickListener { performRegisterGps() }
            unregisterGpsButton.setOnClickListener { performUnregisterGps() }
            clearLogButton.setOnClickListener { clearLog() }
        }
    }

    private fun initFocusTargets() {
        val focusHolder = FocusHolder()

        mBindingPair.setLeft {
            focusHolder.addFocusTarget(
                FocusInfo(
                    registerGpsButton,
                    eventHandler = { if (it is TempleAction.Click) performRegisterGps() },
                    focusChangeHandler = { hasFocus -> updateFocusState(hasFocus, registerGpsButton, true) }
                )
            )
            focusHolder.addFocusTarget(
                FocusInfo(
                    unregisterGpsButton,
                    eventHandler = { if (it is TempleAction.Click) performUnregisterGps() },
                    focusChangeHandler = { hasFocus -> updateFocusState(hasFocus, unregisterGpsButton, true) }
                )
            )
            focusHolder.addFocusTarget(
                FocusInfo(
                    clearLogButton,
                    eventHandler = { if (it is TempleAction.Click) clearLog() },
                    focusChangeHandler = { hasFocus -> updateFocusState(hasFocus, clearLogButton, true) }
                )
            )
            focusHolder.currentFocus(registerGpsButton)
        }

        focusTracker = FixPosFocusTracker(focusHolder).apply {
            focusObj.reqFocus()
        }
    }

    private fun observeTempleActions() {
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                templeActionViewModel.state.collect { action ->
                    when (action) {
                        is TempleAction.DoubleClick -> finish()
                        else -> focusTracker?.handleFocusTargetEvent(action)
                    }
                }
            }
        }
    }

    private fun updateFocusState(hasFocus: Boolean, view: View, isLeft: Boolean) {
        mBindingPair.updateView {
            val tint = if (hasFocus) {
                getColor(com.ffalcon.mercury.android.sdk.R.color.color_rayneo_theme_0)
            } else {
                0xFFB784F4.toInt()
            }
            view.setBackgroundColor(tint)
            make3DEffectForSide(view, isLeft, hasFocus)
        }
    }

    private fun handleAutomationIntent() {
        when (intent?.getStringExtra(EXTRA_AUTOMATION_ACTION)) {
            ACTION_REGISTER_GPS -> {
                appendLog("AUTOMATION $ACTION_REGISTER_GPS")
                performRegisterGps()
                intent?.removeExtra(EXTRA_AUTOMATION_ACTION)
            }
            ACTION_CLEAR_LOG -> {
                appendLog("AUTOMATION $ACTION_CLEAR_LOG")
                clearLog()
                intent?.removeExtra(EXTRA_AUTOMATION_ACTION)
            }
        }
    }

    private fun performRegisterGps() {
        GPSIPCHelper.registerGPSInfo(this)
        appendLog("ACTION registerGPSInfo()")
    }

    private fun performUnregisterGps() {
        GPSIPCHelper.unRegisterGPSInfo(this)
        appendLog("ACTION unRegisterGPSInfo()")
    }

    private fun clearLog() {
        appendLog("ACTION clearLog()")
        mBindingPair.updateView {
            logText.text = ""
            summaryText.text = "Waiting for navigation"
            lastPayloadText.text = "Last payload: none"
            maneuverIcon.setImageResource(R.drawable.ic_maneuver_straight)
            maneuverIcon.rotation = 0f
            maneuverIcon.scaleX = 1f
            maneuverIcon.scaleY = 1f
        }
    }

    private fun startTcpClient() {
        appendLog("TCP init start")
        runCatching {
            val bootstrap = GlassesBootstrapLoader.load()
            if (bootstrap == null) {
                appendLog("TCP bootstrap missing")
                mBindingPair.updateView {
                    tcpStatusText.text = "TCP: bootstrap missing"
                }
                return
            }
            appendLog("TCP bootstrap ${bootstrap.host}:${bootstrap.port}")
            tcpClient.connect(bootstrap)
        }.onFailure {
            appendLog("TCP init failed: ${it.javaClass.simpleName}: ${it.message}")
        }
    }

    private fun handleInstruction(instruction: NavInstruction) {
        val summary = buildString {
            if (instruction.distanceText.isNotBlank()) {
                append(instruction.distanceText)
                append('\n')
            }
            append(instruction.primaryText)
            instruction.secondaryText?.takeIf { it.isNotBlank() }?.let {
                append("\n$it")
            }
        }
        runOnUiThread {
            mBindingPair.updateView {
                applyManeuverIcon(instruction.maneuver)
                summaryText.text = summary
            }
            appendLog("NAV $instruction")
        }
    }

    private fun applyManeuverIcon(maneuver: Maneuver) {
        val (resId, rotation) = when (maneuver) {
            Maneuver.STRAIGHT -> R.drawable.ic_maneuver_straight to 0f
            Maneuver.SLIGHT_LEFT -> R.drawable.ic_maneuver_straight to -25f
            Maneuver.KEEP_LEFT -> R.drawable.ic_maneuver_keep_left to 0f
            Maneuver.LEFT -> R.drawable.ic_maneuver_straight to -90f
            Maneuver.EXIT_LEFT -> R.drawable.ic_maneuver_exit_left to 0f
            Maneuver.RAMP_LEFT -> R.drawable.ic_maneuver_ramp_left to 0f
            Maneuver.SHARP_LEFT -> R.drawable.ic_maneuver_straight to -135f
            Maneuver.SLIGHT_RIGHT -> R.drawable.ic_maneuver_straight to 25f
            Maneuver.KEEP_RIGHT -> R.drawable.ic_maneuver_keep_right to 0f
            Maneuver.RIGHT -> R.drawable.ic_maneuver_straight to 90f
            Maneuver.EXIT_RIGHT -> R.drawable.ic_maneuver_exit_right to 0f
            Maneuver.RAMP_RIGHT -> R.drawable.ic_maneuver_ramp_right to 0f
            Maneuver.SHARP_RIGHT -> R.drawable.ic_maneuver_straight to 135f
            Maneuver.UTURN_LEFT -> R.drawable.ic_maneuver_uturn to 0f
            Maneuver.UTURN_RIGHT -> R.drawable.ic_maneuver_uturn to 180f
            Maneuver.ROUNDABOUT -> R.drawable.ic_maneuver_roundabout to 0f
            Maneuver.ARRIVE -> R.drawable.ic_maneuver_arrive to 0f
            Maneuver.UNKNOWN -> R.drawable.ic_maneuver_straight to 0f
        }
        mBindingPair.updateView {
            maneuverIcon.setImageResource(resId)
            maneuverIcon.rotation = rotation
            maneuverIcon.scaleX = 1f
            maneuverIcon.scaleY = 1f
        }
    }

    private fun updateLastPayloadSummary(raw: String) {
        val summary = runCatching {
            val json = JSONObject(raw)
            val datatype = json.optString("datatype").ifBlank { "none" }
            val keys = json.keys().asSequence().take(6).joinToString(", ")
            "Last payload: datatype=$datatype keys=$keys"
        }.getOrElse {
            "Last payload: non-JSON ${raw.take(80)}"
        }
        mBindingPair.updateView {
            lastPayloadText.text = summary
        }
    }

    private fun appendLog(message: String) {
        Log.d(TAG, message)
        val existing = mBindingPair.left.logText.text?.toString().orEmpty()
        val updated = buildString {
            if (existing.isNotBlank()) {
                append(existing)
                append("\n\n")
            }
            append(message)
        }.takeLast(6000)

        mBindingPair.updateView {
            logText.text = updated
        }
    }
}
