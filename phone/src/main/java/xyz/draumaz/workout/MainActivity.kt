@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalTextApi::class)
package xyz.draumaz.workout

import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.core.content.edit
import androidx.core.net.toUri
import androidx.core.view.doOnPreDraw
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

private val flex = FontFamily(Font(R.font.google_sans_flex, variationSettings = FontVariation.Settings(
    FontVariation.Setting("wdth", 116f), FontVariation.Setting("wght", 735f),
    FontVariation.Setting("ROND", 100f), FontVariation.Setting("opsz", 32f))))
private val displayStyle = TextStyle(fontFamily = flex, letterSpacing = (-0.6).sp, fontFeatureSettings = "tnum")
private val colors @Composable get() = MaterialTheme.colorScheme

@Composable
private fun Theme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialExpressiveTheme(colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
        else dynamicLightColorScheme(context), motionScheme = MotionScheme.expressive(), content = content)
}

class MainActivity : ComponentActivity() {
    private var allowed by mutableStateOf(false)
    private var overlay by mutableStateOf(false)
    private var promoted by mutableStateOf(false)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private fun refresh() {
        val manager = getSystemService(NotificationManager::class.java)
        overlay = Settings.canDrawOverlays(this)
        allowed = manager.areNotificationsEnabled()
        promoted = Build.VERSION.SDK_INT >= 36 && manager.canPostPromotedNotifications()
        Phone.query(this)
    }
    override fun onResume() {
        super.onResume()
        refresh()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Theme {
                val current by Phone.workout.collectAsStateWithLifecycle()
                val status by Phone.status.collectAsStateWithLifecycle()
                Surface(Modifier.fillMaxSize(), color = colors.surface) {
                    Column(Modifier.safeDrawingPadding().verticalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp, vertical = 32.dp)) {
                        Text("Workout", style = displayStyle, fontSize = 44.sp)
                        Spacer(Modifier.height(24.dp))
                        Surface(shape = RoundedCornerShape(40.dp), color = colors.primaryContainer) {
                            Column(Modifier.fillMaxWidth().padding(24.dp)) {
                                Icon(Icons.AutoMirrored.Rounded.DirectionsRun, null, Modifier.size(42.dp))
                                Spacer(Modifier.height(22.dp))
                                Text(current?.let { if (it.demo) "Demo workout" else it.type } ?: "Ready to go",
                                    style = displayStyle, fontSize = 27.sp)
                                Spacer(Modifier.height(8.dp))
                                Text(if (current == null) "Start a workout in Fitbit on your watch to see it here."
                                    else "Open your live workout to see the latest readings.")
                                Spacer(Modifier.height(20.dp))
                                Button(onClick = {
                                    startActivity(Intent(this@MainActivity, Dashboard::class.java)
                                        .putExtra("preview", current == null))
                                }, modifier = Modifier.heightIn(min = 52.dp)) {
                                    Text(if (current == null) "Preview workout" else "View workout", fontFamily = flex)
                                }
                            }
                        }
                        Spacer(Modifier.height(28.dp))
                        Text("Setup", style = displayStyle, fontSize = 22.sp, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
                        Setup(Icons.Rounded.Watch, "Watch", status, true) {
                            refresh()
                        }
                        Setup(Icons.Rounded.Notifications, "Notifications", if (allowed) "On" else "Allow workout updates") {
                            if (!allowed && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                                && !getPreferences(0).getBoolean("asked", false)) {
                                getPreferences(0).edit { putBoolean("asked", true) }
                                permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                        }
                        Setup(Icons.Rounded.Timer, "Live Updates", when {
                            Build.VERSION.SDK_INT < 36 -> "Standard notifications on this Android version"
                            promoted -> "On"
                            else -> "Enable the status bar timer"
                        }) {
                            val settings = if (Build.VERSION.SDK_INT >= 36)
                                Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                            else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            settings.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            runCatching { startActivity(settings) }.onFailure {
                                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                            }
                        }
                        Setup(Icons.Rounded.Layers, "Floating dashboard",
                            if (overlay) "On · Tap to manage overlay access"
                            else "Optional · Allow display over other apps to skip the fullscreen animation",
                            last = true) {
                            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                "package:$packageName".toUri()))
                        }
                        Text("On your watch, open Workout and allow notification access. Only Fitbit workout details are mirrored.",
                            Modifier.padding(14.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }
}

@Composable
private fun Setup(icon: ImageVector, title: String, detail: String, first: Boolean = false,
                  last: Boolean = false, click: () -> Unit) {
    val top = if (first) 30.dp else 7.dp
    val bottom = if (last) 30.dp else 7.dp
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(colors.surfaceContainer).clickable(onClick = click).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.background(colors.secondaryContainer, CircleShape).padding(10.dp),
            tint = colors.onSecondaryContainer)
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = flex, fontSize = 17.sp)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        Icon(Icons.Rounded.ChevronRight, null)
    }
    Spacer(Modifier.height(3.dp))
}

class Dashboard : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        val fromNotification = intent.getBooleanExtra("fromNotification", false)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        super.onCreate(savedInstanceState)
        val preview = intent.getBooleanExtra("preview", false)
        window.isNavigationBarContrastEnforced = false
        overrideActivityTransition(OVERRIDE_TRANSITION_OPEN, 0, 0)
        overrideActivityTransition(OVERRIDE_TRANSITION_CLOSE, 0, 0)
        setContent { DashboardContent(intent, overlay = false, finish = ::finish) }
        window.decorView.doOnPreDraw { view ->
            view.post {
                if (preview && fromNotification) getSystemService(NotificationManager::class.java).cancel(2)
                if (!preview && Phone.workout.value == null) Phone.query(this)
            }
        }
    }
}

@Composable
internal fun DashboardContent(intent: Intent, overlay: Boolean, finish: () -> Unit) {
    val context = LocalContext.current
    val fromNotification = intent.getBooleanExtra("fromNotification", false)
    val preview = intent.getBooleanExtra("preview", false)
    val started = remember { intent.getLongExtra("started", System.currentTimeMillis()) }
    val snapshot = remember(intent) {
        if (fromNotification && (preview || Phone.workout.value == null)) {
            intent.getByteArrayExtra("snapshot")?.let(Workout::decode)
                ?.takeUnless { it.stale(System.currentTimeMillis()) }
        } else null
    }
    Theme {
        var sample by remember { mutableStateOf(snapshot?.takeIf { it.demo } ?: Workout.demo(started)) }
        val live by Phone.workout.collectAsStateWithLifecycle()
        val pending by Phone.pending.collectAsStateWithLifecycle()
        val error by Phone.error.collectAsStateWithLifecycle()
        var fallback by remember { mutableStateOf(snapshot.takeUnless { preview }) }
        LaunchedEffect(live) {
            val initial = fallback ?: return@LaunchedEffect
            if (live == null) delay(initial.at + STALE - System.currentTimeMillis())
            fallback = null
        }
        val workout = if (preview) sample else live ?: fallback
        var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
        var confirm by remember(workout?.id) { mutableStateOf(false) }
        var closing by remember { mutableStateOf(false) }
        var seen by remember { mutableStateOf(false) }
        LaunchedEffect(workout?.id) {
            if (workout != null) seen = true else if (seen) closing = true
        }
        LaunchedEffect(Unit) {
            while (true) {
                now = System.currentTimeMillis()
                if (preview && sample.elapsed != null) sample = sample.simulate(now)
                delay(1000)
            }
        }
        fun perform(action: Action) {
            if (preview) {
                if (action == Action.END) closing = true else sample = sample.simulate(System.currentTimeMillis(), action)
            } else if (workout != null) Phone.send(context, workout, action)
        }
        WorkoutDialog(intent.sourceBounds, overlay, closing, onDismiss = {
            if (confirm) confirm = false else closing = true
        }, onClosed = finish) {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())
                .padding(start = 20.dp, end = 20.dp, bottom = 26.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                if (workout == null) Text("Waiting for your watch…", Modifier.padding(24.dp))
                else {
                    Summary(workout, now, preview)
                    if (!preview) error?.let { Text(it, color = colors.error) }
                    if (overlay && confirm && !workout.stale(now)) {
                        Text(if (workout.demo) "End demo?" else "End workout?", fontFamily = flex, fontSize = 20.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton({ confirm = false }) { Text("Cancel") }
                            Button({ confirm = false; perform(Action.END) },
                                colors = ButtonDefaults.buttonColors(colors.error)) { Text(if (workout.demo) "End demo" else "End workout") }
                        }
                    } else if (workout.actions.isNotEmpty() && !workout.stale(now)) {
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            val toggle = if (workout.paused) Action.RESUME else Action.PAUSE
                            if (toggle in workout.actions) Button(onClick = { perform(toggle) },
                                enabled = preview || pending == null, modifier = Modifier.weight(1.2f).heightIn(min = 64.dp)) {
                                Icon(if (workout.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null)
                                Text(if (workout.paused) " Resume" else " Pause", fontFamily = flex, fontSize = 17.sp)
                            }
                            if (Action.END in workout.actions) Button(onClick = { confirm = true },
                                enabled = preview || pending == null, modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                                colors = ButtonDefaults.buttonColors(colors.errorContainer, colors.onErrorContainer)) {
                                Icon(Icons.Rounded.Stop, null)
                                Text(" End", fontFamily = flex, fontSize = 17.sp)
                            }
                        }
                    }
                }
            }
        }
        if (!overlay && confirm && workout != null) AlertDialog(onDismissRequest = { confirm = false },
            title = { Text(if (workout.demo) "End demo?" else "End workout?", fontFamily = flex) },
            text = { Text(if (preview) "This closes the preview." else "This will request an end on your watch.") },
            confirmButton = { TextButton(onClick = { confirm = false; perform(Action.END) }) { Text("End", color = colors.error) } },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
    }
}

@Composable
private fun Summary(w: Workout, now: Long, preview: Boolean) {
    val stale = w.stale(now)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(when (w.type) {
            "Running" -> Icons.AutoMirrored.Rounded.DirectionsRun
            "Walking" -> Icons.AutoMirrored.Rounded.DirectionsWalk
            "Cycling" -> Icons.AutoMirrored.Rounded.DirectionsBike
            else -> Icons.Rounded.FitnessCenter
        }, null, Modifier.background(colors.primaryContainer, CircleShape).padding(12.dp), tint = colors.onPrimaryContainer)
        Text(w.type, style = displayStyle, fontSize = 26.sp, modifier = Modifier.weight(1f))
        Text(when {
            stale -> "Offline"
            preview -> "Preview"
            w.demo -> "Demo"
            w.paused -> "Paused"
            else -> "Live"
        }, Modifier.background(colors.secondaryContainer, CircleShape).padding(horizontal = 14.dp, vertical = 7.dp),
            color = colors.onSecondaryContainer, fontFamily = flex)
    }
    w.time(now)?.let {
        Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(34.dp), color = colors.primaryContainer) {
            Column(Modifier.padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(if (w.paused) "Paused" else "Elapsed time", fontFamily = flex)
                Text(duration(it), style = displayStyle, fontSize = if (it < 3600000) 64.sp else 44.sp, maxLines = 1,
                    autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(24.sp, if (it < 3600000) 64.sp else 44.sp))
            }
        }
    }
    if (stale) Text("Connection lost. Showing the last watch update.")
    else if (now - w.sampled > STALE && w.readings().isNotEmpty()) Text("Waiting for fresh readings")
    else if (w.readings().isEmpty()) Text("No live readings available from Fitbit yet.")
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        w.readings().chunked(2).forEachIndexed { row, values ->
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                values.forEachIndexed { col, metric ->
                    val corners = List(4) { if (it == row * 2 + col) 30.dp else 8.dp }
                    Column(Modifier.weight(1f).clip(RoundedCornerShape(corners[0], corners[1], corners[3], corners[2]))
                        .background(colors.surfaceContainer).padding(16.dp)) {
                        Icon(when (metric.name) {
                            "Heart rate" -> Icons.Rounded.Favorite
                            "Distance" -> Icons.Rounded.Route
                            "Energy" -> Icons.Rounded.LocalFireDepartment
                            else -> Icons.Rounded.Speed
                        }, null, tint = if (metric.name == "Heart rate") colors.error else colors.primary)
                        Spacer(Modifier.height(10.dp))
                        Text(metric.name, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                        Row(verticalAlignment = Alignment.Bottom) {
                            Text(metric.value, style = displayStyle, fontSize = 28.sp, maxLines = 1, modifier = Modifier.weight(1f, false),
                                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(14.sp, 28.sp))
                            Text(" " + metric.unit, Modifier.padding(bottom = 3.dp), color = colors.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}
