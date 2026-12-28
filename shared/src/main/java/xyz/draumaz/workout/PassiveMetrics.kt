package xyz.draumaz.workout

import kotlin.math.roundToInt

enum class Metric { HEART_RATE, STEPS, DISTANCE, CALORIES }
data class WatchSample(val value: Int, val at: Long)

// All input times are elapsed milliseconds since watch boot. Convert to wall time
// only at the transport boundary so a delayed batch never looks freshly sampled.
class PassiveMetrics(private var since: Long) {
    private val latest = mutableMapOf<Metric, WatchSample>()
    private val totals = mutableMapOf<Metric, Double>()
    val distanceTime get() = latest[Metric.DISTANCE]?.at
    private var lastCalories: Double? = null
    private var calorieTime = -1L

    fun resume(at: Long) {
        since = at
        lastCalories = null
        latest.remove(Metric.HEART_RATE)
    }

    fun heartRate(at: Long, bpm: Double) {
        if (at < since || bpm !in 20.0..250.0 || at <= (latest[Metric.HEART_RATE]?.at ?: -1)) return
        latest[Metric.HEART_RATE] = WatchSample(bpm.roundToInt(), at)
    }

    fun interval(metric: Metric, start: Long, end: Long, delta: Double) {
        require(metric == Metric.STEPS || metric == Metric.DISTANCE)
        // Reject overlapping intervals, including those straddling a start or resume.
        if (start < since || end <= start || start < (latest[metric]?.at ?: since)) return
        accumulate(metric, end, delta)
    }

    fun dailyCalories(end: Long, total: Double) {
        if (end < since || end <= calorieTime || !total.isFinite() || total < 0) return
        val previous = lastCalories
        calorieTime = end
        lastCalories = total
        // The first observation and midnight resets establish new baselines.
        if (previous != null && total >= previous) accumulate(Metric.CALORIES, end, total - previous)
    }

    private fun accumulate(metric: Metric, end: Long, delta: Double) {
        if (!delta.isFinite() || delta < 0) return
        val total = (totals[metric] ?: 0.0) + delta
        if (total > Int.MAX_VALUE) return
        totals[metric] = total
        latest[metric] = WatchSample(total.roundToInt(), end)
    }

    fun snapshot(now: Long, uptime: Long): Map<Metric, WatchSample> =
        latest.filter { (kind, point) ->
            // A pulse expires. Totals remain valid until the session ends.
            point.at <= uptime && (kind != Metric.HEART_RATE || uptime - point.at <= STALE)
        }.mapValues { (_, point) ->
            point.copy(at = now - (uptime - point.at))
        }
}
