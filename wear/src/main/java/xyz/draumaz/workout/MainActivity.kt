package xyz.draumaz.workout

import android.Manifest
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.res.colorResource
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.*
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.wearable.CapabilityClient
import com.google.android.gms.wearable.DataClient
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay
import xyz.draumaz.workout.shared.R as SharedR

class MainActivity : ComponentActivity() {
    private var granted by mutableStateOf(false)
    private var connection by mutableIntStateOf(R.string.checking)
    private var queued by mutableStateOf(emptySet<String>())
    private var resultRequest = 0
    private var activity by mutableStateOf(false)
    private var heart by mutableStateOf(false)
    private var background by mutableStateOf(false)
    private val request = registerForActivityResult(ActivityResultContracts.RequestPermission()) {
        refreshHealth()
    }

    private fun refreshHealth() {
        activity = allowed(Manifest.permission.ACTIVITY_RECOGNITION)
        heart = allowed(heartPermission)
        background = backgroundPermission?.let { allowed(it) } ?: true
        Mirror.session?.refreshPermissions()
    }

    private fun refreshNotificationAccess() {
        granted = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, FitbitListener::class.java))
    }

    private var generation = 0
    private var available = false
    private val link = CapabilityClient.OnCapabilityChangedListener { checkPhone() }
    private val changes = DataClient.OnDataChangedListener { checkResults() }
    private val results = "wear://*$RESULTS".toUri()

    private fun checkPhone() {
        if (!available) {
            connection = R.string.play_services
            return
        }
        val request = ++generation
        Wearable.getCapabilityClient(this).getCapability(PHONE_CAPABILITY, CapabilityClient.FILTER_REACHABLE)
            .addOnCompleteListener(this) { capability ->
                if (request != generation) return@addOnCompleteListener
                if (capability.isSuccessful && capability.result.nodes.isNotEmpty()) connection = R.string.paired
                else Wearable.getNodeClient(this).connectedNodes.addOnCompleteListener(this) { nodes ->
                    if (request == generation) connection =
                        if (nodes.isSuccessful && nodes.result.isNotEmpty()) R.string.app_missing else R.string.missing_phone
                }
            }
    }

    private fun checkResults() {
        if (!available) return
        val request = ++resultRequest
        Wearable.getDataClient(this).getDataItems(results, DataClient.FILTER_PREFIX).addOnSuccessListener { items ->
            try {
                if (request == resultRequest) queued = items.mapNotNullTo(mutableSetOf()) { it.uri.lastPathSegment }
            } finally {
                items.release()
            }
        }
    }

    override fun onStart() {
        super.onStart()
        available = GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) == ConnectionResult.SUCCESS
        if (!available) return
        Wearable.getCapabilityClient(this).addListener(link, PHONE_CAPABILITY)
        Wearable.getDataClient(this).addListener(changes, results, DataClient.FILTER_PREFIX)
    }

    override fun onStop() {
        resultRequest++
        if (available) {
            Wearable.getCapabilityClient(this).removeListener(link, PHONE_CAPABILITY)
            Wearable.getDataClient(this).removeListener(changes)
        }
        available = false
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        refreshHealth()
        refreshNotificationAccess()
        checkPhone()
        checkResults()
        resultOutbox.retry(applicationContext)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = dynamicColorScheme(this) ?: ColorScheme()) {
                AppScaffold {
                    val view = LocalView.current
                    var more by rememberSaveable { mutableStateOf(false) }
                    BackHandler(enabled = more) { more = false }
                    val workout by Mirror.current.collectAsStateWithLifecycle()
                    val staged by resultOutbox.staged.collectAsStateWithLifecycle()
                    // A result can exist in both places while the Data Layer accepts it.
                    val pending = remember(queued, staged) { (queued + staged).size }
                    val status by Mirror.status.collectAsStateWithLifecycle()
                    val reading by FitbitAccessibility.connected.collectAsStateWithLifecycle()
                    LaunchedEffect(status) { refreshNotificationAccess() }
                    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                    LaunchedEffect(workout?.id, workout?.paused) {
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            while (workout != null && workout?.paused == false) {
                                now = System.currentTimeMillis()
                                delay(1000)
                            }
                        }
                    }
                    var confirm by remember(workout?.id) { mutableStateOf(false) }
                    key(more) {
                        val list = rememberLazyListState()
                        ScreenScaffold(scrollState = list, edgeButton = {
                            EdgeButton(onClick = view.withKeyTap { more = !more }) {
                                Text(stringResource(if (more) R.string.less else R.string.more))
                            }
                        }) { padding ->
                            LazyColumn(Modifier.fillMaxSize().padding(horizontal = 18.dp), state = list,
                                contentPadding = padding, horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                if (more) {
                                    item { MoreOptions() }
                                } else {
                                    item {
                                        Row(verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                            Image(painterResource(SharedR.drawable.pip), null, Modifier.size(32.dp)
                                                .background(colorResource(SharedR.color.pip_background), CircleShape))
                                            Text(when {
                                                workout?.demo == true -> stringResource(R.string.demo)
                                                workout != null -> workoutLabel(requireNotNull(workout).type)
                                                else -> stringResource(SharedR.string.app_name)
                                            }, color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center,
                                                style = MaterialTheme.typography.titleMedium)
                                        }
                                    }
                                    workout?.time(now)?.let { time ->
                                        item { Text(duration(time), style = MaterialTheme.typography.numeralMedium) }
                                    }
                                    item {
                                        Text(if (workout?.paused == true) stringResource(R.string.tile_paused)
                                            else watchStatus(status), textAlign = TextAlign.Center,
                                            style = MaterialTheme.typography.bodyMedium)
                                    }
                                    if (workout?.actions?.contains(Action.STOP_MIRROR) == true) item {
                                        Button(onClick = view.withKeyTap { confirm = true }) {
                                            Text(stringResource(R.string.stopped))
                                        }
                                    }
                                    if (!reading) {
                                        item { Hint(stringResource(R.string.instruction)) }
                                        item { Hint(stringResource(R.string.fitbit_access_description)) }
                                        item {
                                            Button(onClick = view.withKeyTap {
                                                runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                                    .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                                            }) { Text(stringResource(R.string.accessibility)) }
                                        }
                                    } else if (workout == null) item { Hint(stringResource(R.string.start_hint)) }
                                    item { Hint(stringResource(connection)) }
                                    if (pending > 0) item { Hint(stringResource(R.string.waiting_results, pending)) }
                                    if (connection == R.string.app_missing || connection == R.string.missing_phone) item {
                                        FilledTonalButton(onClick = view.withKeyTap {
                                            connection = R.string.checking
                                            checkPhone()
                                            checkResults()
                                            resultOutbox.retry(applicationContext)
                                        }) { Text(stringResource(R.string.check_again)) }
                                    }
                                    if (BuildConfig.DEBUG && (reading || granted) && workout?.demo != false) item {
                                        Button(onClick = view.withKeyTap { Mirror.toggleDemo() }) {
                                            Text(stringResource(if (workout == null) R.string.start_demo else R.string.end_demo))
                                        }
                                    }
                                }
                            }
                        }
                    }
                    Dialog(visible = confirm, onDismissRequest = { confirm = false }) {
                        val dialog = LocalView.current
                        Column(Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState())
                            .padding(horizontal = 22.dp, vertical = 28.dp), horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(stringResource(R.string.stop_title), textAlign = TextAlign.Center)
                            Hint(stringResource(R.string.keep_recording))
                            Button(onClick = dialog.withKeyTap {
                                confirm = false
                                if (Mirror.current.value?.id == workout?.id) Mirror.session?.stopMirroring()
                            }) { Text(stringResource(R.string.save)) }
                            FilledTonalButton(onClick = dialog.withKeyTap { confirm = false }) {
                                Text(stringResource(R.string.cancel))
                            }
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun Hint(value: String) {
        Text(value, textAlign = TextAlign.Center, style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

    @Composable
    private fun MoreOptions() {
        val view = LocalView.current
        val healthStatus by WatchHealth.status.collectAsStateWithLifecycle()
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stringResource(if (granted) R.string.notification_on else R.string.notification_optional),
                textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
            Hint(stringResource(R.string.notification_hint))
            if (!granted) NotificationSetup()
            Text(stringResource(when (healthStatus) {
                "Metrics paused" -> R.string.metrics_paused
                "Backup readings off" -> R.string.metrics_off
                "Checking watch sensors…" -> R.string.metrics_checking
                "No supported metrics" -> R.string.metrics_none
                "Metrics unavailable" -> R.string.metrics_unavailable
                "Waiting for watch readings" -> R.string.metrics_waiting
                "Metric access lost" -> R.string.metrics_lost
                "Receiving watch data" -> R.string.metrics_receiving
                else -> R.string.metrics_idle
            }), textAlign = TextAlign.Center)
            Hint(stringResource(R.string.optional_readings))
            if (!activity) Button(onClick = view.withKeyTap {
                request.launch(Manifest.permission.ACTIVITY_RECOGNITION)
            }) {
                Text(stringResource(R.string.activity))
            }
            if (!heart) Button(onClick = view.withKeyTap { request.launch(heartPermission) }) {
                Text(stringResource(R.string.heart))
            } else if (!background && backgroundPermission != null) {
                Hint(stringResource(R.string.background_info))
                Button(onClick = view.withKeyTap { request.launch(backgroundPermission) }) {
                    Text(stringResource(R.string.background_access))
                }
            }
            Button(onClick = view.withKeyTap {
                startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
            }) { Text(stringResource(R.string.app_settings)) }
        }
    }

    @Composable
    private fun NotificationSetup() {
        val view = LocalView.current
        val settings = remember { Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
        var hasSettings by remember { mutableStateOf(settings.resolveActivity(packageManager) != null) }
        var showCommand by rememberSaveable { mutableStateOf(false) }
        if (hasSettings) {
            Button(onClick = view.withKeyTap {
                runCatching { startActivity(settings) }.onFailure {
                    hasSettings = false
                    showCommand = true
                }
            }) { Text(stringResource(R.string.set_up)) }
        }
        Button(onClick = view.withKeyTap { showCommand = true }) { Text(stringResource(R.string.adb_command)) }
        if (!hasSettings) {
            Text(stringResource(R.string.adb_computer), fontSize = 12.sp, textAlign = TextAlign.Center)
        }
        Dialog(visible = showCommand, onDismissRequest = { showCommand = false }) {
            val command = remember {
                val listener = ComponentName(this@MainActivity, FitbitListener::class.java)
                "adb shell cmd notification allow_listener " + listener.flattenToShortString()
            }
            Column(
                Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 36.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(stringResource(R.string.adb_setup), color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                Text(stringResource(R.string.adb_instructions),
                    fontSize = 12.sp, textAlign = TextAlign.Center)
                Text(command, Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
                    .padding(8.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
                Text(stringResource(R.string.adb_detail),
                    fontSize = 12.sp, textAlign = TextAlign.Center)
                Button(onClick = LocalView.current.withKeyTap {
                    refreshNotificationAccess()
                    showCommand = false
                }) { Text(stringResource(R.string.done)) }
            }
        }
    }
}
