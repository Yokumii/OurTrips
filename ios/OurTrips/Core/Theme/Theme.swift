import SwiftUI
import UIKit

/// Warm editorial design system mirroring OurTrips Web (`design-system.css` & `global.css`)
/// paired with iOS 26 native Liquid Glass surfaces.
enum OTTheme {
    // Adaptive warm paper / warm charcoal tokens with clear dark-mode elevation hierarchy
    static let background = Color.adaptive(light: 0xFDFDFC, dark: 0x111110)
    static let surface = Color.adaptive(light: 0xFFFFFF, dark: 0x1A1A18)
    static let inlineFill = Color.adaptive(light: 0xF7F7F5, dark: 0x242422)
    static let bubbleFill = Color.adaptive(light: 0xF2F1EF, dark: 0x2B2B28)
    static let border = Color.adaptive(light: 0xE9E9E7, dark: 0x32322F)

    static let ink = Color.adaptive(light: 0x21201C, dark: 0xF2F2EF)
    static let inkSecondary = Color.adaptive(light: 0x63635E, dark: 0xB8B6B0)
    static let inkTertiary = Color.adaptive(light: 0x83827A, dark: 0x918F88)

    static let accent = Color.adaptive(light: 0x2563EB, dark: 0x3B82F6)

    // Adaptive semantic colors for readable text & tinted badges in both light and dark modes
    static let good = Color.adaptive(light: 0x15803D, dark: 0x4ADE80)
    static let warn = Color.adaptive(light: 0xD97706, dark: 0xFBBF24)
    static let danger = Color.adaptive(light: 0xDC2626, dark: 0xF87171)

    // High-contrast solid badge fills intended for white foreground glyphs (e.g. calendar holiday badges)
    static let goodFill = Color.adaptive(light: 0x15803D, dark: 0x16803C)
    static let warnFill = Color.adaptive(light: 0xD97706, dark: 0xB45309)

    static let yearPaletteHex: [String] = [
        "#3b82f6",
        "#8b5cf6",
        "#f59e0b",
        "#10b981",
        "#ef4444",
        "#06b6d4",
    ]

    static func hexForYear(_ year: Int, allYears: [Int]) -> String {
        let sorted = Array(Set(allYears)).sorted()
        let idx = sorted.firstIndex(of: year) ?? 0
        return yearPaletteHex[idx % yearPaletteHex.count]
    }

    static func colorForYear(_ year: Int, allYears: [Int]) -> Color {
        Color(hexString: hexForYear(year, allYears: allYears))
    }

    /// Unified trip accent color hex matching Web's `trip.color || yearColor(startYear)`.
    static func tripColorHex(for trip: TripDTO, allYears: [Int]) -> String {
        if let hex = trip.color?.trimmingCharacters(in: .whitespacesAndNewlines), !hex.isEmpty {
            return hex
        }
        return hexForYear(trip.startYear, allYears: allYears)
    }

    static func tripColor(for trip: TripDTO, allYears: [Int]) -> Color {
        Color(hexString: tripColorHex(for: trip, allYears: allYears))
    }

    /// Unified place pin accent color based on visit year (matching Web `MapStage` and the map year legend).
    static func placeYearColor(
        for placeId: String,
        moments: [MomentDTO],
        trips: [TripDTO],
        allYears: [Int],
        selectedYear: Int? = nil
    ) -> Color {
        let placeMoments = moments
            .filter { $0.placeId == placeId }
            .sorted { $0.occurredAt > $1.occurredAt }
        let momentYears = placeMoments.compactMap { Int($0.dateKey.prefix(4)) }

        if let selectedYear {
            if momentYears.contains(selectedYear) {
                return colorForYear(selectedYear, allYears: allYears)
            }
            if trips.contains(where: { t in
                guard t.placeIds.contains(placeId) else { return false }
                let sy = Int(t.startDate.prefix(4)) ?? 0
                let ey = Int(t.endDate.prefix(4)) ?? 0
                return sy <= selectedYear && ey >= selectedYear
            }) {
                return colorForYear(selectedYear, allYears: allYears)
            }
        }

        if let latestMomentYear = momentYears.first {
            return colorForYear(latestMomentYear, allYears: allYears)
        }
        if let tripYear = trips
            .filter({ $0.placeIds.contains(placeId) })
            .map(\.startYear)
            .filter({ $0 > 0 })
            .max() {
            return colorForYear(tripYear, allYears: allYears)
        }
        let fallbackYear = allYears.max() ?? Calendar.current.component(.year, from: Date())
        return colorForYear(fallbackYear, allYears: allYears)
    }

    static func colorForVerdict(_ verdict: CostVerdict) -> Color {
        switch verdict {
        case .good: good
        case .ok: warn
        case .bad: danger
        }
    }

    static func colorForPlaceKind(_ rawKind: String) -> Color {
        switch BuiltInPlaceKind(rawValue: rawKind) {
        case .restaurant: Color(hex: 0xEA580C)
        case .cafe: Color.adaptive(light: 0x92400E, dark: 0xB45309)
        case .hotel: Color(hex: 0x7C3AED)
        case .station, .airport: Color(hex: 0x2563EB)
        case .park: Color(hex: 0x15803D)
        case .museum: Color(hex: 0x0891B2)
        case .shop: Color(hex: 0xDB2777)
        case .city: Color(hex: 0x4F46E5)
        case .spot, .none: Color.adaptive(light: 0x21201C, dark: 0x3F3F3C)
        }
    }
}

extension Color {
    init(hex: UInt32, alpha: Double = 1.0) {
        let r = Double((hex >> 16) & 0xFF) / 255.0
        let g = Double((hex >> 8) & 0xFF) / 255.0
        let b = Double(hex & 0xFF) / 255.0
        self.init(.sRGB, red: r, green: g, blue: b, opacity: alpha)
    }

    init(hexString: String, fallback: Color = OTTheme.ink) {
        var cleaned = hexString.trimmingCharacters(in: .whitespacesAndNewlines)
        if cleaned.hasPrefix("#") {
            cleaned.removeFirst()
        }
        guard cleaned.count == 6, let value = UInt32(cleaned, radix: 16) else {
            self = fallback
            return
        }
        self.init(hex: value)
    }

    static func adaptive(light: UInt32, dark: UInt32) -> Color {
        Color(uiColor: UIColor { traits in
            let hex = traits.userInterfaceStyle == .dark ? dark : light
            let r = CGFloat((hex >> 16) & 0xFF) / 255.0
            let g = CGFloat((hex >> 8) & 0xFF) / 255.0
            let b = CGFloat(hex & 0xFF) / 255.0
            return UIColor(red: r, green: g, blue: b, alpha: 1.0)
        })
    }
}

// MARK: - Editorial Card & Badge Modifiers

struct OTCardStyle: ViewModifier {
    var padding: CGFloat = 14
    var cornerRadius: CGFloat = 18

    func body(content: Content) -> some View {
        content
            .padding(padding)
            .background(OTTheme.surface, in: RoundedRectangle(cornerRadius: cornerRadius, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: cornerRadius, style: .continuous)
                    .strokeBorder(OTTheme.border, lineWidth: 1)
            )
    }
}

extension View {
    func otCard(padding: CGFloat = 14, cornerRadius: CGFloat = 18) -> some View {
        modifier(OTCardStyle(padding: padding, cornerRadius: cornerRadius))
    }

    /// Applies adaptive warm-paper (light) / warm-charcoal (dark) backdrop to SwiftUI `Form`s
    /// so sheets harmonize seamlessly with the editorial main canvas in both appearances.
    func otEditorialForm() -> some View {
        self
            .scrollContentBackground(.hidden)
            .background(OTTheme.background.ignoresSafeArea())
    }

    /// Adaptive warm surface row fill for `Form` sections (pure white in light, elevated warm charcoal in dark).
    func otFormSurfaceRow() -> some View {
        self.listRowBackground(OTTheme.surface)
    }
}

/// Unified editorial primary button style mirroring OurTrips Web's `.btn-primary`:
/// - Light mode: warm ink (`#21201C`) fill with warm paper (`#FDFDFC`) label.
/// - Dark mode: warm ivory (`#F2F2EF`) fill with warm charcoal (`#111110`) label.
struct OTPrimaryButtonStyle: ButtonStyle {
    enum ShapeKind {
        case capsule
        case rounded(CGFloat)
    }

    var shape: ShapeKind = .rounded(14)
    var height: CGFloat? = 44
    var horizontalPadding: CGFloat = 16
    var fullWidth: Bool = false

    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .foregroundStyle(OTTheme.background)
            .padding(.horizontal, horizontalPadding)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(height: height)
            .background(backgroundView)
            .opacity(!isEnabled ? 0.42 : (configuration.isPressed ? 0.82 : 1.0))
            .scaleEffect(configuration.isPressed ? 0.985 : 1.0)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }

    @ViewBuilder
    private var backgroundView: some View {
        switch shape {
        case .capsule:
            Capsule().fill(OTTheme.ink)
        case .rounded(let radius):
            RoundedRectangle(cornerRadius: radius, style: .continuous).fill(OTTheme.ink)
        }
    }
}

/// Unified editorial secondary button style matching Web's `.btn`:
/// adaptive warm surface fill + hairline border + warm ink text in both light & dark modes.
struct OTSecondaryButtonStyle: ButtonStyle {
    enum ShapeKind {
        case capsule
        case rounded(CGFloat)
    }

    var shape: ShapeKind = .rounded(14)
    var height: CGFloat? = 44
    var horizontalPadding: CGFloat = 14
    var fullWidth: Bool = false

    @Environment(\.isEnabled) private var isEnabled

    func makeBody(configuration: Configuration) -> some View {
        configuration.label
            .lineLimit(1)
            .minimumScaleFactor(0.8)
            .foregroundStyle(OTTheme.ink)
            .padding(.horizontal, horizontalPadding)
            .frame(maxWidth: fullWidth ? .infinity : nil)
            .frame(height: height)
            .background(backgroundView)
            .opacity(!isEnabled ? 0.45 : (configuration.isPressed ? 0.76 : 1.0))
            .scaleEffect(configuration.isPressed ? 0.985 : 1.0)
            .animation(.easeOut(duration: 0.14), value: configuration.isPressed)
    }

    @ViewBuilder
    private var backgroundView: some View {
        switch shape {
        case .capsule:
            Capsule()
                .fill(OTTheme.surface)
                .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 1))
        case .rounded(let radius):
            RoundedRectangle(cornerRadius: radius, style: .continuous)
                .fill(OTTheme.surface)
                .overlay(
                    RoundedRectangle(cornerRadius: radius, style: .continuous)
                        .strokeBorder(OTTheme.border, lineWidth: 1)
                )
        }
    }
}

/// Reusable circular author avatar that automatically loads a cached QQ avatar when `email`
/// is a numeric QQ email (`<qq>@qq.com`), falling back cleanly to initial character + color fill.
struct AuthorAvatarView: View {
    let name: String
    let hexColor: String
    var email: String? = nil
    var size: CGFloat = 24
    var showBorder: Bool = true
    var preloadedImage: UIImage? = nil

    @State private var loadedImage: UIImage?

    var body: some View {
        let initial = String(name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1)).uppercased()
        let resolvedImage = preloadedImage ?? loadedImage ?? AvatarImageLoader.cachedImage(for: email)

        ZStack {
            if let resolvedImage {
                Image(uiImage: resolvedImage)
                    .resizable()
                    .scaledToFill()
                    .frame(width: size, height: size)
                    .clipShape(Circle())
            } else {
                Text(initial.isEmpty ? "?" : initial)
                    .font(.system(size: size * 0.46, weight: .bold, design: .rounded))
                    .foregroundStyle(.white)
                    .frame(width: size, height: size)
                    .background(Color(hexString: hexColor, fallback: OTTheme.ink), in: Circle())
            }
        }
        .frame(width: size, height: size)
        .overlay {
            if showBorder {
                Circle().strokeBorder(.white.opacity(0.65), lineWidth: 1)
            }
        }
        .task(id: email) {
            guard preloadedImage == nil else { return }
            if let cached = AvatarImageLoader.cachedImage(for: email) {
                loadedImage = cached
                return
            }
            loadedImage = await AvatarImageLoader.shared.load(email: email)
        }
    }
}

/// Unified year filter pill bar shared across Map, Trips, and Review tabs.
/// Keeps consistent height (30pt), padding, typography, and Liquid Glass capsule container
/// while preserving page-specific labels and optional year color dots.
struct YearFilterBar: View {
    let years: [Int]
    let selectedYear: Int?
    var allTitle: String = String(localized: "全部")
    var showYearDots: Bool = false
    var allowToggleOff: Bool = true
    let onSelect: (Int?) -> Void

    var body: some View {
        ScrollView(.horizontal, showsIndicators: false) {
            HStack(spacing: 4) {
                chip(title: allTitle, color: nil, isActive: selectedYear == nil) {
                    onSelect(nil)
                }
                ForEach(years, id: \.self) { yr in
                    let dotColor = showYearDots ? OTTheme.colorForYear(yr, allYears: years) : nil
                    let active = selectedYear == yr
                    chip(title: "\(yr)", color: dotColor, isActive: active) {
                        if allowToggleOff && active {
                            onSelect(nil)
                        } else {
                            onSelect(yr)
                        }
                    }
                }
            }
            .padding(4)
        }
        .glassEffect(.regular, in: .capsule)
    }

    private func chip(title: String, color: Color?, isActive: Bool, action: @escaping () -> Void) -> some View {
        Button(action: action) {
            HStack(spacing: 5) {
                if let color {
                    Circle()
                        .fill(color)
                        .frame(width: 7, height: 7)
                }
                Text(title)
                    .font(.caption.monospaced().weight(isActive ? .semibold : .medium))
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
            }
            .foregroundStyle(isActive ? OTTheme.background : OTTheme.inkSecondary)
            .padding(.horizontal, 12)
            .frame(height: 30)
            .background(isActive ? OTTheme.ink : .clear, in: Capsule())
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("yearFilter.\(title)")
    }
}

/// Unified overflow menu for Moment & Bill cards across Trips, Place Details, and Calendar.
/// Standardizes destructive action protection and provides a generous 44x36pt tap target.
struct RecordActionMenu: View {
    var editLabel: String = String(localized: "编辑记录")
    var deleteLabel: String = String(localized: "删除记录")
    var extraLabel: String? = nil
    var extraSystemImage: String? = nil
    var onExtra: (() -> Void)? = nil
    var onEdit: (() -> Void)? = nil
    var onDelete: (() -> Void)? = nil

    var body: some View {
        Menu {
            if let extraLabel, let extraSystemImage, let onExtra {
                Button {
                    onExtra()
                } label: {
                    Label(extraLabel, systemImage: extraSystemImage)
                }
            }
            if let onEdit {
                Button {
                    onEdit()
                } label: {
                    Label(editLabel, systemImage: "pencil")
                }
            }
            if let onDelete {
                Button(role: .destructive) {
                    onDelete()
                } label: {
                    Label(deleteLabel, systemImage: "trash")
                }
            }
        } label: {
            Image(systemName: "ellipsis")
                .font(.caption.weight(.semibold))
                .foregroundStyle(OTTheme.inkTertiary)
                .frame(minWidth: 44, minHeight: 36)
                .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .padding(.trailing, -10)
        .padding(.vertical, -6)
        .accessibilityLabel("更多操作")
        .accessibilityIdentifier("recordAction.menu")
    }
}

/// Unified loading / error-with-retry placeholder shown while a space snapshot is loading or failed.
struct SpaceLoadingPlaceholderView: View {
    let loadingMessage: String
    let errorMessage: String?
    let onRetry: () -> Void

    var body: some View {
        if let errorMessage {
            VStack(spacing: 14) {
                Image(systemName: "exclamationmark.triangle")
                    .font(.system(size: 32))
                    .foregroundStyle(OTTheme.warn)
                Text("空间数据加载失败")
                    .font(.headline)
                    .foregroundStyle(OTTheme.ink)
                Text(errorMessage)
                    .font(.footnote)
                    .foregroundStyle(OTTheme.inkSecondary)
                    .multilineTextAlignment(.center)
                    .padding(.horizontal, 28)
                Button("重试", action: onRetry)
                    .font(.subheadline.weight(.semibold))
                    .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 40, horizontalPadding: 24))
            }
            .padding(24)
        } else {
            VStack(spacing: 14) {
                BrandIconView(size: 52, style: .mark, animated: true, looping: true)
                Text(loadingMessage)
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(OTTheme.inkSecondary)
            }
            .padding(24)
        }
    }
}
