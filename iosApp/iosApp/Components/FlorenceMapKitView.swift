import SwiftUI
import MapKit
import Shared

private final class BusMotionTransitionCache {
    private struct MicroBlend {
        let dLat: Double
        let dLon: Double
        let startSec: Double
    }

    private struct CrossFade {
        let oldLat: Double
        let oldLon: Double
        let startSec: Double
    }

    private let microBlendDurationSec: Double = 0.45
    private let microBlendMaxDeg: Double = 0.00045 // ~50m
    private let crossFadeDurationSec: Double = 0.70 // 350ms soft fade-out -> relocate -> 350ms soft fade-in

    private var renderedCoords: [String: (lat: Double, lon: Double)] = [:]
    private var microBlends: [String: MicroBlend] = [:]
    private var crossFades: [String: CrossFade] = [:]

    func onSnapshot(_ buses: [LiveBus], nowSec: Double, reduceMotion: Bool, visible: Bool) {
        if reduceMotion {
            microBlends.removeAll()
            crossFades.removeAll()
            renderedCoords.removeAll()
            for bus in buses {
                renderedCoords[bus.id] = (bus.position.latitude, bus.position.longitude)
            }
            return
        }

        if !renderedCoords.isEmpty && visible {
            for bus in buses {
                guard let prev = renderedCoords[bus.id] else { continue }
                let target = bus.waypointAt(epochSeconds: nowSec)
                let dLat = prev.lat - target.latitude
                let dLon = prev.lon - target.longitude
                let maxDelta = max(abs(dLat), abs(dLon))
                if maxDelta <= 0.00001 {
                    microBlends.removeValue(forKey: bus.id)
                    crossFades.removeValue(forKey: bus.id)
                } else if maxDelta <= microBlendMaxDeg {
                    microBlends[bus.id] = MicroBlend(dLat: dLat, dLon: dLon, startSec: nowSec)
                    crossFades.removeValue(forKey: bus.id)
                } else {
                    crossFades[bus.id] = CrossFade(oldLat: prev.lat, oldLon: prev.lon, startSec: nowSec)
                    microBlends.removeValue(forKey: bus.id)
                }
            }
        }

        let activeIds = Set(buses.map(\.id))
        renderedCoords = renderedCoords.filter { activeIds.contains($0.key) }
        microBlends = microBlends.filter { activeIds.contains($0.key) }
        crossFades = crossFades.filter { activeIds.contains($0.key) }
    }

    func hasActiveTransitions(at nowSec: Double) -> Bool {
        if crossFades.values.contains(where: { (nowSec - $0.startSec) < crossFadeDurationSec }) {
            return true
        }
        return microBlends.values.contains(where: { (nowSec - $0.startSec) < microBlendDurationSec })
    }

    func resolve(
        bus: LiveBus,
        nowSec: Double,
        reduceMotion: Bool
    ) -> (coord: CLLocationCoordinate2D, opacityMultiplier: Double) {
        if reduceMotion {
            let lat = bus.position.latitude
            let lon = bus.position.longitude
            renderedCoords[bus.id] = (lat, lon)
            return (CLLocationCoordinate2D(latitude: lat, longitude: lon), 1.0)
        }

        let wp = bus.waypointAt(epochSeconds: nowSec)
        var lat = wp.latitude
        var lon = wp.longitude
        var alpha = 1.0

        if let cf = crossFades[bus.id] {
            let elapsed = max(0.0, nowSec - cf.startSec)
            if elapsed < crossFadeDurationSec {
                let t = elapsed / crossFadeDurationSec
                if t < 0.5 {
                    lat = cf.oldLat
                    lon = cf.oldLon
                    alpha = max(0.0, min(1.0, 1.0 - t * 2.0))
                } else {
                    alpha = max(0.0, min(1.0, (t - 0.5) * 2.0))
                }
            } else {
                crossFades.removeValue(forKey: bus.id)
            }
        } else if let blend = microBlends[bus.id] {
            let elapsed = max(0.0, nowSec - blend.startSec)
            if elapsed < microBlendDurationSec {
                let t = elapsed / microBlendDurationSec
                let remaining = (1.0 - t) * (1.0 - t)
                lat += blend.dLat * remaining
                lon += blend.dLon * remaining
            } else {
                microBlends.removeValue(forKey: bus.id)
            }
        }

        renderedCoords[bus.id] = (lat, lon)
        return (CLLocationCoordinate2D(latitude: lat, longitude: lon), alpha)
    }
}

struct FlorenceMapKitView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    let stops: [Stop]
    let lines: [TransitLine]
    let buses: [LiveBus]
    let selectedStopId: String?
    let selectedLineId: String?
    let userLocation: Shared.UserLocation?
    let cameraFocusTick: Int
    let recenterTick: Int
    let onSelectStop: (String) -> Void
    let onTapBus: (String) -> Void

    private static let florenceCenter = CLLocationCoordinate2D(latitude: 43.7731, longitude: 11.2560)
    // Start zoomed close enough that live buses are immediately visible
    private static let overviewSpan = MKCoordinateSpan(latitudeDelta: 0.022, longitudeDelta: 0.026)
    private static let focusedStopSpan = MKCoordinateSpan(latitudeDelta: 0.010, longitudeDelta: 0.012)

    // Zoom thresholds (smaller latitudeDelta = zoomed closer)
    private static let maxLatDeltaForBuses: Double = 0.028
    private static let maxLatDeltaForStops: Double = 0.014
    private static let maxLatDeltaForStopLabels: Double = 0.012

    @State private var cameraPosition: MapCameraPosition = .region(
        MKCoordinateRegion(center: FlorenceMapKitView.florenceCenter, span: FlorenceMapKitView.overviewSpan)
    )
    @State private var visibleRegion: MKCoordinateRegion = MKCoordinateRegion(
        center: FlorenceMapKitView.florenceCenter,
        span: FlorenceMapKitView.overviewSpan
    )
    @State private var transitionCache = BusMotionTransitionCache()

    private func isVisible(lat: Double, lon: Double, in region: MKCoordinateRegion) -> Bool {
        let halfLat = region.span.latitudeDelta * 0.65
        let halfLon = region.span.longitudeDelta * 0.65
        return abs(lat - region.center.latitude) <= halfLat &&
               abs(lon - region.center.longitude) <= halfLon
    }

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        let lineById = Dictionary(uniqueKeysWithValues: lines.map { ($0.id, $0) })

        let showBuses = visibleRegion.span.latitudeDelta <= Self.maxLatDeltaForBuses
        let showStops = visibleRegion.span.latitudeDelta <= Self.maxLatDeltaForStops
        let showStopLabels = visibleRegion.span.latitudeDelta <= Self.maxLatDeltaForStopLabels

        let visibleStops: [Stop] = showStops
            ? stops.filter { isVisible(lat: $0.location.latitude, lon: $0.location.longitude, in: visibleRegion) }
            : []

        let probeNowSec = Date().timeIntervalSince1970
        let hasActiveMotion = buses.contains { $0.motionTrack?.isMovingAt(epochSeconds: probeNowSec) == true }
            || transitionCache.hasActiveTransitions(at: probeNowSec)

        TimelineView(.animation(minimumInterval: 1.0 / 24.0, paused: reduceMotion || !showBuses || !hasActiveMotion)) { timeline in
            let nowSec = timeline.date.timeIntervalSince1970
            let visibleBuses: [(bus: LiveBus, coord: CLLocationCoordinate2D, estimated: Bool, opacityMul: Double)] = showBuses
                ? buses.compactMap { bus in
                    let resolved = transitionCache.resolve(bus: bus, nowSec: nowSec, reduceMotion: reduceMotion)
                    guard isVisible(lat: resolved.coord.latitude, lon: resolved.coord.longitude, in: visibleRegion) else {
                        return nil
                    }
                    let est = !reduceMotion && bus.isEstimatedAt(epochSeconds: nowSec)
                    return (bus, resolved.coord, est, resolved.opacityMultiplier)
                }
                : []

            Map(position: $cameraPosition, interactionModes: [.pan, .zoom, .rotate]) {
                // Bus stops (appear only when zoomed in close)
                ForEach(visibleStops, id: \.id) { stop in
                    let isSelected = stop.id == selectedStopId
                    let coord = CLLocationCoordinate2D(latitude: stop.location.latitude, longitude: stop.location.longitude)

                    Annotation(stop.shortName, coordinate: coord, anchor: .center) {
                        Button {
                            onSelectStop(stop.id)
                        } label: {
                            VStack(spacing: 3) {
                                ZStack {
                                    if isSelected {
                                        Circle()
                                            .fill(tokens.tint.opacity(0.24))
                                            .frame(width: 28, height: 28)
                                    }
                                    Circle()
                                        .fill(isSelected ? tokens.tint : Color.white)
                                        .frame(width: isSelected ? 14 : 10, height: isSelected ? 14 : 10)
                                        .overlay(
                                            Circle()
                                                .strokeBorder(isSelected ? Color.white : tokens.tint, lineWidth: isSelected ? 2.5 : 2)
                                        )
                                        .shadow(color: Color.black.opacity(0.22), radius: 3, y: 1)
                                }
                                if showStopLabels || isSelected {
                                    Text(stop.shortName)
                                        .font(.system(size: isSelected ? 11 : 10, weight: isSelected ? .bold : .semibold))
                                        .foregroundStyle(isSelected ? Color.white : tokens.primaryText)
                                        .lineLimit(1)
                                        .padding(.horizontal, 6)
                                        .padding(.vertical, 2)
                                        .background(
                                            Capsule()
                                                .fill(
                                                    isSelected
                                                        ? tokens.tint
                                                        : (tokens.isDark ? Color(hex: "#1C1F26").opacity(0.88) : Color.white.opacity(0.92))
                                                )
                                        )
                                        .shadow(color: Color.black.opacity(0.16), radius: 2, y: 1)
                                }
                            }
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Fermata \(stop.name)")
                        .accessibilityAddTraits(isSelected ? .isSelected : [])
                    }
                    .annotationTitles(.hidden)
                }

                // User current location dot
                if let userLoc = userLocation {
                    Annotation(
                        "La tua posizione",
                        coordinate: CLLocationCoordinate2D(latitude: userLoc.latitude, longitude: userLoc.longitude),
                        anchor: .center
                    ) {
                        ZStack {
                            Circle()
                                .fill(Color(hex: "#1A73E8").opacity(0.22))
                                .frame(width: 28, height: 28)
                            Circle()
                                .fill(Color(hex: "#1A73E8"))
                                .frame(width: 13, height: 13)
                                .overlay(
                                    Circle().strokeBorder(Color.white, lineWidth: 2.5)
                                )
                                .shadow(color: Color.black.opacity(0.25), radius: 3, y: 1)
                        }
                        .accessibilityLabel("La tua posizione")
                    }
                    .annotationTitles(.hidden)
                }

                // All live buses in viewport gliding continuously along real Florence road shapes
                ForEach(visibleBuses, id: \.bus.id) { item in
                    let bus = item.bus
                    let lineColorHex = lineById[bus.lineId]?.colorHex ?? "#0A58CA"
                    let isSelectedLine = selectedLineId == nil || selectedLineId == bus.lineId

                    Annotation(bus.lineId, coordinate: item.coord, anchor: .center) {
                        Button {
                            onTapBus(bus.id)
                        } label: {
                            ZStack(alignment: .topTrailing) {
                                Text(bus.lineId)
                                    .font(.system(size: 11, weight: .heavy, design: .rounded))
                                    .monospacedDigit()
                                    .foregroundStyle(.white)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 3.5)
                                    .background(
                                        Color(hex: lineColorHex).opacity(item.estimated ? 0.86 : 1.0),
                                        in: Capsule()
                                    )
                                    .overlay(
                                        Capsule()
                                            .strokeBorder(
                                                Color.white,
                                                style: item.estimated
                                                    ? StrokeStyle(lineWidth: 1.6, dash: [3, 2])
                                                    : StrokeStyle(lineWidth: 1.8)
                                            )
                                    )
                                    .shadow(color: Color.black.opacity(0.32), radius: 4, y: 2)

                                Circle()
                                    .fill(tokens.punctualityDot(bus.status))
                                    .frame(width: 8, height: 8)
                                    .overlay(
                                        Circle().strokeBorder(Color.white, lineWidth: 1.2)
                                    )
                                    .offset(x: 3, y: -3)
                            }
                            .opacity((isSelectedLine ? 1.0 : 0.42) * item.opacityMul)
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel(
                            "Bus linea \(bus.lineId), \(PunctualityFormatter.shared.fullLabel(delayMinutes: bus.delayMinutes))\(item.estimated ? ", posizione stimata" : "")"
                        )
                    }
                    .annotationTitles(.hidden)
                }
            }
            .mapStyle(.standard(elevation: .flat, emphasis: .muted, pointsOfInterest: .excludingAll, showsTraffic: false))
            .mapControls {
                MapCompass().mapControlVisibility(.hidden)
            }
            .onMapCameraChange(frequency: .onEnd) { context in
                visibleRegion = context.region
            }
        }
        .onChange(of: buses) { _, updatedBuses in
            transitionCache.onSnapshot(
                updatedBuses,
                nowSec: Date().timeIntervalSince1970,
                reduceMotion: reduceMotion,
                visible: showBuses
            )
        }
        .onChange(of: recenterTick) { _, _ in
            let region = MKCoordinateRegion(
                center: Self.florenceCenter,
                span: Self.overviewSpan
            )
            visibleRegion = region
            if reduceMotion {
                cameraPosition = .region(region)
            } else {
                withAnimation(.easeInOut(duration: 0.45)) {
                    cameraPosition = .region(region)
                }
            }
        }
        .onChange(of: selectedStopId) { _, newStopId in
            focusOnStop(stopId: newStopId)
        }
        .onChange(of: cameraFocusTick) { _, _ in
            focusOnStop(stopId: selectedStopId)
        }
    }

    private func focusOnStop(stopId: String?) {
        guard let stopId,
              let stop = stops.first(where: { $0.id == stopId }) else { return }
        let targetSpan = MKCoordinateSpan(
            latitudeDelta: min(visibleRegion.span.latitudeDelta, Self.focusedStopSpan.latitudeDelta),
            longitudeDelta: min(visibleRegion.span.longitudeDelta, Self.focusedStopSpan.longitudeDelta)
        )
        let region = MKCoordinateRegion(
            center: CLLocationCoordinate2D(latitude: stop.location.latitude, longitude: stop.location.longitude),
            span: targetSpan
        )
        visibleRegion = region
        if reduceMotion {
            cameraPosition = .region(region)
        } else {
            withAnimation(.easeInOut(duration: 0.4)) {
                cameraPosition = .region(region)
            }
        }
    }
}
