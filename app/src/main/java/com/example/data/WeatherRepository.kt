package com.example.data

import com.example.data.local.StationDao
import com.example.data.local.StationEntity
import com.example.data.network.AwcAirportDto
import com.example.data.network.AwcApiService
import com.example.data.network.AwcMetarDto
import com.example.data.network.AwcTafDto
import com.example.data.network.toDoubleSafe
import com.example.domain.MetarDecoderEngine
import com.example.domain.WeatherFormatters
import com.example.model.AirportInfo
import com.example.model.DecodedMetar
import com.example.model.DecodedTaf
import com.example.model.NearbyStationSummary
import com.squareup.moshi.Moshi
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import java.util.Locale

data class StationDeckBundle(
    val metar: DecodedMetar,
    val taf: DecodedTaf?,
    val airport: AirportInfo?,
)

sealed class FetchResult<out T> {
    data class Success<T>(val data: T) : FetchResult<T>()
    data class Failure(val message: String, val cachedFallback: StationDeckBundle? = null) : FetchResult<Nothing>()
}

class WeatherRepository(
    private val api: AwcApiService,
    private val stationDao: StationDao,
    private val moshi: Moshi,
) {
    private val metarAdapter = moshi.adapter(AwcMetarDto::class.java)
    private val tafAdapter = moshi.adapter(AwcTafDto::class.java)
    private val airportAdapter = moshi.adapter(AwcAirportDto::class.java)

    val favorites: Flow<List<StationEntity>> = stationDao.observeFavorites()
    val recents: Flow<List<StationEntity>> = stationDao.observeRecents()

    fun observeIsFavorite(icaoId: String): Flow<Boolean?> =
        stationDao.observeIsFavorite(icaoId.uppercase())

    suspend fun getCachedBundle(icaoId: String): StationDeckBundle? {
        val entity = stationDao.getStation(icaoId.uppercase()) ?: return null
        return decodeBundleFromEntity(entity)
    }

    suspend fun fetchStationDeck(rawQuery: String): FetchResult<StationDeckBundle> {
        val cleaned = rawQuery.trim().uppercase().filter { it.isLetterOrDigit() }
        if (cleaned.length < 3 || cleaned.length > 4) {
            return FetchResult.Failure("Enter a valid 3- or 4-character airport code (e.g., KSEA, JFK, EGLL).")
        }

        val candidates = if (cleaned.length == 3) {
            listOf("K$cleaned", cleaned)
        } else {
            listOf(cleaned)
        }

        var lastNetworkError: String? = null

        for (candidate in candidates) {
            try {
                val bundle = coroutineScope {
                    val metarDeferred = async { safeCall { api.getMetarsByIds(candidate) } }
                    val tafDeferred = async { safeCall { api.getTafsByIds(candidate) } }
                    val airportDeferred = async { safeCall { api.getAirportsByIds(candidate) } }

                    val metarList = metarDeferred.await()
                    val metarDto = metarList.firstOrNull() ?: return@coroutineScope null
                    val tafDto = tafDeferred.await().firstOrNull()
                    val airportDto = airportDeferred.await().firstOrNull()

                    val airportInfo = airportDto?.let { MetarDecoderEngine.decodeAirport(it) }
                    val now = System.currentTimeMillis()
                    val decodedMetar = MetarDecoderEngine.decodeMetar(
                        dto = metarDto,
                        airportNameOverride = airportInfo?.name,
                        isFromCache = false,
                        fetchedAtMillis = now,
                    )
                    val decodedTaf = tafDto?.let { MetarDecoderEngine.decodeTaf(it) }

                    persistStation(
                        icaoId = decodedMetar.icaoId,
                        metar = decodedMetar,
                        metarDto = metarDto,
                        tafDto = tafDto,
                        airportDto = airportDto,
                        now = now,
                    )

                    StationDeckBundle(
                        metar = decodedMetar,
                        taf = decodedTaf,
                        airport = airportInfo,
                    )
                }
                if (bundle != null) {
                    return FetchResult.Success(bundle)
                }
            } catch (e: Exception) {
                lastNetworkError = e.localizedMessage ?: "Network error contacting Aviation Weather Center."
            }
        }

        // Offline / cache fallback if station was previously cached
        for (candidate in candidates) {
            val cached = getCachedBundle(candidate)
            if (cached != null) {
                return FetchResult.Failure(
                    message = "Unable to reach NOAA/FAA servers. Showing last cached report.",
                    cachedFallback = cached,
                )
            }
        }

        return FetchResult.Failure(
            message = if (lastNetworkError != null) {
                "Couldn't fetch live weather ($lastNetworkError). Check your connection and retry."
            } else {
                "No live METAR station found for \"$cleaned\". Try a 4-letter ICAO code like KSEA, KJFK, or EGLL."
            },
        )
    }

    suspend fun fetchNearbyStations(lat: Double, lon: Double): FetchResult<List<NearbyStationSummary>> {
        return try {
            var dtos = queryBbox(lat, lon, delta = 0.85)
            if (dtos.size < 3) {
                dtos = queryBbox(lat, lon, delta = 1.8)
            }

            val summaries = dtos
                .filter { !it.icaoId.isNullOrBlank() }
                .groupBy { it.icaoId!!.uppercase() }
                .values
                .map { group -> group.first() }
                .mapNotNull { dto ->
                    val sLat = dto.lat.toDoubleSafe() ?: return@mapNotNull null
                    val sLon = dto.lon.toDoubleSafe() ?: return@mapNotNull null
                    val decoded = MetarDecoderEngine.decodeMetar(dto)
                    val distance = WeatherFormatters.haversineNm(lat, lon, sLat, sLon)
                    NearbyStationSummary(
                        icaoId = decoded.icaoId,
                        name = decoded.stationName,
                        distanceNm = distance,
                        flightCategory = decoded.flightCategory,
                        tempC = decoded.tempC,
                        windDirDeg = decoded.windDirDeg,
                        isWindVariable = decoded.isWindVariable,
                        windSpeedKt = decoded.windSpeedKt,
                        windGustKt = decoded.windGustKt,
                        rawOb = decoded.rawOb,
                        lat = sLat,
                        lon = sLon,
                    )
                }
                .sortedBy { it.distanceNm }
                .take(12)

            if (summaries.isEmpty()) {
                FetchResult.Failure("No active METAR reporting stations found nearby.")
            } else {
                FetchResult.Success(summaries)
            }
        } catch (e: Exception) {
            FetchResult.Failure("Unable to scan nearby airports right now. Check internet connectivity.")
        }
    }

    suspend fun toggleFavorite(metar: DecodedMetar) {
        val icao = metar.icaoId.uppercase()
        val existing = stationDao.getStation(icao)
        if (existing != null) {
            stationDao.updateFavorite(icao, !existing.isFavorite)
            stationDao.pruneUnused()
        } else {
            stationDao.upsertStation(
                StationEntity(
                    icaoId = icao,
                    stationName = metar.stationName,
                    isFavorite = true,
                    lastViewedAt = System.currentTimeMillis(),
                    lat = metar.lat,
                    lon = metar.lon,
                    elevationFt = metar.elevationFt,
                    rawMetar = metar.rawOb,
                    flightCategory = metar.flightCategory.code,
                    tempC = metar.tempC,
                    dewpointC = metar.dewpointC,
                    windDirDeg = metar.windDirDeg,
                    isWindVariable = metar.isWindVariable,
                    windSpeedKt = metar.windSpeedKt,
                    windGustKt = metar.windGustKt,
                    visibilityRaw = metar.visibilityRaw,
                    altimeterInHg = metar.altimeterInHg,
                    obsEpochSec = metar.observationEpochSec,
                    fetchedAtMillis = metar.fetchedAtMillis,
                ),
            )
        }
    }

    suspend fun removeFavorite(icaoId: String) {
        stationDao.updateFavorite(icaoId.uppercase(), false)
        stationDao.pruneUnused()
    }

    suspend fun removeRecent(icaoId: String) {
        stationDao.clearFromRecent(icaoId.uppercase())
        stationDao.pruneUnused()
    }

    private suspend fun queryBbox(lat: Double, lon: Double, delta: Double): List<AwcMetarDto> {
        val minLat = (lat - delta).coerceIn(-89.0, 89.0)
        val maxLat = (lat + delta).coerceIn(-89.0, 89.0)
        val minLon = (lon - delta).coerceIn(-179.9, 179.9)
        val maxLon = (lon + delta).coerceIn(-179.9, 179.9)
        val bbox = String.format(Locale.US, "%.3f,%.3f,%.3f,%.3f", minLat, minLon, maxLat, maxLon)
        return safeCall { api.getMetarsByBbox(bbox) }
    }

    private suspend fun <T> safeCall(block: suspend () -> retrofit2.Response<List<T>>): List<T> {
        val response = block()
        if (response.code() == 204 || !response.isSuccessful) {
            return emptyList()
        }
        return response.body().orEmpty()
    }

    private suspend fun persistStation(
        icaoId: String,
        metar: DecodedMetar,
        metarDto: AwcMetarDto,
        tafDto: AwcTafDto?,
        airportDto: AwcAirportDto?,
        now: Long,
    ) {
        val existing = stationDao.getStation(icaoId)
        val entity = StationEntity(
            icaoId = icaoId,
            stationName = metar.stationName,
            isFavorite = existing?.isFavorite ?: false,
            lastViewedAt = now,
            lat = metar.lat,
            lon = metar.lon,
            elevationFt = metar.elevationFt,
            rawMetar = metar.rawOb,
            flightCategory = metar.flightCategory.code,
            tempC = metar.tempC,
            dewpointC = metar.dewpointC,
            windDirDeg = metar.windDirDeg,
            isWindVariable = metar.isWindVariable,
            windSpeedKt = metar.windSpeedKt,
            windGustKt = metar.windGustKt,
            visibilityRaw = metar.visibilityRaw,
            altimeterInHg = metar.altimeterInHg,
            obsEpochSec = metar.observationEpochSec,
            metarJson = runCatching { metarAdapter.toJson(metarDto) }.getOrNull(),
            tafJson = tafDto?.let { runCatching { tafAdapter.toJson(it) }.getOrNull() },
            airportJson = airportDto?.let { runCatching { airportAdapter.toJson(it) }.getOrNull() },
            fetchedAtMillis = now,
        )
        stationDao.upsertStation(entity)
    }

    private fun decodeBundleFromEntity(entity: StationEntity): StationDeckBundle? {
        val metarDto = entity.metarJson?.let { runCatching { metarAdapter.fromJson(it) }.getOrNull() }
            ?: return null
        val tafDto = entity.tafJson?.let { runCatching { tafAdapter.fromJson(it) }.getOrNull() }
        val airportDto = entity.airportJson?.let { runCatching { airportAdapter.fromJson(it) }.getOrNull() }
        val airportInfo = airportDto?.let { MetarDecoderEngine.decodeAirport(it) }
        val decodedMetar = MetarDecoderEngine.decodeMetar(
            dto = metarDto,
            airportNameOverride = airportInfo?.name ?: entity.stationName,
            isFromCache = true,
            fetchedAtMillis = entity.fetchedAtMillis,
        )
        val decodedTaf = tafDto?.let { MetarDecoderEngine.decodeTaf(it) }
        return StationDeckBundle(decodedMetar, decodedTaf, airportInfo)
    }
}
