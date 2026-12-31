package xyz.draumaz.workout

import org.junit.Assert.*
import org.junit.Test
import xyz.draumaz.workout.FitbitField.*

class FitbitMetricsTest {
    private val workout = Workout(type = "Walking", at = 100000, elapsed = 420000)
    private fun group(vararg labels: String) = FitbitNode("", labels.map { FitbitNode(it) })

    @Test fun ambientDescriptions() {
        val tree = group("Пульс в ударах в минуту: 73 Низкая нагрузка", "Затраченная энергия 1 ккал",
            "Минуты в зоне активности: 0", "Секундомер: 00:48:52")
        assertEquals(mapOf(PULSE to 73, ENERGY to 1, ZONE to 0), FitbitMetrics.parse(tree))
    }

    @Test fun englishAndRussianUnits() {
        val cases = mapOf(
            "Heart rate in beats per minute: 126 Moderate" to (PULSE to 126),
            "Calories burned: 0" to (ENERGY to 0), "3 Active Zone Minutes" to (ZONE to 3),
            "Average pace: 08:03 /km" to (AVG_PACE to 483), "Темп 08:30 на км" to (PACE to 510),
            "Distance 2 mi" to (DISTANCE to 3219), "Дистанция 1,25 км" to (DISTANCE to 1250),
            "Speed 12 mph" to (SPEED to 193), "Средняя скорость 12,1 км/ч" to (AVG_SPEED to 121),
            "1,012 steps" to (STEPS to 1012), "Шаги 1 000" to (STEPS to 1000),
            "Частота шагов 115" to (CADENCE to 115), "Набор высоты 15 м" to (CLIMB to 15),
            "Average heart rate 137 bpm" to (AVG_PULSE to 137))
        cases.forEach { (label, expected) -> assertEquals(label, expected, FitbitMetrics.field(label)) }
    }

    @Test fun siblingGroups() {
        val tree = FitbitNode("", listOf(group("Active Zone Minutes", "0"), group("Шаги", "254"),
            group("1,2", "км"), group("08:05", "Средний темп"), group("Elapsed time", "00:05")))
        assertEquals(mapOf(ZONE to 0, STEPS to 254, DISTANCE to 1200, AVG_PACE to 485), FitbitMetrics.parse(tree))
    }

    @Test fun rejectsUnrelatedNumbers() {
        listOf("Duration 12:00", "12:00:00", "17", "Heart rate --", "Page 2 of 4",
            "Goal 150 kcal", "Пульс 0", "14:07:45 /km", "Pace 13:65", "Average pace --",
            "Zone 4", "Steps 1 of 5000", "Steps -200").forEach { assertNull(it, FitbitMetrics.field(it)) }
    }

    @Test fun fallbackPriorityAndAge() {
        val extended = workout.copy(bpm = 110, kcal = 30,
            passive = mapOf(Metric.HEART_RATE to WatchSample(98, 120000), Metric.CALORIES to WatchSample(40, 98000)),
            fitbit = mapOf(PULSE to WatchSample(111, 91000), ENERGY to WatchSample(38, 91000),
                ZONE to WatchSample(0, 91000), AVG_PACE to WatchSample(480, 91000)))
        assertEquals(extended, Workout.decode(extended.encode()))
        assertEquals("111", extended.readings().first().value)
        assertEquals("110", extended.readings(118000).first().value)
        assertEquals("98", extended.readings(126000).first().value)
        assertEquals(listOf("—", "38", "0", "08:00"), extended.readings(170000).map { it.value })
        assertEquals(workout, Workout.decode(workout.encode()))
    }

    @Test fun averageUsesElapsedAtNativeDistance() {
        val cache = FitbitSamples()
        cache.sync(workout)
        cache.update(mapOf(DISTANCE to 1000), workout.at)
        val merged = cache.attach(workout.copy(distanceElapsed = 10000))
        assertEquals("≈07:00", merged.readings().single { it.name == "Avg pace" }.value)
        val paused = workout.copy(paused = true, at = workout.at + 60000)
        cache.sync(paused)
        assertEquals(merged.readings(), cache.attach(paused).readings())
    }

    @Test fun rejectAmbiguousGroupAndUnknownControls() {
        assertTrue(FitbitMetrics.parse(group("Heart rate", "Steps", "80")).isEmpty())
        assertEquals(Action.PAUSE, workoutAction("Пауза"))
        assertEquals(Action.RESUME, workoutAction("Resume workout"))
        assertNull(workoutAction("End lap"))
    }

    @Test fun sessionCache() {
        val cache = FitbitSamples()
        cache.sync(workout)
        assertTrue(cache.update(mapOf(PULSE to 120, ZONE to 3), 100000))
        assertFalse(cache.update(mapOf(PULSE to 120), 101000))
        cache.update(mapOf(ENERGY to 10), 103000)
        val paused = workout.copy(paused = true)
        cache.sync(paused)
        assertFalse(cache.update(mapOf(ENERGY to 11), 104000))
        cache.sync(workout)
        assertEquals(setOf(ZONE, ENERGY), cache.attach(workout).fitbit.keys)
        cache.sync(workout.copy(ended = true))
        cache.sync(workout.copy(id = "new"))
        assertTrue(cache.attach(workout.copy(id = "new")).fitbit.isEmpty())
    }

    @Test fun paceAndSpeedAreNotDistances() {
        assertNull(FitbitMetrics.field("Pace 5 /km"))
        assertNull(FitbitMetrics.field("Темп 5 на км"))
        assertEquals(SPEED to 161, FitbitMetrics.field("10 miles per hour"))
        assertEquals(SPEED to 161, FitbitMetrics.field("10 mi/h"))
    }

    @Test fun splitDistanceAndPaceUnits() {
        assertEquals(DISTANCE to 1250, FitbitMetrics.field("1,25км"))
        assertEquals(AVG_PACE to 300, FitbitMetrics.field("Average pace 08:03 per mile"))
    }
}
