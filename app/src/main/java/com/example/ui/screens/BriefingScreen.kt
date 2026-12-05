package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Thermostat
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.MetarDecoderEngine
import com.example.domain.WeatherFormatters
import com.example.model.CloudLayer
import com.example.model.DecodedMetar
import com.example.model.MetarToken
import com.example.model.TokenCategory
import com.example.model.UserPreferences
import com.example.model.VoicePlaybackState
import com.example.model.VoiceSource
import com.example.model.VoiceStyle
import com.example.ui.DeckUiState
import com.example.ui.components.CockpitGlassCard
import com.example.ui.components.FlightCategoryPill
import com.example.ui.components.SectionHeaderLabel
import com.example.ui.components.VoiceBriefingActionButton
import com.example.ui.components.flightCategoryAccent
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.AvionicsCyanContainer
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitAmberContainer
import com.example.ui.theme.CockpitPanel
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.IfrCrimson
import com.example.ui.theme.LifrMagenta
import com.example.ui.theme.MidnightGlass
import com.example.ui.theme.MvfrSkyBlue
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.VfrEmerald
import java.util.Locale

private val QUICK_STATIONS = listOf(
    "KSEA" to "Seattle-Tacoma",
    "KJFK" to "New York JFK",
    "KSFO" to "San Francisco",
    "KORD" to "Chicago O'Hare",
    "KDEN" to "Denver Intl",
    "EGLL" to "London Heathrow",
)

@Composable
fun BriefingScreen(
    uiState: DeckUiState,
    preferences: UserPreferences,
    voiceState: VoicePlaybackState,
    isFavorite: Boolean,
    onSelectStation: (String) -> Unit,
    onRefresh: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSelectToken: (Int) -> Unit,
    onToggleVoiceMetar: () -> Unit,
    onChangeVoiceStyle: (VoiceStyle) -> Unit,
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("briefing_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (uiState.errorBanner != null) {
            item(key = "error_banner") {
                ErrorNoticeBanner(
                    message = uiState.errorBanner,
                    onRetry = {
                        val target = uiState.activeMetar?.icaoId ?: uiState.searchQuery
                        if (target.isNotBlank()) onSelectStation(target)
                    },
                )
            }
        }

        if (uiState.isLoading && uiState.activeMetar == null) {
            item(key = "loading_state") {
                CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 36.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        CircularProgressIndicator(
                            color = AvionicsCyan,
                            strokeWidth = 3.dp,
                            modifier = Modifier.size(36.dp),
                        )
                        Text(
                            text = "Pulling live NOAA/FAA METAR...",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }
            return@LazyColumn
        }

        val metar = uiState.activeMetar
        if (metar == null) {
            item(key = "welcome_hero") {
                WelcomeHeroCard(onSelectStation = onSelectStation)
            }
            return@LazyColumn
        }

        item(key = "station_header") {
            StationHeaderCard(
                metar = metar,
                isFavorite = isFavorite,
                isRefreshing = uiState.isRefreshing,
                onToggleFavorite = onToggleFavorite,
                onRefresh = onRefresh,
            )
        }

        item(key = "plain_english_and_voice") {
            PlainEnglishVoiceCard(
                metar = metar,
                preferences = preferences,
                voiceState = voiceState,
                onToggleVoice = onToggleVoiceMetar,
                onChangeVoiceStyle = onChangeVoiceStyle,
            )
        }

        item(key = "interactive_raw_metar") {
            InteractiveMetarCard(
                tokens = metar.tokens,
                selectedTokenIndex = uiState.selectedTokenIndex,
                onSelectToken = onSelectToken,
            )
        }

        item(key = "conditions_grid") {
            ConditionsInstrumentGrid(
                metar = metar,
                preferences = preferences,
            )
        }

        item(key = "cloud_layers") {
            CloudLayersCard(clouds = metar.clouds, ceilingFtAgl = metar.ceilingFtAgl)
        }

        if (metar.decodedRemarks.isNotEmpty()) {
            item(key = "remarks_section") {
                RemarksCard(metar = metar)
            }
        }

        item(key = "bottom_spacer") {
            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ErrorNoticeBanner(
    message: String,
    onRetry: () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = CockpitAmberContainer,
        border = BorderStroke(1.dp, CockpitAmber.copy(alpha = 0.6f)),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.CloudOff,
                contentDescription = null,
                tint = CockpitAmber,
                modifier = Modifier.size(20.dp),
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
            TextButton(
                onClick = onRetry,
                modifier = Modifier.testTag("error_retry_button"),
            ) {
                Text(
                    text = stringResource(R.string.retry),
                    color = CockpitAmber,
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun WelcomeHeroCard(
    onSelectStation: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(24.dp),
            color = MidnightGlass,
            border = BorderStroke(1.dp, GlassBorder),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(220.dp),
            ) {
                Image(
                    painter = painterResource(id = R.drawable.img_cockpit_horizon_1796496640990),
                    contentDescription = "Night cockpit glass horizon artwork",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                colors = listOf(
                                    ObsidianCanvas.copy(alpha = 0.2f),
                                    ObsidianCanvas.copy(alpha = 0.88f),
                                ),
                            ),
                        ),
                )
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Text(
                        text = stringResource(R.string.welcome_title),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.welcome_subtitle),
                        style = MaterialTheme.typography.bodyMedium,
                        color = SlateMuted,
                    )
                }
            }
        }

        CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
            SectionHeaderLabel(
                title = stringResource(R.string.quick_pick_stations),
                icon = Icons.Filled.Air,
            )
            Spacer(modifier = Modifier.height(14.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                QUICK_STATIONS.forEach { (icao, label) ->
                    Surface(
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable { onSelectStation(icao) }
                            .testTag("quick_station_$icao"),
                        shape = RoundedCornerShape(14.dp),
                        color = CockpitPanel,
                        border = BorderStroke(1.dp, GlassBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        ) {
                            Text(
                                text = icao,
                                style = MaterialTheme.typography.labelLarge,
                                color = AvionicsCyan,
                            )
                            Text(
                                text = label,
                                style = MaterialTheme.typography.bodySmall,
                                color = SlateMuted,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StationHeaderCard(
    metar: DecodedMetar,
    isFavorite: Boolean,
    isRefreshing: Boolean,
    onToggleFavorite: () -> Unit,
    onRefresh: () -> Unit,
) {
    val accent = flightCategoryAccent(metar.flightCategory)

    CockpitGlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentBorder = accent.copy(alpha = 0.45f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = metar.icaoId,
                        style = MaterialTheme.typography.displayMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.testTag("active_station_icao"),
                    )
                    FlightCategoryPill(category = metar.flightCategory)
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = metar.stationName,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_station_button"),
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                            color = AvionicsCyan,
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = stringResource(R.string.action_refresh),
                            tint = AvionicsCyan,
                        )
                    }
                }
                IconButton(
                    onClick = onToggleFavorite,
                    modifier = Modifier.testTag("favorite_toggle_button"),
                ) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = stringResource(
                            if (isFavorite) R.string.action_favorite_remove else R.string.action_favorite_add,
                        ),
                        tint = if (isFavorite) CockpitAmber else SlateMuted,
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = metar.flightCategory.enthusiastSummary,
            style = MaterialTheme.typography.bodyMedium,
            color = accent,
        )

        Spacer(modifier = Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val zulu = WeatherFormatters.formatZuluTime(metar.observationEpochSec)
            val local = WeatherFormatters.formatLocalTime(metar.observationEpochSec)
            val age = WeatherFormatters.formatObservationAge(metar.observationEpochSec)
            Text(
                text = "$age · $zulu ($local)",
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted,
            )

            val badgeText = if (metar.isFromCache) {
                stringResource(R.string.badge_cached_offline)
            } else {
                metar.elevationFt?.let { "Elev ${String.format(Locale.US, "%,d", it)} ft" }
                    ?: stringResource(R.string.badge_live)
            }
            Text(
                text = badgeText,
                style = MaterialTheme.typography.labelMedium,
                color = if (metar.isFromCache) CockpitAmber else AvionicsCyan,
            )
        }
    }
}

@Composable
private fun PlainEnglishVoiceCard(
    metar: DecodedMetar,
    preferences: UserPreferences,
    voiceState: VoicePlaybackState,
    onToggleVoice: () -> Unit,
    onChangeVoiceStyle: (VoiceStyle) -> Unit,
) {
    val summary = remember(metar, preferences) {
        MetarDecoderEngine.buildPlainEnglishSummary(metar, preferences)
    }
    val isReadingMetar = voiceState.isSpeaking && voiceState.activeSource == VoiceSource.METAR

    CockpitGlassCard(
        modifier = Modifier.fillMaxWidth(),
        highlighted = isReadingMetar,
    ) {
        SectionHeaderLabel(
            title = stringResource(R.string.section_plain_english),
            icon = Icons.Filled.AutoAwesome,
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(16.dp))
        VoiceBriefingActionButton(
            isSpeaking = isReadingMetar,
            listenLabel = stringResource(R.string.voice_listen),
            stopLabel = stringResource(R.string.voice_stop),
            onClick = onToggleVoice,
            modifier = Modifier.fillMaxWidth(),
            testTagName = "voice_metar_button",
        )

        Spacer(modifier = Modifier.height(10.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            VoiceStyle.entries.forEach { style ->
                val selected = preferences.voiceStyle == style
                Surface(
                    modifier = Modifier
                        .weight(1f)
                        .height(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onChangeVoiceStyle(style) }
                        .testTag("voice_style_${style.name.lowercase()}"),
                    shape = RoundedCornerShape(12.dp),
                    color = if (selected) AvionicsCyanContainer else CockpitPanel,
                    border = BorderStroke(
                        1.dp,
                        if (selected) AvionicsCyan.copy(alpha = 0.7f) else GlassBorder,
                    ),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = style.label,
                            style = MaterialTheme.typography.labelMedium,
                            color = if (selected) AvionicsCyan else SlateMuted,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        )
                    }
                }
            }
        }

        if (voiceState.errorMessage != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = voiceState.errorMessage,
                style = MaterialTheme.typography.bodySmall,
                color = CockpitAmber,
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun InteractiveMetarCard(
    tokens: List<MetarToken>,
    selectedTokenIndex: Int?,
    onSelectToken: (Int) -> Unit,
) {
    CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeaderLabel(
            title = stringResource(R.string.section_raw_metar),
            icon = Icons.Filled.Code,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = stringResource(R.string.tap_token_hint),
            style = MaterialTheme.typography.bodySmall,
            color = SlateMuted,
        )
        Spacer(modifier = Modifier.height(12.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            tokens.forEachIndexed { index, token ->
                val isSelected = selectedTokenIndex == index
                val categoryColor = tokenCategoryColor(token.category)
                Surface(
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onSelectToken(index) }
                        .testTag("metar_token_$index"),
                    shape = RoundedCornerShape(10.dp),
                    color = if (isSelected) categoryColor.copy(alpha = 0.22f) else CockpitPanel,
                    border = BorderStroke(
                        width = if (isSelected) 1.5.dp else 1.dp,
                        color = if (isSelected) categoryColor else categoryColor.copy(alpha = 0.35f),
                    ),
                ) {
                    Text(
                        text = token.rawText,
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isSelected) categoryColor else MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    )
                }
            }
        }

        val activeToken = selectedTokenIndex?.let { tokens.getOrNull(it) }
        AnimatedVisibility(
            visible = activeToken != null,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically(),
        ) {
            if (activeToken != null) {
                val accent = tokenCategoryColor(activeToken.category)
                Column {
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("token_explanation_card"),
                        shape = RoundedCornerShape(14.dp),
                        color = ObsidianCanvas.copy(alpha = 0.78f),
                        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = activeToken.rawText,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = accent,
                                )
                                Text(
                                    text = "· ${activeToken.shortLabel}",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = SlateMuted,
                                )
                            }
                            Text(
                                text = activeToken.plainEnglishExplanation,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun tokenCategoryColor(category: TokenCategory): Color = when (category) {
    TokenCategory.STATION -> AvionicsCyan
    TokenCategory.TIME -> MvfrSkyBlue
    TokenCategory.WIND -> AvionicsCyan
    TokenCategory.VISIBILITY -> VfrEmerald
    TokenCategory.WEATHER -> CockpitAmber
    TokenCategory.CLOUDS -> MvfrSkyBlue
    TokenCategory.TEMP_DEW -> LifrMagenta
    TokenCategory.ALTIMETER -> VfrEmerald
    TokenCategory.REMARKS -> SlateMuted
    TokenCategory.OTHER -> SlateMuted
}

@Composable
private fun ConditionsInstrumentGrid(
    metar: DecodedMetar,
    preferences: UserPreferences,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionHeaderLabel(
            title = stringResource(R.string.section_instruments),
            icon = Icons.Filled.Speed,
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InstrumentMetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Air,
                label = "WIND",
                value = when {
                    metar.windSpeedKt == null || metar.windSpeedKt == 0 -> "Calm"
                    else -> WeatherFormatters.formatWindSpeed(metar.windSpeedKt.toDouble(), preferences.windUnit)
                },
                detail = when {
                    metar.windSpeedKt == null || metar.windSpeedKt == 0 -> "Light & calm"
                    metar.isWindVariable || metar.windDirDeg == null -> "Variable direction"
                    else -> buildString {
                        append("${metar.windDirDeg.toString().padStart(3, '0')}° ${WeatherFormatters.compassShort(metar.windDirDeg)}")
                        if (metar.windGustKt != null && metar.windGustKt > metar.windSpeedKt) {
                            append(" · Gust ${WeatherFormatters.formatWindSpeed(metar.windGustKt.toDouble(), preferences.windUnit)}")
                        }
                    }
                },
                accent = if (metar.windGustKt != null) CockpitAmber else AvionicsCyan,
            )

            InstrumentMetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Visibility,
                label = "VISIBILITY",
                value = WeatherFormatters.formatVisibility(metar.visibilityRaw, metar.visibilitySm),
                detail = metar.ceilingFtAgl?.let {
                    "Ceiling ${String.format(Locale.US, "%,d", it)} ft"
                } ?: "No low ceiling",
                accent = flightCategoryAccent(metar.flightCategory),
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            InstrumentMetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Thermostat,
                label = "TEMP / DEW",
                value = WeatherFormatters.formatTemp(metar.tempC, preferences.tempUnit),
                detail = buildString {
                    append("Dew ${WeatherFormatters.formatTemp(metar.dewpointC, preferences.tempUnit)}")
                    metar.relativeHumidityPct?.let { append(" · $it% RH") }
                },
                accent = AvionicsCyan,
            )

            InstrumentMetricTile(
                modifier = Modifier.weight(1f),
                icon = Icons.Filled.Speed,
                label = "BAROMETER",
                value = WeatherFormatters.formatPressure(
                    metar.altimeterInHg,
                    metar.altimeterHpa,
                    preferences.pressureUnit,
                ),
                detail = WeatherFormatters.formatPressureSecondary(
                    metar.altimeterInHg,
                    metar.altimeterHpa,
                    preferences.pressureUnit,
                ).ifBlank { "Sea-level pressure" },
                accent = VfrEmerald,
            )
        }
    }
}

@Composable
private fun InstrumentMetricTile(
    icon: ImageVector,
    label: String,
    value: String,
    detail: String,
    accent: Color,
    modifier: Modifier = Modifier,
) {
    CockpitGlassCard(modifier = modifier) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(16.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = SlateMuted,
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = value,
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(modifier = Modifier.height(4.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodySmall,
            color = SlateMuted,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun CloudLayersCard(
    clouds: List<CloudLayer>,
    ceilingFtAgl: Int?,
) {
    CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeaderLabel(
            title = stringResource(R.string.section_clouds),
            icon = Icons.Filled.Cloud,
            trailing = ceilingFtAgl?.let { ceil ->
                {
                    Text(
                        text = "Ceiling ${String.format(Locale.US, "%,d", ceil)} ft",
                        style = MaterialTheme.typography.labelMedium,
                        color = CockpitAmber,
                    )
                }
            },
        )
        Spacer(modifier = Modifier.height(12.dp))

        if (clouds.isEmpty()) {
            Text(
                text = "Clear skies reported — no cloud layers detected.",
                style = MaterialTheme.typography.bodyMedium,
                color = SlateMuted,
            )
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                clouds.forEach { layer ->
                    val fillFraction = when (layer.coverCode) {
                        "CLR", "SKC", "CAVOK" -> 0.05f
                        "FEW" -> 0.25f
                        "SCT" -> 0.50f
                        "BKN" -> 0.78f
                        "OVC", "VV" -> 1.0f
                        else -> 0.4f
                    }
                    val barColor = when (layer.coverCode) {
                        "OVC", "VV" -> IfrCrimson.copy(alpha = 0.85f)
                        "BKN" -> CockpitAmber
                        "SCT" -> MvfrSkyBlue
                        else -> VfrEmerald
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                text = layer.plainLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = layer.coverCode,
                                style = MaterialTheme.typography.labelMedium,
                                color = barColor,
                            )
                        }
                        LinearProgressIndicator(
                            progress = { fillFraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(3.dp)),
                            color = barColor,
                            trackColor = CockpitPanel,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun RemarksCard(metar: DecodedMetar) {
    CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
        SectionHeaderLabel(
            title = stringResource(R.string.section_remarks),
            icon = Icons.Filled.Info,
        )
        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            metar.decodedRemarks.forEachIndexed { idx, remark ->
                if (idx > 0) {
                    HorizontalDivider(color = GlassBorder.copy(alpha = 0.6f))
                }
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = remark.code,
                        style = MaterialTheme.typography.labelMedium,
                        color = AvionicsCyan,
                    )
                    Text(
                        text = remark.explanation,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }
    }
}
