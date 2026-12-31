package xyz.draumaz.workout

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.util.Locale
import java.util.UUID

const val STATE = "/workout/v1/state"
const val VIEWING = "/workout/v1/viewing"
const val QUERY = "/workout/v1/query"
const val STATUS = "/workout/v1/status"
const val COMMAND = "/workout/v1/command"
const val ACK = "/workout/v1/ack"
const val STALE = 25_000L
const val EXPIRY = 90_000L
enum class Action { PAUSE, RESUME, END, STOP_MIRROR }

data class Workout(
    val id: String = UUID.randomUUID().toString(),
    val type: String,
    val at: Long,
    val elapsed: Long? = null,
    val paused: Boolean = false,
    val bpm: Int? = null,
    val metres: Int? = null,
    val kcal: Int? = null,
    val speedKph: Double? = null,
    val actions: Set<Action> = emptySet(),
    val demo: Boolean = false,
    val ended: Boolean = false,
    val sampled: Long = at,
    val passive: Map<Metric, WatchSample> = emptyMap(),
    val expected: Set<Metric> = emptySet(),
    val distanceElapsed: Long? = null,
    val fitbit: Map<FitbitField, WatchSample> = emptyMap(),
    val manualStop: Boolean = false,
    val pulseZone: PulseZone? = null,
    val trace: List<PulsePoint> = emptyList()
) {
    fun remainingFreshness(now: Long) = STALE - (now - at).coerceIn(0L, STALE)
    fun stale(now: Long) = remainingFreshness(now) == 0L
    fun time(now: Long) = elapsed?.plus(if (paused || ended) 0L else (now - at).coerceIn(0L, STALE))
    fun advance(now: Long) = copy(at = now, elapsed = time(now))
    fun completed(now: Long) = advance(now).copy(
        ended = true, paused = false, actions = emptySet(), expected = emptySet()
    )

    // Some watch versions clear their metric caches before sending the end event.
    fun withFinalSamples(previous: Workout?): Workout {
        if (!ended || previous == null || previous.id != id) return this
        return copy(
            elapsed = elapsed ?: previous.time(at),
            fitbit = previous.fitbit + fitbit,
            passive = previous.passive + passive,
            distanceElapsed = distanceElapsed ?: previous.distanceElapsed
        )
    }

    fun allows(command: Command, now: Long) = !ended && !stale(now) && id == command.session &&
        now - command.at in -3000L..8000L && command.action in actions &&
        (command.action == Action.END || command.action == Action.STOP_MIRROR || paused == (command.action == Action.RESUME))

    fun simulate(now: Long, action: Action? = null): Workout {
        require(demo)
        val ms = time(now) ?: 0
        val resting = action == Action.PAUSE || (paused && action != Action.RESUME)
        val distance = (ms / 330).toInt()
        return copy(at = now, sampled = now, elapsed = ms, paused = resting, ended = action == Action.END,
            bpm = if (resting) 104 else 138 + (ms / 4000 % 13).toInt(),
            metres = distance, kcal = distance / 15,
            actions = setOf(if (resting) Action.RESUME else Action.PAUSE, Action.END))
    }

    fun encode() = ByteArrayOutputStream().also { bytes ->
        DataOutputStream(bytes).use { out ->
            out.writeUTF(id)
            out.writeUTF(type)
            out.writeLong(at)
            out.writeLong(elapsed ?: -1L)
            out.writeBoolean(paused)
            listOf(bpm, metres, kcal).forEach { out.writeInt(it ?: -1) }
            out.writeDouble(speedKph ?: -1.0)
            out.writeUTF(actions.joinToString(","))
            out.writeBoolean(demo)
            out.writeBoolean(ended)
            out.writeLong(sampled)
            // The 1.0.0 reader stops after manualStop. Keep every older prefix readable.
            val graph = pulseZone != null || trace.isNotEmpty()
            val hasFields = fitbit.isNotEmpty() || manualStop || graph
            val hasExpectations = expected.isNotEmpty() || distanceElapsed != null || hasFields
            if (passive.isEmpty() && !hasExpectations) return@use
            out.writeByte(passive.size)
            passive.forEach { (kind, sample) ->
                out.writeUTF(kind.name)
                out.writeInt(sample.value)
                out.writeLong(sample.at)
            }
            if (!hasExpectations) return@use
            out.writeUTF(expected.joinToString(",") { it.name })
            out.writeLong(distanceElapsed ?: -1L)
            if (!hasFields) return@use
            out.writeByte(fitbit.size)
            fitbit.forEach { (field, point) ->
                out.writeUTF(field.name)
                out.writeInt(point.value)
                out.writeLong(point.at)
            }
            if (!manualStop && !graph) return@use
            out.writeBoolean(manualStop)
            if (graph) {
                require(trace.size <= PulseTrace.LIMIT)
                out.writeUTF(pulseZone?.name.orEmpty())
                out.writeShort(trace.size)
                trace.forEach { point ->
                    out.writeInt(point.second)
                    out.writeByte(point.bpm)
                }
            }
        }
    }.toByteArray()

    companion object {
        fun demo(now: Long) = Workout(type = "Running", at = now, elapsed = 927000, demo = true).simulate(now)
        fun decode(bytes: ByteArray) = decode(bytes, includeTrace = true)
        fun decodeSummary(bytes: ByteArray) = decode(bytes, includeTrace = false)
        private fun decode(bytes: ByteArray, includeTrace: Boolean) = runCatching {
            DataInputStream(ByteArrayInputStream(bytes)).use {
                fun metric() = it.readInt().takeIf { n -> n >= 0 }
                val workout = Workout(it.readUTF(), it.readUTF(), it.readLong(), it.readLong().takeIf { n -> n >= 0 },
                    it.readBoolean(), metric(), metric(), metric(), it.readDouble().takeIf { n -> n >= 0 },
                    it.readUTF().split(",").filter(String::isNotBlank).map(Action::valueOf).toSet(),
                    it.readBoolean(), it.readBoolean(), it.readLong())
                val samples = if (it.available() == 0) workout else workout.copy(passive = buildMap {
                    repeat(it.readUnsignedByte()) { _ ->
                        val kind = it.readUTF()
                        val point = WatchSample(it.readInt(), it.readLong())
                        require(point.value >= 0)
                        Metric.entries.find { entry -> entry.name == kind }?.let { key -> put(key, point) }
                    }
                })
                if (it.available() == 0) samples else {
                    val names = it.readUTF().split(',')
                    samples.copy(expected = Metric.entries.filterTo(mutableSetOf()) { kind -> kind.name in names },
                        distanceElapsed = it.readLong().takeIf { ms -> ms >= 0 },
                        fitbit = if (it.available() == 0) emptyMap() else buildMap {
                            repeat(it.readUnsignedByte()) { _ ->
                                val name = it.readUTF()
                                val point = WatchSample(it.readInt(), it.readLong())
                                require(point.value >= 0)
                                FitbitField.entries.find { field -> field.name == name }?.let { field -> put(field, point) }
                            }
                        }, manualStop = it.available() > 0 && it.readBoolean(),
                        pulseZone = if (it.available() == 0) null else {
                            val name = it.readUTF()
                            PulseZone.entries.find { zone -> zone.name == name }
                        },
                        trace = if (!includeTrace || it.available() == 0) emptyList() else {
                            val count = it.readUnsignedShort()
                            require(count <= PulseTrace.LIMIT)
                            List(count) { _ -> PulsePoint(it.readInt(), it.readUnsignedByte()) }.also { points ->
                                require(points.zipWithNext().all { (a, b) -> a.second < b.second })
                            }
                        })
                }
            }
        }.getOrNull()
    }
}

data class Command(val session: String, val action: Action, val at: Long, val token: String = UUID.randomUUID().toString()) {
    fun encode() = "$session $action $at $token".toByteArray()
    companion object {
        fun decode(bytes: ByteArray) = decode(bytes, includeTrace = true)
        fun decodeSummary(bytes: ByteArray) = decode(bytes, includeTrace = false)
        private fun decode(bytes: ByteArray, includeTrace: Boolean) = runCatching {
            val (session, action, at, token) = bytes.decodeToString().split(" ")
            Command(session, Action.valueOf(action), at.toLong(), token)
        }.getOrNull()
    }
}

fun duration(ms: Long): String {
    val seconds = ms / 1000
    val clock = String.format(Locale.ROOT, "%02d:%02d", seconds / 60 % 60, seconds % 60)
    return if (seconds >= 3600) "${seconds / 3600}:$clock" else clock
}

data class Reading(val name: String, val value: String, val unit: String, val lastSample: Long? = null)
fun Workout.readings(now: Long = at, units: DisplayUnits = DisplayUnits()): List<Reading> {
    val sampleTime = if (ended) at else now
    val fallback = fallbackReadings(sampleTime, units).associateBy { it.name }.toMutableMap()
    val result = mutableListOf<Reading>()
    for (field in FitbitField.entries) {
        val other = fallback.remove(field.title)
        val actual = fitbit[field]?.let { field.reading(it, sampleTime, units) }
        val reading = actual?.takeUnless { it.value == "—" } ?: other ?: actual
        if (reading != null) result.add(reading)
    }
    val all = result + fallback.values
    return if (ended) all.filterNot { it.value == "—" }.map { it.copy(lastSample = null) } else all
}

private fun Workout.fallbackReadings(now: Long, units: DisplayUnits) = buildList {
    val fresh = now - sampled in -5000L..STALE
    fun watch(kind: Metric) = passive[kind]?.takeIf {
        it.at <= now + 5000 && (kind != Metric.HEART_RATE || now - it.at <= STALE)
    }
    val walking = type == "Running" || type == "Walking"
    val watchDistance = watch(Metric.DISTANCE)?.takeIf { walking && (!fresh || metres == null) }
    val nativeDistance = fitbit[FitbitField.DISTANCE]
    val distance = nativeDistance?.value ?: metres?.takeIf { fresh } ?: watchDistance?.value
    val prefix = if (watchDistance != null) "≈" else ""
    val pulse = bpm?.takeIf { fresh } ?: watch(Metric.HEART_RATE)?.value
    if (pulse != null || Metric.HEART_RATE in expected)
        add(Reading("Heart rate", pulse?.toString() ?: "—", "bpm"))
    if (distance != null) add(Reading("Distance", prefix + units.distance(distance.toLong()), units.label("km"), watchDistance?.at))
    else if (walking && Metric.DISTANCE in expected) add(Reading("Distance", "—", units.label("km")))
    val energy = watch(Metric.CALORIES)
    if (fresh && kcal != null) add(Reading("Energy", kcal.toString(), "kcal"))
    else if (energy != null) add(Reading("Energy", "≈" + energy.value, "kcal", energy.at))
    else if (Metric.CALORIES in expected) add(Reading("Energy", "—", "kcal"))
    val distancePoint = nativeDistance ?: watchDistance
    val measured = distancePoint?.let { point ->
        distanceElapsed ?: elapsed?.let { (it - (at - point.at)).coerceAtLeast(0L) }
    } ?: elapsed
    if (type == "Cycling") {
        val speed = speedKph?.takeIf { fresh }
        if (speed != null) add(Reading("Speed", units.speed(speed), units.label("km/h")))
        else if (measured != null && measured > 0 && distance != null) {
            val average = distance * 3600.0 / measured
            add(Reading("Avg speed", units.speed(average), units.label("km/h"), distancePoint?.at))
        }
    } else if (walking && distance != null && distance >= 50 && measured != null && measured > 0) {
        val estimate = if (distancePoint != null) "≈" else ""
        add(Reading("Avg pace", estimate + units.pace(measured * 1000 / distance), units.label("/km"), distancePoint?.at))
    } else if (walking && Metric.DISTANCE in expected) add(Reading("Avg pace", "—", units.label("/km")))
    if (walking) {
        val steps = watch(Metric.STEPS)
        if (steps != null) add(Reading("Steps", "≈" + steps.value, "steps", steps.at))
        else if (Metric.STEPS in expected) add(Reading("Steps", "—", "steps"))
    }
}

fun parseMetrics(base: Workout, text: String, now: Long): Workout {
    fun number(unit: String) = Regex("""(?i)(?<![\d.,])(?<!\d:)(\d+(?:[.,]\d+)?)\s*(?:$unit)\b""")
        .find(text)?.groupValues?.get(1)?.replace(',', '.')?.toDoubleOrNull()
    val bpm = number("bpm|beats per minute")?.toInt()?.takeIf { it in 20..250 }
    val kcal = number("kcal|cal|calories")?.toInt()
    val perHour = """\s*(?:/\s*(?:h|hr|hour)|per\s+hour)\b"""
    val km = "km|kilomet(?:er|re)s?"
    val mi = "mi|miles?"
    val metres = number("(?:$km)(?!$perHour)")?.times(1000)
        ?: number("(?:$mi)(?!$perHour)")?.times(1609.344)
        ?: number("m|met(?:er|re)s?")
    val speed = number("(?:$km)$perHour|kph") ?: number("(?:$mi)$perHour|mph")?.times(1.609344)
    return base.copy(bpm = bpm, metres = metres?.toInt(), kcal = kcal, speedKph = speed, sampled = now)
}

// Requiring a label avoids mistaking pace, clock time or an interval countdown for session time.
fun reportedDuration(text: String): Long? {
    val match = Regex("""(?i)\b(?:elapsed(?: time)?|duration)\s*:?\s*(?:(\d{1,2}):)?(\d{1,2}):([0-5]\d)\b""")
        .find(text) ?: return null
    val (hours, minutes, seconds) = match.destructured
    return ((hours.toLongOrNull() ?: 0) * 3600 + minutes.toLong() * 60 + seconds.toLong()) * 1000
}

// Accessibility descriptions can merge several exercise names into one label.
private val notificationNames = listOf(
    "Running" to Regex("""\b(run|running|jogging|treadmill|бег|пробежка|беговая дорожка)\b""", RegexOption.IGNORE_CASE),
    "Walking" to Regex("""\b(walk|walking|hike|hiking|ходьба|прогулка|поход)\b""", RegexOption.IGNORE_CASE),
    "Cycling" to Regex("""\b(bike|cycling|biking|spinning|велосипед|велопрогулка|езда на велосипеде|велотренажер|велотренажёр|велоспорт)\b""", RegexOption.IGNORE_CASE),
    "Strength" to Regex("""\b(weights|strength|weightlifting|weight training|силовая|силовые|тренировка с отягощениями|тяж[её]лая атлетика)\b""", RegexOption.IGNORE_CASE),
    "Aerobics" to Regex("""\b(aerobics|аэробика)\b""", RegexOption.IGNORE_CASE)
)

internal val exerciseNames = notificationNames + listOf(
    "Swimming" to Regex("""\b(swimming|swim|плавание)\b""", RegexOption.IGNORE_CASE),
    "Yoga" to Regex("""\b(yoga|йога)\b""", RegexOption.IGNORE_CASE)
)

// Fitbit localizes titles, but the platform category is independent of the watch language.
fun fitbitWorkoutKind(text: String, category: String?, channel: String?, title: String? = null): String? {
    val matches = exerciseNames.filter { it.second.containsMatchIn(text) }
    if (matches.size > 1) return "Workout"
    matches.singleOrNull()?.let { return it.first }
    return when {
        category == "workout" || channel == "com.fitbit.services.WhsService" ->
            title?.trim()?.takeIf { it.length in 1..48 && '\n' !in it } ?: "Workout"
        Regex("""\b(workout|exercise|training|swimming|yoga|тренировка|плавание|йога)\b""", RegexOption.IGNORE_CASE).containsMatchIn(text) -> "Workout"
        else -> null
    }
}
