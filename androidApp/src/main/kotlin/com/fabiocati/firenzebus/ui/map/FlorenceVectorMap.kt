package com.fabiocati.firenzebus.ui.map

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.Stop
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import com.fabiocati.firenzebus.ui.theme.FirenzeSemanticColors
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.parseHexColor
import kotlin.math.hypot
import kotlin.math.max

/**
 * Rich editorial vector Florence map (Arno river, bridges incl. Ponte Vecchio, Duomo,
 * Palazzo Vecchio, Santa Croce, Fortezza da Basso, Boboli Gardens, viali ring, double-cased
 * bus routes, interactive stop pins with halo labels, and live bus capsules).
 * Serves as an instant, zero-latency offline fallback and Compose Preview renderer.
 */
@Composable
fun FlorenceVectorMap(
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
) {
    val colors = LocalFirenzeColors.current
    var zoom by remember { mutableFloatStateOf(1.6f) }
    var panOffset by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(recenterTick) {
        zoom = 1.6f
        panOffset = Offset.Zero
    }

    val linesById = remember(lines) { lines.associateBy { it.id } }

    Canvas(
        modifier = modifier
            .fillMaxSize()
            .semantics {
                contentDescription = "Mappa interattiva di Firenze con fermate e autobus in tempo reale"
            }
            .pointerInput(Unit) {
                detectTransformGestures { _, pan, gestureZoom, _ ->
                    zoom = (zoom * gestureZoom).coerceIn(0.85f, 2.8f)
                    panOffset = Offset(
                        x = (panOffset.x + pan.x).coerceIn(-size.width * 0.6f, size.width * 0.6f),
                        y = (panOffset.y + pan.y).coerceIn(-size.height * 0.6f, size.height * 0.6f),
                    )
                }
            }
            .pointerInput(stops, buses, selectedLineId, busFilter, zoom, panOffset) {
                detectTapGestures { tap ->
                    val proj = MapProjection(
                        canvasWidth = size.width.toFloat(),
                        canvasHeight = size.height.toFloat(),
                        zoom = zoom,
                        pan = panOffset,
                    )

                    val showBuses = zoom >= 1.35f
                    val showStops = zoom >= 1.75f

                    // Hit-test buses first (drawn on top)
                    if (showBuses) {
                        val tappedBus = buses.firstOrNull { bus ->
                            val line = linesById[bus.lineId] ?: return@firstOrNull false
                            if (isBusDimmed(bus, line, selectedLineId, busFilter)) return@firstOrNull false
                            val pt = proj.toScreen(bus.position.mapX, bus.position.mapY)
                            hypot(tap.x - pt.x, tap.y - pt.y) <= 28f * proj.scale.coerceAtLeast(1f)
                        }
                        if (tappedBus != null) {
                            onBusClick(tappedBus.id)
                            return@detectTapGestures
                        }
                    }

                    // Hit-test stops
                    if (showStops) {
                        val tappedStop = stops.minByOrNull { stop ->
                            val pt = proj.toScreen(stop.location.mapX, stop.location.mapY)
                            hypot(tap.x - pt.x, tap.y - pt.y)
                        }
                        if (tappedStop != null) {
                            val pt = proj.toScreen(tappedStop.location.mapX, tappedStop.location.mapY)
                            if (hypot(tap.x - pt.x, tap.y - pt.y) <= 36f * proj.scale.coerceAtLeast(1f)) {
                                onStopClick(tappedStop.id)
                            }
                        }
                    }
                }
            },
    ) {
        val proj = MapProjection(
            canvasWidth = size.width,
            canvasHeight = size.height,
            zoom = zoom,
            pan = panOffset,
        )

        // Warm editorial paper / dark cartography backdrop
        drawRect(color = colors.mapBg)

        drawFlorenceCartography(proj, colors)
        if (zoom >= 1.75f) {
            drawStopMarkers(proj, stops, selectedStopId, colors)
        }
        if (zoom >= 1.35f) {
            drawBusMarkers(proj, buses, linesById, selectedLineId, busFilter, colors)
        }
    }
}

private class MapProjection(
    canvasWidth: Float,
    canvasHeight: Float,
    zoom: Float,
    private val pan: Offset,
) {
    private val viewW = 420f
    private val viewH = 500f
    val scale: Float = max(canvasWidth / viewW, canvasHeight / viewH) * zoom
    private val originX: Float = (canvasWidth - viewW * scale) / 2f + pan.x
    private val originY: Float = (canvasHeight - viewH * scale) / 2f + pan.y

    fun toScreen(x: Float, y: Float): Offset = Offset(originX + x * scale, originY + y * scale)
    fun s(v: Float): Float = v * scale
}

private fun isBusDimmed(
    bus: LiveBus,
    line: TransitLine,
    selectedLineId: String?,
    filter: BusFilter,
): Boolean = (selectedLineId != null && selectedLineId != bus.lineId) ||
    (filter == BusFilter.DELAYED && bus.delayMinutes < 2) ||
    (filter == BusFilter.LINE_C && !line.isCenterLine) ||
    (filter == BusFilter.HIGH_FREQUENCY && !line.isHighFrequency)

private fun DrawScope.drawPolygon(proj: MapProjection, pts: List<Pair<Float, Float>>, color: Color) {
    if (pts.isEmpty()) return
    val path = Path().apply {
        val first = proj.toScreen(pts.first().first, pts.first().second)
        moveTo(first.x, first.y)
        for (i in 1 until pts.size) {
            val p = proj.toScreen(pts[i].first, pts[i].second)
            lineTo(p.x, p.y)
        }
        close()
    }
    drawPath(path, color = color)
}

private fun DrawScope.drawPolyline(
    proj: MapProjection,
    pts: List<Pair<Float, Float>>,
    color: Color,
    strokeWidth: Float,
    closed: Boolean = false,
) {
    if (pts.size < 2) return
    val path = Path().apply {
        val first = proj.toScreen(pts.first().first, pts.first().second)
        moveTo(first.x, first.y)
        for (i in 1 until pts.size) {
            val p = proj.toScreen(pts[i].first, pts[i].second)
            lineTo(p.x, p.y)
        }
        if (closed) close()
    }
    drawPath(
        path = path,
        color = color,
        style = Stroke(width = proj.s(strokeWidth), cap = StrokeCap.Round, join = StrokeJoin.Round),
    )
}

private fun DrawScope.drawFlorenceCartography(proj: MapProjection, colors: FirenzeSemanticColors) {
    // Parks & Gardens (Cascine edge, Fortezza, Giardino dei Semplici, Boboli, Michelangelo)
    drawPolygon(proj, listOf(-20f to 56f, 78f to 66f, 94f to 154f, -20f to 178f), colors.mapPark)
    drawPolygon(proj, listOf(126f to 84f, 188f to 76f, 198f to 136f, 128f to 142f), colors.mapPark)
    drawPolygon(proj, listOf(262f to 134f, 310f to 130f, 316f to 174f, 268f to 176f), colors.mapPark)
    drawPolygon(proj, listOf(36f to 336f, 166f to 330f, 186f to 458f, 16f to 462f), colors.mapPark)
    drawPolygon(proj, listOf(68f to 360f, 142f to 354f, 154f to 432f, 64f to 436f), colors.mapParkDeep)
    drawPolygon(proj, listOf(264f to 358f, 374f to 348f, 398f to 440f, 252f to 444f), colors.mapPark)

    // Urban blocks (Centro Storico & Oltrarno)
    val blocks = listOf(
        Triple(150f, 156f, 28f to 22f), Triple(184f, 152f, 26f to 26f), Triple(216f, 154f, 22f to 24f),
        Triple(152f, 186f, 24f to 24f), Triple(182f, 186f, 22f to 22f), Triple(228f, 188f, 28f to 20f),
        Triple(264f, 186f, 32f to 24f), Triple(302f, 184f, 28f to 26f), Triple(160f, 218f, 30f to 22f),
        Triple(236f, 220f, 26f to 26f), Triple(268f, 224f, 30f to 22f), Triple(304f, 224f, 28f to 26f),
        Triple(154f, 246f, 22f to 16f), Triple(186f, 244f, 26f to 18f), Triple(222f, 252f, 30f to 22f),
        Triple(258f, 256f, 26f to 22f), Triple(292f, 256f, 28f to 26f), Triple(168f, 294f, 28f to 22f),
        Triple(204f, 300f, 32f to 24f), Triple(242f, 308f, 28f to 22f), Triple(86f, 218f, 26f to 22f),
        Triple(86f, 296f, 28f to 26f), Triple(122f, 304f, 26f to 22f),
    )
    blocks.forEach { (x, y, wh) ->
        val tl = proj.toScreen(x, y)
        drawRoundRect(
            color = colors.mapBlock,
            topLeft = tl,
            size = Size(proj.s(wh.first), proj.s(wh.second)),
            cornerRadius = CornerRadius(proj.s(2f), proj.s(2f)),
        )
    }

    // Fortezza da Basso star bastion outline
    drawPolyline(
        proj,
        listOf(148f to 96f, 164f to 104f, 172f to 120f, 162f to 134f, 148f to 136f, 134f to 132f, 128f to 118f, 134f to 102f),
        color = colors.mapStreetCasing,
        strokeWidth = 2f,
        closed = true,
    )

    // Minor street grid
    val minorStreets = listOf(
        listOf(62f to 180f, 376f to 180f),
        listOf(70f to 218f, 376f to 218f),
        listOf(80f to 256f, 346f to 256f),
        listOf(180f to 66f, 180f to 316f),
        listOf(214f to 66f, 214f to 316f),
        listOf(288f to 88f, 288f to 324f),
        listOf(102f to 324f, 336f to 336f),
        listOf(128f to 362f, 332f to 374f),
    )
    minorStreets.forEach { drawPolyline(proj, it, colors.mapStreetMinor, 1.8f) }

    // Major Viali ring (double-cased)
    val viali = listOf(
        28f to 220f, 95f to 152f, 148f to 118f, 268f to 86f, 346f to 142f,
        344f to 218f, 346f to 296f, 318f to 382f, 220f to 418f, 112f to 396f, 64f to 318f,
    )
    drawPolyline(proj, viali, colors.mapStreetCasing, 10.5f, closed = true)
    drawPolyline(proj, viali, colors.mapStreetViale, 8.2f, closed = true)

    // Major inner arterials
    val arterials = listOf(
        listOf(128f to 192f, 252f to 162f),
        listOf(128f to 192f, 214f to 222f, 294f to 296f),
        listOf(214f to 222f, 252f to 162f, 268f to 86f),
        listOf(128f to 192f, 138f to 280f),
        listOf(214f to 222f, 344f to 218f),
        listOf(138f to 280f, 112f to 396f),
        listOf(294f to 296f, 318f to 382f),
    )
    arterials.forEach { drawPolyline(proj, it, colors.mapStreetMajor, 5.8f) }

    // Arno River
    val riverTop = listOf(-20f to 252f, 96f to 254f, 146f to 262f, 250f to 280f, 310f to 293f, 440f to 322f)
    val riverBottom = listOf(440f to 350f, 310f to 320f, 250f to 308f, 146f to 290f, 96f to 282f, -20f to 278f)
    drawPolygon(proj, riverTop + riverBottom, colors.mapRiver)
    drawPolyline(proj, riverTop, colors.mapRiverEdge, 1.2f)
    drawPolyline(proj, riverBottom.reversed(), colors.mapRiverEdge, 1.2f)

    // Bridges (incl. Ponte Vecchio in terracotta accent)
    listOf(
        listOf(84f to 256f, 78f to 284f),
        listOf(138f to 260f, 134f to 290f),
        listOf(184f to 268f, 179f to 298f),
        listOf(278f to 286f, 272f to 316f),
        listOf(330f to 296f, 324f to 327f),
    ).forEach { drawPolyline(proj, it, colors.mapBridge, 7.5f) }
    drawPolyline(proj, listOf(222f to 275f, 217f to 305f), colors.mapDuomo.copy(alpha = 0.72f), 8f)

    // Iconic Landmarks: Duomo, Palazzo Vecchio, Santa Croce
    drawRoundRect(
        color = colors.mapMonument,
        topLeft = proj.toScreen(200f, 200f),
        size = Size(proj.s(24f), proj.s(10f)),
        cornerRadius = CornerRadius(proj.s(1f), proj.s(1f)),
    )
    drawCircle(
        color = colors.mapDuomo,
        radius = proj.s(10f),
        center = proj.toScreen(226.5f, 205f),
    )
    drawCircle(
        color = Color(0xFFF7E3D4),
        radius = proj.s(2.4f),
        center = proj.toScreen(226.5f, 205f),
    )
    drawRect(
        color = colors.mapMonument,
        topLeft = proj.toScreen(218f, 246f),
        size = Size(proj.s(16f), proj.s(13f)),
    )
    drawRect(
        color = colors.mapMonument,
        topLeft = proj.toScreen(292f, 274f),
        size = Size(proj.s(22f), proj.s(11f)),
    )
}

private fun DrawScope.drawStopMarkers(
    proj: MapProjection,
    stops: List<Stop>,
    selectedStopId: String?,
    colors: FirenzeSemanticColors,
) {
    val labelPaint = android.graphics.Paint().apply {
        isAntiAlias = true
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
    }
    val haloPaint = android.graphics.Paint(labelPaint).apply {
        style = android.graphics.Paint.Style.STROKE
        strokeJoin = android.graphics.Paint.Join.ROUND
    }

    stops.forEach { stop ->
        val isSelected = stop.id == selectedStopId
        val center = proj.toScreen(stop.location.mapX, stop.location.mapY)
        if (center.x < -40f || center.x > size.width + 40f || center.y < -40f || center.y > size.height + 40f) {
            return@forEach
        }

        if (isSelected) {
            drawCircle(
                color = colors.cobalt.copy(alpha = 0.28f),
                radius = proj.s(14f),
                center = center,
                style = Stroke(width = proj.s(2.4f)),
            )
            drawCircle(
                color = if (colors.isDark) Color(0xFF13171F) else Color.White,
                radius = proj.s(9.5f),
                center = center,
            )
            drawCircle(
                color = colors.cobalt,
                radius = proj.s(7.2f),
                center = center,
            )
        } else {
            drawCircle(
                color = colors.mapStopBg,
                radius = proj.s(6f),
                center = center,
            )
            drawCircle(
                color = colors.cobalt,
                radius = proj.s(6f),
                center = center,
                style = Stroke(width = proj.s(2.5f)),
            )
        }

        val labelOffsetY = if (stop.id == "LIB" || stop.id == "FOR") -proj.s(12f) else proj.s(18f)
        val fontSize = proj.s(if (isSelected) 10.5f else 9.2f).coerceIn(22f, 42f)
        labelPaint.textSize = fontSize
        labelPaint.color = (if (isSelected) colors.cobalt else colors.ink).toArgb()
        haloPaint.textSize = fontSize
        haloPaint.strokeWidth = fontSize * 0.34f
        haloPaint.color = colors.mapBg.copy(alpha = 0.94f).toArgb()

        drawContext.canvas.nativeCanvas.drawText(stop.shortName, center.x, center.y + labelOffsetY, haloPaint)
        drawContext.canvas.nativeCanvas.drawText(stop.shortName, center.x, center.y + labelOffsetY, labelPaint)
    }
}

private fun DrawScope.drawBusMarkers(
    proj: MapProjection,
    buses: List<LiveBus>,
    linesById: Map<String, TransitLine>,
    selectedLineId: String?,
    filter: BusFilter,
    colors: FirenzeSemanticColors,
) {
    val textPaint = android.graphics.Paint().apply {
        isAntiAlias = true
        textAlign = android.graphics.Paint.Align.CENTER
        typeface = android.graphics.Typeface.DEFAULT_BOLD
        color = android.graphics.Color.WHITE
    }

    buses.forEach { bus ->
        val line = linesById[bus.lineId] ?: return@forEach
        val dimmed = isBusDimmed(bus, line, selectedLineId, filter)
        val alpha = if (dimmed) 0.18f else 1f
        val center = proj.toScreen(bus.position.mapX, bus.position.mapY)
        val pillW = proj.s(if (bus.lineId.length > 1) 28f else 24f).coerceAtLeast(48f)
        val pillH = proj.s(20f).coerceAtLeast(34f)
        val lineColor = parseHexColor(line.colorHex).copy(alpha = alpha)
        val strokeColor = Color.White.copy(alpha = alpha * 0.92f)

        val topLeft = Offset(center.x - pillW / 2f, center.y - pillH / 2f)
        if (bus.isEstimatedPosition && !dimmed) {
            drawRoundRect(
                color = lineColor.copy(alpha = 0.22f),
                topLeft = Offset(topLeft.x - 4f, topLeft.y - 4f),
                size = Size(pillW + 8f, pillH + 8f),
                cornerRadius = CornerRadius((pillH + 8f) / 2f, (pillH + 8f) / 2f),
            )
        }
        drawRoundRect(
            color = if (bus.isEstimatedPosition && !dimmed) lineColor.copy(alpha = 0.86f) else lineColor,
            topLeft = topLeft,
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
        )
        drawRoundRect(
            color = strokeColor,
            topLeft = topLeft,
            size = Size(pillW, pillH),
            cornerRadius = CornerRadius(pillH / 2f, pillH / 2f),
            style = Stroke(width = 2.4f),
        )

        textPaint.textSize = (pillH * 0.50f)
        textPaint.alpha = (alpha * 255).toInt()
        val baseline = center.y - (textPaint.descent() + textPaint.ascent()) / 2f
        drawContext.canvas.nativeCanvas.drawText(bus.lineId, center.x, baseline, textPaint)

        // Punctuality status dot on top-right corner of bus capsule
        val dotColor = when (bus.status) {
            PunctualityStatus.HEAVY_DELAY -> colors.lateDot
            PunctualityStatus.SLIGHT_DELAY -> colors.warnDot
            PunctualityStatus.ON_TIME -> colors.onTimeDot
        }.copy(alpha = alpha)
        val dotCenter = Offset(center.x + pillW / 2f - 3f, center.y - pillH / 2f + 3f)
        drawCircle(color = strokeColor, radius = pillH * 0.24f, center = dotCenter)
        drawCircle(color = dotColor, radius = pillH * 0.18f, center = dotCenter)
    }
}
