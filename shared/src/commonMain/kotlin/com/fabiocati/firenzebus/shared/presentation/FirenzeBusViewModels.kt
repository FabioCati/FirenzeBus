package com.fabiocati.firenzebus.shared.presentation

import com.fabiocati.firenzebus.shared.domain.model.AppThemeMode
import com.fabiocati.firenzebus.shared.domain.model.Arrival
import com.fabiocati.firenzebus.shared.domain.model.BusFilter
import com.fabiocati.firenzebus.shared.domain.model.DaySchedule
import com.fabiocati.firenzebus.shared.domain.model.FeedFreshness
import com.fabiocati.firenzebus.shared.domain.model.FleetSummary
import com.fabiocati.firenzebus.shared.domain.model.GeoDistance
import com.fabiocati.firenzebus.shared.domain.model.LiveBus
import com.fabiocati.firenzebus.shared.domain.model.PunctualityStatus
import com.fabiocati.firenzebus.shared.domain.model.SearchResults
import com.fabiocati.firenzebus.shared.domain.model.ServiceDay
import com.fabiocati.firenzebus.shared.domain.model.Stop
import com.fabiocati.firenzebus.shared.domain.model.StopSheetTab
import com.fabiocati.firenzebus.shared.domain.model.TransitLine
import com.fabiocati.firenzebus.shared.domain.model.TripDetail
import com.fabiocati.firenzebus.shared.domain.model.TripRequest
import com.fabiocati.firenzebus.shared.domain.model.UserLocation
import com.fabiocati.firenzebus.shared.domain.repository.FavoritesRepository
import com.fabiocati.firenzebus.shared.domain.repository.SettingsRepository
import com.fabiocati.firenzebus.shared.domain.repository.TransitRepository
import com.fabiocati.firenzebus.shared.domain.usecase.GetDayScheduleUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.GetTripDetailUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.ObserveLiveMapUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.SearchTransitUseCase
import com.fabiocati.firenzebus.shared.domain.usecase.ToggleFavoriteUseCase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

// ===================== 1. MAP VIEWMODEL =====================

data class MapUiState(
    val stops: List<Stop> = emptyList(),
    val lines: List<TransitLine> = emptyList(),
    val buses: List<LiveBus> = emptyList(),
    val fleetSummary: FleetSummary = FleetSummary(),
    val feedFreshness: FeedFreshness = FeedFreshness(),
    val selectedStop: Stop? = null,
    val selectedLineId: String? = null,
    val isSelectedStopFavorite: Boolean = false,
    val arrivals: List<Arrival> = emptyList(),
    val onTimeCount: Int = 0,
    val heavyDelayCount: Int = 0,
    val busFilter: BusFilter = BusFilter.ALL,
    val sheetTab: StopSheetTab = StopSheetTab.LIVE,
    val searchQuery: String = "",
    val searchResults: SearchResults = SearchResults(),
    val toastBus: LiveBus? = null,
    val toastBusLine: TransitLine? = null,
    val activeTrip: TripRequest? = null,
    val recenterTick: Int = 0,
    val userLocation: UserLocation? = null,
    val selectedStopDistanceMeters: Int? = null,
    val cameraFocusTick: Int = 0,
)

class MapViewModel(
    private val transitRepository: TransitRepository,
    private val favoritesRepository: FavoritesRepository,
    private val observeLiveMap: ObserveLiveMapUseCase,
    private val searchTransit: SearchTransitUseCase,
    private val toggleFavorite: ToggleFavoriteUseCase,
    private val session: SharedTransitSession,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    private companion object {
        const val MAX_DISPLAY_DISTANCE_METERS = 50_000.0
    }

    init {
        // When live GTFS stops arrive and expand the stop catalog beyond the initial hubs,
        // automatically refine the nearest stop if the user has not manually picked one yet.
        scope.launch {
            observeLiveMap()
                .map { it.stops }
                .distinctUntilChanged { old, new -> old.size == new.size }
                .collect { stops ->
                    val sess = session.state.value
                    val loc = sess.userLocation ?: return@collect
                    if (!sess.hasUserManuallySelectedStop && stops.size > sess.lastAutoResolvedStopCount) {
                        val nearest = GeoDistance.findNearestStop(loc, stops) ?: return@collect
                        session.autoSelectNearestStop(
                            stopId = nearest.id,
                            validLineIdsForStop = nearest.lineIds,
                            catalogStopCount = stops.size,
                        )
                    }
                }
        }
    }

    val uiState: StateFlow<MapUiState> = combine(
        observeLiveMap(),
        session.state,
        favoritesRepository.favoriteStopIds,
        transitRepository.observeScheduleRevision(),
    ) { snapshot, sess, favorites, _ ->
        val selectedStop = transitRepository.getStop(sess.selectedStopId) ?: snapshot.stops.firstOrNull()
        val stopId = selectedStop?.id ?: sess.selectedStopId
        val arrivals = transitRepository.getArrivalsForStop(stopId, sess.busFilter)
        val toastBus = sess.toastBusId?.let { id -> snapshot.buses.firstOrNull { it.id == id } }
        val toastLine = toastBus?.let { transitRepository.getLine(it.lineId) }
        val distanceMeters = if (sess.userLocation != null && selectedStop != null) {
            val d = GeoDistance.metersBetween(
                sess.userLocation.latitude,
                sess.userLocation.longitude,
                selectedStop.location.latitude,
                selectedStop.location.longitude,
            )
            if (d <= MAX_DISPLAY_DISTANCE_METERS) d.roundToInt() else null
        } else {
            null
        }

        MapUiState(
            stops = snapshot.stops,
            lines = snapshot.lines,
            buses = snapshot.buses,
            fleetSummary = snapshot.fleetSummary,
            feedFreshness = snapshot.feedFreshness,
            selectedStop = selectedStop,
            selectedLineId = sess.selectedLineId,
            isSelectedStopFavorite = stopId in favorites,
            arrivals = arrivals,
            onTimeCount = arrivals.count { it.delayMinutes <= 0 },
            heavyDelayCount = arrivals.count { it.delayMinutes >= 4 },
            busFilter = sess.busFilter,
            sheetTab = sess.sheetTab,
            searchQuery = sess.searchQuery,
            searchResults = searchTransit(sess.searchQuery),
            toastBus = toastBus,
            toastBusLine = toastLine,
            activeTrip = sess.activeTrip,
            recenterTick = sess.recenterTick,
            userLocation = sess.userLocation,
            selectedStopDistanceMeters = distanceMeters,
            cameraFocusTick = sess.cameraFocusTick,
        )
    }.stateIn(scope, SharingStarted.Eagerly, MapUiState())

    fun onUserLocationUpdated(latitude: Double, longitude: Double) {
        val location = UserLocation(latitude = latitude, longitude = longitude)
        session.updateUserLocation(location)
        val sess = session.state.value
        val currentStops = transitRepository.stops
        if (!sess.hasUserManuallySelectedStop &&
            currentStops.isNotEmpty() &&
            (sess.lastAutoResolvedStopCount == 0 || currentStops.size > sess.lastAutoResolvedStopCount)
        ) {
            val nearest = GeoDistance.findNearestStop(location, currentStops) ?: return
            session.autoSelectNearestStop(
                stopId = nearest.id,
                validLineIdsForStop = nearest.lineIds,
                catalogStopCount = currentStops.size,
            )
        }
    }

    fun onFocusUserLocation() {
        val location = session.state.value.userLocation
        val currentStops = transitRepository.stops
        if (location != null && currentStops.isNotEmpty()) {
            val nearest = GeoDistance.findNearestStop(location, currentStops)
            if (nearest != null) {
                session.focusNearestStop(
                    stopId = nearest.id,
                    validLineIdsForStop = nearest.lineIds,
                    catalogStopCount = currentStops.size,
                )
                return
            }
        }
        session.recenterFlorence()
    }

    fun onSelectStop(stopId: String) {
        val stop = transitRepository.getStop(stopId)
        session.selectStop(stopId, stop?.lineIds)
    }

    fun onTapBus(busId: String) {
        val bus = transitRepository.observeLiveBuses().value.firstOrNull { it.id == busId } ?: return
        session.tapBus(bus.id, bus.lineId)
    }

    fun onDismissBusToast() = session.dismissBusToast()

    fun onSelectFilter(filter: BusFilter) = session.setBusFilter(filter)

    fun onSelectSheetTab(tab: StopSheetTab) = session.setSheetTab(tab)

    fun onSearchQueryChange(query: String) = session.updateSearchQuery(query)

    fun onClearSearch() = session.updateSearchQuery("")

    fun onPickSearchStop(stopId: String) = onSelectStop(stopId)

    fun onPickSearchLine(lineId: String) {
        val anchorStop = transitRepository.stops.firstOrNull { lineId in it.lineIds }
        session.selectLineOnMap(lineId, anchorStop?.id)
    }

    fun onToggleFavorite(stopId: String) {
        scope.launch { toggleFavorite(stopId) }
    }

    fun onOpenTrip(lineId: String, originStopId: String? = null) {
        session.openTrip(lineId, originStopId)
    }

    fun onCloseTrip() = session.closeTrip()

    fun onRecenter() = onFocusUserLocation()
}

// ===================== 2. SCHEDULE VIEWMODEL =====================

data class ScheduleUiState(
    val stop: Stop? = null,
    val selectedLineFilter: String? = null,
    val serviceDay: ServiceDay = ServiceDay.WEEKDAY,
    val daySchedule: DaySchedule? = null,
    val availableLines: List<TransitLine> = emptyList(),
    val isLoadingSchedule: Boolean = false,
)

class ScheduleViewModel(
    private val transitRepository: TransitRepository,
    private val getDaySchedule: GetDayScheduleUseCase,
    private val session: SharedTransitSession,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    init {
        // On-demand per-stop full-day timetable download whenever the selected stop changes.
        scope.launch {
            session.state
                .map { it.selectedStopId }
                .distinctUntilChanged()
                .collect { stopId ->
                    if (stopId.isNotBlank()) {
                        scope.launch { transitRepository.ensureStopScheduleLoaded(stopId) }
                    }
                }
        }
    }

    val uiState: StateFlow<ScheduleUiState> = combine(
        session.state,
        transitRepository.observeLiveBuses(),
        transitRepository.observeScheduleRevision(),
    ) { sess, _, _ ->
        val stop = transitRepository.getStop(sess.selectedStopId) ?: transitRepository.stops.firstOrNull()
        val validLineFilter = if (stop != null && sess.scheduleLineFilter in stop.lineIds) {
            sess.scheduleLineFilter
        } else {
            null
        }
        val schedule = stop?.let {
            getDaySchedule(it.id, validLineFilter, sess.scheduleServiceDay)
        }
        val availableLines = stop?.lineIds?.mapNotNull { transitRepository.getLine(it) }.orEmpty()
        val isLoading = stop != null && transitRepository.isScheduleLoading(stop.id)

        ScheduleUiState(
            stop = stop,
            selectedLineFilter = validLineFilter,
            serviceDay = sess.scheduleServiceDay,
            daySchedule = schedule,
            availableLines = availableLines,
            isLoadingSchedule = isLoading,
        )
    }.stateIn(scope, SharingStarted.Eagerly, ScheduleUiState())

    fun onSelectServiceDay(day: ServiceDay) = session.setScheduleServiceDay(day)

    fun onSelectLineFilter(lineId: String?) = session.setScheduleLineFilter(lineId)

    fun onOpenTripFromSlot(lineId: String, stopId: String) = session.openTrip(lineId, stopId)
}

// ===================== 3. TRIP DETAIL VIEWMODEL =====================

data class TripDetailUiState(
    val tripDetail: TripDetail? = null,
)

class TripDetailViewModel(
    private val transitRepository: TransitRepository,
    private val getTripDetail: GetTripDetailUseCase,
    private val session: SharedTransitSession,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    val uiState: StateFlow<TripDetailUiState> = combine(
        session.state,
        transitRepository.observeLiveBuses(),
    ) { sess, _ ->
        val req = sess.activeTrip
        val detail = req?.let { getTripDetail(it.lineId, it.originStopId) }
        TripDetailUiState(tripDetail = detail)
    }.stateIn(scope, SharingStarted.Eagerly, TripDetailUiState())

    fun loadTrip(lineId: String, originStopId: String): TripDetail =
        getTripDetail(lineId, originStopId)

    fun onOpenTrip(lineId: String, originStopId: String) = session.openTrip(lineId, originStopId)

    fun onCloseTrip() = session.closeTrip()

    fun onSelectStopFromTimeline(stopId: String) {
        val stop = transitRepository.getStop(stopId)
        session.selectStop(stopId, stop?.lineIds)
    }
}

// ===================== 4. LINES VIEWMODEL =====================

data class LineSummaryItem(
    val line: TransitLine,
    val liveDelayMinutes: Int,
    val status: PunctualityStatus,
    val activeBus: LiveBus?,
)

data class LinesUiState(
    val items: List<LineSummaryItem> = emptyList(),
    val selectedLine: TransitLine? = null,
    val selectedLineBus: LiveBus? = null,
    val selectedLineDelayMinutes: Int = 0,
    val selectedLineStatus: PunctualityStatus = PunctualityStatus.ON_TIME,
    val servedStops: List<Stop> = emptyList(),
)

class LinesViewModel(
    private val transitRepository: TransitRepository,
    private val session: SharedTransitSession,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    val uiState: StateFlow<LinesUiState> = combine(
        transitRepository.observeLiveBuses(),
        session.state,
    ) { buses, sess ->
        val busByLine = buses.associateBy { it.lineId }
        val items = transitRepository.lines.map { line ->
            val bus = busByLine[line.id]
            val delay = bus?.delayMinutes ?: 0
            LineSummaryItem(
                line = line,
                liveDelayMinutes = delay,
                status = PunctualityStatus.fromDelayMinutes(delay),
                activeBus = bus,
            )
        }
        val activeLine = transitRepository.getLine(sess.detailLineId) ?: transitRepository.lines.firstOrNull()
        val activeBus = activeLine?.let { busByLine[it.id] }
        val activeDelay = activeBus?.delayMinutes ?: 0
        val servedStops = if (activeLine != null) {
            transitRepository.stops.filter { activeLine.id in it.lineIds }
        } else {
            emptyList()
        }

        LinesUiState(
            items = items,
            selectedLine = activeLine,
            selectedLineBus = activeBus,
            selectedLineDelayMinutes = activeDelay,
            selectedLineStatus = PunctualityStatus.fromDelayMinutes(activeDelay),
            servedStops = servedStops,
        )
    }.stateIn(scope, SharingStarted.Eagerly, LinesUiState())

    fun onSelectLine(lineId: String) = session.selectDetailLine(lineId)

    fun onFollowLineOnMap(lineId: String) {
        val anchorStop = transitRepository.stops.firstOrNull { lineId in it.lineIds }
        session.selectLineOnMap(lineId, anchorStop?.id)
    }

    fun onOpenTripForLine(lineId: String, originStopId: String? = null) {
        val fallbackStop = originStopId
            ?: transitRepository.stops.firstOrNull { lineId in it.lineIds }?.id
            ?: session.state.value.selectedStopId
        session.openTrip(lineId, fallbackStop)
    }

    fun onJumpToStop(stopId: String) {
        val stop = transitRepository.getStop(stopId)
        session.selectStop(stopId, stop?.lineIds)
    }
}

// ===================== 5. FAVORITES VIEWMODEL =====================

data class FavoriteStopItem(
    val stop: Stop,
    val nextArrival: Arrival?,
)

data class FavoritesUiState(
    val favorites: List<FavoriteStopItem> = emptyList(),
    val selectedStop: Stop? = null,
    val selectedStopArrivals: List<Arrival> = emptyList(),
)

class FavoritesViewModel(
    private val transitRepository: TransitRepository,
    private val favoritesRepository: FavoritesRepository,
    private val toggleFavorite: ToggleFavoriteUseCase,
    private val session: SharedTransitSession,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    val uiState: StateFlow<FavoritesUiState> = combine(
        favoritesRepository.favoriteStopIds,
        transitRepository.observeLiveBuses(),
        session.state,
    ) { favIds, _, sess ->
        val favStops = transitRepository.stops.filter { it.id in favIds }
        val items = favStops.map { stop ->
            FavoriteStopItem(
                stop = stop,
                nextArrival = transitRepository.getArrivalsForStop(stop.id, BusFilter.ALL).firstOrNull(),
            )
        }
        val selected = favStops.firstOrNull { it.id == sess.detailFavoriteStopId } ?: favStops.firstOrNull()
        val selectedArrivals = selected?.let {
            transitRepository.getArrivalsForStop(it.id, BusFilter.ALL)
        }.orEmpty()

        FavoritesUiState(
            favorites = items,
            selectedStop = selected,
            selectedStopArrivals = selectedArrivals,
        )
    }.stateIn(scope, SharingStarted.Eagerly, FavoritesUiState())

    fun onSelectFavorite(stopId: String) = session.selectDetailFavorite(stopId)

    fun onToggleFavorite(stopId: String) {
        scope.launch { toggleFavorite(stopId) }
    }

    fun onJumpToStopOnMap(stopId: String) {
        val stop = transitRepository.getStop(stopId)
        session.selectStop(stopId, stop?.lineIds)
    }

    fun onOpenTrip(lineId: String, originStopId: String) = session.openTrip(lineId, originStopId)
}

// ===================== 6. THEME VIEWMODEL =====================

data class ThemeUiState(
    val themeMode: AppThemeMode = AppThemeMode.SYSTEM,
)

class ThemeViewModel(
    private val settingsRepository: SettingsRepository,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate),
) {
    val uiState: StateFlow<ThemeUiState> = settingsRepository.themeMode
        .map { ThemeUiState(themeMode = it) }
        .stateIn(scope, SharingStarted.Eagerly, ThemeUiState())

    fun onSetThemeMode(mode: AppThemeMode) {
        scope.launch { settingsRepository.setThemeMode(mode) }
    }

    fun onToggleLightDark(currentlyDark: Boolean) {
        scope.launch { settingsRepository.toggleLightDark(currentlyDark) }
    }
}
