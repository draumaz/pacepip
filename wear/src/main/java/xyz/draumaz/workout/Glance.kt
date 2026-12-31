package xyz.draumaz.workout

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import androidx.concurrent.futures.CallbackToFutureAdapter
import androidx.wear.protolayout.ActionBuilders.*
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders.*
import androidx.wear.protolayout.ModifiersBuilders.*
import androidx.wear.protolayout.ResourceBuilders.*
import androidx.wear.protolayout.TimelineBuilders.Timeline
import androidx.wear.tiles.RequestBuilders.TileRequest
import androidx.wear.tiles.TileBuilders.Tile
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.data.*
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import com.google.common.util.concurrent.ListenableFuture
import xyz.draumaz.workout.shared.R as SharedR

/** Only coarse state belongs on the watch face. Never publish health values or
 * the exercise name to a third-party face, and never wake up for a timer tick. */
internal enum class Glance(val short: Int, val title: Int) {
    SETUP(R.string.setup, R.string.tile_setup),
    READY(R.string.ready, R.string.tile_ready),
    LIVE(R.string.live, R.string.tile_live),
    PAUSED(R.string.paused, R.string.tile_paused);

    companion object {
        fun current(): Glance = when {
            Mirror.current.value?.paused == true -> PAUSED
            Mirror.current.value != null -> LIVE
            Mirror.status.value == "Ready for Fitbit" -> READY
            else -> SETUP
        }

        private var last: Glance? = null
        fun refresh(app: Context) {
            val state = current()
            if (last == state) return
            last = state
            TileService.getUpdater(app).requestUpdate(PipTile::class.java)
            ComplicationDataSourceUpdateRequester.create(app, ComponentName(app, PipComplication::class.java))
                .requestUpdateAll()
        }
    }
}

class PipTile : TileService() {
    public override fun onTileRequest(requestParams: TileRequest): ListenableFuture<Tile> =
        CallbackToFutureAdapter.getFuture { future ->
            val status = getString(Glance.current().title)
            val size = requestParams.deviceConfiguration.screenWidthDp.coerceIn(160, 240)
            val launch = LaunchAction.Builder().setAndroidActivity(AndroidActivity.Builder()
                .setPackageName(packageName).setClassName(MainActivity::class.java.name).build()).build()
            val action = Clickable.Builder().setId("open").setOnClick(launch).build()
            val image = ImageResource.Builder().setAndroidResourceByResId(
                AndroidImageResourceByResId.Builder().setResourceId(R.drawable.pip_tile).build()).build()
            val pip = Image.Builder(requestParams.scope).setImageResource(image)
                .setWidth(dp(size * .31f)).setHeight(dp(size * .31f)).build()
            fun label(text: String, fontSize: Float, ink: Int) = Text.Builder().setText(text)
                .setFontStyle(FontStyle.Builder().setColor(argb(ink)).setSize(sp(fontSize))
                    .setWeight(FONT_WEIGHT_BOLD).build()).setMaxLines(1).build()
            val green = getColor(SharedR.color.pip_background)
            val content = Column.Builder().setHorizontalAlignment(HORIZONTAL_ALIGN_CENTER)
                .addContent(pip)
                .addContent(Spacer.Builder().setHeight(dp(5f)).build())
                .addContent(label(getString(SharedR.string.app_name), 19f, green))
                .addContent(Spacer.Builder().setHeight(dp(8f)).build())
                .addContent(Box.Builder().setWidth(dp(size * .73f)).setHeight(dp(34f))
                    .setModifiers(Modifiers.Builder().setBackground(Background.Builder()
                        .setCorner(Corner.Builder().setRadius(dp(22f)).build())
                        .setColor(argb(green)).build()).build())
                    .addContent(label(status, if (size < 184) 11f else 13f, 0xFF133E35.toInt())).build())
                .build()
            val root = Box.Builder().setWidth(expand()).setHeight(expand()).setModifiers(
                Modifiers.Builder().setClickable(action)
                    .setSemantics(Semantics.Builder()
                        .setContentDescription(status + ". " + getString(R.string.open_pip)).build()).build())
                .addContent(content).build()
            future.set(Tile.Builder().setTileTimeline(Timeline.fromLayoutElement(root)).build())
            "Pacepip status"
        }
}

class PipComplication : ComplicationDataSourceService() {
    override fun onComplicationRequest(request: ComplicationRequest, listener: ComplicationRequestListener) {
        listener.onComplicationData(data(request.complicationType, Glance.current()))
    }

    override fun getPreviewData(type: ComplicationType): ComplicationData? = data(type, Glance.READY)

    private fun data(type: ComplicationType, state: Glance): ComplicationData? {
        val tap = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        fun text(label: Int) = PlainComplicationText.Builder(getString(label)).build()
        val description = PlainComplicationText.Builder(getString(SharedR.string.app_name) + ". " +
            getString(state.title)).build()
        val icon = MonochromaticImage.Builder(Icon.createWithResource(this, SharedR.drawable.pip_monochrome)).build()
        return when (type) {
            ComplicationType.SHORT_TEXT -> ShortTextComplicationData.Builder(text(state.short), description)
                .setMonochromaticImage(icon).setTapAction(tap).build()
            ComplicationType.LONG_TEXT -> LongTextComplicationData.Builder(text(state.title), description)
                .setMonochromaticImage(icon).setTapAction(tap).build()
            else -> null
        }
    }
}
