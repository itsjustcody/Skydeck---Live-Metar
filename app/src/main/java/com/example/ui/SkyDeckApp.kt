package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Cloud
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.R
import com.example.ui.components.IcaoSearchBar
import com.example.ui.components.VoiceEqualizerBars
import com.example.ui.screens.BriefingScreen
import com.example.ui.screens.ForecastScreen
import com.example.ui.screens.MapScreen
import com.example.ui.screens.SettingsSheet
import com.example.ui.screens.StationsScreen
import com.example.ui.screens.WindScreen
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.AvionicsCyanContainer
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.MidnightGlass
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.SlateMuted

enum class SkyDeckTab(
    val routeId: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    BRIEFING("briefing", R.string.nav_briefing, Icons.Filled.Cloud, Icons.Outlined.Cloud),
    MAP("map", R.string.nav_map, Icons.Filled.Map, Icons.Outlined.Map),
    WIND("wind", R.string.nav_wind, Icons.Filled.Explore, Icons.Outlined.Explore),
    FORECAST("forecast", R.string.nav_forecast, Icons.Filled.Schedule, Icons.Outlined.Schedule),
    STATIONS("stations", R.string.nav_stations, Icons.Filled.LocationOn, Icons.Outlined.LocationOn),
}

@Composable
fun SkyDeckApp(
    viewModel: WeatherDeckViewModel = viewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val preferences by viewModel.preferences.collectAsStateWithLifecycle()
    val favorites by viewModel.favorites.collectAsStateWithLifecycle()
    val recents by viewModel.recents.collectAsStateWithLifecycle()
    val voiceState by viewModel.voiceState.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(SkyDeckTab.BRIEFING) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val focusManager = LocalFocusManager.current

    val activeIcao = uiState.activeMetar?.icaoId
    val isActiveFavorite = activeIcao != null && favorites.any { it.icaoId.equals(activeIcao, ignoreCase = true) }

    // Return to Briefing tab on system Back press when on secondary tabs
    BackHandler(enabled = currentTab != SkyDeckTab.BRIEFING) {
        currentTab = SkyDeckTab.BRIEFING
    }

    val openStationAndBrief: (String) -> Unit = { icao ->
        focusManager.clearFocus()
        viewModel.loadStation(icao)
        currentTab = SkyDeckTab.BRIEFING
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFF0A1220),
                        ObsidianCanvas,
                        ObsidianCanvas,
                    ),
                ),
            ),
    ) {
        val useNavRail = maxWidth >= 680.dp

        if (useNavRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    modifier = Modifier
                        .fillMaxHeight()
                        .statusBarsPadding(),
                    containerColor = MidnightGlass,
                ) {
                    Spacer(modifier = Modifier.padding(top = 12.dp))
                    SkyDeckTab.entries.forEach { tab ->
                        val selected = currentTab == tab
                        NavigationRailItem(
                            selected = selected,
                            onClick = { currentTab = tab },
                            icon = {
                                Icon(
                                    imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                    contentDescription = stringResource(tab.labelRes),
                                )
                            },
                            label = {
                                Text(
                                    text = stringResource(tab.labelRes),
                                    style = MaterialTheme.typography.labelSmall,
                                )
                            },
                            colors = NavigationRailItemDefaults.colors(
                                selectedIconColor = AvionicsCyan,
                                selectedTextColor = AvionicsCyan,
                                indicatorColor = AvionicsCyanContainer,
                                unselectedIconColor = SlateMuted,
                                unselectedTextColor = SlateMuted,
                            ),
                            modifier = Modifier.testTag("nav_rail_${tab.routeId}"),
                        )
                    }
                }

                Scaffold(
                    containerColor = Color.Transparent,
                    contentWindowInsets = WindowInsets.safeDrawing,
                    topBar = {
                        SkyDeckTopBar(
                            query = uiState.searchQuery,
                            isSpeaking = voiceState.isSpeaking,
                            onQueryChange = viewModel::updateSearchQuery,
                            onSearch = {
                                focusManager.clearFocus()
                                viewModel.submitSearch()
                                currentTab = SkyDeckTab.BRIEFING
                            },
                            onStopVoice = viewModel::stopVoice,
                            onOpenSettings = { showSettings = true },
                        )
                    },
                ) { innerPadding ->
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(innerPadding),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(modifier = Modifier.widthIn(max = 720.dp).fillMaxSize()) {
                            SkyDeckTabContent(
                                currentTab = currentTab,
                                uiState = uiState,
                                preferences = preferences,
                                favorites = favorites,
                                recents = recents,
                                voiceState = voiceState,
                                isActiveFavorite = isActiveFavorite,
                                onSelectStation = openStationAndBrief,
                                onRefresh = viewModel::refreshActiveStation,
                                onToggleFavorite = viewModel::toggleFavoriteActive,
                                onSelectToken = viewModel::selectToken,
                                onSelectRunway = viewModel::selectRunway,
                                onSelectRunwayRef = viewModel::selectRunwayByRef,
                                onSelectMapLayerMode = viewModel::setMapLayerMode,
                                onCustomHeadingChange = viewModel::setCustomRunwayHeading,
                                onToggleVoiceMetar = viewModel::toggleVoiceMetar,
                                onToggleVoiceTaf = viewModel::toggleVoiceTaf,
                                onChangeVoiceStyle = viewModel::setVoiceStyle,
                                onRemoveFavorite = viewModel::removeFavorite,
                                onRemoveRecent = viewModel::removeRecent,
                                onScanNearby = viewModel::scanNearbyAirports,
                                onLocationDenied = viewModel::reportLocationPermissionDenied,
                            )
                        }
                    }
                }
            }
        } else {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = WindowInsets.safeDrawing,
                topBar = {
                    SkyDeckTopBar(
                        query = uiState.searchQuery,
                        isSpeaking = voiceState.isSpeaking,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSearch = {
                            focusManager.clearFocus()
                            viewModel.submitSearch()
                            currentTab = SkyDeckTab.BRIEFING
                        },
                        onStopVoice = viewModel::stopVoice,
                        onOpenSettings = { showSettings = true },
                    )
                },
                bottomBar = {
                    Column {
                        HorizontalDivider(color = GlassBorder)
                        NavigationBar(
                            containerColor = MidnightGlass,
                            tonalElevation = 0.dp,
                        ) {
                            SkyDeckTab.entries.forEach { tab ->
                                val selected = currentTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { currentTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes),
                                        )
                                    },
                                    label = {
                                        Text(
                                            text = stringResource(tab.labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = AvionicsCyan,
                                        selectedTextColor = AvionicsCyan,
                                        indicatorColor = AvionicsCyanContainer,
                                        unselectedIconColor = SlateMuted,
                                        unselectedTextColor = SlateMuted,
                                    ),
                                    modifier = Modifier.testTag("nav_bar_${tab.routeId}"),
                                )
                            }
                        }
                    }
                },
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding),
                ) {
                    SkyDeckTabContent(
                        currentTab = currentTab,
                        uiState = uiState,
                        preferences = preferences,
                        favorites = favorites,
                        recents = recents,
                        voiceState = voiceState,
                        isActiveFavorite = isActiveFavorite,
                        onSelectStation = openStationAndBrief,
                        onRefresh = viewModel::refreshActiveStation,
                        onToggleFavorite = viewModel::toggleFavoriteActive,
                        onSelectToken = viewModel::selectToken,
                        onSelectRunway = viewModel::selectRunway,
                        onSelectRunwayRef = viewModel::selectRunwayByRef,
                        onSelectMapLayerMode = viewModel::setMapLayerMode,
                        onCustomHeadingChange = viewModel::setCustomRunwayHeading,
                        onToggleVoiceMetar = viewModel::toggleVoiceMetar,
                        onToggleVoiceTaf = viewModel::toggleVoiceTaf,
                        onChangeVoiceStyle = viewModel::setVoiceStyle,
                        onRemoveFavorite = viewModel::removeFavorite,
                        onRemoveRecent = viewModel::removeRecent,
                        onScanNearby = viewModel::scanNearbyAirports,
                        onLocationDenied = viewModel::reportLocationPermissionDenied,
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            preferences = preferences,
            onDismiss = { showSettings = false },
            onSelectTempUnit = viewModel::setTempUnit,
            onSelectWindUnit = viewModel::setWindUnit,
            onSelectPressureUnit = viewModel::setPressureUnit,
            onSelectVoiceStyle = viewModel::setVoiceStyle,
            onSelectSpeechRate = viewModel::setSpeechRate,
        )
    }
}

@Composable
private fun SkyDeckTopBar(
    query: String,
    isSpeaking: Boolean,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onStopVoice: () -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_name).uppercase(),
                    style = MaterialTheme.typography.titleLarge,
                    color = AvionicsCyan,
                )
                Text(
                    text = "METAR · TAF",
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted,
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                if (isSpeaking) {
                    IconButton(
                        onClick = onStopVoice,
                        modifier = Modifier.testTag("top_stop_voice_button"),
                    ) {
                        VoiceEqualizerBars(color = AvionicsCyan)
                    }
                }
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.testTag("open_settings_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.Tune,
                        contentDescription = stringResource(R.string.action_settings),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
        }

        IcaoSearchBar(
            query = query,
            onQueryChange = onQueryChange,
            onSearch = onSearch,
        )
    }
}

@Composable
private fun SkyDeckTabContent(
    currentTab: SkyDeckTab,
    uiState: DeckUiState,
    preferences: com.example.model.UserPreferences,
    favorites: List<com.example.data.local.StationEntity>,
    recents: List<com.example.data.local.StationEntity>,
    voiceState: com.example.model.VoicePlaybackState,
    isActiveFavorite: Boolean,
    onSelectStation: (String) -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSelectToken: (Int) -> Unit,
    onSelectRunway: (com.example.model.RunwayEnd) -> Unit,
    onSelectRunwayRef: (String) -> Unit,
    onSelectMapLayerMode: (com.example.model.MapLayerMode) -> Unit,
    onCustomHeadingChange: (Int) -> Unit,
    onToggleVoiceMetar: () -> Unit,
    onToggleVoiceTaf: () -> Unit,
    onChangeVoiceStyle: (com.example.model.VoiceStyle) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onRemoveRecent: (String) -> Unit,
    onScanNearby: () -> Unit,
    onLocationDenied: () -> Unit,
) {
    when (currentTab) {
        SkyDeckTab.BRIEFING -> BriefingScreen(
            uiState = uiState,
            preferences = preferences,
            voiceState = voiceState,
            isFavorite = isActiveFavorite,
            onSelectStation = onSelectStation,
            onRefresh = onRefresh,
            onToggleFavorite = onToggleFavorite,
            onSelectToken = onSelectToken,
            onToggleVoiceMetar = onToggleVoiceMetar,
            onChangeVoiceStyle = onChangeVoiceStyle,
        )
        SkyDeckTab.MAP -> MapScreen(
            uiState = uiState,
            preferences = preferences,
            onSelectLayerMode = onSelectMapLayerMode,
            onSelectRunway = onSelectRunway,
            onSelectRunwayRef = onSelectRunwayRef,
            onSelectStation = onSelectStation,
        )
        SkyDeckTab.WIND -> WindScreen(
            uiState = uiState,
            preferences = preferences,
            onSelectRunway = onSelectRunway,
            onCustomHeadingChange = onCustomHeadingChange,
        )
        SkyDeckTab.FORECAST -> ForecastScreen(
            uiState = uiState,
            preferences = preferences,
            voiceState = voiceState,
            onToggleVoiceTaf = onToggleVoiceTaf,
        )
        SkyDeckTab.STATIONS -> StationsScreen(
            uiState = uiState,
            favorites = favorites,
            recents = recents,
            preferences = preferences,
            onSelectStation = onSelectStation,
            onRemoveFavorite = onRemoveFavorite,
            onRemoveRecent = onRemoveRecent,
            onScanNearby = onScanNearby,
            onLocationDenied = onLocationDenied,
        )
    }
}
