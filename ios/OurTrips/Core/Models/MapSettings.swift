import CoreGraphics
import Foundation

/// Map basemap style aligned with OurTrips Web (`TripMapHost` / `trip-map` `MAP_STYLES`).
enum MapStyleOption: String, CaseIterable, Identifiable, Codable, Sendable {
    case standard
    case faded
    case monochrome
    case classic

    var id: String { rawValue }

    /// Standard 3D styles support light presets, 3D layers, and zoom-based tilt; classic 2D does not.
    var isStandard3D: Bool {
        self != .classic
    }

    var label: String {
        switch self {
        case .standard: String(localized: "标准")
        case .faded: String(localized: "淡雅")
        case .monochrome: String(localized: "单色")
        case .classic: String(localized: "经典")
        }
    }

    var hint: String {
        switch self {
        case .standard: String(localized: "3D 地形与建筑")
        case .faded: String(localized: "3D，颜色柔和")
        case .monochrome: String(localized: "3D，黑白灰")
        case .classic: String(localized: "2D，更流畅")
        }
    }
}

/// Concrete Mapbox Standard light preset after resolving `.auto` or `.time`.
enum ResolvedMapLight: String, Sendable {
    case day
    case dawn
    case dusk
    case night

    var isDark: Bool {
        self == .dusk || self == .night
    }
}

/// Map lighting mode aligned with OurTrips Web (`MAP_LIGHTS`).
enum MapLightOption: String, CaseIterable, Identifiable, Codable, Sendable {
    case auto
    case time
    case day
    case dawn
    case dusk
    case night

    var id: String { rawValue }

    var label: String {
        switch self {
        case .auto: String(localized: "跟随主题")
        case .time: String(localized: "按时间")
        case .day: String(localized: "白天")
        case .dawn: String(localized: "黎明")
        case .dusk: String(localized: "黄昏")
        case .night: String(localized: "夜晚")
        }
    }

    /// Resolves to a concrete Mapbox Standard light preset matching Web's `getLightPreset` / `LIGHT_HOURS`.
    func resolve(systemDark: Bool, date: Date = Date()) -> ResolvedMapLight {
        switch self {
        case .auto:
            return systemDark ? .night : .day
        case .time:
            let hour = Calendar.current.component(.hour, from: date)
            switch hour {
            case 5..<7: return .dawn
            case 7..<18: return .day
            case 18..<20: return .dusk
            default: return .night
            }
        case .day:
            return .day
        case .dawn:
            return .dawn
        case .dusk:
            return .dusk
        case .night:
            return .night
        }
    }
}

/// Map projection aligned with OurTrips Web (`MAP_PROJECTIONS`).
enum MapProjectionOption: String, CaseIterable, Identifiable, Codable, Sendable {
    case globe
    case mercator

    var id: String { rawValue }

    var label: String {
        switch self {
        case .globe: String(localized: "地球")
        case .mercator: String(localized: "平面")
        }
    }

    var hint: String {
        switch self {
        case .globe: String(localized: "缩小时是球体")
        case .mercator: String(localized: "始终展开平铺")
        }
    }
}

/// Persistent map appearance & layer settings aligned 1-to-1 with OurTrips Web (`MapSettings` + fog toggle).
struct MapSettings: Equatable, Codable, Sendable {
    var style: MapStyleOption = .standard
    var light: MapLightOption = .auto
    var showBuildings: Bool = true
    var showRoads: Bool = true
    var showPOIs: Bool = false
    var showTransit: Bool = false
    var showLandmarks: Bool = false
    var autoTilt: Bool = true
    var projection: MapProjectionOption = .globe
    var showRoutes: Bool = true
    var showFog: Bool = false

    static let `default` = MapSettings()

    private static let storageKey = "ourtrips.map.settings.v1"

    /// Exact Web zoom-to-pitch stops (`basemap.ts` `PITCHES`: [3,0], [6,20], [9,40], [13,50]).
    private static let pitchStops: [(zoom: Double, pitch: Double)] = [
        (3, 0),
        (6, 20),
        (9, 40),
        (13, 50),
    ]

    /// Whether the map canvas itself is rendered dark (used for Fog of War ink contrast).
    func isMapDark(systemDark: Bool, date: Date = Date()) -> Bool {
        if !style.isStandard3D || light == .auto {
            return systemDark
        }
        return light.resolve(systemDark: systemDark, date: date).isDark
    }

    /// Computes camera pitch for a given zoom level, returning 0 when classic 2D or auto-tilt is off.
    func targetPitch(forZoom zoom: Double) -> CGFloat {
        guard style.isStandard3D && autoTilt else { return 0 }
        let stops = Self.pitchStops
        if zoom <= stops[0].zoom { return CGFloat(stops[0].pitch) }
        if zoom >= stops[stops.count - 1].zoom { return CGFloat(stops[stops.count - 1].pitch) }

        for idx in 1..<stops.count {
            let low = stops[idx - 1]
            let high = stops[idx]
            if zoom <= high.zoom {
                let share = max(0, min(1, (zoom - low.zoom) / (high.zoom - low.zoom)))
                return CGFloat(low.pitch + (high.pitch - low.pitch) * share)
            }
        }
        return CGFloat(stops[stops.count - 1].pitch)
    }

    static func load() -> MapSettings {
        #if DEBUG
        if UITestSupport.isEnabled {
            return .default
        }
        #endif
        guard let data = UserDefaults.standard.data(forKey: storageKey),
              let decoded = try? JSONDecoder().decode(MapSettings.self, from: data) else {
            return .default
        }
        return decoded
    }

    func save() {
        #if DEBUG
        if UITestSupport.isEnabled {
            return
        }
        #endif
        if let data = try? JSONEncoder().encode(self) {
            UserDefaults.standard.set(data, forKey: Self.storageKey)
        }
    }
}
