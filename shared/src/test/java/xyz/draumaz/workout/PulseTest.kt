package xyz.draumaz.workout

import org.junit.Assert.*
import org.junit.Test

class PulseTest {
    @Test fun zonesRequireAnExplicitLabelOnTheMatchingReading() {
        assertEquals(PulseZone.LIGHT, PulseZone.from(listOf("Пульс в ударах в минуту: 73 Низкая нагрузка"), 73))
        assertEquals(PulseZone.MODERATE, PulseZone.from(listOf("Heart rate 140 bpm Moderate"), 140))
        assertEquals(PulseZone.VIGOROUS, PulseZone.from(listOf("Пульс: 140 Высокая нагрузка"), 140))
        assertEquals(PulseZone.PEAK, PulseZone.from(listOf("Heart rate 176 bpm Peak"), 176))
        assertNull(PulseZone.from(listOf("Heart rate 140 bpm", "Peak"), 140))
        assertNull(PulseZone.from(listOf("Average heart rate 140 bpm Peak"), 140))
        assertNull(PulseZone.from(listOf("Heart rate 140 bpm Peak"), 141))
        assertNull(PulseZone.from(listOf("Затраченная энергия 140 ккал"), 140))
    }

    @Test fun zoneExpiresEvenWhenFallbackIsFreshAndClearsAtPause() {
        val samples = FitbitSamples()
        val live = Workout(type = "Walking", at = 1000, bpm = 120, sampled = 30000)
        samples.sync(live)
        samples.update(mapOf(FitbitField.PULSE to 87), 1000, PulseZone.LIGHT)
        val packet = samples.attach(live)
        assertEquals(PulseZone.LIGHT, packet.visibleZone(1000))
        assertEquals(87, packet.freshPulse(1000)?.value)
        assertNull(packet.visibleZone(30000))
        assertEquals(120, packet.freshPulse(30000)?.value)
        samples.sync(live.copy(paused = true))
        assertNull(samples.attach(live).pulseZone)
    }

    @Test fun traceSkipsStaleDuplicateAndPausedValuesAndDoesNotLeakBetweenSessions() {
        val trace = PulseTrace()
        val live = Workout(type = "Walking", at = 0, bpm = 85, elapsed = 0)
        trace.record(live)
        trace.record(live.advance(2000))
        trace.record(live.copy(paused = true, sampled = 3000, at = 3000, elapsed = 3000))
        trace.record(live.copy(at = 50000, elapsed = 50000, sampled = 4000))
        val last = live.copy(at = 52000, elapsed = 52000, sampled = 49000, bpm = 120)
        trace.record(last)
        assertEquals(listOf(PulsePoint(0, 85), PulsePoint(49, 120)), trace.attach(last).trace)
        assertTrue(trace.attach(last.copy(id = "new")).trace.isEmpty())
        trace.clear()
        assertTrue(trace.attach(last).trace.isEmpty())
    }

    @Test fun longTracesFitInOneFinalPacketAndKeepBothEnds() {
        val trace = PulseTrace()
        val live = Workout(type = "Walking", at = 0, bpm = 85, elapsed = 0)
        for (i in 0L..36000L) {
            trace.record(live.copy(at = i * 1000, elapsed = i * 1000, sampled = i * 1000))
        }
        val final = trace.attach(live.copy(elapsed = 36000000).completed(0))
        assertTrue(final.trace.size in 180..PulseTrace.LIMIT)
        assertEquals(0, final.trace.first().second)
        assertTrue(final.trace.last().second >= 35744)
        assertEquals(final, Workout.decode(final.encode()))
        assertTrue(final.encode().size < 2048)
    }

    @Test fun correctedTimerDiscardsFuturePointsAndKeepsRecordingImmediately() {
        val trace = PulseTrace()
        val start = Workout(type = "Aerobics", at = 1000, bpm = 95, elapsed = 1000)
        trace.record(start)
        // A missed pause briefly pushed the locally projected clock a minute ahead.
        trace.record(start.copy(at = 70000, sampled = 70000, elapsed = 70000, bpm = 160))
        val corrected = start.copy(at = 71000, sampled = 71000, elapsed = 11000, bpm = 112)
        trace.record(corrected)
        val expected = listOf(PulsePoint(1, 95), PulsePoint(11, 112))
        assertEquals(expected, trace.attach(corrected).trace)
        assertEquals(expected, trace.attach(corrected.copy(elapsed = 72000)).trace)
    }
}
