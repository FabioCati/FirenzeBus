import SwiftUI
import Shared

struct ContentView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Bindable var store: FirenzeBusStore

    var body: some View {
        GeometryReader { geo in
            let formFactor = classifyFormFactor(width: geo.size.width)
            let tokens = IOSDesignTokens(colorScheme: colorScheme)
            let leadingInset: CGFloat = switch formFactor {
            case .phone: 0
            case .foldable: 88
            case .tablet: 236
            }
            let bottomInset: CGFloat = formFactor == .phone ? 78 : 0

            ZStack(alignment: .leading) {
                // Active Tab Content
                Group {
                    switch store.selectedTab {
                    case .map:
                        MapScreenView(
                            store: store,
                            formFactor: formFactor,
                            leadingChromeInset: leadingInset,
                            bottomChromeInset: bottomInset
                        )
                    case .lines:
                        LinesScreenView(
                            store: store,
                            formFactor: formFactor,
                            leadingChromeInset: leadingInset,
                            bottomChromeInset: bottomInset
                        )
                    case .favorites:
                        FavoritesScreenView(
                            store: store,
                            formFactor: formFactor,
                            leadingChromeInset: leadingInset,
                            bottomChromeInset: bottomInset
                        )
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity)

                // Adaptive Navigation Chrome
                switch formFactor {
                case .phone:
                    VStack {
                        Spacer()
                        phoneLiquidGlassTabBar(tokens: tokens)
                            .padding(.horizontal, 20)
                            .padding(.bottom, 6)
                    }
                case .foldable:
                    foldableLiquidGlassRail(tokens: tokens)
                        .padding(.leading, 12)
                        .padding(.vertical, 16)
                case .tablet:
                    tabletLiquidGlassSidebar(tokens: tokens)
                        .padding(.leading, 14)
                        .padding(.vertical, 14)
                }

                // Full-screen Trip Detail overlay on iPhone
                if formFactor == .phone, let trip = store.tripState.tripDetail {
                    TripDetailView(
                        trip: trip,
                        embeddedInPane: false,
                        onClose: { store.closeTrip() },
                        onSelectStop: { store.selectStopFromTimeline($0) }
                    )
                    .transition(.move(edge: .trailing).combined(with: .opacity))
                    .zIndex(20)
                }
            }
            .animation(.easeInOut(duration: 0.25), value: store.tripState.tripDetail?.tripCode)
        }
        .onAppear {
            store.setReducedMotion(reduceMotion)
        }
        .onChange(of: reduceMotion) { _, newValue in
            store.setReducedMotion(newValue)
        }
    }

    private func classifyFormFactor(width: CGFloat) -> AdaptiveFormFactor {
        if width >= 950 {
            return .tablet
        } else if width >= 700 {
            return .foldable
        } else {
            return .phone
        }
    }

    // MARK: - iPhone Floating Liquid Glass Capsule Tab Bar
    @ViewBuilder
    private func phoneLiquidGlassTabBar(tokens: IOSDesignTokens) -> some View {
        HStack(spacing: 4) {
            ForEach(AppTab.allCases) { tab in
                let isSelected = store.selectedTab == tab
                Button {
                    withAnimation(.snappy(duration: 0.24)) {
                        store.selectedTab = tab
                    }
                } label: {
                    VStack(spacing: 3) {
                        Image(systemName: isSelected ? tab.selectedSystemImage : tab.systemImage)
                            .font(.system(size: 18, weight: isSelected ? .semibold : .regular))
                        Text(tab.rawValue)
                            .font(.system(size: 10, weight: isSelected ? .bold : .medium))
                    }
                    .foregroundStyle(isSelected ? tokens.tint : tokens.secondaryText)
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 8)
                    .background {
                        if isSelected {
                            Capsule()
                                .fill(tokens.isDark ? Color.white.opacity(0.14) : Color.white.opacity(0.88))
                                .overlay(
                                    Capsule()
                                        .strokeBorder(tokens.glassSpecularTop.opacity(0.65), lineWidth: 0.6)
                                )
                                .shadow(color: Color.black.opacity(tokens.isDark ? 0.24 : 0.06), radius: 4, y: 1)
                        }
                    }
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .padding(5)
        .liquidGlass(in: Capsule(), strength: .strong, shadowRadius: 16)
    }

    // MARK: - Foldable Compact Floating Liquid Glass Rail (68pt)
    @ViewBuilder
    private func foldableLiquidGlassRail(tokens: IOSDesignTokens) -> some View {
        VStack(spacing: 10) {
            Image(systemName: "bus.doubledecker.fill")
                .font(.system(size: 18, weight: .bold))
                .foregroundStyle(.white)
                .frame(width: 40, height: 40)
                .background(tokens.tint, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                .padding(.top, 4)

            HairlineDivider()
                .padding(.horizontal, 10)

            ForEach(AppTab.allCases) { tab in
                let isSelected = store.selectedTab == tab
                Button {
                    withAnimation(.snappy(duration: 0.22)) {
                        store.selectedTab = tab
                    }
                } label: {
                    VStack(spacing: 4) {
                        Image(systemName: isSelected ? tab.selectedSystemImage : tab.systemImage)
                            .font(.system(size: 18, weight: isSelected ? .semibold : .regular))
                        Text(tab.rawValue)
                            .font(.system(size: 10, weight: isSelected ? .bold : .medium))
                    }
                    .foregroundStyle(isSelected ? tokens.tint : tokens.secondaryText)
                    .frame(width: 56, height: 52)
                    .background(
                        RoundedRectangle(cornerRadius: 16, style: .continuous)
                            .fill(isSelected ? tokens.tintSoft : Color.clear)
                    )
                }
                .buttonStyle(.plain)
            }

            Spacer(minLength: 8)
        }
        .padding(.vertical, 10)
        .frame(width: 68)
        .liquidGlass(in: RoundedRectangle(cornerRadius: 28, style: .continuous), strength: .strong, shadowRadius: 16)
    }

    // MARK: - iPad Floating Liquid Glass Sidebar (210pt) with Live Fleet Summary
    @ViewBuilder
    private func tabletLiquidGlassSidebar(tokens: IOSDesignTokens) -> some View {
        let fleet = store.mapState.fleetSummary

        VStack(alignment: .leading, spacing: 14) {
            // Brand header
            HStack(spacing: 10) {
                Image(systemName: "bus.fill")
                    .font(.system(size: 16, weight: .bold))
                    .foregroundStyle(.white)
                    .frame(width: 34, height: 34)
                    .background(tokens.tint, in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                VStack(alignment: .leading, spacing: 1) {
                    Text("FirenzeBus")
                        .font(.system(size: 16, weight: .bold))
                        .foregroundStyle(tokens.primaryText)
                    HStack(spacing: 4) {
                        LivePulsingDotView(color: tokens.punctualityDot(.onTime), size: 5)
                        Text("Firenze live")
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(tokens.secondaryText)
                    }
                }
            }
            .padding(.horizontal, 12)
            .padding(.top, 6)

            // Navigation items
            VStack(spacing: 4) {
                ForEach(AppTab.allCases) { tab in
                    let isSelected = store.selectedTab == tab
                    Button {
                        withAnimation(.snappy(duration: 0.22)) {
                            store.selectedTab = tab
                        }
                    } label: {
                        HStack(spacing: 10) {
                            Image(systemName: isSelected ? tab.selectedSystemImage : tab.systemImage)
                                .font(.system(size: 16, weight: isSelected ? .semibold : .regular))
                                .frame(width: 22)
                            Text(tab.rawValue)
                                .font(.system(size: 15, weight: isSelected ? .semibold : .medium))
                            Spacer()
                        }
                        .foregroundStyle(isSelected ? tokens.tint : tokens.primaryText)
                        .padding(.horizontal, 12)
                        .padding(.vertical, 10)
                        .background(
                            RoundedRectangle(cornerRadius: 13, style: .continuous)
                                .fill(isSelected ? tokens.tintSoft : Color.clear)
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
            .padding(.horizontal, 8)

            HairlineDivider()
                .padding(.horizontal, 14)

            // Live fleet summary card
            VStack(alignment: .leading, spacing: 8) {
                Text("FLOTTA IN TEMPO REALE")
                    .font(.system(size: 10, weight: .bold))
                    .tracking(0.5)
                    .foregroundStyle(tokens.tertiaryText)

                fleetStatRow(label: "Bus attivi", value: "\(fleet.activeBuses)", color: tokens.primaryText, tokens: tokens)
                fleetStatRow(label: "In orario", value: "\(fleet.onTimeCount)", color: tokens.punctualityForeground(.onTime), tokens: tokens)
                fleetStatRow(label: "Ritardi ≥4m", value: "\(fleet.heavyDelayCount)", color: tokens.punctualityForeground(.heavyDelay), tokens: tokens)
            }
            .padding(.horizontal, 14)

            Spacer()

            HairlineDivider()
                .padding(.horizontal, 14)

            // Theme toggle footer
            Button {
                store.toggleTheme(currentlyDark: tokens.isDark)
            } label: {
                HStack(spacing: 10) {
                    Image(systemName: tokens.isDark ? "sun.max.fill" : "moon.fill")
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(tokens.tint)
                    Text(tokens.isDark ? "Tema chiaro" : "Tema scuro")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(tokens.primaryText)
                    Spacer()
                }
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .fill(tokens.isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.04))
                )
            }
            .buttonStyle(.plain)
            .padding(.horizontal, 10)
            .padding(.bottom, 6)
        }
        .padding(.vertical, 10)
        .frame(width: 212)
        .liquidGlass(in: RoundedRectangle(cornerRadius: 28, style: .continuous), strength: .strong, shadowRadius: 18)
    }

    @ViewBuilder
    private func fleetStatRow(label: String, value: String, color: Color, tokens: IOSDesignTokens) -> some View {
        HStack {
            Text(label)
                .font(.system(size: 12, weight: .medium))
                .foregroundStyle(tokens.secondaryText)
            Spacer()
            Text(value)
                .font(.system(size: 14, weight: .bold))
                .monospacedDigit()
                .foregroundStyle(color)
        }
    }
}
