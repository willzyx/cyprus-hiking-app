package io.github.willzyx.cyprushiking.ui

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

fun formatKm(km: Double): String = String.format(Locale.ROOT, "%.1f", (km * 10).roundToInt() / 10.0)

fun formatDistance(meters: Double): String = when {
    meters < 1000 -> "${meters.roundToInt()} m"
    meters < 10000 -> String.format(Locale.ROOT, "%.2f km", meters / 1000)
    else -> String.format(Locale.ROOT, "%.1f km", meters / 1000)
}

/** "today, 14:02", or "9 Dec, 14:02". */
fun formatDate(millis: Long): String {
    if (millis <= 0) return "unknown date"
    val then = Calendar.getInstance().apply { timeInMillis = millis }
    val now = Calendar.getInstance()
    val time = SimpleDateFormat("HH:mm", Locale.ENGLISH).format(Date(millis))
    return if (then.get(Calendar.YEAR) == now.get(Calendar.YEAR) && then.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)) {
        "today, $time"
    } else {
        SimpleDateFormat("d MMM", Locale.ENGLISH).format(Date(millis)) + ", " + time
    }
}

/** Leaflet's scale bar: the largest 1-2-3-5 × 10ⁿ distance that fits in [maxWidthDp]. */
fun scaleBar(metersPerDp: Double, maxWidthDp: Double = 100.0): Pair<String, Double> {
    val maxMeters = metersPerDp * maxWidthDp
    val pow10 = Math.pow(10.0, Math.floor(Math.log10(maxMeters)))
    val d = maxMeters / pow10
    val nice = pow10 * when {
        d >= 10 -> 10.0
        d >= 5 -> 5.0
        d >= 3 -> 3.0
        d >= 2 -> 2.0
        else -> 1.0
    }
    val label = if (nice < 1000) "${nice.roundToInt()} m" else "${(nice / 1000).roundToInt()} km"
    return label to nice / metersPerDp
}
