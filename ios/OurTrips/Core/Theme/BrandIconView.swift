import SwiftUI

/// Native vector rendering of the OurTrips "Orbit" brand mark:
/// twin broken orbital arcs forming an "O", bridged by an emerald-to-cobalt
/// journey S-curve connecting two companion waypoints.
///
/// Animation modes:
/// - `animated: true, looping: false`: Editorial entrance — arcs & waypoints bloom,
///   journey S-curve draws smoothly across, and the twin-star orbit completes one
///   graceful 360° turn settling into its canonical AppIcon orientation.
/// - `animated: true, looping: true`: Continues seamlessly into a calm, rhythmic
///   orbital-turn & route-trace cycle ideal for splash & space-sync loading states.
struct BrandIconView: View {
    enum Style {
        /// Full-bleed dark editorial squircle matching `AppIcon.png`
        case badge
        /// Standalone full-color Orbit mark (no background container)
        case mark
        /// Single-color adaptive glyph inheriting `foregroundStyle`
        case monochrome
    }

    var size: CGFloat = 40
    var style: Style = .badge
    var animated: Bool = false
    var looping: Bool = false

    @Environment(\.accessibilityReduceMotion) private var reduceMotion

    @State private var orbitDegrees: Double = 0
    @State private var arcTrimEnd: CGFloat = 1
    @State private var routeTrimStart: CGFloat = 0
    @State private var routeTrimEnd: CGFloat = 1
    @State private var nodeScale: CGFloat = 1

    private var cornerRadius: CGFloat {
        size * 0.225
    }

    var body: some View {
        ZStack {
            if style == .badge {
                badgeBackground
            }

            orbitMarkLayer
                .rotationEffect(.degrees(orbitDegrees))
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: style == .badge ? cornerRadius : 0, style: .continuous))
        .overlay {
            if style == .badge {
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(.white.opacity(0.11), lineWidth: max(0.75, size * 0.012))
            }
        }
        .task(id: "\(animated)-\(looping)-\(reduceMotion)") {
            guard animated && !reduceMotion else {
                orbitDegrees = 0
                arcTrimEnd = 1
                routeTrimStart = 0
                routeTrimEnd = 1
                nodeScale = 1
                return
            }

            // Phase 1: Outer arcs & companion nodes appear cleanly
            orbitDegrees = -45
            arcTrimEnd = 0
            routeTrimStart = 0
            routeTrimEnd = 0
            nodeScale = 0.55

            withAnimation(.easeOut(duration: 0.34)) {
                arcTrimEnd = 1
            }
            withAnimation(.spring(response: 0.44, dampingFraction: 0.72)) {
                nodeScale = 1.0
            }

            // Phase 2: Journey S-curve sweeps smoothly across connecting the two waypoints
            try? await Task.sleep(for: .milliseconds(140))
            guard !Task.isCancelled else { return }

            withAnimation(.easeInOut(duration: 0.44)) {
                routeTrimEnd = 1
            }

            // Phase 3: Signature graceful orbital turn settling at canonical 0° (full +405° -> 360° visually)
            try? await Task.sleep(for: .milliseconds(220))
            guard !Task.isCancelled else { return }

            withAnimation(.timingCurve(0.22, 1.0, 0.36, 1.0, duration: 0.72)) {
                orbitDegrees = 360
            }

            // Subtle anchor pulse upon settling
            try? await Task.sleep(for: .milliseconds(560))
            guard !Task.isCancelled else { return }

            withAnimation(.spring(response: 0.32, dampingFraction: 0.58)) {
                nodeScale = 1.08
            }
            try? await Task.sleep(for: .milliseconds(180))
            guard !Task.isCancelled else { return }

            withAnimation(.easeOut(duration: 0.24)) {
                nodeScale = 1.0
            }

            guard looping else { return }

            // Phase 4: Calm rhythmic orbital-turn + route-retrace loop while syncing
            try? await Task.sleep(for: .milliseconds(520))

            while !Task.isCancelled {
                withAnimation(.timingCurve(0.65, 0.0, 0.35, 1.0, duration: 1.05)) {
                    orbitDegrees += 360
                    routeTrimStart = 0.85
                }
                try? await Task.sleep(for: .milliseconds(460))
                guard !Task.isCancelled else { break }

                routeTrimStart = 0
                routeTrimEnd = 0
                withAnimation(.easeOut(duration: 0.62)) {
                    routeTrimEnd = 1
                }
                withAnimation(.spring(response: 0.38, dampingFraction: 0.62)) {
                    nodeScale = 1.08
                }
                try? await Task.sleep(for: .milliseconds(240))
                guard !Task.isCancelled else { break }

                withAnimation(.easeOut(duration: 0.26)) {
                    nodeScale = 1.0
                }
                try? await Task.sleep(for: .milliseconds(780))
            }
        }
        .accessibilityHidden(true)
    }

    @ViewBuilder
    private var badgeBackground: some View {
        ZStack {
            LinearGradient(
                colors: [Color(hex: 0x2A2824), Color(hex: 0x161513)],
                startPoint: .topLeading,
                endPoint: .bottomTrailing
            )
            RadialGradient(
                colors: [Color(hex: 0x3B82F6, alpha: 0.26), .clear],
                center: UnitPoint(x: 0.80, y: 0.22),
                startRadius: 0,
                endRadius: size * 0.62
            )
            RadialGradient(
                colors: [Color(hex: 0x10B981, alpha: 0.22), .clear],
                center: UnitPoint(x: 0.22, y: 0.82),
                startRadius: 0,
                endRadius: size * 0.60
            )
        }
    }

    @ViewBuilder
    private var orbitMarkLayer: some View {
        let s = size / 128.0
        let isMono = style == .monochrome
        let showGuide = !isMono && size >= 24
        let arcStrokeWidth = (isMono ? 10.6 : 9.6) * s
        let routeStrokeWidth = (isMono ? 8.8 : 8.2) * s

        ZStack {
            // Subtle dashed meridian guide circle
            if showGuide {
                Circle()
                    .stroke(
                        style == .badge ? Color(hex: 0xF6F5F0).opacity(0.14) : OTTheme.ink.opacity(0.14),
                        style: StrokeStyle(lineWidth: 2.0 * s, dash: [3.2 * s, 5.2 * s])
                    )
                    .frame(width: 68 * s, height: 68 * s)
            }

            // Twin broken orbital arcs forming "O"
            Group {
                OrbitArcShape(startDegrees: 168, endDegrees: 282)
                    .trim(from: 0, to: arcTrimEnd)
                    .stroke(style: StrokeStyle(lineWidth: arcStrokeWidth, lineCap: .round))
                OrbitArcShape(startDegrees: -12, endDegrees: 102)
                    .trim(from: 0, to: arcTrimEnd)
                    .stroke(style: StrokeStyle(lineWidth: arcStrokeWidth, lineCap: .round))
            }
            .foregroundStyle(arcForeground)

            // Sweeping shared journey S-curve
            OrbitRouteCurveShape()
                .trim(from: routeTrimStart, to: routeTrimEnd)
                .stroke(
                    routeStrokeStyle,
                    style: StrokeStyle(lineWidth: routeStrokeWidth, lineCap: .round)
                )

            // Origin companion waypoint (bottom-left: 40, 88)
            waypointNode(
                at: CGPoint(x: 40 * s, y: 88 * s),
                outerDiameter: (isMono ? 21.0 : 21.2) * s,
                innerDiameter: 8.0 * s,
                fill: isMono ? nil : Color(hex: 0x10B981)
            )

            // Destination companion waypoint (top-right: 88, 40)
            waypointNode(
                at: CGPoint(x: 88 * s, y: 40 * s),
                outerDiameter: (isMono ? 22.4 : 23.2) * s,
                innerDiameter: 8.8 * s,
                fill: isMono ? nil : Color(hex: 0x3B82F6)
            )
        }
    }

    private var arcForeground: AnyShapeStyle {
        switch style {
        case .badge:
            AnyShapeStyle(Color(hex: 0xF6F5F0).opacity(0.96))
        case .mark:
            AnyShapeStyle(OTTheme.ink.opacity(0.92))
        case .monochrome:
            AnyShapeStyle(.foreground)
        }
    }

    private var routeStrokeStyle: AnyShapeStyle {
        if style == .monochrome {
            return AnyShapeStyle(.foreground)
        }
        return AnyShapeStyle(
            LinearGradient(
                colors: [Color(hex: 0x10B981), Color(hex: 0x38BDF8), Color(hex: 0x3B82F6)],
                startPoint: UnitPoint(x: 40.0 / 128.0, y: 88.0 / 128.0),
                endPoint: UnitPoint(x: 88.0 / 128.0, y: 40.0 / 128.0)
            )
        )
    }

    @ViewBuilder
    private func waypointNode(
        at position: CGPoint,
        outerDiameter: CGFloat,
        innerDiameter: CGFloat,
        fill: Color?
    ) -> some View {
        ZStack {
            if let fill {
                Circle()
                    .fill(fill)
                    .frame(width: outerDiameter, height: outerDiameter)
                Circle()
                    .fill(style == .badge ? Color(hex: 0x1A1916) : OTTheme.background)
                    .frame(width: innerDiameter, height: innerDiameter)
            } else {
                Circle()
                    .fill(.foreground)
                    .frame(width: outerDiameter, height: outerDiameter)
            }
        }
        .scaleEffect(nodeScale)
        .position(position)
    }
}

private struct OrbitArcShape: Shape {
    let startDegrees: Double
    let endDegrees: Double

    func path(in rect: CGRect) -> Path {
        let scale = min(rect.width, rect.height) / 128.0
        let center = CGPoint(x: rect.midX, y: rect.midY)
        var p = Path()
        p.addArc(
            center: center,
            radius: 34.0 * scale,
            startAngle: .degrees(startDegrees),
            endAngle: .degrees(endDegrees),
            clockwise: false
        )
        return p
    }
}

private struct OrbitRouteCurveShape: Shape {
    func path(in rect: CGRect) -> Path {
        let sx = rect.width / 128.0
        let sy = rect.height / 128.0
        var p = Path()
        p.move(to: CGPoint(x: 40 * sx, y: 88 * sy))
        p.addCurve(
            to: CGPoint(x: 88 * sx, y: 40 * sy),
            control1: CGPoint(x: 44 * sx, y: 55 * sy),
            control2: CGPoint(x: 84 * sx, y: 73 * sy)
        )
        return p
    }
}
