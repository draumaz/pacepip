package xyz.draumaz.workout

import android.view.ViewGroup
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h640dp-port-night-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiveTest {
    @get:Rule val ui = createAndroidComposeRule<Dashboard>()

    @Test fun liveSettingsPauseAndResults() {
        val now = System.currentTimeMillis()
        val workout = Workout(type = "Walking", at = now, elapsed = 945000, metres = 1609,
            bpm = 115, kcal = 76, actions = setOf(Action.STOP_MIRROR))
        fun awake(view: android.view.View): Boolean = view.keepScreenOn ||
            (view is ViewGroup && (0 until view.childCount).any { awake(view.getChildAt(it)) })
        fun isAwake() = ui.runOnIdle { awake(ui.activity.window.decorView) }
        ui.runOnIdle { Phone.workout.value = workout }
        ui.onNodeWithText("Live").assertIsDisplayed()
        assertFalse(isAwake())
        ui.onNodeWithText("Stop mirroring").performClick()
        ui.onNodeWithText("Stop mirroring?").assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithContentDescription("Customize dashboard").performClick()
        ui.onNodeWithText("Keep screen on").performClick()
        ui.onNodeWithText("Use miles and feet").performClick()
        ui.onNodeWithText("Done").performClick()
        assertTrue(isAwake())
        ui.onNodeWithText("mi").assertIsDisplayed()
        ui.runOnIdle { Phone.workout.value = workout.copy(paused = true) }
        assertFalse(isAwake())
        ui.runOnIdle { Phone.workout.value = workout }
        assertTrue(isAwake())
        ui.runOnIdle { Phone.workout.value = workout.completed(now) }
        ui.onNodeWithText("Workout complete").assertIsDisplayed()
        assertFalse(isAwake())
        ui.runOnIdle { Phone.workout.value = Workout(type = "Strength", at = now + 1) }
        ui.onNodeWithText("Walking").assertIsDisplayed()
        ui.onNodeWithText("Done").performClick()
        assertEquals("Strength", Phone.workout.value?.type)
    }
}
