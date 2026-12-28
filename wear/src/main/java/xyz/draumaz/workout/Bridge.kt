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

    fun publish(context: Context, workout: Workout) {
        current.value = workout.takeUnless { it.ended }
        context.broadcast(STATE, workout.encode())
    }

    fun toggleDemo(context: Context) {
        if (!BuildConfig.DEBUG || listener == null) return
        val old = current.value
        if (old == null) publish(context, Workout.demo(System.currentTimeMillis()))
        else if (old.demo) publish(context, old.copy(ended = true, at = System.currentTimeMillis()))
    }

    fun command(context: Context, cmd: Command): Boolean {
        val old = current.value ?: return false
        val now = System.currentTimeMillis()
        if (!old.allows(cmd, now) || cmd.at <= lastCommand || listener == null) return false
        lastCommand = cmd.at
        if (old.demo) publish(context, old.simulate(now, cmd.action))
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
                    Mirror.current.value?.let { client.sendMessage(event.sourceNodeId, STATE, it.encode()) }
                }
                COMMAND -> {
                    val cmd = Command.decode(event.data) ?: return@post
                    val result = Mirror.command(app, cmd)
                    Wearable.getMessageClient(app).sendMessage(event.sourceNodeId, ACK,
                        (cmd.token + " " + result).toByteArray())
                }
            }
        }
    }
}

class FitbitListener : NotificationListenerService() {
    private var key: String? = null
    private val heartbeat = object : Runnable {
        override fun run() {
            if (Mirror.listener !== this@FitbitListener) return
            val now = System.currentTimeMillis()
            Mirror.current.value?.let {
                Mirror.publish(applicationContext, if (it.demo) it.simulate(now) else it.advance(now))
            }
            Mirror.handler.postDelayed(this, if (Mirror.current.value?.demo == true) 4000 else 10000)
        }
    }

    override fun onListenerConnected() {
        Mirror.listener = this
        Mirror.status.value = "Listening for Fitbit"
        activeNotifications?.forEach(::onNotificationPosted)
        Mirror.handler.removeCallbacks(heartbeat)
        Mirror.handler.postDelayed(heartbeat, 5000)
    }

    override fun onListenerDisconnected() {
        Mirror.handler.removeCallbacks(heartbeat)
        Mirror.listener = null
        Mirror.current.value = null
        Mirror.actions = emptyMap()
        key = null
        Mirror.status.value = "Listener disconnected"
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification) {
        if (key != sbn.key) return
        key = null
        Mirror.actions = emptyMap()
        Mirror.current.value?.let { Mirror.publish(this, it.copy(ended = true, at = System.currentTimeMillis())) }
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
            val action = when (button.title.toString().trim().lowercase()) {
                "pause", "pause workout", "pause exercise" -> Action.PAUSE
                "resume", "resume workout", "resume exercise" -> Action.RESUME
                "end", "end workout", "end exercise", "finish workout" -> Action.END
                else -> return@mapNotNull null
            }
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
        val old = Mirror.current.value?.takeIf { key == sbn.key && !it.demo }?.advance(now)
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
        val elapsed = activeTime ?: (now - n.`when`).takeIf { timer && !paused && it in 0..86_400_000L }
            ?: reportedDuration("$text $statusText") ?: base.elapsed
        val next = parseMetrics(base.copy(type = kind ?: base.type, paused = paused, elapsed = elapsed,
            actions = buttons.keys), "$text $statusText", now)
        if (BuildConfig.DEBUG && old == null) Log.d("WorkoutProbe",
            "Matched workout parts=" + status?.partNames + " types=" + parts.map { it.javaClass.simpleName } +
                " timed=" + (elapsed != null) + " metrics=" + next.readings().map { it.name })
        key = sbn.key
        Mirror.actions = buttons
        Mirror.status.value = "Fitbit connected"
        Mirror.publish(this, next)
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
