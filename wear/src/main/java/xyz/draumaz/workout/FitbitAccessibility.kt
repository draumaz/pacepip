package xyz.draumaz.workout

import android.accessibilityservice.AccessibilityService
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.coroutines.flow.MutableStateFlow

const val FITBIT_PACKAGE = "com.fitbit.FitbitMobile"

class FitbitAccessibility : AccessibilityService() {
    companion object {
        val connected = MutableStateFlow(false)
        var service: FitbitAccessibility? = null
            private set
    }

    private val power by lazy { getSystemService(PowerManager::class.java) }
    private var lastScan = 0L
    private var events = 0
    private var workoutWindow: Int? = null
    private val scan = Runnable {
        val listener = Mirror.listener ?: return@Runnable
        if (!listener.acceptsMetrics()) return@Runnable
        val now = SystemClock.uptimeMillis()
        val gap = now - lastScan
        lastScan = now
        var count = 0
        val controls = mutableSetOf<Action>()
        var stopwatch = false
        fun read(node: AccessibilityNodeInfo, depth: Int): FitbitNode? {
            if (depth > 14 || ++count > 100 || node.packageName?.toString() != FITBIT_PACKAGE) return null
            val label = if (node.isVisibleToUser) {
                node.contentDescription?.toString()?.takeIf(String::isNotBlank) ?: node.text?.toString().orEmpty()
            } else ""
            if (label.contains("секундомер", true) || label.contains("stopwatch", true)) stopwatch = true
            workoutAction(label)?.let { controls.add(it) }
            val children = buildList {
                for (i in 0 until node.childCount) {
                    if (count >= 100) break
                    node.getChild(i)?.let { read(it, depth + 1) }?.let(::add)
                }
            }
            return FitbitNode(label.take(160), children)
        }
        val root = rootInActiveWindow
        val tree = root?.let { read(it, 0) }
        val fields = tree?.let(FitbitMetrics::parse).orEmpty()
        // Binding in the middle of an exercise can miss the activity change.
        if (tree != null && (stopwatch || (FitbitField.PULSE in fields && FitbitField.ZONE in fields))) {
            workoutWindow = root.windowId
        }
        val matched = tree != null && root.windowId == workoutWindow
        if (matched && fields.isNotEmpty()) listener.metrics(fields)
        if (BuildConfig.DEBUG) Log.d("WorkoutAccess",
            "events=$events gapMs=$gap interactive=" + power.isInteractive +
                " nodes=$count workout=$matched fields=" + fields.keys + " controls=$controls")
        events = 0
    }

    override fun onServiceConnected() {
        service = this
        connected.value = true
        requestScan()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() != FITBIT_PACKAGE) return
        if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) {
            val name = event.className?.toString().orEmpty()
            if (name.endsWith(".NoSwipeActivity")) workoutWindow = event.windowId
            else if (name.endsWith("Activity")) workoutWindow = null
        }
        if (Mirror.listener?.acceptsMetrics() != true) return
        events++
        requestScan()
    }

    fun requestScan() {
        if (Mirror.listener?.acceptsMetrics() != true || Mirror.handler.hasCallbacks(scan)) return
        val interval = if (power.isInteractive) 1000L else 3000L
        Mirror.handler.postAtTime(scan, maxOf(SystemClock.uptimeMillis(), lastScan + interval))
    }

    fun reset() {
        Mirror.handler.removeCallbacks(scan)
        workoutWindow = null
        events = 0
    }

    override fun onInterrupt() = reset()

    override fun onDestroy() {
        reset()
        if (service === this) {
            connected.value = false
            service = null
        }
        super.onDestroy()
    }
}
