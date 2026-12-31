package xyz.draumaz.workout

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import java.time.Instant
import java.time.ZoneId
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

// One immutable final packet per session. Live samples never go to disk.
internal class History private constructor(private val app: android.app.Application) :
    SQLiteOpenHelper(app, "workouts.db", null, 1) {
    companion object {
        private var instance: History? = null
        @Synchronized fun get(context: Context): History =
            instance ?: History(context.applicationContext as android.app.Application).also { instance = it }
    }

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE workouts(id TEXT PRIMARY KEY, finished INTEGER NOT NULL, packet BLOB NOT NULL)")
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) = Unit

    private val io = Dispatchers.IO.limitedParallelism(1)
    private val scope = CoroutineScope(SupervisorJob() + io)
    private val revision = MutableStateFlow(0L)
    private fun failure() {
        Phone.main.post { Toast.makeText(app, "Couldn’t update workout history", Toast.LENGTH_LONG).show() }
    }
    private fun change(write: SQLiteDatabase.() -> Unit) {
        scope.launch {
            try {
                writableDatabase.write()
                revision.value++
            } catch (_: android.database.SQLException) { failure() }
        }
    }
    fun save(workout: Workout) {
        if (!workout.ended || workout.demo) return
        change {
            insertWithOnConflict("workouts", null, ContentValues().apply {
                put("id", workout.id)
                put("finished", workout.at)
                put("packet", workout.encode())
            }, SQLiteDatabase.CONFLICT_IGNORE)
        }
    }
    fun remove(id: String) = change { delete("workouts", "id=?", arrayOf(id)) }

    val results = revision.map {
        try {
            readableDatabase.rawQuery("SELECT packet FROM workouts ORDER BY finished DESC", null).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) Workout.decode(cursor.getBlob(0))?.let(::add)
                }
            }
        } catch (_: android.database.SQLException) {
            failure()
            emptyList()
        }
    }.flowOn(io)
}

@Composable
internal fun WorkoutHistory(back: () -> Unit) {
    val history = History.get(LocalContext.current)
    val results by history.results.collectAsStateWithLifecycle(initialValue = null)
    val list = rememberLazyListState()
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var deleting by remember { mutableStateOf<Workout?>(null) }
    val date = remember { DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT) }
    val month = remember { DateTimeFormatter.ofPattern("LLLL yyyy") }
    val zone = ZoneId.systemDefault()
    fun Workout.finished() = Instant.ofEpochMilli(at).atZone(zone)
    val selectedWorkout = results?.firstOrNull { it.id == selected }
    BackHandler { if (selectedWorkout != null) selected = null else back() }
    val motion = MaterialTheme.motionScheme
    val bounds = motion.defaultSpatialSpec<Rect>()
    SharedTransitionLayout(Modifier.fillMaxSize().background(colors.surface)) {
        AnimatedContent(selectedWorkout, transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec())
        }, label = "Saved workout") { detail ->
            val visibility = this
            @Composable
            fun card(id: String) = Modifier.sharedBounds(
                rememberSharedContentState(id), visibility,
                // Let the outgoing labels clear before the new numbers appear.
                enter = fadeIn(tween(durationMillis = 150, delayMillis = 90)),
                exit = fadeOut(tween(durationMillis = 90)),
                boundsTransform = BoundsTransform { _, _ -> bounds },
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            ).clipToBounds()
            if (detail != null) {
                WorkoutResults(detail, { selected = null }, card(detail.id), date.format(detail.finished())) {
                    selected = null
                }
                return@AnimatedContent
            }
            val groups = remember(results, zone) { results?.groupBy { YearMonth.from(it.finished()) } }
            Surface(Modifier.fillMaxSize(), color = colors.surface) {
                Column(Modifier.safeDrawingPadding().padding(horizontal = 18.dp)) {
                    Row(Modifier.padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(onClick = back) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back") }
                        Text("Workout history", Modifier.padding(start = 12.dp), style = displayStyle, fontSize = 26.sp)
                    }
                    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 28.dp)) {
                        if (groups == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        else if (groups.isEmpty()) item {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.History, null, Modifier.size(64.dp), tint = colors.primary)
                                Text("No workouts yet", Modifier.padding(vertical = 12.dp), style = displayStyle, fontSize = 21.sp)
                                Text("Finish a Fitbit workout while mirroring to save your results on this phone.")
                            }
                        } else groups.forEach { (period, workouts) ->
                            item(key = period.toString()) {
                                Text(month.format(period), Modifier.padding(start = 12.dp, top = 18.dp, bottom = 8.dp),
                                    style = MaterialTheme.typography.titleLarge, color = colors.primary)
                            }
                            itemsIndexed(workouts, key = { _, w -> w.id }) { index, w ->
                                val top = if (index == 0) 30.dp else 8.dp
                                val bottom = if (index == workouts.lastIndex) 30.dp else 8.dp
                                Surface(onClick = { selected = w.id }, modifier = Modifier.animateItem().then(card(w.id)),
                                    shape = RoundedCornerShape(top, top, bottom, bottom),
                                    color = colors.surfaceContainer) {
                                    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 4.dp, top = 16.dp, bottom = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically) {
                                        Icon(painterResource(workoutIcon(w.type)), null, Modifier.size(48.dp)
                                            .background(colors.primaryContainer, CircleShape).padding(11.dp), tint = colors.onPrimaryContainer)
                                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                            Text(w.type, style = displayStyle, fontSize = 19.sp)
                                            Text(date.format(w.finished()), style = MaterialTheme.typography.bodySmall,
                                                color = colors.onSurfaceVariant)
                                            val stats = w.readings().filter { it.name == "Distance" || it.name == "Energy" }
                                            val line = listOfNotNull(w.elapsed?.let(::duration)) + stats.map { it.value + " " + it.unit }
                                            Text(line.joinToString(" · "), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                                            if (w.manualStop) Text("Manually stopped", style = MaterialTheme.typography.labelSmall)
                                        }
                                        IconButton(onClick = { deleting = w }) {
                                            Icon(Icons.Rounded.DeleteOutline, "Delete saved workout", tint = colors.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    deleting?.let { w ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text("Delete saved workout?") },
            text = { Text("Remove ${w.type} from ${date.format(w.finished())} on this phone. Your Fitbit history stays unchanged.") },
            confirmButton = { TextButton(onClick = { history.remove(w.id); deleting = null }) { Text("Delete", color = colors.error) } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
}
