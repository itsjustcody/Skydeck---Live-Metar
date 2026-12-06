package com.example.model

enum class FlightCategory(
    val code: String,
    val title: String,
    val enthusiastSummary: String,
) {
    VFR(
        code = "VFR",
        title = "Visual Flight Rules",
        enthusiastSummary = "Great conditions for clear visual flying",
    ),
    MVFR(
        code = "MVFR",
        title = "Marginal VFR",
        enthusiastSummary = "Flyable visually, though lower clouds or hazy visibility are present",
    ),
    IFR(
        code = "IFR",
        title = "Instrument Flight Rules",
        enthusiastSummary = "Low cloud ceilings or reduced visibility requiring instrument navigation",
    ),
    LIFR(
        code = "LIFR",
        title = "Low IFR",
        enthusiastSummary = "Very low ceilings or dense fog — instrument-only conditions",
    ),
    UNKNOWN(
        code = "N/A",
        title = "Category Pending",
        enthusiastSummary = "Flight category could not be determined from this report",
    );

    companion object {
        fun fromCode(raw: String?): FlightCategory = when (raw?.trim()?.uppercase()) {
            "VFR" -> VFR
            "MVFR" -> MVFR
            "IFR" -> IFR
            "LIFR" -> LIFR
            else -> UNKNOWN
        }
    }
}

enum class TempUnit(val label: String, val symbol: String) {
    FAHRENHEIT("Fahrenheit (°F)", "°F"),
    CELSIUS("Celsius (°C)", "°C"),
}

enum class WindUnit(val label: String, val shortLabel: String) {
    KNOTS("Knots (kt)", "kt"),
    MPH("Miles/hr (mph)", "mph"),
    KMH("Kilometers/hr (km/h)", "km/h"),
}

enum class PressureUnit(val label: String, val shortLabel: String) {
    INHG("Inches Hg (inHg)", "inHg"),
    HPA("Hectopascals (hPa)", "hPa"),
}

enum class VoiceStyle(val label: String) {
    PLAIN_ENGLISH("Plain English"),
    COCKPIT_ATIS("Cockpit ATIS"),
}

data class UserPreferences(
    val tempUnit: TempUnit = TempUnit.FAHRENHEIT,
    val windUnit: WindUnit = WindUnit.KNOTS,
    val pressureUnit: PressureUnit = PressureUnit.INHG,
    val voiceStyle: VoiceStyle = VoiceStyle.PLAIN_ENGLISH,
    val speechRate: Float = 1.0f,
    val lastSelectedIcao: String? = null,
)

data class CloudLayer(
    val coverCode: String,
    val baseFeetAgl: Int?,
    val plainLabel: String,
)

enum class TokenCategory(val label: String) {
    STATION("Station"),
    TIME("Observation Time"),
    WIND("Wind"),
    VISIBILITY("Visibility"),
    WEATHER("Weather"),
    CLOUDS("Sky / Clouds"),
    TEMP_DEW("Temp / Dew Point"),
    ALTIMETER("Barometer"),
    REMARKS("Remarks"),
    OTHER("Report Flag"),
}

data class MetarToken(
    val rawText: String,
    val category: TokenCategory,
    val shortLabel: String,
    val plainEnglishExplanation: String,
)

data class DecodedRemark(
    val code: String,
    val explanation: String,
)

data class DecodedMetar(
    val icaoId: String,
    val stationName: String,
    val lat: Double?,
    val lon: Double?,
    val elevationFt: Int?,
    val rawOb: String,
    val observationEpochSec: Long?,
    val flightCategory: FlightCategory,
    val windDirDeg: Int?,
    val isWindVariable: Boolean,
    val windSpeedKt: Int?,
    val windGustKt: Int?,
    val windVarFromDeg: Int?,
    val windVarToDeg: Int?,
    val visibilityRaw: String?,
    val visibilitySm: Double?,
    val tempC: Double?,
    val dewpointC: Double?,
    val relativeHumidityPct: Int?,
    val altimeterInHg: Double?,
    val altimeterHpa: Double?,
    val weatherPhenomena: List<String>,
    val clouds: List<CloudLayer>,
    val ceilingFtAgl: Int?,
    val tokens: List<MetarToken>,
    val decodedRemarks: List<DecodedRemark>,
    val isFromCache: Boolean = false,
    val fetchedAtMillis: Long = System.currentTimeMillis(),
)

data class TafPeriod(
    val changeType: String,
    val changeTitle: String,
    val startEpochSec: Long?,
    val endEpochSec: Long?,
    val probability: Int?,
    val windDirDeg: Int?,
    val isWindVariable: Boolean,
    val windSpeedKt: Int?,
    val windGustKt: Int?,
    val visibilityRaw: String?,
    val visibilitySm: Double?,
    val weatherPhenomena: List<String>,
    val clouds: List<CloudLayer>,
    val flightCategory: FlightCategory,
)

data class DecodedTaf(
    val icaoId: String,
    val rawTaf: String,
    val issueEpochSec: Long?,
    val validFromEpochSec: Long?,
    val validToEpochSec: Long?,
    val periods: List<TafPeriod>,
)

data class RunwayEnd(
    val id: String,
    val pairId: String,
    val headingDeg: Int,
    val lengthFt: Int?,
    val widthFt: Int?,
    val surface: String?,
)

data class AirportInfo(
    val icaoId: String,
    val iataId: String?,
    val name: String,
    val state: String?,
    val country: String?,
    val lat: Double?,
    val lon: Double?,
    val elevationFt: Int?,
    val freqs: String?,
    val runwayEnds: List<RunwayEnd>,
)

data class CrosswindResult(
    val runwayHeadingDeg: Int,
    val headwindKt: Double,
    val crosswindKt: Double,
    val crosswindFromRight: Boolean,
    val gustHeadwindKt: Double?,
    val gustCrosswindKt: Double?,
    val isCalm: Boolean,
    val isVariable: Boolean,
)

data class NearbyStationSummary(
    val icaoId: String,
    val name: String,
    val distanceNm: Double,
    val flightCategory: FlightCategory,
    val tempC: Double?,
    val windDirDeg: Int?,
    val isWindVariable: Boolean,
    val windSpeedKt: Int?,
    val windGustKt: Int?,
    val rawOb: String,
    val lat: Double = 0.0,
    val lon: Double = 0.0,
)

enum class VoiceSource {
    NONE,
    METAR,
    TAF,
}

data class VoicePlaybackState(
    val isReady: Boolean = false,
    val isSpeaking: Boolean = false,
    val activeSource: VoiceSource = VoiceSource.NONE,
    val errorMessage: String? = null,
)

data class GeoPoint(
    val lat: Double,
    val lon: Double,
)

data class MapRunwayGeometry(
    val ref: String,
    val points: List<GeoPoint>,
    val headingDeg: Int,
    val lengthFt: Int?,
    val widthFt: Int?,
    val surface: String?,
    val isEstimated: Boolean = false,
)

enum class MapLayerMode(val id: String, val label: String) {
    SATELLITE("satellite", "Satellite"),
    DARK("dark", "Dark Map"),
    DIAGRAM("diagram", "Diagram"),
}

