package xyz.draumaz.workout

import android.Manifest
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
        Mirror.listener?.refreshPermissions()
    }

    override fun onResume() {
        super.onResume()
        refreshHealth()
        granted = getSystemService(NotificationManager::class.java)
            .isNotificationListenerAccessGranted(ComponentName(this, FitbitListener::class.java))
        Wearable.getNodeClient(this).connectedNodes.addOnSuccessListener { connected = it.isNotEmpty() }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme {
                val workout by Mirror.current.collectAsState()
                val status by Mirror.status.collectAsState()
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
                    Text(if (workout?.demo == true) "Demo" else workout?.type ?: "Workout",
                        color = Color(0xFFBEF679), fontSize = 22.sp)
                    workout?.time(now)?.let { Text(duration(it), fontSize = 24.sp) }
                    Text(status, textAlign = TextAlign.Center)
                    Text(if (connected) "Phone paired" else "No phone nearby", color = Color.LightGray, fontSize = 12.sp)
                    if (!granted) {
                        Button(onClick = {
                            runCatching { startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }
                                .onFailure { Mirror.status.value = "Enable access with ADB" }
                        }) { Text("Set up") }
                    } else if (BuildConfig.DEBUG && workout?.demo != false) {
                        Button(onClick = { Mirror.toggleDemo() }) {
                            Text(if (workout == null) "Start demo" else "End demo")
                        }
                    }
                    if (granted) {
                        val reading by FitbitAccessibility.connected.collectAsState()
                        Text(if (reading) "Fitbit screen access on" else "Optional Fitbit screen access",
                            textAlign = TextAlign.Center)
                        Text(getString(R.string.fitbit_access_description), fontSize = 12.sp, textAlign = TextAlign.Center)
                        Button(onClick = {
                            runCatching { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
                                .onFailure { startActivity(Intent(Settings.ACTION_SETTINGS)) }
                        }) { Text("Accessibility") }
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
}
