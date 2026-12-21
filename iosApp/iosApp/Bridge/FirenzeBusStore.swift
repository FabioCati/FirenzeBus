import SwiftUI
import Observation
import Shared

enum AppTab: String, CaseIterable, Identifiable {
    case map = "Mappa"
    case lines = "Linee"
    case favorites = "Preferiti"

    var id: String { rawValue }

    var systemImage: String {
        switch self {
        case .map: return "map"
        case .lines: return "bus"
        case .favorites: return "star"
        }
    }

    var selectedSystemImage: String {
        switch self {
        case .map: return "map.fill"
        case .lines: return "bus.fill"
        case .favorites: return "star.fill"
        }
    }
}

@MainActor
@Observable
final class FirenzeBusStore {
    private let mapViewModel: MapViewModel
    private let scheduleViewModel: ScheduleViewModel
    private let tripDetailViewModel: TripDetailViewModel
    private let linesViewModel: LinesViewModel
    private let favoritesViewModel: FavoritesViewModel
    private let themeViewModel: ThemeViewModel

    var selectedTab: AppTab = .map
    var mapState: MapUiState
    var scheduleState: ScheduleUiState
    var tripState: TripDetailUiState
    var linesState: LinesUiState
    var favoritesState: FavoritesUiState
    var themeState: ThemeUiState

    private var observationTasks: [Task<Void, Never>] = []

    init() {
        let provider = IosKoinProvider.shared
        self.mapViewModel = provider.mapViewModel()
        self.scheduleViewModel = provider.scheduleViewModel()
        self.tripDetailViewModel = provider.tripDetailViewModel()
        self.linesViewModel = provider.linesViewModel()
        self.favoritesViewModel = provider.favoritesViewModel()
        self.themeViewModel = provider.themeViewModel()

        self.mapState = mapViewModel.uiState.value
        self.scheduleState = scheduleViewModel.uiState.value
        self.tripState = tripDetailViewModel.uiState.value
        self.linesState = linesViewModel.uiState.value
        self.favoritesState = favoritesViewModel.uiState.value
        self.themeState = themeViewModel.uiState.value

        startObserving()
    }

    private func startObserving() {
        observationTasks.append(Task { [weak self] in
            guard let self else { return }
            for await state in self.mapViewModel.uiState {
                self.mapState = state
            }
        })
        observationTasks.append(Task { [weak self] in
            guard let self else { return }
            for await state in self.scheduleViewModel.uiState {
                self.scheduleState = state
            }
        })
        observationTasks.append(Task { [weak self] in
            guard let self else { return }
            for await state in self.tripDetailViewModel.uiState {
                self.tripState = state
            }
        })
        observationTasks.append(Task { [weak self] in
            guard let self else { return }
            for await state in self.linesViewModel.uiState {
                self.linesState = state
            }
        })
        observationTasks.append(Task { [weak self] in
            guard let self else { return }
            for await state in self.favoritesViewModel.uiState {
                self.favoritesState = state
            }
        })
        observationTasks.append(Task { [weak self] in
            guard let self else { return }
            for await state in self.themeViewModel.uiState {
                self.themeState = state
            }
        })
    }

    var preferredColorScheme: ColorScheme? {
        switch themeState.themeMode {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }

    // MARK: - Map Intents
    func selectStop(_ stopId: String) {
        mapViewModel.onSelectStop(stopId: stopId)
    }

    func tapBus(_ busId: String) {
        mapViewModel.onTapBus(busId: busId)
    }

    func dismissBusToast() {
        mapViewModel.onDismissBusToast()
    }

    func selectFilter(_ filter: BusFilter) {
        mapViewModel.onSelectFilter(filter: filter)
    }

    func selectSheetTab(_ tab: StopSheetTab) {
        mapViewModel.onSelectSheetTab(tab: tab)
    }

    func updateSearchQuery(_ query: String) {
        mapViewModel.onSearchQueryChange(query: query)
    }

    func clearSearch() {
        mapViewModel.onClearSearch()
    }

    func pickSearchStop(_ stopId: String) {
        mapViewModel.onPickSearchStop(stopId: stopId)
    }

    func pickSearchLine(_ lineId: String) {
        mapViewModel.onPickSearchLine(lineId: lineId)
    }

    func toggleFavorite(_ stopId: String) {
        mapViewModel.onToggleFavorite(stopId: stopId)
    }

    func openTrip(lineId: String, originStopId: String? = nil) {
        mapViewModel.onOpenTrip(lineId: lineId, originStopId: originStopId)
    }

    func closeTrip() {
        tripDetailViewModel.onCloseTrip()
    }

    func recenterMap() {
        mapViewModel.onRecenter()
    }

    func setReducedMotion(_ reduced: Bool) {
        mapViewModel.onSetReducedMotion(reduced: reduced)
    }

    // MARK: - Schedule Intents
    func selectServiceDay(_ day: ServiceDay) {
        scheduleViewModel.onSelectServiceDay(day: day)
    }

    func selectScheduleLineFilter(_ lineId: String?) {
        scheduleViewModel.onSelectLineFilter(lineId: lineId)
    }

    func openTripFromSchedule(lineId: String, stopId: String) {
        scheduleViewModel.onOpenTripFromSlot(lineId: lineId, stopId: stopId)
    }

    // MARK: - Trip Timeline Intent
    func selectStopFromTimeline(_ stopId: String) {
        tripDetailViewModel.onSelectStopFromTimeline(stopId: stopId)
        selectedTab = .map
    }

    // MARK: - Lines Intents
    func selectLine(_ lineId: String) {
        linesViewModel.onSelectLine(lineId: lineId)
    }

    func followLineOnMap(_ lineId: String) {
        linesViewModel.onFollowLineOnMap(lineId: lineId)
        selectedTab = .map
    }

    func openTripForLine(_ lineId: String) {
        linesViewModel.onOpenTripForLine(lineId: lineId, originStopId: nil)
    }

    func jumpToStopFromLines(_ stopId: String) {
        linesViewModel.onJumpToStop(stopId: stopId)
        selectedTab = .map
    }

    // MARK: - Favorites Intents
    func selectFavorite(_ stopId: String) {
        favoritesViewModel.onSelectFavorite(stopId: stopId)
    }

    func jumpToFavoriteOnMap(_ stopId: String) {
        favoritesViewModel.onJumpToStopOnMap(stopId: stopId)
        selectedTab = .map
    }

    // MARK: - Theme Intents
    func toggleTheme(currentlyDark: Bool) {
        themeViewModel.onToggleLightDark(currentlyDark: currentlyDark)
    }
}
