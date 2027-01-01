package xyz.draumaz.workout

import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.runtime.Composable

internal fun ComponentActivity.configureWorkoutWindow() {
    enableEdgeToEdge()
    window.isNavigationBarContrastEnforced = false
    setRecentsScreenshotEnabled(false) // Keep health readings out of task previews.
}

// Keep the bottom inset inside scrolling content so the viewport reaches the screen edge.
internal val topAndSideInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)

internal val bottomInsets: WindowInsets
    @Composable get() = WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom)
