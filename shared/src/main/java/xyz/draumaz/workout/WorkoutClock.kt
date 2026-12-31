package xyz.draumaz.workout

/**
 * The watch owns the clock. Use elapsedRealtime (including deep sleep) for durations,
 * and wall time only for dating the samples sent to the phone. A heartbeat reads
 * the anchor without moving it, even after a long gap or a wall clock adjustment.
 */
class WorkoutClock {
    private var session: String? = null
    private var anchor = 0L
    private var elapsed: Long? = null
    private var paused = false
    private var hasStopwatch = false
    private var correction: Long? = null

    /** Start a named launch provisionally until Fitbit's first advancing timer
     * replaces it. Thereafter a missed pause needs two consistent readings
     * before shortening a verified clock. */
    fun observeScreen(workout: Workout, realtime: Long, reading: Long?, estimated: Boolean = false): Workout {
        if (estimated) return observe(workout, realtime, stopwatch = null, fallback = reading)
        val projected = time(realtime)
        val behind = if (hasStopwatch && session == workout.id && !paused && !workout.paused &&
            projected != null && reading != null) projected - reading else 0L
        val previous = correction
        val priorTime = anchor
        val result = observe(workout, realtime, reading, null)
        if (behind > 2000L) {
            if (previous != null && realtime - priorTime in 250..5000 &&
                kotlin.math.abs(behind - previous) <= 1000) {
                elapsed = reading
                return result.copy(elapsed = reading)
            }
            correction = behind
        }
        return result
    }

    private fun time(realtime: Long): Long? = elapsed?.let {
        if (paused) it else it + (realtime - anchor).coerceAtLeast(0)
    }

    fun observe(
        workout: Workout,
        realtime: Long,
        stopwatch: Long?,
        fallback: Long?
    ): Workout {
        correction = null
        val same = session == workout.id
        val projected = if (same) time(realtime) else null
        // Notification post times and text can describe a refresh or a split.
        // Use them only to bootstrap the timer. A pause can legitimately arrive
        // late, so use Fitbit's exact frozen duration at that boundary.
        elapsed = when {
            projected == null -> stopwatch ?: fallback
            stopwatch == null -> projected
            !hasStopwatch || workout.paused || paused -> stopwatch
            else -> maxOf(projected, stopwatch)
        }
        hasStopwatch = stopwatch != null || (same && hasStopwatch)
        session = workout.id
        anchor = realtime
        paused = workout.paused
        return workout.copy(elapsed = elapsed)
    }

    fun snapshot(workout: Workout, wallTime: Long, realtime: Long): Workout {
        check(session == workout.id)
        return workout.copy(at = wallTime, elapsed = time(realtime))
    }
}
