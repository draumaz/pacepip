package xyz.draumaz.workout

import android.app.*
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.net.toUri
import androidx.core.graphics.createBitmap
import androidx.core.graphics.withScale
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.drawable.Icon
import androidx.compose.material3.MaterialShapes
import androidx.graphics.shapes.toPath
import android.os.Build
import android.os.Handler
import android.os.Looper
import androidx.annotation.RequiresApi
import com.google.android.gms.wearable.*
import kotlinx.coroutines.flow.MutableStateFlow
import androidx.annotation.DrawableRes

private const val WORKOUT_ID = 1
private const val RESULT_ID = 3
private const val SESSION = "xyz.draumaz.workout.session"

object Phone {
    val main = Handler(Looper.getMainLooper())
    val workout = MutableStateFlow<Workout?>(null)
    val pending = MutableStateFlow<Command?>(null)
    val error = MutableStateFlow<String?>(null)
    const val CHECKING = "Checking connection…"
    const val WAITING = "Waiting for the watch app…"
    val status = MutableStateFlow(CHECKING)
    private var source: String? = null
    private var latest = 0L
    private val finishedIds = linkedSetOf<String>()
    private val trace = PulseTrace()
    private var expiry: Runnable? = null

    fun query(context: Context) {
        val app = context.applicationContext
        reconcile(app)
        Wearable.getNodeClient(app).connectedNodes.addOnSuccessListener {
            status.value = if (it.isEmpty()) "No watch connected" else WAITING
            it.forEach { node -> Wearable.getMessageClient(app).sendMessage(node.id, QUERY, byteArrayOf()) }
        }.addOnFailureListener { status.value = "Watch unreachable" }
        workout.value?.let { if (!it.ended && !it.stale(System.currentTimeMillis())) app.notifyWorkout(it) }
    }

    private fun reconcile(app: Context) {
        Wearable.getDataClient(app).getDataItems("wear://*$RESULTS".toUri(), DataClient.FILTER_PREFIX)
            .addOnSuccessListener { items ->
                try {
                    items.forEach { receiveItem(app, it.uri, it.data) }
                } finally {
                    items.release()
                }
            }
    }

    fun receiveItem(app: Context, uri: Uri, bytes: ByteArray?) {
        val result = resultPacket(uri.path, bytes) ?: return
        receive(app, result, uri.host ?: return) {
            // Delete only this originating node's item, and only after SQLite commits.
            Wearable.getDataClient(app).deleteDataItems(uri)
        }
    }

    fun receive(app: Context, incoming: Workout, node: String, acknowledge: () -> Unit = {}) {
        val now = System.currentTimeMillis()
        if (!incoming.ended) {
            if (incoming.id in finishedIds || incoming.at < latest || now - incoming.at !in -5000L until STALE) return
            trace.record(incoming)
            display(app, trace.attach(incoming), node)
            return
        }
        val next = trace.attach(incoming.withFinalSamples(workout.value))
        if (finishedIds.add(next.id) && finishedIds.size > 64) finishedIds.remove(finishedIds.first())
        fun present() {
            val active = workout.value?.takeUnless { it.ended }
            val postedId = if (active != null) null else {
                // The watch may finish after Android reclaimed the companion process.
                app.getSystemService(NotificationManager::class.java).activeNotifications
                    .find { it.id == WORKOUT_ID }?.notification?.extras?.getString(SESSION)
            }
            if (shouldPresentResult(next, System.currentTimeMillis(), latest, active?.id, postedId)) {
                trace.clear()
                display(app, next, node)
            } else if (!next.demo) {
                // A recovered result gets its own notification. Leave the dashboard,
                // timer and any newer Live Update untouched.
                app.notifyWorkout(next, cancelLive = false)
            }
        }
        if (next.demo) present() else History.get(app).save(next) { inserted ->
            acknowledge()
            if (inserted) present()
        }
    }

    private fun display(app: Context, next: Workout, node: String) {
        val now = System.currentTimeMillis()
        latest = maxOf(latest, next.at)
        status.value = "Connected"
        source = node
        if (next.id != workout.value?.id || next.ended) {
            error.value = null
            pending.value = null
        }
        if (BuildConfig.DEBUG && next.fitbit.isNotEmpty() && workout.value?.fitbit?.keys != next.fitbit.keys) {
            android.util.Log.d("WorkoutAccess", "Received Fitbit fields=" + next.fitbit.keys)
        }
        expiry?.let(main::removeCallbacks)
        expiry = null
        workout.value = next
        app.notifyWorkout(next)
        if (!next.ended) {
            expiry = Runnable {
                app.getSystemService(NotificationManager::class.java).cancel(WORKOUT_ID)
                status.value = "Watch unreachable"
                // StateFlow can retain an equal instance after a duplicate packet.
                main.postDelayed({ if (workout.value == next) workout.value = null }, EXPIRY - STALE)
            }.also { main.postDelayed(it, next.remainingFreshness(now)) }
        }
    }

    fun dismissResult(context: Context, id: String) {
        context.getSystemService(NotificationManager::class.java).cancel(id, RESULT_ID)
        val current = workout.value
        if (current?.ended == true && current.id == id) workout.value = null
    }

    fun viewing(context: Context, id: String) {
        val node = source ?: return
        if (workout.value?.id != id) return
        Wearable.getMessageClient(context).sendMessage(node, VIEWING, id.encodeToByteArray())
    }

    fun send(context: Context, current: Workout, action: Action) {
        val remote = source ?: return
        val command = Command(current.id, action, System.currentTimeMillis())
        if (pending.value != null || workout.value?.allows(command, command.at) != true) return
        error.value = null
        pending.value = command
        Wearable.getMessageClient(context.applicationContext).sendMessage(remote, COMMAND, command.encode())
            .addOnFailureListener { finish(command.token, context.watchStatus("Watch unreachable")) }
        main.postDelayed({ finish(command.token, context.getString(R.string.no_reply)) }, 8500)
    }

    fun finish(token: String, message: String?) {
        if (pending.value?.token != token) return
        pending.value = null
        error.value = message
    }
}

class Bridge : WearableListenerService() {
    override fun onCapabilityChanged(info: CapabilityInfo) {
        if (info.name == WATCH_CAPABILITY) {
            val app = applicationContext
            Phone.main.post { Phone.query(app) }
        }
    }

    override fun onDataChanged(events: DataEventBuffer) {
        val app = applicationContext
        events.forEach { event ->
            if (event.type == DataEvent.TYPE_CHANGED) {
                val uri = event.dataItem.uri
                val bytes = event.dataItem.data
                Phone.main.post { Phone.receiveItem(app, uri, bytes) }
            }
        }
    }

    override fun onMessageReceived(event: MessageEvent) {
        val app = applicationContext
        Phone.main.post {
            when (event.path) {
                STATUS -> Phone.status.value = event.data.decodeToString()
                STATE -> Workout.decode(event.data)?.let { Phone.receive(app, it, event.sourceNodeId) }
                ACK -> {
                    val reply = event.data.decodeToString().split(" ")
                    Phone.finish(reply.first(), if (reply.last() == "true") null else app.getString(R.string.action_unavailable))
                }
            }
        }
    }
}

@DrawableRes
internal fun workoutIcon(type: String) = when (type.trim().lowercase()) {
    "running" -> R.drawable.ic_directions_run
    "walking" -> R.drawable.ic_directions_walk
    "cycling" -> R.drawable.ic_directions_bike
    "strength" -> R.drawable.ic_fitness_center
    "aerobics" -> R.drawable.ic_sports_gymnastics
    "swimming", "плавание" -> R.drawable.ic_pool
    "yoga", "йога" -> R.drawable.ic_self_improvement
    else -> R.drawable.ic_timer
}

// MetricStyle owns its icon slot. Standard cards can display a themed activity badge.
@OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)
private object WorkoutBadge {
    private data class Key(@DrawableRes val icon: Int, val background: Int, val foreground: Int)
    private var last: Pair<Key, Icon>? = null

    fun get(context: Context, @DrawableRes icon: Int): Icon {
        val key = Key(icon, context.getColor(R.color.pip_container), context.getColor(R.color.pip_ink))
        last?.let { if (it.first == key) return it.second }
        val bitmap = createBitmap(144, 144)
        val canvas = Canvas(bitmap)
        canvas.withScale(144f, 144f) {
            drawPath(MaterialShapes.Cookie12Sided.toPath(), Paint(Paint.ANTI_ALIAS_FLAG).apply { color = key.background })
        }
        context.getDrawable(icon)?.mutate()?.apply {
            setTint(key.foreground)
            setBounds(30, 30, 114, 114)
            draw(canvas)
        }
        return Icon.createWithBitmap(bitmap).also { last = key to it }
    }
}

internal fun Context.notifyWorkout(w: Workout, preview: Boolean = false, cancelLive: Boolean = true) {
    val manager = getSystemService(NotificationManager::class.java)
    if (!manager.areNotificationsEnabled()) return
    val channel = "live"
    manager.createNotificationChannel(NotificationChannel(channel, getString(R.string.channel_live), NotificationManager.IMPORTANCE_DEFAULT)
        .apply { setSound(null, null); enableVibration(false) })
    val now = System.currentTimeMillis()
    val time = w.time(now)
    val options = dashboardOptions()
    val metrics = options.sorted(w.readings(now, options.units(locale))).take(2)
    val type = workoutLabel(w.type)
    val title = listOfNotNull(getString(R.string.demo).takeIf { w.demo }, type,
        getString(R.string.paused).takeIf { w.paused }).joinToString(" · ")
    val id = if (preview) 2 else WORKOUT_ID
    // A process restart should still open directly onto the same workout. Only live state
    // can authorize controls.
    val target = Intent(this, Dashboard::class.java)
        .putExtra("snapshot", w.copy(actions = emptySet()).encode())
        .putExtra("fromNotification", true)
        .putExtra("preview", preview)
        .putExtra("started", w.at)
    if (w.ended) target.identifier = "results-" + w.id
    val flags = PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
    val tap = PendingIntent.getActivity(this, id, target, flags)
    val accent = getColor(if (resources.configuration.isNightModeActive)
        android.R.color.system_primary_dark else android.R.color.system_primary_light)
    val activityIcon = workoutIcon(w.type)
    val showMetrics = Build.VERSION.SDK_INT >= 37 && metrics.isNotEmpty() && !w.paused && !w.ended
    val builder = Notification.Builder(this, channel)
        .setColor(accent)
        .setSmallIcon(activityIcon)
        .addExtras(android.os.Bundle().apply { putString(SESSION, w.id) })
        .setContentTitle(title)
        .setContentText(if (w.paused) time?.let(::duration) else null)
        .setContentIntent(tap)
        .setOnlyAlertOnce(true).setLocalOnly(true)
        .setVisibility(Notification.VISIBILITY_PRIVATE)
    if (!showMetrics) builder.setLargeIcon(WorkoutBadge.get(this, activityIcon))
    if (w.ended) {
        // Android 14 keeps the old timeout alarm when a notification is updated in place.
        // Give results their own per-session key so neither expiry nor Done can affect another session.
        builder.setContentTitle(if (w.manualStop) getString(R.string.mirror_stopped) else getString(R.string.finished_notification))
            .setPublicVersion(Notification.Builder(this, channel)
                .setSmallIcon(R.drawable.ic_timer).setContentTitle(if (w.manualStop) getString(R.string.mirror_stopped) else getString(R.string.public_notification)).build())
            .setContentText(listOfNotNull(type, time?.let(::duration)).joinToString(" · "))
            .setWhen(w.at)
        if (cancelLive) manager.cancel(id)
        manager.notify(w.id, RESULT_ID, builder.build())
        return
    }
    // Reposting on app resume must not buy a disconnected workout another 25 seconds.
    // Android interprets a zero timeout as no expiry.
    builder.setOngoing(true).setTimeoutAfter(w.remainingFreshness(now).coerceAtLeast(1L))
        .setShowWhen(time != null && !w.paused)
    if (time != null && !w.paused) builder.setWhen(now - time).setUsesChronometer(true)
    if (Build.VERSION.SDK_INT >= 36) {
        if (Build.VERSION.SDK_INT >= 37) builder.setRequestPromotedOngoing(true)
        else builder.addExtras(android.os.Bundle().apply { putBoolean("android.requestPromotedOngoing", true) })
        if (w.paused) builder.setShortCriticalText(getString(R.string.paused))
    }
    builder.setPublicVersion(Notification.Builder(this, channel)
        .setSmallIcon(R.drawable.ic_timer)
        .setContentTitle(if (w.paused) getString(R.string.workout_paused) else getString(R.string.workout_running))
        .setOngoing(true).build())
    if (Build.VERSION.SDK_INT >= 37 && showMetrics) {
        applyMetrics(builder, metrics)
    } else {
        val summary = metrics.map { it.value + " " + unitLabel(it.unit) }
        builder.setContentText((listOfNotNull(if (w.paused) time?.let(::duration) else null) + summary)
            .joinToString("   ·   ").ifEmpty { getString(R.string.view_workout) })
    }
    manager.notify(id, builder.build())
}

@RequiresApi(37)
private fun Context.applyMetrics(builder: Notification.Builder, metrics: List<Reading>) {
    val style = Notification.MetricStyle()
    metrics.forEachIndexed { index, reading ->
        // INFO adds emphasis without implying a health warning or a safe heart-rate zone.
        val emphasis = if (index == 0 && reading.value != "—") Notification.SEMANTIC_STYLE_INFO
            else Notification.SEMANTIC_STYLE_UNSPECIFIED
        val prefix = when (reading.name) {
            "Heart rate" -> "♥︎ "
            "Distance" -> "↔︎ "
            "Energy" -> "⚡︎ "
            else -> ""
        }
        val value = Notification.Metric.FixedText(reading.value, unitLabel(reading.unit))
        style.addMetric(Notification.Metric(value, prefix + metricLabel(reading.name), emphasis))
    }
    style.setCriticalMetric(Notification.MetricStyle.METRIC_INDEX_NONE)
    builder.setStyle(style)
}
