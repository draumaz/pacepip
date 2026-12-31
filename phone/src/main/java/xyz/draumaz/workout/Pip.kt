@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package xyz.draumaz.workout

import android.animation.ValueAnimator
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.toShape
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.graphics.vector.*
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import xyz.draumaz.workout.shared.R

internal enum class Mood { CHECKING, READY, LIVE, PAUSED, OFFLINE, FINISHED }

/** Animate the named pieces of the actual launcher artwork. All movement is
 * decorative, and stops when the page is hidden or system animations are off. */
@Composable
internal fun Pip(mood: Mood, modifier: Modifier = Modifier) {
    val vector = ImageVector.vectorResource(R.drawable.pip)
    val parts = remember(vector) {
        val group = vector.root[0] as VectorGroup
        group.map { node ->
            val part = node as VectorPath
            Triple(part.name, part.pathData.toPath(), (part.fill as SolidColor).value)
        }
    }
    val tilt by animateFloatAsState(when (mood) {
        Mood.CHECKING -> -18f
        Mood.PAUSED -> 4f
        Mood.OFFLINE -> 12f
        Mood.LIVE -> -12f
        else -> -8f
    }, spring(dampingRatio = 0.55f), label = "Pip tilt")
    val lift = remember { Animatable(0f) }
    val blink = remember { Animatable(1f) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle, mood) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            lift.snapTo(0f)
            blink.snapTo(1f)
            if (!ValueAnimator.areAnimatorsEnabled()) return@repeatOnLifecycle
            if (mood == Mood.FINISHED) {
                lift.animateTo(1f, tween(165))
                lift.animateTo(0f, spring(dampingRatio = 0.38f))
                return@repeatOnLifecycle
            }
            while (isActive && ValueAnimator.areAnimatorsEnabled()) {
                if (mood == Mood.LIVE || mood == Mood.CHECKING) {
                    repeat(if (mood == Mood.LIVE) 3 else 1) {
                        lift.animateTo(0.62f, tween(200))
                        lift.animateTo(0f, tween(230))
                    }
                }
                delay(if (mood == Mood.LIVE) 1200 else 4100)
                blink.animateTo(0.12f, tween(95))
                blink.animateTo(1f, tween(120))
            }
        }
    }
    val shape = if (mood == Mood.FINISHED) MaterialShapes.Sunny else MaterialShapes.Cookie12Sided
    Canvas(modifier.size(84.dp).background(colorResource(R.color.pip_background), shape.toShape())) {
        val factor = size.minDimension / 82f
        withTransform({
            translate(center.x, center.y)
            scale(factor, factor, Offset.Zero)
            translate(-54f, -54f - lift.value * 8f)
            rotate(tilt, Offset(54f, 54f))
        }) {
            for ((name, path, color) in parts) {
                when (name) {
                    "eye" -> scale(1f, blink.value, Offset(70f, 44f)) { drawPath(path, color) }
                    "heart" -> rotate(40f * lift.value, Offset(60f, 57f)) { drawPath(path, color) }
                    else -> drawPath(path, color)
                }
            }
        }
    }
}
