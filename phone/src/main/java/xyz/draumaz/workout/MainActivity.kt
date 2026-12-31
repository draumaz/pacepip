@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class, ExperimentalTextApi::class)
package xyz.draumaz.workout

import androidx.compose.animation.*
import android.Manifest
import android.app.NotificationManager
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.core.content.edit
import androidx.core.view.doOnPreDraw
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withLink
import androidx.compose.ui.text.style.TextAlign
import xyz.draumaz.workout.shared.R as SharedR
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay

internal val flex = FontFamily(Font(R.font.google_sans_flex, variationSettings = FontVariation.Settings(
    FontVariation.Setting("wdth", 116f), FontVariation.Setting("wght", 735f),
    FontVariation.Setting("ROND", 100f), FontVariation.Setting("opsz", 32f))))
internal val displayStyle = TextStyle(fontFamily = flex, letterSpacing = (-0.6).sp, fontFeatureSettings = "tnum")
internal val colors @Composable get() = MaterialTheme.colorScheme

@Composable
private fun Theme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialExpressiveTheme(colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
        else dynamicLightColorScheme(context), motionScheme = MotionScheme.expressive(), content = content)
}

class MainActivity : ComponentActivity() {
    private var allowed by mutableStateOf(false)
    private var promoted by mutableStateOf(false)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private fun refresh() {
        val manager = getSystemService(NotificationManager::class.java)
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
        setRecentsScreenshotEnabled(false)
        setContent {
            Theme {
                var history by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                val scroll = rememberScrollState()
                val motion = MaterialTheme.motionScheme
                AnimatedContent(history, Modifier.fillMaxSize().background(colors.surface), transitionSpec = {
                    val direction = if (targetState) 1 else -1
                    (slideInHorizontally(motion.defaultSpatialSpec()) { direction * it / 6 } +
                        scaleIn(motion.defaultSpatialSpec(), 0.97f) + fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(motion.defaultSpatialSpec()) { -direction * it / 6 } +
                            fadeOut(motion.fastEffectsSpec()))
                }, label = "History navigation") { showHistory ->
                    if (showHistory) WorkoutHistory { history = false }
                    else Home(scroll) { history = true }
                }
            }
        }
    }

    @Composable
    private fun Home(scroll: ScrollState, openHistory: () -> Unit) {
        val state by Phone.workout.collectAsStateWithLifecycle()
        val current = state?.takeUnless { it.ended }
        val status by Phone.status.collectAsStateWithLifecycle()
        Surface(Modifier.fillMaxSize(), color = colors.surface) {
            Column(Modifier.safeDrawingPadding().verticalScroll(scroll)
                .padding(horizontal = 20.dp, vertical = 32.dp)) {
                Text(getString(SharedR.string.app_name), style = displayStyle, fontSize = 44.sp)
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
                        if (current != null) {
                            Spacer(Modifier.height(20.dp))
                            Button(onClick = {
                                startActivity(Intent(this@MainActivity, Dashboard::class.java))
                            }, modifier = Modifier.heightIn(min = 52.dp)) {
                                Text("View workout", fontFamily = flex)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                FilledTonalButton(onClick = openHistory,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.History, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Workout history", fontFamily = flex)
                }
                Spacer(Modifier.height(28.dp))
                val watchReady = status == "Ready for Fitbit" || status == "Mirroring workout" || status == "Connected"
                // A pending watch reply isn't a missing setup step. Keep the row
                // compact on launch, but reveal help if the watch never answers.
                val checking = status == Phone.CHECKING || status == Phone.WAITING
                var timedOut by remember(checking) { mutableStateOf(false) }
                LaunchedEffect(checking) {
                    if (checking) {
                        delay(5000)
                        timedOut = true
                    }
                }
                val phoneReady = allowed && (Build.VERSION.SDK_INT < 36 || promoted)
                val compact = phoneReady && (watchReady || (checking && !timedOut))
                var expanded by remember(compact) { mutableStateOf(false) }
                if (compact) {
                    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                        .background(colors.surfaceContainer)
                        .semantics { stateDescription = if (expanded) "Expanded" else "Collapsed" }
                        .clickable { expanded = !expanded }.padding(18.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                        Icon(if (watchReady) Icons.Rounded.CheckCircle else Icons.Rounded.Settings,
                            null, tint = colors.primary)
                        Text(if (watchReady) "Setup complete" else "Checking setup…",
                            Modifier.weight(1f), fontFamily = flex, fontSize = 18.sp)
                        Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
                    }
                } else {
                    Text("Setup", style = displayStyle, fontSize = 22.sp, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
                }
                val motion = MaterialTheme.motionScheme
                AnimatedVisibility(!compact || expanded,
                    enter = expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) + fadeIn(motion.fastEffectsSpec()),
                    exit = shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Top) + fadeOut(motion.fastEffectsSpec())) {
                    Column {
                        if (compact) Spacer(Modifier.height(8.dp))
                        Setup(Icons.Rounded.Watch, "Watch", status, watchReady, first = true) {
                            refresh()
                        }
                        Setup(Icons.Rounded.Notifications, "Notifications", if (allowed) "On" else "Allow workout updates", allowed) {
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
                        }, ready = promoted, last = true) {
                            val settings = if (Build.VERSION.SDK_INT >= 36)
                                Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                            else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            settings.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                            runCatching { startActivity(settings) }.onFailure {
                                startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                                    .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                            }
                        }
                        if (!watchReady && (!checking || timedOut)) Text("On your watch, open ${getString(SharedR.string.app_name)} and turn on Accessibility. Leave Fitbit’s timer visible for a few seconds to start mirroring.",
                            Modifier.padding(14.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
                    }
                }
                PacepipFooter()
            }
        }
    }
}

@Composable
private fun PacepipFooter() {
    val primary = colors.primary
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    fun open(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure {
            android.widget.Toast.makeText(context, "No browser available", android.widget.Toast.LENGTH_SHORT).show()
        }
    }
    Column(Modifier.fillMaxWidth().padding(top = 24.dp, bottom = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        Image(painterResource(SharedR.drawable.pip), contentDescription = null,
            modifier = Modifier.size(84.dp).clip(CircleShape)
                .background(androidx.compose.ui.res.colorResource(SharedR.color.pip_background))
                .wrapContentSize(unbounded = true).size(126.dp))
        Spacer(Modifier.height(10.dp))
        Text(stringResource(SharedR.string.app_name), style = MaterialTheme.typography.titleMediumEmphasized)
        Text("Live Fitbit workouts on your phone", style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(buildAnnotatedString {
            append("Version ${BuildConfig.VERSION_NAME} · by ")
            withLink(LinkAnnotation.Clickable("draumaz",
                TextLinkStyles(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)),
                linkInteractionListener = { open("https://github.com/draumaz") })) {
                append("draumaz")
            }
        }, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = { open("https://github.com/draumaz/pacepip") }, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Code, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Source on GitHub")
        }
        Spacer(Modifier.height(4.dp))
        FilledTonalButton(onClick = { open("https://ko-fi.com/draumaz") }, shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Favorite, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Support on Ko-fi")
        }
    }
}

@Composable
private fun Setup(icon: ImageVector, title: String, detail: String, ready: Boolean, first: Boolean = false,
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
        if (ready) Icon(Icons.Rounded.CheckCircle, "Complete", tint = colors.primary)
        else Icon(Icons.Rounded.ChevronRight, null)
    }
    Spacer(Modifier.height(3.dp))
}

class Dashboard : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setRecentsScreenshotEnabled(false) // Keep health readings out of task previews.
        showDashboard(intent)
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
                if (!preview && intent.identifier == null && Phone.workout.value == null) Phone.query(this)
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
            val workout = if (preview) sample else live ?: fallback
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
                if (workout != null) seen = true else if (seen) finish()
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
            Surface(Modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
                Column(Modifier.fillMaxSize().safeDrawingPadding().wrapContentWidth()
                    .widthIn(max = 600.dp).fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(onClick = finish) {
                            Icon(Icons.Rounded.KeyboardArrowDown, "Minimize workout")
                        }
                        Text(workout?.type ?: "Workout", style = displayStyle, fontSize = 26.sp,
                            modifier = Modifier.weight(1f).padding(horizontal = 12.dp), maxLines = 1,
                            overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                        if (workout != null) Text(when {
                            workout.stale(now) -> "Offline"
                            workout.paused -> "Paused"
                            preview -> "Preview"
                            workout.demo -> "Demo"
                            else -> "Live"
                        }, Modifier.background(colors.secondaryContainer, CircleShape)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                            color = colors.onSecondaryContainer, fontFamily = flex)
                    }
                    if (workout == null) Text("Waiting for your watch…")
                    else {
                        Summary(workout, now, Modifier.weight(1f))
                        if (!preview) error?.let { Text(it, color = colors.error) }
                        if (workout.actions.isNotEmpty() && !workout.stale(now)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                val toggle = if (workout.paused) Action.RESUME else Action.PAUSE
                                if (toggle in workout.actions) Button(onClick = { perform(toggle) },
                                    enabled = preview || pending == null, modifier = Modifier.weight(1.2f).heightIn(min = 64.dp)) {
                                    Icon(if (workout.paused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, null)
                                    Text(if (workout.paused) " Resume" else " Pause", fontFamily = flex, fontSize = 17.sp)
                                }
                                if (stopMirror || Action.END in workout.actions) Button(onClick = { confirm = true },
                                    enabled = preview || pending == null, modifier = Modifier.weight(1f).heightIn(min = 64.dp),
                                    colors = ButtonDefaults.buttonColors(colors.errorContainer, colors.onErrorContainer)) {
                                    Icon(Icons.Rounded.Stop, null)
                                    Text(if (stopMirror) " Stop mirroring" else " End", fontFamily = flex, fontSize = 17.sp)
                                }
                            }
                        }
                    }
                }
            }
            if (confirm && workout != null && !workout.stale(now) && (stopMirror || Action.END in workout.actions)) AlertDialog(onDismissRequest = { confirm = false },
                title = { Text(if (stopMirror) "Stop mirroring?" else if (workout.demo) "End demo?" else "End workout?", fontFamily = flex) },
                text = { Text(if (stopMirror) "Save the latest readings to history. If Fitbit is still recording, it will keep going." else if (preview) "This shows your sample results." else "This will request an end on your watch.") },
                confirmButton = { TextButton(onClick = { confirm = false; perform(if (stopMirror) Action.STOP_MIRROR else Action.END) }) { Text(if (stopMirror) "Save and stop" else "End", color = colors.error) } },
                dismissButton = { TextButton(onClick = { confirm = false }) { Text("Cancel") } })
        }
    }
}

@Composable
internal fun WorkoutResults(workout: Workout, close: () -> Unit, modifier: Modifier = Modifier,
                            saved: String? = null, done: () -> Unit) {
    Surface(modifier.fillMaxSize(), color = colors.surface, contentColor = colors.onSurface) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().wrapContentWidth()
            .widthIn(max = 600.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                FilledTonalIconButton(onClick = close) {
                    Icon(Icons.Rounded.KeyboardArrowDown, "Close results")
                }
                Column(Modifier.weight(1f)) {
                    Text(saved ?: if (workout.manualStop) "Mirroring stopped" else if (workout.demo) "Demo results" else "Workout complete",
                        color = colors.primary, style = MaterialTheme.typography.labelLarge)
                    Text(workout.type, style = displayStyle, fontSize = 26.sp, maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                }
            }
            Summary(workout, workout.at, Modifier.weight(1f))
            Button(onClick = done, modifier = Modifier.fillMaxWidth().heightIn(min = 64.dp)) {
                Icon(Icons.Rounded.Check, null)
                Spacer(Modifier.width(8.dp))
                Text("Done", fontFamily = flex, fontSize = 18.sp)
            }
        }
    }
}

@Composable
private fun Summary(w: Workout, now: Long, modifier: Modifier) {
    val readings = w.readings(now)
    val elapsed = w.time(now)
    val heightPx = androidx.compose.ui.platform.LocalWindowInfo.current.containerSize.height
    val compact = heightPx < with(androidx.compose.ui.platform.LocalDensity.current) { 520.dp.toPx() }
    val pages = rememberPagerState { if (readings.size > 1) readings.size + 1 else 1 }
    Column(modifier.fillMaxWidth().then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier), verticalArrangement = Arrangement.spacedBy(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        val message = when {
            w.ended && readings.isEmpty() && elapsed == null -> "No readings were recorded."
            w.ended && readings.isEmpty() -> null
            w.stale(now) -> "Connection lost. Showing the last watch update."
            readings.isEmpty() && now - w.sampled > STALE -> "Waiting for fresh readings"
            readings.isEmpty() && elapsed == null -> "Waiting for readings from Fitbit…"
            readings.isEmpty() -> "Fitbit is sharing elapsed time only."
            readings.all { it.value == "—" } -> if (w.paused) "Workout paused" else "Waiting for watch readings…"
            readings.any { it.value.startsWith("≈") } -> "≈ indicates a watch estimate"
            else -> null
        }
        if (readings.isNotEmpty()) {
            HorizontalPager(pages, if (compact) Modifier.height(180.dp) else Modifier.weight(1f), pageSpacing = 16.dp) { page ->
                val items = if (page == 0) readings else listOfNotNull(readings.getOrNull(page - 1))
                BoxWithConstraints(Modifier.fillMaxSize()) {
                    val height = (maxHeight - 6.dp * (items.size - 1)) / items.size.coerceAtLeast(1)
                    Column(Modifier.verticalScroll(rememberScrollState()),
                        verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        items.forEachIndexed { index, metric ->
                            val top = if (index == 0) 36.dp else 10.dp
                            val bottom = if (index == items.lastIndex) 36.dp else 10.dp
                            Metric(metric, now, Modifier.fillMaxWidth().heightIn(min = height.coerceAtLeast(96.dp))
                                .background(colors.surfaceContainer, RoundedCornerShape(top, top, bottom, bottom)),
                                items.size == 1)
                        }
                    }
                }
            }
            if (pages.pageCount > 1) WorkoutPageIndicator(pages)
        }
        if (elapsed != null) {
            val solo = readings.isEmpty()
            Surface(if (solo && !compact) Modifier.fillMaxWidth().weight(1f) else Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(36.dp), color = colors.primaryContainer) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp),
                    verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(if (w.ended) "Total time" else if (w.paused) "Paused" else "Elapsed time", fontFamily = flex)
                    Text(duration(elapsed), style = displayStyle, maxLines = 1,
                        autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(16.sp, if (solo) 112.sp else 52.sp))
                }
            }
        }
        if (message != null) Text(message, color = colors.onSurfaceVariant)
    }
}

@Composable
private fun Metric(metric: Reading, now: Long, modifier: Modifier, focus: Boolean) {
    Column(modifier.padding(horizontal = 22.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (focus) Alignment.CenterHorizontally else Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(when (metric.name) {
                "Heart rate" -> Icons.Rounded.Favorite
                "Distance" -> Icons.Rounded.Route
                "Energy" -> Icons.Rounded.LocalFireDepartment
                "Active Zone Minutes" -> Icons.Rounded.Timer
                "Steps" -> Icons.AutoMirrored.Rounded.DirectionsWalk
                else -> Icons.Rounded.Speed
            }, null, tint = if (metric.name == "Heart rate") colors.error else colors.primary)
            Text(metric.name, color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
            metric.lastSample?.let { now - it }?.takeIf { it > STALE }?.let { age ->
                Text(if (age < 60_000) "${age / 1000}s ago" else "${age / 60_000}m ago",
                    color = colors.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(metric.value, style = displayStyle, maxLines = 1, modifier = Modifier.weight(1f, false),
                autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(18.sp, if (focus) 112.sp else 48.sp))
            Text(metric.unit, Modifier.padding(start = 10.dp), color = colors.onSurfaceVariant, fontFamily = flex)
        }
    }
}
