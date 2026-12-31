package xyz.draumaz.workout

import org.junit.Assert.*
import org.junit.Test

class WorkoutTest {
    private val now = 100000L
    private val run = Workout.demo(now)
    private val end = Command(run.id, Action.END, now)

    @Test fun finishedResultsFreezeTheLastReadingsAndClock() {
        val session = run.copy(
            fitbit = mapOf(FitbitField.ZONE to WatchSample(0, now),
                FitbitField.ENERGY to WatchSample(61, now), FitbitField.PULSE to WatchSample(124, now)),
            passive = mapOf(Metric.STEPS to WatchSample(872, now - 1000)))
        val result = requireNotNull(Workout.decode(session.completed(now + 4500).encode()))
        assertTrue(result.ended)
        assertTrue(result.actions.isEmpty())
        assertFalse(result.allows(end, now + 4500))
        assertEquals(run.elapsed!! + 4500, result.time(now + EXPIRY))
        val readings = result.readings(now + EXPIRY).associateBy { it.name }
        assertEquals("124", readings["Heart rate"]?.value)
        assertEquals("61", readings["Energy"]?.value)
        assertEquals("0", readings["Active Zone Minutes"]?.value)
        assertEquals("≈872", readings["Steps"]?.value)
        assertTrue(readings.values.all { it.lastSample == null })
    }

    @Test fun partialEndUsesOnlyMissingSamplesFromTheSameSession() {
        val previous = run.copy(fitbit = mapOf(FitbitField.ENERGY to WatchSample(8, now),
            FitbitField.ZONE to WatchSample(3, now)))
        val end = run.completed(now + 1000).copy(fitbit = mapOf(FitbitField.ENERGY to WatchSample(9, now + 1000)))
        val final = end.withFinalSamples(previous)
        assertEquals(9, final.fitbit[FitbitField.ENERGY]?.value)
        assertEquals(3, final.fitbit[FitbitField.ZONE]?.value)
        assertEquals(end, end.withFinalSamples(previous.copy(id = "other")))
    }

    @Test fun pausedFinishDoesNotCountRestOrShowMissingData() {
        val paused = Workout(type = "Walking", at = now, elapsed = 50000, paused = true,
            actions = setOf(Action.RESUME, Action.END), expected = Metric.entries.toSet())
        val result = paused.completed(now + 10000)
        assertEquals(50000L, result.elapsed)
        assertFalse(result.paused)
        assertTrue(result.readings().isEmpty())
    }

    @Test fun roundTrip() {
        assertEquals(run, Workout.decode(run.encode()))
        assertEquals(end, Command.decode(end.encode()))
        assertNull(Workout.decode(byteArrayOf(1, 0, 3)))
        assertNull(Command.decode(byteArrayOf()))
    }

    @Test fun commandsRequireValidSessionAndClock() {
        assertTrue(run.allows(end, now))
        assertFalse(run.allows(end.copy(session = "other"), now))
        assertFalse(run.allows(end, now + 8100))
        assertFalse(run.allows(end, now - 3100))
        assertFalse(run.copy(ended = true).allows(end, now))
        assertFalse(run.copy(actions = emptySet()).allows(end, now))
        assertFalse(run.allows(end.copy(action = Action.RESUME), now))
    }

    @Test fun pauseResume() {
        val paused = run.simulate(now + 1000, Action.PAUSE)
        assertEquals(928000L, paused.time(now + 9000))
        val resumed = paused.simulate(now + 9000, Action.RESUME)
        assertEquals(929000L, resumed.time(now + 10000))
        assertTrue(resumed.simulate(now + 11000, Action.END).ended)
    }

    @Test fun staleHeartbeat() {
        assertTrue(run.stale(now + STALE + 1))
        assertEquals(run.elapsed!! + STALE, run.time(now + 3 * STALE))
        assertEquals(now, run.advance(now + 5000).sampled)
    }

    @Test fun delayedUpdatesKeepTheOriginalExpiryDeadline() {
        assertEquals(STALE, run.remainingFreshness(now - 3000))
        assertEquals(1000L, run.remainingFreshness(now + STALE - 1000))
        assertEquals(0L, run.remainingFreshness(now + STALE + 1))
        assertTrue(run.stale(now + STALE))
        assertFalse(run.allows(end.copy(at = now + STALE), now + STALE))
    }

    @Test fun unitsAndUnknowns() {
        val data = parseMetrics(run, "5,3 km · 156 bpm · 290 kcal", now)
        assertEquals(5300, data.metres)
        assertEquals(156, data.bpm)
        assertEquals(290, data.kcal)
        assertEquals(1609, parseMetrics(run, "1 mi", now).metres)
        assertNull(parseMetrics(run, "12 km/h", now).metres)
        assertTrue(parseMetrics(run, "workout", now).readings().isEmpty())
    }

    @Test fun localizedFitbitNotifications() {
        assertEquals("Walking", fitbitWorkoutKind("Ходьба", "workout", "com.fitbit.services.WhsService"))
        assertEquals("Aerobics", fitbitWorkoutKind("Аэробика", "workout", null))
        assertEquals("散歩", fitbitWorkoutKind("散歩", "workout", null, "散歩"))
        assertEquals("Running", fitbitWorkoutKind("Бег", "workout", null))
        assertEquals("Workout", fitbitWorkoutKind("散歩", "workout", null))
        assertEquals("Workout", fitbitWorkoutKind("", null, "com.fitbit.services.WhsService"))
        assertNull(fitbitWorkoutKind("Step goal", "status", "steps"))
    }

    @Test fun labelledTimer() {
        assertEquals(37000L, reportedDuration("Elapsed: 00:37"))
        assertEquals(3723000L, reportedDuration("Duration 1:02:03"))
        assertNull(reportedDuration("Pace 05:30 /km"))
    }

    @Test fun clockAndMetricFormatting() {
        assertEquals("00:08", duration(8000))
        assertEquals("1:02:03", duration(3723000))
        assertEquals("05:30", run.copy(metres = 1000, elapsed = 330000).readings().last().value)
        assertEquals("Avg speed", run.copy(type = "Cycling").readings().last().name)
    }

    @Test fun notificationSpeedIsNotDistance() {
        assertNull(parseMetrics(run, "Speed 12 km / h", now).metres)
        assertNull(parseMetrics(run, "Speed 6 miles per hour", now).metres)
        assertEquals(12.0, parseMetrics(run, "Speed 12 km / h", now).speedKph)
    }

    @Test fun notificationPaceIsNotDistance() {
        assertNull(parseMetrics(run, "Pace 05:30 / km", now).metres)
        assertNull(parseMetrics(run, "Pace 05:30 km", now).metres)
        assertEquals(1500, parseMetrics(run, "Pace 05:30 km · Distance:1.5 km", now).metres)
        assertEquals(120, parseMetrics(run, "Pulse:120 bpm", now).bpm)
    }

    @Test fun nativeNotificationDistanceIgnoresPassiveTiming() {
        val session = run.copy(metres = 1000, elapsed = 300000,
            passive = mapOf(Metric.DISTANCE to WatchSample(750, now - 60000)),
            distanceElapsed = 240000)
        assertEquals("05:00", session.readings().single { it.name == "Avg pace" }.value)
    }
}
