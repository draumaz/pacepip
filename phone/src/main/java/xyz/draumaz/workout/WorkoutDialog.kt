@file:OptIn(ExperimentalMaterial3Api::class)
package xyz.draumaz.workout

import android.graphics.Rect
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.unit.dp

// Same card motion as Hearth's TileDialogActivity. SystemUI doesn't always provide bounds.
@Composable
internal fun WorkoutDialog(
    origin: Rect?,
    overlay: Boolean,
    closing: Boolean,
    onDismiss: () -> Unit,
    onClosed: () -> Unit,
    content: @Composable () -> Unit
) {
    val progress = remember { Animatable(.04f) }
    val focused = LocalWindowInfo.current.isWindowFocused
    LaunchedEffect(closing, focused) {
        if (closing) {
            progress.animateTo(0f, tween(210))
            onClosed()
        } else if (focused && progress.value < 1f) {
            withFrameNanos { }
            progress.animateTo(1f, tween(320))
        }
    }
    if (overlay) {
        val view = LocalView.current
        val dismiss by rememberUpdatedState(onDismiss)
        DisposableEffect(view) {
            val dispatcher = view.findOnBackInvokedDispatcher()
            val callback = OnBackInvokedCallback { dismiss() }
            dispatcher?.registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback)
            onDispose { dispatcher?.unregisterOnBackInvokedCallback(callback) }
        }
    } else BackHandler(onBack = onDismiss)

    val density = androidx.compose.ui.platform.LocalDensity.current
    val scrim = MaterialTheme.colorScheme.scrim
    val surface = MaterialTheme.colorScheme.surfaceContainerHigh
    var center by remember { mutableStateOf(Offset.Unspecified) }
    var drag by remember { mutableFloatStateOf(0f) }
    Box(Modifier.fillMaxSize()) {
        Box(Modifier.matchParentSize().drawBehind { drawRect(scrim, alpha = .60f * progress.value) }
            .clickable(interactionSource = null, indication = null,
                onClickLabel = "Dismiss workout", onClick = onDismiss))
        Box(Modifier.fillMaxSize().safeDrawingPadding().padding(16.dp), contentAlignment = Alignment.Center) {
            Surface(
                color = surface,
                shape = RoundedCornerShape(32.dp),
                modifier = Modifier.widthIn(max = 472.dp)
                    .onGloballyPositioned {
                        center = it.positionOnScreen() + Offset(it.size.width / 2f, it.size.height / 2f)
                    }.graphicsLayer {
                        val p = progress.value
                        val from = origin?.takeIf { !it.isEmpty && center.isSpecified }
                        val start = if (from == null) .76f else (from.width() / size.width).coerceIn(.1f, .8f)
                        scaleX = start + (1f - start) * p
                        scaleY = scaleX
                        translationX = if (from == null) 0f else (from.exactCenterX() - center.x) * (1f - p)
                        translationY = drag + if (from == null) 0f else (from.exactCenterY() - center.y) * (1f - p)
                        alpha = (p * 1.6f).coerceAtMost(1f)
                    }.draggable(
                        orientation = Orientation.Vertical,
                        state = rememberDraggableState { drag = (drag + it).coerceAtLeast(0f) },
                        onDragStopped = { velocity ->
                            if (with(density) { drag > 72.dp.toPx() || velocity > 900.dp.toPx() }) onDismiss()
                            animate(drag, 0f, animationSpec = spring(.85f, 380f)) { value, _ -> drag = value }
                        })
            ) {
                Column(Modifier.drawWithContent {
                    drawContent()
                    drawRect(surface, alpha = .65f * (1f - progress.value))
                }.animateContentSize(spring(.8f, 380f), alignment = Alignment.Center)) {
                    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                        BottomSheetDefaults.DragHandle()
                    }
                    content()
                }
            }
        }
    }
}
