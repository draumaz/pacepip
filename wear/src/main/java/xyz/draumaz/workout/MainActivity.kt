package xyz.draumaz.workout

import android.Manifest
import xyz.draumaz.workout.shared.R.string.app_name
import android.app.NotificationManager
import androidx.core.net.toUri
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.*
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var granted by mutableStateOf(false)
    private var connected by mutableStateOf(false)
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

    override fun onResume() {
        super.onResume()
        refreshHealth()
        refreshNotificationAccess()
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { connected = it.isNotEmpty() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val workout by Mirror.current.collectAsState()
                val status by Mirror.status.collectAsState()
                LaunchedEffect(status) { refreshNotificationAccess() }
                var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
                LaunchedEffect(workout?.id) {
                    lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                        while (workout != null) {
                            now = System.currentTimeMillis()
                            delay(1000)
                        }
                    }
                }
                Column(Modifier.fillMaxSize().background(Color.Black).verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                    horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(if (workout?.demo == true) "Demo" else workout?.type ?: getString(app_name),
                        color = Color(0xFFBEF679), fontSize = 22.sp)
                    workout?.time(now)?.let { Text(duration(it), fontSize = 24.sp) }
                    Text(status, textAlign = TextAlign.Center)
                    Text(if (connected) "Phone paired" else "No phone nearby", color = Color.LightGray, fontSize = 12.sp)
                    val reading by FitbitAccessibility.connected.collectAsState()
                    if (workout?.actions?.contains(Action.STOP_MIRROR) == true) {
                        Button(onClick = { Mirror.session?.stopMirroring() }) { Text("Stop mirroring") }
                        Text("Fitbit keeps recording.", fontSize = 12.sp)
                    }
                    if (!reading) {
                        Text("Tap Accessibility, select Pacepip and turn it on.", textAlign = TextAlign.Center)
                        Text(getString(R.string.fitbit_access_description), fontSize = 12.sp, textAlign = TextAlign.Center)
                        Button(onClick = {
                            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                        }) { Text("Accessibility") }
                    } else {
                        Text("Start in Fitbit and keep the timer visible for a few seconds.",
                            textAlign = TextAlign.Center, fontSize = 13.sp)
                    }
                    if (BuildConfig.DEBUG && (reading || granted) && workout?.demo != false) {
                        Button(onClick = { Mirror.toggleDemo() }) {
                            Text(if (workout == null) "Start demo" else "End demo")
                        }
                    }
                    var more by rememberSaveable { mutableStateOf(false) }
                    Button(onClick = { more = !more }) { Text(if (more) "Show less" else "More options") }
                    if (more) {
                        Text(if (granted) "Notification access on" else "Optional notification access",
                            textAlign = TextAlign.Center)
                        Text("Allows access to all notifications. Pacepip uses Fitbit’s for workout names, timing and background detection.",
                            fontSize = 12.sp, textAlign = TextAlign.Center)
                        if (!granted) NotificationSetup()
                        val healthStatus by WatchHealth.status.collectAsState()
                        Text(healthStatus, textAlign = TextAlign.Center)
                        Text("Optional watch readings during Fitbit workouts. Estimates may differ from Fitbit.",
                            textAlign = TextAlign.Center, fontSize = 12.sp)
                        if (!activity) Button(onClick = { request.launch(Manifest.permission.ACTIVITY_RECOGNITION) }) {
                            Text("Motion & energy")
                        }
                        if (!heart) Button(onClick = { request.launch(heartPermission) }) {
                            Text("Heart rate")
                        } else if (!background && backgroundPermission != null) {
                            Text("To receive heart rate with Fitbit open, allow background access.",
                                textAlign = TextAlign.Center, fontSize = 12.sp)
                            Button(onClick = { request.launch(backgroundPermission) }) { Text("Allow background") }
                        }
                        Button(onClick = {
                            startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, "package:$packageName".toUri()))
                        }) { Text("App settings") }
                    }
                }
            }
        }
    }

    @Composable
    private fun NotificationSetup() {
        val settings = remember { Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) }
        var hasSettings by remember { mutableStateOf(settings.resolveActivity(packageManager) != null) }
        var showCommand by rememberSaveable { mutableStateOf(false) }
        if (hasSettings) {
            Button(onClick = {
                runCatching { startActivity(settings) }.onFailure {
                    hasSettings = false
                    showCommand = true
                }
            }) { Text("Set up") }
        }
        Button(onClick = { showCommand = true }) { Text("ADB command") }
        if (!hasSettings) {
            Text("Use a computer to allow notification access.", fontSize = 12.sp, textAlign = TextAlign.Center)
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
                Text("ADB setup", color = MaterialTheme.colorScheme.primary, textAlign = TextAlign.Center)
                Text("Connect only this watch to ADB. On your computer, run this as one line.",
                    fontSize = 12.sp, textAlign = TextAlign.Center)
                Text(command, Modifier.fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surfaceContainer, MaterialTheme.shapes.medium)
                    .padding(8.dp), fontFamily = FontFamily.Monospace, fontSize = 12.sp, lineHeight = 16.sp)
                Text("This lets ${getString(app_name)} read watch notifications to detect Fitbit workouts.",
                    fontSize = 12.sp, textAlign = TextAlign.Center)
                Button(onClick = {
                    refreshNotificationAccess()
                    showCommand = false
                }) { Text("Done") }
            }
        }
    }
}
