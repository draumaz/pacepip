package xyz.draumaz.workout

import java.io.ByteArrayOutputStream
import org.junit.Assert.*
import org.junit.Test

class ResultTest {
    private val now = 1234567890L
    private val live = Workout(type = "Running", at = now, elapsed = 100000,
        fitbit = mapOf(FitbitField.PULSE to WatchSample(125, now)),
        pulseZone = PulseZone.MODERATE, trace = listOf(PulsePoint(0, 90), PulsePoint(100, 125)))
    private val result = live.completed(now).copy(manualStop = true)

    private fun archive(vararg entries: Workout) = ByteArrayOutputStream().apply {
        HistoryArchive.write(this, entries.size, entries.asSequence())
    }.toByteArray()

    @Test fun packetsRequireMatchingPathAndRealEnd() {
        val path = RESULTS + result.id
        assertEquals(result, resultPacket(path, result.encode()))
        assertNull(resultPacket(path + "1", result.encode()))
        assertNull(resultPacket(path, live.encode()))
        assertNull(resultPacket(path, result.copy(demo = true).encode()))
        assertNull(resultPacket(path, ByteArray(1000000)))
        assertNull(resultPacket(RESULTS + "bad", result.copy(id = "bad").encode()))
    }

    @Test fun oldResultsAreStoredWithoutHijackingANewerSession() {
        assertFalse(shouldPresentResult(result, now + 100000, now, null, null))
        assertTrue(shouldPresentResult(result, now + 100000, now, result.id, null))
        assertTrue(shouldPresentResult(result, now + 100000, now, null, result.id))
        assertFalse(shouldPresentResult(result, now, now, "other", result.id))
        assertFalse(shouldPresentResult(result, now, now, null, "other"))
        assertFalse(shouldPresentResult(result, now, now + 1, null, null))
        assertTrue(shouldPresentResult(result, now, now, null, null))
        assertFalse(shouldPresentResult(live, now, now, live.id, null))
    }

    @Test fun versionOnePacketWithNoSuffixStillDecodes() {
        val original = Workout(type = "Walking", at = now).completed(now)
        val bytes = original.encode()
        assertEquals(original, Workout.decode(bytes))
        val withManualStop = original.copy(manualStop = true).encode()
        assertEquals(original, Workout.decode(withManualStop.copyOf(withManualStop.size - 1)))
        assertEquals(bytes.size + 13, withManualStop.size)
    }

    @Test fun archiveKeepsManualStopsAndGraphs() {
        val second = Workout(type = "Аэробика", at = now).completed(now)
        val records = mutableListOf<Workout>()
        assertEquals(2, HistoryArchive.read(archive(result, second).inputStream(), records::add))
        assertEquals(listOf(result, second), records)
        assertEquals(0, HistoryArchive.read(archive().inputStream(), records::add))
    }

    @Test fun damagedExtraAndDuplicateRecordsAreRejected() {
        val original = archive(result)
        val corrupt = original.clone().apply { this[lastIndex]++ }
        for (bytes in listOf(original.copyOf(10), original.copyOf(original.lastIndex), corrupt,
                original + 0.toByte(), archive(result, result))) {
            assertThrows(Exception::class.java) { HistoryArchive.read(bytes.inputStream()) {} }
        }
    }

    @Test fun onlyRealFinalSummariesCanBeExported() {
        for (record in listOf(live, result.copy(demo = true), result.copy(id = "a/b"),
            result.copy(type = "bad\nname"), result.copy(actions = setOf(Action.END)),
            result.copy(trace = listOf(PulsePoint(1000, 77))))) {
            assertThrows(IllegalArgumentException::class.java) { archive(record) }
        }
    }
}
