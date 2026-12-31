@file:OptIn(androidx.compose.material3.ExperimentalMaterial3ExpressiveApi::class)
package xyz.draumaz.workout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle

@Composable
internal fun WeekCard(workouts: List<Workout>, today: LocalDate, zone: ZoneId) {
    val locale = LocalContext.current.locale
    val days = remember(workouts, today, zone, locale) { workouts.week(today, zone, locale) }
    val max = days.values.maxOf { it.elapsed }.coerceAtLeast(1L)
    val dayFormat = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.FULL).withLocale(locale) }
    Surface(Modifier.fillMaxWidth(), color = colors.surfaceContainer, shape = RoundedCornerShape(32.dp)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.this_week), style = displayStyle, fontSize = 21.sp)
            Text(stringResource(R.string.workouts_time,
                stringResource(R.string.workouts_count, days.values.sumOf { it.count }),
                duration(days.values.sumOf { it.elapsed })), color = colors.primary, fontFamily = flex)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                days.forEach { (date, totals) ->
                    val description = stringResource(R.string.day_summary, dayFormat.format(date),
                        totals.count, duration(totals.elapsed))
                    val height by animateFloatAsState(totals.elapsed / max.toFloat(),
                        MaterialTheme.motionScheme.defaultSpatialSpec(), label = "Daily duration")
                    Column(Modifier.weight(1f).clearAndSetSemantics { contentDescription = description },
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Box(Modifier.fillMaxWidth().height(60.dp).background(colors.surfaceContainerHighest, CircleShape),
                            contentAlignment = Alignment.BottomCenter) {
                            if (totals.count > 0) Box(Modifier.fillMaxWidth()
                                .height(8.dp + 52.dp * height.coerceIn(0f, 1f))
                                .background(if (date == today) colors.primary else colors.secondary, CircleShape))
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(date.dayOfWeek.getDisplayName(TextStyle.NARROW_STANDALONE, locale),
                            style = MaterialTheme.typography.labelMedium, fontFamily = if (date == today) flex else null,
                            color = if (date == today) colors.primary else colors.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun WorkoutRow(workout: Workout, date: String, units: DisplayUnits,
                        trailing: (@Composable () -> Unit)? = null) {
    val context = LocalContext.current
    Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = if (trailing == null) 16.dp else 4.dp,
        top = 16.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(workoutIcon(workout.type)), null, Modifier.size(48.dp)
            .background(colors.primaryContainer, CircleShape).padding(11.dp), tint = colors.onPrimaryContainer)
        Column(Modifier.weight(1f).padding(start = 12.dp)) {
            Text(context.workoutLabel(workout.type), style = displayStyle, fontSize = 19.sp)
            Text(date, style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            val metrics = workout.readings(units = units).filter { it.name == "Distance" || it.name == "Energy" }
            val line = listOfNotNull(workout.elapsed?.let(::duration)) + metrics.map { it.value + " " + context.unitLabel(it.unit) }
            if (line.isNotEmpty()) Text(line.joinToString(" · "), color = colors.primary, style = MaterialTheme.typography.labelLarge)
            if (workout.manualStop) Text(stringResource(R.string.manually_stopped), style = MaterialTheme.typography.labelSmall)
        }
        trailing?.invoke()
    }
}
