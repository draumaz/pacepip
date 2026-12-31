package xyz.draumaz.workout

import androidx.wear.protolayout.DeviceParametersBuilders.DeviceParameters
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.watchface.complications.data.*
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService.ComplicationRequestListener
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import java.time.Instant
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w192dp-h192dp-round-watch-xhdpi")
class GlanceTest {
    @org.junit.After fun resetMirror() {
        Mirror.current.value = null
        Mirror.status.value = "Enable Accessibility on the watch"
    }

    @Test fun complicationIsPrivateAndTracksPause() {
        val provider = Robolectric.buildService(PipComplication::class.java).create().get()
        fun label(): String {
            var result: ComplicationData? = null
            provider.onComplicationRequest(ComplicationRequest(1, ComplicationType.SHORT_TEXT, false),
                object : ComplicationRequestListener {
                    override fun onComplicationData(complicationData: ComplicationData?) {
                        result = complicationData
                    }
                })
            val value = result as ShortTextComplicationData
            assertNotNull(value.tapAction)
            return value.text.getTextAt(provider.resources, Instant.EPOCH).toString()
        }
        assertEquals("Set up", label())
        Mirror.status.value = "Ready for Fitbit"
        assertEquals("Ready", label())
        Mirror.current.value = Workout(type = "Aerobics", bpm = 125, at = 2000)
        assertEquals("Live", label())
        Mirror.current.value = Mirror.current.value?.copy(paused = true)
        assertEquals("Paused", label())
        val preview = provider.getPreviewData(ComplicationType.LONG_TEXT) as LongTextComplicationData
        assertEquals("Ready for Fitbit", preview.text.getTextAt(provider.resources, Instant.EPOCH).toString())
        assertNull(provider.getPreviewData(ComplicationType.RANGED_VALUE))
    }

    @Test fun tileHasOneEntryAndDoesNotScheduleRefreshes() {
        val service = Robolectric.buildService(PipTile::class.java).create().get()
        val request = TileRequest.Builder().setDeviceConfiguration(DeviceParameters.Builder()
            .setScreenWidthDp(192).setScreenHeightDp(192).build()).build()
        val tile = service.onTileRequest(request).get()
        assertEquals(0L, tile.freshnessIntervalMillis)
        assertEquals(1, tile.tileTimeline?.timelineEntries?.size)
        assertTrue(request.scope.hasResources())
    }
}
