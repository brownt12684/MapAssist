package com.mapassist.glasses.helper

import android.widget.ImageView
import com.mapassist.shared.Maneuver

object HelperManeuverIconMapper {
    fun applyTo(imageView: ImageView, maneuver: Maneuver) {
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
        imageView.setImageResource(resId)
        imageView.rotation = rotation
        imageView.scaleX = 1f
        imageView.scaleY = 1f
        imageView.alpha = 0.84f
    }
}
