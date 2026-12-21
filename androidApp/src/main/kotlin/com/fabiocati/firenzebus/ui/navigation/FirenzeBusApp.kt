package com.fabiocati.firenzebus.ui.navigation

import android.app.Activity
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
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.DirectionsBus
import androidx.compose.material.icons.outlined.Map
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.DirectionsBus
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Map
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.adaptive.ExperimentalMaterial3AdaptiveApi
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.material3.adaptive.layout.calculatePaneScaffoldDirective
import androidx.compose.material3.adaptive.navigation3.ListDetailSceneStrategy
import androidx.compose.material3.adaptive.navigation3.rememberListDetailSceneStrategy
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.ui.NavDisplay
import androidx.window.layout.FoldingFeature
import androidx.window.layout.WindowInfoTracker
import com.fabiocati.firenzebus.location.rememberUserLocationController
import com.fabiocati.firenzebus.shared.presentation.FavoritesViewModel
import com.fabiocati.firenzebus.shared.presentation.LinesViewModel
import com.fabiocati.firenzebus.shared.presentation.MapViewModel
import com.fabiocati.firenzebus.shared.presentation.ScheduleViewModel
import com.fabiocati.firenzebus.shared.presentation.ThemeViewModel
import com.fabiocati.firenzebus.shared.presentation.TripDetailViewModel
import com.fabiocati.firenzebus.ui.screens.FavoriteDetailPane
import com.fabiocati.firenzebus.ui.screens.FavoritesListPane
import com.fabiocati.firenzebus.ui.screens.LineDetailPane
import com.fabiocati.firenzebus.ui.screens.LinesListPane
import com.fabiocati.firenzebus.ui.screens.MapScreen
import com.fabiocati.firenzebus.ui.screens.TripDetailContent
import com.fabiocati.firenzebus.ui.theme.FirenzeBusTheme
import com.fabiocati.firenzebus.ui.theme.HazeTier
import com.fabiocati.firenzebus.ui.theme.LocalFirenzeColors
import com.fabiocati.firenzebus.ui.theme.hazeFrosted
import dev.chrisbanes.haze.HazeState
import kotlinx.serialization.Serializable
import org.koin.compose.koinInject

enum class FirenzeFormFactor {
    PHONE,
    FOLDABLE,
    TABLET,
}

enum class TopLevelTab(
    val label: String,
    val icon: ImageVector,
    val selectedIcon: ImageVector,
) {
    MAP("Mappa", Icons.Outlined.Map, Icons.Rounded.Map),
    LINES("Linee", Icons.Outlined.DirectionsBus, Icons.Rounded.DirectionsBus),
    FAVORITES("Preferiti", Icons.Outlined.StarOutline, Icons.Rounded.Star),
}

// Type-safe Jetpack Navigation 3 NavKeys
@Serializable
data object MapNavKey : NavKey

@Serializable
data class TripDetailNavKey(val lineId: String, val originStopId: String) : NavKey

@Serializable
data object LinesListNavKey : NavKey

@Serializable
data class LineDetailNavKey(val lineId: String) : NavKey

@Serializable
data object FavoritesListNavKey : NavKey

@Serializable
data class FavoriteDetailNavKey(val stopId: String) : NavKey

@OptIn(ExperimentalMaterial3AdaptiveApi::class)
@Composable
fun FirenzeBusRoot(
    mapViewModel: MapViewModel = koinInject(),
    scheduleViewModel: ScheduleViewModel = koinInject(),
    tripDetailViewModel: TripDetailViewModel = koinInject(),
    linesViewModel: LinesViewModel = koinInject(),
    favoritesViewModel: FavoritesViewModel = koinInject(),
    themeViewModel: ThemeViewModel = koinInject(),
) {
    val themeState by themeViewModel.uiState.collectAsState()
    val mapState by mapViewModel.uiState.collectAsState()
    val scheduleState by scheduleViewModel.uiState.collectAsState()
    val tripState by tripDetailViewModel.uiState.collectAsState()
    val linesState by linesViewModel.uiState.collectAsState()
    val favoritesState by favoritesViewModel.uiState.collectAsState()

    FirenzeBusTheme(themeMode = themeState.themeMode) {
        val colors = LocalFirenzeColors.current
        val context = LocalContext.current
        val density = LocalDensity.current

        // Track foldable hinge posture via androidx.window FoldingFeature
        var foldingFeature by remember { mutableStateOf<FoldingFeature?>(null) }
        LaunchedEffect(context) {
            val activity = context as? Activity ?: return@LaunchedEffect
            WindowInfoTracker.getOrCreate(activity)
                .windowLayoutInfo(activity)
                .collect { layoutInfo ->
                    foldingFeature = layoutInfo.displayFeatures
                        .filterIsInstance<FoldingFeature>()
                        .firstOrNull()
                }
        }

        val hingeWidthDp: Dp = remember(foldingFeature, density) {
            val bounds = foldingFeature?.bounds
            if (bounds != null && foldingFeature?.orientation == FoldingFeature.Orientation.VERTICAL) {
                with(density) { bounds.width().toDp().coerceAtLeast(12.dp) }
            } else {
                0.dp
            }
        }

        // Persistent Navigation 3 back stacks (one per top-level tab, survives config changes)
        var currentTab by rememberSaveable { mutableStateOf(TopLevelTab.MAP) }
        val mapBackStack = rememberNavBackStack(MapNavKey)
        val linesBackStack = rememberNavBackStack(LinesListNavKey)
        val favoritesBackStack = rememberNavBackStack(FavoritesListNavKey)

        val activeBackStack = when (currentTab) {
            TopLevelTab.MAP -> mapBackStack
            TopLevelTab.LINES -> linesBackStack
            TopLevelTab.FAVORITES -> favoritesBackStack
        }

        // Material 3 Adaptive Navigation 3 ListDetailSceneStrategy for Lines & Favorites
        val windowAdaptiveInfo = currentWindowAdaptiveInfoV2()
        val directive = remember(windowAdaptiveInfo) {
            calculatePaneScaffoldDirective(windowAdaptiveInfo)
                .copy(horizontalPartitionSpacerSize = 0.dp)
        }
        val listDetailStrategy = rememberListDetailSceneStrategy<NavKey>(directive = directive)

        val hazeState = remember { HazeState() }

        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        ) {
            val formFactor = when {
                foldingFeature?.orientation == FoldingFeature.Orientation.VERTICAL -> FirenzeFormFactor.FOLDABLE
                maxWidth >= 960.dp -> FirenzeFormFactor.TABLET
                maxWidth >= 600.dp -> FirenzeFormFactor.FOLDABLE
                else -> FirenzeFormFactor.PHONE
            }
            val isAdaptive = formFactor != FirenzeFormFactor.PHONE
            val navRailWidth = if (isAdaptive) 80.dp else 0.dp
            val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

            // Helper to open trip: phone pushes TripDetailNavKey full-screen; foldable/tablet opens right pane on Map
            fun openTripAdaptive(lineId: String, originStopId: String) {
                mapViewModel.onOpenTrip(lineId, originStopId)
                if (isAdaptive) {
                    currentTab = TopLevelTab.MAP
                } else {
                    currentTab = TopLevelTab.MAP
                    if (mapBackStack.lastOrNull() !is TripDetailNavKey) {
                        mapBackStack.add(TripDetailNavKey(lineId, originStopId))
                    }
                }
            }

            // Ensure switching from phone -> foldable/tablet cleanly transitions open trip into right pane
            LaunchedEffect(isAdaptive) {
                if (isAdaptive && mapBackStack.lastOrNull() is TripDetailNavKey) {
                    mapBackStack.removeLastOrNull()
                }
            }

            val locationController = rememberUserLocationController(
                onLocationUpdated = mapViewModel::onUserLocationUpdated,
                onFocusUserLocation = mapViewModel::onFocusUserLocation,
            )

            Box(modifier = Modifier.fillMaxSize()) {
                // Content area: Map fills full screen behind Navigation Rail so Haze translucency shines!
                // Lines & Favorites start after the 80.dp Navigation Rail on adaptive screens.
                val contentStartPadding = if (isAdaptive && currentTab != TopLevelTab.MAP) navRailWidth else 0.dp

                NavDisplay(
                    backStack = activeBackStack,
                    onBack = {
                        val popped = activeBackStack.removeLastOrNull()
                        if (popped is TripDetailNavKey) {
                            tripDetailViewModel.onCloseTrip()
                        }
                    },
                    sceneStrategies = listOf(listDetailStrategy),
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(start = contentStartPadding),
                    entryProvider = entryProvider {
                        entry<MapNavKey> {
                            MapScreen(
                                mapState = mapState,
                                scheduleState = scheduleState,
                                activeTripDetail = if (isAdaptive) tripState.tripDetail else null,
                                formFactor = formFactor,
                                hingeWidthDp = hingeWidthDp,
                                hazeState = hazeState,
                                onSelectStop = mapViewModel::onSelectStop,
                                onTapBus = mapViewModel::onTapBus,
                                onDismissToast = mapViewModel::onDismissBusToast,
                                onSelectFilter = mapViewModel::onSelectFilter,
                                onSelectSheetTab = mapViewModel::onSelectSheetTab,
                                onSearchQueryChange = mapViewModel::onSearchQueryChange,
                                onClearSearch = mapViewModel::onClearSearch,
                                onPickSearchStop = mapViewModel::onPickSearchStop,
                                onPickSearchLine = mapViewModel::onPickSearchLine,
                                onToggleFavorite = mapViewModel::onToggleFavorite,
                                onSelectServiceDay = scheduleViewModel::onSelectServiceDay,
                                onSelectScheduleLine = scheduleViewModel::onSelectLineFilter,
                                onOpenTrip = ::openTripAdaptive,
                                onCloseTrip = {
                                    tripDetailViewModel.onCloseTrip()
                                    if (mapBackStack.lastOrNull() is TripDetailNavKey) {
                                        mapBackStack.removeLastOrNull()
                                    }
                                },
                                onRecenter = locationController::requestFocusOnUserLocation,
                                onToggleTheme = { themeViewModel.onToggleLightDark(colors.isDark) },
                            )
                        }

                        entry<TripDetailNavKey> { key ->
                            val trip = tripState.tripDetail ?: tripDetailViewModel.loadTrip(key.lineId, key.originStopId)
                            TripDetailContent(
                                trip = trip,
                                hazeState = null,
                                isSidePane = false,
                                bottomPadding = PaddingValues(bottom = navBottom + 78.dp),
                                onBack = {
                                    tripDetailViewModel.onCloseTrip()
                                    mapBackStack.removeLastOrNull()
                                },
                                onStopClick = { stopId ->
                                    tripDetailViewModel.onSelectStopFromTimeline(stopId)
                                    mapBackStack.removeLastOrNull()
                                },
                            )
                        }

                        entry<LinesListNavKey>(
                            metadata = ListDetailSceneStrategy.listPane(
                                detailPlaceholder = {
                                    LineDetailPane(
                                        state = linesState,
                                        hazeState = null,
                                        onJumpStop = { stopId ->
                                            linesViewModel.onJumpToStop(stopId)
                                            currentTab = TopLevelTab.MAP
                                        },
                                        onFollowLineOnMap = { lineId ->
                                            linesViewModel.onFollowLineOnMap(lineId)
                                            currentTab = TopLevelTab.MAP
                                        },
                                        onOpenTrip = { lineId, originStopId ->
                                            openTripAdaptive(lineId, originStopId ?: mapState.selectedStop?.id ?: "SMN")
                                        },
                                    )
                                },
                            ),
                        ) {
                            LinesListPane(
                                state = linesState,
                                isAdaptive = isAdaptive,
                                onSelectLine = { lineId ->
                                    linesViewModel.onSelectLine(lineId)
                                    if (isAdaptive) {
                                        if (linesBackStack.lastOrNull() is LineDetailNavKey) {
                                            linesBackStack.removeLastOrNull()
                                        }
                                        linesBackStack.add(LineDetailNavKey(lineId))
                                    } else {
                                        linesViewModel.onFollowLineOnMap(lineId)
                                        currentTab = TopLevelTab.MAP
                                    }
                                },
                                onToggleTheme = { themeViewModel.onToggleLightDark(colors.isDark) },
                            )
                        }

                        entry<LineDetailNavKey>(
                            metadata = ListDetailSceneStrategy.detailPane(),
                        ) { key ->
                            LaunchedEffect(key.lineId) {
                                linesViewModel.onSelectLine(key.lineId)
                            }
                            LineDetailPane(
                                state = linesState,
                                hazeState = null,
                                onJumpStop = { stopId ->
                                    linesViewModel.onJumpToStop(stopId)
                                    currentTab = TopLevelTab.MAP
                                },
                                onFollowLineOnMap = { lineId ->
                                    linesViewModel.onFollowLineOnMap(lineId)
                                    currentTab = TopLevelTab.MAP
                                },
                                onOpenTrip = { lineId, originStopId ->
                                    openTripAdaptive(lineId, originStopId ?: mapState.selectedStop?.id ?: "SMN")
                                },
                            )
                        }

                        entry<FavoritesListNavKey>(
                            metadata = ListDetailSceneStrategy.listPane(
                                detailPlaceholder = {
                                    FavoriteDetailPane(
                                        state = favoritesState,
                                        hazeState = null,
                                        onToggleFavorite = favoritesViewModel::onToggleFavorite,
                                        onOpenTrip = ::openTripAdaptive,
                                        onJumpToMap = { stopId ->
                                            favoritesViewModel.onJumpToStopOnMap(stopId)
                                            currentTab = TopLevelTab.MAP
                                        },
                                    )
                                },
                            ),
                        ) {
                            FavoritesListPane(
                                state = favoritesState,
                                isAdaptive = isAdaptive,
                                onSelectFavorite = { stopId ->
                                    favoritesViewModel.onSelectFavorite(stopId)
                                    if (isAdaptive) {
                                        if (favoritesBackStack.lastOrNull() is FavoriteDetailNavKey) {
                                            favoritesBackStack.removeLastOrNull()
                                        }
                                        favoritesBackStack.add(FavoriteDetailNavKey(stopId))
                                    } else {
                                        favoritesViewModel.onJumpToStopOnMap(stopId)
                                        currentTab = TopLevelTab.MAP
                                    }
                                },
                                onToggleFavorite = favoritesViewModel::onToggleFavorite,
                                onToggleTheme = { themeViewModel.onToggleLightDark(colors.isDark) },
                            )
                        }

                        entry<FavoriteDetailNavKey>(
                            metadata = ListDetailSceneStrategy.detailPane(),
                        ) { key ->
                            LaunchedEffect(key.stopId) {
                                favoritesViewModel.onSelectFavorite(key.stopId)
                            }
                            FavoriteDetailPane(
                                state = favoritesState,
                                hazeState = null,
                                onToggleFavorite = favoritesViewModel::onToggleFavorite,
                                onOpenTrip = ::openTripAdaptive,
                                onJumpToMap = { stopId ->
                                    favoritesViewModel.onJumpToStopOnMap(stopId)
                                    currentTab = TopLevelTab.MAP
                                },
                            )
                        }
                    },
                )

                // Adaptive Navigation Chrome:
                // - Phone: Translucent Regular Haze Bottom Navigation Bar (opaque when full-screen detail/list is shown)
                // - Foldable / Tablet: Translucent Regular Haze Navigation Rail floating over continuous map
                val isMapCanvasVisible = currentTab == TopLevelTab.MAP && mapBackStack.lastOrNull() is MapNavKey
                if (isAdaptive) {
                    HazeNavigationRail(
                        currentTab = currentTab,
                        hazeState = if (isMapCanvasVisible) hazeState else null,
                        onSelectTab = { tab ->
                            currentTab = tab
                            if (tab != TopLevelTab.MAP) {
                                tripDetailViewModel.onCloseTrip()
                            }
                        },
                        onToggleTheme = { themeViewModel.onToggleLightDark(colors.isDark) },
                        modifier = Modifier.align(Alignment.CenterStart),
                    )
                } else {
                    HazeBottomNavigationBar(
                        currentTab = currentTab,
                        hazeState = if (isMapCanvasVisible) hazeState else null,
                        onSelectTab = { tab ->
                            currentTab = tab
                            if (tab != TopLevelTab.MAP) {
                                tripDetailViewModel.onCloseTrip()
                                while (mapBackStack.size > 1) {
                                    mapBackStack.removeLastOrNull()
                                }
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter),
                    )
                }
            }
        }
    }
}

@Composable
private fun HazeBottomNavigationBar(
    currentTab: TopLevelTab,
    hazeState: HazeState?,
    onSelectTab: (TopLevelTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val barBackdrop = if (hazeState != null) {
        Modifier.hazeFrosted(
            hazeState = hazeState,
            tier = HazeTier.THIN,
            shape = RectangleShape,
        )
    } else {
        Modifier.background(MaterialTheme.colorScheme.surfaceContainerLow)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .then(barBackdrop)
            .padding(start = 8.dp, end = 8.dp, top = 10.dp, bottom = navBottom + 6.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TopLevelTab.entries.forEach { tab ->
            val active = tab == currentTab
            Column(
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable(role = Role.Tab) { onSelectTab(tab) }
                    .semantics { selected = active },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(64.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) colors.hazeCobaltContainer else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (active) tab.selectedIcon else tab.icon,
                        contentDescription = null,
                        tint = if (active) colors.onCobaltContainer else colors.inkSecondary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Text(
                    text = tab.label,
                    color = if (active) colors.ink else colors.inkSecondary,
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                )
            }
        }
    }
}

@Composable
private fun HazeNavigationRail(
    currentTab: TopLevelTab,
    hazeState: HazeState?,
    onSelectTab: (TopLevelTab) -> Unit,
    onToggleTheme: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = LocalFirenzeColors.current
    val statusTop = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Column(
        modifier = modifier
            .width(80.dp)
            .fillMaxHeight()
            .hazeFrosted(
                hazeState = hazeState,
                tier = HazeTier.REGULAR,
                shape = RectangleShape,
            )
            .padding(
                start = 6.dp,
                end = 6.dp,
                top = statusTop + 12.dp,
                bottom = navBottom + 12.dp,
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Brand mark "at"
        Box(
            modifier = Modifier
                .size(width = 40.dp, height = 38.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xFF0B57D0)),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = "at",
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 17.sp,
                letterSpacing = (-0.8).sp,
            )
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .size(9.dp)
                    .clip(RoundedCornerShape(topStart = 4.dp))
                    .background(Color(0xFF15AC96)),
            )
        }

        Spacer(Modifier.height(4.dp))

        TopLevelTab.entries.forEach { tab ->
            val active = tab == currentTab
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .defaultMinSize(minHeight = 56.dp)
                    .clickable(role = Role.Tab) { onSelectTab(tab) }
                    .semantics { selected = active },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(32.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(if (active) colors.hazeCobaltContainer else Color.Transparent),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = if (active) tab.selectedIcon else tab.icon,
                        contentDescription = null,
                        tint = if (active) colors.onCobaltContainer else colors.inkSecondary,
                        modifier = Modifier.size(21.dp),
                    )
                }
                Text(
                    text = tab.label,
                    color = if (active) colors.ink else colors.inkSecondary,
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontWeight = if (active) FontWeight.Bold else FontWeight.SemiBold,
                    ),
                )
            }
        }

        Spacer(Modifier.weight(1f))

        // Theme toggle in Ultra Thin Haze
        Box(
            modifier = Modifier
                .size(48.dp)
                .hazeFrosted(
                    hazeState = hazeState,
                    tier = HazeTier.ULTRA_THIN,
                    shape = CircleShape,
                )
                .clickable(role = Role.Button, onClick = onToggleTheme)
                .semantics { contentDescription = "Cambia tema chiaro o scuro" },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (colors.isDark) Icons.Rounded.LightMode else Icons.Rounded.DarkMode,
                contentDescription = null,
                tint = colors.ink,
                modifier = Modifier.size(20.dp),
            )
        }
    }
}
