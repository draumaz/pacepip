package xyz.draumaz.workout

import android.Manifest.permission
import android.os.Build
import androidx.health.services.client.data.DataPointContainer
import androidx.health.services.client.data.DataType
import androidx.health.services.client.data.SampleDataPoint
import androidx.health.services.client.data.IntervalDataPoint
import androidx.health.services.client.data.HeartRateAccuracy
import java.time.Duration
import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class WatchHealthTest {
    @Test fun batchedWatchDataReachesPhoneDecoder() {
        val start = Duration.ofSeconds(10)
        val middle = Duration.ofSeconds(15)
        val end = Duration.ofSeconds(20)
        val offWrist = HeartRateAccuracy(HeartRateAccuracy.SensorStatus.NO_CONTACT)
        val batch = DataPointContainer(listOf(
            SampleDataPoint(DataType.HEART_RATE_BPM, 111.0, middle),
            SampleDataPoint(DataType.HEART_RATE_BPM, 160.0, end, accuracy = offWrist),
            IntervalDataPoint(DataType.STEPS, 9L, middle, end),
            IntervalDataPoint(DataType.STEPS, 7L, start, middle),
            IntervalDataPoint(DataType.DISTANCE, 16.0, start, end),
            IntervalDataPoint(DataType.CALORIES_DAILY, 342.0, Duration.ZERO, end),
            IntervalDataPoint(DataType.CALORIES_DAILY, 340.0, Duration.ZERO, middle)
        ))
        val metrics = PassiveMetrics(start.toMillis())
        metrics.ingest(batch, end.toMillis())
        val state = Workout(type = "Walking", at = 100000, elapsed = 10000,
            passive = metrics.snapshot(100000, end.toMillis()))
        val received = requireNotNull(Workout.decode(state.encode()))
        assertEquals(WatchSample(111, 95000), received.passive[Metric.HEART_RATE])
        assertEquals(16, received.passive[Metric.STEPS]?.value)
        assertEquals(16, received.passive[Metric.DISTANCE]?.value)
        assertEquals(2, received.passive[Metric.CALORIES]?.value)
        assertEquals(4, received.readings().size)
    }

    // Use a dedicated Wear AVD with motion permission granted. Never register a
    // second callback in a process that may be mirroring a physical workout.
    @Test fun passiveRegistrationFollowsSession() {
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        val context = instrumentation.targetContext
        assumeTrue(Build.HARDWARE.startsWith("ranchu") || Build.HARDWARE.startsWith("goldfish"))
        assumeTrue(context.allowed(permission.ACTIVITY_RECOGNITION))
        val client = WatchHealth(context) {}
        val walk = Workout(type = "Walking", at = System.currentTimeMillis())
        fun sync(workout: Workout?) = instrumentation.runOnMainSync { client.sync(workout) }
        fun awaitRegistration() {
            val status = runBlocking {
                withTimeout(15_000) {
                    WatchHealth.status.first { it != "Checking watch sensors…" }
                }
            }
            assertTrue(status, status == "Waiting for watch readings" || status == "Receiving watch data")
        }
        try {
            sync(Workout.demo(walk.at))
            assertEquals("Metrics idle", WatchHealth.status.value)
            sync(walk)
            awaitRegistration()
            sync(walk.copy(paused = true))
            assertEquals("Metrics paused", WatchHealth.status.value)
            sync(walk)
            awaitRegistration()
            sync(walk.copy(ended = true))
            assertEquals("Metrics idle", WatchHealth.status.value)
        } finally {
            sync(null)
        }
    }
}
