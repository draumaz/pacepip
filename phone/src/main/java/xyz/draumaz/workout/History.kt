@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalMaterial3ExpressiveApi::class)
package xyz.draumaz.workout

import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.*
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import kotlinx.coroutines.launch

@Composable
internal fun WorkoutHistory(initialId: String?, back: () -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val history = History.get(context)
    val deletedLabel = stringResource(R.string.deleted)
    val undoLabel = stringResource(R.string.undo)
    val results by history.results.collectAsStateWithLifecycle(initialValue = null)
    val units = rememberOptions().units(context.locale)
    val list = rememberLazyListState()
    val scope = rememberCoroutineScope()
    val snackbar = remember { SnackbarHostState() }
    var selected by rememberSaveable { mutableStateOf(initialId) }
    var deleting by remember { mutableStateOf<Workout?>(null) }
    var exercise by rememberSaveable { mutableStateOf<String?>(null) }
    var day by rememberSaveable { mutableStateOf<Long?>(null) }
    val date = remember(context.locale) {
        DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(context.locale)
    }
    val month = remember(context.locale) { DateTimeFormatter.ofPattern("LLLL yyyy", context.locale) }
    val zone = ZoneId.systemDefault()
    val selectedWorkout by produceState<Workout?>(null, selected) {
        value = selected?.let { history.load(it) }
    }
    fun closeDetail() {
        if (initialId == selected) back() else selected = null
    }
    BackHandler { if (selectedWorkout != null) closeDetail() else back() }
    val motion = MaterialTheme.motionScheme
    val bounds = motion.defaultSpatialSpec<Rect>()
    SharedTransitionLayout(Modifier.fillMaxSize().background(colors.surface)) {
        AnimatedContent(selectedWorkout, transitionSpec = {
            fadeIn(motion.defaultEffectsSpec()) togetherWith fadeOut(motion.defaultEffectsSpec())
        }, label = "Saved workout") { detail ->
            val visibility = this
            @Composable
            fun card(id: String) = Modifier.sharedBounds(
                rememberSharedContentState(id), visibility,
                enter = fadeIn(tween(durationMillis = 150, delayMillis = 90)),
                exit = fadeOut(tween(durationMillis = 90)),
                boundsTransform = BoundsTransform { _, _ -> bounds },
                resizeMode = SharedTransitionScope.ResizeMode.scaleToBounds(ContentScale.FillWidth, Alignment.TopCenter),
            ).clipToBounds()
            if (detail != null) {
                WorkoutResults(detail, ::closeDetail, card(detail.id), date.format(detail.finished(zone)),
                    done = ::closeDetail)
                return@AnimatedContent
            }
            val groups = remember(results, zone, day, exercise) {
                results?.filter { w ->
                    (exercise == null || exercise == w.type) &&
                        (day == null || day == w.finished(zone).toLocalDate().toEpochDay())
                }?.groupBy { YearMonth.from(it.finished(zone)) }
            }
            val types = remember(results) { results.orEmpty().map { it.type }.distinct() }
            Box(Modifier.fillMaxSize().background(colors.surface).windowInsetsPadding(topAndSideInsets),
                contentAlignment = Alignment.TopCenter) {
                Column(Modifier.widthIn(max = 660.dp).fillMaxWidth().padding(horizontal = 18.dp)) {
                    Row(Modifier.padding(vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                        FilledTonalIconButton(onClick = view.withKeyTap(back)) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.back))
                        }
                        Text(stringResource(R.string.history), Modifier.weight(1f).padding(start = 10.dp),
                            style = displayStyle, fontSize = 24.sp)
                        TransferMenu(!results.isNullOrEmpty(), snackbar)
                    }
                    if (!results.isNullOrEmpty()) {
                        Filters(types, exercise, day, onChange = { type, selectedDay ->
                            exercise = type
                            day = selectedDay
                            scope.launch { list.scrollToItem(0) }
                        })
                    }
                    LazyColumn(state = list, verticalArrangement = Arrangement.spacedBy(4.dp),
                        contentPadding = PaddingValues(bottom = 28.dp) + bottomInsets.asPaddingValues()) {
                        if (groups == null) item { LinearProgressIndicator(Modifier.fillMaxWidth()) }
                        else if (groups.isEmpty()) item {
                            Column(Modifier.fillMaxWidth().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Rounded.History, null, Modifier.size(64.dp), tint = colors.primary)
                                if (results.isNullOrEmpty()) {
                                    Text(stringResource(R.string.history_empty), Modifier.padding(vertical = 12.dp),
                                        style = displayStyle, fontSize = 21.sp)
                                    Text(stringResource(R.string.history_empty_help))
                                } else {
                                    Text(stringResource(R.string.filter_empty), Modifier.padding(vertical = 12.dp))
                                    TextButton(onClick = view.withKeyTap { exercise = null; day = null }) {
                                        Text(stringResource(R.string.show_all))
                                    }
                                }
                            }
                        } else groups.forEach { (period, workouts) ->
                            item(key = period.toString()) {
                                val stats = remember(workouts) { workouts.totals() }
                                Column(Modifier.padding(start = 12.dp, top = 18.dp, bottom = 8.dp)) {
                                    Text(month.format(period).replaceFirstChar { it.titlecase(context.locale) },
                                        style = MaterialTheme.typography.titleLarge, color = colors.primary)
                                    val totals = buildList {
                                        add(stringResource(R.string.workouts_count, stats.count))
                                        if (stats.elapsed > 0) add(duration(stats.elapsed))
                                        if (stats.metres > 0) add(units.distance(stats.metres) + " " + context.unitLabel(units.label("km")))
                                        if (stats.kcal > 0) add(stats.kcal.toString() + " " + context.unitLabel("kcal"))
                                    }
                                    Text(totals.joinToString(" · "), color = colors.onSurfaceVariant,
                                        style = MaterialTheme.typography.labelMedium)
                                }
                            }
                            itemsIndexed(workouts, key = { _, w -> w.id }) { index, w ->
                                val top = if (index == 0) 30.dp else 8.dp
                                val bottom = if (index == workouts.lastIndex) 30.dp else 8.dp
                                Surface(onClick = view.withKeyTap { selected = w.id },
                                    modifier = Modifier.animateItem().then(card(w.id)),
                                    shape = RoundedCornerShape(top, top, bottom, bottom), color = colors.surfaceContainer) {
                                    WorkoutRow(w, date.format(w.finished(zone)), units) {
                                        IconButton(onClick = view.withKeyTap {
                                            scope.launch { deleting = history.load(w.id) }
                                        }) {
                                            Icon(Icons.Rounded.DeleteOutline, stringResource(R.string.delete_workout),
                                                tint = colors.onSurfaceVariant)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                SnackbarHost(snackbar, modifier = Modifier.align(Alignment.BottomCenter).windowInsetsPadding(bottomInsets))
            }
        }
    }
    deleting?.let { w ->
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_body, context.workoutLabel(w.type), date.format(w.finished(zone)))) },
            confirmButton = {
                TextButton(onClick = LocalView.current.withKeyTap {
                    deleting = null
                    history.remove(w.id) {
                        scope.launch {
                            val decision = snackbar.showSnackbar(deletedLabel,
                                undoLabel, duration = SnackbarDuration.Long)
                            if (decision == SnackbarResult.ActionPerformed) {
                                view.keyTap()
                                history.undo(w)
                            }
                        }
                    }
                }) { Text(stringResource(R.string.delete), color = colors.error) }
            }, dismissButton = {
                TextButton(onClick = LocalView.current.withKeyTap { deleting = null }) {
                    Text(stringResource(R.string.cancel))
                }
            })
    }
}

@Composable
private fun Filters(types: List<String>, exercise: String?, day: Long?, onChange: (String?, Long?) -> Unit) {
    val context = LocalContext.current
    val view = LocalView.current
    val date = remember(context.locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(context.locale) }
    var chooseType by remember { mutableStateOf(false) }
    var calendar by rememberSaveable { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box {
            FilterChip(selected = exercise != null, onClick = view.withKeyTap { chooseType = true },
                label = { Text(exercise?.let(context::workoutLabel) ?: stringResource(R.string.all_activities)) },
                trailingIcon = { Icon(Icons.Rounded.ArrowDropDown, null) })
            DropdownMenu(expanded = chooseType, onDismissRequest = { chooseType = false }) {
                (listOf(null) + types).forEach { type ->
                    DropdownMenuItem(text = { Text(type?.let(context::workoutLabel) ?: stringResource(R.string.all_activities)) },
                        onClick = LocalView.current.withKeyTap { chooseType = false; onChange(type, day) },
                        trailingIcon = { if (type == exercise) Icon(Icons.Rounded.Check, null) })
                }
            }
        }
        FilterChip(selected = day != null, onClick = view.withKeyTap { calendar = true },
            label = { Text(day?.let { date.format(LocalDate.ofEpochDay(it)) } ?: stringResource(R.string.all_dates)) },
            leadingIcon = { Icon(Icons.Rounded.CalendarMonth, null) })
        if (day != null) IconButton(onClick = view.withKeyTap { onChange(exercise, null) }) {
            Icon(Icons.Rounded.Clear, stringResource(R.string.clear_date))
        }
    }
    if (calendar) {
        // Material date-picker timestamps represent UTC midnight, even west of UTC.
        val picker = rememberDatePickerState(initialSelectedDateMillis = day?.times(86_400_000L))
        DatePickerDialog(onDismissRequest = { calendar = false },
            confirmButton = {
                TextButton(enabled = picker.selectedDateMillis != null, onClick = LocalView.current.withKeyTap {
                    calendar = false
                    onChange(exercise, picker.selectedDateMillis?.div(86_400_000L))
                }) { Text(stringResource(R.string.done)) }
            }, dismissButton = {
                TextButton(onClick = LocalView.current.withKeyTap { calendar = false }) {
                    Text(stringResource(R.string.cancel))
                }
            }) { DatePicker(picker, title = { Text(stringResource(R.string.filter_date), Modifier.padding(20.dp)) }) }
    }
}
