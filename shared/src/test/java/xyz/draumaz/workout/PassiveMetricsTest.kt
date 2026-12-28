package xyz.draumaz.workout

import org.junit.Assert.*
import org.junit.Test

class PassiveMetricsTest {
    private val metrics = PassiveMetrics(1000L)
    private val walk = Workout(type = "Walking", at = 100_000, elapsed = 60_000)

    @Test fun sampleTimesSurviveTransportAndHeartbeat() {
        metrics.heartRate(1200, 121.6)
        val state = walk.copy(passive = metrics.snapshot(walk.at, 2200))
        assertEquals(WatchSample(122, 99_000), state.passive[Metric.HEART_RATE])
        assertEquals(state, Workout.decode(state.encode()))
        assertEquals(walk, Workout.decode(walk.encode()))
        assertNull(Workout.decode(state.encode().dropLast(1).toByteArray()))
        assertTrue(state.advance(walk.at + STALE).readings().isEmpty())
    }

    @Test fun delayedBatchNeverRefreshesAnOldPulse() {
        metrics.heartRate(1100, 130.0)
        metrics.heartRate(1050, 140.0)
        metrics.heartRate(2000, Double.NaN)
        metrics.heartRate(3000, 0.0)
        assertEquals(130, metrics.snapshot(4000, 4000)[Metric.HEART_RATE]?.value)
        metrics.interval(Metric.STEPS, 2000, 30_000, 15.0)
        assertEquals(setOf(Metric.STEPS), metrics.snapshot(30_000, 30_000).keys)
    }

    @Test fun duplicatesOverlapsAndPreSessionIntervalsAreIgnored() {
        metrics.interval(Metric.DISTANCE, 500, 1500, 150.0)
        metrics.interval(Metric.DISTANCE, 1500, 2000, 3.4)
        metrics.interval(Metric.DISTANCE, 1500, 2000, 3.4)
        metrics.interval(Metric.DISTANCE, 1999, 3000, 99.0)
        metrics.interval(Metric.DISTANCE, 2000, 3000, 3.4)
        assertEquals(7, metrics.snapshot(3000, 3000)[Metric.DISTANCE]?.value)
    }

    @Test fun pauseExcludesMotionAndRebasesEnergy() {
        metrics.dailyCalories(1000, 1320.0)
        metrics.dailyCalories(2000, 1322.0)
        metrics.interval(Metric.STEPS, 1000, 2000, 20.0)
        metrics.heartRate(1800, 140.0)
        metrics.resume(8000)
        metrics.dailyCalories(7000, 1350.0)
        metrics.dailyCalories(9000, 1400.0)
        metrics.dailyCalories(10000, 1401.0)
        metrics.interval(Metric.STEPS, 2000, 9000, 100.0)
        metrics.interval(Metric.STEPS, 9000, 10000, 5.0)
        val totals = metrics.snapshot(10000, 10000)
        assertEquals(25, totals[Metric.STEPS]?.value)
        assertEquals(3, totals[Metric.CALORIES]?.value)
        assertNull(totals[Metric.HEART_RATE])
    }

    @Test fun dailyCounterResetDoesNotCountAnEntireDay() {
        metrics.dailyCalories(1000, 1820.0)
        assertTrue(metrics.snapshot(1000, 1000).isEmpty())
        metrics.dailyCalories(2000, 1824.0)
        metrics.dailyCalories(3000, 0.0)
        metrics.dailyCalories(2000, 1824.0)
        metrics.dailyCalories(4000, 2.0)
        assertEquals(6, metrics.snapshot(4000, 4000)[Metric.CALORIES]?.value)
    }

    @Test fun freshFitbitReadingsWinIndividually() {
        val session = walk.copy(bpm = 135, sampled = walk.at - 20_000, passive = mapOf(
            Metric.HEART_RATE to WatchSample(122, walk.at),
            Metric.DISTANCE to WatchSample(200, walk.at),
            Metric.STEPS to WatchSample(245, walk.at)))
        assertEquals("135", session.readings().first().value)
        assertEquals("122", session.readings(walk.at + 6000).first().value)
        assertEquals("≈05:00", session.readings().single { it.name == "Avg pace" }.value)
        assertTrue(session.readings().last().value.startsWith("≈"))
        assertEquals(listOf("Heart rate"), session.copy(type = "Cycling").readings().map { it.name })
    }

    @Test fun delayedDistanceUsesMatchingElapsedTime() {
        val session = walk.copy(passive = mapOf(Metric.DISTANCE to WatchSample(100, walk.at - 10000)))
        assertEquals("≈08:20", session.readings().last().value)
        assertEquals(session.readings(), session.advance(walk.at + 5000).readings())
    }

    @Test fun calorieGapKeepsTotalAndReservesPulseSlot() {
        val session = walk.copy(type = "Aerobics", expected = setOf(Metric.HEART_RATE, Metric.CALORIES))
        assertEquals(listOf("—", "—"), session.readings().map { it.value })
        metrics.dailyCalories(1000, 100.0)
        metrics.dailyCalories(2000, 104.0)
        metrics.heartRate(2000, 79.0)
        val later = session.copy(passive = metrics.snapshot(100000, 62000))
        assertEquals(listOf("—", "≈4"), later.readings().map { it.value })
        assertEquals(40000L, later.readings().last().lastSample)
        assertEquals(later, Workout.decode(later.encode()))
        metrics.dailyCalories(63000, 107.0)
        assertEquals(7, metrics.snapshot(101000, 63000)[Metric.CALORIES]?.value)
        assertTrue(PassiveMetrics(64000).snapshot(102000, 64000).isEmpty())
    }

    @Test fun distanceAndPaceHoldThroughPause() {
        val session = walk.copy(expected = Metric.entries.toSet(), distanceElapsed = 60000,
            passive = mapOf(Metric.DISTANCE to WatchSample(200, walk.at), Metric.STEPS to WatchSample(225, walk.at)))
        val later = session.copy(paused = true, at = walk.at + 90000)
        assertEquals(5, later.readings().size)
        assertEquals(session.readings(), later.readings())
        assertEquals(session, Workout.decode(session.encode()))
        assertEquals("≈05:00", later.copy(paused = false).readings()[3].value)
    }
}
