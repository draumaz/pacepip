package xyz.draumaz.workout

import android.view.HapticFeedbackConstants.VIRTUAL_KEY
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w412dp-h915dp-port-xhdpi", shadows = [HapticView::class, ConnectedWatch::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test @Config(qualifiers = "en-rUS-w412dp-h915dp-port-night-xhdpi")
    fun emptyHistoryHasReadableTextAndTransferButtonInDarkMode() {
        ui.onNodeWithText("Workout history").performScrollTo().performClick()
        HapticView.expect(VIRTUAL_KEY)
        ui.waitUntil(4000) { ui.onAllNodesWithText("No workouts yet").fetchSemanticsNodes().isNotEmpty() }
        ui.waitForIdle()
        for (node in listOf(ui.onNodeWithText("Workout history"), ui.onNodeWithText("No workouts yet"),
            ui.onNodeWithText("Finish a Fitbit workout", substring = true),
            ui.onNodeWithContentDescription("Transfer history"))) {
            val pixels = node.assertIsDisplayed().captureToImage().toPixelMap()
            val background = pixels[0, 0].luminance()
            val foreground = (0 until pixels.height).maxOf { y ->
                (0 until pixels.width).maxOf { x -> pixels[x, y].luminance() }
            }
            assertTrue("Insufficient dark mode contrast on ${node.printToString()}",
                (foreground + 0.05f) / (background + 0.05f) >= 4.5f)
        }
    }

    @Test fun homeToLatestWorkoutHistoryAndUndo() {
        val history = History.get(ui.activity)
        val time = System.currentTimeMillis() - 30000L
        history.save(Workout(type = "Walking", at = time - 86400000, elapsed = 240000,
            metres = 260, kcal = 20).completed(time - 86400000))
        history.save(Workout(type = "Aerobics", at = time, elapsed = 822000, kcal = 84).completed(time))
        runBlocking { withTimeout(5000) { history.results.first { it.size == 2 } } }
        ui.waitUntil(4000) { ui.onAllNodesWithText("Latest workout").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Latest workout").performScrollTo()
        HapticView.expect()
        ui.onNodeWithText("Latest workout").performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithText("Total time").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Total time").assertIsDisplayed()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Workout history").performScrollTo().performClick()
        HapticView.expect(VIRTUAL_KEY, VIRTUAL_KEY, VIRTUAL_KEY)
        ui.waitUntil(4000) { ui.onAllNodesWithText("All exercises").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("All exercises").performClick()
        ui.onAllNodesWithText("Walking").onLast().performClick()
        ui.onNodeWithText("Aerobics").assertDoesNotExist()
        HapticView.expect(VIRTUAL_KEY, VIRTUAL_KEY)
        ui.onNodeWithContentDescription("Delete saved workout").performTouchInput { click() }
        HapticView.expect(VIRTUAL_KEY)
        ui.onNodeWithText("Delete").performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        HapticView.expect(VIRTUAL_KEY)
        ui.onNodeWithText("Undo").performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithContentDescription("Delete saved workout").fetchSemanticsNodes().size == 1 }
        HapticView.expect(VIRTUAL_KEY)
        assertEquals(2, runBlocking { history.results.first() }.size)
    }

    @Test fun cancelledAndDisabledTapsStayQuiet() {
        val customize = ui.onNodeWithContentDescription("Customize dashboard")
        customize.performTouchInput { down(center); cancel() }
        HapticView.expect()
        customize.performTouchInput { click() }
        ui.onNodeWithText("Keep screen on").assertIsDisplayed()
        HapticView.expect(VIRTUAL_KEY)
        ui.onNodeWithContentDescription("Move Heart rate up").assertIsDisplayed()
            .assertIsNotEnabled().performTouchInput { click() }
        HapticView.expect()
        ui.onNodeWithContentDescription("Move Heart rate down").performTouchInput { click() }
        ui.onNodeWithContentDescription("Move Heart rate up").assertIsEnabled()
        HapticView.expect(VIRTUAL_KEY)
    }
}
