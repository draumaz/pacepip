package xyz.draumaz.workout

import java.util.Locale
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/** Convert once, at the display boundary. Transport, backups and totals stay metric. */
data class DisplayUnits(val imperial: Boolean = false, val locale: Locale = Locale.getDefault()) {
    private val kmPerUnit get() = if (imperial) 1.609344 else 1.0
    fun label(metric: String) = if (!imperial) metric else when (metric) {
        "km" -> "mi"
        "km/h" -> "mph"
        "/km" -> "/mi"
        "m" -> "ft"
        else -> metric
    }
    fun distance(metres: Long) = "%.2f".format(locale, metres / 1000.0 / kmPerUnit)
    fun speed(kph: Double) = "%.1f".format(locale, kph / kmPerUnit)
    fun pace(msPerKm: Long) = duration((msPerKm * kmPerUnit / 1000).roundToLong() * 1000)
    fun elevation(metres: Int) = if (imperial) (metres / 0.3048).roundToInt().toString() else metres.toString()
}
