package xyz.draumaz.workout

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.renderer.TileRenderer
import java.util.concurrent.TimeUnit
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w192dp-h192dp-round-watch-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TileLayoutTest {
    @org.junit.After fun resetMirror() {
        Mirror.current.value = null
        Mirror.status.value = "Enable Accessibility on the watch"
    }

    @Test fun readyTileCanBeInflatedAndOpened() {
        val service = Robolectric.buildService(PipTile::class.java).create().get()
        Mirror.status.value = "Ready for Fitbit"
        val request = TileRequest.Builder().setDeviceConfiguration(DeviceParameters.Builder()
            .setScreenWidthDp(192).setScreenHeightDp(192).build()).build()
        val tile = service.onTileRequest(request).get()
        val layout = requireNotNull(tile.tileTimeline?.timelineEntries?.single()?.layout)
        val parent = FrameLayout(service)
        val renderer = TileRenderer.Builder(service, Runnable::run) {}.build()
        val inflated = renderer.inflateAsync(layout, request.scope.collectResources(), parent)
        shadowOf(Looper.getMainLooper()).idle()
        assertNotNull(inflated.get(3, TimeUnit.SECONDS))
        val size = View.MeasureSpec.makeMeasureSpec(384, View.MeasureSpec.EXACTLY)
        parent.measure(size, size)
        parent.layout(0, 0, 384, 384)
        fun opensPip(view: View): Boolean = view.hasOnClickListeners() ||
            (view is ViewGroup && (0 until view.childCount).any { opensPip(view.getChildAt(it)) })
        assertTrue(opensPip(parent))
        assertEquals(1, parent.childCount)
    }
}
