package com.mapassist.glasses

import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.WindowManager
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mapassist.glasses.databinding.ActivityGlassesMainBinding
import com.mapassist.shared.NavBridge
import com.mapassist.shared.NavControlProtocol
import com.mapassist.shared.Maneuver
import com.mapassist.shared.NavInstruction
import com.mapassist.shared.NavSessionState

class GlassesMainActivity : AppCompatActivity() {

    companion object {
        private const val TAG = "MapAssistProbe"
        private const val SHOW_DEBUG_UI = false
    }

    private lateinit var binding: ActivityGlassesMainBinding
    private var hasSeenActiveSession = false

    override fun onCreate(savedInstanceState: Bundle?) {
        Log.d(TAG, "onCreate")
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            window.setBackgroundBlurRadius(0)
        }
        super.onCreate(savedInstanceState)
        binding = ActivityGlassesMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        hideSystemChrome()
        bindUi()
        applyIntent(intent)
        syncFromPersistedState()
        GlassesDisplayCoordinator.register(this)
    }

    override fun onStart() {
        super.onStart()
        Log.d(TAG, "onStart")
        NavSessionCoordinator.setActivityVisible(true)
        syncFromPersistedState()
    }

    override fun onResume() {
        super.onResume()
        Log.d(TAG, "onResume")
        hideSystemChrome()
        syncFromPersistedState()
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        setIntent(intent)
        hideSystemChrome()
        applyIntent(intent)
        syncFromPersistedState()
    }

    override fun onPause() {
        Log.d(TAG, "onPause")
        super.onPause()
    }

    override fun onStop() {
        Log.d(TAG, "onStop")
        NavSessionCoordinator.setActivityVisible(false)
        super.onStop()
    }

    override fun onDestroy() {
        Log.d(TAG, "onDestroy")
        GlassesDisplayCoordinator.unregister(this)
        super.onDestroy()
    }

    private fun bindUi() {
        binding.debugPanel.visibility = if (SHOW_DEBUG_UI) View.VISIBLE else View.GONE
    }

    private fun hideSystemChrome() {
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        @Suppress("DEPRECATION")
        window.decorView.systemUiVisibility =
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
    }

    fun syncFromPersistedState() {
        NavStateStore.loadInstruction(this)?.let(::handleInstruction)
        val state = NavStateStore.loadSessionState(this)
        NavSessionCoordinator.updateSessionState(state)
        if (state == NavSessionState.NAV_ACTIVE) {
            hasSeenActiveSession = true
        }
        if (state == NavSessionState.NAV_IDLE && hasSeenActiveSession) {
            finish()
        }
    }

    private fun handleInstruction(instruction: NavInstruction) {
        applyManeuverIcon(instruction.maneuver)
        val distance = instruction.distanceText.ifBlank { "Next" }
        val secondary = instruction.secondaryText.orEmpty()
        val secondaryVisibility =
            if (instruction.secondaryText.isNullOrBlank()) View.GONE else View.VISIBLE
        listOf(binding.leftDistanceText, binding.rightDistanceText).forEach { it.text = distance }
        listOf(binding.leftInstructionText, binding.rightInstructionText).forEach {
            it.text = instruction.primaryText
        }
        listOf(binding.leftSecondaryText, binding.rightSecondaryText).forEach {
            it.text = secondary
            it.visibility = secondaryVisibility
        }
        Log.d(TAG, "NAV $instruction")
    }

    private fun applyIntent(intent: android.content.Intent?) {
        intent ?: return
        when (intent.action) {
            NavBridge.ACTION_NAV_INSTRUCTION_UPDATED -> {
                val json = intent.getStringExtra(NavBridge.EXTRA_NAV_INSTRUCTION_JSON) ?: return
                val instruction = NavControlProtocol.decodeInstruction(json) ?: return
                NavStateStore.saveInstruction(this, instruction)
                NavStateStore.saveSessionState(this, NavSessionState.NAV_ACTIVE)
                NavSessionCoordinator.updateSessionState(NavSessionState.NAV_ACTIVE)
                NavSessionCoordinator.updateInstruction(instruction)
            }

            NavBridge.ACTION_NAV_SESSION_CHANGED -> {
                val stateName = intent.getStringExtra(NavBridge.EXTRA_SESSION_STATE) ?: return
                val state = runCatching { NavSessionState.valueOf(stateName) }.getOrNull() ?: return
                NavStateStore.saveSessionState(this, state)
                NavSessionCoordinator.updateSessionState(state)
            }
        }
    }

    private fun applyManeuverIcon(maneuver: Maneuver) {
        ManeuverIconMapper.applyTo(binding.leftManeuverIcon, maneuver)
        ManeuverIconMapper.applyTo(binding.rightManeuverIcon, maneuver)
    }
}
