package com.example.data.network

import com.example.model.AirportInfo
import com.example.model.GeoPoint
import com.example.model.MapRunwayGeometry
import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

data class OverpassElementDto(
    @Json(name = "type") val type: String? = null,
    @Json(name = "id") val id: Long? = null,
    @Json(name = "lat") val lat: Double? = null,
    @Json(name = "lon") val lon: Double? = null,
    @Json(name = "nodes") val nodes: List<Long>? = null,
    @Json(name = "tags") val tags: Map<String, String>? = null,
)

data class OverpassResponseDto(
    @Json(name = "elements") val elements: List<OverpassElementDto>? = null,
)

class RunwayGeometryFetcher(moshi: Moshi) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(7, TimeUnit.SECONDS)
        .build()

    private val adapter = moshi.adapter(OverpassResponseDto::class.java)
    private val cache = ConcurrentHashMap<String, List<MapRunwayGeometry>>()

    suspend fun fetchRunwayGeometries(
        icaoId: String,
        lat: Double,
        lon: Double,
        airportInfo: AirportInfo?,
    ): List<MapRunwayGeometry> {
        val key = icaoId.uppercase()
        cache[key]?.let { return it }

        val osmRunways = withContext(Dispatchers.IO) {
            queryOverpassRunways(lat, lon, airportInfo)
        }

        val resolved = if (osmRunways.isNotEmpty()) {
            osmRunways
        } else {
            buildFallbackRunways(lat, lon, airportInfo)
        }

        if (resolved.isNotEmpty()) {
            cache[key] = resolved
        }
        return resolved
    }

    private fun queryOverpassRunways(
        lat: Double,
        lon: Double,
        airportInfo: AirportInfo?,
    ): List<MapRunwayGeometry> {
        val query = String.format(
            Locale.US,
            "[out:json][timeout:6];(way[\"aeroway\"=\"runway\"](around:4500,%.5f,%.5f););out body;>;out skel qt;",
            lat,
            lon,
        )

        val request = Request.Builder()
            .url("https://overpass-api.de/api/interpreter")
            .header("User-Agent", "SkyDeckAndroid/1.0 (Aviation Weather Enthusiast App)")
            .post(FormBody.Builder().add("data", query).build())
            .build()

        return try {
            client.newCall(request).execute().use { response ->
                if (!response.isSuccessful) return emptyList()
                val body = response.body?.string().orEmpty()
                if (body.isBlank()) return emptyList()
                val parsed = adapter.fromJson(body) ?: return emptyList()
                parseOverpassElements(parsed.elements.orEmpty(), airportInfo)
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun parseOverpassElements(
        elements: List<OverpassElementDto>,
        airportInfo: AirportInfo?,
    ): List<MapRunwayGeometry> {
        val nodeMap = HashMap<Long, GeoPoint>()
        elements.forEach { el ->
            if (el.type == "node" && el.id != null && el.lat != null && el.lon != null) {
                nodeMap[el.id] = GeoPoint(el.lat, el.lon)
            }
        }

        val awcByPair = airportInfo?.runwayEnds
            .orEmpty()
            .associateBy { it.pairId.uppercase() }

        val result = mutableListOf<MapRunwayGeometry>()
        elements.forEach { el ->
            if (el.type != "way") return@forEach
            val pts = el.nodes.orEmpty().mapNotNull { nodeMap[it] }
            if (pts.size < 2) return@forEach

            val tags = el.tags.orEmpty()
            val ref = tags["ref"]?.trim()?.uppercase().orEmpty()
            val bearing = computeBearingDeg(pts.first(), pts.last())
            val resolvedRef = ref.ifBlank {
                val end1 = ((bearing + 5) / 10).let { if (it <= 0) 36 else it.coerceIn(1, 36) }
                val end2 = ((end1 + 17) % 36) + 1
                "${end1.toString().padStart(2, '0')}/${end2.toString().padStart(2, '0')}"
            }

            val awcMatch = awcByPair[resolvedRef]
                ?: airportInfo?.runwayEnds?.firstOrNull { end ->
                    resolvedRef.split("/").any { it.equals(end.id, ignoreCase = true) }
                }

            val osmLengthFt = parseOsmMetersToFeet(tags["length"])
            val osmWidthFt = parseOsmMetersToFeet(tags["width"])
            val surface = awcMatch?.surface ?: tags["surface"]?.replaceFirstChar { it.uppercase() }

            // Ensure geometry points are ordered to match the first runway number in `ref`
            val orderedPoints = orientPointsToRef(resolvedRef, pts)

            result.add(
                MapRunwayGeometry(
                    ref = resolvedRef,
                    points = orderedPoints,
                    headingDeg = computeBearingDeg(orderedPoints.first(), orderedPoints.last()),
                    lengthFt = awcMatch?.lengthFt ?: osmLengthFt ?: estimatePolylineFeet(orderedPoints),
                    widthFt = awcMatch?.widthFt ?: osmWidthFt ?: 150,
                    surface = surface,
                    isEstimated = false,
                ),
            )
        }

        return result.distinctBy { it.ref to it.points.first().lat.roundToInt() }
    }

    fun buildFallbackRunways(
        lat: Double,
        lon: Double,
        airportInfo: AirportInfo?,
    ): List<MapRunwayGeometry> {
        val pairs = airportInfo?.runwayEnds
            .orEmpty()
            .groupBy { it.pairId }
            .values
            .map { it.first() }

        if (pairs.isEmpty()) return emptyList()

        val cosLat = cos(Math.toRadians(lat)).coerceAtLeast(0.1)
        val metersPerDegLat = 111_320.0
        val metersPerDegLon = 111_320.0 * cosLat

        return pairs.mapIndexed { idx, rwy ->
            val halfLenMeters = ((rwy.lengthFt ?: 7000) * 0.3048) / 2.0
            val headingRad = Math.toRadians(rwy.headingDeg.toDouble())
            val perpRad = headingRad + Math.PI / 2.0
            // Slight perpendicular offset so parallel runways don't overlap in schematic fallback
            val offsetMeters = (idx - (pairs.size - 1) / 2.0) * 260.0

            val centerLat = lat + (offsetMeters * cos(perpRad)) / metersPerDegLat
            val centerLon = lon + (offsetMeters * sin(perpRad)) / metersPerDegLon

            val dLat = (halfLenMeters * cos(headingRad)) / metersPerDegLat
            val dLon = (halfLenMeters * sin(headingRad)) / metersPerDegLon

            val startPt = GeoPoint(centerLat - dLat, centerLon - dLon)
            val endPt = GeoPoint(centerLat + dLat, centerLon + dLon)

            MapRunwayGeometry(
                ref = rwy.pairId,
                points = listOf(startPt, endPt),
                headingDeg = rwy.headingDeg,
                lengthFt = rwy.lengthFt,
                widthFt = rwy.widthFt ?: 150,
                surface = rwy.surface,
                isEstimated = true,
            )
        }
    }

    private fun orientPointsToRef(ref: String, points: List<GeoPoint>): List<GeoPoint> {
        val firstNum = ref.substringBefore("/").takeWhile { it.isDigit() }.toIntOrNull() ?: return points
        val targetHeading = firstNum * 10
        val forwardBearing = computeBearingDeg(points.first(), points.last())
        val diff = kotlin.math.abs(((forwardBearing - targetHeading + 540) % 360) - 180)
        return if (diff > 90) points.reversed() else points
    }

    private fun computeBearingDeg(from: GeoPoint, to: GeoPoint): Int {
        val lat1 = Math.toRadians(from.lat)
        val lat2 = Math.toRadians(to.lat)
        val dLon = Math.toRadians(to.lon - from.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        val brng = (Math.toDegrees(atan2(y, x)) + 360.0) % 360.0
        return brng.roundToInt().let { if (it == 0) 360 else it }
    }

    private fun estimatePolylineFeet(points: List<GeoPoint>): Int {
        var totalMeters = 0.0
        for (i in 0 until points.lastIndex) {
            val a = points[i]
            val b = points[i + 1]
            val dLat = (b.lat - a.lat) * 111_320.0
            val dLon = (b.lon - a.lon) * 111_320.0 * cos(Math.toRadians((a.lat + b.lat) / 2.0))
            totalMeters += kotlin.math.sqrt(dLat * dLat + dLon * dLon)
        }
        return (totalMeters * 3.28084).roundToInt().takeIf { it > 200 } ?: 6000
    }

    private fun parseOsmMetersToFeet(raw: String?): Int? {
        if (raw.isNullOrBlank()) return null
        val cleaned = raw.trim().lowercase()
        val num = Regex("[0-9]+(\\.[0-9]+)?").find(cleaned)?.value?.toDoubleOrNull() ?: return null
        return if (cleaned.contains("ft") || cleaned.contains("'")) {
            num.roundToInt()
        } else {
            (num * 3.28084).roundToInt()
        }
    }
}
