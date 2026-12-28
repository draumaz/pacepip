package xyz.draumaz.workout

import android.app.KeyguardManager
import android.app.NotificationManager
import android.content.*
import android.graphics.PixelFormat
import android.provider.Settings
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import androidx.compose.ui.platform.ComposeView
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import java.lang.ref.WeakReference
import androidx.lifecycle.*
import androidx.savedstate.*

/** No activity launch here. Only a direct tap on this app's notification creates a window. */
class OverlayReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        val snapshot = intent.getByteArrayExtra("snapshot")?.let(Workout::decode) ?: return
        val preview = intent.getBooleanExtra("preview", false)
        if (snapshot.stale(System.currentTimeMillis()) || (preview && !snapshot.demo)) return
        if (Phone.workout.value?.let { it.id != snapshot.id } == true) return
        if (!Settings.canDrawOverlays(app) || app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            app.notifyWorkout(snapshot, preview, useOverlay = false)
            return
        }
        current?.get()?.dismiss()
        val window = app.createWindowContext(app.getSystemService(android.hardware.display.DisplayManager::class.java)
            .getDisplay(android.view.Display.DEFAULT_DISPLAY), LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        val overlay = DashboardOverlay(window)
        current = WeakReference(overlay)
        if (!overlay.show(intent)) {
            overlay.dismiss()
            app.notifyWorkout(snapshot, preview, useOverlay = false)
            return
        }
        if (preview) app.getSystemService(NotificationManager::class.java).cancel(2)
        else if (Phone.workout.value == null) Phone.query(app)
    }

    internal companion object {
        var current: WeakReference<DashboardOverlay>? = null
    }
}

internal class DashboardOverlay(private val context: Context) : SavedStateRegistryOwner {
    private val wm = context.getSystemService(WindowManager::class.java)
    private val registry = SavedStateRegistryController.create(this)
    override val savedStateRegistry get() = registry.savedStateRegistry
    override val lifecycle = LifecycleRegistry(this)
    private val view = ComposeView(context)
    private val systemEvents = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_SCREEN_OFF ||
                intent.getStringExtra("reason") in setOf("homekey", "recentapps")) dismiss()
        }
    }

    fun show(intent: Intent): Boolean {
        registry.performRestore(null)
        lifecycle.currentState = Lifecycle.State.CREATED
        view.setViewTreeLifecycleOwner(this)
        view.setViewTreeSavedStateRegistryOwner(this)
        view.setContent { DashboardContent(intent, overlay = true, finish = ::dismiss) }
        val params = LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT,
            LayoutParams.TYPE_APPLICATION_OVERLAY, LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT).apply {
            setFitInsetsTypes(0)
            windowAnimations = 0
            title = "Workout dashboard"
        }
        // Only listen for system navigation. Sending this broadcast is restricted.
        @Suppress("DEPRECATION")
        val events = IntentFilter(Intent.ACTION_SCREEN_OFF).apply { addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS) }
        context.registerReceiver(systemEvents, events, Context.RECEIVER_NOT_EXPORTED)
        try {
            wm.addView(view, params)
        } catch (_: WindowManager.BadTokenException) {
            return false
        } catch (_: SecurityException) {
            return false
        }
        view.doOnAttach { it.doOnDetach { dismiss() } }
        lifecycle.currentState = Lifecycle.State.RESUMED
        return true
    }

    fun dismiss() {
        if (OverlayReceiver.current?.get() !== this) return
        OverlayReceiver.current = null
        context.unregisterReceiver(systemEvents)
        lifecycle.currentState = Lifecycle.State.DESTROYED
        if (view.parent != null) wm.removeView(view)
    }
}
