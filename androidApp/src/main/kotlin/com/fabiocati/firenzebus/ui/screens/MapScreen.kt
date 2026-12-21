package com.fabiocati.firenzebus.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.GeoDistance
import com.fabiocati.firenzebus.shared.domain.model.StopSheetTab
import com.fabiocati.firenzebus.shared.domain.model.TripDetail
import com.fabiocati.firenzebus.shared.presentation.MapUiState
import com.fabiocati.firenzebus.shared.presentation.ScheduleUiState
import com.fabiocati.firenzebus.ui.components.ArrivalRowItem
import com.fabiocati.firenzebus.ui.components.BusQuickToast
import com.fabiocati.firenzebus.ui.components.LineBadge
import com.fabiocati.firenzebus.ui.components.LivePulsingDot
import com.fabiocati.firenzebus.ui.components.StopModeSegmentedSwitch
import com.fabiocati.firenzebus.ui.map.FlorenceTransitMap
import com.fabiocati.firenzebus.ui.navigation.FirenzeFormFactor
import com.fabiocati.firenzebus.ui.theme.HazeTier
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.hazeFrosted
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource

@Composable
fun MapScreen(
    mapState: MapUiState,
    scheduleState: ScheduleUiState,
    activeTripDetail: TripDetail?,
    formFactor: FirenzeFormFactor,
    hingeWidthDp: Dp,
    hazeState: HazeState,
    reducedMotion: Boolean,
    onSelectStop: (String) -> Unit,
    onTapBus: (String) -> Unit,
    onDismissToast: () -> Unit,
    onSelectFilter: (BusFilter) -> Unit,
    onSelectSheetTab: (StopSheetTab) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onClearSearch: () -> Unit,
    onPickSearchStop: (String) -> Unit,
    onPickSearchLine: (String) -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSelectServiceDay: (com.fabiocati.firenzebus.shared.domain.model.ServiceDay) -> Unit,
    onSelectScheduleLine: (String?) -> Unit,
    onOpenTrip: (lineId: String, originStopId: String) -> Unit,
    onCloseTrip: () -> Unit,
    onRecenter: () -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val isAdaptive = formFactor != FirenzeFormFactor.PHONE
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // Phone sheet expansion state: 0 = compact, 1 = default, 2 = expanded (preserved across config changes)
    var sheetDetent by rememberSaveable { mutableIntStateOf(1) }
    var searchDropdownOpen by rememberSaveable { mutableStateOf(false) }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalWidth = maxWidth
        val navRailWidth = if (isAdaptive) 80.dp else 0.dp
        val sidePaneWidth = when (formFactor) {
            FirenzeFormFactor.PHONE -> 0.dp
            FirenzeFormFactor.FOLDABLE -> ((totalWidth - hingeWidthDp) / 2f).coerceIn(320.dp, 420.dp)
            FirenzeFormFactor.TABLET -> 368.dp
        }
        val effectivePhoneDetent = if (mapState.sheetTab == StopSheetTab.SCHEDULE && sheetDetent == 1) 2 else sheetDetent
        val phoneSheetFraction by animateFloatAsState(
            targetValue = when (effectivePhoneDetent) {
                0 -> 0.34f
                2 -> 0.72f
                else -> 0.54f
            },
            label = "sheetFraction",
        )
        val phoneSheetHeightDp = maxHeight * phoneSheetFraction
        val mapContentPadding = if (isAdaptive) {
            PaddingValues(
                start = navRailWidth,
                top = statusTop + 108.dp,
                end = sidePaneWidth,
                bottom = navBottom,
            )
        } else {
            PaddingValues(
                top = statusTop + 108.dp,
                bottom = phoneSheetHeightDp,
            )
        }

        // 1. CONTINUOUS FULL-BLEED MAP BEHIND ALL TRANSLUCENT PANELS (Haze source)
        FlorenceTransitMap(
            stops = mapState.stops,
            lines = mapState.lines,
            buses = mapState.buses,
            selectedStopId = mapState.selectedStop?.id,
            selectedLineId = mapState.selectedLineId,
            busFilter = mapState.busFilter,
            recenterTick = mapState.recenterTick,
            userLocation = mapState.userLocation,
            cameraFocusTick = mapState.cameraFocusTick,
            mapContentPadding = mapContentPadding,
            reducedMotion = reducedMotion,
            onStopClick = { stopId ->
                searchDropdownOpen = false
                onSelectStop(stopId)
            },
            onBusClick = { busId ->
                searchDropdownOpen = false
                onTapBus(busId)
            },
            modifier = Modifier
                .fillMaxSize()
                .hazeSource(state = hazeState, zIndex = 0f),
        )

        // 2. FLOATING TOP OVERLAY: Search capsule + Results + Shape-morphing Filter Chips
        val overlayStartPad = if (isAdaptive) navRailWidth + 12.dp else 12.dp
        val overlayEndPad = if (isAdaptive) sidePaneWidth + 12.dp else 12.dp

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .padding(
                    start = overlayStartPad,
                    end = overlayEndPad,
                    top = statusTop + 8.dp,
                )
                .imePadding(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Capsule Search Bar (Thin Haze)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .hazeFrosted(
                        hazeState = hazeState,
                        tier = HazeTier.THIN,
                        shape = CircleShape,
                    )
                    .padding(start = 16.dp, end = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.Search,
                    contentDescription = null,
                    tint = colors.inkSecondary,
                    modifier = Modifier.size(20.dp),
                )
                Box(modifier = Modifier.weight(1f)) {
                    if (mapState.searchQuery.isEmpty()) {
                        Text(
                            text = "Cerca fermata o linea…",
                            color = colors.inkSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    BasicTextField(
                        value = mapState.searchQuery,
                        onValueChange = {
                            onSearchQueryChange(it)
                            searchDropdownOpen = it.isNotBlank()
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.ink),
                        cursorBrush = SolidColor(colors.cobalt),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (mapState.searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = {
                            onClearSearch()
                            searchDropdownOpen = false
                        },
                        modifier = Modifier.size(36.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Close,
                            contentDescription = "Cancella ricerca",
                            tint = colors.inkSecondary,
                            modifier = Modifier.size(18.dp),
                        )
                    }
                } else {
                    val freshness = mapState.feedFreshness
                    val dotColor = when {
                        !freshness.isLive -> colors.inkSecondary
                        freshness.isStale -> colors.warnDot
                        else -> colors.petrol
                    }
                    val labelColor = when {
                        !freshness.isLive -> colors.inkSecondary
                        freshness.isStale -> colors.warnFg
                        else -> colors.petrolFg
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        LivePulsingDot(
                            reducedMotion = reducedMotion || !freshness.isLive,
                            dotColor = dotColor,
                        )
                        Text(
                            text = freshness.shortLabel,
                            color = labelColor,
                            style = MaterialTheme.typography.labelSmall,
                            maxLines = 1,
                        )
                    }
                }
            }

            // Search Results Dropdown (Thick Haze)
            AnimatedVisibility(visible = searchDropdownOpen && mapState.searchQuery.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp)
                        .hazeFrosted(
                            hazeState = hazeState,
                            tier = HazeTier.THICK,
                            shape = RoundedCornerShape(22.dp),
                        )
                        .verticalScroll(rememberScrollState())
                        .padding(6.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    if (mapState.searchResults.isEmpty) {
                        Text(
                            text = "Nessun risultato per \"${mapState.searchQuery}\".",
                            color = colors.inkSecondary,
                            style = MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.padding(14.dp),
                        )
                    } else {
                        mapState.searchResults.stops.forEach { stop ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onPickSearchStop(stop.id)
                                        searchDropdownOpen = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.LocationOn,
                                    contentDescription = null,
                                    tint = colors.cobalt,
                                    modifier = Modifier.size(20.dp),
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = stop.name,
                                        color = colors.ink,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val stopSubtitle = if (stop.lineIds.isNotEmpty()) {
                                        "${stop.area} · Linee ${stop.lineIds.take(5).joinToString(", ")}"
                                    } else {
                                        stop.area
                                    }
                                    Text(
                                        text = stopSubtitle,
                                        color = colors.inkSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                        mapState.searchResults.lines.forEach { line ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 48.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        onPickSearchLine(line.id)
                                        searchDropdownOpen = false
                                    }
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                LineBadge(lineId = line.id, colorHex = line.colorHex, width = 34.dp, height = 26.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Linea ${line.id}",
                                        color = colors.ink,
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = line.destination,
                                        color = colors.inkSecondary,
                                        style = MaterialTheme.typography.bodySmall,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Shape-Morphing Expressive Filter Chips (8.dp unselected ↔ 999.dp pill selected, Thin Haze)
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                items(BusFilter.entries, key = { it.name }) { filter ->
                    val active = mapState.busFilter == filter
                    val cornerRadius by animateDpAsState(
                        targetValue = if (active) 24.dp else 10.dp,
                        label = "chipMorph",
                    )
                    val shape = RoundedCornerShape(cornerRadius)
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 36.dp)
                            .hazeFrosted(
                                hazeState = hazeState,
                                tier = if (active) HazeTier.REGULAR else HazeTier.THIN,
                                shape = shape,
                                containerTintOverride = if (active) colors.hazeCobaltContainer else null,
                                borderColorOverride = if (active) Color.Transparent else null,
                            )
                            .clickable(role = Role.RadioButton) { onSelectFilter(filter) }
                            .semantics { selected = active }
                            .padding(horizontal = 13.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        if (active) {
                            Icon(
                                imageVector = Icons.Rounded.Check,
                                contentDescription = null,
                                tint = colors.onCobaltContainer,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                        Text(
                            text = filter.label,
                            color = if (active) colors.onCobaltContainer else colors.ink,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }

            // Bus Quick Toast on Phone (top below filters)
            if (!isAdaptive && mapState.toastBus != null && mapState.toastBusLine != null) {
                BusQuickToast(
                    bus = mapState.toastBus!!,
                    line = mapState.toastBusLine!!,
                    hazeState = hazeState,
                    onOpenTrip = {
                        onOpenTrip(
                            mapState.toastBus!!.lineId,
                            mapState.selectedStop?.id ?: "SMN",
                        )
                    },
                    onDismiss = onDismissToast,
                )
            }
        }

        // 3. FLOATING MAP CONTROLS (Squircle FABs in Thin Haze)
        if (isAdaptive) {
            // Adaptive: Bus toast bottom-left of map area, Recenter squircle bottom-right of map area
            if (mapState.toastBus != null && mapState.toastBusLine != null) {
                BusQuickToast(
                    bus = mapState.toastBus!!,
                    line = mapState.toastBusLine!!,
                    hazeState = hazeState,
                    onOpenTrip = {
                        onOpenTrip(
                            mapState.toastBus!!.lineId,
                            mapState.selectedStop?.id ?: "SMN",
                        )
                    },
                    onDismiss = onDismissToast,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(
                            start = navRailWidth + 12.dp,
                            end = sidePaneWidth + 72.dp,
                            bottom = navBottom + 14.dp,
                        ),
                )
            }

            SquircleMapFab(
                icon = Icons.Rounded.MyLocation,
                contentDescription = "Fermata più vicina alla tua posizione",
                hazeState = hazeState,
                onClick = onRecenter,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = sidePaneWidth + 12.dp,
                        bottom = navBottom + 14.dp,
                    ),
            )
        } else {
            // Phone: Theme toggle + Recenter squircle anchored above stop bottom sheet
            Column(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 12.dp, bottom = phoneSheetHeightDp + 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SquircleMapFab(
                    icon = if (colors.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                    contentDescription = "Cambia tema chiaro o scuro",
                    hazeState = hazeState,
                    onClick = onToggleTheme,
                )
                SquircleMapFab(
                    icon = Icons.Rounded.MyLocation,
                    contentDescription = "Fermata più vicina alla tua posizione",
                    hazeState = hazeState,
                    onClick = onRecenter,
                )
            }

            // 4A. PHONE BOTTOM SHEET (Regular Haze, rounded top 28.dp)
            StopBoardPanel(
                mapState = mapState,
                scheduleState = scheduleState,
                hazeState = hazeState,
                isSidePane = false,
                reducedMotion = reducedMotion,
                bottomContentPadding = PaddingValues(bottom = navBottom + 80.dp),
                onToggleSheetDetent = {
                    sheetDetent = when (sheetDetent) {
                        1 -> 2
                        2 -> 0
                        else -> 1
                    }
                },
                onToggleFavorite = onToggleFavorite,
                onSelectSheetTab = { tab ->
                    onSelectSheetTab(tab)
                    if (tab == StopSheetTab.SCHEDULE) sheetDetent = 2 else if (sheetDetent == 2) sheetDetent = 1
                },
                onSelectServiceDay = onSelectServiceDay,
                onSelectScheduleLine = onSelectScheduleLine,
                onOpenTrip = onOpenTrip,
                onResetFilter = { onSelectFilter(BusFilter.ALL) },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(phoneSheetHeightDp),
            )
        }

        // 4B. FOLDABLE / TABLET RIGHT TRANSLUCENT HAZE PANE (Stop Board OR Trip Detail)
        if (isAdaptive) {
            Box(
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .width(sidePaneWidth)
                    .fillMaxHeight(),
            ) {
                if (activeTripDetail != null) {
                    TripDetailContent(
                        trip = activeTripDetail,
                        hazeState = hazeState,
                        isSidePane = true,
                        reducedMotion = reducedMotion,
                        bottomPadding = PaddingValues(bottom = navBottom + 12.dp),
                        onBack = onCloseTrip,
                        onStopClick = { stopId ->
                            onSelectStop(stopId)
                            onCloseTrip()
                        },
                    )
                } else {
                    StopBoardPanel(
                        mapState = mapState,
                        scheduleState = scheduleState,
                        hazeState = hazeState,
                        isSidePane = true,
                        reducedMotion = reducedMotion,
                        bottomContentPadding = PaddingValues(bottom = navBottom + 12.dp),
                        onToggleSheetDetent = {},
                        onToggleFavorite = onToggleFavorite,
                        onSelectSheetTab = onSelectSheetTab,
                        onSelectServiceDay = onSelectServiceDay,
                        onSelectScheduleLine = onSelectScheduleLine,
                        onOpenTrip = onOpenTrip,
                        onResetFilter = { onSelectFilter(BusFilter.ALL) },
                        modifier = Modifier.fillMaxSize(),
                    )
                }
            }
        }
    }
}

@Composable
private fun SquircleMapFab(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    hazeState: HazeState,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier = modifier
            .size(48.dp)
            .hazeFrosted(
                hazeState = hazeState,
                tier = HazeTier.THIN,
                shape = shape,
                containerTintOverride = colors.hazeCobaltContainer,
            )
            .clickable(role = Role.Button, onClick = onClick)
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.onCobaltContainer,
            modifier = Modifier.size(21.dp),
        )
    }
}

@Composable
private fun StopBoardPanel(
    mapState: MapUiState,
    scheduleState: ScheduleUiState,
    hazeState: HazeState,
    isSidePane: Boolean,
    reducedMotion: Boolean,
    bottomContentPadding: PaddingValues,
    onToggleSheetDetent: () -> Unit,
    onToggleFavorite: (String) -> Unit,
    onSelectSheetTab: (StopSheetTab) -> Unit,
    onSelectServiceDay: (com.fabiocati.firenzebus.shared.domain.model.ServiceDay) -> Unit,
    onSelectScheduleLine: (String?) -> Unit,
    onOpenTrip: (lineId: String, originStopId: String) -> Unit,
    onResetFilter: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val stop = mapState.selectedStop ?: return
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val panelShape = if (isSidePane) RectangleShape else RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

    Box(
        modifier = modifier.hazeSource(state = hazeState, zIndex = 1f),
    ) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .hazeFrosted(
                hazeState = hazeState,
                tier = HazeTier.REGULAR,
                shape = panelShape,
            )
            .padding(top = if (isSidePane) statusTop + 10.dp else 0.dp),
    ) {
        if (!isSidePane) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(role = Role.Button, onClick = onToggleSheetDetent)
                    .semantics { contentDescription = "Espandi o riduci pannello fermata" }
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(36.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(colors.ink.copy(alpha = 0.30f)),
                )
            }
        }

        // Stop header + favorite star
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stop.name,
                    color = colors.ink,
                    style = MaterialTheme.typography.headlineSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                val distancePart = mapState.selectedStopDistanceMeters?.let { meters ->
                    " · ${GeoDistance.formatDistance(meters)}"
                }.orEmpty()
                Text(
                    text = if (mapState.sheetTab == StopSheetTab.SCHEDULE) {
                        "${stop.area}$distancePart · Orario giornaliero"
                    } else {
                        "${stop.area}$distancePart · ${mapState.arrivals.size} corse"
                    },
                    color = colors.inkSecondary,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            IconButton(
                onClick = { onToggleFavorite(stop.id) },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = if (mapState.isSelectedStopFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                    contentDescription = if (mapState.isSelectedStopFavorite) {
                        "Rimuovi ${stop.name} dai preferiti"
                    } else {
                        "Salva ${stop.name} nei preferiti"
                    },
                    tint = if (mapState.isSelectedStopFavorite) colors.favoriteStar else colors.inkSecondary,
                )
            }
        }

        // Live / Orari oggi segmented control
        StopModeSegmentedSwitch(
            selectedTab = mapState.sheetTab,
            hazeState = null,
            reducedMotion = reducedMotion,
            onSelectTab = onSelectSheetTab,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp),
        )

        if (mapState.sheetTab == StopSheetTab.SCHEDULE) {
            StopScheduleContent(
                state = scheduleState,
                hazeState = null,
                bottomContentPadding = bottomContentPadding,
                onSelectServiceDay = onSelectServiceDay,
                onSelectLineFilter = onSelectScheduleLine,
                onOpenTrip = onOpenTrip,
                modifier = Modifier.weight(1f),
            )
        } else {
            if (isSidePane) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = "${mapState.arrivals.size} corse",
                        color = colors.inkSecondary,
                        style = MaterialTheme.typography.bodySmall.copy(fontFeatureSettings = "tnum"),
                    )
                    Text("·", color = colors.inkTertiary, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "${mapState.onTimeCount} in orario",
                        color = colors.onTimeFg,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                    Text("·", color = colors.inkTertiary, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "${mapState.heavyDelayCount} ritardi ≥4m",
                        color = colors.lateFg,
                        style = MaterialTheme.typography.bodySmall.copy(
                            fontWeight = FontWeight.SemiBold,
                            fontFeatureSettings = "tnum",
                        ),
                    )
                }
            }

            if (mapState.arrivals.isEmpty()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "Nessuna corsa per il filtro selezionato.",
                        color = colors.inkSecondary,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .background(colors.cobaltContainer)
                            .clickable(role = Role.Button, onClick = onResetFilter)
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                    ) {
                        Text(
                            text = "Mostra tutte",
                            color = colors.onCobaltContainer,
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(
                        start = 12.dp,
                        end = 12.dp,
                        top = 4.dp,
                        bottom = bottomContentPadding.calculateBottomPadding() + 16.dp,
                    ),
                    verticalArrangement = Arrangement.spacedBy(2.5.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    itemsIndexed(
            mapState.arrivals,
            key = { idx, arrival -> "${arrival.lineId}_${arrival.estimatedTimeText}_$idx" },
        ) { idx, arrival ->
                        ArrivalRowItem(
                            arrival = arrival,
                            index = idx,
                            totalCount = mapState.arrivals.size,
                            isFocused = mapState.selectedLineId == arrival.lineId,
                            onClick = { onOpenTrip(arrival.lineId, stop.id) },
                        )
                    }
                }
            }
        }
    }
    }
}
