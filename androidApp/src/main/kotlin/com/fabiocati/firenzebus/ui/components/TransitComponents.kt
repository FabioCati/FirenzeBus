package com.fabiocati.firenzebus.ui.components

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fabiocati.firenzebus.shared.domain.model.Arrival
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.PunctualityFormatter
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.StopSheetTab
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import com.fabiocati.firenzebus.ui.theme.HazeTier
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.hazeFrosted
import com.fabiocati.firenzebus.ui.theme.parseHexColor
import dev.chrisbanes.haze.HazeState

/**
 * Material 3 Expressive connected tonal list item shape:
 * outer corners 22.dp, inner corners 6.dp, separated by 2.5.dp gap (no nested bordered boxes).
 */
fun connectedListShape(index: Int, count: Int, outerRadius: Dp = 22.dp, innerRadius: Dp = 6.dp): Shape =
    when {
        count <= 1 -> RoundedCornerShape(outerRadius)
        index == 0 -> RoundedCornerShape(
            topStart = outerRadius,
            topEnd = outerRadius,
            bottomStart = innerRadius,
            bottomEnd = innerRadius,
        )
        index == count - 1 -> RoundedCornerShape(
            topStart = innerRadius,
            topEnd = innerRadius,
            bottomStart = outerRadius,
            bottomEnd = outerRadius,
        )
        else -> RoundedCornerShape(innerRadius)
    }

@Composable
fun LineBadge(
    lineId: String,
    colorHex: String,
    modifier: Modifier = Modifier,
    width: Dp = 40.dp,
    height: Dp = 30.dp,
    backgroundOverride: Color? = null,
) {
    val bg = backgroundOverride ?: parseHexColor(colorHex)
    Box(
        modifier = modifier
            .defaultMinSize(minWidth = width, minHeight = height)
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = lineId,
            color = Color.White,
            style = MaterialTheme.typography.labelLarge.copy(
                fontWeight = FontWeight.ExtraBold,
                fontSize = 13.5.sp,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

@Composable
fun PunctualityInline(
    delayMinutes: Int,
    status: PunctualityStatus,
    short: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val fg = when (status) {
        PunctualityStatus.ON_TIME -> colors.onTimeFg
        PunctualityStatus.SLIGHT_DELAY -> colors.warnFg
        PunctualityStatus.HEAVY_DELAY -> colors.lateFg
    }
    val icon = when {
        delayMinutes >= 4 -> Icons.Rounded.ArrowUpward
        delayMinutes >= 1 -> Icons.Rounded.Schedule
        delayMinutes <= -1 -> Icons.Rounded.ArrowDownward
        else -> Icons.Rounded.Check
    }
    val label = if (short) {
        PunctualityFormatter.shortLabel(delayMinutes)
    } else {
        PunctualityFormatter.fullLabel(delayMinutes)
    }

    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = label,
            color = fg,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.SemiBold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
            softWrap = false,
        )
    }
}

@Composable
fun PunctualityPill(
    delayMinutes: Int,
    status: PunctualityStatus,
    onColoredHero: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val (bg, fg) = when (status) {
        PunctualityStatus.ON_TIME -> if (onColoredHero) {
            Color.White.copy(alpha = 0.22f) to Color.White
        } else {
            colors.onTimeBg to colors.onTimeFg
        }
        PunctualityStatus.SLIGHT_DELAY -> if (onColoredHero) {
            Color(0xFFFEEFD1) to Color(0xFF703E00)
        } else {
            colors.warnBg to colors.warnFg
        }
        PunctualityStatus.HEAVY_DELAY -> if (onColoredHero) {
            Color(0xFFFCE5E3) to Color(0xFF8C1711)
        } else {
            colors.lateBg to colors.lateFg
        }
    }
    val icon = when {
        delayMinutes >= 4 -> Icons.Rounded.ArrowUpward
        delayMinutes >= 1 -> Icons.Rounded.Schedule
        delayMinutes <= -1 -> Icons.Rounded.ArrowDownward
        else -> Icons.Rounded.Check
    }

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 9.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(13.dp),
        )
        Text(
            text = PunctualityFormatter.fullLabel(delayMinutes),
            color = fg,
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontFeatureSettings = "tnum",
            ),
            maxLines = 1,
        )
    }
}

@Composable
fun LivePulsingDot(
    reducedMotion: Boolean = false,
    dotColor: Color = LocalFirenzeColors.current.petrol,
    modifier: Modifier = Modifier,
) {
    val scale: Float
    val alpha: Float
    if (reducedMotion) {
        scale = 1f
        alpha = 1f
    } else {
        val transition = rememberInfiniteTransition(label = "liveDot")
        val animatedAlpha by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "liveAlpha",
        )
        val animatedScale by transition.animateFloat(
            initialValue = 1f,
            targetValue = 0.8f,
            animationSpec = infiniteRepeatable(
                animation = tween(1000),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "liveScale",
        )
        alpha = animatedAlpha
        scale = animatedScale
    }

    Box(
        modifier = modifier
            .size(7.dp)
            .scale(scale)
            .alpha(alpha)
            .clip(CircleShape)
            .background(dotColor),
    )
}

@Composable
fun ArrivalRowItem(
    arrival: Arrival,
    index: Int,
    totalCount: Int,
    isFocused: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val shape = connectedListShape(index, totalCount)
    val bgColor = if (isFocused) colors.hazeCobaltContainer else colors.hazeCard
    val etaColor = when (arrival.status) {
        PunctualityStatus.ON_TIME -> colors.onTimeFg
        PunctualityStatus.SLIGHT_DELAY -> colors.warnFg
        PunctualityStatus.HEAVY_DELAY -> colors.lateFg
    }
    val accessibilityDesc = buildString {
        append("Linea ${arrival.lineId} per ${arrival.destination}, ")
        append("${arrival.etaShortText}, ")
        append("previsto ${arrival.estimatedTimeText}, ")
        append("tabellone ${arrival.scheduledTimeText}, ")
        append(arrival.deltaFullText)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 64.dp)
            .clip(shape)
            .background(bgColor)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { contentDescription = accessibilityDesc }
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        LineBadge(lineId = arrival.lineId, colorHex = arrival.colorHex)

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            Text(
                text = arrival.destination,
                style = MaterialTheme.typography.titleMedium,
                color = if (isFocused) colors.onCobaltContainer else colors.ink,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            PunctualityInline(
                delayMinutes = arrival.delayMinutes,
                status = arrival.status,
                short = false,
            )
        }

        Column(
            horizontalAlignment = Alignment.End,
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = arrival.etaShortText,
                color = etaColor,
                style = MaterialTheme.typography.titleLarge.copy(
                    fontWeight = FontWeight.Bold,
                    fontSize = 19.sp,
                    fontFeatureSettings = "tnum",
                ),
                maxLines = 1,
            )
            Row(
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (arrival.delayMinutes != 0) {
                    Text(
                        text = arrival.scheduledTimeText,
                        color = colors.inkSecondary.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDecoration = TextDecoration.LineThrough,
                            fontFeatureSettings = "tnum",
                        ),
                        maxLines = 1,
                    )
                }
                Text(
                    text = arrival.estimatedTimeText,
                    color = colors.inkSecondary,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.SemiBold,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun StopModeSegmentedSwitch(
    selectedTab: StopSheetTab,
    hazeState: HazeState?,
    reducedMotion: Boolean,
    onSelectTab: (StopSheetTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hazeFrosted(
                hazeState = hazeState,
                tier = HazeTier.THIN,
                shape = CircleShape,
            )
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        StopSheetTab.entries.forEach { tab ->
            val active = tab == selectedTab
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(38.dp)
                    .clip(CircleShape)
                    .background(if (active) colors.hazeCobaltContainer else Color.Transparent)
                    .clickable(role = Role.Tab) { onSelectTab(tab) }
                    .semantics { selected = active },
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tab == StopSheetTab.LIVE) {
                    LivePulsingDot(reducedMotion = reducedMotion)
                } else {
                    Icon(
                        imageVector = Icons.Rounded.Schedule,
                        contentDescription = null,
                        tint = if (active) colors.onCobaltContainer else colors.inkSecondary,
                        modifier = Modifier.size(15.dp),
                    )
                }
                Spacer(Modifier.width(6.dp))
                Text(
                    text = tab.label,
                    color = if (active) colors.onCobaltContainer else colors.inkSecondary,
                    style = MaterialTheme.typography.labelLarge.copy(
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
fun BusQuickToast(
    bus: LiveBus,
    line: TransitLine,
    hazeState: HazeState?,
    onOpenTrip: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    Row(
        modifier = modifier
            .fillMaxWidth()
            .hazeFrosted(
                hazeState = hazeState,
                tier = HazeTier.INVERSE,
                shape = RoundedCornerShape(16.dp),
            )
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        LineBadge(
            lineId = bus.lineId,
            colorHex = line.colorHex,
            width = 36.dp,
            height = 26.dp,
        )
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Text(
                text = bus.nextStopName,
                color = colors.hazeInverseInk,
                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PunctualityInline(
                    delayMinutes = bus.delayMinutes,
                    status = bus.status,
                    short = false,
                )
                if (bus.isEstimatedPosition) {
                    Text(
                        text = "· stimata",
                        color = colors.hazeInverseInk.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1,
                    )
                }
            }
        }
        Surface(
            onClick = onOpenTrip,
            shape = CircleShape,
            color = if (colors.isDark) Color(0xE00B57D0) else Color(0x38A8C7FA),
            contentColor = if (colors.isDark) Color.White else Color(0xFFD3E3FD),
        ) {
            Text(
                text = "Fermate",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            )
        }
        IconButton(
            onClick = onDismiss,
            modifier = Modifier.size(36.dp),
        ) {
            Icon(
                imageVector = Icons.Rounded.Close,
                contentDescription = "Chiudi avviso autobus",
                tint = colors.hazeInverseInk.copy(alpha = 0.8f),
                modifier = Modifier.size(18.dp),
            )
        }
    }
}

@Composable
fun LineMiniRouteMap(
    line: TransitLine,
    activeBus: LiveBus?,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val lineColor = parseHexColor(line.colorHex)

    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(140.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(colors.mapBg),
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val minX = 60f
            val minY = 55f
            val viewW = 320f
            val viewH = 385f
            val scale = minOf(size.width / viewW, size.height / viewH)
            val offsetX = (size.width - viewW * scale) / 2f - minX * scale
            val offsetY = (size.height - viewH * scale) / 2f - minY * scale
            fun pt(x: Float, y: Float) = Offset(offsetX + x * scale, offsetY + y * scale)

            // Arno river ribbon
            val riverPath = Path().apply {
                val top = listOf(-20f to 252f, 146f to 262f, 310f to 293f, 440f to 322f)
                val bot = listOf(440f to 350f, 310f to 320f, 146f to 290f, -20f to 278f)
                val first = pt(top.first().first, top.first().second)
                moveTo(first.x, first.y)
                (top.drop(1) + bot).forEach { (x, y) ->
                    val p = pt(x, y)
                    lineTo(p.x, p.y)
                }
                close()
            }
            drawPath(riverPath, color = colors.mapRiver)

            // Route double-cased polyline
            if (line.routePoints.size >= 2) {
                val routePath = Path().apply {
                    val start = pt(line.routePoints.first().mapX, line.routePoints.first().mapY)
                    moveTo(start.x, start.y)
                    line.routePoints.drop(1).forEach { gp ->
                        val p = pt(gp.mapX, gp.mapY)
                        lineTo(p.x, p.y)
                    }
                }
                drawPath(
                    routePath,
                    color = colors.mapRouteCasing,
                    style = Stroke(width = 16f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
                drawPath(
                    routePath,
                    color = lineColor,
                    style = Stroke(width = 9f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }

            // Stop nodes
            line.routePoints.forEach { gp ->
                val center = pt(gp.mapX, gp.mapY)
                drawCircle(color = colors.mapStopBg, radius = 9f, center = center)
                drawCircle(color = lineColor, radius = 9f, center = center, style = Stroke(width = 4f))
            }

            // Active live bus dot
            activeBus?.let { bus ->
                val center = pt(bus.position.mapX, bus.position.mapY)
                drawCircle(color = Color.White, radius = 14f, center = center)
                drawCircle(color = lineColor, radius = 11f, center = center)
            }
        }
    }
}
