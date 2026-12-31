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
    private var windows = FitbitWindows()
    private val scan = Runnable {
        val session = Mirror.session ?: return@Runnable
        val now = SystemClock.uptimeMillis()
        val gap = now - lastScan
        lastScan = now
        var count = 0
        val labels = mutableListOf<String>()
        val selecting = session.needsScreen && Mirror.current.value == null
        var stopwatch = false
        fun read(node: AccessibilityNodeInfo, depth: Int): FitbitNode? {
            if (depth > 14 || ++count > 100 || node.packageName?.toString() != FITBIT_PACKAGE) return null
            val label = if (node.isVisibleToUser) {
                val description = node.contentDescription?.toString()?.takeIf(String::isNotBlank)
                val text = node.text?.toString().orEmpty()
                // A named control can expose its action and title separately.
                if (selecting && description != null && text.isNotBlank() && text != description) {
                    labels.add(text.take(160))
                }
                description ?: text
            } else ""
            if (label.contains("секундомер", true) || label.contains("stopwatch", true)) stopwatch = true
            if (label.isNotBlank()) labels.add(label.take(160))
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
        if (tree != null && root.windowId != windows.main && (stopwatch || (FitbitField.ENERGY in fields && FitbitField.ZONE in fields))) {
            workoutWindow = root.windowId
        }
        val matched = tree != null && root.windowId == workoutWindow
        if (tree != null) session.screenRead(root.windowId, matched, root.windowId == windows.main,
            labels, fields, power.isInteractive)
        if (BuildConfig.DEBUG) Log.d("WorkoutAccess",
            "events=$events gapMs=$gap interactive=" + power.isInteractive +
                " nodes=$count workout=$matched fields=" + fields.keys)
        events = 0
    }

    override fun onServiceConnected() {
        service = this
        connected.value = true
        Mirror.connect(this).updateStatus()
        requestScan()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (event.packageName?.toString() != FITBIT_PACKAGE) return
        val activity = if (event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED)
            event.className?.toString()?.takeIf { it.endsWith("Activity") } else null
        val now = SystemClock.elapsedRealtime()
        // A metrics tree can precede the activity event. Still pass the real
        // event through so only an explicit transition can start a frozen timer.
        val entering = activity?.endsWith(".NoSwipeActivity") == true &&
            Mirror.session?.enteredWorkout(event.windowId, now) == true
        if (activity != null) workoutWindow = event.windowId.takeIf { activity.endsWith(".NoSwipeActivity") }
        events++
        // Read once on entry before the display dims. Further fast reads are
        // limited to interactive events in the known Start/summary window.
        val transition = windows.onEvent(event.windowId, activity, now)
        if (Mirror.session?.needsScreen == true && (entering || (transition && power.isInteractive))) {
            Mirror.handler.removeCallbacks(scan)
            Mirror.handler.postAtTime(scan, maxOf(SystemClock.uptimeMillis(), lastScan + 200))
        } else requestScan()
    }

    fun requestScan() {
        val session = Mirror.session ?: return
        if (Mirror.handler.hasCallbacks(scan) || (!session.needsScreen &&
                Mirror.current.value?.let { !it.paused && !it.demo } != true)) return
        val interval = if (power.isInteractive) 1000L else 3000L
        Mirror.handler.postAtTime(scan, maxOf(SystemClock.uptimeMillis(), lastScan + interval))
    }

    fun reset() {
        Mirror.handler.removeCallbacks(scan)
        workoutWindow = null
        windows = FitbitWindows()
        events = 0
    }

    override fun onInterrupt() = reset()

    override fun onDestroy() {
        reset()
        if (service === this) {
            connected.value = false
            service = null
            Mirror.session?.disconnect()
        }
        super.onDestroy()
    }
}
