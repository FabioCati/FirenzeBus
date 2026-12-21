import SwiftUI
import Shared

// MARK: - Color Hex Helper
extension Color {
    init(hex: String) {
        let cleaned = hex.trimmingCharacters(in: CharacterSet.alphanumerics.inverted)
        var int: UInt64 = 0
        Scanner(string: cleaned).scanHexInt64(&int)
        let r, g, b: Double
        if cleaned.count == 6 {
            r = Double((int >> 16) & 0xFF) / 255.0
            g = Double((int >> 8) & 0xFF) / 255.0
            b = Double(int & 0xFF) / 255.0
        } else {
            r = 0.04; g = 0.35; b = 0.79
        }
        self.init(.sRGB, red: r, green: g, blue: b, opacity: 1.0)
    }
}

// MARK: - Apple HIG & Liquid Glass Tokens
struct IOSDesignTokens {
    let colorScheme: ColorScheme

    var isDark: Bool { colorScheme == .dark }

    var groupedBackground: Color {
        isDark ? Color(hex: "#000000") : Color(hex: "#F2F2F7")
    }

    var listBackground: Color {
        isDark ? Color(red: 28/255, green: 28/255, blue: 30/255, opacity: 0.94)
               : Color(red: 1.0, green: 1.0, blue: 1.0, opacity: 0.92)
    }

    var glassFill: Color {
        isDark ? Color(red: 24/255, green: 28/255, blue: 36/255, opacity: 0.64)
               : Color(red: 1.0, green: 1.0, blue: 1.0, opacity: 0.62)
    }

    var glassStrongFill: Color {
        isDark ? Color(red: 24/255, green: 28/255, blue: 36/255, opacity: 0.80)
               : Color(red: 1.0, green: 1.0, blue: 1.0, opacity: 0.78)
    }

    var glassSpecularTop: Color {
        isDark ? Color.white.opacity(0.24) : Color.white.opacity(0.92)
    }

    var glassSpecularBottom: Color {
        isDark ? Color.white.opacity(0.06) : Color.white.opacity(0.32)
    }

    var hairline: Color {
        isDark ? Color.white.opacity(0.13) : Color(red: 60/255, green: 60/255, blue: 67/255, opacity: 0.14)
    }

    var tint: Color {
        isDark ? Color(hex: "#66AAFF") : Color(hex: "#0A58CA")
    }

    var tintSoft: Color {
        isDark ? Color(hex: "#66AAFF").opacity(0.18) : Color(hex: "#0A58CA").opacity(0.12)
    }

    var primaryText: Color {
        isDark ? Color(hex: "#F5F7FA") : Color(hex: "#14181F")
    }

    var secondaryText: Color {
        isDark ? Color(hex: "#A2AEBD") : Color(hex: "#526071")
    }

    var tertiaryText: Color {
        isDark ? Color(hex: "#788596") : Color(hex: "#7B8794")
    }

    var shadowColor: Color {
        isDark ? Color.black.opacity(0.55) : Color.black.opacity(0.12)
    }

    // Semantic Punctuality
    func punctualityForeground(_ status: PunctualityStatus) -> Color {
        switch status {
        case .onTime: return isDark ? Color(hex: "#7BE298") : Color(hex: "#146C2E")
        case .slightDelay: return isDark ? Color(hex: "#FFCA78") : Color(hex: "#8C4F00")
        case .heavyDelay: return isDark ? Color(hex: "#FFAAA5") : Color(hex: "#B3261E")
        }
    }

    func punctualityBackground(_ status: PunctualityStatus) -> Color {
        switch status {
        case .onTime: return isDark ? Color(hex: "#0F301A") : Color(hex: "#E0F5E6")
        case .slightDelay: return isDark ? Color(hex: "#3D2405") : Color(hex: "#FEEFD1")
        case .heavyDelay: return isDark ? Color(hex: "#451414") : Color(hex: "#FCE5E3")
        }
    }

    func punctualityDot(_ status: PunctualityStatus) -> Color {
        switch status {
        case .onTime: return isDark ? Color(hex: "#38C166") : Color(hex: "#1A8A3B")
        case .slightDelay: return isDark ? Color(hex: "#F29D38") : Color(hex: "#C97200")
        case .heavyDelay: return isDark ? Color(hex: "#EF5350") : Color(hex: "#C5221F")
        }
    }

    func punctualitySymbol(_ status: PunctualityStatus) -> String {
        switch status {
        case .onTime: return "checkmark.circle.fill"
        case .slightDelay: return "clock.fill"
        case .heavyDelay: return "exclamationmark.triangle.fill"
        }
    }
}

// MARK: - Liquid Glass Surface Modifier
enum LiquidGlassStrength {
    case regular
    case strong
}

struct LiquidGlassSurfaceModifier<S: InsettableShape>: ViewModifier {
    @Environment(\.colorScheme) private var colorScheme
    let shape: S
    let strength: LiquidGlassStrength
    let shadowRadius: CGFloat

    func body(content: Content) -> some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        #if compiler(>=6.2)
        if #available(iOS 26.0, *) {
            content
                .background(
                    shape.fill(strength == .strong ? tokens.glassStrongFill.opacity(0.45) : tokens.glassFill.opacity(0.32))
                )
                .glassEffect(.regular, in: shape)
                .shadow(color: tokens.shadowColor, radius: shadowRadius, x: 0, y: shadowRadius * 0.45)
        } else {
            fallbackGlass(content: content, tokens: tokens)
        }
        #else
        fallbackGlass(content: content, tokens: tokens)
        #endif
    }

    @ViewBuilder
    private func fallbackGlass(content: Content, tokens: IOSDesignTokens) -> some View {
        let material: Material = strength == .strong ? .regularMaterial : .ultraThinMaterial
        let tintFill = strength == .strong ? tokens.glassStrongFill : tokens.glassFill
        content
            .background {
                ZStack {
                    shape.fill(material)
                    shape.fill(tintFill)
                }
            }
            .clipShape(shape)
            .overlay {
                shape.strokeBorder(
                    LinearGradient(
                        colors: [tokens.glassSpecularTop, tokens.glassSpecularBottom],
                        startPoint: .topLeading,
                        endPoint: .bottomTrailing
                    ),
                    lineWidth: 0.75
                )
            }
            .shadow(color: tokens.shadowColor, radius: shadowRadius, x: 0, y: shadowRadius * 0.45)
    }
}

extension View {
    func liquidGlass<S: InsettableShape>(
        in shape: S,
        strength: LiquidGlassStrength = .regular,
        shadowRadius: CGFloat = 14
    ) -> some View {
        modifier(LiquidGlassSurfaceModifier(shape: shape, strength: strength, shadowRadius: shadowRadius))
    }
}

// MARK: - Reusable Apple HIG Transit Components

struct HairlineDivider: View {
    @Environment(\.colorScheme) private var colorScheme
    var leadingInset: CGFloat = 0

    var body: some View {
        Rectangle()
            .fill(IOSDesignTokens(colorScheme: colorScheme).hairline)
            .frame(height: 0.5)
            .padding(.leading, leadingInset)
    }
}

struct LineBadgeView: View {
    let lineId: String
    let colorHex: String
    var compact: Bool = false

    var body: some View {
        Text(lineId)
            .font(.system(size: compact ? 12 : 14, weight: .bold, design: .rounded))
            .monospacedDigit()
            .foregroundStyle(.white)
            .frame(minWidth: compact ? 28 : 36, minHeight: compact ? 24 : 30)
            .padding(.horizontal, compact ? 5 : 6)
            .background(Color(hex: colorHex), in: RoundedRectangle(cornerRadius: compact ? 7 : 9, style: .continuous))
            .accessibilityLabel("Linea \(lineId)")
    }
}

struct PunctualityInlineView: View {
    @Environment(\.colorScheme) private var colorScheme
    let status: PunctualityStatus
    let text: String
    var fontSize: CGFloat = 12

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        let fg = tokens.punctualityForeground(status)
        HStack(spacing: 4) {
            Image(systemName: tokens.punctualitySymbol(status))
                .font(.system(size: fontSize - 1, weight: .semibold))
                .foregroundStyle(fg)
            Text(text)
                .font(.system(size: fontSize, weight: .semibold))
                .monospacedDigit()
                .foregroundStyle(fg)
                .lineLimit(1)
        }
    }
}

struct PunctualityPillView: View {
    @Environment(\.colorScheme) private var colorScheme
    let status: PunctualityStatus
    let text: String

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        let fg = tokens.punctualityForeground(status)
        let bg = tokens.punctualityBackground(status)
        HStack(spacing: 4) {
            Image(systemName: tokens.punctualitySymbol(status))
                .font(.system(size: 11, weight: .semibold))
            Text(text)
                .font(.system(size: 12, weight: .semibold))
                .monospacedDigit()
                .lineLimit(1)
        }
        .foregroundStyle(fg)
        .padding(.horizontal, 9)
        .padding(.vertical, 4)
        .background(bg, in: Capsule())
    }
}

struct LivePulsingDotView: View {
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    let color: Color
    var size: CGFloat = 7
    @State private var pulse = false

    var body: some View {
        ZStack {
            if !reduceMotion {
                Circle()
                    .fill(color.opacity(0.32))
                    .frame(width: size * 2.1, height: size * 2.1)
                    .scaleEffect(pulse ? 1.25 : 0.7)
                    .opacity(pulse ? 0.0 : 0.75)
                    .animation(.easeOut(duration: 1.6).repeatForever(autoreverses: false), value: pulse)
            }
            Circle()
                .fill(color)
                .frame(width: size, height: size)
        }
        .frame(width: size * 2.1, height: size * 2.1)
        .onAppear { pulse = true }
    }
}

struct StopModeSegmentedControl: View {
    @Environment(\.colorScheme) private var colorScheme
    let selectedTab: StopSheetTab
    let onSelect: (StopSheetTab) -> Void

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        HStack(spacing: 3) {
            ForEach(StopSheetTab.allCases, id: \.self) { tab in
                let isSelected = tab == selectedTab
                Button {
                    withAnimation(.snappy(duration: 0.22)) {
                        onSelect(tab)
                    }
                } label: {
                    Text(tab.label)
                        .font(.system(size: 13, weight: isSelected ? .semibold : .medium))
                        .foregroundStyle(isSelected ? tokens.primaryText : tokens.secondaryText)
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 7)
                        .background {
                            if isSelected {
                                Capsule()
                                    .fill(tokens.isDark ? Color.white.opacity(0.16) : Color.white.opacity(0.95))
                                    .shadow(color: Color.black.opacity(tokens.isDark ? 0.28 : 0.08), radius: 3, y: 1)
                            }
                        }
                }
                .buttonStyle(.plain)
                .accessibilityAddTraits(isSelected ? .isSelected : [])
            }
        }
        .padding(3)
        .background(
            Capsule()
                .fill(tokens.isDark ? Color.white.opacity(0.08) : Color.black.opacity(0.06))
        )
    }
}

struct ArrivalRowView: View {
    @Environment(\.colorScheme) private var colorScheme
    let arrival: Arrival
    let onTap: () -> Void

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        Button(action: onTap) {
            HStack(spacing: 12) {
                LineBadgeView(lineId: arrival.lineId, colorHex: arrival.colorHex)

                VStack(alignment: .leading, spacing: 3) {
                    Text(arrival.destination)
                        .font(.system(size: 15, weight: .semibold))
                        .foregroundStyle(tokens.primaryText)
                        .lineLimit(1)

                    HStack(spacing: 5) {
                        Text("Prog. \(arrival.scheduledTimeText)")
                            .font(.system(size: 12, weight: .regular))
                            .monospacedDigit()
                            .foregroundStyle(tokens.secondaryText)
                        Text("·")
                            .foregroundStyle(tokens.tertiaryText)
                        PunctualityInlineView(
                            status: arrival.status,
                            text: arrival.deltaFullText,
                            fontSize: 12
                        )
                    }
                }

                Spacer(minLength: 4)

                VStack(alignment: .trailing, spacing: 2) {
                    Text(arrival.etaShortText)
                        .font(.system(size: 17, weight: .bold))
                        .monospacedDigit()
                        .foregroundStyle(
                            arrival.status == .heavyDelay
                                ? tokens.punctualityForeground(.heavyDelay)
                                : tokens.primaryText
                        )
                    Text("stima \(arrival.estimatedTimeText)")
                        .font(.system(size: 11, weight: .medium))
                        .monospacedDigit()
                        .foregroundStyle(tokens.secondaryText)
                }

                Image(systemName: "chevron.right")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(tokens.tertiaryText)
            }
            .padding(.vertical, 10)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityLabel(
            "Linea \(arrival.lineId) per \(arrival.destination), arrivo tra \(arrival.etaShortText), programmato \(arrival.scheduledTimeText), stimato \(arrival.estimatedTimeText), \(arrival.deltaFullText)"
        )
    }
}

struct BusQuickToastView: View {
    @Environment(\.colorScheme) private var colorScheme
    let bus: LiveBus
    let line: TransitLine
    let onOpenTrip: () -> Void
    let onDismiss: () -> Void

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        HStack(spacing: 10) {
            LineBadgeView(lineId: line.id, colorHex: line.colorHex, compact: false)

            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Text("Dir. \(line.destination)")
                        .font(.system(size: 14, weight: .semibold))
                        .foregroundStyle(tokens.primaryText)
                        .lineLimit(1)
                }
                HStack(spacing: 6) {
                    Text("Prossima: \(bus.nextStopName)")
                        .font(.system(size: 12))
                        .foregroundStyle(tokens.secondaryText)
                        .lineLimit(1)
                    PunctualityInlineView(
                        status: bus.status,
                        text: PunctualityFormatter.shared.shortLabel(delayMinutes: bus.delayMinutes),
                        fontSize: 12
                    )
                    if bus.isEstimatedPosition {
                        Text("· stimata")
                            .font(.system(size: 11, weight: .medium))
                            .foregroundStyle(tokens.secondaryText)
                            .lineLimit(1)
                    }
                }
            }

            Spacer(minLength: 4)

            Button(action: onOpenTrip) {
                Text("Corsa")
                    .font(.system(size: 12, weight: .semibold))
                    .foregroundStyle(.white)
                    .padding(.horizontal, 11)
                    .padding(.vertical, 7)
                    .background(tokens.tint, in: Capsule())
            }
            .buttonStyle(.plain)

            Button(action: onDismiss) {
                Image(systemName: "xmark")
                    .font(.system(size: 11, weight: .bold))
                    .foregroundStyle(tokens.secondaryText)
                    .frame(width: 28, height: 28)
                    .background(tokens.isDark ? Color.white.opacity(0.1) : Color.black.opacity(0.06), in: Circle())
            }
            .buttonStyle(.plain)
            .accessibilityLabel("Chiudi anteprima bus")
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 10)
        .liquidGlass(in: RoundedRectangle(cornerRadius: 20, style: .continuous), strength: .strong, shadowRadius: 12)
    }
}

struct LineMiniRouteCanvas: View {
    @Environment(\.colorScheme) private var colorScheme
    let line: TransitLine
    let stops: [Stop]
    let activeBus: LiveBus?

    var body: some View {
        let tokens = IOSDesignTokens(colorScheme: colorScheme)
        Canvas { context, size in
            let scaleX = size.width / 420.0
            let scaleY = size.height / 500.0
            let mapPt: (GeoPoint) -> CGPoint = { pt in
                CGPoint(x: CGFloat(pt.mapX) * scaleX, y: CGFloat(pt.mapY) * scaleY)
            }

            // Arno river ribbon
            var arno = Path()
            arno.move(to: CGPoint(x: 0, y: 318 * scaleY))
            arno.addCurve(
                to: CGPoint(x: size.width, y: 312 * scaleY),
                control1: CGPoint(x: size.width * 0.34, y: 334 * scaleY),
                control2: CGPoint(x: size.width * 0.68, y: 294 * scaleY)
            )
            context.stroke(
                arno,
                with: .color(tokens.isDark ? Color(hex: "#19344E") : Color(hex: "#BFDDF6")),
                style: StrokeStyle(lineWidth: 16, lineCap: .round)
            )

            // Route polyline
            if line.routePoints.count >= 2 {
                var path = Path()
                path.move(to: mapPt(line.routePoints[0]))
                for point in line.routePoints.dropFirst() {
                    path.addLine(to: mapPt(point))
                }
                context.stroke(
                    path,
                    with: .color(tokens.isDark ? Color.black.opacity(0.6) : Color.white.opacity(0.85)),
                    style: StrokeStyle(lineWidth: 8, lineCap: .round, lineJoin: .round)
                )
                context.stroke(
                    path,
                    with: .color(Color(hex: line.colorHex)),
                    style: StrokeStyle(lineWidth: 4.5, lineCap: .round, lineJoin: .round)
                )
            }

            // Stops
            for stop in stops {
                let p = mapPt(stop.location)
                let rect = CGRect(x: p.x - 5.5, y: p.y - 5.5, width: 11, height: 11)
                context.fill(Path(ellipseIn: rect), with: .color(.white))
                context.stroke(Path(ellipseIn: rect), with: .color(Color(hex: line.colorHex)), lineWidth: 2.5)
            }

            // Active live bus dot
            if let bus = activeBus {
                let p = mapPt(bus.position)
                let halo = CGRect(x: p.x - 10, y: p.y - 10, width: 20, height: 20)
                context.fill(Path(ellipseIn: halo), with: .color(Color(hex: line.colorHex).opacity(0.28)))
                let dot = CGRect(x: p.x - 6, y: p.y - 6, width: 12, height: 12)
                context.fill(Path(ellipseIn: dot), with: .color(Color(hex: line.colorHex)))
                context.stroke(Path(ellipseIn: dot), with: .color(.white), lineWidth: 2)
            }
        }
        .frame(height: 150)
        .background(
            tokens.isDark ? Color(hex: "#161B23") : Color(hex: "#EFECE4"),
            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
        )
        .overlay(
            RoundedRectangle(cornerRadius: 16, style: .continuous)
                .strokeBorder(tokens.hairline, lineWidth: 0.5)
        )
    }
}
