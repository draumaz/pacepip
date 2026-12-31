package xyz.draumaz.workout

import android.app.Application
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.net.Uri
import android.widget.Toast
import androidx.core.database.sqlite.transaction
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map

/** Only completed workouts are written to disk. All access is serialized off the UI thread. */
internal class History private constructor(private val app: Application) :
    SQLiteOpenHelper(app, "workouts.db", null, 2) {
    companion object {
        private var instance: History? = null
        @Synchronized fun get(context: Context): History =
            instance?.takeIf { it.app === context.applicationContext }
                ?: History(context.applicationContext as Application).also { instance = it }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE workouts(id TEXT PRIMARY KEY, finished INTEGER NOT NULL, packet BLOB NOT NULL)")
        onUpgrade(db, 1, 2)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // Keep only the UUID after deletion so an in-flight retry cannot restore a workout.
        if (oldVersion < 2) db.execSQL("CREATE TABLE deleted(id TEXT PRIMARY KEY)")
    }

    private val io = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + io)
    private val revision = MutableStateFlow(0L)

    private fun failure() {
        Phone.main.post { Toast.makeText(app, R.string.history_error, Toast.LENGTH_LONG).show() }
    }

    private fun SQLiteDatabase.contains(table: String, id: String) =
        rawQuery("SELECT 1 FROM $table WHERE id=?", arrayOf(id)).use { it.moveToFirst() }

    private fun SQLiteDatabase.add(workout: Workout, restoring: Boolean): Boolean {
        if (contains("workouts", workout.id)) return false
        if (restoring) delete("deleted", "id=?", arrayOf(workout.id))
        else if (contains("deleted", workout.id)) return false
        execSQL("INSERT INTO workouts(id,finished,packet) VALUES(?,?,?)",
            arrayOf(workout.id, workout.at, workout.encode()))
        return true
    }

    private fun change(onCommitted: (Boolean) -> Unit, write: SQLiteDatabase.() -> Boolean) {
        scope.launch {
            try {
                val changed = writableDatabase.transaction { write() }
                if (changed) revision.value++
                Phone.main.post { onCommitted(changed) }
            } catch (_: android.database.SQLException) {
                // No acknowledgement. A later Data Layer reconciliation can retry.
                failure()
            }
        }
    }

    fun save(workout: Workout, onCommitted: (Boolean) -> Unit = {}) {
        if (workout.ended && !workout.demo) change(onCommitted) { add(workout, restoring = false) }
    }

    fun remove(id: String, onRemoved: () -> Unit = {}) = change({ changed ->
        if (changed) {
            Phone.dismissResult(app, id)
            onRemoved()
        }
    }) {
        val removed = delete("workouts", "id=?", arrayOf(id)) > 0
        if (removed) execSQL("INSERT OR IGNORE INTO deleted VALUES(?)", arrayOf(id))
        removed
    }

    fun undo(workout: Workout) {
        if (workout.ended && !workout.demo) change({}) { add(workout, restoring = true) }
    }

    suspend fun exportTo(uri: Uri): Int = withContext(io) {
        readableDatabase.rawQuery("SELECT packet FROM workouts ORDER BY finished DESC", null).use { cursor ->
            requireNotNull(app.contentResolver.openOutputStream(uri, "wt")).buffered().use { output ->
                HistoryArchive.write(output, cursor.count, sequence {
                    while (cursor.moveToNext()) yield(requireNotNull(Workout.decode(cursor.getBlob(0))))
                })
            }
            cursor.count
        }
    }

    data class Merge(val added: Int, val skipped: Int)
    suspend fun importFrom(uri: Uri): Merge = withContext(io) {
        val merge = writableDatabase.transaction {
            var added = 0
            val total = requireNotNull(app.contentResolver.openInputStream(uri)).buffered().use { input ->
                HistoryArchive.read(input) { if (add(it, restoring = true)) added++ }
            }
            Merge(added, total - added)
        }
        if (merge.added > 0) revision.value++
        merge
    }

    suspend fun load(id: String): Workout? = withContext(io) {
        try {
            readableDatabase.rawQuery("SELECT packet FROM workouts WHERE id=?", arrayOf(id)).use { cursor ->
                if (cursor.moveToFirst()) Workout.decode(cursor.getBlob(0)) else null
            }
        } catch (_: android.database.SQLException) {
            failure()
            null
        }
    }

    // A long workout may have hundreds of points. Only unpack the graph for
    // the open detail, an undo snapshot or the current archive record.
    val results = revision.map {
        try {
            readableDatabase.rawQuery("SELECT packet FROM workouts ORDER BY finished DESC", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) Workout.decodeSummary(cursor.getBlob(0))?.let(::add)
                }
            }
        } catch (_: android.database.SQLException) {
            failure()
            emptyList()
        }
    }.flowOn(io)
}
