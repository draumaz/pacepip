package xyz.draumaz.workout

import androidx.test.platform.app.InstrumentationRegistry
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test

class HistoryTest {
    @Test fun finalPacketsAreUniqueOrderedAndRemovable() = runBlocking {
        val history = History.get(InstrumentationRegistry.getInstrumentation().targetContext)
        val time = System.currentTimeMillis()
        val live = Workout(type = "Walking", at = time, elapsed = 230000, metres = 300)
        val first = live.completed(time)
        val second = Workout(type = "Running", at = time, elapsed = 1200000, kcal = 105)
            .completed(time + 1).copy(manualStop = true)
        val demo = Workout.demo(time).completed(time)
        val pending = live.copy(id = "test-" + live.id)
        val ids = setOf(first.id, second.id, demo.id, pending.id)
        try {
            history.save(demo)
            history.save(pending)
            history.save(second)
            history.save(first)
            history.save(first)
            val saved = withTimeout(5000) { history.results.first { rows -> rows.any { it.id == first.id } } }
            assertEquals(listOf(second, first), saved.filter { it.id in ids })
        } finally {
            ids.forEach(history::remove)
            withTimeout(5000) { history.results.first { rows -> rows.none { it.id in ids } } }
        }
    }
}
