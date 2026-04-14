package com.mapassist.glasses.helper

import android.content.Context
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import com.mapassist.shared.NavInstruction

class HelperOverlayController(context: Context) {
    private val appContext = context.applicationContext
    private val windowManager = appContext.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())
    private val overlayView: View by lazy {
        LayoutInflater.from(appContext).inflate(R.layout.nav_overlay, null, false)
    }
    private val leftManeuverIcon: ImageView by lazy { overlayView.findViewById(R.id.leftManeuverIcon) }
    private val rightManeuverIcon: ImageView by lazy { overlayView.findViewById(R.id.rightManeuverIcon) }
    private val leftDistanceText: TextView by lazy { overlayView.findViewById(R.id.leftDistanceText) }
    private val rightDistanceText: TextView by lazy { overlayView.findViewById(R.id.rightDistanceText) }
    private val leftInstructionText: TextView by lazy { overlayView.findViewById(R.id.leftInstructionText) }
    private val rightInstructionText: TextView by lazy { overlayView.findViewById(R.id.rightInstructionText) }
    private val leftSecondaryText: TextView by lazy { overlayView.findViewById(R.id.leftSecondaryText) }
    private val rightSecondaryText: TextView by lazy { overlayView.findViewById(R.id.rightSecondaryText) }
    private var attached = false

    fun canShow(): Boolean = Settings.canDrawOverlays(appContext)

    fun show(instruction: NavInstruction) {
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
            updateInternal(instruction)
        }
    }

    fun hide() {
        mainHandler.post {
            if (!attached) return@post
            runCatching { windowManager.removeView(overlayView) }
            attached = false
            Log.d(TAG, "Overlay removed")
        }
    }

    private fun updateInternal(instruction: NavInstruction) {
        listOf(leftManeuverIcon, rightManeuverIcon).forEach { imageView ->
            HelperManeuverIconMapper.applyTo(imageView, instruction.maneuver)
        }
        listOf(leftDistanceText, rightDistanceText).forEach { textView ->
            textView.text = instruction.distanceText.ifBlank { "Next" }
        }
        listOf(leftInstructionText, rightInstructionText).forEach { textView ->
            textView.text = instruction.primaryText
        }
        listOf(leftSecondaryText, rightSecondaryText).forEach { textView ->
            textView.text = instruction.secondaryText.orEmpty()
            textView.visibility = if (instruction.secondaryText.isNullOrBlank()) View.GONE else View.VISIBLE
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
            PixelFormat.OPAQUE,
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL
            title = "MapAssistHelperOverlay"
            alpha = 1f
            dimAmount = 0f
        }
    }

    companion object {
        private const val TAG = "MapAssistOverlay"
    }
}
