package com.mapassist.glasses

import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.core.view.isVisible
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.ffalcon.mercury.android.sdk.core.make3DEffectForSide
import com.ffalcon.mercury.android.sdk.focus.reqFocus
import com.ffalcon.mercury.android.sdk.touch.TempleAction
import com.ffalcon.mercury.android.sdk.ui.activity.BaseMirrorActivity
import com.ffalcon.mercury.android.sdk.ui.util.FixPosFocusTracker
import com.ffalcon.mercury.android.sdk.ui.util.FocusHolder
import com.ffalcon.mercury.android.sdk.ui.util.FocusInfo
import com.mapassist.glasses.databinding.ActivityGlassesMainBinding
import com.mapassist.glasses.transport.NavBleServer
import com.mapassist.shared.Maneuver
import com.mapassist.shared.NavInstruction
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch

class GlassesMainActivity : BaseMirrorActivity<ActivityGlassesMainBinding>() {

    companion object {
        private const val TAG = "MapAssistProbe"
        private const val SHOW_DEBUG_UI = false
        private const val EXTRA_AUTOMATION_ACTION = "automation_action"
        private const val ACTION_REGISTER_GPS = "register-gps"
        private const val ACTION_CLEAR_LOG = "clear-log"
    }

    private lateinit var bleServer: NavBleServer
    private var focusTracker: FixPosFocusTracker? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            window.setBackgroundBlurRadius(0)
        }
        super.onCreate(savedInstanceState)

        bleServer = NavBleServer(
            this,
            object : NavBleServer.Listener {
                override fun onStatus(message: String) {
                    appendLog(message)
                }

                override fun onInstruction(instruction: NavInstruction) {
                    handleInstruction(instruction)
                }
            },
        )

        bindButtons()

        if (SHOW_DEBUG_UI) {
            initializeDebugFeatures()
            initFocusTargets()
            observeTempleActions()
        }

        appendLog("IPC probe ready")
        bleServer.start()
        handleAutomationIntent()
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleAutomationIntent()
    }

    override fun onDestroy() {
        runCatching { bleServer.stop() }
        super.onDestroy()
    }

    private fun bindButtons() {
        mBindingPair.updateView {
            debugPanel.visibility = if (SHOW_DEBUG_UI) View.VISIBLE else View.GONE
            registerGpsButton.setOnClickListener { performRegisterGps() }
            unregisterGpsButton.setOnClickListener { performUnregisterGps() }
            clearLogButton.setOnClickListener { clearLog() }
        }
    }

    private fun initializeDebugFeatures() {
        val launcher = com.ffalconxr.mercury.ipc.Launcher.getInstance(applicationContext)
        launcher.enableLog()
        launcher.addOnResponseListener { response ->
            val raw = response?.data ?: return@addOnResponseListener
            Log.d(TAG, "IPC payload: $raw")
            runOnUiThread {
                appendLog(raw)
                updateLastPayloadSummary(raw)
            }
        }

        com.ffalcon.mercury.android.sdk.api.MobileState.isMobileConnected()
            .onEach { connected ->
                appendLog(if (connected) "Phone link connected" else "Phone link disconnected")
            }
            .launchIn(lifecycleScope)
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
                0x3357B8FF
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
        if (!SHOW_DEBUG_UI) return
        com.ffalconxr.mercury.ipc.helpers.GPSIPCHelper.registerGPSInfo(this)
        appendLog("ACTION registerGPSInfo()")
    }

    private fun performUnregisterGps() {
        if (!SHOW_DEBUG_UI) return
        com.ffalconxr.mercury.ipc.helpers.GPSIPCHelper.unRegisterGPSInfo(this)
        appendLog("ACTION unRegisterGPSInfo()")
    }

    private fun clearLog() {
        appendLog("ACTION clearLog()")
        mBindingPair.updateView {
            logText.text = ""
            distanceText.text = "Waiting"
            instructionText.text = "Waiting for navigation"
            secondaryText.text = ""
            secondaryText.isVisible = false
            lastPayloadText.text = "Diagnostics active"
            maneuverIcon.setImageResource(R.drawable.ic_maneuver_straight)
            maneuverIcon.rotation = 0f
            maneuverIcon.scaleX = 1f
            maneuverIcon.scaleY = 1f
        }
    }

    private fun handleInstruction(instruction: NavInstruction) {
        runOnUiThread {
            mBindingPair.updateView {
                applyManeuverIcon(instruction.maneuver)
                distanceText.text = instruction.distanceText.ifBlank { "Next" }
                instructionText.text = instruction.primaryText
            secondaryText.text = instruction.secondaryText.orEmpty()
            secondaryText.visibility = if (instruction.secondaryText.isNullOrBlank()) View.GONE else View.VISIBLE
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
            maneuverIcon.alpha = 0.84f
        }
    }

    private fun updateLastPayloadSummary(raw: String) {
        if (!SHOW_DEBUG_UI) return
        val summary = runCatching {
            val json = org.json.JSONObject(raw)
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
        if (!SHOW_DEBUG_UI) return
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
