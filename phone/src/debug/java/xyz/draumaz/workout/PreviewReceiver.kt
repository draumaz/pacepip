package xyz.draumaz.workout

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/** Exercise the system notification path from adb even without a paired watch. */
class PreviewReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (Phone.workout.value?.demo == false) return
        val now = System.currentTimeMillis()
        val sample = if (intent.getBooleanExtra("passive", false)) {
            // One synthetic batch. Let the readings expire while the clock keeps moving.
            val batch = PassiveMetrics(0).apply {
                heartRate(119_000, 114.0)
                interval(Metric.DISTANCE, 0, 120_000, 180.0)
                interval(Metric.STEPS, 0, 120_000, 228.0)
                dailyCalories(0, 800.0)
                dailyCalories(120_000, 810.0)
            }
            Workout(type = "Walking", at = now, elapsed = 120_000, demo = true,
                passive = batch.snapshot(now, 120_000), expected = Metric.entries.toSet())
        } else if (intent.getBooleanExtra("timer", false)) {
            Workout(type = "Aerobics", at = now, elapsed = 4321000, demo = true)
        } else if (intent.getBooleanExtra("compact", false)) {
            Workout(type = "Walking", at = now, demo = true)
        } else Workout.demo(now)
        when {
            intent.getBooleanExtra("complete", false) -> {
                val current = Phone.workout.value ?: sample
                Phone.receive(context, current.completed(now), "debug")
            }
            intent.getBooleanExtra("live", false) -> Phone.receive(context, sample, "debug")
            else -> context.notifyWorkout(sample, preview = true)
        }
    }
}
