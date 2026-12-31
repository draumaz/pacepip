package xyz.draumaz.workout

import kotlin.math.abs

/** Observations from Fitbit only. Never use the position of a clock in the tree. */
class FitbitScreen {
    data class Update(val elapsed: Long? = null, val paused: Boolean? = null,
                      val type: String? = null, val finished: Boolean = false)

    private var window: Int? = null
    private var ignored: Int? = null
    private var selection: String? = null
    private var selectedAt = 0L
    private var previous = emptySet<Long>()
    private var moving = emptySet<Long>()
    private var last = 0L

    fun dismiss() {
        ignored = window
        clearTimers()
    }

    private fun clearTimers() {
        previous = emptySet()
        moving = emptySet()
    }

    fun observe(id: Int, workoutPage: Boolean, mainPage: Boolean, labels: List<String>,
                fields: Set<FitbitField>, interactive: Boolean, now: Long, active: Boolean): Update? {
        if (mainPage) {
            clearTimers()
            val report = labels.any { summary.containsMatchIn(it) }
            val menu = labels.any { it.trim().lowercase() in menuTitles }
            if (report || menu) ignored = null
            if (active && (report || menu)) return Update(finished = true)
            if (labels.any { start.containsMatchIn(it) }) {
                selection = labels.mapNotNull { fitbitWorkoutKind(it, null, null) }
                    .filterNot { it == "Workout" }.distinct().singleOrNull()
                selectedAt = now
            }
            return null
        }
        if (!workoutPage || id == ignored) return null
        if (window != id) {
            window = id
            clearTimers()
        }
        val paused = labels.any { resume.containsMatchIn(it) }
        val running = labels.any { pause.containsMatchIn(it) }
        if (!interactive || paused || fields.isEmpty()) {
            clearTimers()
            return when {
                active && paused -> Update(paused = true)
                active && running && interactive -> Update(paused = false)
                else -> null
            }
        }

        // The local time can also be MM:SS-shaped and change at a minute boundary.
        // Require two successive advances consistent with monotonic time.
        val times = labels.mapNotNull { label ->
            if (label.length > 48 || excluded.containsMatchIn(label)) return@mapNotNull null
            val (h, m, s) = clock.findAll(label).singleOrNull()?.destructured ?: return@mapNotNull null
            ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000
        }.toSet()
        val gap = now - last
        fun advances(t: Long, from: Set<Long>) = gap in 250..5000 &&
            from.any { t > it && abs(t - it - gap) <= 1000 }
        val confirmed = times.filter { advances(it, moving) }.singleOrNull()
        moving = times.filterTo(mutableSetOf()) { advances(it, previous) }
        previous = times
        last = now
        if (confirmed == null) return null
        val kind = selection.takeIf { now - selectedAt < 30_000 }
        selection = null
        return Update(confirmed, false, kind)
    }

    private companion object {
        val clock = Regex("""(?<![\d:])(?:(\d{1,2}):)?(\d{1,2}):([0-5]\d)(?![\d:])""")
        val excluded = Regex("""pace|темп|/|split|interval|remaining|остал|интервал|круг|lap""", RegexOption.IGNORE_CASE)
        val resume = Regex("""\b(resume|paused|возобновить|продолжить|приостановлено)\b""", RegexOption.IGNORE_CASE)
        val pause = Regex("""\b(pause|приостановить)\b""", RegexOption.IGNORE_CASE)
        val start = Regex("""\b(start|начать)\b""", RegexOption.IGNORE_CASE)
        val summary = Regex("""\b(summary|workout complete|exercise complete|тренировке|итоги тренировки|тренировка завершена)\b""", RegexOption.IGNORE_CASE)
        val menuTitles = setOf("exercises", "workouts", "тренировки")
    }
}
