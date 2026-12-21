import SwiftUI
import Shared

struct TripDetailView: View {
    @Environment(\.colorScheme) private var colorScheme
    let trip: TripDetail
    let embeddedInPane: Bool
    let onClose: () -> Void
    let onSelectStop: (String) -> Void

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)

        VStack(spacing: 0) {
            // Header
            VStack(alignment: .leading, spacing: 10) {
                HStack(spacing: 10) {
                    Button(action: onClose) {
                        Image(systemName: embeddedInPane ? "xmark" : "chevron.left")
                            .font(.system(size: 14, weight: .semibold))
                            .foregroundStyle(tokens.primaryText)
                            .frame(width: 34, height: 34)
                            .background(
                                Circle()
                                    .fill(tokens.isDark ? Color.white.opacity(0.11) : Color.black.opacity(0.06))
                            )
                    }
                    .buttonStyle(.plain)
                    .frame(minWidth: 44, minHeight: 44)
                    .accessibilityLabel("Torna indietro")

                    LineBadgeView(lineId: trip.lineId, colorHex: trip.colorHex)

                    VStack(alignment: .leading, spacing: 2) {
                        Text(trip.destination)
                            .font(.system(size: 17, weight: .bold))
                            .foregroundStyle(tokens.primaryText)
                            .lineLimit(1)
                        Text("Corsa \(trip.tripCode) · \(trip.frequencyLabel)")
                            .font(.system(size: 12, weight: .medium))
                            .monospacedDigit()
                            .foregroundStyle(tokens.secondaryText)
                    }

                    Spacer(minLength: 4)
                }

                // Punctuality & clean inline vehicle metadata
                HStack(spacing: 8) {
                    PunctualityPillView(status: trip.status, text: trip.deltaFullText)

                    Text("Vettura \(trip.vehicleNumber) · \(trip.powerType) · Affollamento \(trip.crowding)")
                        .font(.system(size: 12, weight: .medium))
                        .foregroundStyle(tokens.secondaryText)
                        .lineLimit(2)
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, embeddedInPane ? 14 : 10)
            .padding(.bottom, 12)

            HairlineDivider()

            // Intermediate stops vertical timeline
            ScrollView {
                VStack(alignment: .leading, spacing: 0) {
                    Text("FERMATE INTERMEDIE · TOCCA PER CENTRARE SULLA MAPPA")
                        .font(.system(size: 11, weight: .semibold))
                        .tracking(0.4)
                        .foregroundStyle(tokens.tertiaryText)
                        .padding(.horizontal, 16)
                        .padding(.top, 14)
                        .padding(.bottom, 8)

                    ForEach(Array(trip.stops.enumerated()), id: \.offset) { index, stop in
                        timelineRow(
                            stop: stop,
                            isFirst: index == 0,
                            isLast: index == trip.stops.count - 1,
                            lineColor: Color(hex: trip.colorHex),
                            tokens: tokens
                        )
                    }
                }
                .padding(.bottom, 24)
            }
        }
        .background(embeddedInPane ? Color.clear : tokens.groupedBackground)
    }

    @ViewBuilder
    private func timelineRow(
        stop: TripStop,
        isFirst: Bool,
        isLast: Bool,
        lineColor: Color,
        tokens: IOSDesignTokens
    ) -> some View {
        Button {
            onSelectStop(stop.stopId)
        } label: {
            HStack(alignment: .top, spacing: 12) {
                // Timeline rail & node
                VStack(spacing: 0) {
                    Rectangle()
                        .fill(isFirst ? Color.clear : (stop.state == .passed ? tokens.hairline : lineColor.opacity(0.65)))
                        .frame(width: 2.5, height: 14)

                    timelineNode(stop: stop, lineColor: lineColor, tokens: tokens)

                    Rectangle()
                        .fill(isLast ? Color.clear : (stop.state == .passed ? tokens.hairline : lineColor.opacity(0.65)))
                        .frame(width: 2.5)
                        .frame(minHeight: 34)
                }
                .frame(width: 24)

                // Stop details
                VStack(alignment: .leading, spacing: 4) {
                    HStack(spacing: 6) {
                        Text(stop.name)
                            .font(.system(size: 15, weight: (stop.isOrigin || stop.state == .current) ? .bold : .semibold))
                            .foregroundStyle(stop.state == .passed ? tokens.tertiaryText : tokens.primaryText)
                            .lineLimit(1)

                        if stop.state == .current {
                            Text("Bus qui")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(.white)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(lineColor, in: Capsule())
                        } else if stop.isOrigin {
                            Text("La tua fermata")
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(tokens.tint)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(tokens.tintSoft, in: Capsule())
                        } else if stop.isTerminus {
                            Text("Capolinea")
                                .font(.system(size: 10, weight: .semibold))
                                .foregroundStyle(tokens.secondaryText)
                                .padding(.horizontal, 6)
                                .padding(.vertical, 2)
                                .background(tokens.isDark ? Color.white.opacity(0.1) : Color.black.opacity(0.06), in: Capsule())
                        }
                    }

                    HStack(spacing: 6) {
                        Text(stop.area)
                            .font(.system(size: 12))
                            .foregroundStyle(tokens.secondaryText)
                            .lineLimit(1)
                        Text("·")
                            .foregroundStyle(tokens.tertiaryText)
                        Text("Prog. \(stop.scheduledTimeText)")
                            .font(.system(size: 12))
                            .monospacedDigit()
                            .foregroundStyle(tokens.secondaryText)
                    }
                }
                .padding(.top, 8)
                .padding(.bottom, 10)

                Spacer(minLength: 6)

                // Right column: estimated time & ETA
                VStack(alignment: .trailing, spacing: 2) {
                    Text(stop.estimatedTimeText)
                        .font(.system(size: 15, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(stop.state == .passed ? tokens.tertiaryText : tokens.primaryText)

                    Text(stop.etaLabel)
                        .font(.system(size: 11, weight: .semibold))
                        .monospacedDigit()
                        .foregroundStyle(
                            stop.state == .passed
                                ? tokens.tertiaryText
                                : tokens.punctualityForeground(stop.status)
                        )
                }
                .padding(.top, 9)
            }
            .padding(.horizontal, 16)
            .background(
                stop.isOrigin
                    ? tokens.tintSoft.opacity(0.65)
                    : Color.clear
            )
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private func timelineNode(stop: TripStop, lineColor: Color, tokens: IOSDesignTokens) -> some View {
        switch stop.state {
        case .passed:
            Image(systemName: "checkmark.circle.fill")
                .font(.system(size: 15))
                .foregroundStyle(tokens.tertiaryText)
        case .current:
            LivePulsingDotView(color: lineColor, size: 8)
        case .upcoming:
            if stop.isOrigin {
                Circle()
                    .fill(Color.white)
                    .frame(width: 14, height: 14)
                    .overlay(Circle().strokeBorder(tokens.tint, lineWidth: 3.5))
            } else {
                Circle()
                    .fill(tokens.isDark ? Color(hex: "#1C1C1E") : Color.white)
                    .frame(width: 11, height: 11)
                    .overlay(Circle().strokeBorder(lineColor, lineWidth: 2.5))
            }
        }
    }
}
