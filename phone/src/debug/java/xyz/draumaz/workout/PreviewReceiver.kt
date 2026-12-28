package xyz.draumaz.workout

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Exercise the system notification path from adb even without a paired watch. */
class PreviewReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Phone.workout.value != null) return
        val now = System.currentTimeMillis()
        val sample = if (intent.getBooleanExtra("timer", false)) {
            Workout(type = "Aerobics", at = now, elapsed = 4321000, demo = true)
        } else if (intent.getBooleanExtra("compact", false)) {
            Workout(type = "Walking", at = now, demo = true)
        } else Workout.demo(now)
        context.notifyWorkout(sample, preview = true)
    }
}
