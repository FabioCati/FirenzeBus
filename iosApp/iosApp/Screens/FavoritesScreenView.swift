import SwiftUI
import Shared

struct FavoritesScreenView: View {
    @Environment(\.colorScheme) private var colorScheme
    @Bindable var store: FirenzeBusStore
    let formFactor: AdaptiveFormFactor
    let leadingChromeInset: CGFloat
    let bottomChromeInset: CGFloat

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        let state = store.favoritesState

        Group {
            if formFactor.isWide {
                HStack(spacing: 14) {
                    favoritesListPane(state: state, tokens: tokens, isMasterDetail: true)
                        .frame(width: formFactor == .tablet ? 360 : 300)

                    favoriteDetailPane(state: state, tokens: tokens)
                        .frame(maxWidth: .infinity, maxHeight: .infinity)
                }
                .padding(.leading, leadingChromeInset)
                .padding(.trailing, 16)
                .padding(.top, 12)
                .padding(.bottom, 16)
            } else {
                favoritesListPane(state: state, tokens: tokens, isMasterDetail: false)
            }
        }
        .background(tokens.groupedBackground.ignoresSafeArea())
    }

    @ViewBuilder
    private func favoritesListPane(state: FavoritesUiState, tokens: IOSDesignTokens, isMasterDetail: Bool) -> some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                HStack(alignment: .lastTextBaseline) {
                    Text("Preferiti")
                        .font(.system(size: isMasterDetail ? 28 : 34, weight: .bold))
                        .foregroundStyle(tokens.primaryText)
                    Spacer()
                    Text("\(state.favorites.count) salvate")
                        .font(.system(size: 13, weight: .semibold))
                        .monospacedDigit()
                        .foregroundStyle(tokens.secondaryText)
                }
                .padding(.horizontal, isMasterDetail ? 4 : 18)
                .padding(.top, isMasterDetail ? 6 : 12)

                if state.favorites.isEmpty {
                    VStack(spacing: 10) {
                        Image(systemName: "star.slash")
                            .font(.system(size: 32))
                            .foregroundStyle(tokens.tertiaryText)
                        Text("Nessuna fermata preferita")
                            .font(.system(size: 16, weight: .semibold))
                            .foregroundStyle(tokens.primaryText)
                        Text("Tocca la stella su qualsiasi fermata dalla mappa per ritrovarla qui con gli arrivi live.")
                            .font(.system(size: 13))
                            .multilineTextAlignment(.center)
                            .foregroundStyle(tokens.secondaryText)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(28)
                    .background(tokens.listBackground, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                    .padding(.horizontal, isMasterDetail ? 0 : 16)
                } else {
                    VStack(spacing: 0) {
                        ForEach(Array(state.favorites.enumerated()), id: \.element.stop.id) { index, item in
                            let isSelected = isMasterDetail && state.selectedStop?.id == item.stop.id
                            Button {
                                if isMasterDetail {
                                    store.selectFavorite(item.stop.id)
                                } else {
                                    store.jumpToFavoriteOnMap(item.stop.id)
                                }
                            } label: {
                                HStack(spacing: 12) {
                                    Image(systemName: "star.fill")
                                        .font(.system(size: 15))
                                        .foregroundStyle(Color(hex: "#F59E0B"))
                                        .frame(width: 28)

                                    VStack(alignment: .leading, spacing: 3) {
                                        Text(item.stop.name)
                                            .font(.system(size: 15, weight: .semibold))
                                            .foregroundStyle(tokens.primaryText)
                                            .lineLimit(1)
                                        if let next = item.nextArrival {
                                            HStack(spacing: 5) {
                                                Text("Linea \(next.lineId) tra \(next.etaShortText)")
                                                    .font(.system(size: 12, weight: .medium))
                                                    .monospacedDigit()
                                                    .foregroundStyle(tokens.secondaryText)
                                                Text("·")
                                                    .foregroundStyle(tokens.tertiaryText)
                                                PunctualityInlineView(
                                                    status: next.status,
                                                    text: next.deltaShortText,
                                                    fontSize: 12
                                                )
                                            }
                                        } else {
                                            Text(item.stop.area)
                                                .font(.system(size: 12))
                                                .foregroundStyle(tokens.secondaryText)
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

                            if index < state.favorites.count - 1 {
                                HairlineDivider(leadingInset: 54)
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
            }
            .padding(.bottom, isMasterDetail ? 16 : bottomChromeInset + 16)
        }
    }

    @ViewBuilder
    private func favoriteDetailPane(state: FavoritesUiState, tokens: IOSDesignTokens) -> some View {
        if let stop = state.selectedStop {
            ScrollView {
                VStack(alignment: .leading, spacing: 14) {
                    HStack {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(stop.name)
                                .font(.system(size: 22, weight: .bold))
                                .foregroundStyle(tokens.primaryText)
                            Text("\(stop.area) · \(stop.lineIds.count) linee")
                                .font(.system(size: 13, weight: .medium))
                                .foregroundStyle(tokens.secondaryText)
                        }
                        Spacer()
                        Button {
                            store.jumpToFavoriteOnMap(stop.id)
                        } label: {
                            Label("Apri sulla mappa", systemImage: "map.fill")
                                .font(.system(size: 13, weight: .semibold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 14)
                                .padding(.vertical, 9)
                                .background(tokens.tint, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    HairlineDivider()

                    VStack(spacing: 0) {
                        ForEach(Array(state.selectedStopArrivals.enumerated()), id: \.offset) { index, arrival in
                            ArrivalRowView(arrival: arrival) {
                                store.openTrip(lineId: arrival.lineId, originStopId: stop.id)
                                store.selectedTab = .map
                            }
                            if index < state.selectedStopArrivals.count - 1 {
                                HairlineDivider(leadingInset: 48)
                            }
                        }
                    }
                }
                .padding(20)
            }
            .background(tokens.listBackground.opacity(0.65), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 24, style: .continuous)
                    .strokeBorder(tokens.hairline, lineWidth: 0.5)
            )
        } else {
            VStack(spacing: 8) {
                Image(systemName: "star")
                    .font(.system(size: 32))
                    .foregroundStyle(tokens.tertiaryText)
                Text("Seleziona una fermata preferita")
                    .font(.system(size: 15, weight: .medium))
                    .foregroundStyle(tokens.secondaryText)
            }
            .frame(maxWidth: .infinity, maxHeight: .infinity)
        }
    }
}
