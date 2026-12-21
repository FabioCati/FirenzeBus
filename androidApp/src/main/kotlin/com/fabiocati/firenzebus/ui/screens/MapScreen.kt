package com.fabiocati.firenzebus.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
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
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetState
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.collapse
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.expand
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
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
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

private enum class AdaptiveSheetDetent {
    HIDDEN,
    PARTIALLY_EXPANDED,
    EXPANDED,
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapScreen(
    mapState: MapUiState,
    scheduleState: ScheduleUiState,
    activeTripDetail: TripDetail?,
    formFactor: FirenzeFormFactor,
    hingeWidthDp: Dp,
    hazeState: HazeState,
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
    val coroutineScope = rememberCoroutineScope()

    val sheetState = rememberBottomSheetState(
        initialValue = SheetValue.PartiallyExpanded,
        enabledValues = setOf(
            SheetValue.Hidden,
            SheetValue.PartiallyExpanded,
            SheetValue.Expanded,
        ),
    )
    val scaffoldState = rememberBottomSheetScaffoldState(bottomSheetState = sheetState)
    var searchDropdownOpen by rememberSaveable { mutableStateOf(false) }
    var adaptiveDetent by rememberSaveable { mutableStateOf(AdaptiveSheetDetent.PARTIALLY_EXPANDED) }
    var lastObservedStopId by remember { mutableStateOf(mapState.selectedStop?.id) }

    LaunchedEffect(mapState.selectedStop?.id) {
        val currentId = mapState.selectedStop?.id
        if (currentId != null && lastObservedStopId != null && currentId != lastObservedStopId) {
            if (adaptiveDetent == AdaptiveSheetDetent.HIDDEN) {
                adaptiveDetent = AdaptiveSheetDetent.PARTIALLY_EXPANDED
            }
        }
        lastObservedStopId = currentId
    }

    LaunchedEffect(activeTripDetail) {
        if (isAdaptive && activeTripDetail != null) {
            adaptiveDetent = AdaptiveSheetDetent.EXPANDED
        }
    }

    fun ensureStopDetailsVisible(expand: Boolean = false) {
        if (isAdaptive) {
            adaptiveDetent = when {
                expand -> AdaptiveSheetDetent.EXPANDED
                adaptiveDetent == AdaptiveSheetDetent.HIDDEN -> AdaptiveSheetDetent.PARTIALLY_EXPANDED
                else -> adaptiveDetent
            }
            return
        }
        coroutineScope.launch {
            if (expand) {
                sheetState.expand()
            } else if (sheetState.currentValue == SheetValue.Hidden || sheetState.targetValue == SheetValue.Hidden) {
                sheetState.partialExpand()
            }
        }
    }

    BackHandler(enabled = searchDropdownOpen) {
        searchDropdownOpen = false
    }

    BackHandler(enabled = !isAdaptive && !searchDropdownOpen && sheetState.currentValue == SheetValue.Expanded) {
        coroutineScope.launch { sheetState.partialExpand() }
    }

    BackHandler(
        enabled = isAdaptive &&
            !searchDropdownOpen &&
            activeTripDetail == null &&
            adaptiveDetent != AdaptiveSheetDetent.HIDDEN,
    ) {
        adaptiveDetent = when (adaptiveDetent) {
            AdaptiveSheetDetent.EXPANDED -> AdaptiveSheetDetent.PARTIALLY_EXPANDED
            AdaptiveSheetDetent.PARTIALLY_EXPANDED -> AdaptiveSheetDetent.HIDDEN
            AdaptiveSheetDetent.HIDDEN -> AdaptiveSheetDetent.HIDDEN
        }
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val totalWidth = maxWidth
        val totalHeight = maxHeight
        val density = LocalDensity.current
        val navRailWidth = if (isAdaptive) 80.dp else 0.dp
        val fullSidePaneWidth = when (formFactor) {
            FirenzeFormFactor.PHONE -> 0.dp
            FirenzeFormFactor.FOLDABLE -> ((totalWidth - hingeWidthDp) / 2f).coerceIn(320.dp, 420.dp)
            FirenzeFormFactor.TABLET -> 368.dp
        }

        val adaptiveExpandedHeight = (maxHeight - statusTop - 12.dp).coerceAtLeast(360.dp)
        val adaptiveHalfHeight = (maxHeight * 0.50f)
            .coerceIn(280.dp, (adaptiveExpandedHeight - 64.dp).coerceAtLeast(280.dp))
        val adaptiveHalfPx = with(density) { adaptiveHalfHeight.toPx() }
        val adaptiveExpandedPx = with(density) { adaptiveExpandedHeight.toPx() }

        val effectiveAdaptiveDetent = if (activeTripDetail != null && adaptiveDetent == AdaptiveSheetDetent.HIDDEN) {
            AdaptiveSheetDetent.EXPANDED
        } else {
            adaptiveDetent
        }
        val showAdaptiveSidePane = isAdaptive && effectiveAdaptiveDetent != AdaptiveSheetDetent.HIDDEN
        val targetAdaptiveHeightPx = when (effectiveAdaptiveDetent) {
            AdaptiveSheetDetent.HIDDEN -> 0f
            AdaptiveSheetDetent.PARTIALLY_EXPANDED -> adaptiveHalfPx
            AdaptiveSheetDetent.EXPANDED -> adaptiveExpandedPx
        }
        val adaptiveSheetHeightPx = remember { Animatable(targetAdaptiveHeightPx) }

        LaunchedEffect(targetAdaptiveHeightPx, isAdaptive) {
            if (isAdaptive) {
                adaptiveSheetHeightPx.animateTo(
                    targetValue = targetAdaptiveHeightPx,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
        }

        fun settleAdaptiveSheet(velocityY: Float) {
            val current = adaptiveSheetHeightPx.value
            val nextDetent = when {
                velocityY < -450f -> if (current < adaptiveHalfPx * 0.85f) {
                    AdaptiveSheetDetent.PARTIALLY_EXPANDED
                } else {
                    AdaptiveSheetDetent.EXPANDED
                }
                velocityY > 450f -> if (current > adaptiveHalfPx * 1.15f) {
                    AdaptiveSheetDetent.PARTIALLY_EXPANDED
                } else {
                    AdaptiveSheetDetent.HIDDEN
                }
                else -> {
                    val dHidden = abs(current - 0f)
                    val dHalf = abs(current - adaptiveHalfPx)
                    val dExpanded = abs(current - adaptiveExpandedPx)
                    when {
                        dHidden <= dHalf && dHidden <= dExpanded -> AdaptiveSheetDetent.HIDDEN
                        dHalf <= dExpanded -> AdaptiveSheetDetent.PARTIALLY_EXPANDED
                        else -> AdaptiveSheetDetent.EXPANDED
                    }
                }
            }
            if (nextDetent == AdaptiveSheetDetent.HIDDEN && activeTripDetail != null) {
                onCloseTrip()
            }
            adaptiveDetent = nextDetent
            val snapTarget = when (nextDetent) {
                AdaptiveSheetDetent.HIDDEN -> 0f
                AdaptiveSheetDetent.PARTIALLY_EXPANDED -> adaptiveHalfPx
                AdaptiveSheetDetent.EXPANDED -> adaptiveExpandedPx
            }
            coroutineScope.launch {
                adaptiveSheetHeightPx.animateTo(
                    targetValue = snapTarget,
                    animationSpec = spring(
                        dampingRatio = Spring.DampingRatioNoBouncy,
                        stiffness = Spring.StiffnessMediumLow,
                    ),
                )
            }
        }

        val adaptiveNestedScroll = remember(adaptiveHalfPx, adaptiveExpandedPx, activeTripDetail) {
            object : NestedScrollConnection {
                override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                    // Dragging UP while sheet is below full height expands sheet before scrolling inner list
                    if (available.y < 0f && adaptiveSheetHeightPx.value < adaptiveExpandedPx - 1f) {
                        val next = (adaptiveSheetHeightPx.value - available.y).coerceIn(0f, adaptiveExpandedPx)
                        val consumedY = adaptiveSheetHeightPx.value - next
                        coroutineScope.launch { adaptiveSheetHeightPx.snapTo(next) }
                        return Offset(0f, consumedY)
                    }
                    return Offset.Zero
                }

                override fun onPostScroll(
                    consumed: Offset,
                    available: Offset,
                    source: NestedScrollSource,
                ): Offset {
                    // Dragging DOWN once inner list is at the top collapses sheet smoothly
                    if (available.y > 0f && adaptiveSheetHeightPx.value > 0f) {
                        val next = (adaptiveSheetHeightPx.value - available.y).coerceIn(0f, adaptiveExpandedPx)
                        val consumedY = adaptiveSheetHeightPx.value - next
                        coroutineScope.launch { adaptiveSheetHeightPx.snapTo(next) }
                        return Offset(0f, consumedY)
                    }
                    return Offset.Zero
                }

                override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                    val cur = adaptiveSheetHeightPx.value
                    val notAtRest = abs(cur - 0f) > 2f &&
                        abs(cur - adaptiveHalfPx) > 2f &&
                        abs(cur - adaptiveExpandedPx) > 2f
                    if (notAtRest) {
                        settleAdaptiveSheet(available.y)
                    }
                    return Velocity.Zero
                }
            }
        }

        val sidePaneWidth by animateDpAsState(
            targetValue = if (showAdaptiveSidePane) fullSidePaneWidth else 0.dp,
            label = "adaptiveSidePaneWidth",
        )
        val topOverlayRightClearance by animateDpAsState(
            targetValue = if (isAdaptive && effectiveAdaptiveDetent == AdaptiveSheetDetent.EXPANDED) {
                fullSidePaneWidth
            } else {
                0.dp
            },
            label = "adaptiveTopOverlayClearance",
        )

        val bottomNavBarHeight = navBottom + 76.dp
        val topOverlayClearance = statusTop + 112.dp
        val maxExpandedHeight = (maxHeight - topOverlayClearance).coerceAtLeast(maxHeight * 0.65f)
        val phonePeekHeight = (maxHeight * 0.50f)
            .coerceAtMost((maxExpandedHeight - 64.dp).coerceAtLeast(bottomNavBarHeight + 96.dp))
            .coerceAtLeast(bottomNavBarHeight + 96.dp)
        val phoneExpandedHeight = maxExpandedHeight
            .coerceAtLeast(phonePeekHeight + 48.dp)
            .coerceAtMost(maxHeight)

        val phoneMapBottomPadding = when (sheetState.targetValue) {
            SheetValue.Hidden -> bottomNavBarHeight
            SheetValue.Expanded -> phoneExpandedHeight * 0.65f
            SheetValue.PartiallyExpanded -> phonePeekHeight
        }
        val mapContentPadding = if (isAdaptive) {
            PaddingValues(
                start = navRailWidth,
                top = statusTop + 108.dp,
                end = topOverlayRightClearance,
                bottom = if (effectiveAdaptiveDetent == AdaptiveSheetDetent.PARTIALLY_EXPANDED) {
                    adaptiveHalfHeight * 0.35f
                } else {
                    navBottom
                },
            )
        } else {
            PaddingValues(
                top = statusTop + 108.dp,
                bottom = phoneMapBottomPadding,
            )
        }

        if (isAdaptive) {
            // 1A. ADAPTIVE (Foldable / Tablet): Full-bleed map + right-anchored draggable Bottom Sheet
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
                onStopClick = { stopId ->
                    searchDropdownOpen = false
                    if (adaptiveDetent == AdaptiveSheetDetent.HIDDEN) {
                        adaptiveDetent = AdaptiveSheetDetent.PARTIALLY_EXPANDED
                    }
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

            // Floating pill to re-open closed right bottom sheet on Foldable / Tablet
            val collapsedStop = mapState.selectedStop
            AnimatedVisibility(
                visible = !showAdaptiveSidePane && collapsedStop != null,
                enter = fadeIn() + slideInVertically { it / 2 },
                exit = fadeOut() + slideOutVertically { it / 2 },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = 72.dp,
                        bottom = navBottom + 14.dp,
                    ),
            ) {
                if (collapsedStop != null) {
                    Row(
                        modifier = Modifier
                            .defaultMinSize(minHeight = 48.dp)
                            .hazeFrosted(
                                hazeState = hazeState,
                                tier = HazeTier.REGULAR,
                                shape = CircleShape,
                            )
                            .clickable(role = Role.Button) {
                                adaptiveDetent = AdaptiveSheetDetent.PARTIALLY_EXPANDED
                            }
                            .semantics {
                                contentDescription = "Mostra dettagli fermata ${collapsedStop.name}"
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.KeyboardArrowUp,
                            contentDescription = null,
                            tint = colors.cobalt,
                            modifier = Modifier.size(20.dp),
                        )
                        Text(
                            text = collapsedStop.name,
                            color = colors.ink,
                            style = MaterialTheme.typography.titleSmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            SquircleMapFab(
                icon = Icons.Rounded.MyLocation,
                contentDescription = "Fermata più vicina alla tua posizione",
                hazeState = hazeState,
                onClick = {
                    if (adaptiveDetent == AdaptiveSheetDetent.HIDDEN) {
                        adaptiveDetent = AdaptiveSheetDetent.PARTIALLY_EXPANDED
                    }
                    onRecenter()
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(
                        end = sidePaneWidth + 12.dp,
                        bottom = navBottom + 14.dp,
                    ),
            )

            // Right-anchored draggable Bottom Sheet on Foldable / Tablet (sized strictly to visible height
            // so the map area above the sheet stays 100% interactive!)
            val currentSheetHeightDp = with(density) { adaptiveSheetHeightPx.value.coerceAtLeast(0f).toDp() }
            if (adaptiveSheetHeightPx.value > 0.5f) {
                Box(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .width(fullSidePaneWidth)
                        .height(currentSheetHeightDp)
                        .nestedScroll(adaptiveNestedScroll)
                        .draggable(
                            orientation = Orientation.Vertical,
                            state = rememberDraggableState { delta ->
                                val next = (adaptiveSheetHeightPx.value - delta).coerceIn(0f, adaptiveExpandedPx)
                                coroutineScope.launch { adaptiveSheetHeightPx.snapTo(next) }
                            },
                            onDragStopped = { velocity ->
                                settleAdaptiveSheet(velocity)
                            },
                        ),
                ) {
                    if (activeTripDetail != null) {
                        TripDetailContent(
                            trip = activeTripDetail,
                            hazeState = hazeState,
                            isSidePane = true,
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
                            bottomContentPadding = PaddingValues(bottom = navBottom + 12.dp),
                            sheetState = null,
                            isSideSheetExpanded = effectiveAdaptiveDetent == AdaptiveSheetDetent.EXPANDED,
                            onToggleSideSheetDetent = {
                                adaptiveDetent = if (effectiveAdaptiveDetent == AdaptiveSheetDetent.EXPANDED) {
                                    AdaptiveSheetDetent.PARTIALLY_EXPANDED
                                } else {
                                    AdaptiveSheetDetent.EXPANDED
                                }
                            },
                            onClosePane = { adaptiveDetent = AdaptiveSheetDetent.HIDDEN },
                            onToggleFavorite = onToggleFavorite,
                            onSelectSheetTab = { tab ->
                                onSelectSheetTab(tab)
                                if (tab == StopSheetTab.SCHEDULE) {
                                    adaptiveDetent = AdaptiveSheetDetent.EXPANDED
                                }
                            },
                            onSelectServiceDay = onSelectServiceDay,
                            onSelectScheduleLine = onSelectScheduleLine,
                            onOpenTrip = onOpenTrip,
                            onResetFilter = { onSelectFilter(BusFilter.ALL) },
                            modifier = Modifier.fillMaxSize(),
                        )
                    }
                }
            }
        } else {
            // 1B. PHONE: Official Material 3 BottomSheetScaffold with native drag / fling / nested scroll
            val sheetShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
            BottomSheetScaffold(
                scaffoldState = scaffoldState,
                sheetPeekHeight = if (mapState.selectedStop != null) phonePeekHeight else 0.dp,
                sheetMaxWidth = Dp.Unspecified,
                sheetShape = sheetShape,
                sheetContainerColor = Color.Transparent,
                sheetContentColor = colors.ink,
                sheetTonalElevation = 0.dp,
                sheetShadowElevation = 0.dp,
                sheetDragHandle = null,
                sheetSwipeEnabled = mapState.selectedStop != null,
                containerColor = Color.Transparent,
                sheetContent = {
                    if (mapState.selectedStop != null) {
                        StopBoardPanel(
                            mapState = mapState,
                            scheduleState = scheduleState,
                            hazeState = hazeState,
                            isSidePane = false,
                            bottomContentPadding = PaddingValues(bottom = navBottom + 80.dp),
                            sheetState = sheetState,
                            onToggleFavorite = onToggleFavorite,
                            onSelectSheetTab = { tab ->
                                onSelectSheetTab(tab)
                                if (tab == StopSheetTab.SCHEDULE) {
                                    ensureStopDetailsVisible(expand = true)
                                }
                            },
                            onSelectServiceDay = onSelectServiceDay,
                            onSelectScheduleLine = onSelectScheduleLine,
                            onOpenTrip = onOpenTrip,
                            onResetFilter = { onSelectFilter(BusFilter.ALL) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(phoneExpandedHeight),
                        )
                    }
                },
                modifier = Modifier.fillMaxSize(),
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    // Continuous full-bleed map behind translucent sheet (Haze source)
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
                        onStopClick = { stopId ->
                            searchDropdownOpen = false
                            onSelectStop(stopId)
                            ensureStopDetailsVisible()
                        },
                        onBusClick = { busId ->
                            searchDropdownOpen = false
                            onTapBus(busId)
                        },
                        modifier = Modifier
                            .fillMaxSize()
                            .hazeSource(state = hazeState, zIndex = 0f),
                    )

                    // Phone map controls tracking the bottom sheet offset in real time
                    val density = LocalDensity.current
                    val totalHeightPx = with(density) { totalHeight.toPx() }
                    val peekHeightPx = with(density) { phonePeekHeight.toPx() }
                    val bottomNavHeightPx = with(density) { bottomNavBarHeight.toPx() }
                    val fabGapPx = with(density) { 12.dp.toPx() }
                    val fabColumnHeightPx = with(density) { (48.dp + 8.dp + 48.dp).toPx() }
                    val minFabBottomY = with(density) { (topOverlayClearance + 12.dp).toPx() } + fabColumnHeightPx
                    val maxFabBottomY = (totalHeightPx - bottomNavHeightPx - fabGapPx).coerceAtLeast(minFabBottomY)

                    Column(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(end = 12.dp)
                            .offset {
                                val sheetTopY = runCatching { sheetState.requireOffset() }
                                    .getOrElse { totalHeightPx - peekHeightPx }
                                val desiredBottomY = sheetTopY - fabGapPx
                                val clampedBottomY = desiredBottomY.coerceIn(minFabBottomY, maxFabBottomY)
                                IntOffset(x = 0, y = (clampedBottomY - totalHeightPx).roundToInt())
                            },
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
                            onClick = {
                                onRecenter()
                                ensureStopDetailsVisible()
                            },
                        )
                    }

                    // Compact re-open pill when user drags the sheet closed (Hidden)
                    val selectedStop = mapState.selectedStop
                    AnimatedVisibility(
                        visible = (selectedStop != null) && (sheetState.targetValue == SheetValue.Hidden),
                        enter = fadeIn() + slideInVertically { it / 2 },
                        exit = fadeOut() + slideOutVertically { it / 2 },
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 12.dp, end = 72.dp, bottom = bottomNavBarHeight + 12.dp),
                    ) {
                        if (selectedStop != null) {
                            Row(
                                modifier = Modifier
                                    .defaultMinSize(minHeight = 48.dp)
                                    .hazeFrosted(
                                        hazeState = hazeState,
                                        tier = HazeTier.REGULAR,
                                        shape = CircleShape,
                                    )
                                    .clickable(role = Role.Button) { ensureStopDetailsVisible() }
                                    .semantics {
                                        contentDescription = "Mostra dettagli fermata ${selectedStop.name}"
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.KeyboardArrowUp,
                                    contentDescription = null,
                                    tint = colors.cobalt,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = selectedStop.name,
                                    color = colors.ink,
                                    style = MaterialTheme.typography.titleSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 2. FLOATING TOP OVERLAY: Search capsule + Results + Shape-morphing Filter Chips
        // Placed above the scaffold so the search dropdown cleanly overlays an expanded sheet.
        val overlayStartPad = if (isAdaptive) navRailWidth + 12.dp else 12.dp
        val overlayEndPad = if (isAdaptive) topOverlayRightClearance + 12.dp else 12.dp

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .then(if (isAdaptive) Modifier.widthIn(max = 520.dp) else Modifier.fillMaxWidth())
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
                            animate = freshness.isLive,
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
                                        ensureStopDetailsVisible()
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
                                        ensureStopDetailsVisible()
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

            // Shape-Morphing Expressive Filter Chips (10.dp unselected ↔ 24.dp pill selected, Thin Haze)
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun StopBoardPanel(
    mapState: MapUiState,
    scheduleState: ScheduleUiState,
    hazeState: HazeState,
    isSidePane: Boolean,
    bottomContentPadding: PaddingValues,
    sheetState: SheetState?,
    onToggleFavorite: (String) -> Unit,
    onSelectSheetTab: (StopSheetTab) -> Unit,
    onSelectServiceDay: (com.fabiocati.firenzebus.shared.domain.model.ServiceDay) -> Unit,
    onSelectScheduleLine: (String?) -> Unit,
    onOpenTrip: (lineId: String, originStopId: String) -> Unit,
    onResetFilter: () -> Unit,
    modifier: Modifier = Modifier,
    isSideSheetExpanded: Boolean = false,
    onToggleSideSheetDetent: (() -> Unit)? = null,
    onClosePane: (() -> Unit)? = null,
) {
    val colors = LocalFirenzeColors.current
    val stop = mapState.selectedStop ?: return
    val panelShape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)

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
            ),
    ) {
        if (!isSidePane && sheetState != null) {
            val dragHandleScope = rememberCoroutineScope()
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button) {
                            dragHandleScope.launch {
                                when (sheetState.currentValue) {
                                    SheetValue.Expanded -> sheetState.partialExpand()
                                    SheetValue.PartiallyExpanded -> sheetState.expand()
                                    SheetValue.Hidden -> sheetState.partialExpand()
                                }
                            }
                        }
                        .semantics(mergeDescendants = true) {
                            if (sheetState.currentValue == SheetValue.PartiallyExpanded) {
                                expand("Espandi pannello fermata") {
                                    dragHandleScope.launch { sheetState.expand() }
                                    true
                                }
                            } else if (sheetState.currentValue == SheetValue.Expanded) {
                                collapse("Riduci pannello fermata") {
                                    dragHandleScope.launch { sheetState.partialExpand() }
                                    true
                                }
                            }
                            if (sheetState.currentValue != SheetValue.Hidden) {
                                dismiss("Chiudi pannello fermata") {
                                    dragHandleScope.launch { sheetState.hide() }
                                    true
                                }
                            }
                        }
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = colors.ink.copy(alpha = 0.30f),
                    )
                }
            }
        } else if (isSidePane && onToggleSideSheetDetent != null) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable(role = Role.Button, onClick = onToggleSideSheetDetent)
                        .semantics(mergeDescendants = true) {
                            if (isSideSheetExpanded) {
                                collapse("Riduci pannello fermata") {
                                    onToggleSideSheetDetent()
                                    true
                                }
                            } else {
                                expand("Espandi pannello fermata") {
                                    onToggleSideSheetDetent()
                                    true
                                }
                            }
                            if (onClosePane != null) {
                                dismiss("Chiudi pannello fermata") {
                                    onClosePane()
                                    true
                                }
                            }
                        }
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BottomSheetDefaults.DragHandle(
                        color = colors.ink.copy(alpha = 0.30f),
                    )
                }
            }
        }

        // Stop header + favorite star
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(
                    start = 18.dp,
                    end = 18.dp,
                    top = 0.dp,
                    bottom = 4.dp,
                ),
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

            if (isSidePane && onClosePane != null) {
                IconButton(
                    onClick = onClosePane,
                    modifier = Modifier.size(48.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Chiudi pannello fermata",
                        tint = colors.inkSecondary,
                    )
                }
            }
        }

        // Live / Orari oggi segmented control
        StopModeSegmentedSwitch(
            selectedTab = mapState.sheetTab,
            hazeState = null,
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
