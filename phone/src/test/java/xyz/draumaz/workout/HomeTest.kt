package xyz.draumaz.workout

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
@Config(sdk = [35], qualifiers = "en-rUS-w412dp-h915dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HomeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun homeToLatestWorkoutHistoryAndUndo() {
        val history = History.get(ui.activity)
        val time = System.currentTimeMillis() - 30000L
        history.save(Workout(type = "Walking", at = time - 86400000, elapsed = 240000,
            metres = 260, kcal = 20).completed(time - 86400000))
        history.save(Workout(type = "Aerobics", at = time, elapsed = 822000, kcal = 84).completed(time))
        runBlocking { withTimeout(5000) { history.results.first { it.size == 2 } } }
        ui.waitUntil(4000) { ui.onAllNodesWithText("Latest workout").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Latest workout").performScrollTo().performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithText("Total time").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Total time").assertIsDisplayed()
        ui.onNodeWithText("Done").performClick()
        ui.onNodeWithText("Workout history").performScrollTo().performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithText("All exercises").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("All exercises").performClick()
        ui.onAllNodesWithText("Walking").onLast().performClick()
        ui.onNodeWithText("Aerobics").assertDoesNotExist()
        ui.onNodeWithContentDescription("Delete saved workout").performClick()
        ui.onNodeWithText("Delete").performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithText("Undo").fetchSemanticsNodes().isNotEmpty() }
        ui.onNodeWithText("Undo").performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithContentDescription("Delete saved workout").fetchSemanticsNodes().size == 1 }
        assertEquals(2, runBlocking { history.results.first() }.size)
    }
}
