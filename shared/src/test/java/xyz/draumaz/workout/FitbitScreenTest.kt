package xyz.draumaz.workout

import org.junit.Assert.*
import org.junit.Test

class FitbitScreenTest {
    private val screen = FitbitScreen()
    private val fields = setOf(FitbitField.ENERGY, FitbitField.ZONE)
    private fun read(now: Long, time: String, id: Int = 4, awake: Boolean = true, active: Boolean = false) =
        screen.observe(id, true, false, listOf("19:22", time, "Pace 05:45 /km"), fields, awake, now, active)

    private fun preview(vararg labels: String, workoutPage: Boolean = false, mainPage: Boolean = false) =
        screen.observe(2, workoutPage, mainPage, labels.toList(), emptySet(), true, 0, false)

    private fun confirm(start: Long = 1000, id: Int = 4): FitbitScreen.Update {
        assertNull(read(start, "00:00", id))
        assertNull(read(start + 1000, "00:01", id))
        return requireNotNull(read(start + 2000, "00:02", id))
    }

    @Test fun onlyKnownMenuWindowGetsBriefFasterReadsOnLaunchAndReturn() {
        val windows = FitbitWindows()
        assertTrue(windows.onEvent(12, "exercise.MainActivity", 0))
        assertTrue(windows.onEvent(12, null, 500))
        assertFalse(windows.onEvent(12, null, 2000))
        assertFalse(windows.onEvent(13, "exercise.NoSwipeActivity", 3000))
        assertFalse(windows.onEvent(13, null, 3100))
        assertFalse(windows.onEvent(14, null, 90_000))
        assertTrue(windows.onEvent(12, null, 91_000))
        assertEquals(12, windows.main)
        assertFalse(windows.onEvent(12, null, 93_000))
        assertFalse(windows.onEvent(12, "exercise.NoSwipeActivity", 94_000))
        assertNull(windows.main)
    }

    @Test fun tileMenuThenLoadingThenNamedStartControlInSameWindow() {
        fun main(now: Long, vararg labels: String) = screen.observe(12, false, true, labels.toList(),
            emptySet(), true, now, false)
        assertNull(main(0, "Аэробика", "Ходьба"))
        assertNull(main(580))
        assertNull(main(1020, "Аэробика", "Начать Аэробика"))
        assertEquals("Aerobics", confirm(3500, id = 13).type)
    }

    @Test fun briefStartScreenDoesNotRequireMainActivity() {
        assertNull(preview("Аэробика", "Начать"))
        assertEquals("Aerobics", confirm().type)
        assertNull(confirm(5000, id = 5).type)
    }

    @Test fun startCanAlreadyBeInWorkoutWindow() {
        assertNull(preview("Start walking", workoutPage = true))
        assertEquals("Walking", confirm(id = 2).type)
    }

    @Test fun exerciseListIsNotASelectionEvenWhenMergedIntoOneDescription() {
        preview("Аэробика", "Ходьба", "Начать", mainPage = true)
        assertNull(confirm().type)
        preview("Aerobics, Walking, Start", mainPage = true)
        assertNull(confirm().type)
    }

    @Test fun genericNotificationKindsStillCountAsCompetingExerciseNames() {
        preview("Аэробика", "Йога", "Начать")
        assertNull(confirm().type)
    }

    @Test fun returningToMenuCancelsSelection() {
        preview("Аэробика", "Начать", mainPage = true)
        preview("Тренировки", "Ходьба", "Аэробика", mainPage = true)
        assertNull(confirm().type)
    }

    @Test fun conflictingNamesCancelEvenWithoutMenuHeading() {
        preview("Аэробика", "Начать")
        preview("Аэробика", "Ходьба")
        assertNull(confirm().type)
    }

    @Test fun timerPredatingSelectionKeepsGenericType() {
        preview("Aerobics", "Start")
        read(1000, "04:00")
        read(2000, "04:01")
        assertEquals(FitbitScreen.Update(242000, false), read(3000, "04:02"))
    }

    @Test fun staleSelectionCannotNameANewSession() {
        preview("Aerobics", "Start", mainPage = true)
        assertNull(confirm(16_000).type)
    }

    @Test fun immediateAmbientKeepsTheNameForTheOriginalAdvancingTimer() {
        preview("Аэробика", "Начать", mainPage = true)
        assertNull(read(3000, "00:00", awake = false))
        assertNull(read(120000, "00:00", awake = false))
        assertNull(read(154000, "02:31"))
        assertNull(read(155000, "02:32"))
        assertEquals(FitbitScreen.Update(153000, false, "Aerobics"), read(156000, "02:33"))
        assertNull(confirm(160000, id = 5).type)
    }

    @Test fun dimmingBetweenTicksKeepsProgressAcrossTheFirstAmbientBatch() {
        preview("Аэробика", "Начать", mainPage = true)
        assertNull(read(700, "00:00"))
        assertNull(read(1480, "00:01"))
        assertNull(read(2485, "00:01", awake = false))
        assertEquals(FitbitScreen.Update(6000, false, "Aerobics"), read(8100, "00:06", awake = false))
        assertNull(read(14500, "00:06", awake = false, active = true))
    }

    @Test fun ambientWithoutAnActivityEventNeedsProgressAndASingleNamedStart() {
        fun launch(vararg labels: String): FitbitScreen.Update? {
            val candidate = FitbitScreen()
            candidate.observe(2, false, true, labels.toList(), emptySet(), true, 0, false)
            fun tick(now: Long, time: String) = candidate.observe(4, true, false, listOf("13:36", time),
                fields, false, now, false)
            assertNull(tick(2800, "00:00"))
            assertNull(tick(6100, "00:00"))
            return tick(11000, "00:08")
        }
        assertEquals(FitbitScreen.Update(8000, false, "Walking"), launch("Start", "Walking"))
        assertNull(launch("Start", "Walking", "Aerobics"))
        assertNull(launch("Start"))
        assertNull(launch("Walking"))
    }

    @Test fun namedStartAndNewFitbitActivityCanConfirmASleepingZeroTimer() {
        preview("Аэробика", "Начать", mainPage = true)
        screen.enteredWorkout(4, 1000)
        assertEquals(FitbitScreen.Update(0, false, "Aerobics", estimated = true),
            read(1300, "00:00", awake = false))
        assertNull(read(13000, "00:00", awake = false, active = true))
        assertNull(read(14100, "00:00"))
        assertNull(confirm(20000, id = 5).type)
    }

    @Test fun contentBeforeTheActivityEventCanStillOpenExactlyOnce() {
        preview("Walking", "Start", mainPage = true)
        assertNull(read(1200, "00:00"))
        assertTrue(screen.enteredWorkout(4, 1220))
        assertFalse(screen.enteredWorkout(4, 1380))
        val initial = requireNotNull(read(1500, "00:00"))
        assertEquals("Walking", initial.type)
        assertTrue(initial.estimated)
        assertEquals(300L, initial.elapsed)
        assertNull(read(2100, "00:01", active = true))
    }

    @Test fun immediateDimResyncsOnWakeAndFinishesInTheSameSession() {
        preview("Аэробика", "Начать")
        assertTrue(screen.enteredWorkout(4, 1700))
        val initial = requireNotNull(read(2300, "00:00", awake = false))
        val clock = WorkoutClock()
        val start = clock.observeScreen(Workout(type = requireNotNull(initial.type), at = 2300),
            2300, initial.elapsed, initial.estimated)
        assertNull(read(11000, "00:00", awake = false, active = true))
        assertEquals(18700L, clock.snapshot(start, 21000, 21000).elapsed)
        assertNull(read(22000, "00:20", active = true))
        assertNull(read(23000, "00:21", active = true))
        val update = requireNotNull(read(24000, "00:22", active = true))
        assertFalse(update.estimated)
        val synced = clock.observeScreen(start, 24000, update.elapsed, update.estimated)
        assertEquals(22000L, synced.elapsed)
        assertEquals("Aerobics", synced.type)
        assertEquals(start.id, synced.id)
        assertTrue(screen.observe(2, false, true, listOf("Итоги тренировки"), emptySet(), true,
            25000, true)?.finished == true)
    }

    @Test fun allLaunchSignalsAreRequiredToStartOnOneReading() {
        fun first(names: List<String> = listOf("Aerobics", "Start"), id: Int = 4,
                  metrics: Set<FitbitField> = fields, labels: List<String> = listOf("15:41", "00:00"),
                  entered: Long = 1000, scanned: Long = 1500): FitbitScreen.Update? {
            val candidate = FitbitScreen()
            candidate.observe(2, false, true, names, emptySet(), true, 0, false)
            candidate.enteredWorkout(id, entered)
            return candidate.observe(id, true, false, labels, metrics, false, scanned, false)
        }
        assertNotNull(first())
        assertNull(first(names = listOf("Start", "Walking", "Aerobics")))
        assertNull(first(names = listOf("Start")))
        assertNull(first(names = listOf("Aerobics")))
        assertNull(first(id = 2))
        assertNull(first(metrics = setOf(FitbitField.ENERGY, FitbitField.PULSE)))
        assertNull(first(metrics = setOf(FitbitField.ZONE)))
        assertNull(first(labels = listOf("00:01")))
        assertNull(first(labels = listOf("15:41", "07:02")))
        assertNull(first(labels = listOf("15:41", "00:00", "Начать")))
        assertNull(first(labels = listOf("15:41", "00:00", "Ходьба")))
        assertNull(first(labels = listOf("15:41", "00:00", "Paused")))
        assertNull(first(labels = listOf("15:41", "Pace 00:01 /km")))
        assertNull(first(labels = listOf("15:41", "00:00", "00:01")))
        assertNull(first(entered = 16000, scanned = 16500))
        assertNull(first(scanned = 18000))
    }

    @Test fun frozenTimerAndLocalClockCannotStartAMirrorAfterDimming() {
        preview("Aerobics", "Start")
        fun tick(at: Long, wall: String, duration: String) =
            screen.observe(4, true, false, listOf(wall, duration), fields, false, at, false)
        assertNull(tick(1000, "00:07", "00:00"))
        assertNull(tick(8000, "00:07", "00:00"))
        assertNull(tick(9000, "00:08", "00:00"))
        assertNull(tick(14000, "00:08", "00:01"))
        assertNull(tick(16100, "00:08", "01:00"))
        assertNull(tick(41000, "00:08", "00:40"))
    }

    @Test fun ambientDetectionRejectsPausedUnrelatedAndDismissedScreens() {
        preview("Aerobics", "Start")
        assertNull(read(1000, "00:00"))
        assertNull(screen.observe(4, true, false, listOf("00:06"), setOf(FitbitField.PULSE), false, 7000, false))
        assertNull(screen.observe(4, true, false, listOf("00:07", "Paused"), fields, false, 8000, false))
        assertNull(read(9000, "00:08", awake = false))
        screen.dismiss()
        assertNull(read(10000, "00:09", awake = false))
    }

    @Test fun sleepingLaunchCannotNameADifferentWindowOrARestartedTimer() {
        preview("Аэробика", "Начать", mainPage = true)
        read(2000, "00:00", awake = false)
        assertNull(confirm(4000, id = 5).type)
        preview("Aerobics", "Start", mainPage = true)
        read(2000, "00:00", awake = false)
        assertNull(confirm(120000).type)
    }

    @Test fun firstReadMayArriveAfterTheSelectionExpiresWhenTheWindowOpenedPromptly() {
        preview("Аэробика", "Начать")
        screen.enteredWorkout(4, 1800)
        assertNull(read(29000, "00:27"))
        assertNull(read(30000, "00:28"))
        assertEquals("Aerobics", read(31000, "00:29")?.type)
    }

    @Test fun aSingleTickOrALateRestartDoesNotBorrowTheSelection() {
        preview("Аэробика", "Начать")
        read(1400, "00:00")
        assertNull(read(3000, "00:01", awake = false))
        assertNull(read(5500, "00:01", awake = false))
        assertNull(confirm(11000).type)
    }

    @Test fun leavingTheSleepingLaunchThroughTheMenuDropsItsName() {
        preview("Аэробика", "Начать", mainPage = true)
        read(2000, "00:00", awake = false)
        screen.observe(2, false, true, listOf("Тренировки"), emptySet(), false, 67000, false)
        read(68000, "01:06")
        read(69000, "01:07")
        assertNull(read(70000, "01:08")?.type)
    }

    @Test fun dismissedSelectionCannotNameANewSession() {
        preview("Walking", "Start", mainPage = true)
        screen.dismiss()
        assertNull(confirm(id = 5).type)
    }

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

    @Test fun elapsedTimeIsNotALap() {
        repeat(2) { assertNull(read(it * 1000L, "Elapsed time: 00:0$it")) }
        assertEquals(2000L, read(2000, "Elapsed time: 00:02")?.elapsed)
        repeat(4) { assertNull(read(3000L + it * 1000, "Lap time: 00:0$it", id = 5)) }
    }

    @Test fun aReturnToTheWorkoutIsNotASummary() {
        assertNull(screen.observe(2, false, true, listOf("Вернуться к тренировке"),
            emptySet(), true, 1000, true))
    }

    @Test fun localisedTileLaunchesConfirmTypesWithoutInferringFromLists() {
        val names = mapOf("Прогулка" to "Walking", "Бег" to "Running", "Езда на велосипеде" to "Cycling",
            "Силовая тренировка" to "Strength", "Плавание" to "Swimming", "Йога" to "Yoga",
            "Weight training" to "Strength", "Spinning" to "Cycling", "Treadmill" to "Running")
        names.entries.forEachIndexed { index, (label, expected) ->
            preview("Начать", label)
            assertEquals(expected, confirm(id = 120 + index).type)
        }
        preview("Начать", "Ходьба и Бег")
        assertNull(confirm().type)
    }
}
