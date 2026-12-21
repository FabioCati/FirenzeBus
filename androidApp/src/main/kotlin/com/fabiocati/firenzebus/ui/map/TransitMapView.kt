package com.fabiocati.firenzebus.ui.map

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.fabiocati.firenzebus.shared.data.mock.FlorenceSeedData
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.Stop
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import com.fabiocati.firenzebus.shared.domain.model.UserLocation
import kotlin.math.abs
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

enum class MapRendererMode {
    MAPLIBRE_WITH_FALLBACK,
    EDITORIAL_VECTOR,
}

private const val STYLE_OPENFREEMAP_LIGHT = "https://tiles.openfreemap.org/styles/liberty"
private const val STYLE_OPENFREEMAP_DARK = "https://tiles.openfreemap.org/styles/dark"

private const val SOURCE_STOPS = "fb-stops-source"
private const val SOURCE_USER_LOCATION = "fb-user-location-source"
private const val SOURCE_BUSES = "fb-buses-source"

private const val LAYER_STOPS_HALO = "fb-stops-halo-layer"
private const val LAYER_STOPS = "fb-stops-layer"
private const val LAYER_STOPS_LABELS = "fb-stops-labels-layer"
private const val LAYER_USER_LOCATION_HALO = "fb-user-location-halo-layer"
private const val LAYER_USER_LOCATION_DOT = "fb-user-location-dot-layer"
private const val LAYER_BUSES_ESTIMATED_HALO = "fb-buses-estimated-halo-layer"
private const val LAYER_BUSES = "fb-buses-layer"
private const val LAYER_BUSES_LABELS = "fb-buses-labels-layer"

private const val MICRO_BLEND_DURATION_NS = 450_000_000L
private const val MICRO_BLEND_MAX_DEG = 0.00045 // ~50m: road-snap offsets ease smoothly, larger relocations dissolve
private const val CROSSFADE_DURATION_NS = 700_000_000L // 350ms soft fade-out -> relocate -> 350ms soft fade-in
private const val BUS_FRAME_STEP_NS = 33_000_000L // ~30 fps continuous road glide

private data class CrossFadeState(
    val oldLat: Double,
    val oldLon: Double,
    val startNs: Long,
)

// Zoom thresholds: initial & focused zoom levels always keep live buses clearly visible
private const val OVERVIEW_ZOOM = 14.4
private const val FOCUSED_STOP_ZOOM = 15.2
private const val MIN_ZOOM_BUSES = 13.8f
private const val MIN_ZOOM_STOPS = 14.8f
private const val MIN_ZOOM_STOP_LABELS = 15.0f

/**
 * Unified transit map abstraction.
 * Uses MapLibre Android SDK (OpenFreeMap vector tiles, zero API key) with zoom-gated stop markers
 * and live buses (no route polylines); cleanly falls back to [FlorenceVectorMap] when offline,
 * in Compose Previews, or if MapLibre style loading fails.
 */
@Composable
fun FlorenceTransitMap(
    stops: List<Stop>,
    lines: List<TransitLine>,
    buses: List<LiveBus>,
    selectedStopId: String?,
    selectedLineId: String?,
    busFilter: BusFilter,
    recenterTick: Int,
    onStopClick: (String) -> Unit,
    onBusClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    userLocation: UserLocation? = null,
    cameraFocusTick: Int = 0,
    mapContentPadding: PaddingValues = PaddingValues(0.dp),
    reducedMotion: Boolean = false,
    rendererMode: MapRendererMode = MapRendererMode.MAPLIBRE_WITH_FALLBACK,
) {
    val isPreview = LocalInspectionMode.current
    var mapLibreReady by remember { mutableStateOf(false) }
    var mapLibreFailed by remember { mutableStateOf(false) }

    val showMapLibre = !isPreview &&
        rendererMode == MapRendererMode.MAPLIBRE_WITH_FALLBACK &&
        !mapLibreFailed

    Box(modifier = modifier.fillMaxSize()) {
        if (!showMapLibre || !mapLibreReady) {
            FlorenceVectorMap(
                stops = stops,
                lines = lines,
                buses = buses,
                selectedStopId = selectedStopId,
                selectedLineId = selectedLineId,
                busFilter = busFilter,
                recenterTick = recenterTick,
                onStopClick = onStopClick,
                onBusClick = onBusClick,
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (showMapLibre) {
            MapLibreFlorenceHost(
                stops = stops,
                lines = lines,
                buses = buses,
                selectedStopId = selectedStopId,
                selectedLineId = selectedLineId,
                busFilter = busFilter,
                recenterTick = recenterTick,
                userLocation = userLocation,
                cameraFocusTick = cameraFocusTick,
                mapContentPadding = mapContentPadding,
                reducedMotion = reducedMotion,
                onStopClick = onStopClick,
                onBusClick = onBusClick,
                onStyleReady = { mapLibreReady = true },
                onStyleFailed = { mapLibreFailed = true },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MapLibreFlorenceHost(
    stops: List<Stop>,
    lines: List<TransitLine>,
    buses: List<LiveBus>,
    selectedStopId: String?,
    selectedLineId: String?,
    busFilter: BusFilter,
    recenterTick: Int,
    userLocation: UserLocation?,
    cameraFocusTick: Int,
    mapContentPadding: PaddingValues,
    reducedMotion: Boolean,
    onStopClick: (String) -> Unit,
    onBusClick: (String) -> Unit,
    onStyleReady: () -> Unit,
    onStyleFailed: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val density = LocalDensity.current
    val layoutDirection = LocalLayoutDirection.current
    val colors = LocalFirenzeColors.current
    val isDark = colors.isDark

    val currentOnStopClick by rememberUpdatedState(onStopClick)
    val currentOnBusClick by rememberUpdatedState(onBusClick)
    val currentStops by rememberUpdatedState(stops)
    val currentLines by rememberUpdatedState(lines)
    val currentBuses by rememberUpdatedState(buses)
    val currentSelectedStopId by rememberUpdatedState(selectedStopId)
    val currentSelectedLineId by rememberUpdatedState(selectedLineId)
    val currentBusFilter by rememberUpdatedState(busFilter)
    val currentUserLocation by rememberUpdatedState(userLocation)
    val currentCameraFocusTick by rememberUpdatedState(cameraFocusTick)

    val padLeftPx by rememberUpdatedState(with(density) { mapContentPadding.calculateLeftPadding(layoutDirection).toPx().toDouble() })
    val padTopPx by rememberUpdatedState(with(density) { mapContentPadding.calculateTopPadding().toPx().toDouble() })
    val padRightPx by rememberUpdatedState(with(density) { mapContentPadding.calculateRightPadding(layoutDirection).toPx().toDouble() })
    val padBottomPx by rememberUpdatedState(with(density) { mapContentPadding.calculateBottomPadding().toPx().toDouble() })

    var mapRef by remember { mutableStateOf<MapLibreMap?>(null) }
    var styleReady by remember { mutableStateOf(false) }
    var busesZoomVisible by remember { mutableStateOf(true) }
    var lastHandledStopId by remember { mutableStateOf(selectedStopId) }
    var lastHandledFocusTick by remember { mutableIntStateOf(0) }
    var lastHandledRecenterTick by remember { mutableIntStateOf(recenterTick) }
    val renderedBusCoords = remember { mutableMapOf<String, Pair<Double, Double>>() }
    val microBlendOffsets = remember { mutableMapOf<String, Triple<Double, Double, Long>>() }
    val crossFades = remember { mutableMapOf<String, CrossFadeState>() }

    val mapView = remember {
        runCatching {
            val options = MapLibreMapOptions.createFromAttributes(context, null)
                .textureMode(true)
            MapView(context, options).apply { onCreate(null) }
        }.onFailure { onStyleFailed() }.getOrNull()
    }

    if (mapView == null) return

    DisposableEffect(lifecycleOwner, mapView) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { mapView.onDestroy() }
        }
    }

    // Apply light/dark OpenFreeMap style when theme changes
    LaunchedEffect(mapRef, isDark) {
        val map = mapRef ?: return@LaunchedEffect
        styleReady = false
        val styleUrl = if (isDark) STYLE_OPENFREEMAP_DARK else STYLE_OPENFREEMAP_LIGHT
        map.setStyle(Style.Builder().fromUri(styleUrl)) { style ->
            if (!style.isFullyLoaded) return@setStyle
            setupTransitLayers(style, isDark)
            updateStopsGeoJson(style, currentStops, currentSelectedStopId)
            updateUserLocationGeoJson(style, currentUserLocation)
            renderedBusCoords.clear()
            currentBuses.forEach { b -> renderedBusCoords[b.id] = b.position.latitude to b.position.longitude }
            updateBusesGeoJson(style, currentLines, currentBuses, currentSelectedLineId, currentBusFilter)
            styleReady = true
            onStyleReady()
        }
    }

    // Update stops GeoJSON only when stops or selectedStopId changes
    LaunchedEffect(mapRef, styleReady, stops, selectedStopId) {
        if (!styleReady) return@LaunchedEffect
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        updateStopsGeoJson(style, stops, selectedStopId)
    }

    // Update user blue dot GeoJSON when device location updates
    LaunchedEffect(mapRef, styleReady, userLocation) {
        if (!styleReady) return@LaunchedEffect
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        updateUserLocationGeoJson(style, userLocation)
    }

    // Lightweight redraw when line filter/selection changes without restarting the motion coroutine
    LaunchedEffect(mapRef, styleReady, lines, selectedLineId, busFilter) {
        if (!styleReady) return@LaunchedEffect
        val style = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect
        updateBusesGeoJson(
            style = style,
            lines = lines,
            buses = buses,
            selectedLineId = selectedLineId,
            filter = busFilter,
            coordOverrides = renderedBusCoords.ifEmpty { null },
            nowEpochSeconds = System.currentTimeMillis() / 1000.0,
        )
    }

    // Continuous 30fps road-following animation along official GTFS shapes (paused when zoomed out or reducedMotion)
    LaunchedEffect(mapRef, styleReady, buses, reducedMotion, busesZoomVisible) {
        if (!styleReady) return@LaunchedEffect
        val initialStyle = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return@LaunchedEffect

        val initNowSec = System.currentTimeMillis() / 1000.0
        val initNowNs = System.nanoTime()

        if (reducedMotion) {
            microBlendOffsets.clear()
            crossFades.clear()
            renderedBusCoords.clear()
            buses.forEach { b -> renderedBusCoords[b.id] = b.position.latitude to b.position.longitude }
            updateBusesGeoJson(
                initialStyle,
                currentLines,
                buses,
                currentSelectedLineId,
                currentBusFilter,
                renderedBusCoords,
                null,
                initNowSec,
            )
            return@LaunchedEffect
        }

        // Handle residual snapshot deltas: <=50m micro-blends smoothly; >50m relocations dissolve cleanly
        // (never flying diagonally across buildings)
        if (renderedBusCoords.isNotEmpty() && busesZoomVisible) {
            for (bus in buses) {
                val prev = renderedBusCoords[bus.id] ?: continue
                val target = bus.waypointAt(initNowSec)
                val dLat = prev.first - target.latitude
                val dLon = prev.second - target.longitude
                val maxDelta = maxOf(abs(dLat), abs(dLon))
                when {
                    maxDelta <= 0.00001 -> {
                        microBlendOffsets.remove(bus.id)
                        crossFades.remove(bus.id)
                    }
                    maxDelta <= MICRO_BLEND_MAX_DEG -> {
                        microBlendOffsets[bus.id] = Triple(dLat, dLon, initNowNs)
                        crossFades.remove(bus.id)
                    }
                    else -> {
                        crossFades[bus.id] = CrossFadeState(prev.first, prev.second, initNowNs)
                        microBlendOffsets.remove(bus.id)
                    }
                }
            }
        }
        val activeIds = buses.mapTo(HashSet(buses.size)) { it.id }
        renderedBusCoords.keys.retainAll(activeIds)
        microBlendOffsets.keys.retainAll(activeIds)
        crossFades.keys.retainAll(activeIds)

        fun renderAt(nowSec: Double, nowNs: Long): Boolean {
            val activeStyle = mapRef?.style?.takeIf { it.isFullyLoaded } ?: return false
            var anyActiveMotion = false
            val frameCoords = HashMap<String, Pair<Double, Double>>(buses.size)
            var opacityOverrides: HashMap<String, Double>? = null

            for (bus in buses) {
                val track = bus.motionTrack
                val pt = bus.waypointAt(nowSec)
                if (track != null && track.isMovingAt(nowSec)) {
                    anyActiveMotion = true
                }
                var lat = pt.latitude
                var lon = pt.longitude

                val cf = crossFades[bus.id]
                if (cf != null) {
                    val elapsedNs = (nowNs - cf.startNs).coerceAtLeast(0L)
                    if (elapsedNs < CROSSFADE_DURATION_NS) {
                        val t = elapsedNs.toDouble() / CROSSFADE_DURATION_NS.toDouble()
                        val alpha = if (t < 0.5) {
                            lat = cf.oldLat
                            lon = cf.oldLon
                            (1.0 - t * 2.0).coerceIn(0.0, 1.0)
                        } else {
                            ((t - 0.5) * 2.0).coerceIn(0.0, 1.0)
                        }
                        if (opacityOverrides == null) opacityOverrides = HashMap()
                        opacityOverrides[bus.id] = alpha
                        anyActiveMotion = true
                    } else {
                        crossFades.remove(bus.id)
                    }
                } else {
                    val blend = microBlendOffsets[bus.id]
                    if (blend != null) {
                        val elapsedNs = (nowNs - blend.third).coerceAtLeast(0L)
                        if (elapsedNs < MICRO_BLEND_DURATION_NS) {
                            val t = elapsedNs.toDouble() / MICRO_BLEND_DURATION_NS.toDouble()
                            val remaining = (1.0 - t) * (1.0 - t)
                            lat += blend.first * remaining
                            lon += blend.second * remaining
                            anyActiveMotion = true
                        } else {
                            microBlendOffsets.remove(bus.id)
                        }
                    }
                }

                frameCoords[bus.id] = lat to lon
                renderedBusCoords[bus.id] = lat to lon
            }
            updateBusesGeoJson(
                style = activeStyle,
                lines = currentLines,
                buses = buses,
                selectedLineId = currentSelectedLineId,
                filter = currentBusFilter,
                coordOverrides = frameCoords,
                opacityMultipliers = opacityOverrides,
                nowEpochSeconds = nowSec,
            )
            return anyActiveMotion
        }

        // Draw one immediate frame so filters & snapshot updates reflect instantaneously
        val hasMotion = renderAt(initNowSec, initNowNs)
        if (!busesZoomVisible || !hasMotion) return@LaunchedEffect

        // Continuous constant-velocity road glide (~30fps) with zero stop-and-go pauses
        var lastDrawNs = -1L
        while (true) {
            val keepRunning = withFrameNanos { frameNs ->
                if (lastDrawNs >= 0L && (frameNs - lastDrawNs) < BUS_FRAME_STEP_NS) {
                    return@withFrameNanos true
                }
                lastDrawNs = frameNs
                renderAt(System.currentTimeMillis() / 1000.0, System.nanoTime())
            }
            if (!keepRunning) break
        }
    }

    // Fallback recenter to Florence when GPS is unavailable (still zoomed enough to see live buses)
    LaunchedEffect(mapRef, recenterTick) {
        val map = mapRef ?: return@LaunchedEffect
        if (recenterTick == lastHandledRecenterTick) return@LaunchedEffect
        lastHandledRecenterTick = recenterTick
        lastHandledStopId = selectedStopId
        lastHandledFocusTick = cameraFocusTick
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(
                        LatLng(
                            FlorenceSeedData.FLORENCE_CENTER.latitude,
                            FlorenceSeedData.FLORENCE_CENTER.longitude,
                        ),
                    )
                    .zoom(OVERVIEW_ZOOM)
                    .padding(padLeftPx, padTopPx, padRightPx, padBottomPx)
                    .build(),
            ),
            450,
        )
    }

    // Zoom in close (with buses and stops clearly visible) when nearest stop is auto-selected
    // or user selects a stop from search, favorites, timeline, or map tap
    LaunchedEffect(mapRef, selectedStopId, cameraFocusTick, stops.size) {
        val map = mapRef ?: return@LaunchedEffect
        val stopChanged = selectedStopId != lastHandledStopId
        val focusRequested = cameraFocusTick != lastHandledFocusTick
        if (!stopChanged && !focusRequested) return@LaunchedEffect
        val targetStop = stops.firstOrNull { it.id == selectedStopId } ?: return@LaunchedEffect
        lastHandledStopId = selectedStopId
        lastHandledFocusTick = cameraFocusTick
        val targetZoom = maxOf(map.cameraPosition.zoom, FOCUSED_STOP_ZOOM)
        busesZoomVisible = targetZoom >= MIN_ZOOM_BUSES - 0.25
        map.animateCamera(
            CameraUpdateFactory.newCameraPosition(
                CameraPosition.Builder()
                    .target(LatLng(targetStop.location.latitude, targetStop.location.longitude))
                    .zoom(targetZoom)
                    .padding(padLeftPx, padTopPx, padRightPx, padBottomPx)
                    .build(),
            ),
            450,
        )
    }

    AndroidView(
        factory = {
            mapView.apply {
                addOnDidFailLoadingMapListener { onStyleFailed() }
                getMapAsync { map ->
                    map.uiSettings.apply {
                        isCompassEnabled = false
                        isAttributionEnabled = false
                        isLogoEnabled = false
                    }
                    val initialStop = currentStops.firstOrNull { it.id == currentSelectedStopId }
                    val initialTarget = if (initialStop != null && currentCameraFocusTick > 0) {
                        LatLng(initialStop.location.latitude, initialStop.location.longitude)
                    } else {
                        LatLng(
                            FlorenceSeedData.FLORENCE_CENTER.latitude,
                            FlorenceSeedData.FLORENCE_CENTER.longitude,
                        )
                    }
                    val initialZoom = if (currentCameraFocusTick > 0) FOCUSED_STOP_ZOOM else OVERVIEW_ZOOM
                    if (currentCameraFocusTick > 0 && initialStop != null) {
                        lastHandledStopId = initialStop.id
                        lastHandledFocusTick = currentCameraFocusTick
                    }
                    map.cameraPosition = CameraPosition.Builder()
                        .target(initialTarget)
                        .zoom(initialZoom)
                        .padding(padLeftPx, padTopPx, padRightPx, padBottomPx)
                        .build()
                    busesZoomVisible = initialZoom >= MIN_ZOOM_BUSES - 0.25

                    map.addOnCameraMoveListener {
                        val visible = map.cameraPosition.zoom >= MIN_ZOOM_BUSES - 0.25
                        if (visible != busesZoomVisible) {
                            busesZoomVisible = visible
                        }
                    }

                    map.addOnMapClickListener { latLng ->
                        val currentZoom = map.cameraPosition.zoom
                        val screenPt = map.projection.toScreenLocation(latLng)
                        if (currentZoom >= MIN_ZOOM_BUSES) {
                            val busFeatures = map.queryRenderedFeatures(screenPt, LAYER_BUSES)
                            val busId = busFeatures.firstOrNull()?.getStringProperty("busId")
                            if (!busId.isNullOrEmpty()) {
                                currentOnBusClick(busId)
                                return@addOnMapClickListener true
                            }
                        }
                        if (currentZoom >= MIN_ZOOM_STOPS) {
                            val stopFeatures = map.queryRenderedFeatures(screenPt, LAYER_STOPS)
                            val stopId = stopFeatures.firstOrNull()?.getStringProperty("stopId")
                            if (!stopId.isNullOrEmpty()) {
                                currentOnStopClick(stopId)
                                return@addOnMapClickListener true
                            }
                        }
                        false
                    }
                    mapRef = map
                }
            }
        },
        modifier = modifier,
    )
}

private fun setupTransitLayers(style: Style, isDark: Boolean) {
    if (style.getSource(SOURCE_STOPS) == null) {
        style.addSource(GeoJsonSource(SOURCE_STOPS))
    }
    if (style.getSource(SOURCE_USER_LOCATION) == null) {
        style.addSource(GeoJsonSource(SOURCE_USER_LOCATION))
    }
    if (style.getSource(SOURCE_BUSES) == null) {
        style.addSource(GeoJsonSource(SOURCE_BUSES))
    }

    val cobaltHex = if (isDark) "#A8C7FA" else "#0B57D0"
    val stopBgHex = if (isDark) "#151A24" else "#FFFFFF"
    val labelHex = if (isDark) "#F1F3F6" else "#171A1F"

    if (style.getLayer(LAYER_STOPS_HALO) == null) {
        style.addLayer(
            CircleLayer(LAYER_STOPS_HALO, SOURCE_STOPS)
                .withProperties(
                    PropertyFactory.circleRadius(13f),
                    PropertyFactory.circleColor(cobaltHex),
                    PropertyFactory.circleOpacity(Expression.get("haloOpacity")),
                )
                .apply { setMinZoom(MIN_ZOOM_STOPS) },
        )
    }

    if (style.getLayer(LAYER_STOPS) == null) {
        style.addLayer(
            CircleLayer(LAYER_STOPS, SOURCE_STOPS)
                .withProperties(
                    PropertyFactory.circleRadius(Expression.get("radius")),
                    PropertyFactory.circleColor(Expression.get("fillColor")),
                    PropertyFactory.circleStrokeColor(Expression.get("strokeColor")),
                    PropertyFactory.circleStrokeWidth(2.2f),
                )
                .apply { setMinZoom(MIN_ZOOM_STOPS) },
        )
    }

    if (style.getLayer(LAYER_STOPS_LABELS) == null) {
        style.addLayer(
            SymbolLayer(LAYER_STOPS_LABELS, SOURCE_STOPS)
                .withProperties(
                    PropertyFactory.textField(Expression.get("label")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Regular")),
                    PropertyFactory.textSize(10.5f),
                    PropertyFactory.textOffset(arrayOf(0f, 1.35f)),
                    PropertyFactory.textColor(labelHex),
                    PropertyFactory.textHaloColor(stopBgHex),
                    PropertyFactory.textHaloWidth(1.5f),
                    PropertyFactory.textAllowOverlap(false),
                )
                .apply { setMinZoom(MIN_ZOOM_STOP_LABELS) },
        )
    }

    if (style.getLayer(LAYER_USER_LOCATION_HALO) == null) {
        style.addLayer(
            CircleLayer(LAYER_USER_LOCATION_HALO, SOURCE_USER_LOCATION)
                .withProperties(
                    PropertyFactory.circleRadius(15f),
                    PropertyFactory.circleColor("#1A73E8"),
                    PropertyFactory.circleOpacity(0.22f),
                ),
        )
    }

    if (style.getLayer(LAYER_USER_LOCATION_DOT) == null) {
        style.addLayer(
            CircleLayer(LAYER_USER_LOCATION_DOT, SOURCE_USER_LOCATION)
                .withProperties(
                    PropertyFactory.circleRadius(6.5f),
                    PropertyFactory.circleColor("#1A73E8"),
                    PropertyFactory.circleStrokeColor("#FFFFFF"),
                    PropertyFactory.circleStrokeWidth(2.5f),
                ),
        )
    }

    if (style.getLayer(LAYER_BUSES_ESTIMATED_HALO) == null) {
        style.addLayer(
            CircleLayer(LAYER_BUSES_ESTIMATED_HALO, SOURCE_BUSES)
                .withProperties(
                    PropertyFactory.circleRadius(16.5f),
                    PropertyFactory.circleColor(Expression.get("color")),
                    PropertyFactory.circleOpacity(Expression.get("estimatedHaloOpacity")),
                    PropertyFactory.circleStrokeColor(Expression.get("statusColor")),
                    PropertyFactory.circleStrokeWidth(1.4f),
                    PropertyFactory.circleStrokeOpacity(Expression.get("estimatedStrokeOpacity")),
                )
                .apply { setMinZoom(MIN_ZOOM_BUSES) },
        )
    }

    if (style.getLayer(LAYER_BUSES) == null) {
        style.addLayer(
            CircleLayer(LAYER_BUSES, SOURCE_BUSES)
                .withProperties(
                    PropertyFactory.circleRadius(12.5f),
                    PropertyFactory.circleColor(Expression.get("color")),
                    PropertyFactory.circleStrokeColor(Expression.get("statusColor")),
                    PropertyFactory.circleStrokeWidth(2.8f),
                    PropertyFactory.circleOpacity(Expression.get("opacity")),
                    PropertyFactory.circleStrokeOpacity(Expression.get("opacity")),
                )
                .apply { setMinZoom(MIN_ZOOM_BUSES) },
        )
    }

    if (style.getLayer(LAYER_BUSES_LABELS) == null) {
        style.addLayer(
            SymbolLayer(LAYER_BUSES_LABELS, SOURCE_BUSES)
                .withProperties(
                    PropertyFactory.textField(Expression.get("lineId")),
                    PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
                    PropertyFactory.textSize(10f),
                    PropertyFactory.textColor("#FFFFFF"),
                    PropertyFactory.textOpacity(Expression.get("opacity")),
                    PropertyFactory.textAllowOverlap(true),
                    PropertyFactory.textIgnorePlacement(true),
                )
                .apply { setMinZoom(MIN_ZOOM_BUSES) },
        )
    }
}

private fun updateStopsGeoJson(
    style: Style,
    stops: List<Stop>,
    selectedStopId: String?,
) {
    if (!style.isFullyLoaded) return
    val stopFeatures = stops.map { stop ->
        val selected = stop.id == selectedStopId
        Feature.fromGeometry(Point.fromLngLat(stop.location.longitude, stop.location.latitude)).apply {
            addStringProperty("stopId", stop.id)
            addStringProperty("label", stop.shortName)
            addNumberProperty("radius", if (selected) 8.0 else 5.2)
            addNumberProperty("haloOpacity", if (selected) 0.30 else 0.0)
            addStringProperty("fillColor", if (selected) "#0B57D0" else "#FFFFFF")
            addStringProperty("strokeColor", if (selected) "#FFFFFF" else "#0B57D0")
        }
    }
    runCatching {
        if (style.isFullyLoaded) {
            style.getSourceAs<GeoJsonSource>(SOURCE_STOPS)?.setGeoJson(FeatureCollection.fromFeatures(stopFeatures))
        }
    }
}

private fun updateUserLocationGeoJson(
    style: Style,
    userLocation: UserLocation?,
) {
    if (!style.isFullyLoaded) return
    val features = if (userLocation != null) {
        listOf(Feature.fromGeometry(Point.fromLngLat(userLocation.longitude, userLocation.latitude)))
    } else {
        emptyList()
    }
    runCatching {
        if (style.isFullyLoaded) {
            style.getSourceAs<GeoJsonSource>(SOURCE_USER_LOCATION)
                ?.setGeoJson(FeatureCollection.fromFeatures(features))
        }
    }
}

private fun updateBusesGeoJson(
    style: Style,
    lines: List<TransitLine>,
    buses: List<LiveBus>,
    selectedLineId: String?,
    filter: BusFilter,
    coordOverrides: Map<String, Pair<Double, Double>>? = null,
    opacityMultipliers: Map<String, Double>? = null,
    nowEpochSeconds: Double = System.currentTimeMillis() / 1000.0,
) {
    if (!style.isFullyLoaded) return
    val linesById = lines.associateBy { it.id }

    val busFeatures = buses.mapNotNull { bus ->
        val line = linesById[bus.lineId]
        val colorHex = line?.colorHex ?: "#0B57D0"
        val isCenter = line?.isCenterLine ?: bus.lineId.startsWith("C", ignoreCase = true)
        val isHighFreq = line?.isHighFrequency ?: false
        val dimmed = (selectedLineId != null && selectedLineId != bus.lineId) ||
            (filter == BusFilter.DELAYED && bus.delayMinutes < 2) ||
            (filter == BusFilter.LINE_C && !isCenter) ||
            (filter == BusFilter.HIGH_FREQUENCY && !isHighFreq)
        val statusHex = when (bus.status) {
            PunctualityStatus.HEAVY_DELAY -> "#C5221F"
            PunctualityStatus.SLIGHT_DELAY -> "#C97200"
            PunctualityStatus.ON_TIME -> "#1A8A3B"
        }
        val coords = coordOverrides?.get(bus.id)
        val lat = coords?.first ?: bus.position.latitude
        val lon = coords?.second ?: bus.position.longitude
        val estimated = bus.isEstimatedAt(nowEpochSeconds)
        val fadeMul = opacityMultipliers?.get(bus.id) ?: 1.0
        val baseOpacity = when {
            dimmed -> 0.18
            estimated -> 0.88
            else -> 1.0
        } * fadeMul
        val estHaloOpacity = (if (estimated && !dimmed) 0.22 else 0.0) * fadeMul
        val estStrokeOpacity = (if (estimated && !dimmed) 0.55 else 0.0) * fadeMul

        Feature.fromGeometry(Point.fromLngLat(lon, lat)).apply {
            addStringProperty("busId", bus.id)
            addStringProperty("lineId", bus.lineId)
            addStringProperty("color", colorHex)
            addStringProperty("statusColor", statusHex)
            addNumberProperty("opacity", baseOpacity)
            addNumberProperty("estimatedHaloOpacity", estHaloOpacity)
            addNumberProperty("estimatedStrokeOpacity", estStrokeOpacity)
        }
    }
    runCatching {
        if (style.isFullyLoaded) {
            style.getSourceAs<GeoJsonSource>(SOURCE_BUSES)?.setGeoJson(FeatureCollection.fromFeatures(busFeatures))
        }
    }
}
