package com.example.ui.screens

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Remove
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.network.MapTileCache
import com.example.domain.MetarDecoderEngine
import com.example.domain.WeatherFormatters
import com.example.model.DecodedMetar
import com.example.model.MapLayerMode
import com.example.model.MapRunwayGeometry
import com.example.model.NearbyStationSummary
import com.example.model.RunwayEnd
import com.example.model.UserPreferences
import com.example.ui.DeckUiState
import com.example.ui.components.CockpitGlassCard
import com.example.ui.components.FlightCategoryPill
import com.example.ui.components.SectionHeaderLabel
import com.example.ui.components.flightCategoryAccent
import com.example.ui.theme.AvionicsCyan
import com.example.ui.theme.AvionicsCyanContainer
import com.example.ui.theme.CockpitAmber
import com.example.ui.theme.CockpitPanel
import com.example.ui.theme.GlassBorder
import com.example.ui.theme.IfrCrimson
import com.example.ui.theme.MidnightGlass
import com.example.ui.theme.ObsidianCanvas
import com.example.ui.theme.SlateMuted
import com.example.ui.theme.VfrEmerald
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.sin

private const val TILE_SIZE = 256.0
private const val MIN_MAP_ZOOM = 9.0
private const val MAX_MAP_ZOOM = 17.0

private data class TileCoord(val z: Int, val x: Int, val y: Int)

@Composable
fun MapScreen(
    uiState: DeckUiState,
    preferences: UserPreferences,
    onSelectLayerMode: (MapLayerMode) -> Unit,
    onSelectRunway: (RunwayEnd) -> Unit,
    onSelectRunwayRef: (String) -> Unit,
    onSelectStation: (String) -> Unit,
) {
    val metar = uiState.activeMetar
    val homeLat = metar?.lat ?: uiState.activeAirport?.lat
    val homeLon = metar?.lon ?: uiState.activeAirport?.lon

    if (metar == null || homeLat == null || homeLon == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            contentAlignment = Alignment.Center,
        ) {
            CockpitGlassCard(modifier = Modifier.widthIn(max = 420.dp)) {
                SectionHeaderLabel(
                    title = stringResource(R.string.map_title),
                    icon = Icons.Filled.Map,
                )
                Spacer(modifier = Modifier.height(10.dp))
                Text(
                    text = stringResource(R.string.map_empty_prompt),
                    style = MaterialTheme.typography.bodyMedium,
                    color = SlateMuted,
                )
            }
        }
        return
    }

    var centerLat by remember(metar.icaoId) { mutableDoubleStateOf(homeLat) }
    var centerLon by remember(metar.icaoId) { mutableDoubleStateOf(homeLon) }
    var zoom by remember(metar.icaoId) { mutableDoubleStateOf(13.8) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }
    var tileRevision by remember { mutableIntStateOf(0) }
    val screenDensity = LocalDensity.current.density.toDouble().coerceAtLeast(1.0)

    val latestRunways by rememberUpdatedState(uiState.mapRunways)
    val latestNearby by rememberUpdatedState(uiState.nearbyStations)
    val latestOnRunwayRef by rememberUpdatedState(onSelectRunwayRef)
    val latestOnStation by rememberUpdatedState(onSelectStation)

    val visibleTiles = remember(centerLat, centerLon, zoom, canvasSize, uiState.mapLayerMode, screenDensity) {
        if (uiState.mapLayerMode == MapLayerMode.DIAGRAM || canvasSize.width == 0 || canvasSize.height == 0) {
            emptyList()
        } else {
            computeVisibleTiles(
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                viewportWidth = canvasSize.width.toDouble(),
                viewportHeight = canvasSize.height.toDouble(),
                densityScale = screenDensity,
            )
        }
    }

    // Fetch missing tiles asynchronously in parallel on Dispatchers.IO
    LaunchedEffect(visibleTiles, uiState.mapLayerMode) {
        if (uiState.mapLayerMode == MapLayerMode.DIAGRAM) return@LaunchedEffect
        visibleTiles.forEach { tile ->
            if (MapTileCache.getCached(uiState.mapLayerMode, tile.z, tile.x, tile.y) == null &&
                !MapTileCache.isFailed(uiState.mapLayerMode, tile.z, tile.x, tile.y)
            ) {
                launch {
                    val loaded = MapTileCache.fetchTile(uiState.mapLayerMode, tile.z, tile.x, tile.y)
                    if (loaded != null) {
                        tileRevision++
                    }
                }
            }
        }
    }

    val crosswind = remember(metar, uiState.selectedRunwayHeadingDeg) {
        MetarDecoderEngine.calculateCrosswind(metar, uiState.selectedRunwayHeadingDeg)
    }
    val runwayEnds = uiState.activeAirport?.runwayEnds.orEmpty()
    val selectedRunwayEnd = runwayEnds.firstOrNull { it.id == uiState.selectedRunwayId }
    val selectedGeometry = uiState.mapRunways.firstOrNull { geom ->
        uiState.selectedRunwayId != null && geom.ref.split("/").any {
            it.equals(uiState.selectedRunwayId, ignoreCase = true)
        }
    }

    val badgeTextPaint = remember {
        Paint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.MONOSPACE
            isFakeBoldText = true
            textAlign = Paint.Align.CENTER
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .clipToBounds()
            .testTag("map_screen_root"),
    ) {
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .onSizeChanged { canvasSize = it }
                .pointerInput(metar.icaoId, screenDensity) {
                    detectTransformGestures { _, pan, gestureZoom, _ ->
                        val nextZoom = (zoom + log2(gestureZoom.toDouble())).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
                        val world = latLonToWorld(centerLat, centerLon, nextZoom, screenDensity)
                        val shifted = worldToLatLon(world.x - pan.x, world.y - pan.y, nextZoom, screenDensity)
                        centerLat = shifted.first.coerceIn(-85.0, 85.0)
                        centerLon = wrapLongitude(shifted.second)
                        zoom = nextZoom
                    }
                }
                .pointerInput(metar.icaoId, screenDensity) {
                    detectTapGestures(
                        onDoubleTap = {
                            zoom = (zoom + 1.0).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM)
                        },
                        onTap = { tapOffset ->
                            val w = canvasSize.width.toDouble()
                            val h = canvasSize.height.toDouble()
                            if (w <= 0 || h <= 0) return@detectTapGestures

                            // 1. Check nearby METAR station pins
                            val tappedStation = latestNearby.firstOrNull { st ->
                                if (st.icaoId.equals(metar.icaoId, ignoreCase = true)) return@firstOrNull false
                                if (st.lat == 0.0 && st.lon == 0.0) return@firstOrNull false
                                val screen = latLonToScreen(st.lat, st.lon, centerLat, centerLon, zoom, w, h, screenDensity)
                                hypot(tapOffset.x - screen.x, tapOffset.y - screen.y) <= 44f
                            }
                            if (tappedStation != null) {
                                latestOnStation(tappedStation.icaoId)
                                return@detectTapGestures
                            }

                            // 2. Check runway segments
                            var bestRef: String? = null
                            var bestDist = Float.MAX_VALUE
                            latestRunways.forEach { rwy ->
                                val screenPts = rwy.points.map { pt ->
                                    latLonToScreen(pt.lat, pt.lon, centerLat, centerLon, zoom, w, h, screenDensity)
                                }
                                for (i in 0 until screenPts.lastIndex) {
                                    val d = distanceToSegment(
                                        px = tapOffset.x,
                                        py = tapOffset.y,
                                        ax = screenPts[i].x,
                                        ay = screenPts[i].y,
                                        bx = screenPts[i + 1].x,
                                        by = screenPts[i + 1].y,
                                    )
                                    if (d <= 48f && d < bestDist) {
                                        bestDist = d
                                        bestRef = rwy.ref
                                    }
                                }
                            }
                            bestRef?.let { latestOnRunwayRef(it) }
                        },
                    )
                }
                .testTag("airport_map_canvas"),
        ) {
            // Read tileRevision so Canvas redraws as soon as any tile finishes decoding
            @Suppress("UNUSED_VARIABLE")
            val rev = tileRevision

            val w = size.width.toDouble()
            val h = size.height.toDouble()

            // Base obsidian backdrop
            drawRect(color = ObsidianCanvas)

            // Draw subtle grid underneath tiles (or primary backdrop in Diagram mode)
            drawCockpitGrid(
                homeLat = homeLat,
                homeLon = homeLon,
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                showRangeRings = uiState.mapLayerMode == MapLayerMode.DIAGRAM,
                textPaint = badgeTextPaint,
            )

            // Draw Satellite or Dark Map tiles when not in Diagram mode
            if (uiState.mapLayerMode != MapLayerMode.DIAGRAM) {
                drawMapTiles(
                    mode = uiState.mapLayerMode,
                    centerLat = centerLat,
                    centerLon = centerLon,
                    zoom = zoom,
                    viewportWidth = w,
                    viewportHeight = h,
                )
                if (uiState.mapLayerMode == MapLayerMode.SATELLITE) {
                    // Subtle obsidian glaze so cyan runway overlays pop sharply against aerial imagery
                    drawRect(color = ObsidianCanvas.copy(alpha = 0.22f))
                }
            }

            // Draw airport physical runways + threshold end pills
            drawAirportRunways(
                runways = uiState.mapRunways,
                selectedRunwayId = uiState.selectedRunwayId,
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                viewportWidth = w,
                viewportHeight = h,
                textPaint = badgeTextPaint,
            )

            // Draw nearby METAR station markers colored by flight category
            drawNearbyStationPins(
                activeIcao = metar.icaoId,
                nearby = uiState.nearbyStations,
                centerLat = centerLat,
                centerLon = centerLon,
                zoom = zoom,
                viewportWidth = w,
                viewportHeight = h,
                textPaint = badgeTextPaint,
            )

            // Draw active airport beacon
            val airportScreen = latLonToScreen(homeLat, homeLon, centerLat, centerLon, zoom, w, h, screenDensity)
            val fltColor = flightCategoryAccent(metar.flightCategory)
            drawCircle(
                color = fltColor.copy(alpha = 0.22f),
                radius = 16.dp.toPx(),
                center = airportScreen,
            )
            drawCircle(
                color = fltColor,
                radius = 5.5.dp.toPx(),
                center = airportScreen,
            )
            drawCircle(
                color = ObsidianCanvas,
                radius = 5.5.dp.toPx(),
                center = airportScreen,
                style = Stroke(width = 1.6.dp.toPx()),
            )

            // Draw top-left live Wind Vector Compass HUD right on the map
            drawMapWindCompassBadge(
                metar = metar,
                textPaint = badgeTextPaint,
            )
        }

        // Top-right Layer Mode Selector (Satellite / Dark Map / Diagram)
        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 12.dp, end = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (uiState.isLoadingMapRunways) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MidnightGlass.copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, GlassBorder),
                ) {
                    Box(modifier = Modifier.padding(8.dp)) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(16.dp),
                            strokeWidth = 2.dp,
                            color = AvionicsCyan,
                        )
                    }
                }
            }

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MidnightGlass.copy(alpha = 0.92f),
                border = BorderStroke(1.dp, GlassBorder),
            ) {
                Row(
                    modifier = Modifier.padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    MapLayerMode.entries.forEach { mode ->
                        val selected = uiState.mapLayerMode == mode
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    MapTileCache.clearFailures()
                                    onSelectLayerMode(mode)
                                }
                                .testTag("map_layer_${mode.id}"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) AvionicsCyanContainer else ObsidianCanvas.copy(alpha = 0.5f),
                            border = BorderStroke(
                                1.dp,
                                if (selected) AvionicsCyan else GlassBorder.copy(alpha = 0.4f),
                            ),
                        ) {
                            Text(
                                text = mode.label,
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) AvionicsCyan else SlateMuted,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                            )
                        }
                    }
                }
            }
        }

        // Right-side Zoom & Recenter Cockpit Buttons
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            MapControlButton(
                icon = Icons.Filled.Add,
                contentDescription = stringResource(R.string.map_zoom_in),
                testTagName = "map_zoom_in_button",
                onClick = { zoom = (zoom + 1.0).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM) },
            )
            MapControlButton(
                icon = Icons.Filled.Remove,
                contentDescription = stringResource(R.string.map_zoom_out),
                testTagName = "map_zoom_out_button",
                onClick = { zoom = (zoom - 1.0).coerceIn(MIN_MAP_ZOOM, MAX_MAP_ZOOM) },
            )
            MapControlButton(
                icon = Icons.Filled.MyLocation,
                contentDescription = stringResource(R.string.map_recenter),
                testTagName = "map_recenter_button",
                accent = true,
                onClick = {
                    centerLat = homeLat
                    centerLon = homeLon
                    zoom = 14.0
                },
            )
        }

        // Bottom Runway & Live Crosswind HUD Overlay
        CockpitGlassCard(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp)
                .testTag("map_runway_hud"),
            highlighted = true,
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
                            text = metar.icaoId,
                            style = MaterialTheme.typography.titleLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        FlightCategoryPill(category = metar.flightCategory, compact = true)
                    }
                    Text(
                        text = metar.stationName,
                        style = MaterialTheme.typography.bodySmall,
                        color = SlateMuted,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                val isTailwind = crosswind.headwindKt < -0.5
                Column(horizontalAlignment = Alignment.End) {
                    val rwyTitle = uiState.selectedRunwayId?.let { "RWY $it" }
                        ?: "HDG ${uiState.selectedRunwayHeadingDeg.toString().padStart(3, '0')}°"
                    Text(
                        text = rwyTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = AvionicsCyan,
                    )
                    val hwLabel = when {
                        crosswind.isCalm -> "Calm wind"
                        crosswind.isVariable ->
                            "VRB ${WeatherFormatters.formatWindSpeed(crosswind.crosswindKt, preferences.windUnit)}"
                        else -> {
                            val hwText = "${if (isTailwind) "TW" else "HW"} ${
                                WeatherFormatters.formatWindSpeed(abs(crosswind.headwindKt), preferences.windUnit)
                            }"
                            val xwDir = if (crosswind.crosswindFromRight) "R" else "L"
                            val xwText = "XW ${
                                WeatherFormatters.formatWindSpeed(crosswind.crosswindKt, preferences.windUnit)
                            } $xwDir"
                            "$hwText · $xwText"
                        }
                    }
                    Text(
                        text = hwLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = when {
                            isTailwind -> IfrCrimson
                            crosswind.crosswindKt >= 10.0 -> CockpitAmber
                            else -> VfrEmerald
                        },
                    )
                }
            }

            val rwyLength = selectedRunwayEnd?.lengthFt ?: selectedGeometry?.lengthFt
            val rwyWidth = selectedRunwayEnd?.widthFt ?: selectedGeometry?.widthFt
            val rwySurface = selectedRunwayEnd?.surface ?: selectedGeometry?.surface
            val dimInfo = buildString {
                if (rwyLength != null) {
                    append("${String.format(Locale.US, "%,d", rwyLength)} ft")
                    if (rwyWidth != null) append(" × $rwyWidth ft")
                }
                if (!rwySurface.isNullOrBlank()) {
                    if (isNotEmpty()) append(" · ")
                    append(rwySurface)
                }
                if (uiState.mapRunways.isNotEmpty() && uiState.mapRunways.all { it.isEstimated }) {
                    if (isNotEmpty()) append(" · ")
                    append("Published runway bearings")
                }
            }
            if (dimInfo.isNotEmpty()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = dimInfo,
                    style = MaterialTheme.typography.labelSmall,
                    color = SlateMuted,
                )
            }

            if (runwayEnds.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    runwayEnds.forEach { rwy ->
                        val selected = uiState.selectedRunwayId == rwy.id
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectRunway(rwy) }
                                .testTag("map_runway_chip_${rwy.id}"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) AvionicsCyanContainer else CockpitPanel,
                            border = BorderStroke(1.dp, if (selected) AvionicsCyan else GlassBorder),
                        ) {
                            Text(
                                text = "RWY ${rwy.id}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) AvionicsCyan else MaterialTheme.colorScheme.onSurface,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            } else if (uiState.mapRunways.isNotEmpty()) {
                Spacer(modifier = Modifier.height(10.dp))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    uiState.mapRunways.forEach { geom ->
                        val selected = uiState.selectedRunwayId != null &&
                            geom.ref.split("/").any { it.equals(uiState.selectedRunwayId, ignoreCase = true) }
                        Surface(
                            modifier = Modifier
                                .clip(RoundedCornerShape(10.dp))
                                .clickable { onSelectRunwayRef(geom.ref) }
                                .testTag("map_geom_chip_${geom.ref}"),
                            shape = RoundedCornerShape(10.dp),
                            color = if (selected) AvionicsCyanContainer else CockpitPanel,
                            border = BorderStroke(1.dp, if (selected) AvionicsCyan else GlassBorder),
                        ) {
                            Text(
                                text = "RWY ${geom.ref}",
                                style = MaterialTheme.typography.labelMedium,
                                color = if (selected) AvionicsCyan else MaterialTheme.colorScheme.onSurface,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapControlButton(
    icon: ImageVector,
    contentDescription: String,
    testTagName: String,
    accent: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MidnightGlass.copy(alpha = 0.92f),
        border = BorderStroke(1.dp, if (accent) AvionicsCyan.copy(alpha = 0.65f) else GlassBorder),
    ) {
        IconButton(
            onClick = onClick,
            modifier = Modifier
                .size(48.dp)
                .testTag(testTagName),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (accent) AvionicsCyan else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}

private fun DrawScope.drawCockpitGrid(
    homeLat: Double,
    homeLon: Double,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    showRangeRings: Boolean,
    textPaint: Paint,
) {
    val dScale = density.toDouble().coerceAtLeast(1.0)
    val home = latLonToScreen(homeLat, homeLon, centerLat, centerLon, zoom, size.width.toDouble(), size.height.toDouble(), dScale)
    val stepPx = 56.dp.toPx()
    val ox = ((home.x % stepPx) + stepPx) % stepPx
    val oy = ((home.y % stepPx) + stepPx) % stepPx
    val gridColor = GlassBorder.copy(alpha = if (showRangeRings) 0.45f else 0.25f)

    var x = ox
    while (x < size.width) {
        drawLine(gridColor, Offset(x, 0f), Offset(x, size.height), strokeWidth = 1f)
        x += stepPx
    }
    var y = oy
    while (y < size.height) {
        drawLine(gridColor, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
        y += stepPx
    }

    if (showRangeRings) {
        val mpp = metersPerPixel(homeLat, zoom, dScale)
        val dash = PathEffect.dashPathEffect(floatArrayOf(10f, 10f), 0f)
        listOf(0.5, 1.0, 2.0, 4.0).forEach { nm ->
            val rPx = ((nm * 1852.0) / mpp).toFloat()
            if (rPx in 36f..(size.maxDimension * 1.25f)) {
                drawCircle(
                    color = AvionicsCyan.copy(alpha = 0.22f),
                    radius = rPx,
                    center = home,
                    style = Stroke(width = 1.2.dp.toPx(), pathEffect = dash),
                )
                textPaint.color = SlateMuted.toArgb()
                textPaint.textSize = 10.dp.toPx()
                drawContext.canvas.nativeCanvas.drawText(
                    "$nm NM",
                    home.x,
                    home.y - rPx + 14.dp.toPx(),
                    textPaint,
                )
            }
        }
    }
}

private fun DrawScope.drawMapTiles(
    mode: MapLayerMode,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    viewportWidth: Double,
    viewportHeight: Double,
) {
    val dScale = density.toDouble().coerceAtLeast(1.0)
    val tilePx = TILE_SIZE * dScale
    val tileZoom = zoom.roundToInt().coerceIn(MIN_MAP_ZOOM.toInt(), MAX_MAP_ZOOM.toInt())
    val scaleFactor = 2.0.pow(zoom - tileZoom)
    val tileScreenSize = tilePx * scaleFactor
    val maxIndex = 1 shl tileZoom

    val centerWorld = latLonToWorld(centerLat, centerLon, tileZoom.toDouble(), dScale)
    val minTx = floor((centerWorld.x - (viewportWidth / 2.0) / scaleFactor) / tilePx).toInt()
    val maxTx = floor((centerWorld.x + (viewportWidth / 2.0) / scaleFactor) / tilePx).toInt()
    val minTy = floor((centerWorld.y - (viewportHeight / 2.0) / scaleFactor) / tilePx).toInt()
    val maxTy = floor((centerWorld.y + (viewportHeight / 2.0) / scaleFactor) / tilePx).toInt()

    val dstSizePx = ceil(tileScreenSize + 1.0).toInt()

    for (tx in minTx..maxTx) {
        for (ty in minTy..maxTy) {
            if (ty < 0 || ty >= maxIndex) continue
            val wrappedX = ((tx % maxIndex) + maxIndex) % maxIndex
            val screenX = (viewportWidth / 2.0 + (tx * tilePx - centerWorld.x) * scaleFactor).roundToInt()
            val screenY = (viewportHeight / 2.0 + (ty * tilePx - centerWorld.y) * scaleFactor).roundToInt()

            val bitmap = MapTileCache.getCached(mode, tileZoom, wrappedX, ty)
            if (bitmap != null) {
                drawImage(
                    image = bitmap,
                    dstOffset = IntOffset(screenX, screenY),
                    dstSize = IntSize(dstSizePx, dstSizePx),
                )
            }
        }
    }
}

private fun DrawScope.drawAirportRunways(
    runways: List<MapRunwayGeometry>,
    selectedRunwayId: String?,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    viewportWidth: Double,
    viewportHeight: Double,
    textPaint: Paint,
) {
    val dScale = density.toDouble().coerceAtLeast(1.0)
    val mpp = metersPerPixel(centerLat, zoom, dScale)
    val dashEffect = PathEffect.dashPathEffect(floatArrayOf(14f, 14f), 0f)

    runways.forEach { rwy ->
        if (rwy.points.size < 2) return@forEach
        val pts = rwy.points.map { pt ->
            latLonToScreen(pt.lat, pt.lon, centerLat, centerLon, zoom, viewportWidth, viewportHeight, dScale)
        }

        val ends = rwy.ref.split("/").map { it.trim().uppercase() }
        val isSelected = selectedRunwayId != null &&
            (selectedRunwayId.equals(rwy.ref, ignoreCase = true) ||
                ends.any { it.equals(selectedRunwayId, ignoreCase = true) })

        val widthMeters = (rwy.widthFt ?: 150) * 0.3048
        val stripWidthPx = (widthMeters / mpp).toFloat().coerceIn(
            if (isSelected) 12.dp.toPx() else 9.dp.toPx(),
            36.dp.toPx(),
        )

        val path = Path().apply {
            moveTo(pts.first().x, pts.first().y)
            for (i in 1 until pts.size) {
                lineTo(pts[i].x, pts[i].y)
            }
        }

        // Glow halo on selected runway
        if (isSelected) {
            drawPath(
                path = path,
                color = AvionicsCyan.copy(alpha = 0.34f),
                style = Stroke(width = stripWidthPx + 10.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round),
            )
        }

        // Outer border outline
        drawPath(
            path = path,
            color = if (isSelected) AvionicsCyan else SlateMuted.copy(alpha = 0.9f),
            style = Stroke(width = stripWidthPx + 3.dp.toPx(), cap = StrokeCap.Butt, join = StrokeJoin.Round),
        )

        // Runway pavement core
        drawPath(
            path = path,
            color = if (isSelected) Color(0xFF0E3446) else Color(0xFF152033),
            style = Stroke(width = stripWidthPx, cap = StrokeCap.Butt, join = StrokeJoin.Round),
        )

        // Dashed white centerline
        drawPath(
            path = path,
            color = Color.White.copy(alpha = if (isSelected) 0.95f else 0.7f),
            style = Stroke(
                width = (stripWidthPx * 0.12f).coerceIn(1.5.dp.toPx(), 3.dp.toPx()),
                pathEffect = dashEffect,
            ),
        )

        // Runway threshold end pills
        val start = pts.first()
        val end = pts.last()
        val dx = end.x - start.x
        val dy = end.y - start.y
        val len = hypot(dx, dy)
        if (len >= 28.dp.toPx() && ends.isNotEmpty()) {
            val ux = dx / len
            val uy = dy / len
            val offset = 18.dp.toPx()

            if (ends[0].isNotBlank()) {
                val endHighlighted = isSelected && (
                    selectedRunwayId.equals(ends[0], ignoreCase = true) ||
                        selectedRunwayId.equals(rwy.ref, ignoreCase = true)
                    )
                drawPillLabel(
                    text = ends[0],
                    center = Offset(start.x - ux * offset, start.y - uy * offset),
                    highlighted = endHighlighted,
                    highlightColor = AvionicsCyan,
                    textPaint = textPaint,
                )
            }
            if (ends.size >= 2 && ends[1].isNotBlank()) {
                val endHighlighted = isSelected && selectedRunwayId.equals(ends[1], ignoreCase = true)
                drawPillLabel(
                    text = ends[1],
                    center = Offset(end.x + ux * offset, end.y + uy * offset),
                    highlighted = endHighlighted,
                    highlightColor = AvionicsCyan,
                    textPaint = textPaint,
                )
            }
        }
    }
}

private fun DrawScope.drawNearbyStationPins(
    activeIcao: String,
    nearby: List<NearbyStationSummary>,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    viewportWidth: Double,
    viewportHeight: Double,
    textPaint: Paint,
) {
    val dScale = density.toDouble().coerceAtLeast(1.0)
    nearby.forEach { st ->
        if (st.icaoId.equals(activeIcao, ignoreCase = true)) return@forEach
        if (st.lat == 0.0 && st.lon == 0.0) return@forEach

        val pos = latLonToScreen(st.lat, st.lon, centerLat, centerLon, zoom, viewportWidth, viewportHeight, dScale)
        if (pos.x < -40f || pos.x > size.width + 40f || pos.y < -40f || pos.y > size.height + 40f) return@forEach

        val color = flightCategoryAccent(st.flightCategory)
        drawCircle(color = color, radius = 6.dp.toPx(), center = pos)
        drawCircle(
            color = ObsidianCanvas,
            radius = 6.dp.toPx(),
            center = pos,
            style = Stroke(width = 1.8.dp.toPx()),
        )
        drawPillLabel(
            text = st.icaoId,
            center = Offset(pos.x, pos.y - 18.dp.toPx()),
            highlighted = false,
            highlightColor = color,
            textPaint = textPaint,
        )
    }
}

private fun DrawScope.drawMapWindCompassBadge(
    metar: DecodedMetar,
    textPaint: Paint,
) {
    val speed = metar.windSpeedKt ?: return
    if (speed <= 0 || metar.isWindVariable || metar.windDirDeg == null) return

    val cx = 42.dp.toPx()
    val cy = 44.dp.toPx()
    val r = 24.dp.toPx()
    val hasGust = metar.windGustKt != null && metar.windGustKt > speed

    drawCircle(
        color = MidnightGlass.copy(alpha = 0.9f),
        radius = r,
        center = Offset(cx, cy),
    )
    drawCircle(
        color = if (hasGust) CockpitAmber.copy(alpha = 0.85f) else AvionicsCyan.copy(alpha = 0.75f),
        radius = r,
        center = Offset(cx, cy),
        style = Stroke(width = 1.6.dp.toPx()),
    )

    rotate(degrees = metar.windDirDeg.toFloat(), pivot = Offset(cx, cy)) {
        drawLine(
            color = AvionicsCyan,
            start = Offset(cx, cy - r + 5.dp.toPx()),
            end = Offset(cx, cy + r - 8.dp.toPx()),
            strokeWidth = 2.6.dp.toPx(),
            cap = StrokeCap.Round,
        )
        val arrowHead = Path().apply {
            moveTo(cx, cy + r - 4.dp.toPx())
            lineTo(cx - 5.5.dp.toPx(), cy + r - 13.dp.toPx())
            lineTo(cx + 5.5.dp.toPx(), cy + r - 13.dp.toPx())
            close()
        }
        drawPath(arrowHead, color = AvionicsCyan)
    }

    val label = buildString {
        append(metar.windDirDeg.toString().padStart(3, '0'))
        append("°/")
        append(speed)
        if (hasGust) append("G${metar.windGustKt}")
        append("KT")
    }
    drawPillLabel(
        text = label,
        center = Offset(cx, cy + r + 14.dp.toPx()),
        highlighted = false,
        highlightColor = if (hasGust) CockpitAmber else AvionicsCyan,
        textPaint = textPaint,
    )
}

private fun DrawScope.drawPillLabel(
    text: String,
    center: Offset,
    highlighted: Boolean,
    highlightColor: Color,
    textPaint: Paint,
) {
    textPaint.textSize = 11.dp.toPx()
    val textWidth = textPaint.measureText(text)
    val padH = 7.dp.toPx()
    val pillW = textWidth + padH * 2f
    val pillH = 20.dp.toPx()
    val topLeft = Offset(center.x - pillW / 2f, center.y - pillH / 2f)
    val corner = CornerRadius(6.dp.toPx(), 6.dp.toPx())

    drawRoundRect(
        color = if (highlighted) highlightColor else ObsidianCanvas.copy(alpha = 0.9f),
        topLeft = topLeft,
        size = Size(pillW, pillH),
        cornerRadius = corner,
    )
    drawRoundRect(
        color = if (highlighted) highlightColor else highlightColor.copy(alpha = 0.65f),
        topLeft = topLeft,
        size = Size(pillW, pillH),
        cornerRadius = corner,
        style = Stroke(width = 1.2.dp.toPx()),
    )

    textPaint.color = if (highlighted) ObsidianCanvas.toArgb() else Color(0xFFF1F5F9).toArgb()
    val baselineOffset = (textPaint.descent() + textPaint.ascent()) / 2f
    drawContext.canvas.nativeCanvas.drawText(
        text,
        center.x,
        center.y - baselineOffset,
        textPaint,
    )
}

private fun computeVisibleTiles(
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    viewportWidth: Double,
    viewportHeight: Double,
    densityScale: Double,
): List<TileCoord> {
    val tilePx = TILE_SIZE * densityScale
    val tileZoom = zoom.roundToInt().coerceIn(MIN_MAP_ZOOM.toInt(), MAX_MAP_ZOOM.toInt())
    val scaleFactor = 2.0.pow(zoom - tileZoom)
    val maxIndex = 1 shl tileZoom

    val centerWorld = latLonToWorld(centerLat, centerLon, tileZoom.toDouble(), densityScale)
    val minTx = floor((centerWorld.x - (viewportWidth / 2.0) / scaleFactor) / tilePx).toInt()
    val maxTx = floor((centerWorld.x + (viewportWidth / 2.0) / scaleFactor) / tilePx).toInt()
    val minTy = floor((centerWorld.y - (viewportHeight / 2.0) / scaleFactor) / tilePx).toInt()
    val maxTy = floor((centerWorld.y + (viewportHeight / 2.0) / scaleFactor) / tilePx).toInt()

    val coords = mutableListOf<TileCoord>()
    for (tx in minTx..maxTx) {
        for (ty in minTy..maxTy) {
            if (ty < 0 || ty >= maxIndex) continue
            val wrappedX = ((tx % maxIndex) + maxIndex) % maxIndex
            coords.add(TileCoord(tileZoom, wrappedX, ty))
        }
    }
    return coords
}

private data class WorldPoint(val x: Double, val y: Double)

private fun latLonToWorld(lat: Double, lon: Double, zoom: Double, densityScale: Double): WorldPoint {
    val scale = TILE_SIZE * densityScale * 2.0.pow(zoom)
    val x = ((lon + 180.0) / 360.0) * scale
    val sinLat = sin(Math.toRadians(lat)).coerceIn(-0.9999, 0.9999)
    val y = (0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)) * scale
    return WorldPoint(x, y)
}

private fun worldToLatLon(wx: Double, wy: Double, zoom: Double, densityScale: Double): Pair<Double, Double> {
    val scale = TILE_SIZE * densityScale * 2.0.pow(zoom)
    val lon = (wx / scale) * 360.0 - 180.0
    val n = PI - (2.0 * PI * wy) / scale
    val lat = Math.toDegrees(atan(0.5 * (exp(n) - exp(-n))))
    return lat to lon
}

private fun latLonToScreen(
    lat: Double,
    lon: Double,
    centerLat: Double,
    centerLon: Double,
    zoom: Double,
    viewportWidth: Double,
    viewportHeight: Double,
    densityScale: Double,
): Offset {
    val c = latLonToWorld(centerLat, centerLon, zoom, densityScale)
    val p = latLonToWorld(lat, lon, zoom, densityScale)
    return Offset(
        x = (viewportWidth / 2.0 + (p.x - c.x)).toFloat(),
        y = (viewportHeight / 2.0 + (p.y - c.y)).toFloat(),
    )
}

private fun metersPerPixel(lat: Double, zoom: Double, densityScale: Double): Double {
    return (156543.03392 * cos(Math.toRadians(lat))) / (2.0.pow(zoom) * densityScale)
}

private fun wrapLongitude(lon: Double): Double {
    var result = lon
    while (result > 180.0) result -= 360.0
    while (result < -180.0) result += 360.0
    return result
}

private fun distanceToSegment(
    px: Float,
    py: Float,
    ax: Float,
    ay: Float,
    bx: Float,
    by: Float,
): Float {
    val dx = bx - ax
    val dy = by - ay
    val lenSq = dx * dx + dy * dy
    if (lenSq == 0f) return hypot(px - ax, py - ay)
    val t = (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0f, 1f)
    return hypot(px - (ax + t * dx), py - (ay + t * dy))
}
