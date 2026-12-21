package com.fabiocati.firenzebus.ui.screens

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.TripDetail
import com.fabiocati.firenzebus.shared.domain.model.TripStop
import com.fabiocati.firenzebus.shared.domain.model.TripStopState
import com.fabiocati.firenzebus.ui.components.LineBadge
import com.fabiocati.firenzebus.ui.components.PunctualityInline
import com.fabiocati.firenzebus.ui.components.PunctualityPill
import com.fabiocati.firenzebus.ui.theme.HazeTier
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.hazeFrosted
import com.fabiocati.firenzebus.ui.theme.parseHexColor
import dev.chrisbanes.haze.HazeState

@Composable
fun TripDetailContent(
    trip: TripDetail,
    hazeState: HazeState?,
    isSidePane: Boolean,
    bottomPadding: PaddingValues,
    onBack: () -> Unit,
    onStopClick: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val heroColor = parseHexColor(trip.colorHex)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    val sideSheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    val surfaceModifier = if (isSidePane) {
        Modifier.hazeFrosted(
            hazeState = hazeState,
            tier = HazeTier.REGULAR,
            shape = sideSheetShape,
            borderWidth = 1.dp,
        )
    } else {
        Modifier.background(MaterialTheme.colorScheme.background)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .then(surfaceModifier),
    ) {
        // Bold line-colored Material 3 Expressive Hero Header
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(heroColor)
                .padding(
                    start = 16.dp,
                    end = 16.dp,
                    top = if (isSidePane) 10.dp else statusTop + 10.dp,
                    bottom = 16.dp,
                ),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (isSidePane) {
                Box(
                    modifier = Modifier.fillMaxWidth(),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(36.dp)
                            .height(4.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.42f)),
                    )
                }
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                IconButton(
                    onClick = onBack,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Chiudi dettaglio corsa",
                        tint = Color.White,
                    )
                }

                LineBadge(
                    lineId = trip.lineId,
                    colorHex = trip.colorHex,
                    backgroundOverride = Color.White.copy(alpha = 0.22f),
                )

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Dir. ${trip.destination}",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge.copy(fontSize = 19.sp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "${trip.tripCode} · ${trip.startName}",
                        color = Color.White.copy(alpha = 0.86f),
                        style = MaterialTheme.typography.bodySmall,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }

            // Single compact inline metadata strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PunctualityPill(
                    delayMinutes = trip.delayMinutes,
                    status = trip.status,
                    onColoredHero = true,
                )
                Text(
                    text = "${trip.vehicleNumber} · ${trip.powerType} · ${trip.crowding}",
                    color = Color.White.copy(alpha = 0.92f),
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontWeight = FontWeight.Medium,
                        fontFeatureSettings = "tnum",
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }

        // Intermediate stops vertical timeline
        LazyColumn(
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 14.dp,
                bottom = bottomPadding.calculateBottomPadding() + 24.dp,
            ),
            modifier = Modifier.weight(1f),
        ) {
            item(key = "timeline_header") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "FERMATE (${trip.stops.size})",
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                    Text(
                        text = "PREVISTO / TABELLONE",
                        color = colors.inkTertiary,
                        style = MaterialTheme.typography.labelSmall,
                    )
                }
            }

            itemsIndexed(
                trip.stops,
                key = { idx, stop -> "${stop.stopId}_$idx" },
            ) { idx, stop ->
                TripTimelineStopRow(
                    stop = stop,
                    isFirst = idx == 0,
                    isLast = idx == trip.stops.lastIndex,
                    lineColor = heroColor,
                    onClick = { onStopClick(stop.stopId) },
                )
            }
        }
    }
}

@Composable
private fun TripTimelineStopRow(
    stop: TripStop,
    isFirst: Boolean,
    isLast: Boolean,
    lineColor: Color,
    onClick: () -> Unit,
) {
    val colors = LocalFirenzeColors.current
    val passedColor = Color(0xFF78808C).copy(alpha = 0.36f)
    val realColor = when (stop.status) {
        PunctualityStatus.ON_TIME -> colors.onTimeFg
        PunctualityStatus.SLIGHT_DELAY -> colors.warnFg
        PunctualityStatus.HEAVY_DELAY -> colors.lateFg
    }
    val contentAlpha = if (stop.state == TripStopState.PASSED) 0.52f else 1f

    val pulseScale = if (stop.state == TripStopState.CURRENT) {
        val transition = rememberInfiniteTransition(label = "busNodePulse")
        val animated by transition.animateFloat(
            initialValue = 1f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(tween(950), RepeatMode.Reverse),
            label = "nodeScale",
        )
        animated
    } else {
        1f
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(IntrinsicSize.Min)
            .defaultMinSize(minHeight = 58.dp)
            .clickable(role = Role.Button, onClick = onClick)
            .semantics {
                contentDescription = "${stop.name}, previsto ${stop.estimatedTimeText}, tabellone ${stop.scheduledTimeText}"
            },
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        // Left vertical rail + node
        Box(
            modifier = Modifier
                .width(24.dp)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            Column(modifier = Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .weight(1f)
                        .background(
                            when {
                                isFirst -> Color.Transparent
                                stop.state == TripStopState.PASSED || stop.state == TripStopState.CURRENT -> passedColor
                                else -> lineColor
                            },
                        ),
                )
                Box(
                    modifier = Modifier
                        .width(3.5.dp)
                        .weight(1f)
                        .background(
                            when {
                                isLast -> Color.Transparent
                                stop.state == TripStopState.PASSED -> passedColor
                                else -> lineColor
                            },
                        ),
                )
            }

            when {
                stop.state == TripStopState.CURRENT -> {
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .scale(pulseScale)
                            .clip(CircleShape)
                            .background(colors.petrolBg)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .padding(2.dp)
                            .clip(CircleShape)
                            .background(lineColor),
                    )
                }
                stop.isOrigin -> {
                    Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(CircleShape)
                            .background(colors.cobalt)
                            .border(2.5.dp, Color.White, CircleShape),
                    )
                }
                stop.state == TripStopState.PASSED -> {
                    Box(
                        modifier = Modifier
                            .size(9.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF78808C).copy(alpha = 0.5f)),
                    )
                }
                else -> {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .clip(CircleShape)
                            .background(colors.mapStopBg)
                            .border(2.5.dp, lineColor, CircleShape),
                    )
                }
            }
        }

        // Stop details + times
        Column(
            modifier = Modifier
                .weight(1f)
                .alpha(contentAlpha),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 11.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    Text(
                        text = if (stop.isTerminus) "${stop.name} · Capolinea" else stop.name,
                        color = colors.ink,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = if (stop.isOrigin || stop.state == TripStopState.CURRENT) {
                                FontWeight.Bold
                            } else {
                                FontWeight.SemiBold
                            },
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        if (stop.isOrigin) {
                            Text(
                                text = "La tua fermata ·",
                                color = colors.cobalt,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        if (stop.state == TripStopState.CURRENT) {
                            Text(
                                text = "Bus qui ·",
                                color = colors.petrolFg,
                                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        Text(
                            text = stop.etaLabel,
                            color = colors.inkSecondary,
                            style = MaterialTheme.typography.bodySmall,
                        )
                        if (stop.state != TripStopState.PASSED) {
                            PunctualityInline(
                                delayMinutes = stop.delayMinutes,
                                status = stop.status,
                                short = true,
                            )
                        }
                    }
                }

                Column(
                    horizontalAlignment = Alignment.End,
                    verticalArrangement = Arrangement.spacedBy(1.dp),
                ) {
                    Text(
                        text = stop.estimatedTimeText,
                        color = realColor,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.Bold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    Text(
                        text = stop.scheduledTimeText,
                        color = colors.inkSecondary.copy(alpha = 0.65f),
                        style = MaterialTheme.typography.bodySmall.copy(
                            textDecoration = if (stop.delayMinutes != 0) TextDecoration.LineThrough else TextDecoration.None,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }

            if (!isLast) {
                HorizontalDivider(
                    thickness = 0.5.dp,
                    color = colors.inkTertiary.copy(alpha = 0.22f),
                )
            }
        }
    }
}
