package com.mapassist.glasses

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import android.util.Log
import com.mapassist.shared.NavInstruction

class NavOverlayController(context: Context) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayView: View by lazy {
        LayoutInflater.from(appContext).inflate(R.layout.nav_overlay, null, false)
    }
    private val maneuverIcon: ImageView by lazy { overlayView.findViewById(R.id.overlayManeuverIcon) }
    private val distanceText: TextView by lazy { overlayView.findViewById(R.id.overlayDistanceText) }
    private val instructionText: TextView by lazy { overlayView.findViewById(R.id.overlayInstructionText) }
    private val secondaryText: TextView by lazy { overlayView.findViewById(R.id.overlaySecondaryText) }
    private var attached = false

    fun canShow(): Boolean = Settings.canDrawOverlays(appContext)

    fun show(instruction: NavInstruction?) {
        mainHandler.post {
            if (!attached) {
                runCatching {
                    windowManager.addView(overlayView, buildLayoutParams())
                    attached = true
                    Log.d(TAG, "Overlay attached; settingsCanDraw=${canShow()}")
                }.onFailure {
                    Log.w(TAG, "Overlay attach failed; settingsCanDraw=${canShow()}", it)
                    return@post
                }
            }
            instruction?.let(::updateInternal)
        }
    }

    fun update(instruction: NavInstruction) {
        mainHandler.post { updateInternal(instruction) }
    }

    private fun updateInternal(instruction: NavInstruction) {
        if (!attached) return
        ManeuverIconMapper.applyTo(maneuverIcon, instruction.maneuver)
        distanceText.text = instruction.distanceText.ifBlank { "Next" }
        instructionText.text = instruction.primaryText
        secondaryText.text = instruction.secondaryText.orEmpty()
        secondaryText.visibility = if (instruction.secondaryText.isNullOrBlank()) View.GONE else View.VISIBLE
    }

    fun hide() {
        mainHandler.post {
            if (!attached) return@post
            runCatching { windowManager.removeView(overlayView) }
            attached = false
            Log.d(TAG, "Overlay removed")
        }
    }

    private fun buildLayoutParams(): WindowManager.LayoutParams {
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }
        return WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            overlayType,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
        }
    }

    companion object {
        private const val TAG = "MapAssistOverlay"
    }
}
