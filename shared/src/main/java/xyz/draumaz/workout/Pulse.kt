package xyz.draumaz.workout

import xyz.draumaz.workout.FitbitField.PULSE

/** Only Fitbit's own words can supply a zone. Never infer it from age or bpm. */
enum class PulseZone(private val labels: Regex) {
    LIGHT(Regex("""\b(light|low intensity|низкая нагрузка|л[её]гкая нагрузка)\b""")),
    MODERATE(Regex("""\b(moderate|умеренная нагрузка)\b""")),
    VIGOROUS(Regex("""\b(vigorous|высокая нагрузка|интенсивная нагрузка)\b""")),
    PEAK(Regex("""\b(peak|пиковая нагрузка)\b"""));

    companion object {
        fun from(labels: List<String>, pulse: Int?): PulseZone? {
            if (pulse == null) return null
            return labels.mapNotNull { label ->
                val text = label.lowercase()
                val zone = entries.singleOrNull { it.labels.containsMatchIn(text) }
                zone?.takeIf { FitbitMetrics.field(label) == (PULSE to pulse) }
            }.distinct().singleOrNull()
        }
    }
}

data class PulsePoint(val second: Int, val bpm: Int) {
    init {
        require(second >= 0 && bpm in 20..250)
    }
}

fun Workout.freshPulse(now: Long = at): WatchSample? {
    fun WatchSample.fresh() = value in 20..250 && now - at in -5000L..STALE
    return fitbit[PULSE]?.takeIf { it.fresh() }
        ?: bpm?.let { WatchSample(it, sampled) }?.takeIf { it.fresh() }
        ?: passive[Metric.HEART_RATE]?.takeIf { it.fresh() }
}

fun Workout.visibleZone(now: Long): PulseZone? = pulseZone?.takeIf {
    !paused && fitbit[PULSE]?.let { point -> now - point.at in -5000L..STALE } == true
}

/** Coalesce repeated heartbeats and progressively thin long workouts in memory.
 * No sensor subscriptions, timers or additional live packets are needed. */
class PulseTrace {
    private val points = ArrayList<PulsePoint>()
    private var session: String? = null
    private var sampledAt = Long.MIN_VALUE
    private var interval = 2

    fun clear() {
        points.clear()
        session = null
        sampledAt = Long.MIN_VALUE
        interval = 2
    }

    fun record(workout: Workout) {
        if (session != workout.id) {
            clear()
            session = workout.id
        }
        val time = workout.elapsed ?: return
        // A confirmed Fitbit duration can rewind a locally projected timer after
        // a missed pause. Future points would otherwise block new samples and
        // reappear as the corrected timer catches up.
        while (points.isNotEmpty() && points.last().second * 1000L > time) {
            points.removeAt(points.lastIndex)
        }
        if (workout.paused || workout.ended) return
        val point = workout.freshPulse() ?: return
        if (point.at <= sampledAt) return
        sampledAt = point.at
        val second = ((time - (workout.at - point.at).coerceAtLeast(0)).coerceAtLeast(0) / 1000).toInt()
        if (second < 0 || second - (points.lastOrNull()?.second ?: -interval) < interval) return
        if (points.size >= LIMIT) {
            for (i in points.lastIndex downTo 1 step 2) points.removeAt(i)
            interval *= 2
        }
        points.add(PulsePoint(second, point.value))
    }

    fun attach(workout: Workout): Workout {
        if (workout.id != session || points.isEmpty() || workout.trace.isNotEmpty()) return workout
        return workout.copy(trace = points.filter { it.second * 1000L <= (workout.elapsed ?: Long.MAX_VALUE) })
    }

    companion object {
        const val LIMIT = 360
    }
}
