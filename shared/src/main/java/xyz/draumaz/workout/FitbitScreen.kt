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
        selection = null
        ignored = window
        clearTimers()
    }

    private fun clearTimers() {
        previous = emptySet()
        moving = emptySet()
    }

    private fun observeSelection(labels: List<String>, now: Long): Boolean {
        val hasStart = labels.any(start::containsMatchIn)
        if (!hasStart && selection == null) return false
        val names = exerciseNames.filter { (_, pattern) -> labels.any(pattern::containsMatchIn) }
        if (hasStart) {
            selection = names.singleOrNull()?.first
            selectedAt = now
        } else if (names.any { it.first != selection }) {
            selection = null
        }
        return hasStart
    }

    fun observe(id: Int, workoutPage: Boolean, mainPage: Boolean, labels: List<String>,
                fields: Set<FitbitField>, interactive: Boolean, now: Long, active: Boolean): Update? {
        // Look for Start even when the activity is unknown. Keep the stricter
        // MainActivity requirement for finishing a running mirror.
        if (mainPage || !active) {
            val menuOrReport = labels.any { it.trim().lowercase() in menuTitles || summary.containsMatchIn(it) }
            if (menuOrReport) {
                selection = null
                if (mainPage) ignored = null
            } else if (!active && interactive && observeSelection(labels, now)) {
                clearTimers()
                return null
            }
            if (mainPage) {
                clearTimers()
                return if (active && menuOrReport) Update(finished = true) else null
            }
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
        // A timer already running before this selection belongs to a different exercise.
        val age = now - selectedAt
        val kind = selection.takeIf { !active && age in 0..15_000 && confirmed <= age + 1000 }
        selection = null
        return Update(confirmed, false, kind)
    }

    private companion object {
        val clock = Regex("""(?<![\d:])(?:(\d{1,2}):)?(\d{1,2}):([0-5]\d)(?![\d:])""")
        val excluded = Regex("""pace|темп|/|split|interval|remaining|остал|интервал|круг|\blaps?\b""", RegexOption.IGNORE_CASE)
        val resume = Regex("""\b(resume|paused|возобновить|продолжить|приостановлено)\b""", RegexOption.IGNORE_CASE)
        val pause = Regex("""\b(pause|приостановить)\b""", RegexOption.IGNORE_CASE)
        val start = Regex("""\b(start|начать)\b""", RegexOption.IGNORE_CASE)
        val summary = Regex("""\b(summary|workout complete|exercise complete|(?:отч[её]т|сводка|данные|информация) о тренировке|итоги тренировки|тренировка завершена)\b""", RegexOption.IGNORE_CASE)
        val menuTitles = setOf("exercises", "workouts", "тренировки")
    }
}

/** Fitbit reuses its menu window after the timer closes. Content can arrive
 * before the activity event, or be the only event before the user leaves. */
class FitbitWindows {
    var main: Int? = null
        private set
    private var returning = false
    private var fastUntil = 0L

    fun onEvent(id: Int, activity: String?, now: Long): Boolean {
        if (activity?.endsWith(".MainActivity") == true) {
            main = id
            returning = false
            fastUntil = now + 2000
        } else if (activity != null) {
            if (id == main) main = null
            returning = activity.endsWith(".NoSwipeActivity")
            fastUntil = 0
        }
        if (id != main) return false
        if (returning) {
            returning = false
            fastUntil = now + 2000
        }
        return now < fastUntil
    }
}
