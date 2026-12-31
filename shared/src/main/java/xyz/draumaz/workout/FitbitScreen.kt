package xyz.draumaz.workout

import kotlin.math.abs

/** Observations from Fitbit only. Never use the position of a clock in the tree. */
class FitbitScreen {
    data class Update(val elapsed: Long? = null, val paused: Boolean? = null,
                      val type: String? = null, val finished: Boolean = false, val estimated: Boolean = false)

    private data class Opening(val elapsed: Long, val at: Long, val clocks: Set<Long>)

    private data class Selection(val type: String, val at: Long, val source: Int,
                                 val window: Int? = null, val entered: Long = 0) {
        var newActivity = false
        private var dimmed = false
        private var opening: Opening? = null

        // Only a real NoSwipeActivity event in a different window can take
        // this path. An inferred workout page or a lone clock is insufficient.
        fun initialTime(times: Set<Long>, now: Long): Long? {
            if (!newActivity || now - entered !in 0..5000L || times.size < 2) return null
            val tick = times.singleOrNull { it <= 3000L } ?: return null
            if (tick > now - entered + 1000) return null
            // Content can beat the window event. Keep time from that first
            // reading if the timer is already frozen when the event arrives.
            val first = opening?.takeIf { it.elapsed == tick } ?: return tick
            return tick + (now - first.at).coerceAtLeast(0)
        }

        // A Pixel Watch may dim between the first two ticks. The next Fitbit
        // event can arrive several seconds later, followed by a frozen clock.
        // Require two real readings in the same window with at least two seconds
        // of progress. Never use the wall clock or extrapolate a missing tick.
        fun launchTime(times: Set<Long>, now: Long, interactive: Boolean): Long? {
            val age = now - entered
            if (!interactive) dimmed = true
            val first = opening
            if (first == null) {
                if (age <= 5000) {
                    val tick = times.singleOrNull { it <= 5000 && abs(it - age) <= 1500 } ?: return null
                    opening = Opening(tick, now, times)
                }
                return null
            }
            if (!dimmed) return null
            return times.singleOrNull { time ->
                val delta = time - first.elapsed
                delta >= 2000 && delta - (now - first.at) in -3000L..1000L &&
                    time in (age - 3000)..(age + 1000) &&
                    // A wall clock can roll over by one minute during this window.
                    first.clocks.none { abs(time - it) <= 1000 }
            }
        }
    }

    private var window: Int? = null
    private var ignored: Int? = null
    private var selection: Selection? = null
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

    private fun observeSelection(id: Int, labels: List<String>, now: Long, interactive: Boolean): Boolean {
        val hasStart = labels.any(start::containsMatchIn)
        if (!hasStart && selection == null) return false
        val names = exerciseNames.filter { (_, pattern) -> labels.any(pattern::containsMatchIn) }
        if (hasStart) {
            selection = names.singleOrNull()?.takeIf { interactive }?.let { Selection(it.first, now, id) }
        } else if (names.any { it.first != selection?.type }) {
            selection = null
        }
        return hasStart
    }

    /** A tile launch may dim before the first timer tick. Bind a fresh Start
     * selection to one Fitbit workout window without starting a session. */
    private fun bindWindow(id: Int, now: Long) {
        val selected = selection ?: return
        selection = when {
            selected.window == id -> selected
            selected.window != null || now - selected.at !in 0..15_000L -> null
            else -> selected.copy(window = id, entered = now)
        }
    }

    /** Called only for Fitbit's actual NoSwipeActivity window event. */
    fun enteredWorkout(id: Int, now: Long): Boolean {
        bindWindow(id, now)
        val launch = selection ?: return false
        if (launch.source == id || launch.newActivity) return false
        launch.newActivity = true
        return true
    }

    fun observe(id: Int, workoutPage: Boolean, mainPage: Boolean, labels: List<String>,
                fields: Set<FitbitField>, interactive: Boolean, now: Long, active: Boolean): Update? {
        // Look for Start even when the activity is unknown. Keep the stricter
        // MainActivity requirement for finishing a running mirror.
        if (mainPage || !active) {
            if (mainPage && selection?.window != null) selection = null
            val menuOrReport = labels.any { it.trim().lowercase() in menuTitles || summary.containsMatchIn(it) }
            if (menuOrReport) {
                selection = null
                if (mainPage) ignored = null
            } else if (!active && observeSelection(id, labels, now, interactive)) {
                clearTimers()
                return null
            }
            if (mainPage) {
                clearTimers()
                return if (active && menuOrReport) Update(finished = true) else null
            }
        }
        if (!workoutPage || id == ignored) return null
        if (!active) bindWindow(id, now)
        if (window != id) {
            window = id
            clearTimers()
        }
        val paused = labels.any { resume.containsMatchIn(it) }
        val running = labels.any { pause.containsMatchIn(it) }
        val launch = selection?.takeIf { !active && it.window == id && now - it.entered in 0..30_000L &&
            FitbitField.ENERGY in fields && FitbitField.ZONE in fields }
        if (paused) selection = null
        if (paused || fields.isEmpty() || (!interactive && launch == null)) {
            clearTimers()
            return when {
                active && paused -> Update(paused = true)
                active && running && interactive -> Update(paused = false)
                else -> null
            }
        }

        // The local time can also be MM:SS-shaped and change at a minute boundary.
        val times = labels.mapNotNull { label ->
            if (label.length > 48 || excluded.containsMatchIn(label)) return@mapNotNull null
            val (h, m, s) = clock.findAll(label).singleOrNull()?.destructured ?: return@mapNotNull null
            ((h.toLongOrNull() ?: 0) * 3600 + m.toLong() * 60 + s.toLong()) * 1000
        }.toSet()
        launch?.initialTime(times, now)?.let { elapsed ->
            selection = null
            clearTimers()
            return Update(elapsed, false, launch.type, estimated = true)
        }
        launch?.launchTime(times, now, interactive)?.let { elapsed ->
            selection = null
            clearTimers()
            return Update(elapsed, false, launch.type)
        }
        if (!interactive) {
            clearTimers()
            return null
        }
        // The normal interactive path requires two successive advances.
        val gap = now - last
        fun advances(t: Long, from: Set<Long>) = gap in 250..5000 &&
            from.any { t > it && abs(t - it - gap) <= 1000 }
        val confirmed = times.filter { advances(it, moving) }.singleOrNull()
        moving = times.filterTo(mutableSetOf()) { advances(it, previous) }
        previous = times
        last = now
        if (confirmed == null) return null
        // After a long ambient gap require the original window AND a timer
        // consistent with that launch. A newly reset timer must stay unnamed.
        val kind = selection?.takeIf {
            val age = now - it.at
            !active && it.window == id && age in 0..300_000L &&
                confirmed in (now - it.entered - 5000L)..(age + 1000L)
        }?.type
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
