import SwiftUI
import Shared

struct StopScheduleView: View {
    @Environment(\.colorScheme) private var colorScheme

    let state: ScheduleUiState
    let onSelectServiceDay: (ServiceDay) -> Void
    let onSelectLineFilter: (String?) -> Void
    let onOpenTrip: (String, String) -> Void

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        let stopId = state.stop?.id ?? "SMN"

        ScrollViewReader { proxy in
            VStack(alignment: .leading, spacing: 10) {
                // Service day segmented selector + Jump to now
                HStack(spacing: 8) {
                    HStack(spacing: 2) {
                        ForEach(ServiceDay.allCases, id: \.self) { day in
                            let selected = day == state.serviceDay
                            Button {
                                onSelectServiceDay(day)
                            } label: {
                                Text(day.label)
                                    .font(.system(size: 12, weight: selected ? .semibold : .medium))
                                    .foregroundStyle(selected ? tokens.primaryText : tokens.secondaryText)
                                    .padding(.horizontal, 10)
                                    .padding(.vertical, 6)
                                    .background {
                                        if selected {
                                            Capsule()
                                                .fill(tokens.isDark ? Color.white.opacity(0.16) : Color.white)
                                                .shadow(color: Color.black.opacity(0.08), radius: 2, y: 1)
                                        }
                                    }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(2.5)
                    .background(
                        Capsule()
                            .fill(tokens.isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.06))
                    )

                    Spacer(minLength: 4)

                    if let schedule = state.daySchedule {
                        Button {
                            withAnimation(.easeInOut(duration: 0.35)) {
                                proxy.scrollTo("hour-\(schedule.currentHour)", anchor: .top)
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: "clock.arrow.circlepath")
                                    .font(.system(size: 11, weight: .semibold))
                                Text(schedule.currentClockText)
                                    .font(.system(size: 12, weight: .bold))
                                    .monospacedDigit()
                            }
                            .foregroundStyle(tokens.tint)
                            .padding(.horizontal, 10)
                            .padding(.vertical, 6)
                            .background(tokens.tintSoft, in: Capsule())
                        }
                        .buttonStyle(.plain)
                        .accessibilityLabel("Vai all'ora corrente \(schedule.currentClockText)")
                    }
                }

                // Line filter chips
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        scheduleFilterChip(
                            label: "Tutte",
                            dotColor: nil,
                            selected: state.selectedLineFilter == nil,
                            tokens: tokens
                        ) {
                            onSelectLineFilter(nil)
                        }

                        ForEach(state.availableLines, id: \.id) { line in
                            scheduleFilterChip(
                                label: "Linea \(line.id)",
                                dotColor: Color(hex: line.colorHex),
                                selected: state.selectedLineFilter == line.id,
                                tokens: tokens
                            ) {
                                onSelectLineFilter(line.id)
                            }
                        }
                    }
                }

                if let schedule = state.daySchedule {
                    // Compact summary line with subtle loading indicator during on-demand fetch
                    HStack(spacing: 6) {
                        if state.isLoadingSchedule {
                            ProgressView()
                                .controlSize(.mini)
                                .tint(tokens.tint)
                        }
                        if state.isLoadingSchedule && schedule.totalTrips == 0 {
                            Text("Caricamento orario completo…")
                                .font(.system(size: 12, weight: .medium))
                                .foregroundStyle(tokens.secondaryText)
                        } else {
                            Text("\(schedule.totalTrips) corse · prima \(schedule.firstTime) · ultima \(schedule.lastTime)")
                                .font(.system(size: 12, weight: .medium))
                                .monospacedDigit()
                                .foregroundStyle(tokens.secondaryText)
                        }
                    }

                    // Grouped by DayPeriod
                    let periods = DayPeriod.allCases
                    LazyVStack(alignment: .leading, spacing: 14) {
                        ForEach(periods, id: \.self) { period in
                            let periodHours = schedule.hours.filter { $0.period == period }
                            if !periodHours.isEmpty {
                                VStack(alignment: .leading, spacing: 0) {
                                    Text(period.label.uppercased())
                                        .font(.system(size: 11, weight: .bold))
                                        .tracking(0.6)
                                        .foregroundStyle(tokens.tertiaryText)
                                        .padding(.bottom, 6)

                                    ForEach(Array(periodHours.enumerated()), id: \.element.hour) { index, group in
                                        hourRow(group: group, stopId: stopId, tokens: tokens)
                                            .id("hour-\(group.hour)")

                                        if index < periodHours.count - 1 {
                                            HairlineDivider()
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func scheduleFilterChip(
        label: String,
        dotColor: Color?,
        selected: Bool,
        tokens: IOSDesignTokens,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                if let dotColor {
                    Circle()
                        .fill(selected ? Color.white : dotColor)
                        .frame(width: 7, height: 7)
                }
                Text(label)
                    .font(.system(size: 12, weight: selected ? .semibold : .medium))
                    .foregroundStyle(selected ? .white : tokens.primaryText)
            }
            .padding(.horizontal, 10)
            .padding(.vertical, 6)
            .background(
                Capsule()
                    .fill(selected ? tokens.tint : (tokens.isDark ? Color.white.opacity(0.09) : Color.black.opacity(0.05)))
            )
        }
        .buttonStyle(.plain)
    }

    @ViewBuilder
    private func hourRow(group: ScheduleHourGroup, stopId: String, tokens: IOSDesignTokens) -> some View {
        HStack(alignment: .top, spacing: 10) {
            VStack(alignment: .leading, spacing: 2) {
                Text(group.hourText)
                    .font(.system(size: 14, weight: group.isCurrentHour ? .bold : .semibold))
                    .monospacedDigit()
                    .foregroundStyle(group.isCurrentHour ? tokens.tint : tokens.primaryText)
                if group.isCurrentHour {
                    Text("ORA")
                        .font(.system(size: 9, weight: .bold))
                        .foregroundStyle(tokens.tint)
                }
            }
            .frame(width: 34, alignment: .leading)
            .padding(.top, 3)

            // Wrapped slots grid
            LazyVGrid(
                columns: [GridItem(.adaptive(minimum: 74, maximum: 112), spacing: 6, alignment: .leading)],
                alignment: .leading,
                spacing: 6
            ) {
                ForEach(Array(group.slots.enumerated()), id: \.offset) { _, slot in
                    slotButton(slot: slot, stopId: stopId, tokens: tokens)
                }
            }
        }
        .padding(.vertical, 8)
        .padding(.horizontal, 6)
        .background(
            group.isCurrentHour
                ? RoundedRectangle(cornerRadius: 12, style: .continuous).fill(tokens.tintSoft)
                : RoundedRectangle(cornerRadius: 12, style: .continuous).fill(Color.clear)
        )
        .opacity(group.isPastHour ? 0.45 : 1.0)
    }

    @ViewBuilder
    private func slotButton(slot: ScheduleSlot, stopId: String, tokens: IOSDesignTokens) -> some View {
        Button {
            onOpenTrip(slot.lineId, stopId)
        } label: {
            HStack(spacing: 4) {
                if state.selectedLineFilter == nil {
                    Text(slot.lineId)
                        .font(.system(size: 10, weight: .bold, design: .rounded))
                        .foregroundStyle(.white)
                        .padding(.horizontal, 4)
                        .padding(.vertical, 1.5)
                        .background(Color(hex: slot.colorHex), in: RoundedRectangle(cornerRadius: 4, style: .continuous))
                }

                Text(slot.timeText)
                    .font(.system(size: 12, weight: slot.isNext ? .bold : .semibold))
                    .monospacedDigit()
                    .foregroundStyle(slot.isNext ? tokens.tint : tokens.primaryText)

                if slot.isLiveWindow {
                    let shortTag = slot.delayMinutes == 0 ? "OK" : PunctualityFormatter.shared.shortLabel(delayMinutes: slot.delayMinutes)
                    Text(shortTag)
                        .font(.system(size: 9, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(tokens.punctualityForeground(slot.status))
                }
            }
            .padding(.horizontal, 7)
            .padding(.vertical, 5)
            .background(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .fill(
                        slot.isNext
                            ? tokens.tintSoft
                            : (tokens.isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.045))
                    )
            )
            .overlay(
                RoundedRectangle(cornerRadius: 8, style: .continuous)
                    .strokeBorder(slot.isNext ? tokens.tint.opacity(0.55) : Color.clear, lineWidth: 1)
            )
        }
        .buttonStyle(.plain)
        .opacity(slot.isPast ? 0.45 : 1.0)
        .accessibilityLabel("Linea \(slot.lineId) alle \(slot.timeText)")
    }
}
