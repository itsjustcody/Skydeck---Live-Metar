package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.MetarDecoderEngine
import com.example.domain.WeatherFormatters
import com.example.model.TafPeriod
import com.example.model.UserPreferences
import com.example.model.VoicePlaybackState
import com.example.model.VoiceSource
import com.example.ui.DeckUiState
import com.example.ui.components.CockpitGlassCard
import com.example.ui.components.FlightCategoryPill
import com.example.ui.components.SectionHeaderLabel
import com.example.ui.components.VoiceBriefingActionButton
import com.example.ui.components.flightCategoryAccent
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitPanel
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.SlateMuted

@Composable
fun ForecastScreen(
    uiState: DeckUiState,
    preferences: UserPreferences,
    voiceState: VoicePlaybackState,
    onToggleVoiceTaf: () -> Unit,
) {
    val metar = uiState.activeMetar
    val taf = uiState.activeTaf

    if (metar == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            CockpitGlassCard(modifier = Modifier.widthIn(max = 420.dp)) {
                SectionHeaderLabel(
                    title = stringResource(R.string.forecast_title),
                    icon = Icons.Filled.Schedule,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Select an airport to decode its 24–30 hour Terminal Aerodrome Forecast (TAF) timeline.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )
            }
        }
        return
    }

    if (taf == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            CockpitGlassCard(modifier = Modifier.widthIn(max = 420.dp)) {
                SectionHeaderLabel(
                    title = "${metar.icaoId} · ${stringResource(R.string.forecast_unavailable_title)}",
                    icon = Icons.Filled.Schedule,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.forecast_unavailable_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )
            }
        }
        return
    }

    var showRawTaf by remember(taf.rawTaf) { mutableStateOf(false) }
    val isSpeakingTaf = voiceState.isSpeaking && voiceState.activeSource == VoiceSource.TAF

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("forecast_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "taf_header") {
            CockpitGlassCard(
                modifier = Modifier.fillMaxWidth(),
                highlighted = isSpeakingTaf,
            ) {
                SectionHeaderLabel(
                    title = "${metar.icaoId} · ${stringResource(R.string.forecast_title)}",
                    icon = Icons.Filled.Schedule,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = metar.stationName,
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Valid ${WeatherFormatters.formatTafWindow(taf.validFromEpochSec, taf.validToEpochSec)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = AvionicsCyan,
                )
                val zuluValid = WeatherFormatters.formatTafZuluWindow(taf.validFromEpochSec, taf.validToEpochSec)
                if (zuluValid.isNotEmpty()) {
                    Text(
                        text = zuluValid,
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateMuted,
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                VoiceBriefingActionButton(
                    isSpeaking = isSpeakingTaf,
                    listenLabel = stringResource(R.string.voice_listen_taf),
                    stopLabel = stringResource(R.string.voice_stop),
                    onClick = onToggleVoiceTaf,
                    modifier = Modifier.fillMaxWidth(),
                    testTagName = "voice_taf_button",
                )
            }
        }

        itemsIndexed(
            items = taf.periods,
            key = { index, period -> "${period.startEpochSec}_${period.changeType}_$index" },
        ) { _, period ->
            TafPeriodCard(
                period = period,
                preferences = preferences,
            )
        }

        if (taf.rawTaf.isNotBlank()) {
            item(key = "raw_taf_card") {
                CockpitGlassCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { showRawTaf = !showRawTaf },
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("raw_taf_toggle"),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Code,
                                contentDescription = null,
                                tint = AvionicsCyan,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(R.string.forecast_raw_toggle).uppercase(),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Icon(
                            imageVector = if (showRawTaf) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                            contentDescription = "Toggle raw TAF text",
                            tint = SlateMuted,
                        )
                    }
                    AnimatedVisibility(visible = showRawTaf) {
                        Column {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(12.dp),
                                color = ObsidianCanvas.copy(alpha = 0.85f),
                                border = BorderStroke(1.dp, GlassBorder),
                            ) {
                                Text(
                                    text = taf.rawTaf,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(12.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TafPeriodCard(
    period: TafPeriod,
    preferences: UserPreferences,
) {
    val accent = flightCategoryAccent(period.flightCategory)
    val summary = remember(period, preferences) {
        MetarDecoderEngine.buildTafPeriodSummary(period, preferences)
    }

    CockpitGlassCard(
        modifier = Modifier.fillMaxWidth(),
        accentBorder = accent.copy(alpha = 0.35f),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.weight(1f),
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(accent),
                )
                Column {
                    Text(
                        text = period.changeTitle,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = WeatherFormatters.formatTafWindow(period.startEpochSec, period.endEpochSec),
                        style = MaterialTheme.typography.labelSmall,
                        color = SlateMuted,
                    )
                }
            }
            FlightCategoryPill(category = period.flightCategory, compact = true)
        }

        Spacer(modifier = Modifier.height(10.dp))
        Text(
            text = summary,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )

        Spacer(modifier = Modifier.height(10.dp))
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TafDetailChip(
                text = WeatherFormatters.formatWindSummary(
                    dirDeg = period.windDirDeg,
                    isVariable = period.isWindVariable,
                    speedKt = period.windSpeedKt,
                    gustKt = period.windGustKt,
                    unit = preferences.windUnit,
                ),
                isHighlight = period.windGustKt != null,
            )
            TafDetailChip(
                text = "Vis ${WeatherFormatters.formatVisibility(period.visibilityRaw, period.visibilitySm)}",
            )
            period.clouds.take(2).forEach { layer ->
                TafDetailChip(text = layer.plainLabel)
            }
        }
    }
}

@Composable
private fun TafDetailChip(
    text: String,
    isHighlight: Boolean = false,
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = CockpitPanel,
        border = BorderStroke(
            1.dp,
            if (isHighlight) CockpitAmber.copy(alpha = 0.55f) else GlassBorder,
        ),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = if (isHighlight) CockpitAmber else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
        )
    }
}
