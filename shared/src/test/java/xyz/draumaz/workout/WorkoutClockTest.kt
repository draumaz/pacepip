package xyz.draumaz.workout

import org.junit.Assert.*
import org.junit.Test

class WorkoutClockTest {
    private val wall = 1_800_000_000_000L
    private val boot = 10_000_000L
    private val clock = WorkoutClock()
    private val walk = Workout(type = "Walking", at = wall)

    @Test fun delayedHeartbeatsDoNotLoseTimeToThePhoneStalenessLimit() {
        var state = clock.observe(walk, boot, 0, null)
        var legacy = state
        for (i in 1..11) {
            val delta = i * 1_200_000L / 11
            legacy = legacy.advance(wall + delta)
            state = clock.snapshot(state, wall + delta, boot + delta)
            assertEquals(delta, state.elapsed)
        }
        assertEquals("04:35", duration(legacy.elapsed!!))
        val received = requireNotNull(Workout.decode(state.encode()))
        assertEquals("20:00", duration(received.elapsed!!))
        assertEquals(wall, received.at - received.elapsed)
        assertEquals(wall, received.sampled)
        assertEquals(1_225_000L, received.time(received.at + 600_000))
        assertTrue(received.stale(received.at + STALE + 1))
    }

    @Test fun elapsedIncludesSleepAndIgnoresWallClockChanges() {
        val start = clock.observe(walk, boot, 720_000, null)
        val query = clock.snapshot(start, wall - 180_000, boot + 90_000)
        assertEquals(810_000L, query.elapsed)
        val end = clock.snapshot(start, wall + 500_000, boot + 120_000)
        assertEquals(840_000L, end.completed(end.at).elapsed)
    }

    @Test fun repeatedPostsCannotResetARunningStopwatch() {
        val start = clock.observe(walk, boot, 900_000, null)
        val repost = clock.observe(start, boot + 300_000, 275_000, null)
        assertEquals(1_200_000L, repost.elapsed)
        assertEquals(1_210_000L, clock.observe(repost, boot + 310_000, null, 0).elapsed)
    }

    @Test fun pauseFreezesAtFitbitTimeAndResumeExcludesRest() {
        val start = clock.observe(walk, boot, 100_000, null)
        val paused = clock.observe(start.copy(paused = true), boot + 120_000, 215_000, null)
        assertEquals(215_000L, clock.snapshot(paused, wall + 300_000, boot + 300_000).elapsed)
        val resumed = clock.observe(paused.copy(paused = false), boot + 400_000, 216_000, null)
        assertEquals(816_000L, clock.snapshot(resumed, wall + 1_000_000, boot + 1_000_000).elapsed)
    }

    @Test fun noDurationUntilReportedAndNewSessionHasItsOwnClock() {
        val untimed = clock.observe(walk, boot, null, null)
        assertNull(clock.snapshot(untimed, wall + 1000, boot + 1000).elapsed)
        val estimate = clock.observe(untimed, boot + 2000, null, 900_000)
        assertEquals(900_000L, estimate.elapsed)
        assertEquals(850_000L, clock.observe(estimate, boot + 3000, 850_000, null).elapsed)
        assertEquals(3000L, clock.observe(walk.copy(id = "new"), boot + 4000, 3000, null).elapsed)
    }

    @Test fun missedPauseNeedsTwoConsistentConfirmedScreenDurations() {
        val start = clock.observeScreen(walk, boot, 100000)
        val first = clock.observeScreen(start, boot + 120000, 160000)
        assertEquals(220000L, first.elapsed)
        val resumed = clock.observeScreen(first, boot + 121000, 161000)
        assertEquals(161000L, resumed.elapsed)
        assertEquals(171000L, clock.snapshot(resumed, wall, boot + 131000).elapsed)
    }

    @Test fun firstConfirmedDurationReplacesTheEarlyAnchorEvenIfSlightlyShorter() {
        val initial = clock.observeScreen(walk, boot, 1000, estimated = true)
        val asleep = clock.snapshot(initial, wall + 20000, boot + 20000)
        assertEquals(21000L, asleep.elapsed)
        val confirmed = clock.observeScreen(asleep, boot + 23000, 23000)
        assertEquals(23000L, confirmed.elapsed)
        assertEquals(25000L, clock.snapshot(confirmed, wall + 25000, boot + 25000).elapsed)
        // A later stray value no longer gets to move a verified timer backwards.
        assertEquals(26000L, clock.observeScreen(confirmed, boot + 26000, 11000).elapsed)
    }

    @Test fun strayDurationAfterSleepCannotShortenTimer() {
        val start = clock.observeScreen(walk, boot, 100000)
        assertEquals(220000L, clock.observeScreen(start, boot + 120000, 12000).elapsed)
        assertEquals(221000L, clock.observeScreen(start, boot + 121000, 220000).elapsed)
        assertEquals(222000L, clock.observeScreen(start, boot + 122000, 14000).elapsed)
        assertEquals(240000L, clock.observeScreen(start, boot + 140000, 32000).elapsed)
    }
}
