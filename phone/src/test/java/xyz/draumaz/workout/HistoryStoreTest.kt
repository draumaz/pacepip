package xyz.draumaz.workout

import android.net.Uri
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class HistoryStoreTest {
    @Test fun upgradeMergeRollbackDeleteRedeliveryAndUndo() = runBlocking {
        val app = RuntimeEnvironment.getApplication()
        val original = Workout(type = "Aerobics", at = 100, elapsed = 4000).completed(100)
        val next = Workout(type = "Walking", at = 200, elapsed = 10000,
            trace = listOf(PulsePoint(2, 80), PulsePoint(6, 89))).completed(200)
        // A database with exactly the 1.0.0 schema must upgrade in place.
        app.openOrCreateDatabase("workouts.db", 0, null).use { db ->
            db.execSQL("CREATE TABLE workouts(id TEXT PRIMARY KEY, finished INTEGER NOT NULL, packet BLOB NOT NULL)")
            db.execSQL("INSERT INTO workouts VALUES(?,?,?)", arrayOf(original.id, original.at, original.encode()))
            db.version = 1
        }
        val history = History.get(app)
        val file = File(app.cacheDir, "transfer.pacepip")
        val uri = Uri.fromFile(file)
        suspend fun results() = withTimeout(5000) { history.results.first() }
        assertEquals(listOf(original), results())
        history.save(next)
        history.save(next.copy(type = "Workout"))
        history.save(next.copy(id = "live", ended = false))
        history.save(next.copy(id = "demo", demo = true))
        assertEquals(listOf(next.copy(trace = emptyList()), original), results())
        assertEquals(next, history.load(next.id))
        assertEquals(2, history.exportTo(uri))
        val bytes = file.readBytes()
        history.remove(next.id)
        history.save(next)
        assertEquals(listOf(original), results())
        file.writeBytes(bytes.copyOf(bytes.lastIndex))
        assertTrue(runCatching { history.importFrom(uri) }.isFailure)
        assertEquals(listOf(original), results())
        file.writeBytes(bytes)
        assertEquals(History.Merge(1, 1), history.importFrom(uri))
        assertEquals(History.Merge(0, 2), history.importFrom(uri))
        assertEquals(listOf(next.copy(trace = emptyList()), original), results())
        assertEquals(next, history.load(next.id))
        history.remove(original.id)
        history.undo(original)
        assertEquals(listOf(next.copy(trace = emptyList()), original), results())
        assertEquals(next, history.load(next.id))
    }
}
