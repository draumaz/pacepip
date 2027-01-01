@file:OptIn(ExperimentalMaterial3ExpressiveApi::class, ExperimentalMaterial3Api::class)
package xyz.draumaz.workout

import androidx.compose.animation.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.DirectionsWalk
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.*
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun Summary(w: Workout, now: Long, options: DashboardOptions, modifier: Modifier,
                     bests: Set<Best> = emptySet(), controls: @Composable () -> Unit) {
    val units = options.units(LocalContext.current.locale)
    val readings = options.sorted(w.readings(now, units).let { values ->
        // A long pause can expire the final heart rate without erasing earlier measurements.
        if (w.trace.size < 2 || values.any { it.name == FitbitField.PULSE.title }) values
        else values + Reading(FitbitField.PULSE.title, "—", "bpm")
    })
    val elapsed = w.time(now)
    val message = when {
        w.ended && readings.isEmpty() && elapsed == null -> R.string.no_readings
        w.ended -> null
        w.stale(now) -> R.string.lost
        readings.isEmpty() && now - w.sampled > STALE -> R.string.fresh_readings
        readings.isEmpty() && elapsed == null -> R.string.fitbit_waiting
        readings.isEmpty() -> R.string.time_only
        readings.all { it.value == "—" } -> if (w.paused) R.string.workout_paused else R.string.watch_readings
        readings.any { it.value.startsWith("≈") } -> R.string.estimated
        else -> null
    }
    @Composable
    fun Details() {
        if (message != null) Text(stringResource(message), color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium)
        bests.forEach { best ->
            Row(Modifier.fillMaxWidth().background(colors.tertiaryContainer, RoundedCornerShape(22.dp))
                .padding(12.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(Icons.Rounded.EmojiEvents, null, tint = colors.onTertiaryContainer)
                Text(stringResource(if (best == Best.LONGEST) R.string.longest else R.string.farthest),
                    style = MaterialTheme.typography.labelLarge, color = colors.onTertiaryContainer, fontFamily = flex)
            }
        }
        controls()
    }

    BoxWithConstraints(modifier.fillMaxWidth()) {
        val bottom = bottomInsets.asPaddingValues().calculateBottomPadding() + 10.dp
        val availableHeight = maxHeight - bottom
        val wide = maxWidth >= 560.dp && maxWidth > availableHeight
        val compact = availableHeight < 400.dp || LocalDensity.current.fontScale > 1.4f
        if (wide && readings.isNotEmpty()) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metrics(w, now, readings, options, Modifier.weight(1.3f).padding(bottom = bottom))
                Column(Modifier.weight(1f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(bottom = bottom),
                    verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
                    if (elapsed != null) Timer(w, elapsed, Modifier)
                    Details()
                }
            }
        } else {
            val metricHeight = (availableHeight * 0.58f).coerceAtLeast(232.dp)
            Column(Modifier.fillMaxSize().then(if (compact) Modifier.verticalScroll(rememberScrollState()) else Modifier)
                .padding(bottom = bottom),
                verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally) {
                if (readings.isNotEmpty()) Metrics(w, now, readings, options,
                    if (compact) Modifier.height(metricHeight) else Modifier.weight(1f))
                if (elapsed != null) Timer(w, elapsed,
                    if (readings.isEmpty() && !compact) Modifier.weight(1f) else Modifier)
                Details()
            }
        }
    }
}

@Composable
private fun Timer(w: Workout, elapsed: Long, modifier: Modifier) {
    Surface(modifier.fillMaxWidth(), shape = RoundedCornerShape(32.dp), color = colors.primaryContainer) {
        Column(Modifier.semantics(mergeDescendants = true) {}.padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
            Text(stringResource(when {
                w.ended -> R.string.total_time
                w.paused -> R.string.paused
                else -> R.string.elapsed_time
            }), fontFamily = flex)
            Text(duration(elapsed), style = displayStyle, maxLines = 1,
                autoSize = TextAutoSize.StepBased(16.sp, if (w.readings().isEmpty()) 108.sp else 52.sp))
        }
    }
}

@Composable
private fun Metrics(w: Workout, now: Long, readings: List<Reading>, options: DashboardOptions, modifier: Modifier) {
    val start = options.startIndex(readings)
    val pages = rememberPagerState(initialPage = start) { if (readings.size > 1) readings.size + 1 else 1 }
    var opened by rememberSaveable(w.id, options.first) { mutableStateOf(false) }
    LaunchedEffect(start, options.first) {
        if (opened) return@LaunchedEffect
        if (pages.currentPage == 0 && !pages.isScrollInProgress && start > 0) pages.scrollToPage(start)
        if (start > 0 || pages.currentPage != 0) opened = true
    }
    Column(modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp),
        horizontalAlignment = Alignment.CenterHorizontally) {
        HorizontalPager(pages, Modifier.weight(1f), pageSpacing = 16.dp,
            key = { page -> readings.getOrNull(page - 1)?.name ?: "all" }) { page ->
            val items = if (page == 0) readings else listOfNotNull(readings.getOrNull(page - 1))
            BoxWithConstraints(Modifier.fillMaxSize()) {
                val height = (maxHeight - 6.dp * (items.size - 1)) / items.size.coerceAtLeast(1)
                Column(Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    items.forEachIndexed { index, metric ->
                        val top = if (index == 0) 36.dp else 10.dp
                        val bottom = if (index == items.lastIndex) 36.dp else 10.dp
                        key(metric.name) {
                            MetricCard(metric, w, now, Modifier.fillMaxWidth().heightIn(min = height.coerceAtLeast(76.dp))
                                .background(colors.surfaceContainer, RoundedCornerShape(top, top, bottom, bottom)),
                                focus = items.size == 1, compact = height < (if (items.size == 1) 430.dp else 110.dp))
                        }
                    }
                }
            }
        }
        if (pages.pageCount > 1) WorkoutPageIndicator(pages)
    }
}

@Composable
private fun MetricCard(metric: Reading, w: Workout, now: Long, modifier: Modifier, focus: Boolean, compact: Boolean) {
    val context = LocalContext.current
    val heart = metric.name == FitbitField.PULSE.title
    val label = context.metricLabel(metric.name)
    val unit = context.unitLabel(metric.unit)
    val zone = if (heart) w.visibleZone(now) else null
    val graph = heart && w.trace.size >= 2
    val smallGraph = focus && graph && compact
    val fontScale = LocalDensity.current.fontScale
    val maxSize = when {
        smallGraph -> (66 / fontScale).coerceIn(36f, 64f).sp
        focus -> 106.sp
        compact -> 30.sp
        else -> 48.sp
    }
    Column(modifier.semantics(mergeDescendants = true) {}.padding(horizontal = 20.dp, vertical = if (smallGraph || (compact && !focus)) 6.dp else 12.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = if (focus) Alignment.CenterHorizontally else Alignment.Start) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Icon(when (metric.name) {
                "Heart rate" -> Icons.Rounded.Favorite
                "Distance" -> Icons.Rounded.Route
                "Energy" -> Icons.Rounded.LocalFireDepartment
                "Active Zone Minutes" -> Icons.Rounded.Timer
                "Steps" -> Icons.AutoMirrored.Rounded.DirectionsWalk
                "Elevation gain" -> Icons.Rounded.Terrain
                else -> Icons.Rounded.Speed
            }, null, tint = if (heart) colors.error else colors.primary)
            Text(label, Modifier.weight(1f, fill = false), color = colors.onSurfaceVariant, style = MaterialTheme.typography.titleMedium)
            metric.lastSample?.let { now - it }?.takeIf { it > STALE }?.let { age ->
                Text(if (age < 60_000) stringResource(R.string.seconds_ago, age / 1000)
                    else stringResource(R.string.minutes_ago, age / 60_000), color = colors.onSurfaceVariant,
                    style = MaterialTheme.typography.labelMedium)
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val motion = MaterialTheme.motionScheme
            AnimatedContent(metric.value, Modifier.weight(1f, false).clearAndSetSemantics {
                contentDescription = metric.value
            }, transitionSpec = {
                (fadeIn(motion.fastEffectsSpec()) + slideInVertically(motion.fastSpatialSpec()) { it / 6 }) togetherWith
                    (fadeOut(motion.fastEffectsSpec()) + slideOutVertically(motion.fastSpatialSpec()) { -it / 6 })
            }, label = "Reading") { value ->
                Text(value, style = displayStyle, maxLines = 1,
                    autoSize = TextAutoSize.StepBased(16.sp, maxSize))
            }
            Text(unit, color = colors.onSurfaceVariant, fontFamily = flex)
            if (graph && !focus && fontScale <= 1.3f) PulseGraph(w.trace, Modifier.width(78.dp).height(34.dp))
        }
        if (zone != null) Text(stringResource(when (zone) {
            PulseZone.LIGHT -> R.string.light
            PulseZone.MODERATE -> R.string.moderate
            PulseZone.VIGOROUS -> R.string.vigorous
            PulseZone.PEAK -> R.string.peak
        }), color = colors.onSecondaryContainer, style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.background(colors.secondaryContainer, RoundedCornerShape(20.dp))
                .padding(horizontal = 12.dp, vertical = 5.dp))
        if (graph && focus) {
            Spacer(Modifier.height(if (smallGraph) 6.dp else 18.dp))
            PulseGraph(w.trace, Modifier.fillMaxWidth().height(if (smallGraph) 62.dp else 112.dp))
            Text(stringResource(R.string.pulse_range, w.trace.minOf { it.bpm }.toString(),
                w.trace.maxOf { it.bpm }.toString()), style = MaterialTheme.typography.labelMedium,
                color = colors.onSurfaceVariant)
        }
    }
}

@Composable
private fun PulseGraph(points: List<PulsePoint>, modifier: Modifier) {
    val low = points.minOf { it.bpm }
    val high = points.maxOf { it.bpm }
    val color = colors.error
    val gap = remember(points) {
        val intervals = points.zipWithNext { a, b -> b.second - a.second }.sorted()
        if (intervals.size < 3) 30 else (intervals[(intervals.size - 1) / 2] * 2).coerceAtLeast(30)
    }
    Canvas(modifier.padding(4.dp)) {
        val span = (points.last().second - points.first().second).coerceAtLeast(1)
        val range = (high - low).coerceAtLeast(10)
        var previous: Offset? = null
        points.forEachIndexed { index, point ->
            val x = (point.second - points.first().second).toFloat() / span * size.width
            val y = 0.5f + ((high + low) / 2f - point.bpm) / range
            val position = Offset(x, y * size.height)
            val from = previous
            if (from != null && point.second - points[index - 1].second <= gap) {
                drawLine(color, from, position, 2.dp.toPx(), cap = StrokeCap.Round)
            } else drawCircle(color, 2.dp.toPx(), position)
            previous = position
        }
        drawCircle(color, 3.dp.toPx(), requireNotNull(previous))
    }
}
