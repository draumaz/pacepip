package xyz.draumaz.workout

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.os.SystemClock
import androidx.wear.ongoing.SerializationHelper
import androidx.wear.ongoing.Status
import android.os.Handler
import android.os.Looper
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import com.google.android.gms.wearable.*
import kotlinx.coroutines.flow.MutableStateFlow

object Mirror {
    val current = MutableStateFlow<Workout?>(null)
    val status = MutableStateFlow("Waiting for notification access")
    val handler = Handler(Looper.getMainLooper())
    var listener: FitbitListener? = null
    var actions = emptyMap<Action, PendingIntent>()
    private var lastCommand = 0L

    fun publish(workout: Workout) {
        val previous = current.value
        current.value = workout.takeUnless { it.ended }
        listener?.changed(previous, workout)
    }

    fun toggleDemo() {
        if (!BuildConfig.DEBUG || listener == null) return
        val old = current.value
        if (old == null) publish(Workout.demo(System.currentTimeMillis()))
        else if (old.demo) publish(old.copy(ended = true, at = System.currentTimeMillis()))
    }

    fun command(cmd: Command): Boolean {
        val old = current.value ?: return false
        val now = System.currentTimeMillis()
        if (!old.allows(cmd, now) || cmd.at <= lastCommand || listener == null) return false
        lastCommand = cmd.at
        if (old.demo) publish(old.simulate(now, cmd.action))
        else {
            val target = actions[cmd.action] ?: return false
            try { target.send() } catch (_: PendingIntent.CanceledException) { return false }
        }
        return true
    }
}

class Bridge : WearableListenerService() {
    override fun onMessageReceived(event: MessageEvent) {
        val app = applicationContext
        Mirror.handler.post {
            when (event.path) {
                QUERY -> {
                    val client = Wearable.getMessageClient(app)
                    client.sendMessage(event.sourceNodeId, STATUS, Mirror.status.value.toByteArray())
                    Mirror.listener?.snapshot()?.let { client.sendMessage(event.sourceNodeId, STATE, it.encode()) }
                }
                VIEWING -> {
                    if (event.data.decodeToString() == Mirror.current.value?.id)
                        Mirror.listener?.viewing(event.sourceNodeId)
                }
                COMMAND -> {
                    val cmd = Command.decode(event.data) ?: return@post
                    val result = Mirror.command(cmd)
                    Wearable.getMessageClient(app).sendMessage(event.sourceNodeId, ACK,
                        (cmd.token + " " + result).toByteArray())
                }
            }
        }
    }
}

private const val HEARTBEAT_MS = 10_000L

class FitbitListener : NotificationListenerService() {
    private var key: String? = null
    private val health by lazy { WatchHealth(applicationContext, ::samplesChanged) }
    private val native = FitbitSamples()
    private val workoutClock = WorkoutClock()
    private var fitbitSource = false

    fun acceptsMetrics() = fitbitSource && Mirror.current.value?.let { !it.demo && !it.paused } == true

    fun metrics(values: Map<FitbitField, Int>) {
        if (acceptsMetrics() && native.update(values, System.currentTimeMillis())) samplesChanged()
    }

    private fun enrich(workout: Workout) = native.attach(health.attach(workout))

    private var viewer: String? = null
    private var viewingUntil = 0L
    private var sentAt = 0L
    private val deliverSamples = Runnable {
        val node = viewer ?: return@Runnable
        if (SystemClock.elapsedRealtime() >= viewingUntil) return@Runnable
        val state = snapshot() ?: return@Runnable
        if (state.demo || state.paused) return@Runnable
        sentAt = SystemClock.elapsedRealtime()
        Wearable.getMessageClient(applicationContext).sendMessage(node, STATE, state.encode())
    }
    private val heartbeat = Runnable {
        val current = Mirror.current.value ?: return@Runnable
        val now = System.currentTimeMillis()
        val next = if (current.demo) current.simulate(now)
            else workoutClock.snapshot(current, now, SystemClock.elapsedRealtime())
        Mirror.current.value = next
        send(next)
    }

    fun snapshot(): Workout? {
        val now = System.currentTimeMillis()
        val current = Mirror.current.value ?: return null
        if (current.demo) return current.advance(now)
        return enrich(workoutClock.snapshot(current, now, SystemClock.elapsedRealtime()))
    }

    fun viewing(node: String) {
        val now = SystemClock.elapsedRealtime()
        val opening = viewer != node || now >= viewingUntil
        viewer = node
        viewingUntil = now + 30_000
        if (opening) samplesChanged()
    }

    fun refreshPermissions() {
        health.sync(Mirror.current.value)
    }

    fun changed(previous: Workout?, next: Workout) {
        if (previous?.id != next.id || next.ended) viewingUntil = 0
        native.sync(next)
        if (next.ended || next.demo) FitbitAccessibility.service?.reset()
        else if (previous?.id != next.id || previous.paused != next.paused) FitbitAccessibility.service?.requestScan()
        health.sync(next)
        if (next.ended || previous?.id != next.id || next.paused != previous.paused ||
            next.actions != previous.actions || next.type != previous.type || next.demo ||
            (next.elapsed == null) != (previous.elapsed == null)) {
            send(next)
        } else samplesChanged()
    }

    private fun samplesChanged() {
        val current = Mirror.current.value ?: return
        if (current.demo || current.paused) return
        val now = SystemClock.elapsedRealtime()
        // Handler deadlines use uptime and can slip during sleep. Catch up on an
        // existing callback without waking the watch or increasing the normal rate.
        if (now - sentAt >= HEARTBEAT_MS) {
            heartbeat.run()
            return
        }
        if (now >= viewingUntil || Mirror.handler.hasCallbacks(deliverSamples)) return
        // Between regular broadcasts, only the viewing phone needs fast updates.
        // Leave the heartbeat deadline intact for any other connected nodes.
        Mirror.handler.postDelayed(deliverSamples, (sentAt + 2000 - now).coerceAtLeast(0))
    }

    private fun cancelUpdates() {
        Mirror.handler.removeCallbacks(heartbeat)
        Mirror.handler.removeCallbacks(deliverSamples)
    }

    private fun send(workout: Workout) {
        cancelUpdates()
        sentAt = SystemClock.elapsedRealtime()
        val state = if (workout.ended) workout else enrich(workout)
        applicationContext.broadcast(STATE, state.encode())
        if (!workout.ended) Mirror.handler.postDelayed(heartbeat, if (workout.demo) 4_000L else HEARTBEAT_MS)
    }

    override fun onListenerConnected() {
        Mirror.listener = this
        Mirror.status.value = "Listening for Fitbit"
        activeNotifications?.forEach(::onNotificationPosted)
    }

    override fun onListenerDisconnected() {
        cancelUpdates()
        viewer = null
        viewingUntil = 0
        health.sync(null)
        native.sync(null)
        fitbitSource = false
        FitbitAccessibility.service?.reset()
        Mirror.listener = null
        Mirror.current.value = null
        Mirror.actions = emptyMap()
        key = null
        Mirror.status.value = "Listener disconnected"
    }

    override fun onDestroy() {
        if (Mirror.listener === this) onListenerDisconnected()
        super.onDestroy()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (key != sbn.key) return
        key = null
        Mirror.actions = emptyMap()
        // Capture both metric caches before changed() clears them for the next session.
        snapshot()?.let { Mirror.publish(it.completed(it.at)) }
        Mirror.status.value = "Listening for Fitbit"
    }

    override fun onNotificationPosted(sbn: StatusBarNotification) {
        val pkg = sbn.packageName
        if (!(pkg == "com.fitbit" || pkg.startsWith("com.fitbit.") ||
                pkg.startsWith("com.google.android.wearable.fitbit"))) return
        val n = sbn.notification
        val extras = n.extras
        val text = listOf(Notification.EXTRA_TITLE, Notification.EXTRA_TEXT, Notification.EXTRA_BIG_TEXT,
            Notification.EXTRA_SUB_TEXT).mapNotNull { extras.getCharSequence(it) }.joinToString(" ") +
            " " + extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES).orEmpty().joinToString(" ") +
            if (Build.VERSION.SDK_INT >= 37) runCatching { metricText(n) }.getOrDefault("") else ""
        val buttons = n.actions.orEmpty().mapNotNull { button ->
            val intent = button.actionIntent ?: return@mapNotNull null
            if (intent.creatorPackage != pkg) return@mapNotNull null
            val action = workoutAction(button.title.toString()) ?: return@mapNotNull null
            action to intent
        }.toMap()
        val timer = extras.getBoolean(Notification.EXTRA_SHOW_CHRONOMETER)
        val kind = fitbitWorkoutKind(text, n.category, n.channelId,
            extras.getCharSequence(Notification.EXTRA_TITLE)?.toString())
        if (BuildConfig.DEBUG) Log.d("WorkoutProbe",
            "$pkg ongoing=" + sbn.isOngoing + " timer=$timer recognized=" + (kind != null) + " actions=" + buttons.keys +
                " count=" + n.actions.orEmpty().size + " fields=" + extras.keySet().sorted())
        if (!sbn.isOngoing && key != sbn.key) return
        if (kind == null && buttons.isEmpty() && key != sbn.key) return
        if (!sbn.isOngoing && buttons.isEmpty()) return onNotificationRemoved(sbn)
        if (key != null && key != sbn.key) return
        val now = System.currentTimeMillis()
        val old = Mirror.current.value?.takeIf { key == sbn.key && !it.demo }
        val base = old ?: Workout(type = kind ?: "Workout", at = now)
        val clock = SystemClock.elapsedRealtime()
        val status = runCatching { SerializationHelper.create(n)?.status }.getOrNull()
        val parts = status?.partNames.orEmpty().mapNotNull { status?.getPart(it) }
        val watchTimer = status?.getPart("elapsedTime") as? Status.StopwatchPart
            ?: parts.filterIsInstance<Status.StopwatchPart>().firstOrNull()
        val statusText = status?.getText(this, clock)?.toString().orEmpty()
        val paused = watchTimer?.isPaused ?: (Action.RESUME in buttons ||
            Regex("""\b(paused|пауза|приостановлено)\b""", RegexOption.IGNORE_CASE).containsMatchIn("$text $statusText"))
        val activeTime = watchTimer?.let {
            ((if (it.isPaused) it.pausedAtMillis else clock) - it.timeZeroMillis).takeIf { ms -> ms >= 0 }
        }
        val fallback = (now - n.`when`).takeIf { timer && !paused && it in 0..86_400_000L }
            ?: reportedDuration("$text $statusText")
        val timed = workoutClock.observe(
            base.copy(at = now, type = kind ?: base.type, paused = paused, actions = buttons.keys),
            clock, activeTime, fallback
        )
        val next = parseMetrics(timed, "$text $statusText", now)
        if (BuildConfig.DEBUG && old == null) Log.d("WorkoutProbe",
            "Matched workout parts=" + status?.partNames + " types=" + parts.map { it.javaClass.simpleName } +
                " timed=" + (next.elapsed != null) + " metrics=" + next.readings().map { it.name })
        fitbitSource = pkg == FITBIT_PACKAGE
        key = sbn.key
        Mirror.actions = buttons
        Mirror.status.value = "Fitbit connected"
        Mirror.publish(next)
    }

    @androidx.annotation.RequiresApi(37)
    private fun metricText(n: Notification): String {
        val style = Notification.Builder.recoverBuilder(this, n).style as? Notification.MetricStyle ?: return ""
        return style.metrics.joinToString(" ", prefix = " ") {
            when (val v = it.value) {
                is Notification.Metric.FixedText -> v.value.toString() + " " + v.unit
                is Notification.Metric.FixedInt -> v.value.toString() + " " + v.unit
                is Notification.Metric.FixedFloat -> v.value.toString() + " " + v.unit
                else -> ""
            }
        }
    }
}
