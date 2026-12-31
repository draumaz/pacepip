package xyz.draumaz.workout

import android.app.Notification
import android.app.NotificationManager
import androidx.core.content.edit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS")
class NotificationTest {
    @Test fun livePauseAndResultRespectUnitsAndHideReadingsOnThePublicCard() {
        val app = RuntimeEnvironment.getApplication()
        val manager = app.getSystemService(NotificationManager::class.java)
        val now = System.currentTimeMillis()
        val workout = Workout(type = "Walking", at = now, elapsed = 310000, bpm = 119, metres = 1609, kcal = 18)
        app.getSharedPreferences("dashboard", 0).edit {
            putBoolean("imperial", true)
            putString("order", "DISTANCE,ENERGY")
        }

        fun card(publicTitle: String): Notification {
            val n = manager.activeNotifications.single().notification
            assertEquals(Notification.VISIBILITY_PRIVATE, n.visibility)
            assertEquals(publicTitle, n.publicVersion.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
            assertNull(n.publicVersion.extras.getCharSequence(Notification.EXTRA_TEXT))
            assertFalse(n.publicVersion.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
            return n
        }

        app.notifyWorkout(workout)
        val live = card("Workout in progress")
        assertTrue(live.timeoutAfter in 1L..STALE)
        assertEquals("Walking", live.extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        assertTrue(live.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        val text = live.extras.getCharSequence(Notification.EXTRA_TEXT).toString()
        assertTrue(text.startsWith("1.00 mi"))
        assertTrue(text.endsWith("18 kcal"))
        assertFalse(text.contains("119"))

        app.notifyWorkout(workout.copy(paused = true))
        val paused = card("Workout paused")
        assertFalse(paused.extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER))
        assertTrue(paused.extras.getCharSequence(Notification.EXTRA_TEXT).toString().startsWith("05:10"))

        app.notifyWorkout(workout.completed(now + 1000))
        card("Workout completed")
        val result = manager.activeNotifications.single()
        assertEquals(workout.id, result.tag)
        assertFalse(result.isOngoing)
        Phone.dismissResult(app, workout.id)
        assertTrue(manager.activeNotifications.isEmpty())
    }
}
