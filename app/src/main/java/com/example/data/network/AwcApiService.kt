package com.example.data.network

import com.squareup.moshi.Json
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory
import retrofit2.http.GET
import retrofit2.http.Query
import java.util.concurrent.TimeUnit

data class AwcCloudDto(
    @Json(name = "cover") val cover: String? = null,
    @Json(name = "base") val base: Any? = null,
)

data class AwcMetarDto(
    @Json(name = "icaoId") val icaoId: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "obsTime") val obsTime: Any? = null,
    @Json(name = "reportTime") val reportTime: String? = null,
    @Json(name = "temp") val temp: Any? = null,
    @Json(name = "dewp") val dewp: Any? = null,
    @Json(name = "wdir") val wdir: Any? = null,
    @Json(name = "wspd") val wspd: Any? = null,
    @Json(name = "wgst") val wgst: Any? = null,
    @Json(name = "visib") val visib: Any? = null,
    @Json(name = "altim") val altim: Any? = null,
    @Json(name = "slp") val slp: Any? = null,
    @Json(name = "wxString") val wxString: String? = null,
    @Json(name = "fltCat") val fltCat: String? = null,
    @Json(name = "rawOb") val rawOb: String? = null,
    @Json(name = "lat") val lat: Any? = null,
    @Json(name = "lon") val lon: Any? = null,
    @Json(name = "elev") val elev: Any? = null,
    @Json(name = "clouds") val clouds: List<AwcCloudDto>? = null,
)

data class AwcTafForecastDto(
    @Json(name = "timeFrom") val timeFrom: Any? = null,
    @Json(name = "timeTo") val timeTo: Any? = null,
    @Json(name = "fcstChange") val fcstChange: String? = null,
    @Json(name = "probability") val probability: Any? = null,
    @Json(name = "wdir") val wdir: Any? = null,
    @Json(name = "wspd") val wspd: Any? = null,
    @Json(name = "wgst") val wgst: Any? = null,
    @Json(name = "visib") val visib: Any? = null,
    @Json(name = "wxString") val wxString: String? = null,
    @Json(name = "clouds") val clouds: List<AwcCloudDto>? = null,
)

data class AwcTafDto(
    @Json(name = "icaoId") val icaoId: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "issueTime") val issueTime: Any? = null,
    @Json(name = "validTimeFrom") val validTimeFrom: Any? = null,
    @Json(name = "validTimeTo") val validTimeTo: Any? = null,
    @Json(name = "rawTAF") val rawTaf: String? = null,
    @Json(name = "fcsts") val fcsts: List<AwcTafForecastDto>? = null,
)

data class AwcRunwayDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "dimension") val dimension: String? = null,
    @Json(name = "surface") val surface: String? = null,
)

data class AwcAirportDto(
    @Json(name = "id") val id: String? = null,
    @Json(name = "icaoId") val icaoId: String? = null,
    @Json(name = "iataId") val iataId: String? = null,
    @Json(name = "name") val name: String? = null,
    @Json(name = "state") val state: String? = null,
    @Json(name = "country") val country: String? = null,
    @Json(name = "lat") val lat: Any? = null,
    @Json(name = "lon") val lon: Any? = null,
    @Json(name = "elev") val elev: Any? = null,
    @Json(name = "freqs") val freqs: String? = null,
    @Json(name = "runways") val runways: List<AwcRunwayDto>? = null,
)

interface AwcApiService {
    @GET("metar")
    suspend fun getMetarsByIds(
        @Query("ids") ids: String,
        @Query("format") format: String = "json",
    ): Response<List<AwcMetarDto>>

    @GET("metar")
    suspend fun getMetarsByBbox(
        @Query("bbox") bbox: String,
        @Query("format") format: String = "json",
    ): Response<List<AwcMetarDto>>

    @GET("taf")
    suspend fun getTafsByIds(
        @Query("ids") ids: String,
        @Query("format") format: String = "json",
    ): Response<List<AwcTafDto>>

    @GET("airport")
    suspend fun getAirportsByIds(
        @Query("ids") ids: String,
        @Query("format") format: String = "json",
    ): Response<List<AwcAirportDto>>

    companion object {
        private const val BASE_URL = "https://aviationweather.gov/api/data/"

        fun createMoshi(): Moshi = Moshi.Builder()
            .addLast(KotlinJsonAdapterFactory())
            .build()

        fun create(moshi: Moshi = createMoshi()): AwcApiService {
            val userAgentInterceptor = Interceptor { chain ->
                val request = chain.request().newBuilder()
                    .header("User-Agent", "SkyDeckAndroid/1.0 (Aviation Weather Enthusiast App)")
                    .header("Accept", "application/json")
                    .build()
                chain.proceed(request)
            }

            val client = OkHttpClient.Builder()
                .addInterceptor(userAgentInterceptor)
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(15, TimeUnit.SECONDS)
                .build()

            return Retrofit.Builder()
                .baseUrl(BASE_URL)
                .client(client)
                .addConverterFactory(MoshiConverterFactory.create(moshi))
                .build()
                .create(AwcApiService::class.java)
        }
    }
}

fun Any?.toDoubleSafe(): Double? = when (this) {
    is Number -> this.toDouble()
    is String -> this.trim().removeSuffix("+").toDoubleOrNull()
    else -> null
}

fun Any?.toIntSafe(): Int? = when (this) {
    is Number -> this.toInt()
    is String -> this.trim().toDoubleOrNull()?.toInt()
    else -> null
}

fun Any?.toLongSafe(): Long? = when (this) {
    is Number -> this.toLong()
    is String -> this.trim().toDoubleOrNull()?.toLong()
    else -> null
}

fun Any?.toStringSafe(): String? = when (this) {
    null -> null
    is String -> this.trim().takeIf { it.isNotEmpty() }
    is Double -> if (this % 1.0 == 0.0) this.toLong().toString() else this.toString()
    else -> this.toString().trim().takeIf { it.isNotEmpty() }
}
