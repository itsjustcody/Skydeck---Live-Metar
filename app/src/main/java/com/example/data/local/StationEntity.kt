package com.example.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "stations")
data class StationEntity(
    @PrimaryKey val icaoId: String,
    val stationName: String,
    val isFavorite: Boolean = false,
    val lastViewedAt: Long = 0L,
    val lat: Double? = null,
    val lon: Double? = null,
    val elevationFt: Int? = null,
    val rawMetar: String? = null,
    val flightCategory: String? = null,
    val tempC: Double? = null,
    val dewpointC: Double? = null,
    val windDirDeg: Int? = null,
    val isWindVariable: Boolean = false,
    val windSpeedKt: Int? = null,
    val windGustKt: Int? = null,
    val visibilityRaw: String? = null,
    val altimeterInHg: Double? = null,
    val obsEpochSec: Long? = null,
    val metarJson: String? = null,
    val tafJson: String? = null,
    val airportJson: String? = null,
    val fetchedAtMillis: Long = 0L,
)
