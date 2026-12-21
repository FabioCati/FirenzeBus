import SwiftUI
import CoreLocation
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
    private let locationBridge: UserLocationBridge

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
        self.locationBridge = UserLocationBridge()

        self.mapState = mapViewModel.uiState.value
        self.scheduleState = scheduleViewModel.uiState.value
        self.tripState = tripDetailViewModel.uiState.value
        self.linesState = linesViewModel.uiState.value
        self.favoritesState = favoritesViewModel.uiState.value
        self.themeState = themeViewModel.uiState.value

        startObserving()
        startLocationTracking()
    }

    private func startLocationTracking() {
        locationBridge.onLocationUpdated = { [weak self] lat, lon in
            self?.mapViewModel.onUserLocationUpdated(latitude: lat, longitude: lon)
        }
        locationBridge.onAuthorizationGrantedAfterRequest = { [weak self] in
            self?.mapViewModel.onFocusUserLocation()
        }
        locationBridge.start()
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
        locationBridge.requestFocus()
        mapViewModel.onFocusUserLocation()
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

private final class UserLocationBridge: NSObject, CLLocationManagerDelegate {
    private let manager = CLLocationManager()
    private var pendingFocus = false

    var onLocationUpdated: ((Double, Double) -> Void)?
    var onAuthorizationGrantedAfterRequest: (() -> Void)?

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyNearestTenMeters
        manager.distanceFilter = 20
    }

    func start() {
        switch manager.authorizationStatus {
        case .notDetermined:
            manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            if let loc = manager.location {
                onLocationUpdated?(loc.coordinate.latitude, loc.coordinate.longitude)
            }
            manager.startUpdatingLocation()
        default:
            break
        }
    }

    func requestFocus() {
        switch manager.authorizationStatus {
        case .notDetermined:
            pendingFocus = true
            manager.requestWhenInUseAuthorization()
        case .authorizedWhenInUse, .authorizedAlways:
            if let loc = manager.location {
                onLocationUpdated?(loc.coordinate.latitude, loc.coordinate.longitude)
            }
            manager.requestLocation()
        default:
            break
        }
    }

    func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        guard status == .authorizedWhenInUse || status == .authorizedAlways else { return }
        if let loc = manager.location {
            DispatchQueue.main.async { [weak self] in
                self?.onLocationUpdated?(loc.coordinate.latitude, loc.coordinate.longitude)
            }
        }
        manager.startUpdatingLocation()
        if pendingFocus {
            pendingFocus = false
            DispatchQueue.main.async { [weak self] in
                self?.onAuthorizationGrantedAfterRequest?()
            }
        }
    }

    func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let latest = locations.last else { return }
        DispatchQueue.main.async { [weak self] in
            self?.onLocationUpdated?(latest.coordinate.latitude, latest.coordinate.longitude)
        }
    }

    func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        // Ignore transient location lookup errors; MapViewModel falls back cleanly
    }
}
