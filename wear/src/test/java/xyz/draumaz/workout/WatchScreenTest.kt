package xyz.draumaz.workout

import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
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
        ui.onNodeWithText("Ещё").performClick()
        ui.onNodeWithText("Доступ к уведомлениям по желанию").assertIsDisplayed()
    }
}
