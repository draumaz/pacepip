package xyz.draumaz.workout

import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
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
class DashboardTest {
    @get:Rule val ui = createComposeRule()
    private val sample = Workout(type = "Aerobics", at = 1_800_000_000_000L, elapsed = 825000,
        pulseZone = PulseZone.MODERATE, trace = List(75) { PulsePoint(it * 10, 120 + it * 19 % 17) })
        .let { it.copy(fitbit = mapOf(FitbitField.PULSE to WatchSample(128, it.at),
            FitbitField.ENERGY to WatchSample(46, it.at), FitbitField.ZONE to WatchSample(3, it.at))) }

    @Test @Config(shadows = [HapticView::class])
    fun resultsShowRecordedRangeAndExit() {
        var closed = false
        ui.setContent { Theme { WorkoutResults(sample.completed(sample.at), {}, done = { closed = true }) } }
        ui.onNodeWithText("Aerobics").assertIsDisplayed()
        ui.onNodeWithText("Total time").assertIsDisplayed()
        ui.onNodeWithText("Heart rate").performTouchInput { swipeLeft() }
        ui.waitForIdle()
        ui.onNodeWithText("Heart rate from", substring = true).assertIsDisplayed()
        HapticView.expect()
        ui.onNodeWithText("Done").performClick()
        HapticView.expect(android.view.HapticFeedbackConstants.VIRTUAL_KEY)
        assertTrue(closed)
    }

    @Test @Config(qualifiers = "ru-rRU-w740dp-h360dp-land-night-xhdpi")
    fun russianLandscapeShowsTimerAndFocusTogether() {
        ui.setContent {
            Theme {
                CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, 1.5f)) {
                    Surface {
                        Summary(sample, sample.at, DashboardOptions(first = FitbitField.PULSE),
                            Modifier.fillMaxSize().padding(12.dp)) {}
                    }
                }
            }
        }
        ui.onNodeWithText("Пульс").assertIsDisplayed()
        ui.onNodeWithText("Прошло времени").assertIsDisplayed()
        ui.onNodeWithText("Умеренная нагрузка").assertIsDisplayed()
    }

    @Test fun preferencesFilterUnavailablePagesAndKeepPriority() {
        val readings = sample.readings()
        val options = DashboardOptions(first = FitbitField.SPEED).move(2, -1).move(1, -1)
        assertEquals("Energy", options.sorted(readings).first().name)
        assertEquals(0, options.startIndex(readings))
        assertEquals(1, options.copy(first = FitbitField.PULSE).startIndex(readings))
        assertEquals(0, options.copy(first = FitbitField.PULSE).startIndex(readings.take(1)))
    }
}
