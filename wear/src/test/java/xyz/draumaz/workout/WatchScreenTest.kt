package xyz.draumaz.workout

import android.view.HapticFeedbackConstants.VIRTUAL_KEY
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "ru-rRU-w192dp-h192dp-round-watch-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WatchScreenTest {
    @get:Rule val ui = createAndroidComposeRule<MainActivity>()

    @Test fun russianSetupLeavesNotificationAccessOptional() {
        ui.onNodeWithText("Pacepip").assertIsDisplayed()
        ui.onNodeWithText("Доступ к уведомлениям по желанию").assertDoesNotExist()
        ui.onNode(hasScrollToIndexAction()).performScrollToNode(hasText("Спец. возможности"))
        ui.onNodeWithText("Спец. возможности").assertIsDisplayed()
        ui.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }
        val more = ui.onNodeWithText("Ещё")
        val view = (more.fetchSemanticsNode().root as ViewRootForTest).view
        assertNotEquals(VIRTUAL_KEY, shadowOf(view).lastHapticFeedbackPerformed())
        more.performClick()
        assertEquals(VIRTUAL_KEY, shadowOf(view).lastHapticFeedbackPerformed())
        ui.onNodeWithText("Доступ к уведомлениям по желанию").assertIsDisplayed()
    }
}
