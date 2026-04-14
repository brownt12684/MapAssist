package com.mapassist.glasses.helper

import android.os.Bundle
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.WindowManager
import android.widget.ImageView
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.mapassist.shared.NavInstruction

class HelperDisplayActivity : AppCompatActivity() {

    private lateinit var leftManeuverIcon: ImageView
    private lateinit var rightManeuverIcon: ImageView
    private lateinit var leftDistanceText: TextView
    private lateinit var rightDistanceText: TextView
    private lateinit var leftInstructionText: TextView
    private lateinit var rightInstructionText: TextView
    private lateinit var leftSecondaryText: TextView
    private lateinit var rightSecondaryText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        window.clearFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
        window.setDimAmount(0f)
        window.setFormat(PixelFormat.OPAQUE)
        window.setBackgroundDrawable(ColorDrawable(Color.BLACK))
        super.onCreate(savedInstanceState)
        setContentView(R.layout.nav_overlay)
        window.decorView.setBackgroundColor(Color.BLACK)
        bindViews()
        hideSystemChrome()
        HelperDisplayCoordinator.register(this)
        HelperDisplayCoordinator.lastInstruction?.let(::render)
    }

    override fun onNewIntent(intent: android.content.Intent?) {
        super.onNewIntent(intent)
        hideSystemChrome()
        HelperDisplayCoordinator.lastInstruction?.let(::render)
    }

    override fun onDestroy() {
        HelperDisplayCoordinator.unregister(this)
        super.onDestroy()
    }

    fun render(instruction: NavInstruction) {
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

    private fun bindViews() {
        leftManeuverIcon = findViewById(R.id.leftManeuverIcon)
        rightManeuverIcon = findViewById(R.id.rightManeuverIcon)
        leftDistanceText = findViewById(R.id.leftDistanceText)
        rightDistanceText = findViewById(R.id.rightDistanceText)
        leftInstructionText = findViewById(R.id.leftInstructionText)
        rightInstructionText = findViewById(R.id.rightInstructionText)
        leftSecondaryText = findViewById(R.id.leftSecondaryText)
        rightSecondaryText = findViewById(R.id.rightSecondaryText)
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
}
