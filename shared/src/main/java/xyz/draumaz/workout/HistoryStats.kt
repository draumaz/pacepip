package xyz.draumaz.workout

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.WeekFields
import java.util.Locale

fun Workout.finished(zone: ZoneId) = Instant.ofEpochMilli(at).atZone(zone)
fun Workout.recordedDistance() = fitbit[FitbitField.DISTANCE]?.value ?: metres?.takeIf { at - sampled in -5000L..STALE }

data class Totals(val count: Int, val elapsed: Long, val metres: Long, val kcal: Long)

fun List<Workout>.totals() = Totals(size, sumOf { it.elapsed ?: 0L },
    sumOf { (it.recordedDistance() ?: 0).toLong() },
    sumOf { (it.fitbit[FitbitField.ENERGY]?.value ?: it.kcal?.takeIf { _ -> it.at - it.sampled in -5000L..STALE } ?: 0).toLong() })

fun List<Workout>.week(today: LocalDate, zone: ZoneId, locale: Locale): Map<LocalDate, Totals> {
    val start = today.with(WeekFields.of(locale).dayOfWeek(), 1)
    val days = (0L..6).map { start.plusDays(it) }
    val byDate = groupBy { it.finished(zone).toLocalDate() }
    return days.associateWith { byDate[it].orEmpty().totals() }
}

enum class Best { LONGEST, FARTHEST }

/** Compare only real, finished sessions of the same known exercise. */
fun Workout.personalBests(history: List<Workout>): Set<Best> {
    fun eligible(w: Workout) = w.type == type && w.ended && !w.demo && !w.manualStop
    if (!eligible(this) || type == "Workout") return emptySet()
    val earlier = history.filter { eligible(it) && it.id != id && it.at < at }
    return buildSet {
        val longest = earlier.mapNotNull { it.elapsed }.filter { it > 0 }.maxOrNull()
        if (longest != null && (elapsed ?: 0) > longest) add(Best.LONGEST)
        val farthest = earlier.mapNotNull { it.recordedDistance() }.filter { it > 0 }.maxOrNull()
        if (farthest != null && (recordedDistance() ?: 0) > farthest) add(Best.FARTHEST)
    }
}
