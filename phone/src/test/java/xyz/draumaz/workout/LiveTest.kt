package xyz.draumaz.workout

import android.view.HapticFeedbackConstants.TOGGLE_OFF
import android.view.HapticFeedbackConstants.TOGGLE_ON
import android.view.HapticFeedbackConstants.VIRTUAL_KEY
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
@Config(sdk = [35], qualifiers = "en-rUS-w360dp-h640dp-port-night-xhdpi", shadows = [HapticView::class, ConnectedWatch::class])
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
        HapticView.expect()
        ui.onNodeWithText("Stop mirroring").performClick()
        ui.onNodeWithText("Stop mirroring?").assertIsDisplayed()
        ui.onNodeWithText("Cancel").performClick()
        ui.onNodeWithContentDescription("Customize dashboard").performClick()
        HapticView.expect(VIRTUAL_KEY, VIRTUAL_KEY, VIRTUAL_KEY)
        val keepAwake = ui.onNodeWithText("Keep screen on")
        keepAwake.assertIsOff().performTouchInput { click(percentOffset(0.9f, 0.5f)) }
        keepAwake.assertIsOn().performClick()
        keepAwake.assertIsOff().performClick()
        ui.onNodeWithText("Use miles and feet").performClick()
        HapticView.expect(TOGGLE_ON, TOGGLE_OFF, TOGGLE_ON, TOGGLE_ON)
        ui.onNodeWithText("Done").performClick()
        HapticView.expect(VIRTUAL_KEY)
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
        HapticView.expect()
        ui.onNodeWithText("Done").performClick()
        HapticView.expect(VIRTUAL_KEY)
        assertEquals("Strength", Phone.workout.value?.type)
    }
}
