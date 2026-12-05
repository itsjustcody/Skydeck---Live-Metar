package com.example.domain

import com.example.data.network.AwcAirportDto
import com.example.data.network.AwcCloudDto
import com.example.data.network.AwcMetarDto
import com.example.data.network.AwcTafDto
import com.example.data.network.toDoubleSafe
import com.example.data.network.toIntSafe
import com.example.data.network.toLongSafe
import com.example.data.network.toStringSafe
import com.example.model.AirportInfo
import com.example.model.CloudLayer
import com.example.model.CrosswindResult
import com.example.model.DecodedMetar
import com.example.model.DecodedRemark
import com.example.model.DecodedTaf
import com.example.model.FlightCategory
import com.example.model.MetarToken
import com.example.model.RunwayEnd
import com.example.model.TafPeriod
import com.example.model.TokenCategory
import com.example.model.UserPreferences
import com.example.model.WindUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.roundToInt
import kotlin.math.sin

object MetarDecoderEngine {

    private const val HPA_PER_INHG = 33.863886666667

    fun decodeMetar(
        dto: AwcMetarDto,
        airportNameOverride: String? = null,
        isFromCache: Boolean = false,
        fetchedAtMillis: Long = System.currentTimeMillis(),
    ): DecodedMetar {
        val rawOb = dto.rawOb?.trim().orEmpty()
        val icaoId = dto.icaoId?.trim()?.uppercase().orEmpty().ifEmpty {
            rawOb.split(" ").firstOrNull { it.length == 4 && it != "METAR" && it != "SPECI" } ?: "----"
        }
        val stationName = airportNameOverride?.takeIf { it.isNotBlank() }
            ?: dto.name?.takeIf { it.isNotBlank() }
            ?: icaoId

        val wdirRaw = dto.wdir.toStringSafe()
        val isVariable = wdirRaw.equals("VRB", ignoreCase = true)
        val windDirDeg = if (isVariable) null else dto.wdir.toIntSafe()
        val windSpeedKt = dto.wspd.toIntSafe()
        val windGustKt = dto.wgst.toIntSafe()

        val varMatch = Regex("\\b(\\d{3})V(\\d{3})\\b").find(rawOb)
        val windVarFrom = varMatch?.groupValues?.get(1)?.toIntOrNull()
        val windVarTo = varMatch?.groupValues?.get(2)?.toIntOrNull()

        val tempC = dto.temp.toDoubleSafe()
        val dewpC = dto.dewp.toDoubleSafe()
        val humidity = computeRelativeHumidity(tempC, dewpC)

        val (altimInHg, altimHpa) = resolveAltimeter(dto.altim.toDoubleSafe(), rawOb)
        val visibRaw = dto.visib.toStringSafe()
        val visibSm = parseVisibilitySm(visibRaw)

        val clouds = parseCloudList(dto.clouds, rawOb)
        val ceilingFt = clouds
            .filter { it.coverCode in setOf("BKN", "OVC", "VV") && it.baseFeetAgl != null }
            .minOfOrNull { it.baseFeetAgl!! }

        val weatherPhenomena = parseWeatherCodes(dto.wxString)
        val flightCategory = FlightCategory.fromCode(dto.fltCat).takeIf { it != FlightCategory.UNKNOWN }
            ?: deriveFlightCategory(ceilingFt, visibSm)

        val elevMeters = dto.elev.toDoubleSafe()
        val elevFt = elevMeters?.let { (it * 3.28084).roundToInt() }

        val (tokens, remarks) = tokenizeRawMetar(rawOb)

        return DecodedMetar(
            icaoId = icaoId,
            stationName = stationName,
            lat = dto.lat.toDoubleSafe(),
            lon = dto.lon.toDoubleSafe(),
            elevationFt = elevFt,
            rawOb = rawOb,
            observationEpochSec = dto.obsTime.toLongSafe(),
            flightCategory = flightCategory,
            windDirDeg = windDirDeg,
            isWindVariable = isVariable,
            windSpeedKt = windSpeedKt,
            windGustKt = windGustKt,
            windVarFromDeg = windVarFrom,
            windVarToDeg = windVarTo,
            visibilityRaw = visibRaw,
            visibilitySm = visibSm,
            tempC = tempC,
            dewpointC = dewpC,
            relativeHumidityPct = humidity,
            altimeterInHg = altimInHg,
            altimeterHpa = altimHpa,
            weatherPhenomena = weatherPhenomena,
            clouds = clouds,
            ceilingFtAgl = ceilingFt,
            tokens = tokens,
            decodedRemarks = remarks,
            isFromCache = isFromCache,
            fetchedAtMillis = fetchedAtMillis,
        )
    }

    fun decodeTaf(dto: AwcTafDto): DecodedTaf {
        val periods = dto.fcsts.orEmpty().mapIndexed { index, fcst ->
            val change = fcst.fcstChange?.uppercase()?.trim().orEmpty()
            val prob = fcst.probability.toIntSafe()
            val changeTitle = when {
                index == 0 && change.isEmpty() -> "Initial Forecast"
                change == "FM" -> "From (Steady Change)"
                change == "TEMPO" -> if (prob != null) "Temporary ($prob% chance)" else "Temporary Fluctuations"
                change == "BECMG" -> "Gradually Becoming"
                prob != null -> "$prob% Probability"
                change.isNotBlank() -> change
                else -> "Forecast Period"
            }

            val wdirRaw = fcst.wdir.toStringSafe()
            val isVar = wdirRaw.equals("VRB", ignoreCase = true)
            val wdir = if (isVar) null else fcst.wdir.toIntSafe()
            val wspd = fcst.wspd.toIntSafe()
            val wgst = fcst.wgst.toIntSafe()
            val visRaw = fcst.visib.toStringSafe()
            val visSm = parseVisibilitySm(visRaw)
            val clouds = parseCloudList(fcst.clouds, "")
            val ceiling = clouds
                .filter { it.coverCode in setOf("BKN", "OVC", "VV") && it.baseFeetAgl != null }
                .minOfOrNull { it.baseFeetAgl!! }
            val wx = parseWeatherCodes(fcst.wxString)
            val fltCat = deriveFlightCategory(ceiling, visSm)

            TafPeriod(
                changeType = change.ifEmpty { "INIT" },
                changeTitle = changeTitle,
                startEpochSec = fcst.timeFrom.toLongSafe(),
                endEpochSec = fcst.timeTo.toLongSafe(),
                probability = prob,
                windDirDeg = wdir,
                isWindVariable = isVar,
                windSpeedKt = wspd,
                windGustKt = wgst,
                visibilityRaw = visRaw,
                visibilitySm = visSm,
                weatherPhenomena = wx,
                clouds = clouds,
                flightCategory = fltCat,
            )
        }

        return DecodedTaf(
            icaoId = dto.icaoId?.uppercase().orEmpty(),
            rawTaf = dto.rawTaf?.trim().orEmpty(),
            issueEpochSec = dto.issueTime.toLongSafe(),
            validFromEpochSec = dto.validTimeFrom.toLongSafe(),
            validToEpochSec = dto.validTimeTo.toLongSafe(),
            periods = periods,
        )
    }

    fun decodeAirport(dto: AwcAirportDto): AirportInfo {
        val ends = mutableListOf<RunwayEnd>()
        dto.runways.orEmpty().forEach { rwy ->
            val pairId = rwy.id?.trim().orEmpty()
            if (pairId.isBlank()) return@forEach
            val dims = rwy.dimension?.split("x", "X")
            val lengthFt = dims?.getOrNull(0)?.trim()?.toIntOrNull()
            val widthFt = dims?.getOrNull(1)?.trim()?.toIntOrNull()
            val surface = decodeSurfaceCode(rwy.surface)

            pairId.split("/").forEach { singleEnd ->
                val cleanEnd = singleEnd.trim().uppercase()
                val numPart = cleanEnd.takeWhile { it.isDigit() }.toIntOrNull()
                if (numPart != null && numPart in 1..36) {
                    ends.add(
                        RunwayEnd(
                            id = cleanEnd,
                            pairId = pairId,
                            headingDeg = numPart * 10,
                            lengthFt = lengthFt,
                            widthFt = widthFt,
                            surface = surface,
                        ),
                    )
                }
            }
        }

        val elevFt = dto.elev.toDoubleSafe()?.let { (it * 3.28084).roundToInt() }

        return AirportInfo(
            icaoId = (dto.icaoId ?: dto.id).orEmpty().uppercase(),
            iataId = dto.iataId?.uppercase()?.takeIf { it.isNotBlank() },
            name = dto.name?.trim().orEmpty(),
            state = dto.state?.trim()?.takeIf { it.isNotBlank() },
            country = dto.country?.trim()?.takeIf { it.isNotBlank() },
            lat = dto.lat.toDoubleSafe(),
            lon = dto.lon.toDoubleSafe(),
            elevationFt = elevFt,
            freqs = dto.freqs?.trim()?.takeIf { it.isNotBlank() },
            runwayEnds = ends.distinctBy { it.id },
        )
    }

    fun buildPlainEnglishSummary(metar: DecodedMetar, prefs: UserPreferences): String {
        val skyPhrase = describeSkySummary(metar.clouds)
        val wxPhrase = if (metar.weatherPhenomena.isNotEmpty()) {
            " with ${metar.weatherPhenomena.joinToString(" and ")}"
        } else {
            ""
        }

        val firstSentence = "${metar.stationName} is currently under ${metar.flightCategory.title} (${metar.flightCategory.code}) conditions, featuring $skyPhrase$wxPhrase."

        val windSentence = when {
            metar.windSpeedKt == null || metar.windSpeedKt == 0 ->
                "Winds are calm"
            metar.isWindVariable || metar.windDirDeg == null -> {
                val spd = WeatherFormatters.formatWindSpeed(metar.windSpeedKt.toDouble(), prefs.windUnit)
                "Winds are light and variable around $spd"
            }
            else -> {
                val cardinal = WeatherFormatters.compassFull(metar.windDirDeg)
                val spd = WeatherFormatters.formatWindSpeed(metar.windSpeedKt.toDouble(), prefs.windUnit)
                val gustPart = if (metar.windGustKt != null && metar.windGustKt > metar.windSpeedKt) {
                    " with gusts up to ${WeatherFormatters.formatWindSpeed(metar.windGustKt.toDouble(), prefs.windUnit)}"
                } else {
                    ""
                }
                "Winds are blowing from the $cardinal (${metar.windDirDeg.toString().padStart(3, '0')}°) at $spd$gustPart"
            }
        }

        val visText = WeatherFormatters.formatVisibility(metar.visibilityRaw, metar.visibilitySm)
        val secondSentence = "$windSentence, and visibility is $visText."

        val tempPart = if (metar.tempC != null) {
            val tempStr = WeatherFormatters.formatTemp(metar.tempC, prefs.tempUnit)
            val dewStr = if (metar.dewpointC != null) {
                " with a dew point of ${WeatherFormatters.formatTemp(metar.dewpointC, prefs.tempUnit)}"
            } else {
                ""
            }
            val rhStr = metar.relativeHumidityPct?.let { " ($it% humidity)" }.orEmpty()
            "Temperature sits at $tempStr$dewStr$rhStr"
        } else {
            "Temperature data is unavailable"
        }

        val pressurePart = if (metar.altimeterInHg != null || metar.altimeterHpa != null) {
            ", and barometric pressure is ${WeatherFormatters.formatPressure(metar.altimeterInHg, metar.altimeterHpa, prefs.pressureUnit)}."
        } else {
            "."
        }

        return "$firstSentence $secondSentence $tempPart$pressurePart"
    }

    fun buildTafPeriodSummary(period: TafPeriod, prefs: UserPreferences): String {
        val sky = describeSkySummary(period.clouds)
        val wx = if (period.weatherPhenomena.isNotEmpty()) {
            " with ${period.weatherPhenomena.joinToString(" and ")}"
        } else {
            ""
        }
        val wind = when {
            period.windSpeedKt == null || period.windSpeedKt == 0 -> "calm winds"
            period.isWindVariable || period.windDirDeg == null ->
                "variable winds at ${WeatherFormatters.formatWindSpeed(period.windSpeedKt.toDouble(), prefs.windUnit)}"
            else -> {
                val base = "${WeatherFormatters.compassFull(period.windDirDeg)} winds at ${WeatherFormatters.formatWindSpeed(period.windSpeedKt.toDouble(), prefs.windUnit)}"
                if (period.windGustKt != null && period.windGustKt > period.windSpeedKt) {
                    "$base (gusting ${WeatherFormatters.formatWindSpeed(period.windGustKt.toDouble(), prefs.windUnit)})"
                } else {
                    base
                }
            }
        }
        val vis = WeatherFormatters.formatVisibility(period.visibilityRaw, period.visibilitySm)
        return "Expect $sky$wx, $wind, and $vis visibility."
    }

    fun calculateCrosswind(metar: DecodedMetar, runwayHeadingDeg: Int): CrosswindResult {
        val normalizedRunway = ((runwayHeadingDeg % 360) + 360) % 360
        val speed = metar.windSpeedKt ?: 0
        if (speed == 0) {
            return CrosswindResult(
                runwayHeadingDeg = normalizedRunway,
                headwindKt = 0.0,
                crosswindKt = 0.0,
                crosswindFromRight = true,
                gustHeadwindKt = null,
                gustCrosswindKt = null,
                isCalm = true,
                isVariable = false,
            )
        }
        if (metar.isWindVariable || metar.windDirDeg == null) {
            return CrosswindResult(
                runwayHeadingDeg = normalizedRunway,
                headwindKt = 0.0,
                crosswindKt = speed.toDouble(),
                crosswindFromRight = true,
                gustHeadwindKt = null,
                gustCrosswindKt = metar.windGustKt?.toDouble(),
                isCalm = false,
                isVariable = true,
            )
        }

        val angleDeg = ((metar.windDirDeg - normalizedRunway + 540) % 360) - 180
        val angleRad = Math.toRadians(angleDeg.toDouble())
        val headwind = speed * cos(angleRad)
        val signedCrosswind = speed * sin(angleRad)

        val gustHead = metar.windGustKt?.let { it * cos(angleRad) }
        val gustCross = metar.windGustKt?.let { abs(it * sin(angleRad)) }

        return CrosswindResult(
            runwayHeadingDeg = normalizedRunway,
            headwindKt = headwind,
            crosswindKt = abs(signedCrosswind),
            crosswindFromRight = signedCrosswind >= 0.0,
            gustHeadwindKt = gustHead,
            gustCrosswindKt = gustCross,
            isCalm = false,
            isVariable = false,
        )
    }

    fun describeCrosswindPlainEnglish(result: CrosswindResult, unit: WindUnit): String {
        val rwyLabel = ((result.runwayHeadingDeg / 10).takeIf { it > 0 } ?: 36).toString().padStart(2, '0')
        if (result.isCalm) {
            return "Winds are calm on Runway $rwyLabel — ideal smooth conditions for takeoff or landing."
        }
        if (result.isVariable) {
            val spd = WeatherFormatters.formatWindSpeed(result.crosswindKt, unit)
            return "Winds are light and shifting direction around $spd — watch the windsock on Runway $rwyLabel."
        }

        val hwAbs = WeatherFormatters.formatWindSpeed(abs(result.headwindKt), unit)
        val hwPhrase = when {
            abs(result.headwindKt) < 1.0 -> "almost pure crosswind"
            result.headwindKt > 0 -> "a $hwAbs headwind"
            else -> "a $hwAbs tailwind (consider the opposite runway end)"
        }
        val xwAbs = WeatherFormatters.formatWindSpeed(result.crosswindKt, unit)
        val side = if (result.crosswindFromRight) "right" else "left"
        val xwPhrase = if (result.crosswindKt < 1.0) {
            "straight down the runway"
        } else {
            "a $xwAbs crosswind from the $side"
        }
        val gustNote = result.gustCrosswindKt?.let {
            if (it >= 2.0) " (crosswind gusts up to ${WeatherFormatters.formatWindSpeed(it, unit)})" else ""
        }.orEmpty()

        return "Runway $rwyLabel sees $hwPhrase with $xwPhrase$gustNote."
    }

    fun tokenizeRawMetar(rawOb: String): Pair<List<MetarToken>, List<DecodedRemark>> {
        if (rawOb.isBlank()) return emptyList<MetarToken>() to emptyList()

        val rawParts = rawOb.trim().split(Regex("\\s+"))
        val mergedParts = mutableListOf<String>()
        var i = 0
        while (i < rawParts.size) {
            val current = rawParts[i]
            val next = rawParts.getOrNull(i + 1)
            // Merge split fractional visibility like "1 1/2SM"
            if (current.matches(Regex("^\\d+$")) && next != null && next.matches(Regex("^\\d+/\\d+SM$"))) {
                mergedParts.add("$current $next")
                i += 2
            } else if (current == "PK" && next == "WND" && i + 2 < rawParts.size) {
                mergedParts.add("PK WND ${rawParts[i + 2]}")
                i += 3
            } else {
                mergedParts.add(current)
                i += 1
            }
        }

        val tokens = mutableListOf<MetarToken>()
        val remarks = mutableListOf<DecodedRemark>()
        var inRemarks = false
        var stationSeen = false

        for (part in mergedParts) {
            if (part == "RMK") {
                inRemarks = true
                tokens.add(
                    MetarToken(
                        rawText = part,
                        category = TokenCategory.REMARKS,
                        shortLabel = "Remarks Start",
                        plainEnglishExplanation = "Everything after RMK contains supplemental station notes, sensor details, and extra weather trends.",
                    ),
                )
                continue
            }

            if (inRemarks) {
                val (label, explanation) = decodeRemarkToken(part)
                tokens.add(
                    MetarToken(
                        rawText = part,
                        category = TokenCategory.REMARKS,
                        shortLabel = label,
                        plainEnglishExplanation = explanation,
                    ),
                )
                remarks.add(DecodedRemark(part, explanation))
                continue
            }

            val token = when {
                part == "METAR" -> MetarToken(
                    part, TokenCategory.OTHER, "Routine Report",
                    "Standard hourly aviation weather observation (METAR).",
                )
                part == "SPECI" -> MetarToken(
                    part, TokenCategory.OTHER, "Special Report",
                    "Unscheduled special weather observation issued because conditions changed significantly.",
                )
                part == "AUTO" -> MetarToken(
                    part, TokenCategory.OTHER, "Automated",
                    "Generated automatically by airport weather sensors without a human observer.",
                )
                part == "COR" -> MetarToken(
                    part, TokenCategory.OTHER, "Corrected",
                    "Correction to a previously issued weather observation.",
                )
                !stationSeen && part.matches(Regex("^[A-Z0-9]{4}$")) -> {
                    stationSeen = true
                    MetarToken(
                        part, TokenCategory.STATION, "Airport ICAO",
                        "Four-letter ICAO airport identifier ($part) reporting this weather observation.",
                    )
                }
                part.matches(Regex("^\\d{6}Z$")) -> {
                    val day = part.substring(0, 2).toInt()
                    val hour = part.substring(2, 4)
                    val min = part.substring(4, 6)
                    MetarToken(
                        part, TokenCategory.TIME, "Time (UTC)",
                        "Observed on day $day of the month at $hour:$min UTC (Zulu / Greenwich Mean Time).",
                    )
                }
                part.matches(Regex("^(VRB|\\d{3})\\d{2,3}(G\\d{2,3})?(KT|MPS|KMH)$")) -> {
                    decodeWindToken(part)
                }
                part.matches(Regex("^\\d{3}V\\d{3}$")) -> {
                    val from = part.substring(0, 3)
                    val to = part.substring(4, 7)
                    MetarToken(
                        part, TokenCategory.WIND, "Variable Direction",
                        "Wind direction is shifting back and forth between $from° and $to°.",
                    )
                }
                part == "CAVOK" -> MetarToken(
                    part, TokenCategory.VISIBILITY, "CAVOK",
                    "Ceiling and Visibility OK — visibility is at least 10 km with no low clouds below 5,000 ft and no significant weather.",
                )
                part.matches(Regex("^(M|P)?(\\d+\\s+)?(\\d+/)?\\d+SM$")) -> {
                    decodeVisibilityToken(part)
                }
                part.matches(Regex("^\\d{4}$")) && stationSeen -> {
                    val meters = part.toInt()
                    val desc = if (meters >= 9999) {
                        "Visibility is 10 km (6+ miles) or better."
                    } else {
                        "Horizontal visibility is $meters meters (about ${String.format(Locale.US, "%.1f", meters / 1609.34)} miles)."
                    }
                    MetarToken(part, TokenCategory.VISIBILITY, "Visibility (m)", desc)
                }
                part.matches(Regex("^R\\d{2}[LCR]?/.*$")) -> {
                    MetarToken(
                        part, TokenCategory.VISIBILITY, "Runway Visual Range",
                        "Runway Visual Range (RVR) measured directly along the specified runway threshold ($part).",
                    )
                }
                part in setOf("CLR", "SKC", "NCD", "NSC", "CAVOK") -> {
                    MetarToken(
                        part, TokenCategory.CLOUDS, "Clear Skies",
                        when (part) {
                            "CLR" -> "Clear skies detected by automated sensors up to 12,000 ft."
                            "SKC" -> "Sky clear — zero clouds observed by a human observer."
                            "NSC" -> "No significant clouds below 5,000 ft and no storm clouds."
                            else -> "No clouds detected by the station."
                        },
                    )
                }
                part.matches(Regex("^(FEW|SCT|BKN|OVC|VV)(\\d{3}|///)(CB|TCU)?$")) -> {
                    decodeCloudToken(part)
                }
                part.matches(Regex("^M?\\d{2}/(M?\\d{2})?$")) -> {
                    decodeTempDewToken(part)
                }
                part.matches(Regex("^A\\d{4}$")) -> {
                    val inHg = part.substring(1).toInt() / 100.0
                    val hpa = inHg * HPA_PER_INHG
                    MetarToken(
                        part, TokenCategory.ALTIMETER, "Altimeter",
                        String.format(
                            Locale.US,
                            "Barometric pressure setting is %.2f inHg (%.0f hPa). Pilots dial this into the altimeter to read accurate altitude.",
                            inHg,
                            hpa,
                        ),
                    )
                }
                part.matches(Regex("^Q\\d{4}$")) -> {
                    val hpa = part.substring(1).toInt().toDouble()
                    val inHg = hpa / HPA_PER_INHG
                    MetarToken(
                        part, TokenCategory.ALTIMETER, "QNH Pressure",
                        String.format(
                            Locale.US,
                            "Sea-level barometric pressure (QNH) is %.0f hPa (%.2f inHg).",
                            hpa,
                            inHg,
                        ),
                    )
                }
                isWeatherToken(part) -> {
                    val decoded = decodeSingleWeatherCode(part)
                    MetarToken(
                        part, TokenCategory.WEATHER, "Weather",
                        "Active weather phenomenon: ${decoded.replaceFirstChar { it.uppercase() }}.",
                    )
                }
                else -> MetarToken(
                    part, TokenCategory.OTHER, "Code Group",
                    "Supplemental aviation weather code ($part).",
                )
            }
            tokens.add(token)
        }

        return tokens to remarks
    }

    private fun decodeWindToken(token: String): MetarToken {
        if (token.startsWith("00000")) {
            return MetarToken(
                token, TokenCategory.WIND, "Calm Wind",
                "Winds are completely calm (less than 3 knots).",
            )
        }
        val match = Regex("^(VRB|\\d{3})(\\d{2,3})(?:G(\\d{2,3}))?(KT|MPS|KMH)$").find(token)
            ?: return MetarToken(token, TokenCategory.WIND, "Wind", "Reported surface wind ($token).")
        val dir = match.groupValues[1]
        val spd = match.groupValues[2].toInt()
        val gust = match.groupValues[3].toIntOrNull()
        val unitRaw = match.groupValues[4]
        val unitWord = when (unitRaw) {
            "MPS" -> "meters per second"
            "KMH" -> "km/h"
            else -> "knots"
        }
        val dirDesc = if (dir == "VRB") {
            "shifting (variable) directions"
        } else {
            val deg = dir.toInt()
            "$dir° (${WeatherFormatters.compassFull(deg)})"
        }
        val gustDesc = if (gust != null) ", with gusts peaking at $gust $unitWord" else ""
        return MetarToken(
            token, TokenCategory.WIND, "Surface Wind",
            "Wind blowing from $dirDesc at $spd $unitWord$gustDesc.",
        )
    }

    private fun decodeVisibilityToken(token: String): MetarToken {
        val clean = token.removeSuffix("SM")
        val explanation = when {
            clean.startsWith("P") -> "Visibility is greater than ${clean.drop(1)} statute miles."
            clean.startsWith("M") -> "Visibility is less than ${clean.drop(1)} statute miles (very restricted)."
            clean == "10" -> "Clear horizontal visibility of 10 statute miles or more."
            else -> "Horizontal visibility is $clean statute miles."
        }
        return MetarToken(token, TokenCategory.VISIBILITY, "Visibility", explanation)
    }

    private fun decodeCloudToken(token: String): MetarToken {
        val match = Regex("^(FEW|SCT|BKN|OVC|VV)(\\d{3}|///)(CB|TCU)?$").find(token)
            ?: return MetarToken(token, TokenCategory.CLOUDS, "Clouds", "Reported cloud layer ($token).")
        val cover = match.groupValues[1]
        val altCode = match.groupValues[2]
        val suffix = match.groupValues[3]
        val altFt = altCode.toIntOrNull()?.times(100)
        val coverDesc = when (cover) {
            "FEW" -> "Few clouds (1/8 to 2/8 sky coverage)"
            "SCT" -> "Scattered clouds (3/8 to 4/8 sky coverage)"
            "BKN" -> "Broken cloud ceiling (5/8 to 7/8 sky coverage)"
            "OVC" -> "Overcast solid cloud ceiling (8/8 sky coverage)"
            "VV" -> "Indefinite vertical visibility (obscured by fog or precipitation)"
            else -> cover
        }
        val altText = if (altFt != null) " at ${String.format(Locale.US, "%,d", altFt)} feet above ground" else " at an unmeasured height"
        val convText = when (suffix) {
            "CB" -> " — Cumulonimbus thunderstorm clouds detected!"
            "TCU" -> " — Towering cumulus (strong vertical buildup) detected."
            else -> "."
        }
        return MetarToken(token, TokenCategory.CLOUDS, cloudCoverShort(cover), "$coverDesc$altText$convText")
    }

    private fun decodeTempDewToken(token: String): MetarToken {
        val parts = token.split("/")
        val tC = parseSignedTemp(parts[0])
        val dC = parts.getOrNull(1)?.takeIf { it.isNotBlank() }?.let { parseSignedTemp(it) }
        val tF = tC?.let { WeatherFormatters.celsiusToFahrenheit(it.toDouble()).roundToInt() }
        val dF = dC?.let { WeatherFormatters.celsiusToFahrenheit(it.toDouble()).roundToInt() }
        val desc = buildString {
            if (tC != null) append("Air temperature is ${tC}°C (${tF}°F)")
            if (dC != null) append(", dew point is ${dC}°C (${dF}°F).") else append(".")
            if (tC != null && dC != null && abs(tC - dC) <= 2) {
                append(" Temperature and dew point are close, so mist or fog is likely.")
            }
        }
        return MetarToken(token, TokenCategory.TEMP_DEW, "Temp / Dew", desc)
    }

    private fun decodeRemarkToken(part: String): Pair<String, String> = when {
        part == "AO2" -> "Automated Sensor" to "Automated weather station with a precipitation discriminator (can tell rain from snow)."
        part == "AO1" -> "Automated Sensor" to "Automated weather station without a precipitation discriminator."
        part == "$" -> "Maintenance Flag" to "Dollar sign ($) indicates the automated weather sensor needs maintenance check."
        part.startsWith("SLP") && part.length == 6 && part.drop(3).all { it.isDigit() } -> {
            val digits = part.drop(3).toInt()
            val hpa = if (digits >= 500) 900.0 + digits / 10.0 else 1000.0 + digits / 10.0
            "Sea-Level Pressure" to String.format(Locale.US, "Exact sea-level pressure is %.1f hPa.", hpa)
        }
        part.matches(Regex("^T\\d{8}$")) -> {
            val tSign = if (part[1] == '1') -1 else 1
            val tVal = tSign * part.substring(2, 5).toInt() / 10.0
            val dSign = if (part[5] == '1') -1 else 1
            val dVal = dSign * part.substring(6, 9).toInt() / 10.0
            "Precise Temp/Dew" to String.format(
                Locale.US,
                "High-precision temperature %.1f°C (%.1f°F) and dew point %.1f°C (%.1f°F).",
                tVal,
                WeatherFormatters.celsiusToFahrenheit(tVal),
                dVal,
                WeatherFormatters.celsiusToFahrenheit(dVal),
            )
        }
        part.startsWith("PK WND ") -> {
            val info = part.removePrefix("PK WND ")
            val dir = info.take(3)
            val spd = info.drop(3).takeWhile { it.isDigit() }
            val time = info.substringAfter("/", "")
            "Peak Wind" to "Peak wind gust from $dir° at $spd knots${if (time.isNotEmpty()) " recorded at :$time past the hour" else ""}."
        }
        part == "PRESFR" -> "Pressure Falling" to "Barometric pressure is falling rapidly (often signals an approaching front or storm)."
        part == "PRESRR" -> "Pressure Rising" to "Barometric pressure is rising rapidly (weather often clearing behind a front)."
        part.matches(Regex("^P\\d{4}$")) -> {
            val inches = part.drop(1).toInt() / 100.0
            "Hourly Precip" to String.format(Locale.US, "%.2f inches of liquid precipitation fell in the past hour.", inches)
        }
        part.startsWith("RAB") || part.startsWith("RAE") -> {
            val verb = if (part.startsWith("RAB")) "began" else "ended"
            "Rain Timing" to "Rain $verb at :${part.drop(3)} past the hour."
        }
        part == "WSHFT" -> "Wind Shift" to "A notable wind direction shift recently passed the airport."
        part.contains("LTG") -> "Lightning" to "Lightning activity was observed near or around the airport ($part)."
        part.startsWith("VIS") -> "Visibility Note" to "Supplemental visibility remark ($part)."
        part.startsWith("CIG") -> "Ceiling Note" to "Variable or secondary cloud ceiling note ($part)."
        else -> "Remark" to "Station remark code ($part)."
    }

    private fun parseSignedTemp(raw: String): Int? =
        if (raw.startsWith("M")) raw.drop(1).toIntOrNull()?.unaryMinus() else raw.toIntOrNull()

    private fun resolveAltimeter(apiAltim: Double?, rawOb: String): Pair<Double?, Double?> {
        if (apiAltim != null && apiAltim > 0.0) {
            return if (apiAltim > 100.0) {
                (apiAltim / HPA_PER_INHG) to apiAltim
            } else {
                apiAltim to (apiAltim * HPA_PER_INHG)
            }
        }
        val aMatch = Regex("\\bA(\\d{4})\\b").find(rawOb)
        if (aMatch != null) {
            val inHg = aMatch.groupValues[1].toInt() / 100.0
            return inHg to (inHg * HPA_PER_INHG)
        }
        val qMatch = Regex("\\bQ(\\d{4})\\b").find(rawOb)
        if (qMatch != null) {
            val hpa = qMatch.groupValues[1].toInt().toDouble()
            return (hpa / HPA_PER_INHG) to hpa
        }
        return null to null
    }

    private fun parseVisibilitySm(raw: String?): Double? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().removeSuffix("+").removeSuffix("SM").trim()
        cleaned.toDoubleOrNull()?.let { return it }
        if (cleaned.contains("/")) {
            val parts = cleaned.split(" ")
            return if (parts.size == 2) {
                val whole = parts[0].toDoubleOrNull() ?: 0.0
                val frac = parseFraction(parts[1]) ?: 0.0
                whole + frac
            } else {
                parseFraction(cleaned)
            }
        }
        return null
    }

    private fun parseFraction(frac: String): Double? {
        val nums = frac.split("/")
        if (nums.size != 2) return null
        val n = nums[0].toDoubleOrNull() ?: return null
        val d = nums[1].toDoubleOrNull()?.takeIf { it != 0.0 } ?: return null
        return n / d
    }

    private fun parseCloudList(dtos: List<AwcCloudDto>?, rawOb: String): List<CloudLayer> {
        val fromApi = dtos.orEmpty().mapNotNull { cloud ->
            val cover = cloud.cover?.trim()?.uppercase() ?: return@mapNotNull null
            val base = cloud.base.toIntSafe()
            CloudLayer(
                coverCode = cover,
                baseFeetAgl = base,
                plainLabel = cloudCoverPlain(cover, base),
            )
        }
        if (fromApi.isNotEmpty()) return fromApi

        if (rawOb.contains(" CLR") || rawOb.contains(" SKC") || rawOb.contains(" CAVOK")) {
            return listOf(CloudLayer("CLR", null, "Clear skies"))
        }
        return emptyList()
    }

    private fun cloudCoverShort(cover: String): String = when (cover) {
        "FEW" -> "Few Clouds"
        "SCT" -> "Scattered"
        "BKN" -> "Broken Ceiling"
        "OVC" -> "Overcast"
        "VV" -> "Vertical Vis"
        "CLR", "SKC", "CAVOK" -> "Clear"
        else -> cover
    }

    private fun cloudCoverPlain(cover: String, baseFt: Int?): String {
        val label = when (cover) {
            "CLR", "SKC", "CAVOK" -> "Clear skies"
            "FEW" -> "A few clouds"
            "SCT" -> "Scattered clouds"
            "BKN" -> "Mostly cloudy (broken ceiling)"
            "OVC" -> "Overcast cloud deck"
            "VV" -> "Obscured sky (vertical visibility)"
            else -> cover
        }
        return if (baseFt != null) {
            "$label at ${String.format(Locale.US, "%,d", baseFt)} ft"
        } else {
            label
        }
    }

    private fun describeSkySummary(clouds: List<CloudLayer>): String {
        if (clouds.isEmpty()) return "clear skies"
        val top = clouds.maxByOrNull {
            when (it.coverCode) {
                "VV" -> 5
                "OVC" -> 4
                "BKN" -> 3
                "SCT" -> 2
                "FEW" -> 1
                else -> 0
            }
        } ?: return "clear skies"
        return when (top.coverCode) {
            "CLR", "SKC", "CAVOK", "NCD", "NSC" -> "clear skies"
            "FEW" -> "mostly clear skies with a few clouds"
            "SCT" -> "partly cloudy skies"
            "BKN" -> "mostly cloudy skies"
            "OVC" -> "overcast skies"
            "VV" -> "heavily obscured skies"
            else -> "variable cloud cover"
        }
    }

    private fun deriveFlightCategory(ceilingFt: Int?, visSm: Double?): FlightCategory {
        if (ceilingFt == null && visSm == null) return FlightCategory.VFR
        val c = ceilingFt ?: Int.MAX_VALUE
        val v = visSm ?: Double.MAX_VALUE
        return when {
            c < 500 || v < 1.0 -> FlightCategory.LIFR
            c < 1000 || v < 3.0 -> FlightCategory.IFR
            c <= 3000 || v <= 5.0 -> FlightCategory.MVFR
            else -> FlightCategory.VFR
        }
    }

    private fun computeRelativeHumidity(tempC: Double?, dewpC: Double?): Int? {
        if (tempC == null || dewpC == null) return null
        val a = 17.625
        val b = 243.04
        val rh = 100.0 * (exp((a * dewpC) / (b + dewpC)) / exp((a * tempC) / (b + tempC)))
        return rh.roundToInt().coerceIn(0, 100)
    }

    private fun parseWeatherCodes(wxString: String?): List<String> {
        if (wxString.isNullOrBlank()) return emptyList()
        return wxString.trim().split(Regex("\\s+")).mapNotNull { code ->
            if (code.isBlank()) null else decodeSingleWeatherCode(code)
        }
    }

    private fun isWeatherToken(token: String): Boolean {
        return Regex("^([+-]|VC)?(MI|PR|BC|DR|BL|SH|TS|FZ)?(DZ|RA|SN|SG|IC|PL|GR|GS|UP|BR|FG|FU|VA|DU|SA|HZ|PY|PO|SQ|FC|SS|DS)+$")
            .matches(token)
    }

    private fun decodeSingleWeatherCode(code: String): String {
        var remaining = code.uppercase()
        val pieces = mutableListOf<String>()
        when {
            remaining.startsWith("-") -> {
                pieces.add("light")
                remaining = remaining.drop(1)
            }
            remaining.startsWith("+") -> {
                pieces.add("heavy")
                remaining = remaining.drop(1)
            }
            remaining.startsWith("VC") -> {
                pieces.add("nearby")
                remaining = remaining.drop(2)
            }
        }

        val descriptors = mapOf(
            "MI" to "shallow",
            "PR" to "partial",
            "BC" to "patches of",
            "DR" to "low drifting",
            "BL" to "blowing",
            "SH" to "showers of",
            "TS" to "thunderstorms with",
            "FZ" to "freezing",
        )
        val phenomena = mapOf(
            "DZ" to "drizzle",
            "RA" to "rain",
            "SN" to "snow",
            "SG" to "snow grains",
            "IC" to "ice crystals",
            "PL" to "ice pellets",
            "GR" to "hail",
            "GS" to "small hail",
            "UP" to "precipitation",
            "BR" to "mist",
            "FG" to "fog",
            "FU" to "smoke",
            "VA" to "volcanic ash",
            "DU" to "dust",
            "SA" to "sand",
            "HZ" to "haze",
            "PY" to "spray",
            "PO" to "dust whirls",
            "SQ" to "squalls",
            "FC" to "funnel cloud",
            "SS" to "sandstorm",
            "DS" to "dust storm",
        )

        var matchedAny = false
        while (remaining.length >= 2) {
            val pair = remaining.take(2)
            when {
                pair in descriptors -> {
                    pieces.add(descriptors.getValue(pair))
                    remaining = remaining.drop(2)
                    matchedAny = true
                }
                pair in phenomena -> {
                    pieces.add(phenomena.getValue(pair))
                    remaining = remaining.drop(2)
                    matchedAny = true
                }
                else -> break
            }
        }

        if (!matchedAny) return code
        return pieces.joinToString(" ")
            .replace("showers of rain", "rain showers")
            .replace("showers of snow", "snow showers")
            .replace("thunderstorms with rain", "thunderstorms and rain")
            .trim()
            .removeSuffix("with")
            .removeSuffix("of")
            .trim()
    }

    private fun decodeSurfaceCode(code: String?): String? = when (code?.uppercase()?.trim()) {
        "ASP", "ASPH" -> "Asphalt"
        "CON", "CONC" -> "Concrete"
        "ASP/CON", "CON/ASP" -> "Asphalt & Concrete"
        "GRV", "GRAVEL" -> "Gravel"
        "GRS", "TURF", "GRASS" -> "Turf"
        "WTR", "WATER" -> "Water"
        null, "" -> null
        else -> code
    }
}
