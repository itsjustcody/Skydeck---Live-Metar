package com.example.domain

import com.example.model.PressureUnit
import com.example.model.TempUnit
import com.example.model.WindUnit
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

object WeatherFormatters {

    fun celsiusToFahrenheit(c: Double): Double = c * 9.0 / 5.0 + 32.0

    fun knotsToUnit(knots: Double, unit: WindUnit): Double = when (unit) {
        WindUnit.KNOTS -> knots
        WindUnit.MPH -> knots * 1.15078
        WindUnit.KMH -> knots * 1.852
    }

    fun formatTemp(tempC: Double?, unit: TempUnit): String {
        if (tempC == null) return "—"
        val value = when (unit) {
            TempUnit.CELSIUS -> tempC.roundToInt()
            TempUnit.FAHRENHEIT -> celsiusToFahrenheit(tempC).roundToInt()
        }
        return "$value${unit.symbol}"
    }

    fun formatTempPair(tempC: Double?, unit: TempUnit): String {
        if (tempC == null) return "—"
        val primary = formatTemp(tempC, unit)
        val secondary = when (unit) {
            TempUnit.FAHRENHEIT -> "${tempC.roundToInt()}°C"
            TempUnit.CELSIUS -> "${celsiusToFahrenheit(tempC).roundToInt()}°F"
        }
        return "$primary ($secondary)"
    }

    fun formatWindSpeed(speedKt: Double?, unit: WindUnit): String {
        if (speedKt == null) return "—"
        val converted = knotsToUnit(speedKt, unit).roundToInt()
        return "$converted ${unit.shortLabel}"
    }

    fun formatWindSummary(
        dirDeg: Int?,
        isVariable: Boolean,
        speedKt: Int?,
        gustKt: Int?,
        unit: WindUnit,
    ): String {
        if (speedKt == null || speedKt == 0) return "Calm"
        val speedText = formatWindSpeed(speedKt.toDouble(), unit)
        val dirText = when {
            isVariable || dirDeg == null -> "Variable"
            else -> "${dirDeg.toString().padStart(3, '0')}° ${compassShort(dirDeg)}"
        }
        return if (gustKt != null && gustKt > speedKt) {
            "$dirText at $speedText, gusting ${formatWindSpeed(gustKt.toDouble(), unit)}"
        } else {
            "$dirText at $speedText"
        }
    }

    fun formatPressure(altimInHg: Double?, altimHpa: Double?, unit: PressureUnit): String {
        return when (unit) {
            PressureUnit.INHG -> altimInHg?.let { String.format(Locale.US, "%.2f inHg", it) } ?: "—"
            PressureUnit.HPA -> altimHpa?.let { String.format(Locale.US, "%.1f hPa", it) } ?: "—"
        }
    }

    fun formatPressureSecondary(altimInHg: Double?, altimHpa: Double?, unit: PressureUnit): String {
        return when (unit) {
            PressureUnit.INHG -> altimHpa?.let { String.format(Locale.US, "%.0f hPa", it) } ?: ""
            PressureUnit.HPA -> altimInHg?.let { String.format(Locale.US, "%.2f inHg", it) } ?: ""
        }
    }

    fun formatVisibility(raw: String?, sm: Double?): String {
        if (raw.equals("10+", ignoreCase = true) || (sm != null && sm >= 10.0)) {
            return "10+ miles"
        }
        if (raw != null && raw.contains("/")) {
            return "$raw miles"
        }
        if (sm != null) {
            return if (sm % 1.0 == 0.0) {
                "${sm.toInt()} miles"
            } else {
                String.format(Locale.US, "%.1f miles", sm)
            }
        }
        return raw ?: "—"
    }

    fun compassShort(degrees: Int): String {
        val dirs = listOf(
            "N", "NNE", "NE", "ENE",
            "E", "ESE", "SE", "SSE",
            "S", "SSW", "SW", "WSW",
            "W", "WNW", "NW", "NNW",
        )
        val normalized = ((degrees % 360) + 360) % 360
        val idx = ((normalized + 11.25) / 22.5).toInt() % 16
        return dirs[idx]
    }

    fun compassFull(degrees: Int): String {
        val dirs = listOf(
            "north", "north-northeast", "northeast", "east-northeast",
            "east", "east-southeast", "southeast", "south-southeast",
            "south", "south-southwest", "southwest", "west-southwest",
            "west", "west-northwest", "northwest", "north-northwest",
        )
        val normalized = ((degrees % 360) + 360) % 360
        val idx = ((normalized + 11.25) / 22.5).toInt() % 16
        return dirs[idx]
    }

    fun formatZuluTime(epochSec: Long?): String {
        if (epochSec == null) return "—"
        val fmt = SimpleDateFormat("HH:mm'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return fmt.format(Date(epochSec * 1000L))
    }

    fun formatLocalTime(epochSec: Long?): String {
        if (epochSec == null) return "—"
        val fmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        return fmt.format(Date(epochSec * 1000L))
    }

    fun formatObservationAge(epochSec: Long?): String {
        if (epochSec == null) return "Recent observation"
        val diffMin = ((System.currentTimeMillis() / 1000L) - epochSec) / 60L
        return when {
            diffMin < 1 -> "Just now"
            diffMin == 1L -> "1 min ago"
            diffMin < 60 -> "$diffMin min ago"
            diffMin < 120 -> "1 hr ${diffMin - 60}m ago"
            else -> "${diffMin / 60} hrs ago"
        }
    }

    fun formatTafWindow(startEpochSec: Long?, endEpochSec: Long?): String {
        if (startEpochSec == null || endEpochSec == null) return "Active Period"
        val localFmt = SimpleDateFormat("EEE h:mm a", Locale.getDefault())
        val endFmt = SimpleDateFormat("h:mm a", Locale.getDefault())
        return "${localFmt.format(Date(startEpochSec * 1000L))} – ${endFmt.format(Date(endEpochSec * 1000L))}"
    }

    fun formatTafZuluWindow(startEpochSec: Long?, endEpochSec: Long?): String {
        if (startEpochSec == null || endEpochSec == null) return ""
        val zuluFmt = SimpleDateFormat("dd/HH:mm'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        return "${zuluFmt.format(Date(startEpochSec * 1000L))} – ${zuluFmt.format(Date(endEpochSec * 1000L))}"
    }

    fun haversineNm(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val earthRadiusNm = 3440.065
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2).pow(2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) * sin(dLon / 2).pow(2)
        return 2 * earthRadiusNm * asin(sqrt(a.coerceIn(0.0, 1.0)))
    }
}
