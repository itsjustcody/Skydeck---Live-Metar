package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Radar
import androidx.compose.material.icons.filled.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.StationEntity
import com.example.domain.WeatherFormatters
import com.example.model.FlightCategory
import com.example.model.NearbyStationSummary
import com.example.model.UserPreferences
import com.example.ui.DeckUiState
import com.example.ui.components.CockpitGlassCard
import com.example.ui.components.FlightCategoryPill
import com.example.ui.components.SectionHeaderLabel
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.SlateMuted
import java.util.Locale

@Composable
fun StationsScreen(
    uiState: DeckUiState,
    favorites: List<StationEntity>,
    recents: List<StationEntity>,
    preferences: UserPreferences,
    onSelectStation: (String) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onScanNearby: () -> Unit,
    onLocationDenied: () -> Unit,
) {
    val context = LocalContext.current
    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            onScanNearby()
        } else {
            onLocationDenied()
        }
    }

    fun triggerNearbyScan() {
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.ACCESS_COARSE_LOCATION,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            onScanNearby()
        } else {
            locationPermissionLauncher.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("stations_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // Nearby Airports Radar Section
        item(key = "nearby_header_card") {
            CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeaderLabel(
                    title = stringResource(R.string.stations_nearby_title),
                    icon = Icons.Filled.Radar,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = stringResource(R.string.stations_location_rationale),
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateMuted,
                )
                Spacer(modifier = Modifier.height(12.dp))
                Button(
                    onClick = { triggerNearbyScan() },
                    enabled = !uiState.isScanningNearby,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AvionicsCyan,
                        contentColor = ObsidianCanvas,
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .testTag("scan_nearby_button"),
                ) {
                    if (uiState.isScanningNearby) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(18.dp),
                            strokeWidth = 2.dp,
                            color = ObsidianCanvas,
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Text(
                            text = "Scanning nearby METAR stations...",
                            style = MaterialTheme.typography.titleMedium,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.MyLocation,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = stringResource(R.string.stations_find_nearby),
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }
                }

                if (uiState.nearbyError != null) {
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = uiState.nearbyError,
                        style = MaterialTheme.typography.bodySmall,
                        color = CockpitAmber,
                    )
                }
            }
        }

        if (uiState.nearbyStations.isNotEmpty()) {
            items(
                items = uiState.nearbyStations,
                key = { "nearby_${it.icaoId}" },
            ) { nearby ->
                NearbyStationCard(
                    station = nearby,
                    preferences = preferences,
                    onClick = { onSelectStation(nearby.icaoId) },
                )
            }
        }

        // Pinned Favorites
        item(key = "favorites_header") {
            SectionHeaderLabel(
                title = stringResource(R.string.stations_favorites_title),
                icon = Icons.Filled.Star,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (favorites.isEmpty()) {
            item(key = "favorites_empty") {
                CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = stringResource(R.string.stations_empty_favorites),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted,
                    )
                }
            }
        } else {
            items(
                items = favorites,
                key = { "fav_${it.icaoId}" },
            ) { station ->
                SavedStationCard(
                    station = station,
                    preferences = preferences,
                    isFavoriteRow = true,
                    onClick = { onSelectStation(station.icaoId) },
                    onDismiss = { onRemoveFavorite(station.icaoId) },
                )
            }
        }

        // Recent Searches
        item(key = "recents_header") {
            SectionHeaderLabel(
                title = stringResource(R.string.stations_recent_title),
                icon = Icons.Filled.History,
                modifier = Modifier.padding(top = 4.dp),
            )
        }

        if (recents.isEmpty()) {
            item(key = "recents_empty") {
                CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = "Your recently checked airports will appear here with offline-cached flight categories.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted,
                    )
                }
            }
        } else {
            items(
                items = recents,
                key = { "recent_${it.icaoId}" },
            ) { station ->
                SavedStationCard(
                    station = station,
                    preferences = preferences,
                    isFavoriteRow = false,
                    onClick = { onSelectStation(station.icaoId) },
                    onDismiss = { onRemoveRecent(station.icaoId) },
                )
            }
        }

        item(key = "stations_bottom_space") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun NearbyStationCard(
    station: NearbyStationSummary,
    preferences: UserPreferences,
    onClick: () -> Unit,
) {
    CockpitGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("nearby_station_${station.icaoId}"),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = station.icaoId,
                        style = MaterialTheme.typography.titleLarge,
                        color = AvionicsCyan,
                    )
                    FlightCategoryPill(category = station.flightCategory, compact = true)
                }
                Text(
                    text = station.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "${String.format(Locale.US, "%.1f", station.distanceNm)} nm · ${
                        WeatherFormatters.formatWindSummary(
                            station.windDirDeg,
                            station.isWindVariable,
                            station.windSpeedKt,
                            station.windGustKt,
                            preferences.windUnit,
                        )
                    }",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted,
                )
            }
            Text(
                text = WeatherFormatters.formatTemp(station.tempC, preferences.tempUnit),
                style = MaterialTheme.typography.headlineMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun SavedStationCard(
    station: StationEntity,
    preferences: UserPreferences,
    isFavoriteRow: Boolean,
    onClick: () -> Unit,
    onDismiss: () -> Unit,
) {
    val category = FlightCategory.fromCode(station.flightCategory)
    CockpitGlassCard(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("${if (isFavoriteRow) "favorite" else "recent"}_station_${station.icaoId}"),
        onClick = onClick,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = station.icaoId,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlightCategoryPill(category = category, compact = true)
                }
                Text(
                    text = station.stationName,
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(4.dp))
                val tempText = WeatherFormatters.formatTemp(station.tempC, preferences.tempUnit)
                val windText = WeatherFormatters.formatWindSummary(
                    station.windDirDeg,
                    station.isWindVariable,
                    station.windSpeedKt,
                    station.windGustKt,
                    preferences.windUnit,
                )
                Text(
                    text = "$tempText · $windText",
                    style = MaterialTheme.typography.labelSmall,
                    color = AvionicsCyan,
                )
            }

            IconButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("remove_${if (isFavoriteRow) "fav" else "recent"}_${station.icaoId}"),
            ) {
                Icon(
                    imageVector = if (isFavoriteRow) Icons.Filled.Star else Icons.Filled.Close,
                    contentDescription = if (isFavoriteRow) {
                        "Unpin ${station.icaoId} from favorites"
                    } else {
                        "Remove ${station.icaoId} from recent history"
                    },
                    tint = if (isFavoriteRow) CockpitAmber else SlateMuted,
                )
            }
        }
    }
}
