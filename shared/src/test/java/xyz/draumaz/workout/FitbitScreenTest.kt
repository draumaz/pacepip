package xyz.draumaz.workout

import org.junit.Assert.*
import org.junit.Test

class FitbitScreenTest {
    private val screen = FitbitScreen()
    private val fields = setOf(FitbitField.ENERGY, FitbitField.ZONE)
    private fun read(now: Long, time: String, id: Int = 4, awake: Boolean = true, active: Boolean = false) =
        screen.observe(id, true, false, listOf("19:22", time, "Pace 05:45 /km"), fields, awake, now, active)

    @Test fun needsFieldsAndTwoTicksAndIgnoresWallTime() {
        screen.observe(2, false, true, listOf("Аэробика", "Начать"), emptySet(), true, 0, false)
        assertNull(read(1000, "00:00"))
        assertNull(read(2100, "00:01"))
        assertEquals(FitbitScreen.Update(2000, false, "Aerobics"), read(3200, "00:02"))
        assertNull(read(4200, "00:02", awake = false, active = true))
        assertNull(read(129000, "00:02", awake = false, active = true))
        assertNull(read(130000, "02:09", active = true))
        assertNull(read(131000, "02:10", active = true))
        assertEquals(131000L, read(132000, "02:11", active = true)?.elapsed)
    }

    @Test fun noSessionFromMenusMinuteRolloverOrPace() {
        for (i in 0..8) {
            val labels = listOf(if (i < 2) "10:30" else "10:31", "Темп 04:0$i", "Pace 6:0$i")
            assertNull(screen.observe(1, true, false, labels, fields, true, i * 1000L, false))
            assertNull(screen.observe(1, false, true, listOf("00:0$i"), fields, true, i * 1000L, false))
        }
    }

    @Test fun controlsAndAmbientPauseAreNotAnEnd() {
        fun control(s: String, awake: Boolean = true) = screen.observe(4, true, false, listOf(s),
            emptySet(), awake, 1000, true)
        assertEquals(true, control("Возобновить приостановленную тренировку")?.paused)
        assertEquals(true, control("приостановлено", false)?.paused)
        assertEquals(false, control("Приостановить тренировку")?.paused)
        assertEquals(true, control("Resume workout")?.paused)
        assertEquals(false, control("Pause exercise")?.paused)
        assertNull(control("End workout"))
        assertNull(screen.observe(2, false, true, listOf("19:23"), emptySet(), true, 2000, true))
        assertTrue(screen.observe(2, false, true, listOf("Отчет о тренировке"), emptySet(), true, 3000, true)!!.finished)
    }

    @Test fun dismissSuppressesSameWindowButAllowsAnotherSession() {
        read(0, "0:59:59")
        read(1000, "1:00:00")
        assertEquals(3601000L, read(2000, "1:00:01")?.elapsed)
        screen.dismiss()
        repeat(4) { assertNull(read(3000L + it * 1000, "1:00:0${it + 2}")) }
        read(8000, "00:01", id = 5)
        read(9000, "00:02", id = 5)
        assertEquals(3000L, read(10000, "00:03", id = 5)?.elapsed)
    }

    @Test fun stopIsDistinctFromEndingFitbitAndSurvivesTransport() {
        val w = Workout(type = "Workout", at = 1000, paused = true, actions = setOf(Action.STOP_MIRROR))
        assertTrue(w.allows(Command(w.id, Action.STOP_MIRROR, 1000), 1000))
        assertFalse(w.allows(Command(w.id, Action.END, 1000), 1000))
        val result = w.completed(1000).copy(manualStop = true)
        assertEquals(result, Workout.decode(result.encode()))
        assertEquals(w, Workout.decode(w.encode()))
    }
}
