package xyz.draumaz.workout

import android.content.Context
import xyz.draumaz.workout.shared.R

// Keep wire keys stable when the phone and watch use different languages.
fun Context.workoutLabel(type: String): String {
    val label = when (type) {
        "Workout" -> R.string.type_workout
        "Running" -> R.string.type_running
        "Walking" -> R.string.type_walking
        "Cycling" -> R.string.type_cycling
        "Strength" -> R.string.type_strength
        "Aerobics" -> R.string.type_aerobics
        "Swimming", "Плавание" -> R.string.type_swimming
        "Yoga", "Йога" -> R.string.type_yoga
        else -> return type
    }
    return getString(label)
}

fun Context.watchStatus(status: String): String = getString(when (status) {
    "Ready for Fitbit" -> R.string.watch_ready
    "Mirroring workout" -> R.string.watch_mirroring
    "Checking connection…" -> R.string.watch_checking
    "Waiting for the watch app…" -> R.string.watch_waiting
    "Watch unreachable" -> R.string.watch_unreachable
    "No watch connected" -> R.string.watch_disconnected
    "Connected" -> R.string.watch_connected
    else -> R.string.watch_enable
})
