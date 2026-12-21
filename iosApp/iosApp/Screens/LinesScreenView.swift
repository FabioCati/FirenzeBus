import SwiftUI
import Shared

struct LinesScreenView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Bindable var store: FirenzeBusStore
    let formFactor: AdaptiveFormFactor
    let leadingChromeInset: CGFloat
    let bottomChromeInset: CGFloat

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        let state = store.linesState

        Group {
            if formFactor.isWide {
                HStack(spacing: 14) {
                    linesListPane(state: state, tokens: tokens, isMasterDetail: true)
                        .frame(width: formFactor == .tablet ? 360 : 300)

                    lineDetailPane(state: state, tokens: tokens)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .padding(.leading, leadingChromeInset)
                .padding(.trailing, 16)
                .padding(.top, 12)
                .padding(.bottom, 16)
            } else {
                linesListPane(state: state, tokens: tokens, isMasterDetail: false)
            }
        }
        .background(tokens.groupedBackground.ignoresSafeArea())
    }

    @ViewBuilder
    private func linesListPane(state: LinesUiState, tokens: IOSDesignTokens, isMasterDetail: Bool) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                // Large Title Header
                HStack(alignment: .lastTextBaseline) {
                    Text("Linee")
                        .font(.system(size: isMasterDetail ? 28 : 34, weight: .bold))
                        .foregroundStyle(tokens.primaryText)
                    Spacer()
                    Text("\(state.items.count) attive")
                        .font(.system(size: 13, weight: .semibold))
                        .monospacedDigit()
                        .foregroundStyle(tokens.secondaryText)
                }
                .padding(.horizontal, isMasterDetail ? 4 : 18)
                .padding(.top, isMasterDetail ? 6 : 12)

                // iOS Inset Grouped List (18pt radius, 0.5pt inset hairlines, no boxed cards)
                VStack(spacing: 0) {
                    ForEach(Array(state.items.enumerated()), id: \.element.line.id) { index, item in
                        let isSelected = isMasterDetail && state.selectedLine?.id == item.line.id
                        Button {
                            if isMasterDetail {
                                store.selectLine(item.line.id)
                            } else {
                                store.followLineOnMap(item.line.id)
                            }
                        } label: {
                            HStack(spacing: 12) {
                                LineBadgeView(lineId: item.line.id, colorHex: item.line.colorHex)

                                VStack(alignment: .leading, spacing: 3) {
                                    Text(item.line.destination)
                                        .font(.system(size: 15, weight: .semibold))
                                        .foregroundStyle(tokens.primaryText)
                                        .lineLimit(1)
                                    HStack(spacing: 6) {
                                        Text(item.line.frequencyLabel)
                                            .font(.system(size: 12, weight: .medium))
                                            .monospacedDigit()
                                            .foregroundStyle(tokens.secondaryText)
                                        Text("·")
                                            .foregroundStyle(tokens.tertiaryText)
                                        PunctualityInlineView(
                                            status: item.status,
                                            text: PunctualityFormatter.shared.fullLabel(delayMinutes: item.liveDelayMinutes),
                                            fontSize: 12
                                        )
                                    }
                                }

                                Spacer(minLength: 4)

                                Image(systemName: "chevron.right")
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(tokens.tertiaryText)
                            }
                            .padding(.horizontal, 14)
                            .padding(.vertical, 12)
                            .background(isSelected ? tokens.tintSoft : Color.clear)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        if index < state.items.count - 1 {
                            HairlineDivider(leadingInset: 62)
                        }
                    }
                }
                .background(tokens.listBackground, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .strokeBorder(tokens.hairline, lineWidth: 0.5)
                )
                .padding(.horizontal, isMasterDetail ? 0 : 16)
            }
            .padding(.bottom, isMasterDetail ? 16 : bottomChromeInset + 16)
        }
    }

    @ViewBuilder
    private func lineDetailPane(state: LinesUiState, tokens: IOSDesignTokens) -> some View {
        if let line = state.selectedLine {
            ScrollView {
                VStack(alignment: .leading, spacing: 16) {
                    // Header
                    HStack(spacing: 12) {
                        LineBadgeView(lineId: line.id, colorHex: line.colorHex)
                        VStack(alignment: .leading, spacing: 2) {
                            Text("Linea \(line.id) · \(line.destination)")
                                .font(.system(size: 20, weight: .bold))
                                .foregroundStyle(tokens.primaryText)
                            Text("Frequenza \(line.frequencyLabel) · \(state.servedStops.count) fermate principali")
                                .font(.system(size: 13, weight: .medium))
                                .monospacedDigit()
                                .foregroundStyle(tokens.secondaryText)
                        }
                        Spacer()
                        PunctualityPillView(
                            status: state.selectedLineStatus,
                            text: PunctualityFormatter.shared.fullLabel(delayMinutes: state.selectedLineDelayMinutes)
                        )
                    }

                    // Editorial mini route map
                    LineMiniRouteCanvas(
                        line: line,
                        stops: state.servedStops,
                        activeBus: state.selectedLineBus
                    )

                    // Primary actions
                    HStack(spacing: 10) {
                        Button {
                            store.followLineOnMap(line.id)
                        } label: {
                            Label("Segui sulla mappa", systemImage: "map.fill")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(.white)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(tokens.tint, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                        .buttonStyle(.plain)

                        Button {
                            store.openTripForLine(line.id)
                            store.selectedTab = .map
                        } label: {
                            Label("Dettaglio corsa", systemImage: "clock.badge.checkmark")
                                .font(.system(size: 14, weight: .semibold))
                                .foregroundStyle(tokens.tint)
                                .frame(maxWidth: .infinity)
                                .padding(.vertical, 12)
                                .background(tokens.tintSoft, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }

                    // Served stops inset grouped list
                    VStack(alignment: .leading, spacing: 8) {
                        Text("FERMATE SERVITE")
                            .font(.system(size: 11, weight: .bold))
                            .tracking(0.5)
                            .foregroundStyle(tokens.tertiaryText)
                            .padding(.leading, 4)

                        VStack(spacing: 0) {
                            ForEach(Array(state.servedStops.enumerated()), id: \.element.id) { index, stop in
                                Button {
                                    store.jumpToStopFromLines(stop.id)
                                } label: {
                                    HStack {
                                        Circle()
                                            .fill(Color(hex: line.colorHex))
                                            .frame(width: 8, height: 8)
                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(stop.name)
                                                .font(.system(size: 15, weight: .semibold))
                                                .foregroundStyle(tokens.primaryText)
                                            Text(stop.area)
                                                .font(.system(size: 12))
                                                .foregroundStyle(tokens.secondaryText)
                                        }
                                        Spacer()
                                        Image(systemName: "chevron.right")
                                            .font(.system(size: 12, weight: .semibold))
                                            .foregroundStyle(tokens.tertiaryText)
                                    }
                                    .padding(.horizontal, 14)
                                    .padding(.vertical, 11)
                                    .contentShape(Rectangle())
                                }
                                .buttonStyle(.plain)

                                if index < state.servedStops.count - 1 {
                                    HairlineDivider(leadingInset: 34)
                                }
                            }
                        }
                        .background(tokens.listBackground, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 18, style: .continuous)
                                .strokeBorder(tokens.hairline, lineWidth: 0.5)
                        )
                    }
                }
                .padding(20)
            }
            .background(tokens.listBackground.opacity(0.65), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 24, style: .continuous)
                    .strokeBorder(tokens.hairline, lineWidth: 0.5)
            )
        }
    }
}
