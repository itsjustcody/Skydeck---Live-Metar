package com.example.voice

import com.example.domain.MetarDecoderEngine
import com.example.domain.WeatherFormatters
import com.example.model.DecodedMetar
import com.example.model.DecodedTaf
import com.example.model.PressureUnit
import com.example.model.TempUnit
import com.example.model.UserPreferences
import com.example.model.VoiceStyle
import com.example.model.WindUnit
import java.util.Locale
import kotlin.math.roundToInt

object VoiceScriptBuilder {

    fun buildMetarScript(metar: DecodedMetar, prefs: UserPreferences): String {
        return when (prefs.voiceStyle) {
            VoiceStyle.PLAIN_ENGLISH -> buildPlainEnglishMetarScript(metar, prefs)
            VoiceStyle.COCKPIT_ATIS -> buildAtisMetarScript(metar, prefs)
        }
    }

    fun buildTafScript(taf: DecodedTaf, stationName: String, prefs: UserPreferences): String {
        val header = "Terminal forecast for $stationName."
        if (taf.periods.isEmpty()) {
            return "$header No detailed forecast periods are currently available."
        }
        val periodsText = taf.periods.take(4).joinToString(" ") { period ->
            val window = WeatherFormatters.formatTafWindow(period.startEpochSec, period.endEpochSec)
            val summary = MetarDecoderEngine.buildTafPeriodSummary(period, prefs)
                .replace(" kt", " knots")
                .replace(" mph", " miles per hour")
                .replace(" km/h", " kilometers per hour")
            "${period.changeTitle}, $window. $summary"
        }
        return "$header $periodsText"
    }

    private fun buildPlainEnglishMetarScript(metar: DecodedMetar, prefs: UserPreferences): String {
        val age = WeatherFormatters.formatObservationAge(metar.observationEpochSec)
        val tempUnitWord = if (prefs.tempUnit == TempUnit.FAHRENHEIT) "degrees Fahrenheit" else "degrees Celsius"
        val windUnitWord = when (prefs.windUnit) {
            WindUnit.KNOTS -> "knots"
            WindUnit.MPH -> "miles per hour"
            WindUnit.KMH -> "kilometers per hour"
        }

        val intro = "Weather briefing for ${metar.stationName}, updated $age. " +
            "Flight conditions are ${metar.flightCategory.title}. ${metar.flightCategory.enthusiastSummary}."

        val windPart = when {
            metar.windSpeedKt == null || metar.windSpeedKt == 0 -> "Winds are calm."
            metar.isWindVariable || metar.windDirDeg == null -> {
                val spd = WeatherFormatters.knotsToUnit(metar.windSpeedKt.toDouble(), prefs.windUnit).roundToInt()
                "Winds are variable at $spd $windUnitWord."
            }
            else -> {
                val cardinal = WeatherFormatters.compassFull(metar.windDirDeg)
                val spd = WeatherFormatters.knotsToUnit(metar.windSpeedKt.toDouble(), prefs.windUnit).roundToInt()
                val gust = metar.windGustKt?.takeIf { it > metar.windSpeedKt }?.let {
                    val gSpd = WeatherFormatters.knotsToUnit(it.toDouble(), prefs.windUnit).roundToInt()
                    ", gusting to $gSpd $windUnitWord"
                }.orEmpty()
                "Winds are from the $cardinal at $spd $windUnitWord$gust."
            }
        }

        val visPart = "Visibility is ${WeatherFormatters.formatVisibility(metar.visibilityRaw, metar.visibilitySm)}."

        val weatherPart = if (metar.weatherPhenomena.isNotEmpty()) {
            "Active weather includes ${metar.weatherPhenomena.joinToString(" and ")}."
        } else {
            ""
        }

        val cloudsPart = if (metar.clouds.isEmpty()) {
            "Skies are clear."
        } else {
            "Sky conditions: ${metar.clouds.joinToString(", ") { it.plainLabel.replace(" ft", " feet") }}."
        }

        val tempPart = if (metar.tempC != null) {
            val tVal = if (prefs.tempUnit == TempUnit.FAHRENHEIT) {
                WeatherFormatters.celsiusToFahrenheit(metar.tempC).roundToInt()
            } else {
                metar.tempC.roundToInt()
            }
            val dewPart = metar.dewpointC?.let { d ->
                val dVal = if (prefs.tempUnit == TempUnit.FAHRENHEIT) {
                    WeatherFormatters.celsiusToFahrenheit(d).roundToInt()
                } else {
                    d.roundToInt()
                }
                ", with a dew point of $dVal"
            }.orEmpty()
            "Temperature is $tVal $tempUnitWord$dewPart."
        } else {
            ""
        }

        val pressurePart = when (prefs.pressureUnit) {
            PressureUnit.INHG -> metar.altimeterInHg?.let {
                String.format(Locale.US, "Barometric pressure is %.2f inches of mercury.", it)
            }.orEmpty()
            PressureUnit.HPA -> metar.altimeterHpa?.let {
                String.format(Locale.US, "Barometric pressure is %.0f hectopascals.", it)
            }.orEmpty()
        }

        return listOf(intro, windPart, visPart, weatherPart, cloudsPart, tempPart, pressurePart)
            .filter { it.isNotBlank() }
            .joinToString(" ")
    }

    private fun buildAtisMetarScript(metar: DecodedMetar, prefs: UserPreferences): String {
        val zuluDigits = WeatherFormatters.formatZuluTime(metar.observationEpochSec)
            .replace(":", "")
            .replace("Z", "")
        val spokenZulu = if (zuluDigits.all { it.isDigit() } && zuluDigits.length == 4) {
            "${speakAviationDigits(zuluDigits)} Zulu"
        } else {
            "current observation"
        }

        val windAtis = when {
            metar.windSpeedKt == null || metar.windSpeedKt == 0 -> "Wind calm."
            metar.isWindVariable || metar.windDirDeg == null ->
                "Wind variable at ${speakAviationDigits(metar.windSpeedKt.toString())}."
            else -> {
                val dir = speakAviationDigits(metar.windDirDeg.toString().padStart(3, '0'))
                val spd = speakAviationDigits(metar.windSpeedKt.toString())
                val gust = metar.windGustKt?.takeIf { it > metar.windSpeedKt }?.let {
                    ", gusting ${speakAviationDigits(it.toString())}"
                }.orEmpty()
                "Wind $dir at $spd$gust."
            }
        }

        val visAtis = "Visibility ${WeatherFormatters.formatVisibility(metar.visibilityRaw, metar.visibilitySm)}."
        val wxAtis = if (metar.weatherPhenomena.isNotEmpty()) {
            "${metar.weatherPhenomena.joinToString(", ")}."
        } else {
            ""
        }
        val skyAtis = if (metar.clouds.isEmpty()) {
            "Sky clear."
        } else {
            "Sky condition, ${metar.clouds.joinToString(", ") { it.plainLabel.replace(" ft", " feet") }}."
        }
        val tempAtis = if (metar.tempC != null) {
            val t = metar.tempC.roundToInt()
            val d = metar.dewpointC?.roundToInt()
            val tSpoken = if (t < 0) "minus ${absInt(t)}" else "$t"
            val dSpoken = d?.let { if (it < 0) "minus ${absInt(it)}" else "$it" }
            if (dSpoken != null) "Temperature $tSpoken, dew point $dSpoken." else "Temperature $tSpoken."
        } else {
            ""
        }
        val altimAtis = when (prefs.pressureUnit) {
            PressureUnit.INHG -> metar.altimeterInHg?.let {
                val digits = String.format(Locale.US, "%04d", (it * 100).roundToInt())
                "Altimeter ${speakAviationDigits(digits)}."
            }.orEmpty()
            PressureUnit.HPA -> metar.altimeterHpa?.let {
                val digits = String.format(Locale.US, "%04d", it.roundToInt())
                "Q N H ${speakAviationDigits(digits)}."
            }.orEmpty()
        }
        val fltCatAtis = "Flight category ${metar.flightCategory.code.toCharArray().joinToString(" ")}."

        return listOf(
            "${metar.stationName} automated weather observation, $spokenZulu.",
            windAtis,
            visAtis,
            wxAtis,
            skyAtis,
            tempAtis,
            altimAtis,
            fltCatAtis,
        ).filter { it.isNotBlank() }.joinToString(" ")
    }

    private fun speakAviationDigits(raw: String): String = raw.map { ch ->
        when (ch) {
            '0' -> "zero"
            '1' -> "one"
            '2' -> "two"
            '3' -> "tree"
            '4' -> "four"
            '5' -> "fife"
            '6' -> "six"
            '7' -> "seven"
            '8' -> "eight"
            '9' -> "niner"
            else -> ch.toString()
        }
    }.joinToString(" ")

    private fun absInt(value: Int): Int = if (value < 0) -value else value
}
