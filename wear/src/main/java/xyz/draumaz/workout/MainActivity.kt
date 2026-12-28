package xyz.draumaz.workout

import android.app.NotificationManager
import android.content.ComponentName
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import com.google.android.gms.wearable.Wearable
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    private var granted by mutableStateOf(false)
    private var connected by mutableStateOf(false)
    override fun onResume() {
        super.onResume()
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
                    while (workout != null) {
                        now = System.currentTimeMillis()
                        delay(1000)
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
                        Button(onClick = { Mirror.toggleDemo(applicationContext) }) {
                            Text(if (workout == null) "Start demo" else "End demo")
                        }
                    }
                }
            }
        }
    }
}
