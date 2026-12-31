package xyz.draumaz.workout

import kotlin.math.roundToInt
import xyz.draumaz.workout.FitbitField.*

// Canonical units are metres, seconds/km and tenths of km/h for speed.
enum class FitbitField(val title: String, val unit: String, val live: Boolean = false) {
    PULSE("Heart rate", "bpm", true), DISTANCE("Distance", "km"), ENERGY("Energy", "kcal"),
    ZONE("Active Zone Minutes", "min"),
    PACE("Pace", "/km", true), AVG_PACE("Avg pace", "/km"),
    SPEED("Speed", "km/h", true), AVG_SPEED("Avg speed", "km/h"),
    STEPS("Steps", "steps"), CADENCE("Cadence", "spm", true), CLIMB("Elevation gain", "m"), FLOORS("Floors", "floors"),
    LAPS("Laps", "laps"), AVG_PULSE("Avg heart rate", "bpm");

    fun reading(point: WatchSample, now: Long, units: DisplayUnits = DisplayUnits()): Reading {
        val stale = live && now - point.at !in -5000L..STALE
        val value = when {
            stale -> "—"
            this == DISTANCE -> units.distance(point.value.toLong())
            this == SPEED || this == AVG_SPEED -> units.speed(point.value / 10.0)
            this == PACE || this == AVG_PACE -> units.pace(point.value * 1000L)
            this == CLIMB -> units.elevation(point.value)
            else -> point.value.toString()
        }
        return Reading(title, value, units.label(unit), point.at.takeUnless { live })
    }
}

data class FitbitNode(val label: String, val children: List<FitbitNode> = emptyList())

object FitbitMetrics {
    private val space = Regex("""[\s\u00a0\u202f]+""")
    private val attachedUnit = Regex("""(?<=\d)(?=\p{L})""")
    private val groupedInteger = Regex("""\d{1,3},\d{3}""")
    private val number = Regex("""\d{1,3}(?: \d{3})+|\d+(?:[.,]\d+)?""")
    private val clock = Regex("""(?<![\d:])(\d{1,3}):([0-5]\d)(?![\d:])""")
    private val ignore = Regex("""\b(goal|target|today|daily|цель|сегодня|за день|осталось|remaining|maximum|max|максим\p{L}*)\b""")
    private val average = Regex("""\b(average|avg|средн\p{L}*|ср)\b""")
    private val mile = Regex("""\b(mi|miles?|мил[яиюь]|миль|mph)\b""")
    private val km = Regex("""\b(km|км|kilomet(?:er|re)s?|километр\p{L}*)\b""")
    private val metre = Regex("""\b(m|м|met(?:er|re)s?|метр\p{L}*)\b""")
    private val pace = Regex("""\b(pace|темп)\b|(?:/|per |на )(?:km|mi|км|милю|mile|километр)\b""")
    private val rules = listOf(
        ZONE to """active zone min(?:ute)?s?|azm|минут\p{L}* в зоне активности""",
        ENERGY to """calories?(?: burned)?|energy (?:burned|expended)|kcal|cal|ккал|калори\p{L}*|затраченная энергия""",
        CADENCE to """cadence|spm|steps per minute|частота шагов|шагов в минуту|шаг/мин""",
        PULSE to """heart rate|bpm|beats per minute|пульс|чсс|уд/мин""",
        STEPS to """steps?|шаг(?:и|а|ов)?""",
        CLIMB to """elevation gain|ascent|набор высоты|подъем""",
        FLOORS to """floors?|этаж\p{L}*""",
        LAPS to """laps?|круг(?:и|а|ов)?""",
        SPEED to """speed|скорость|(?:km|км|mi)\s*/\s*(?:h|ч)|mph|kph|kilometers per hour|miles per hour|километр\p{L}* в час""",
        DISTANCE to """distance|расстояние|дистанция"""
    ).map { (kind, pattern) -> kind to Regex("""\b(?:$pattern)\b""") }

    fun parse(root: FitbitNode): Map<FitbitField, Int> = buildMap {
        fun visit(node: FitbitNode): Boolean {
            val point = field(node.label)
            var childMatched = false
            for (child in node.children) if (visit(child)) childMatched = true
            if (point != null) {
                put(point.first, point.second)
                return true
            }
            // Only join a small label/value group containing one number.
            if (childMatched || node.children.size !in 1..4) return childMatched
            val combined = node.label + " " + node.children.joinToString(" ") { it.label }
            val pair = field(combined) ?: return false
            putIfAbsent(pair.first, pair.second)
            return true
        }
        visit(root)
    }

    fun field(label: String): Pair<FitbitField, Int>? {
        if (label.length > 160 || label.none(Char::isDigit)) return null
        val s = label.lowercase().replace('ё', 'е').replace(space, " ").replace(attachedUnit, " ").trim()
        if (ignore.containsMatchIn(s) || '-' in s || '−' in s) return null
        val avg = average.containsMatchIn(s)
        val miles = mile.containsMatchIn(s)
        val time = clock.find(s)
        if (time != null) {
            if (!pace.containsMatchIn(s) || number.containsMatchIn(s.removeRange(time.range))) return null
            val seconds = time.groupValues[1].toInt() * 60 + time.groupValues[2].toInt()
            return (if (avg) AVG_PACE else PACE) to (seconds / if (miles) 1.609344 else 1.0).roundToInt()
        }
        // A malformed pace with a distance unit is still not a distance.
        if (pace.containsMatchIn(s)) return null
        val n = number.findAll(s).singleOrNull()?.value?.replace(" ", "") ?: return null
        val matches = rules.filter { it.second.containsMatchIn(s) }
        if (matches.size > 1 && matches.map { it.first } != listOf(CADENCE, STEPS)) return null
        val kind = matches.firstOrNull()?.first
            ?: if (miles || km.containsMatchIn(s) || metre.containsMatchIn(s)) DISTANCE else return null
        val digits = if ((kind == STEPS || kind == ENERGY) && groupedInteger.matches(n)) n.replace(",", "") else n
        val v = digits.replace(',', '.').toDoubleOrNull()?.takeIf { it in 0.0..1_000_000.0 } ?: return null
        return when (kind) {
            PULSE -> if (v in 20.0..250.0) (if (avg) AVG_PULSE else PULSE) to v.roundToInt() else null
            SPEED -> (if (avg) AVG_SPEED else SPEED) to (v * if (miles) 16.09344 else 10.0).roundToInt()
            DISTANCE -> DISTANCE to (v * when {
                miles -> 1609.344
                km.containsMatchIn(s) -> 1000.0
                metre.containsMatchIn(s) -> 1.0
                else -> return null
            }).roundToInt()
            else -> kind to v.roundToInt()
        }
    }
}

fun workoutAction(label: String): Action? = when (label.trim().lowercase()) {
    "pause", "pause workout", "pause exercise", "пауза", "приостановить", "приостановить тренировку" -> Action.PAUSE
    "resume", "resume workout", "resume exercise", "продолжить", "возобновить", "возобновить тренировку" -> Action.RESUME
    "end", "end workout", "end exercise", "finish workout", "завершить", "завершить тренировку" -> Action.END
    else -> null
}

class FitbitSamples {
    private val samples = mutableMapOf<FitbitField, WatchSample>()
    private var session: String? = null
    private var paused = false
    private var distanceTime: Long? = null
    private var pulseZone: PulseZone? = null

    fun sync(workout: Workout?) {
        val id = workout?.takeUnless { it.demo || it.ended }?.id
        if (id != session) {
            samples.clear()
            distanceTime = null
            pulseZone = null
        }
        if (paused != workout?.paused) {
            samples.keys.removeAll { it.live }
            pulseZone = null
        }
        session = id
        paused = workout?.paused == true
    }

    fun update(values: Map<FitbitField, Int>, now: Long, zone: PulseZone? = null): Boolean {
        if (session == null || paused) return false
        var changed = false
        for ((field, value) in values) {
            val old = samples[field]
            if (field == PULSE && pulseZone != zone) {
                pulseZone = zone
                changed = true
                samples[field] = WatchSample(value, now)
                continue
            }
            if (old?.value == value && now - old.at < 10000) continue
            if (field == DISTANCE) distanceTime = null
            samples[field] = WatchSample(value, now)
            changed = true
        }
        return changed
    }

    fun attach(workout: Workout): Workout {
        if (workout.id != session || samples.isEmpty()) return workout
        val distance = samples[DISTANCE]
        if (distance != null && distanceTime == null) {
            distanceTime = workout.elapsed?.let { (it - (workout.at - distance.at)).coerceAtLeast(0) }
        }
        return workout.copy(fitbit = samples.toMap(), pulseZone = pulseZone, distanceElapsed = distanceTime ?: workout.distanceElapsed)
    }
}
