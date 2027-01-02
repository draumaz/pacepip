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
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.*
import androidx.core.content.edit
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
import androidx.compose.ui.platform.LocalView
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay

internal val flex = FontFamily(Font(R.font.google_sans_flex, variationSettings = FontVariation.Settings(
    FontVariation.Setting("wdth", 116f), FontVariation.Setting("wght", 735f),
    FontVariation.Setting("ROND", 100f), FontVariation.Setting("opsz", 32f))))
internal val displayStyle = TextStyle(fontFamily = flex, letterSpacing = (-0.6).sp, fontFeatureSettings = "tnum")
internal val colors @Composable get() = MaterialTheme.colorScheme

@Composable
internal fun Theme(content: @Composable () -> Unit) {
    val context = LocalContext.current
    MaterialExpressiveTheme(colorScheme = if (isSystemInDarkTheme()) dynamicDarkColorScheme(context)
        else dynamicLightColorScheme(context), motionScheme = MotionScheme.expressive(), content = content)
}

class MainActivity : ComponentActivity() {
    private var now by mutableStateOf(java.time.LocalDateTime.now())
    private var allowed by mutableStateOf(false)
    private var promoted by mutableStateOf(false)
    private val permission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { refresh() }
    private fun refresh() {
        now = java.time.LocalDateTime.now()
        val manager = getSystemService(NotificationManager::class.java)
        allowed = manager.areNotificationsEnabled() && manager.getNotificationChannel("live")?.importance != NotificationManager.IMPORTANCE_NONE
        promoted = Build.VERSION.SDK_INT >= 36 && manager.canPostPromotedNotifications()
        Phone.query(this)
    }
    override fun onResume() {
        super.onResume()
        refresh()
    }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        configureWorkoutWindow()
        setContent {
            Theme {
                var history by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
                var selected by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf<String?>(null) }
                val scroll = rememberScrollState()
                val motion = MaterialTheme.motionScheme
                AnimatedContent(history, Modifier.fillMaxSize().background(colors.surface), transitionSpec = {
                    val direction = if (targetState) 1 else -1
                    (slideInHorizontally(motion.defaultSpatialSpec()) { direction * it / 6 } +
                        scaleIn(motion.defaultSpatialSpec(), 0.97f) + fadeIn(motion.defaultEffectsSpec())) togetherWith
                        (slideOutHorizontally(motion.defaultSpatialSpec()) { -direction * it / 6 } +
                            fadeOut(motion.fastEffectsSpec()))
                }, label = "History navigation") { showHistory ->
                    if (showHistory) {
                        Surface { WorkoutHistory(selected) { history = false } }
                    } else Home(scroll) { selected = it; history = true }
                }
            }
        }
    }

    @Composable
    private fun Home(scroll: ScrollState, openHistory: (String?) -> Unit) {
        val view = LocalView.current
        val state by Phone.workout.collectAsStateWithLifecycle()
        val current = state?.takeUnless { it.ended }
        val status by Phone.status.collectAsStateWithLifecycle()
        val results by History.get(this).results.collectAsStateWithLifecycle(initialValue = null)
        val options = rememberOptions()
        val zone = java.time.ZoneId.systemDefault()
        val format = remember(locale) {
            java.time.format.DateTimeFormatter.ofLocalizedDateTime(java.time.format.FormatStyle.MEDIUM,
                java.time.format.FormatStyle.SHORT).withLocale(locale)
        }
        val watchReady = status == "Ready for Fitbit" || status == "Mirroring workout" || status == "Connected"
        val checking = status == Phone.CHECKING || status == Phone.WAITING
        var timedOut by remember(checking) { mutableStateOf(false) }
        LaunchedEffect(checking) {
            if (checking) {
                delay(5000)
                timedOut = true
            }
        }
        val offline = !watchReady && (!checking || timedOut)
        val compact = allowed && (Build.VERSION.SDK_INT < 36 || promoted) && !offline
        val mood = when {
            current != null && current.stale(System.currentTimeMillis()) -> Mood.OFFLINE
            current?.paused == true -> Mood.PAUSED
            current != null -> Mood.LIVE
            offline -> Mood.OFFLINE
            checking -> Mood.CHECKING
            else -> Mood.READY
        }
        Surface(Modifier.fillMaxSize(), color = colors.surface) {
            Column(Modifier.windowInsetsPadding(topAndSideInsets).verticalScroll(scroll)
                .windowInsetsPadding(bottomInsets).wrapContentWidth()
                .widthIn(max = 620.dp).fillMaxWidth().padding(horizontal = 20.dp, vertical = 20.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Text(getString(SharedR.string.app_name), Modifier.weight(1f), style = displayStyle,
                        maxLines = 1, autoSize = androidx.compose.foundation.text.TextAutoSize.StepBased(20.sp, 40.sp))
                    CustomizeButton()
                }
                Spacer(Modifier.height(16.dp))
                Surface(Modifier.fillMaxWidth(), shape = RoundedCornerShape(40.dp), color = colors.primaryContainer) {
                    Column(Modifier.animateContentSize(MaterialTheme.motionScheme.defaultSpatialSpec()).padding(22.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                            Pip(mood)
                            Column(Modifier.weight(1f)) {
                                Text(getString(when {
                                    now.hour < 12 -> R.string.good_morning
                                    now.hour < 18 -> R.string.good_afternoon
                                    else -> R.string.good_evening
                                }), style = MaterialTheme.typography.labelLarge)
                                val title = when {
                                    current?.demo == true -> getString(R.string.demo_workout)
                                    current != null -> workoutLabel(current.type)
                                    offline -> getString(R.string.check_watch)
                                    else -> getString(R.string.ready)
                                }
                                AnimatedContent(title, label = "Workout title") {
                                    Text(it, style = displayStyle, fontSize = 24.sp)
                                }
                            }
                        }
                        AnimatedContent(current?.id, label = "Open workout") { id ->
                            if (id == null) {
                                Text(getString(if (offline) R.string.connect_watch else R.string.start_fitbit))
                            } else {
                                Button(onClick = view.withKeyTap {
                                    startActivity(Intent(this@MainActivity, Dashboard::class.java))
                                }, modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                                    shapes = ButtonDefaults.shapes()) {
                                    Icon(Icons.AutoMirrored.Rounded.DirectionsRun, null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(getString(R.string.view_workout), fontFamily = flex)
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                if (!compact) SetupSection(watchReady, checking, timedOut, status, compact)
                results?.takeIf { it.isNotEmpty() }?.let { rows ->
                    WeekCard(rows, now.toLocalDate(), zone)
                    val latest = rows.first()
                    Spacer(Modifier.height(12.dp))
                    Surface(onClick = view.withKeyTap { openHistory(latest.id) }, shape = RoundedCornerShape(32.dp),
                        color = colors.surfaceContainer) {
                        Column {
                            Text(getString(R.string.last_workout), modifier = Modifier.padding(start = 20.dp, top = 16.dp),
                                style = displayStyle, fontSize = 20.sp)
                            WorkoutRow(latest, format.format(latest.finished(zone)), options.units(locale)) {
                                Icon(Icons.Rounded.ChevronRight, null, Modifier.padding(end = 12.dp))
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
                FilledTonalButton(onClick = view.withKeyTap { openHistory(null) },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp), shapes = ButtonDefaults.shapes()) {
                    Icon(Icons.Rounded.History, null)
                    Spacer(Modifier.width(10.dp))
                    Text(getString(R.string.history), fontFamily = flex)
                }
                Spacer(Modifier.height(12.dp))
                if (compact) SetupSection(watchReady, checking, timedOut, status, compact)
                PacepipFooter()
            }
        }
    }

    @Composable
    private fun SetupSection(watchReady: Boolean, checking: Boolean, timedOut: Boolean, status: String, compact: Boolean) {
        var expanded by remember(compact) { mutableStateOf(false) }
        val description = getString(if (expanded) R.string.expanded else R.string.collapsed)
        if (compact) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp))
                .background(colors.surfaceContainer)
                .semantics { stateDescription = description }
                .clickable(onClick = LocalView.current.withKeyTap { expanded = !expanded }).padding(18.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Icon(if (watchReady) Icons.Rounded.CheckCircle else Icons.Rounded.Settings,
                    null, tint = colors.primary)
                Text(if (watchReady) getString(R.string.setup_ready) else getString(R.string.setup_checking),
                    Modifier.weight(1f), fontFamily = flex, fontSize = 18.sp)
                Icon(if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore, null)
            }
        } else {
            Text(getString(R.string.setup), style = displayStyle, fontSize = 22.sp, modifier = Modifier.padding(start = 12.dp, bottom = 12.dp))
        }
        val motion = MaterialTheme.motionScheme
        AnimatedVisibility(!compact || expanded,
            enter = expandVertically(motion.defaultSpatialSpec(), expandFrom = Alignment.Top) + fadeIn(motion.fastEffectsSpec()),
            exit = shrinkVertically(motion.defaultSpatialSpec(), shrinkTowards = Alignment.Top) + fadeOut(motion.fastEffectsSpec())) {
            Column {
                if (compact) Spacer(Modifier.height(8.dp))
                Setup(Icons.Rounded.Watch, getString(R.string.watch), watchStatus(status), watchReady, first = true) {
                    refresh()
                }
                Setup(Icons.Rounded.Notifications, getString(R.string.notifications), if (allowed) getString(R.string.enabled) else getString(R.string.allow_updates), allowed) {
                    if (!getSystemService(NotificationManager::class.java).areNotificationsEnabled() && !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
                        && !getPreferences(0).getBoolean("asked", false)) {
                        getPreferences(0).edit { putBoolean("asked", true) }
                        permission.launch(Manifest.permission.POST_NOTIFICATIONS)
                    } else startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                        .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                }
                Setup(Icons.Rounded.Timer, getString(R.string.live_updates), when {
                    Build.VERSION.SDK_INT < 36 -> getString(R.string.standard_updates)
                    promoted -> getString(R.string.enabled)
                    else -> getString(R.string.enable_timer)
                }, ready = promoted || Build.VERSION.SDK_INT < 36, last = true) {
                    val settings = if (Build.VERSION.SDK_INT >= 36)
                        Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
                    else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    settings.putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                    runCatching { startActivity(settings) }.onFailure {
                        startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                            .putExtra(Settings.EXTRA_APP_PACKAGE, packageName))
                    }
                }
                if (!watchReady && (!checking || timedOut)) Text(getString(R.string.setup_help),
                    Modifier.padding(14.dp), color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

@Composable
private fun PacepipFooter() {
    val primary = colors.primary
    val view = LocalView.current
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val noBrowser = stringResource(R.string.no_browser)
    val byline = stringResource(R.string.byline, BuildConfig.VERSION_NAME)
    fun open(url: String) {
        runCatching { uriHandler.openUri(url) }.onFailure {
            android.widget.Toast.makeText(context, noBrowser, android.widget.Toast.LENGTH_SHORT).show()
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
        Text(stringResource(R.string.tagline), style = MaterialTheme.typography.bodySmall,
            color = colors.onSurfaceVariant, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(buildAnnotatedString {
            append(byline + " ")
            withLink(LinkAnnotation.Clickable("draumaz",
                TextLinkStyles(SpanStyle(color = primary, fontWeight = FontWeight.SemiBold)),
                linkInteractionListener = { open("https://github.com/draumaz") })) {
                append("draumaz")
            }
        }, style = MaterialTheme.typography.labelMedium, color = colors.onSurfaceVariant)
        Spacer(Modifier.height(8.dp))
        TextButton(onClick = view.withKeyTap { open("https://github.com/draumaz/pacepip") },
            shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Code, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.source))
        }
        Spacer(Modifier.height(4.dp))
        FilledTonalButton(onClick = view.withKeyTap { open("https://ko-fi.com/draumaz") },
            shapes = ButtonDefaults.shapes()) {
            Icon(Icons.Rounded.Favorite, null, Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.support))
        }
    }
}

@Composable
private fun Setup(icon: ImageVector, title: String, detail: String, ready: Boolean, first: Boolean = false,
                  last: Boolean = false, click: () -> Unit) {
    val top = if (first) 30.dp else 7.dp
    val bottom = if (last) 30.dp else 7.dp
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(top, top, bottom, bottom))
        .background(colors.surfaceContainer).clickable(onClick = LocalView.current.withKeyTap(click)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        Icon(icon, null, Modifier.background(colors.secondaryContainer, CircleShape).padding(10.dp),
            tint = colors.onSecondaryContainer)
        Column(Modifier.weight(1f)) {
            Text(title, fontFamily = flex, fontSize = 17.sp)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = colors.onSurfaceVariant)
        }
        if (ready) Icon(Icons.Rounded.CheckCircle, stringResource(R.string.complete), tint = colors.primary)
        else Icon(Icons.Rounded.ChevronRight, null)
    }
    Spacer(Modifier.height(3.dp))
}
