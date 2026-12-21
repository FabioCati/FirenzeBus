package com.fabiocati.firenzebus.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.fabiocati.firenzebus.shared.presentation.FavoritesUiState
import com.fabiocati.firenzebus.ui.components.ArrivalRowItem
import com.fabiocati.firenzebus.ui.components.LineBadge
import com.fabiocati.firenzebus.ui.components.PunctualityInline
import com.fabiocati.firenzebus.ui.components.connectedListShape
import com.fabiocati.firenzebus.ui.theme.HazeTier
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.hazeFrosted
import dev.chrisbanes.haze.HazeState

@Composable
fun FavoritesListPane(
    state: FavoritesUiState,
    isAdaptive: Boolean,
    onSelectFavorite: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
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
                    text = "Preferiti",
                    style = MaterialTheme.typography.headlineLarge,
                    color = colors.ink,
                )
                Text(
                    text = if (isAdaptive) "Arrivi live salvati" else "Le tue fermate principali",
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

        if (state.favorites.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(32.dp),
                contentAlignment = Alignment.Center,
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "Nessuna fermata salvata",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                        color = colors.ink,
                    )
                    Text(
                        text = "Tocca la stella su una fermata per ritrovarla qui con gli arrivi live.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = colors.inkSecondary,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        } else {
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
                itemsIndexed(state.favorites, key = { _, item -> item.stop.id }) { idx, item ->
                    val selected = isAdaptive && state.selectedStop?.id == item.stop.id
                    val shape = connectedListShape(idx, state.favorites.size)
                    val bg = if (selected) colors.hazeCobaltContainer else colors.hazeCard

                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(shape)
                            .background(bg)
                            .clickable(role = Role.Button) { onSelectFavorite(item.stop.id) }
                            .padding(horizontal = 16.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.LocationOn,
                                contentDescription = null,
                                tint = colors.cobalt,
                                modifier = Modifier.size(22.dp),
                            )
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = item.stop.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (selected) colors.onCobaltContainer else colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = item.stop.area,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) colors.onCobaltContainer.copy(alpha = 0.78f) else colors.inkSecondary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                            IconButton(
                                onClick = { onToggleFavorite(item.stop.id) },
                                modifier = Modifier.size(48.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Star,
                                    contentDescription = "Rimuovi ${item.stop.name} dai preferiti",
                                    tint = colors.favoriteStar,
                                )
                            }
                        }

                        item.nextArrival?.let { next ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF78808C).copy(alpha = 0.10f))
                                    .padding(horizontal = 10.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                LineBadge(
                                    lineId = next.lineId,
                                    colorHex = next.colorHex,
                                    width = 32.dp,
                                    height = 24.dp,
                                )
                                Text(
                                    text = next.destination,
                                    style = MaterialTheme.typography.labelLarge,
                                    color = colors.ink,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier.weight(1f),
                                )
                                PunctualityInline(
                                    delayMinutes = next.delayMinutes,
                                    status = next.status,
                                    short = true,
                                )
                                Text(
                                    text = next.etaShortText,
                                    style = MaterialTheme.typography.titleMedium.copy(
                                        fontWeight = FontWeight.Bold,
                                        fontFeatureSettings = "tnum",
                                    ),
                                    color = colors.ink,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun FavoriteDetailPane(
    state: FavoritesUiState,
    hazeState: HazeState?,
    onToggleFavorite: (String) -> Unit,
    onOpenTrip: (lineId: String, stopId: String) -> Unit,
    onJumpToMap: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val stop = state.selectedStop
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
            .padding(
                start = 16.dp,
                end = 16.dp,
                top = statusTop + 14.dp,
                bottom = navBottom + 16.dp,
            ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (stop == null) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Seleziona una fermata preferita.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.inkSecondary,
                )
            }
            return
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stop.name,
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = stop.area,
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.inkSecondary,
                )
            }
            IconButton(
                onClick = { onToggleFavorite(stop.id) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Star,
                    contentDescription = "Rimuovi ${stop.name} dai preferiti",
                    tint = colors.favoriteStar,
                )
            }
        }

        LazyColumn(
            verticalArrangement = Arrangement.spacedBy(2.5.dp),
            modifier = Modifier.weight(1f),
        ) {
            itemsIndexed(
                state.selectedStopArrivals,
                key = { idx, arrival -> "${arrival.lineId}_${arrival.estimatedTimeText}_$idx" },
            ) { idx, arrival ->
                ArrivalRowItem(
                    arrival = arrival,
                    index = idx,
                    totalCount = state.selectedStopArrivals.size,
                    isFocused = false,
                    onClick = { onOpenTrip(arrival.lineId, stop.id) },
                )
            }
        }

        Button(
            onClick = { onJumpToMap(stop.id) },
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
                text = "Apri sulla mappa",
                modifier = Modifier.padding(start = 8.dp),
                fontWeight = FontWeight.SemiBold,
            )
        }
    }
}
