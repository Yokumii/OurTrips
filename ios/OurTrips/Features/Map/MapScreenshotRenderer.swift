import SwiftUI
import UIKit

/// Composes a shareable editorial travel map card mirroring OurTrips Web's `screenshot.ts`:
/// Space title & year/places/moments/trips/driving stats header, captured map image,
/// year color legend strip, and Mapbox / OurTrips attribution footer.
enum MapScreenshotRenderer {
    struct Metadata {
        let spaceName: String
        let selectedYear: Int?
        let availableYears: [Int]
        let placesCount: Int
        let momentsCount: Int
        let tripsCount: Int
        let drivingKm: Int
        let showFog: Bool
        let fogProvincesCount: Int
        let fogCitiesCount: Int
        let isMapbox: Bool
        let isDark: Bool
    }

    @MainActor
    static func composeCard(mapImage: UIImage, metadata: Metadata) -> UIImage? {
        let cardView = MapScreenshotCardView(mapImage: mapImage, metadata: metadata)
        let renderer = ImageRenderer(content: cardView)
        renderer.scale = 3.0
        renderer.isOpaque = true
        return renderer.uiImage
    }
}

private struct MapScreenshotCardView: View {
    let mapImage: UIImage
    let metadata: MapScreenshotRenderer.Metadata

    private var paperBg: Color { metadata.isDark ? Color(hex: 0x111110) : Color(hex: 0xFDFDFC) }
    private var borderColor: Color { metadata.isDark ? Color(hex: 0x32322F) : Color(hex: 0xE9E9E7) }
    private var ink: Color { metadata.isDark ? Color(hex: 0xF2F2EF) : Color(hex: 0x21201C) }
    private var inkMuted: Color { metadata.isDark ? Color(hex: 0x918F88) : Color(hex: 0x63635E) }

    private var statsText: String {
        var parts: [String] = []
        if let yr = metadata.selectedYear {
            parts.append("\(yr)")
        } else if let first = metadata.availableYears.min(), let last = metadata.availableYears.max() {
            parts.append(first == last ? "\(first)" : "\(first)–\(last)")
        }
        parts.append(String(localized: "\(metadata.placesCount) 个地点"))
        parts.append(String(localized: "\(metadata.momentsCount) 条记录"))
        if metadata.tripsCount > 0 {
            parts.append(String(localized: "\(metadata.tripsCount) 段旅程"))
        }
        if metadata.drivingKm > 0 {
            parts.append(String(localized: "\(metadata.drivingKm.formatted()) 公里自驾"))
        }
        if metadata.showFog && metadata.fogCitiesCount > 0 {
            parts.append(String(localized: "已点亮 \(metadata.fogProvincesCount) 省 · \(metadata.fogCitiesCount) 城"))
        }
        return parts.joined(separator: " · ")
    }

    var body: some View {
        let aspect = max(0.55, min(1.5, mapImage.size.width / max(1, mapImage.size.height)))
        let cardWidth: CGFloat = 420
        let imageWidth = cardWidth - 32
        let imageHeight = min(560, imageWidth / aspect)

        VStack(alignment: .leading, spacing: 12) {
            VStack(alignment: .leading, spacing: 4) {
                Text(String(localized: "\(metadata.spaceName) · 旅行足迹"))
                    .font(.system(size: 18, weight: .semibold))
                    .foregroundStyle(ink)
                Text(statsText)
                    .font(.system(size: 11, weight: .medium, design: .monospaced))
                    .foregroundStyle(inkMuted)
                    .fixedSize(horizontal: false, vertical: true)
            }

            Image(uiImage: mapImage)
                .resizable()
                .aspectRatio(contentMode: .fill)
                .frame(width: imageWidth, height: imageHeight)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                        .strokeBorder(borderColor, lineWidth: 1)
                )

            if !metadata.availableYears.isEmpty {
                let yearsToShow = Array(metadata.availableYears.sorted().suffix(8))
                HStack(spacing: 10) {
                    ForEach(yearsToShow, id: \.self) { yr in
                        HStack(spacing: 4) {
                            Circle()
                                .fill(OTTheme.colorForYear(yr, allYears: metadata.availableYears))
                                .frame(width: 6, height: 6)
                            Text("\(yr)")
                                .font(.system(size: 10, weight: .medium, design: .monospaced))
                                .foregroundStyle(
                                    metadata.selectedYear == nil || metadata.selectedYear == yr
                                        ? ink
                                        : inkMuted.opacity(0.45)
                                )
                        }
                    }
                }
            }

            HStack {
                HStack(spacing: 5) {
                    BrandIconView(size: 14, style: .monochrome)
                        .foregroundStyle(inkMuted)
                    Text("OurTrips")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(inkMuted)
                }
                Spacer()
                Text(metadata.isMapbox ? "© Mapbox © OpenStreetMap" : String(localized: "旅行足迹地图"))
                    .font(.system(size: 10, design: .monospaced))
                    .foregroundStyle(inkMuted.opacity(0.8))
            }
        }
        .padding(16)
        .frame(width: cardWidth)
        .background(paperBg)
        .environment(\.colorScheme, metadata.isDark ? .dark : .light)
    }
}
