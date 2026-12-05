package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Air
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.FlightTakeoff
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.domain.MetarDecoderEngine
import com.example.domain.WeatherFormatters
import com.example.model.DecodedMetar
import com.example.model.RunwayEnd
import com.example.model.UserPreferences
import com.example.ui.DeckUiState
import com.example.ui.components.CockpitGlassCard
import com.example.ui.components.SectionHeaderLabel
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.AvionicsCyanContainer
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitPanel
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.IfrCrimson
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.VfrEmerald
import java.util.Locale
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun WindScreen(
    uiState: DeckUiState,
    preferences: UserPreferences,
    onSelectRunway: (RunwayEnd) -> Unit,
    onCustomHeadingChange: (Int) -> Unit,
) {
    val metar = uiState.activeMetar
    if (metar == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            CockpitGlassCard(modifier = Modifier.widthIn(max = 420.dp)) {
                SectionHeaderLabel(
                    title = stringResource(R.string.wind_title),
                    icon = Icons.Filled.Explore,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = "Search or select an airport on the Briefing tab to visualize live surface winds and runway crosswind components.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )
            }
        }
        return
    }

    val crosswind = remember(metar, uiState.selectedRunwayHeadingDeg) {
        MetarDecoderEngine.calculateCrosswind(metar, uiState.selectedRunwayHeadingDeg)
    }
    val guidance = remember(crosswind, preferences.windUnit) {
        MetarDecoderEngine.describeCrosswindPlainEnglish(crosswind, preferences.windUnit)
    }
    val runways = uiState.activeAirport?.runwayEnds.orEmpty()

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .testTag("wind_screen_list"),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item(key = "wind_compass_card") {
            CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeaderLabel(
                    title = "${metar.icaoId} · ${stringResource(R.string.wind_title)}",
                    icon = Icons.Filled.Explore,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = WeatherFormatters.formatWindSummary(
                        dirDeg = metar.windDirDeg,
                        isVariable = metar.isWindVariable,
                        speedKt = metar.windSpeedKt,
                        gustKt = metar.windGustKt,
                        unit = preferences.windUnit,
                    ),
                    style = MaterialTheme.typography.titleLarge,
                    color = AvionicsCyan,
                )
                Spacer(modifier = Modifier.height(16.dp))

                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    WindCompassCanvas(
                        metar = metar,
                        runwayHeadingDeg = uiState.selectedRunwayHeadingDeg,
                        modifier = Modifier
                            .widthIn(max = 290.dp)
                            .fillMaxWidth(0.84f)
                            .aspectRatio(1f),
                    )
                }

                Spacer(modifier = Modifier.height(14.dp))
                Text(
                    text = guidance,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
            }
        }

        item(key = "crosswind_metrics") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                val isTailwind = crosswind.headwindKt < -0.5
                val hwAccent = when {
                    crosswind.isCalm -> VfrEmerald
                    isTailwind -> IfrCrimson
                    else -> VfrEmerald
                }
                CockpitGlassCard(
                    modifier = Modifier.weight(1f),
                    accentBorder = hwAccent.copy(alpha = 0.45f),
                ) {
                    Text(
                        text = if (isTailwind) "TAILWIND" else "HEADWIND",
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateMuted,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = if (crosswind.isCalm || crosswind.isVariable) {
                            "0 ${preferences.windUnit.shortLabel}"
                        } else {
                            WeatherFormatters.formatWindSpeed(abs(crosswind.headwindKt), preferences.windUnit)
                        },
                        style = MaterialTheme.typography.headlineLarge,
                        color = hwAccent,
                        modifier = Modifier.testTag("headwind_value"),
                    )
                    val gustHw = crosswind.gustHeadwindKt
                    Text(
                        text = if (gustHw != null) {
                            "Gusts ${WeatherFormatters.formatWindSpeed(abs(gustHw), preferences.windUnit)}"
                        } else if (isTailwind) {
                            "Consider opposite end"
                        } else {
                            "Favorable alignment"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateMuted,
                    )
                }

                val xwAccent = when {
                    crosswind.crosswindKt >= 15.0 -> IfrCrimson
                    crosswind.crosswindKt >= 8.0 -> CockpitAmber
                    else -> AvionicsCyan
                }
                CockpitGlassCard(
                    modifier = Modifier.weight(1f),
                    accentBorder = xwAccent.copy(alpha = 0.45f),
                ) {
                    Text(
                        text = when {
                            crosswind.isCalm -> "CROSSWIND"
                            crosswind.isVariable -> "VARIABLE WIND"
                            crosswind.crosswindFromRight -> "CROSSWIND (RIGHT)"
                            else -> "CROSSWIND (LEFT)"
                        },
                        style = MaterialTheme.typography.labelMedium,
                        color = SlateMuted,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = WeatherFormatters.formatWindSpeed(crosswind.crosswindKt, preferences.windUnit),
                        style = MaterialTheme.typography.headlineLarge,
                        color = xwAccent,
                        modifier = Modifier.testTag("crosswind_value"),
                    )
                    val gustXw = crosswind.gustCrosswindKt
                    Text(
                        text = if (gustXw != null) {
                            "Gusts ${WeatherFormatters.formatWindSpeed(gustXw, preferences.windUnit)}"
                        } else if (crosswind.isCalm) {
                            "No crosswind component"
                        } else {
                            "Steady lateral component"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateMuted,
                    )
                }
            }
        }

        item(key = "runway_selector_card") {
            CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeaderLabel(
                    title = stringResource(R.string.wind_runways_label),
                    icon = Icons.Filled.FlightTakeoff,
                )
                Spacer(modifier = Modifier.height(10.dp))

                if (runways.isEmpty()) {
                    Text(
                        text = stringResource(R.string.wind_no_runways),
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateMuted,
                    )
                } else {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        runways.forEach { rwy ->
                            val selected = uiState.selectedRunwayId == rwy.id
                            Surface(
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { onSelectRunway(rwy) }
                                    .testTag("runway_chip_${rwy.id}"),
                                shape = RoundedCornerShape(12.dp),
                                color = if (selected) AvionicsCyanContainer else CockpitPanel,
                                border = BorderStroke(
                                    1.dp,
                                    if (selected) AvionicsCyan else GlassBorder,
                                ),
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                ) {
                                    Text(
                                        text = "RWY ${rwy.id}",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (selected) AvionicsCyan else MaterialTheme.colorScheme.onSurface,
                                        fontWeight = FontWeight.Bold,
                                    )
                                    val sub = buildString {
                                        rwy.lengthFt?.let { append("${String.format(Locale.US, "%,d", it)} ft") }
                                        rwy.surface?.let {
                                            if (isNotEmpty()) append(" · ")
                                            append(it)
                                        }
                                    }
                                    if (sub.isNotEmpty()) {
                                        Text(
                                            text = sub,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = SlateMuted,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))
                val rwyNum = ((uiState.selectedRunwayHeadingDeg / 10).takeIf { it > 0 } ?: 36)
                    .toString().padStart(2, '0')
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.wind_custom_heading),
                        style = MaterialTheme.typography.labelLarge,
                        color = SlateMuted,
                    )
                    Text(
                        text = "RWY $rwyNum (${uiState.selectedRunwayHeadingDeg.toString().padStart(3, '0')}°)",
                        style = MaterialTheme.typography.labelLarge,
                        color = AvionicsCyan,
                    )
                }
                Slider(
                    value = uiState.selectedRunwayHeadingDeg.toFloat(),
                    onValueChange = { onCustomHeadingChange(it.toInt()) },
                    valueRange = 10f..360f,
                    steps = 34,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("runway_heading_slider"),
                    colors = SliderDefaults.colors(
                        thumbColor = AvionicsCyan,
                        activeTrackColor = AvionicsCyan,
                        inactiveTrackColor = CockpitPanel,
                    ),
                )
            }
        }

        item(key = "wind_legend") {
            CockpitGlassCard(modifier = Modifier.fillMaxWidth()) {
                SectionHeaderLabel(
                    title = "Compass Legend",
                    icon = Icons.Filled.Air,
                )
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "The electric cyan pointer shows the direction wind is blowing FROM. Align the dark runway strip with any runway end to read live headwind and crosswind components.",
                    style = MaterialTheme.typography.bodySmall,
                    color = SlateMuted,
                )
            }
        }
    }
}

@Composable
private fun WindCompassCanvas(
    metar: DecodedMetar,
    runwayHeadingDeg: Int,
    modifier: Modifier = Modifier,
) {
    val animatedRunway by animateFloatAsState(
        targetValue = runwayHeadingDeg.toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "runway_rot",
    )
    val animatedWind by animateFloatAsState(
        targetValue = (metar.windDirDeg ?: 0).toFloat(),
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label = "wind_rot",
    )

    val compassDescription = "Wind compass showing runway heading $runwayHeadingDeg degrees and surface wind"

    Box(
        modifier = modifier.semantics { contentDescription = compassDescription },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = Offset(size.width / 2f, size.height / 2f)
            val radius = size.minDimension / 2f - 10.dp.toPx()

            // Outer ambient cockpit glow
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        AvionicsCyan.copy(alpha = 0.14f),
                        ObsidianCanvas.copy(alpha = 0.95f),
                    ),
                    center = center,
                    radius = radius,
                ),
                radius = radius,
                center = center,
            )

            // Outer bezel rings
            drawCircle(
                color = GlassBorder,
                radius = radius,
                center = center,
                style = Stroke(width = 2.dp.toPx()),
            )
            drawCircle(
                color = GlassBorder.copy(alpha = 0.45f),
                radius = radius * 0.68f,
                center = center,
                style = Stroke(width = 1.dp.toPx()),
            )

            // Compass tick marks
            for (deg in 0 until 360 step 10) {
                val isMajor = deg % 30 == 0
                val isCardinal = deg % 90 == 0
                val rad = Math.toRadians((deg - 90).toDouble())
                val outerR = radius - 3.dp.toPx()
                val innerR = when {
                    isCardinal -> radius - 16.dp.toPx()
                    isMajor -> radius - 12.dp.toPx()
                    else -> radius - 7.dp.toPx()
                }
                val start = Offset(
                    center.x + (innerR * cos(rad)).toFloat(),
                    center.y + (innerR * sin(rad)).toFloat(),
                )
                val end = Offset(
                    center.x + (outerR * cos(rad)).toFloat(),
                    center.y + (outerR * sin(rad)).toFloat(),
                )
                drawLine(
                    color = when {
                        isCardinal -> AvionicsCyan
                        isMajor -> SlateMuted
                        else -> GlassBorder
                    },
                    start = start,
                    end = end,
                    strokeWidth = if (isCardinal) 2.5.dp.toPx() else 1.2.dp.toPx(),
                    cap = StrokeCap.Round,
                )
            }

            // Variable wind sector arc if reported (e.g., 180V240)
            if (metar.windVarFromDeg != null && metar.windVarToDeg != null) {
                val sweep = ((metar.windVarToDeg - metar.windVarFromDeg + 360) % 360).toFloat()
                drawArc(
                    color = CockpitAmber.copy(alpha = 0.25f),
                    startAngle = metar.windVarFromDeg - 90f,
                    sweepAngle = sweep,
                    useCenter = true,
                    topLeft = Offset(center.x - radius * 0.84f, center.y - radius * 0.84f),
                    size = Size(radius * 1.68f, radius * 1.68f),
                )
            }

            // Runway strip rotated to selected heading
            rotate(degrees = animatedRunway, pivot = center) {
                val rwyWidth = radius * 0.22f
                val rwyLen = radius * 1.32f
                drawRect(
                    color = Color(0xFF1F2B3E),
                    topLeft = Offset(center.x - rwyWidth / 2f, center.y - rwyLen / 2f),
                    size = Size(rwyWidth, rwyLen),
                )
                drawRect(
                    color = SlateMuted.copy(alpha = 0.7f),
                    topLeft = Offset(center.x - rwyWidth / 2f, center.y - rwyLen / 2f),
                    size = Size(rwyWidth, rwyLen),
                    style = Stroke(width = 1.5.dp.toPx()),
                )
                // Runway threshold highlight on the selected takeoff/landing direction (top end)
                drawLine(
                    color = VfrEmerald,
                    start = Offset(center.x - rwyWidth * 0.35f, center.y - rwyLen / 2f + 5.dp.toPx()),
                    end = Offset(center.x + rwyWidth * 0.35f, center.y - rwyLen / 2f + 5.dp.toPx()),
                    strokeWidth = 3.dp.toPx(),
                    cap = StrokeCap.Round,
                )
                // Centerline dashes
                var y = -rwyLen * 0.36f
                while (y < rwyLen * 0.36f) {
                    drawLine(
                        color = Color.White.copy(alpha = 0.65f),
                        start = Offset(center.x, center.y + y),
                        end = Offset(center.x, center.y + y + 10.dp.toPx()),
                        strokeWidth = 1.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )
                    y += 18.dp.toPx()
                }
            }

            // Wind vector arrow (blowing FROM wind direction toward center)
            val windSpeed = metar.windSpeedKt ?: 0
            if (windSpeed > 0 && !metar.isWindVariable && metar.windDirDeg != null) {
                val hasGust = metar.windGustKt != null && metar.windGustKt > windSpeed
                rotate(degrees = animatedWind, pivot = center) {
                    // Amber gust arc around wind origin when gusting
                    if (hasGust) {
                        drawArc(
                            color = CockpitAmber.copy(alpha = 0.8f),
                            startAngle = -104f,
                            sweepAngle = 28f,
                            useCenter = false,
                            topLeft = Offset(center.x - radius * 0.91f, center.y - radius * 0.91f),
                            size = Size(radius * 1.82f, radius * 1.82f),
                            style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round),
                        )
                    }

                    // Shaft from outer ring inward
                    val shaftStart = Offset(center.x, center.y - radius * 0.86f)
                    val shaftEnd = Offset(center.x, center.y - radius * 0.14f)
                    drawLine(
                        color = AvionicsCyan,
                        start = shaftStart,
                        end = shaftEnd,
                        strokeWidth = 3.5.dp.toPx(),
                        cap = StrokeCap.Round,
                    )

                    // Arrowhead pointing inward toward the aircraft/runway
                    val headTip = Offset(center.x, center.y - radius * 0.08f)
                    val arrowPath = Path().apply {
                        moveTo(headTip.x, headTip.y)
                        lineTo(headTip.x - 8.dp.toPx(), headTip.y - 14.dp.toPx())
                        lineTo(headTip.x + 8.dp.toPx(), headTip.y - 14.dp.toPx())
                        close()
                    }
                    drawPath(path = arrowPath, color = AvionicsCyan)
                }
            } else if (metar.isWindVariable && windSpeed > 0) {
                drawCircle(
                    color = CockpitAmber.copy(alpha = 0.7f),
                    radius = radius * 0.78f,
                    center = center,
                    style = Stroke(width = 2.5.dp.toPx()),
                )
            }

            // Center pivot dot
            drawCircle(
                color = ObsidianCanvas,
                radius = 6.dp.toPx(),
                center = center,
            )
            drawCircle(
                color = AvionicsCyan,
                radius = 4.dp.toPx(),
                center = center,
            )
        }

        // Crisp N / E / S / W labels around the perimeter
        Text(
            text = "N",
            style = MaterialTheme.typography.labelLarge,
            color = AvionicsCyan,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .padding(top = 18.dp),
        )
        Text(
            text = "S",
            style = MaterialTheme.typography.labelMedium,
            color = SlateMuted,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 18.dp),
        )
        Text(
            text = "W",
            style = MaterialTheme.typography.labelMedium,
            color = SlateMuted,
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 18.dp),
        )
        Text(
            text = "E",
            style = MaterialTheme.typography.labelMedium,
            color = SlateMuted,
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 18.dp),
        )
    }
}
