package xyz.draumaz.workout

import android.content.Context
import android.util.AtomicFile
import com.google.android.gms.wearable.PutDataRequest
import com.google.android.gms.wearable.Wearable
import java.io.File
import java.io.IOException
import java.util.concurrent.Executors

/** The Data Layer owns delivery across disconnects. Stage locally only until it
 * accepts the item, in case Play services itself is temporarily unavailable. */
internal object ResultOutbox {
    private val worker = Executors.newSingleThreadExecutor()
    private val pending = mutableSetOf<String>()

    fun submit(app: Context, workout: Workout) {
        if (workout.demo || !workout.ended) return
        val bytes = workout.encode()
        worker.execute {
            val file = AtomicFile(File(app.noBackupFilesDir, "results/" + workout.id))
            try {
                val stream = file.startWrite()
                try {
                    stream.write(bytes)
                    file.finishWrite(stream)
                } catch (failure: IOException) {
                    file.failWrite(stream)
                }
            } catch (_: IOException) {
                // Still try the Data Layer if the local staging write fails.
            }
            send(app, file, bytes)
        }
    }

    fun retry(app: Context) {
        worker.execute {
            File(app.noBackupFilesDir, "results").listFiles()?.forEach { path ->
                if (path.name in pending || path.name.endsWith(".new")) return@forEach
                val file = AtomicFile(path)
                val bytes = try { file.readFully() } catch (_: IOException) { return@forEach }
                if (resultPacket(RESULTS + path.name, bytes) != null) send(app, file, bytes)
            }
        }
    }

    private fun send(app: Context, file: AtomicFile, bytes: ByteArray) {
        val id = file.baseFile.name
        if (!pending.add(id)) return
        val request = PutDataRequest.create(RESULTS + id).setData(bytes).setUrgent()
        Wearable.getDataClient(app).putDataItem(request).addOnCompleteListener(worker) {
            pending.remove(id)
            if (it.isSuccessful) file.delete()
        }
    }
}
