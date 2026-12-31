package xyz.draumaz.workout

import android.app.NotificationManager
import android.os.Looper
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DeliveryTest {
    @Test fun lateAndRepeatedResultsAreAcknowledgedWithoutTakingOver() {
        val app = RuntimeEnvironment.getApplication()
        val history = History.get(app)
        val notifications = app.getSystemService(NotificationManager::class.java)
        val now = System.currentTimeMillis()
        val earlier = Workout(type = "Walking", at = now - 600000, elapsed = 210000).completed(now - 600000)
        val live = Workout(type = "Aerobics", at = now, elapsed = 12000, bpm = 129)
        val result = live.completed(now + 1)
        var ack = 0
        fun rows(): List<Workout> {
            val rows = runBlocking { withTimeout(5000) { history.results.first() } }
            shadowOf(Looper.getMainLooper()).idle()
            return rows
        }

        Phone.receive(app, live, "watch")
        Phone.receive(app, earlier, "watch") { ack++ }
        Phone.receive(app, earlier, "watch") { ack++ }
        assertEquals(0, ack)
        assertEquals(listOf(earlier), rows())
        assertEquals(2, ack)
        assertEquals(live.id, Phone.workout.value?.id)
        assertEquals(2, notifications.activeNotifications.size)
        assertTrue(notifications.activeNotifications.any { it.id == 1 && it.isOngoing })
        assertTrue(notifications.activeNotifications.any { it.tag == earlier.id })
        Phone.dismissResult(app, earlier.id)
        Phone.receive(app, earlier, "watch") { ack++ }
        rows()
        assertEquals(3, ack)
        assertEquals(1, notifications.activeNotifications.size)

        Phone.receive(app, result, "watch") { ack++ }
        Phone.receive(app, live, "watch")
        assertEquals(listOf(result.id, earlier.id), rows().map { it.id })
        assertEquals(4, ack)
        assertTrue(Phone.workout.value?.ended == true)
        assertEquals(result.id, notifications.activeNotifications.single().tag)
        history.remove(result.id)
        rows()
        assertTrue(notifications.activeNotifications.isEmpty())
        Phone.receive(app, result, "watch") { ack++ }
        assertEquals(listOf(earlier), rows())
        assertEquals(5, ack)
        assertTrue(notifications.activeNotifications.isEmpty())
    }
}
