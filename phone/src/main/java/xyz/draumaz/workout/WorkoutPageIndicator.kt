package xyz.draumaz.workout

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlin.math.abs

@Composable
internal fun WorkoutPageIndicator(pages: PagerState) {
    val count = pages.pageCount
    val active = MaterialTheme.colorScheme.primary
    val inactive = MaterialTheme.colorScheme.outlineVariant
    val bridge = remember { Path() }
    val spacing = 17.dp
    val label = stringResource(R.string.page_of, pages.currentPage + 1, count)
    Canvas(Modifier.size(spacing * (count - 1) + 12.dp, 12.dp).semantics { stateDescription = label }) {
        val step = spacing.toPx().coerceAtMost((size.width - 12.dp.toPx()) / (count - 1)).coerceAtLeast(1f)
        val start = (size.width - step * (count - 1)) / 2
        val y = center.y
        val radius = 5.dp.toPx()
        // Use continuous page position so reversing a drag retraces the same shape.
        val position = (pages.currentPage + pages.currentPageOffsetFraction).coerceIn(0f, count - 1f)
        val page = position.toInt()
        val t = position - page
        val x = start + page * step
        val left = x + step * t * t * t
        val right = x + step * (1f - (1f - t) * (1f - t) * (1f - t))
        val stretch = (right - left) / step
        val r = radius * (1f - .16f * stretch)
        val mid = (left + right) / 2
        val neck = r * (1f - .65f * stretch)
        val a = (left + mid) / 2
        val b = (mid + right) / 2
        scale(if (layoutDirection == LayoutDirection.Rtl) -1f else 1f, 1f) {
            repeat(count) { index ->
                val distance = abs(position - index)
                val size = ((distance - .45f) / .55f).coerceIn(0f, 1f)
                drawCircle(inactive, 3.5.dp.toPx() * size, Offset(start + index * step, y))
            }
            // Two rounded ends joined by a waist that narrows as the ends separate.
            bridge.reset()
            bridge.moveTo(left, y - r)
            bridge.cubicTo(a, y - r, a, y - neck, mid, y - neck)
            bridge.cubicTo(b, y - neck, b, y - r, right, y - r)
            bridge.lineTo(right, y + r)
            bridge.cubicTo(b, y + r, b, y + neck, mid, y + neck)
            bridge.cubicTo(a, y + neck, a, y + r, left, y + r)
            bridge.close()
            drawPath(bridge, active)
            drawCircle(active, r, Offset(left, y))
            drawCircle(active, r, Offset(right, y))
        }
    }
}
