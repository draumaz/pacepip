package xyz.draumaz.workout

import android.graphics.Insets
import android.view.WindowInsets
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.window.DialogWindowProvider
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
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h640dp-port-xhdpi", shadows = [ConnectedWatch::class])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class EdgeToEdgeTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    private fun checkScroll(list: SemanticsNodeInteraction, last: String) {
        val view = (list.fetchSemanticsNode().root as ViewRootForTest).view
        // Simulate gesture and three-button navigation while the screen is open.
        for (dp in listOf(24, 48)) {
            val height = (dp * view.resources.displayMetrics.density).toInt()
            ui.runOnIdle {
                val bars = WindowInsets.Type.navigationBars()
                view.dispatchApplyWindowInsets(WindowInsets.Builder()
                    .setInsets(bars, Insets.of(0, 0, 0, height)).setVisible(bars, true).build())
            }
            assertEquals("Scroll area must reach the screen edge", view.height.toFloat(),
                list.fetchSemanticsNode().boundsInRoot.bottom, 1f)
            list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> assertTrue(scroll(0f, 10_000f)) }
            val bottom = ui.onNodeWithText(last).assertIsDisplayed().fetchSemanticsNode().boundsInRoot.bottom
            assertTrue("$last must scroll clear of the navigation bar", bottom <= view.height - height)
        }
    }

    @Test fun homeScrollsBehindNavigationBar() {
        checkScroll(ui.onNode(hasScrollAction()), "Support on Ko-fi")
        assertFalse(ui.activity.window.isNavigationBarContrastEnforced)
    }

    @Test fun customizationSheetScrollsBehindNavigationBar() {
        ui.onNodeWithContentDescription("Customize dashboard").performClick()
        val list = ui.onNode(hasScrollToIndexAction())
        checkScroll(list, "Restore defaults")
        val view = (list.fetchSemanticsNode().root as ViewRootForTest).view
        assertFalse((view.parent as DialogWindowProvider).window.isNavigationBarContrastEnforced)
    }

    @Test @Config(qualifiers = "en-rUS-w360dp-h480dp-port-night-xhdpi")
    fun historyAndCompactResultsScrollBehindNavigationBar() {
        val history = History.get(ui.activity)
        val now = System.currentTimeMillis()
        repeat(10) { index ->
            val time = now - index * 60000L
            history.save(Workout(type = if (index == 9) "Walking" else "Aerobics",
                at = time, elapsed = 30000, kcal = 5).completed(time))
        }
        runBlocking { withTimeout(5000) { history.results.first { it.size == 10 } } }
        ui.onNodeWithText("Workout history").performScrollTo().performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithText("All exercises").fetchSemanticsNodes().isNotEmpty() }
        checkScroll(ui.onNode(hasScrollToIndexAction()), "Walking")
        ui.onNodeWithText("Walking").performClick()
        ui.waitUntil(4000) { ui.onAllNodesWithText("Done").fetchSemanticsNodes().isNotEmpty() }
        checkScroll(ui.onNode(hasScrollAction() and hasAnyDescendant(hasText("Done"))), "Done")
    }
}
