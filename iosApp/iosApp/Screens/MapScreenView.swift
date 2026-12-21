import SwiftUI
import Shared

enum AdaptiveFormFactor {
    case phone
    case foldable
    case tablet

    var isWide: Bool { self != .phone }
}

struct MapScreenView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Bindable var store: FirenzeBusStore
    let formFactor: AdaptiveFormFactor
    let leadingChromeInset: CGFloat
    let bottomChromeInset: CGFloat

    private enum WideSheetDetent {
        case hidden
        case half
        case expanded
    }

    @State private var isSheetExpanded = false
    @State private var wideSheetDetent: WideSheetDetent = .half
    @FocusState private var isSearchFocused: Bool

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        let state = store.mapState

        ZStack(alignment: .top) {
            // 1. Full-bleed native Apple MapKit canvas
            FlorenceMapKitView(
                stops: state.stops,
                lines: state.lines,
                buses: state.buses,
                selectedStopId: state.selectedStop?.id,
                selectedLineId: state.selectedLineId,
                userLocation: state.userLocation,
                cameraFocusTick: Int(state.cameraFocusTick),
                recenterTick: Int(state.recenterTick),
                onSelectStop: {
                    withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                        if wideSheetDetent == .hidden {
                            wideSheetDetent = .half
                        }
                    }
                    store.selectStop($0)
                },
                onTapBus: { store.tapBus($0) }
            )
            .ignoresSafeArea()

            // 2. Adaptive foreground HUD & Panes
            if formFactor.isWide {
                wideOverlayLayout(state: state, tokens: tokens)
            } else {
                phoneOverlayLayout(state: state, tokens: tokens)
            }
        }
        .onChange(of: state.selectedStop?.id) { oldId, newId in
            if oldId != nil, newId != nil, oldId != newId, wideSheetDetent == .hidden {
                withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                    wideSheetDetent = .half
                }
            }
        }
    }

    // MARK: - iPhone Layout
    @ViewBuilder
    private func phoneOverlayLayout(state: MapUiState, tokens: IOSDesignTokens) -> some View {
        VStack(spacing: 0) {
            // Top search capsule + filter rail
            VStack(spacing: 8) {
                searchCapsule(state: state, tokens: tokens)

                if !state.searchQuery.isEmpty && !state.searchResults.isEmpty {
                    searchResultsPopover(state: state, tokens: tokens)
                } else {
                    filterChipsRail(state: state, tokens: tokens)
                }
            }
            .padding(.horizontal, 12)
            .padding(.top, 8)

            Spacer(minLength: 8)

            // Floating right circular glass FABs (theme toggle + recenter)
            HStack {
                Spacer()
                VStack(spacing: 10) {
                    glassIconButton(
                        systemImage: tokens.isDark ? "sun.max.fill" : "moon.fill",
                        label: tokens.isDark ? "Passa al tema chiaro" : "Passa al tema scuro",
                        tokens: tokens
                    ) {
                        store.toggleTheme(currentlyDark: tokens.isDark)
                    }

                    glassIconButton(
                        systemImage: "location.fill",
                        label: "Fermata più vicina alla tua posizione",
                        tokens: tokens
                    ) {
                        store.recenterMap()
                    }
                }
                .padding(.trailing, 12)
                .padding(.bottom, 10)
            }

            // Bus quick preview toast
            if let bus = state.toastBus, let line = state.toastBusLine {
                BusQuickToastView(
                    bus: bus,
                    line: line,
                    onOpenTrip: {
                        store.openTrip(lineId: line.id, originStopId: state.selectedStop?.id)
                    },
                    onDismiss: { store.dismissBusToast() }
                )
                .padding(.horizontal, 12)
                .padding(.bottom, 8)
                .transition(.move(edge: .bottom).combined(with: .opacity))
            }

            // Detached concentric floating Liquid Glass Stop Sheet
            phoneDetachedStopSheet(state: state, tokens: tokens)
                .padding(.horizontal, 8)
                .padding(.bottom, bottomChromeInset)
        }
    }

    // MARK: - Foldable & iPad Layout (Right-Anchored Bottom Sheet)
    @ViewBuilder
    private func wideOverlayLayout(state: MapUiState, tokens: IOSDesignTokens) -> some View {
        let paneWidth: CGFloat = formFactor == .tablet ? 378 : 332
        let activeDetent: WideSheetDetent = store.tripState.tripDetail != nil ? .expanded : wideSheetDetent
        let showWidePane = activeDetent != .hidden

        GeometryReader { geo in
            let halfHeight = max(290, geo.size.height * 0.50)
            let expandedHeight = max(380, geo.size.height - 24)
            let currentHeight: CGFloat = activeDetent == .expanded ? expandedHeight : halfHeight

            HStack(alignment: .bottom, spacing: 12) {
                // Left / center map HUD column
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .top, spacing: 10) {
                        VStack(alignment: .leading, spacing: 8) {
                            searchCapsule(state: state, tokens: tokens)
                                .frame(maxWidth: 420)

                            if !state.searchQuery.isEmpty && !state.searchResults.isEmpty {
                                searchResultsPopover(state: state, tokens: tokens)
                                    .frame(maxWidth: 420)
                            } else {
                                filterChipsRail(state: state, tokens: tokens)
                                    .frame(maxWidth: 460)
                            }
                        }

                        Spacer(minLength: 4)

                        // Circular glass map controls
                        VStack(spacing: 10) {
                            if formFactor == .foldable {
                                glassIconButton(
                                    systemImage: tokens.isDark ? "sun.max.fill" : "moon.fill",
                                    label: tokens.isDark ? "Passa al tema chiaro" : "Passa al tema scuro",
                                    tokens: tokens
                                ) {
                                    store.toggleTheme(currentlyDark: tokens.isDark)
                                }
                            }

                            glassIconButton(
                                systemImage: "location.fill",
                                label: "Fermata più vicina alla tua posizione",
                                tokens: tokens
                            ) {
                                withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                    if wideSheetDetent == .hidden {
                                        wideSheetDetent = .half
                                    }
                                }
                                store.recenterMap()
                            }
                        }
                    }

                    Spacer(minLength: 8)

                    HStack(alignment: .bottom, spacing: 12) {
                        if let bus = state.toastBus, let line = state.toastBusLine {
                            BusQuickToastView(
                                bus: bus,
                                line: line,
                                onOpenTrip: {
                                    store.openTrip(lineId: line.id, originStopId: state.selectedStop?.id)
                                },
                                onDismiss: { store.dismissBusToast() }
                            )
                            .frame(maxWidth: 380)
                            .transition(.move(edge: .bottom).combined(with: .opacity))
                        }

                        Spacer(minLength: 8)

                        if !showWidePane, let stop = state.selectedStop {
                            Button {
                                withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                    wideSheetDetent = .half
                                }
                            } label: {
                                HStack(spacing: 8) {
                                    Image(systemName: "chevron.up")
                                        .font(.system(size: 14, weight: .bold))
                                        .foregroundStyle(tokens.tint)
                                    Text(stop.name)
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(tokens.primaryText)
                                        .lineLimit(1)
                                }
                                .padding(.horizontal, 16)
                                .padding(.vertical, 12)
                                .liquidGlass(in: Capsule(), strength: .regular, shadowRadius: 12)
                            }
                            .buttonStyle(.plain)
                            .accessibilityLabel("Mostra dettagli fermata \(stop.name)")
                            .transition(.move(edge: .bottom).combined(with: .opacity))
                        }
                    }
                }
                .padding(.leading, leadingChromeInset)
                .padding(.trailing, showWidePane ? 0 : 14)
                .padding(.top, 12)
                .padding(.bottom, 14)

                // Right-anchored Liquid Glass Bottom Sheet (Stop Board or Trip Detail)
                if showWidePane {
                    VStack(spacing: 0) {
                        // Grabber handle (tap to toggle half/expanded, drag up/down across all 3 detents)
                        Capsule()
                            .fill(tokens.secondaryText.opacity(0.35))
                            .frame(width: 38, height: 4.5)
                            .padding(.top, 9)
                            .padding(.bottom, 6)
                            .frame(maxWidth: .infinity)
                            .contentShape(Rectangle())
                            .onTapGesture {
                                withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                    wideSheetDetent = activeDetent == .expanded ? .half : .expanded
                                }
                            }
                            .gesture(
                                DragGesture(minimumDistance: 16)
                                    .onEnded { value in
                                        withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                            if value.translation.height < -24 {
                                                wideSheetDetent = .expanded
                                            } else if value.translation.height > 24 {
                                                if activeDetent == .expanded {
                                                    wideSheetDetent = .half
                                                } else {
                                                    if store.tripState.tripDetail != nil {
                                                        store.closeTrip()
                                                    }
                                                    wideSheetDetent = .hidden
                                                }
                                            }
                                        }
                                    }
                            )

                        if let trip = store.tripState.tripDetail {
                            TripDetailView(
                                trip: trip,
                                embeddedInPane: true,
                                onClose: { store.closeTrip() },
                                onSelectStop: { store.selectStopFromTimeline($0) }
                            )
                        } else {
                            stopBoardContent(
                                state: state,
                                tokens: tokens,
                                isExpandable: true,
                                onClosePane: {
                                    withAnimation(.spring(response: 0.34, dampingFraction: 0.86)) {
                                        wideSheetDetent = .hidden
                                    }
                                }
                            )
                        }
                    }
                    .frame(width: paneWidth, height: currentHeight)
                    .liquidGlass(in: RoundedRectangle(cornerRadius: 30, style: .continuous), strength: .strong, shadowRadius: 20)
                    .padding(.bottom, 14)
                    .padding(.trailing, 14)
                    .transition(.move(edge: .bottom).combined(with: .opacity))
                }
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .bottom)
        }
    }

    // MARK: - Detached Concentric Glass Sheet (iPhone)
    @ViewBuilder
    private func phoneDetachedStopSheet(state: MapUiState, tokens: IOSDesignTokens) -> some View {
        let targetHeight: CGFloat = isSheetExpanded ? 470 : 258

        VStack(spacing: 0) {
            // Grabber handle (tap or drag to toggle detents)
            Capsule()
                .fill(tokens.secondaryText.opacity(0.35))
                .frame(width: 38, height: 4.5)
                .padding(.top, 9)
                .padding(.bottom, 6)
                .frame(maxWidth: .infinity)
                .contentShape(Rectangle())
                .onTapGesture {
                    withAnimation(.spring(response: 0.34, dampingFraction: 0.84)) {
                        isSheetExpanded.toggle()
                    }
                }
                .gesture(
                    DragGesture(minimumDistance: 16)
                        .onEnded { value in
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.84)) {
                                if value.translation.height < -24 {
                                    isSheetExpanded = true
                                } else if value.translation.height > 24 {
                                    isSheetExpanded = false
                                }
                            }
                        }
                )
                .accessibilityLabel(isSheetExpanded ? "Riduci pannello fermata" : "Espandi pannello fermata")

            stopBoardContent(state: state, tokens: tokens, isExpandable: true)
        }
        .frame(height: targetHeight)
        .liquidGlass(in: RoundedRectangle(cornerRadius: 36, style: .continuous), strength: .strong, shadowRadius: 18)
    }

    // MARK: - Stop Board Body (shared between iPhone sheet and iPad/Foldable pane)
    @ViewBuilder
    private func stopBoardContent(
        state: MapUiState,
        tokens: IOSDesignTokens,
        isExpandable: Bool,
        onClosePane: (() -> Void)? = nil
    ) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            // Stop Header
            if let stop = state.selectedStop {
                HStack(alignment: .top, spacing: 10) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text(stop.name)
                            .font(.system(size: 19, weight: .bold))
                            .foregroundStyle(tokens.primaryText)
                            .lineLimit(1)
                        HStack(spacing: 6) {
                            Text(stop.area)
                                .font(.system(size: 13, weight: .medium))
                                .foregroundStyle(tokens.secondaryText)
                            if let dist = state.selectedStopDistanceMeters {
                                Text("·")
                                    .foregroundStyle(tokens.tertiaryText)
                                Text(GeoDistance.shared.formatDistance(meters: dist.int32Value))
                                    .font(.system(size: 13, weight: .medium))
                                    .monospacedDigit()
                                    .foregroundStyle(tokens.secondaryText)
                            }
                            Text("·")
                                .foregroundStyle(tokens.tertiaryText)
                            Text("\(stop.lineIds.count) linee")
                                .font(.system(size: 13, weight: .medium))
                                .monospacedDigit()
                                .foregroundStyle(tokens.secondaryText)
                        }
                    }

                    Spacer(minLength: 4)

                    // Favorite Star
                    Button {
                        store.toggleFavorite(stop.id)
                    } label: {
                        Image(systemName: state.isSelectedStopFavorite ? "star.fill" : "star")
                            .font(.system(size: 17, weight: .semibold))
                            .foregroundStyle(state.isSelectedStopFavorite ? Color(hex: "#F59E0B") : tokens.secondaryText)
                            .frame(width: 36, height: 36)
                            .background(
                                Circle()
                                    .fill(tokens.isDark ? Color.white.opacity(0.09) : Color.black.opacity(0.05))
                            )
                    }
                    .buttonStyle(.plain)
                    .frame(minWidth: 44, minHeight: 44)
                    .accessibilityLabel(state.isSelectedStopFavorite ? "Rimuovi dai preferiti" : "Aggiungi ai preferiti")

                    if let onClosePane {
                        Button(action: onClosePane) {
                            Image(systemName: "xmark")
                                .font(.system(size: 15, weight: .semibold))
                                .foregroundStyle(tokens.secondaryText)
                                .frame(width: 36, height: 36)
                                .background(
                                    Circle()
                                        .fill(tokens.isDark ? Color.white.opacity(0.09) : Color.black.opacity(0.05))
                                )
                        }
                        .buttonStyle(.plain)
                        .frame(minWidth: 44, minHeight: 44)
                        .accessibilityLabel("Chiudi pannello fermata")
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, isExpandable ? 0 : 14)

                // Live / Orari oggi segmented switch
                StopModeSegmentedControl(
                    selectedTab: state.sheetTab,
                    onSelect: { tab in
                        store.selectSheetTab(tab)
                        if isExpandable && tab == .schedule && !isSheetExpanded {
                            withAnimation(.spring(response: 0.34, dampingFraction: 0.84)) {
                                isSheetExpanded = true
                            }
                        }
                    }
                )
                .padding(.horizontal, 16)

                // Body content
                ScrollView {
                    if state.sheetTab == .live {
                        VStack(alignment: .leading, spacing: 0) {
                            // Summary bar
                            HStack(spacing: 12) {
                                Label("\(state.onTimeCount) in orario", systemImage: "checkmark.circle.fill")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(tokens.punctualityForeground(.onTime))
                                if state.heavyDelayCount > 0 {
                                    Label("\(state.heavyDelayCount) ritardi ≥4m", systemImage: "exclamationmark.triangle.fill")
                                        .font(.system(size: 12, weight: .semibold))
                                        .foregroundStyle(tokens.punctualityForeground(.heavyDelay))
                                }
                                Spacer()
                            }
                            .padding(.bottom, 6)

                            if state.arrivals.isEmpty {
                                Text("Nessun bus corrisponde al filtro attivo per questa fermata.")
                                    .font(.system(size: 14))
                                    .foregroundStyle(tokens.secondaryText)
                                    .padding(.vertical, 18)
                            } else {
                                ForEach(Array(state.arrivals.enumerated()), id: \.offset) { index, arrival in
                                    ArrivalRowView(arrival: arrival) {
                                        store.openTrip(lineId: arrival.lineId, originStopId: stop.id)
                                    }
                                    if index < state.arrivals.count - 1 {
                                        HairlineDivider(leadingInset: 48)
                                    }
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.bottom, 16)
                    } else {
                        StopScheduleView(
                            state: store.scheduleState,
                            onSelectServiceDay: { store.selectServiceDay($0) },
                            onSelectLineFilter: { store.selectScheduleLineFilter($0) },
                            onOpenTrip: { lineId, stopId in
                                store.openTripFromSchedule(lineId: lineId, stopId: stopId)
                            }
                        )
                        .padding(.horizontal, 16)
                        .padding(.bottom, 16)
                    }
                }
            }
        }
    }

    // MARK: - Search Capsule & Results
    @ViewBuilder
    private func searchCapsule(state: MapUiState, tokens: IOSDesignTokens) -> some View {
        HStack(spacing: 8) {
            Image(systemName: "magnifyingglass")
                .font(.system(size: 15, weight: .semibold))
                .foregroundStyle(tokens.secondaryText)

            TextField(
                "Cerca fermata o linea (es. SMN, 17, C2)…",
                text: Binding(
                    get: { state.searchQuery },
                    set: { store.updateSearchQuery($0) }
                )
            )
            .font(.system(size: 15))
            .foregroundStyle(tokens.primaryText)
            .focused($isSearchFocused)
            .submitLabel(.search)

            if !state.searchQuery.isEmpty {
                Button {
                    store.clearSearch()
                    isSearchFocused = false
                } label: {
                    Image(systemName: "xmark.circle.fill")
                        .font(.system(size: 16))
                        .foregroundStyle(tokens.secondaryText)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("Cancella ricerca")
            } else {
                let freshness = state.feedFreshness
                let dotColor: Color = !freshness.isLive
                    ? tokens.secondaryText
                    : (freshness.isStale ? tokens.punctualityDot(.slightDelay) : tokens.punctualityDot(.onTime))
                let fgColor: Color = !freshness.isLive
                    ? tokens.secondaryText
                    : (freshness.isStale ? tokens.punctualityForeground(.slightDelay) : tokens.punctualityForeground(.onTime))
                let bgColor: Color = !freshness.isLive
                    ? (tokens.isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.06))
                    : (freshness.isStale ? tokens.punctualityBackground(.slightDelay) : tokens.punctualityBackground(.onTime))

                HStack(spacing: 4) {
                    if freshness.isLive {
                        LivePulsingDotView(color: dotColor, size: 6)
                    } else {
                        Circle().fill(dotColor).frame(width: 6, height: 6)
                    }
                    Text(freshness.shortLabel)
                        .font(.system(size: 10, weight: .bold))
                        .monospacedDigit()
                        .tracking(0.3)
                        .foregroundStyle(fgColor)
                        .lineLimit(1)
                }
                .padding(.horizontal, 8)
                .padding(.vertical, 4)
                .background(bgColor, in: Capsule())
            }
        }
        .padding(.horizontal, 14)
        .frame(height: 46)
        .liquidGlass(in: Capsule(), strength: .strong, shadowRadius: 12)
    }

    @ViewBuilder
    private func searchResultsPopover(state: MapUiState, tokens: IOSDesignTokens) -> some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(Array(state.searchResults.stops.prefix(4).enumerated()), id: \.element.id) { index, stop in
                Button {
                    store.pickSearchStop(stop.id)
                    isSearchFocused = false
                } label: {
                    HStack(spacing: 10) {
                        Image(systemName: "mappin.circle.fill")
                            .foregroundStyle(tokens.tint)
                        VStack(alignment: .leading, spacing: 1) {
                            Text(stop.name)
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(tokens.primaryText)
                            Text(stop.area)
                                .font(.system(size: 12))
                                .foregroundStyle(tokens.secondaryText)
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 10)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                if index < min(state.searchResults.stops.count, 4) - 1 || !state.searchResults.lines.isEmpty {
                    HairlineDivider(leadingInset: 42)
                }
            }

            ForEach(Array(state.searchResults.lines.prefix(4).enumerated()), id: \.element.id) { index, line in
                Button {
                    store.pickSearchLine(line.id)
                    isSearchFocused = false
                } label: {
                    HStack(spacing: 10) {
                        LineBadgeView(lineId: line.id, colorHex: line.colorHex, compact: true)
                        VStack(alignment: .leading, spacing: 1) {
                            Text("Linea \(line.id)")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(tokens.primaryText)
                            Text("Dir. \(line.destination)")
                                .font(.system(size: 12))
                                .foregroundStyle(tokens.secondaryText)
                        }
                        Spacer()
                    }
                    .padding(.horizontal, 14)
                    .padding(.vertical, 9)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                if index < min(state.searchResults.lines.count, 4) - 1 {
                    HairlineDivider(leadingInset: 50)
                }
            }
        }
        .liquidGlass(in: RoundedRectangle(cornerRadius: 20, style: .continuous), strength: .strong, shadowRadius: 16)
    }

    // MARK: - Filter Chips Rail
    @ViewBuilder
    private func filterChipsRail(state: MapUiState, tokens: IOSDesignTokens) -> some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 7) {
                ForEach(BusFilter.allCases, id: \.self) { filter in
                    let isSelected = state.busFilter == filter
                    Button {
                        withAnimation(.snappy(duration: 0.2)) {
                            store.selectFilter(filter)
                        }
                    } label: {
                        Text(filter.label)
                            .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                            .foregroundStyle(isSelected ? Color.white : tokens.primaryText)
                            .padding(.horizontal, 13)
                            .padding(.vertical, 7)
                            .background {
                                if isSelected {
                                    Capsule().fill(tokens.tint)
                                }
                            }
                            .modifier(ConditionalGlassChipModifier(enabled: !isSelected))
                    }
                    .buttonStyle(.plain)
                    .accessibilityAddTraits(isSelected ? .isSelected : [])
                }
            }
            .padding(.vertical, 2)
        }
    }

    // MARK: - Circular Glass Action Button
    @ViewBuilder
    private func glassIconButton(
        systemImage: String,
        label: String,
        tokens: IOSDesignTokens,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Image(systemName: systemImage)
                .font(.system(size: 16, weight: .semibold))
                .foregroundStyle(tokens.primaryText)
                .frame(width: 44, height: 44)
                .liquidGlass(in: Circle(), strength: .strong, shadowRadius: 10)
        }
        .buttonStyle(.plain)
        .accessibilityLabel(label)
    }
}

private struct ConditionalGlassChipModifier: ViewModifier {
    let enabled: Bool

    func body(content: Content) -> some View {
        if enabled {
            content.liquidGlass(in: Capsule(), strength: .regular, shadowRadius: 6)
        } else {
            content
        }
    }
}
