package xyz.draumaz.workout

import android.Manifest.permission
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.util.Log
import androidx.health.services.client.HealthServices
import androidx.health.services.client.PassiveListenerCallback
import androidx.health.services.client.data.*
import kotlinx.coroutines.flow.MutableStateFlow

val heartPermission = if (Build.VERSION.SDK_INT >= 36) "android.permission.health.READ_HEART_RATE"
    else permission.BODY_SENSORS
val backgroundPermission = when {
    Build.VERSION.SDK_INT >= 36 -> "android.permission.health.READ_HEALTH_DATA_IN_BACKGROUND"
    Build.VERSION.SDK_INT >= 33 -> permission.BODY_SENSORS_BACKGROUND
    else -> null
}

fun Context.allowed(name: String) = checkSelfPermission(name) == PackageManager.PERMISSION_GRANTED

// Scoped to the notification listener process. A dead process cannot leave a
// persistent daily health subscription behind. All changes run on the main thread.
class WatchHealth(private val context: Context, private val updated: () -> Unit) {
    private val client by lazy { HealthServices.getClient(context).passiveMonitoringClient }
    private var session: String? = null
    private var metrics = PassiveMetrics(0)
    private var generation = 0
    private var requested = emptySet<DataType<*, *>>()
    private var registered = false
    private var expected = emptySet<Metric>()
    private var distanceAt: Long? = null
    private var distanceElapsed: Long? = null
    private var previousBatch: Long? = null

    companion object {
        val status = MutableStateFlow("Metrics idle")
    }

    fun sync(workout: Workout?) {
        val real = workout?.takeUnless { it.demo || it.ended }
        if (session != real?.id) {
            stop()
            session = real?.id
            expected = emptySet()
            distanceAt = null
            distanceElapsed = null
            metrics = PassiveMetrics(SystemClock.elapsedRealtime())
        }
        if (real == null || real.paused) {
            stop()
            status.value = if (real == null) "Metrics idle" else "Metrics paused"
            return
        }
        val types = buildSet<DataType<*, *>> {
            if (context.allowed(permission.ACTIVITY_RECOGNITION)) {
                add(DataType.CALORIES_DAILY)
                if (real.type == "Running" || real.type == "Walking") {
                    add(DataType.STEPS)
                    add(DataType.DISTANCE)
                }
            }
            if (context.allowed(heartPermission) && backgroundPermission?.let { context.allowed(it) } != false)
                add(DataType.HEART_RATE_BPM)
        }
        if (types.isEmpty()) {
            stop()
            expected = emptySet()
            status.value = "No metric access"
            return
        }
        if (requested == types) return
        stop()
        requested = types
        metrics.resume(SystemClock.elapsedRealtime())
        val token = generation
        status.value = "Checking watch sensors…"
        runCatching {
            val capabilities = client.getCapabilitiesAsync()
            capabilities.addListener({
                if (generation != token) return@addListener
                runCatching {
                    val available = capabilities.get().supportedDataTypesPassiveMonitoring
                    val supported = types.intersect(available)
                    if (BuildConfig.DEBUG) Log.d("WorkoutProbe", "Passive types=" + supported.map { it.name })
                    if (supported.isEmpty()) {
                        status.value = "No supported metrics"
                        return@addListener
                    }
                    expected = buildSet {
                        if (DataType.HEART_RATE_BPM in supported) add(Metric.HEART_RATE)
                        if (DataType.CALORIES_DAILY in supported) add(Metric.CALORIES)
                        if (DataType.DISTANCE in supported) add(Metric.DISTANCE)
                        if (DataType.STEPS in supported) add(Metric.STEPS)
                    }
                    val config = PassiveListenerConfig.Builder().setDataTypes(supported).build()
                    client.setPassiveListenerCallback(config, context.mainExecutor, callback(token))
                    registered = true
                }.onFailure { failed(it) }
            }, context.mainExecutor)
        }.onFailure { failed(it) }
    }

    private fun failed(error: Throwable) {
        status.value = "Metrics unavailable"
        if (BuildConfig.DEBUG) Log.d("WorkoutProbe", "Passive failure=" + error.javaClass.simpleName)
    }

    private fun stop() {
        generation++
        requested = emptySet()
        previousBatch = null
        if (registered) runCatching { client.clearPassiveListenerCallbackAsync() }.onFailure(::failed)
        registered = false
    }

    fun attach(workout: Workout): Workout {
        if (session != workout.id || workout.ended || workout.demo) return workout
        val samples = metrics.snapshot(System.currentTimeMillis(), SystemClock.elapsedRealtime())
            .filterKeys { it in expected && !(workout.paused && it == Metric.HEART_RATE) }
        // Freeze the pace numerator alongside distance, including through pauses.
        val point = samples[Metric.DISTANCE]
        if (point != null && (distanceAt != metrics.distanceTime || distanceElapsed == null)) {
            distanceAt = metrics.distanceTime
            distanceElapsed = workout.elapsed?.let { (it - (workout.at - point.at)).coerceAtLeast(0) }
        }
        return workout.copy(passive = samples, expected = expected,
            distanceElapsed = distanceElapsed.takeIf { point != null })
    }

    private fun callback(token: Int) = object : PassiveListenerCallback {
        override fun onRegistered() {
            if (token != generation) return
            status.value = "Waiting for watch readings"
            updated()
        }
        override fun onRegistrationFailed(throwable: Throwable) {
            if (token == generation) failed(throwable)
        }
        override fun onPermissionLost() {
            if (token != generation) return
            stop()
            metrics = PassiveMetrics(SystemClock.elapsedRealtime())
            expected = emptySet()
            status.value = "Metric access lost"
            updated()
        }
        override fun onNewDataPointsReceived(dataPoints: DataPointContainer) {
            if (token != generation) return
            val uptime = SystemClock.elapsedRealtime()
            metrics.ingest(dataPoints, uptime)
            if (BuildConfig.DEBUG) {
                val times = dataPoints.sampleDataPoints.map { it.timeDurationFromBoot } +
                    dataPoints.intervalDataPoints.map { it.endDurationFromBoot }
                Log.d("WorkoutProbe", "Passive types=" + dataPoints.dataTypes.map { it.name } +
                    " count=" + times.size + " gapMs=" + previousBatch?.let { uptime - it } +
                    " newestAgeMs=" + times.maxOrNull()?.let { uptime - it.toMillis() })
            }
            previousBatch = uptime
            status.value = "Receiving watch data"
            updated()
        }
    }
}

internal fun PassiveMetrics.ingest(dataPoints: DataPointContainer, uptime: Long) {
    dataPoints.getData(DataType.HEART_RATE_BPM).forEach { point ->
        val quality = (point.accuracy as? HeartRateAccuracy)?.sensorStatus
        if (quality != HeartRateAccuracy.SensorStatus.NO_CONTACT &&
            quality != HeartRateAccuracy.SensorStatus.UNRELIABLE &&
            point.timeDurationFromBoot.toMillis() <= uptime)
            heartRate(point.timeDurationFromBoot.toMillis(), point.value)
    }
    fun <T : Number> intervals(type: DeltaDataType<T, IntervalDataPoint<T>>, metric: Metric) {
        dataPoints.getData(type).sortedBy { it.endDurationFromBoot }.forEach {
            val end = it.endDurationFromBoot.toMillis()
            if (end <= uptime) interval(metric, it.startDurationFromBoot.toMillis(), end, it.value.toDouble())
        }
    }
    intervals(DataType.STEPS, Metric.STEPS)
    intervals(DataType.DISTANCE, Metric.DISTANCE)
    dataPoints.getData(DataType.CALORIES_DAILY).sortedBy { it.endDurationFromBoot }.forEach {
        val end = it.endDurationFromBoot.toMillis()
        if (end <= uptime) dailyCalories(end, it.value)
    }
}
