package com.fabiocati.firenzebus.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fabiocati.firenzebus.shared.presentation.LinesUiState
import com.fabiocati.firenzebus.ui.components.LineBadge
import com.fabiocati.firenzebus.ui.components.LineMiniRouteMap
import com.fabiocati.firenzebus.ui.components.PunctualityInline
import com.fabiocati.firenzebus.ui.components.PunctualityPill
import com.fabiocati.firenzebus.ui.components.connectedListShape
import com.fabiocati.firenzebus.ui.theme.HazeTier
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.hazeFrosted
import com.fabiocati.firenzebus.ui.theme.parseHexColor
import dev.chrisbanes.haze.HazeState

@Composable
fun LinesListPane(
    state: LinesUiState,
    isAdaptive: Boolean,
    onSelectLine: (String) -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(top = statusTop + 12.dp),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.Top,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Linee",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.ink,
                )
                Text(
                    text = if (isAdaptive) "Seleziona una linea" else "Rete urbana di Firenze in tempo reale",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkTertiary,
                )
            }
            if (!isAdaptive) {
                IconButton(
                    onClick = onToggleTheme,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.inkTertiary.copy(alpha = 0.12f)),
                ) {
                    Icon(
                        imageVector = if (colors.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                        contentDescription = "Cambia tema",
                        tint = colors.ink,
                    )
                }
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(
                start = 12.dp,
                end = 12.dp,
                top = 10.dp,
                bottom = navBottom + if (isAdaptive) 20.dp else 92.dp,
            ),
            verticalArrangement = Arrangement.spacedBy(2.5.dp),
            modifier = Modifier.weight(1f),
        ) {
            itemsIndexed(state.items, key = { _, item -> item.line.id }) { idx, item ->
                val selected = isAdaptive && state.selectedLine?.id == item.line.id
                val shape = connectedListShape(idx, state.items.size)
                val bg = if (selected) colors.hazeCobaltContainer else colors.hazeCard

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 64.dp)
                        .clip(shape)
                        .background(bg)
                        .clickable(role = Role.Button) { onSelectLine(item.line.id) }
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    LineBadge(
                        lineId = item.line.id,
                        colorHex = item.line.colorHex,
                        width = 42.dp,
                        height = 32.dp,
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = if (isAdaptive) {
                                "Linea ${item.line.id} · ogni ${item.line.frequencyLabel}"
                            } else {
                                "Linea ${item.line.id}"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            color = if (selected) colors.onCobaltContainer else colors.ink,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = item.line.destination,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (selected) colors.onCobaltContainer.copy(alpha = 0.78f) else colors.inkSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(
                        horizontalAlignment = Alignment.End,
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        PunctualityInline(
                            delayMinutes = item.liveDelayMinutes,
                            status = item.status,
                            short = true,
                        )
                        if (!isAdaptive) {
                            Text(
                                text = "ogni ${item.line.frequencyLabel}",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.inkTertiary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun LineDetailPane(
    state: LinesUiState,
    hazeState: HazeState?,
    onJumpStop: (String) -> Unit,
    onFollowLineOnMap: (String) -> Unit,
    onOpenTrip: (lineId: String, originStopId: String?) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val line = state.selectedLine ?: return
    val lineColor = parseHexColor(line.colorHex)
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = modifier
            .fillMaxSize()
            .hazeFrosted(
                hazeState = hazeState,
                tier = HazeTier.THICK,
                shape = RectangleShape,
            )
            .verticalScroll(rememberScrollState())
            .padding(
                start = 18.dp,
                end = 18.dp,
                top = statusTop + 14.dp,
                bottom = navBottom + 20.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            LineBadge(
                lineId = line.id,
                colorHex = line.colorHex,
                width = 48.dp,
                height = 38.dp,
            )
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Linea ${line.id}",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.ink,
                )
                Text(
                    text = line.destination,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                )
            }
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            PunctualityPill(
                delayMinutes = state.selectedLineDelayMinutes,
                status = state.selectedLineStatus,
            )
            Text(
                text = "Ogni ${line.frequencyLabel}",
                style = MaterialTheme.typography.labelLarge,
                color = colors.inkSecondary,
            )
        }

        LineMiniRouteMap(
            line = line,
            activeBus = state.selectedLineBus,
        )

        Column {
            state.servedStops.forEachIndexed { idx, stop ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .defaultMinSize(minHeight = 52.dp)
                        .clickable(role = Role.Button) { onJumpStop(stop.id) }
                        .padding(horizontal = 6.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(11.dp)
                            .clip(CircleShape)
                            .background(colors.mapStopBg)
                            .border(2.5.dp, lineColor, CircleShape),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stop.name,
                            style = MaterialTheme.typography.titleMedium,
                            color = colors.ink,
                        )
                        Text(
                            text = stop.area,
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.inkTertiary,
                        )
                    }
                    Icon(
                        imageVector = Icons.Rounded.ChevronRight,
                        contentDescription = null,
                        tint = colors.inkTertiary,
                    )
                }
                if (idx < state.servedStops.lastIndex) {
                    HorizontalDivider(thickness = 0.5.dp, color = colors.inkTertiary.copy(alpha = 0.2f))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { onFollowLineOnMap(line.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = colors.cobalt,
                    contentColor = if (colors.isDark) Color(0xFF041E49) else Color.White,
                ),
            ) {
                Icon(Icons.Rounded.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = "Segui sulla mappa",
                    modifier = Modifier.padding(start = 8.dp),
                    fontWeight = FontWeight.SemiBold,
                )
            }

            FilledTonalButton(
                onClick = { onOpenTrip(line.id, state.servedStops.firstOrNull()?.id) },
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 48.dp),
                shape = CircleShape,
            ) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, modifier = Modifier.size(18.dp))
                Text(
                    text = "Dettaglio corsa e fermate",
                    modifier = Modifier.padding(start = 8.dp),
                    fontWeight = FontWeight.SemiBold,
                )
            }
        }
    }
}
