package xyz.draumaz.workout

import java.time.LocalDate
import java.time.ZoneId
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class HistoryStatsTest {
    private val zone = ZoneId.of("America/Los_Angeles")
    private val day = LocalDate.of(2026, 3, 8)
    private val now = day.atStartOfDay(zone).toInstant().toEpochMilli()
    private val walk = Workout(type = "Walking", at = now, elapsed = 500000, metres = 1000, kcal = 100).completed(now)

    @Test fun weeksRespectLocalFirstDayMidnightAndDaylightSaving() {
        val history = listOf(walk, walk.copy(at = now - 1), walk.copy(at = now + 23 * 3600000))
        val us = history.week(day, zone, Locale.US)
        assertEquals(day, us.keys.first())
        assertEquals(1, us.getValue(day).count)
        assertEquals(1, us.getValue(day.plusDays(1)).count)
        val ru = history.week(day, zone, Locale.forLanguageTag("ru-RU"))
        assertEquals(day, ru.keys.last())
        assertEquals(1, ru.getValue(day.minusDays(1)).count)
        assertEquals(2, ru.values.sumOf { it.count })
    }

    @Test fun recordsNeedAComparableCompletedExercise() {
        val longer = walk.copy(id = "second", at = now + 1, elapsed = 600000, metres = 1500)
        assertTrue(longer.personalBests(emptyList()).isEmpty())
        assertTrue(longer.personalBests(listOf(walk.copy(type = "Running"), walk.copy(manualStop = true))).isEmpty())
        assertEquals(setOf(Best.LONGEST, Best.FARTHEST), longer.personalBests(listOf(walk)))
        assertTrue(longer.copy(manualStop = true).personalBests(listOf(walk)).isEmpty())
        assertTrue(longer.copy(metres = 1000, elapsed = 500000).personalBests(listOf(walk)).isEmpty())
        assertEquals(Totals(2, 1100000, 2500, 200), listOf(walk, longer).totals())
    }

    @Test fun imperialAndRussianFormattingKeepsCanonicalUnits() {
        val run = walk.copy(fitbit = mapOf(FitbitField.DISTANCE to WatchSample(1609, now),
            FitbitField.CLIMB to WatchSample(100, now), FitbitField.AVG_PACE to WatchSample(300, now),
            FitbitField.SPEED to WatchSample(161, now)))
        val miles = run.readings(units = DisplayUnits(true, Locale.US)).associate { it.name to it.value + it.unit }
        assertEquals("1.00mi", miles["Distance"])
        assertEquals("328ft", miles["Elevation gain"])
        assertEquals("08:03/mi", miles["Avg pace"])
        assertEquals("10.0mph", miles["Speed"])
        val km = run.readings(units = DisplayUnits(false, Locale.forLanguageTag("ru-RU")))
        assertEquals("1,61", km.first { it.name == "Distance" }.value)
        assertEquals(1609L, listOf(run).totals().metres)
    }
}
