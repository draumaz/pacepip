package xyz.draumaz.workout

import com.google.android.gms.tasks.TaskCompletionSource
import com.google.android.gms.wearable.PutDataRequest
import java.io.File
import java.io.IOException
import java.util.concurrent.Executor
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class ResultOutboxTest {
    private val direct = Executor { it.run() }
    private val app get() = RuntimeEnvironment.getApplication()
    private val result = Workout(type = "Aerobics", at = 10000, elapsed = 9000,
        trace = listOf(PulsePoint(6, 121))).completed(10000)

    @Test fun failedHandoffSurvivesRestartAndOnlySuccessfulHandoffClearsTheFile() {
        val requests = mutableListOf<PutDataRequest>()
        var completion = TaskCompletionSource<Unit>()
        fun queue() = ResultOutbox(direct) { _, request ->
            requests += request
            completion.task
        }
        val original = queue()
        original.submit(app, result)
        original.retry(app)
        assertEquals(1, requests.size)
        val file = File(app.noBackupFilesDir, "results/" + result.id)
        assertArrayEquals(result.encode(), file.readBytes())
        completion.setException(IOException("Offline"))
        assertEquals(setOf(result.id), original.staged.value)
        completion = TaskCompletionSource()
        val restarted = queue()
        restarted.retry(app)
        assertEquals(setOf(result.id), restarted.staged.value)
        assertEquals(2, requests.size)
        for (request in requests) {
            assertTrue(request.isUrgent)
            assertEquals(result, resultPacket(request.uri.path, request.data))
        }
        completion.setResult(Unit)
        assertFalse(file.exists())
        assertTrue(restarted.staged.value.isEmpty())
        restarted.retry(app)
        assertEquals(2, requests.size)
    }

    @Test fun failedStartupCanRetryButLiveAndDemoPacketsAreNeverQueued() {
        var attempts = 0
        val completion = TaskCompletionSource<Unit>()
        val queue = ResultOutbox(direct) { _, _ ->
            if (++attempts == 1) throw IllegalStateException("Service starting")
            completion.task
        }
        queue.submit(app, result.copy(demo = true))
        queue.submit(app, result.copy(ended = false))
        assertEquals(0, attempts)
        queue.submit(app, result)
        assertEquals(setOf(result.id), queue.staged.value)
        queue.retry(app)
        assertEquals(2, attempts)
        completion.setResult(Unit)
        assertTrue(queue.staged.value.isEmpty())
    }
}
