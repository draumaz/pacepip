@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
package xyz.draumaz.workout

import android.content.Context
import android.content.SharedPreferences
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.content.edit
import java.util.Locale

internal fun FitbitField.label() = when (this) {
    FitbitField.PULSE -> R.string.pulse
    FitbitField.DISTANCE -> R.string.distance
    FitbitField.ENERGY -> R.string.energy
    FitbitField.ZONE -> R.string.zone
    FitbitField.PACE -> R.string.pace
    FitbitField.AVG_PACE -> R.string.avg_pace
    FitbitField.SPEED -> R.string.speed
    FitbitField.AVG_SPEED -> R.string.avg_speed
    FitbitField.STEPS -> R.string.steps
    FitbitField.CADENCE -> R.string.cadence
    FitbitField.CLIMB -> R.string.climb
    FitbitField.FLOORS -> R.string.floors
    FitbitField.LAPS -> R.string.laps
    FitbitField.AVG_PULSE -> R.string.avg_pulse
}

internal fun Context.metricLabel(name: String) =
    FitbitField.entries.firstOrNull { it.title == name }?.let { getString(it.label()) } ?: name

internal fun Context.unitLabel(unit: String) = getString(when (unit) {
    "km" -> R.string.unit_km
    "mi" -> R.string.unit_mile
    "km/h" -> R.string.unit_kph
    "mph" -> R.string.unit_mph
    "/km" -> R.string.unit_per_km
    "/mi" -> R.string.unit_per_mile
    "m" -> R.string.unit_metre
    "ft" -> R.string.unit_foot
    "bpm" -> R.string.unit_bpm
    "kcal" -> R.string.unit_cal
    "min" -> R.string.unit_minute
    "steps" -> R.string.unit_steps
    "spm" -> R.string.unit_spm
    "laps" -> R.string.unit_laps
    else -> R.string.unit_floors
})

internal data class DashboardOptions(
    val keepAwake: Boolean = false,
    val imperial: Boolean = false,
    val first: FitbitField? = null,
    val order: List<FitbitField> = FitbitField.entries
) {
    fun units(locale: Locale) = DisplayUnits(imperial, locale)

    fun sorted(readings: List<Reading>): List<Reading> {
        val values = readings.associateBy { it.name }
        return order.mapNotNull { values[it.title] }
    }

    fun startIndex(readings: List<Reading>): Int =
        if (readings.size < 2) 0 else readings.indexOfFirst { it.name == first?.title } + 1

    fun move(index: Int, delta: Int): DashboardOptions {
        if (index !in order.indices || index + delta !in order.indices) return this
        return copy(order = order.toMutableList().apply { add(index + delta, removeAt(index)) })
    }
}

private val Context.preferences get() = getSharedPreferences("dashboard", Context.MODE_PRIVATE)
internal val Context.locale: Locale get() = resources.configuration.locales[0]
internal fun Context.dashboardOptions(): DashboardOptions = with(preferences) {
    fun field(name: String?) = FitbitField.entries.firstOrNull { it.name == name }
    val order = getString("order", null)?.split(',').orEmpty().mapNotNull(::field)
    DashboardOptions(getBoolean("keepAwake", false), getBoolean("imperial", false),
        field(getString("first", null)), (order + FitbitField.entries).distinct())
}

@Composable
internal fun rememberOptions(): DashboardOptions {
    val context = LocalContext.current
    var options by remember(context) { mutableStateOf(context.dashboardOptions()) }
    DisposableEffect(context) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            options = context.dashboardOptions()
        }
        context.preferences.registerOnSharedPreferenceChangeListener(listener)
        onDispose { context.preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return options
}

@Composable
internal fun CustomizeButton() {
    val context = LocalContext.current
    val options = rememberOptions()
    var show by androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(false) }
    IconButton(onClick = LocalView.current.withKeyTap { show = true }) {
        Icon(Icons.Rounded.Tune, stringResource(R.string.customize))
    }
    if (!show) return
    fun change(value: DashboardOptions) {
        context.preferences.edit {
            putBoolean("keepAwake", value.keepAwake)
            putBoolean("imperial", value.imperial)
            putString("first", value.first?.name)
            putString("order", value.order.joinToString(",") { it.name })
        }
    }
    var choose by remember { mutableStateOf(false) }
    ModalBottomSheet(onDismissRequest = { show = false },
        contentWindowInsets = { topAndSideInsets },
        sheetState = rememberBottomSheetState(SheetValue.Hidden, setOf(SheetValue.Hidden, SheetValue.Expanded))) {
        val view = LocalView.current
        // The sheet has a separate window from the activity.
        val window = (view.parent as? DialogWindowProvider)?.window
        SideEffect { window?.isNavigationBarContrastEnforced = false }
        Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.customize), Modifier.weight(1f), style = displayStyle, fontSize = 22.sp)
            FilledTonalButton(onClick = view.withKeyTap { show = false }) { Text(stringResource(R.string.done)) }
        }
        LazyColumn(Modifier.fillMaxWidth(),
            contentPadding = PaddingValues(18.dp, 0.dp, 18.dp, 24.dp) + bottomInsets.asPaddingValues(),
            verticalArrangement = Arrangement.spacedBy(4.dp)) {
            item {
                Option(R.string.keep_awake, R.string.keep_awake_hint, options.keepAwake) {
                    change(options.copy(keepAwake = it))
                }
            }
            item {
                Option(R.string.imperial, R.string.metric_hint, options.imperial) {
                    change(options.copy(imperial = it))
                }
            }
            item {
                Surface(onClick = view.withKeyTap { choose = true }, shape = RoundedCornerShape(20.dp),
                    color = colors.surfaceContainerHigh) {
                    Row(Modifier.fillMaxWidth().padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(R.string.start_page), Modifier.weight(1f))
                        Text(stringResource(options.first?.label() ?: R.string.overview),
                            Modifier.weight(1.3f, fill = false), color = colors.primary, fontFamily = flex)
                        Icon(Icons.Rounded.ArrowDropDown, null)
                    }
                }
                DropdownMenu(expanded = choose, onDismissRequest = { choose = false }) {
                    (listOf(null) + options.order).forEach { field ->
                        DropdownMenuItem(text = { Text(stringResource(field?.label() ?: R.string.overview)) },
                            onClick = LocalView.current.withKeyTap {
                                change(options.copy(first = field))
                                choose = false
                            },
                            trailingIcon = { if (options.first == field) Icon(Icons.Rounded.Check, null) })
                    }
                }
            }
            item {
                Column(Modifier.padding(10.dp, 16.dp)) {
                    Text(stringResource(R.string.order_metrics), fontFamily = flex, fontSize = 20.sp)
                    Text(stringResource(R.string.order_help), style = MaterialTheme.typography.bodyMedium,
                        color = colors.onSurfaceVariant)
                }
            }
            itemsIndexed(options.order, key = { _, field -> field.name }) { index, field ->
                val name = stringResource(field.label())
                Surface(Modifier.animateItem(), shape = RoundedCornerShape(16.dp), color = colors.surfaceContainerHigh) {
                    Row(Modifier.padding(start = 16.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically) {
                        Text(name, Modifier.weight(1f))
                        IconButton(enabled = index > 0,
                            onClick = view.withKeyTap { change(options.move(index, -1)) }) {
                            Icon(Icons.Rounded.KeyboardArrowUp, stringResource(R.string.move_up, name))
                        }
                        IconButton(enabled = index < options.order.lastIndex,
                            onClick = view.withKeyTap { change(options.move(index, 1)) }) {
                            Icon(Icons.Rounded.KeyboardArrowDown, stringResource(R.string.move_down, name))
                        }
                    }
                }
            }
            item {
                TextButton(onClick = view.withKeyTap { change(DashboardOptions()) },
                    modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.default_settings))
                }
            }
        }
    }
}

@Composable
private fun Option(title: Int, detail: Int, value: Boolean, change: (Boolean) -> Unit) {
    val haptics = LocalHapticFeedback.current
    Surface(shape = RoundedCornerShape(20.dp), color = colors.surfaceContainerHigh) {
        Row(Modifier.fillMaxWidth().toggleable(value, role = Role.Switch, onValueChange = { checked ->
            haptics.performHapticFeedback(if (checked) HapticFeedbackType.ToggleOn else HapticFeedbackType.ToggleOff)
            change(checked)
        }).padding(16.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(title), fontFamily = flex)
                Text(stringResource(detail), style = MaterialTheme.typography.bodySmall, color = colors.onSurfaceVariant)
            }
            Switch(checked = value, onCheckedChange = null)
        }
    }
}
