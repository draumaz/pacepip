@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
package xyz.draumaz.workout

import android.app.NotificationManager
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.doOnPreDraw
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

class Dashboard : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setRecentsScreenshotEnabled(false) // Keep health readings out of task previews.
        showDashboard(intent)
    }

    override fun onResume() {
        super.onResume()
        if (!intent.getBooleanExtra("preview", false) && intent.identifier == null &&
            Phone.workout.value?.let { !it.ended && !it.stale(System.currentTimeMillis()) } != true) {
            Phone.query(this)
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        showDashboard(intent)
    }

    private fun showDashboard(intent: Intent) {
        val fromNotification = intent.getBooleanExtra("fromNotification", false)
        val preview = intent.getBooleanExtra("preview", false)
        setContent { key(intent) { DashboardContent(intent, ::finish) } }
        window.decorView.doOnPreDraw { view ->
            view.post {
                if (preview && fromNotification) getSystemService(NotificationManager::class.java).cancel(2)
            }
        }
    }
}

@Composable
private fun DashboardContent(intent: Intent, finish: () -> Unit) {
    val context = LocalContext.current
    val fromNotification = intent.getBooleanExtra("fromNotification", false)
    val preview = intent.getBooleanExtra("preview", false)
    val started = remember { intent.getLongExtra("started", System.currentTimeMillis()) }
    val snapshot = remember(intent) {
        if (fromNotification) {
            intent.getByteArrayExtra("snapshot")?.let(Workout::decode)
                ?.takeUnless { !it.ended && it.stale(System.currentTimeMillis()) }
        } else null
    }
    Theme {
        var sample by remember { mutableStateOf(snapshot?.takeIf { it.demo } ?: Workout.demo(started)) }
        val live by Phone.workout.collectAsStateWithLifecycle()
        // Keep this result fixed even if another session starts while it is open.
        var result by remember { mutableStateOf(snapshot?.takeIf { it.ended }) }
        val completed = result ?: live?.takeIf { it.ended && !preview && (snapshot == null || snapshot.id == it.id) }
        val motion = MaterialTheme.motionScheme
        AnimatedContent(completed, Modifier.fillMaxSize().background(colors.surface), transitionSpec = {
            (slideInVertically(motion.defaultSpatialSpec()) { it / 10 } +
                fadeIn(motion.defaultEffectsSpec())) togetherWith
                (scaleOut(motion.defaultSpatialSpec(), 0.94f) + fadeOut(motion.fastEffectsSpec()))
        }, label = "Workout finish") { final ->
            if (final != null) {
                LaunchedEffect(final.id) {
                    result = final
                    intent.putExtra("snapshot", final.encode()).putExtra("fromNotification", true)
                }
                WorkoutResults(final, finish) {
                    if (!preview) Phone.dismissResult(context, final.id)
                    finish()
                }
                return@AnimatedContent
            }
            val pending by Phone.pending.collectAsStateWithLifecycle()
            val error by Phone.error.collectAsStateWithLifecycle()
            var fallback by remember { mutableStateOf(snapshot.takeUnless { preview }) }
            LaunchedEffect(live) {
                val initial = fallback ?: return@LaunchedEffect
                if (live == null) delay(initial.at + STALE - System.currentTimeMillis())
                fallback = null
            }
            var lastLive by remember { mutableStateOf<Workout?>(null) }
            val active = live?.takeUnless { it.ended }
            SideEffect { if (active != null) lastLive = active }
            val workout = if (preview) sample else active ?: fallback ?: lastLive?.takeIf { it.id == completed?.id }
            val lifecycle = LocalLifecycleOwner.current.lifecycle
            LaunchedEffect(lifecycle, live?.id, live?.paused, preview) {
                val session = live?.takeUnless { preview || it.demo || it.paused || it.ended } ?: return@LaunchedEffect
                lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    while (true) {
                        Phone.viewing(context, session.id)
                        delay(20_000)
                    }
                }
            }
            var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
            val stopMirror = workout != null && Action.STOP_MIRROR in workout.actions
            var confirm by remember(workout?.id, stopMirror) { mutableStateOf(false) }
            var seen by remember { mutableStateOf(false) }
            LaunchedEffect(workout?.id) {
                if (workout != null) seen = true
                else if (completed == null) {
                    if (!seen) delay(STALE)
                    finish()
                }
            }
            LaunchedEffect(lifecycle) {
                lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                    while (true) {
                        now = System.currentTimeMillis()
                        if (preview) {
                            sample = if (sample.passive.isNotEmpty() || sample.readings().isEmpty()) sample.advance(now)
                            else sample.simulate(now)
                        }
                        delay(1000)
                    }
                }
            }
            fun perform(action: Action) {
                if (preview) {
                    if (action == Action.END) result = sample.completed(System.currentTimeMillis()) else sample = sample.simulate(System.currentTimeMillis(), action)
                } else if (workout != null) Phone.send(context, workout, action)
            }
            val options = rememberOptions()
            val view = LocalView.current
            val stayAwake = options.keepAwake && live?.let {
                !preview && !it.ended && !it.paused && !it.stale(now)
            } == true
            LifecycleResumeEffect(stayAwake, view) {
                val previous = view.keepScreenOn
                if (stayAwake) view.keepScreenOn = true
                onPauseOrDispose { if (stayAwake) view.keepScreenOn = previous }
            }
            Surface(Modifier.fillMaxSize(), color = colors.surface) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().wrapContentWidth()
                    .widthIn(max = 1000.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(onClick = view.withKeyTap(finish)) {
                            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.minimize))
                        }
                        Text(context.workoutLabel(workout?.type ?: "Workout"), style = displayStyle,
                            modifier = Modifier.weight(1f).padding(horizontal = 8.dp), maxLines = 2,
                            autoSize = TextAutoSize.StepBased(14.sp, 26.sp))
                        if (workout != null) Text(stringResource(when {
                            workout.stale(now) -> R.string.offline
                            workout.paused -> R.string.paused
                            preview -> R.string.preview
                            workout.demo -> R.string.demo
                            else -> R.string.live
                        }), Modifier.background(colors.secondaryContainer, CircleShape)
                            .padding(horizontal = 12.dp, vertical = 6.dp), style = MaterialTheme.typography.labelLarge,
                            color = colors.onSecondaryContainer, fontFamily = flex)
                        CustomizeButton()
                    }
                    if (workout == null) Text(stringResource(R.string.waiting_watch))
                    else key(workout.id) {
                        Summary(workout, now, options, Modifier.weight(1f)) {
                            if (!preview) error?.let { Text(it, color = colors.error) }
                            if (workout.actions.isNotEmpty() && !workout.stale(now)) {
                                Controls(workout, preview || pending == null, ::perform) { confirm = true }
                            }
                        }
                    }
                }
            }
            if (confirm && workout != null && !workout.stale(now) && (stopMirror || Action.END in workout.actions)) {
                AlertDialog(onDismissRequest = { confirm = false },
                    title = { Text(stringResource(when {
                        stopMirror -> R.string.stop_title
                        workout.demo -> R.string.end_demo
                        else -> R.string.end_title
                    }), fontFamily = flex) },
                    text = { Text(stringResource(when {
                        stopMirror -> R.string.stop_body
                        preview -> R.string.preview_end
                        else -> R.string.end_body
                    })) },
                    confirmButton = {
                        TextButton(onClick = LocalView.current.withKeyTap {
                            confirm = false
                            perform(if (stopMirror) Action.STOP_MIRROR else Action.END)
                        }) {
                            Text(stringResource(if (stopMirror) R.string.save_stop else R.string.end), color = colors.error)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = LocalView.current.withKeyTap { confirm = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    })
            }
        }
    }
}

@Composable
private fun Controls(workout: Workout, enabled: Boolean, perform: (Action) -> Unit, confirm: () -> Unit) {
    val view = LocalView.current
    val stopMirror = Action.STOP_MIRROR in workout.actions
    val toggle = if (workout.paused) Action.RESUME else Action.PAUSE
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        if (toggle in workout.actions) Button(onClick = view.withKeyTap { perform(toggle) },
            enabled = enabled, modifier = Modifier.weight(1.2f).heightIn(min = 60.dp),
            contentPadding = PaddingValues(8.dp)) {
            Icon(if (workout.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null)
            Text(stringResource(if (workout.paused) R.string.resume else R.string.pause),
                Modifier.padding(start = 4.dp), fontFamily = flex, fontSize = 16.sp)
        }
        if (stopMirror || Action.END in workout.actions) Button(onClick = view.withKeyTap(confirm),
            enabled = enabled, modifier = Modifier.weight(1f).heightIn(min = 60.dp),
            contentPadding = PaddingValues(8.dp),
            colors = ButtonDefaults.buttonColors(colors.errorContainer, colors.onErrorContainer)) {
            Icon(Icons.Rounded.Stop, null)
            Text(stringResource(if (stopMirror) R.string.stop_mirror else R.string.end),
                Modifier.padding(start = 4.dp), fontFamily = flex, fontSize = 16.sp)
        }
    }
}

@Composable
internal fun WorkoutResults(workout: Workout, close: () -> Unit, modifier: Modifier = Modifier,
                            saved: String? = null, done: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val history by History.get(context).results.collectAsStateWithLifecycle(initialValue = emptyList())
    val bests = remember(workout, history) { workout.personalBests(history) }
    Surface(modifier.fillMaxSize(), color = colors.surface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().wrapContentWidth()
            .widthIn(max = 1000.dp).fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalIconButton(onClick = view.withKeyTap(close)) {
                    Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.close_results))
                }
                Column(Modifier.weight(1f)) {
                    Text(saved ?: stringResource(when {
                        workout.manualStop -> R.string.mirror_stopped
                        workout.demo -> R.string.demo_results
                        else -> R.string.workout_complete
                    }), color = colors.primary, style = MaterialTheme.typography.labelLarge)
                    Text(context.workoutLabel(workout.type), style = displayStyle, maxLines = 2,
                        autoSize = TextAutoSize.StepBased(14.sp, 26.sp))
                }
                if (saved == null && !workout.manualStop) Pip(Mood.FINISHED, Modifier.size(60.dp))
            }
            Summary(workout, workout.at, rememberOptions(), Modifier.weight(1f), bests) {
                Button(onClick = view.withKeyTap(done), modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp)) {
                    Icon(Icons.Rounded.Check, null)
                    Spacer(Modifier.width(8.dp))
                    Text(stringResource(R.string.done), fontFamily = flex, fontSize = 18.sp)
                }
            }
        }
    }
}
