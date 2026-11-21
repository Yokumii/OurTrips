import CoreLocation
import Foundation

/// Parsed city polygon boundary from bundled `cities.json` (370 Chinese prefecture-level cities).
struct CityBoundary: Identifiable, Sendable {
    let id: String
    let name: String
    let shortName: String
    let polygons: [[[(Double, Double)]]] // [polygon][ring][(lng, lat)]
    let west: Double
    let south: Double
    let east: Double
    let north: Double
}

struct FogOfWarResult: Sendable {
    let citiesCount: Int
    let provincesCount: Int
    let weights: [String: Int]
    let topCities: [(id: String, name: String, count: Int)]
}

/// Loads bundled `cities.json` asynchronously and computes Fog of War city hits.
@Observable
@MainActor
final class CityRegionsStore {
    static let shared = CityRegionsStore()

    private(set) var cities: [CityBoundary] = []
    private(set) var isLoaded = false
    private var loadingTask: Task<Void, Never>?

    func ensureLoaded() {
        guard !isLoaded, loadingTask == nil else { return }
        loadingTask = Task {
            let parsed = await Task.detached(priority: .utility) {
                Self.parseBundledCities()
            }.value
            self.cities = parsed
            self.isLoaded = true
            self.loadingTask = nil
        }
    }

    /// Exact Web Fog of War opacity curve (`fog-layer.ts`):
    /// unvisited = 0.22, 1 moment = 0.22 * 0.6 = 0.132, smoothly clearing to 0 at ~20 moments.
    nonisolated static let fogBaseOpacity: Double = 0.22
    nonisolated static let fogFirstVisitScale: Double = 0.6
    nonisolated static let fogClearLogThreshold: Double = log(21.0)

    nonisolated static func fogOpacity(forWeight weight: Int) -> Double {
        guard weight > 0 else { return fogBaseOpacity }
        let firstOpacity = fogBaseOpacity * fogFirstVisitScale
        if weight == 1 { return firstOpacity }
        let logVal = log(Double(1 + weight))
        if logVal >= fogClearLogThreshold { return 0.0 }
        let logTwo = log(2.0)
        let frac = max(0.0, min(1.0, (logVal - logTwo) / (fogClearLogThreshold - logTwo)))
        return firstOpacity * (1.0 - frac)
    }

    func computeFogOfWar(coordinates: [CLLocationCoordinate2D]) -> FogOfWarResult {
        computeFogOfWar(weightedCoordinates: coordinates.map { ($0, 1) })
    }

    func computeFogOfWar(weightedCoordinates: [(coordinate: CLLocationCoordinate2D, weight: Int)]) -> FogOfWarResult {
        guard !cities.isEmpty, !weightedCoordinates.isEmpty else {
            return FogOfWarResult(citiesCount: 0, provincesCount: 0, weights: [:], topCities: [])
        }
        var weights: [String: Int] = [:]
        for item in weightedCoordinates {
            let w = max(1, item.weight)
            if let match = findCity(lng: item.coordinate.longitude, lat: item.coordinate.latitude) {
                weights[match.id, default: 0] += w
            }
        }
        let byId = Dictionary(uniqueKeysWithValues: cities.map { ($0.id, $0) })
        let provinces = Set(weights.keys.map { String($0.prefix(2)) })
        var top: [(id: String, name: String, count: Int)] = []
        top.reserveCapacity(weights.count)
        for (id, count) in weights {
            let name = byId[id]?.shortName ?? id
            top.append((id: id, name: name, count: count))
        }
        top.sort { lhs, rhs in
            if lhs.count == rhs.count { return lhs.name < rhs.name }
            return lhs.count > rhs.count
        }
        return FogOfWarResult(
            citiesCount: weights.count,
            provincesCount: provinces.count,
            weights: weights,
            topCities: top
        )
    }

    private func findCity(lng: Double, lat: Double) -> CityBoundary? {
        for city in cities {
            guard lng >= city.west, lng <= city.east, lat >= city.south, lat <= city.north else {
                continue
            }
            if containsPoint(city: city, lng: lng, lat: lat) {
                return city
            }
        }
        // Fallback: nearest boundary edge within ~0.1 deg (~10 km) for coastal points
        var nearest: CityBoundary?
        var bestDist = 0.1
        for city in cities {
            guard lng >= city.west - bestDist, lng <= city.east + bestDist,
                  lat >= city.south - bestDist, lat <= city.north + bestDist else {
                continue
            }
            for poly in city.polygons {
                for ring in poly where ring.count >= 2 {
                    for i in 1..<ring.count {
                        let d = segmentDistance(px: lng, py: lat, a: ring[i - 1], b: ring[i])
                        if d < bestDist {
                            bestDist = d
                            nearest = city
                        }
                    }
                }
            }
        }
        return nearest
    }

    private func containsPoint(city: CityBoundary, lng: Double, lat: Double) -> Bool {
        for poly in city.polygons {
            guard let outer = poly.first else { continue }
            if ringContains(outer, x: lng, y: lat) {
                let inHole = poly.dropFirst().contains { ringContains($0, x: lng, y: lat) }
                if !inHole { return true }
            }
        }
        return false
    }

    private func ringContains(_ ring: [(Double, Double)], x: Double, y: Double) -> Bool {
        guard ring.count >= 3 else { return false }
        var inside = false
        var j = ring.count - 1
        for i in 0..<ring.count {
            let (x1, y1) = ring[i]
            let (x2, y2) = ring[j]
            if (y1 > y) != (y2 > y) && x < ((x2 - x1) * (y - y1)) / (y2 - y1) + x1 {
                inside.toggle()
            }
            j = i
        }
        return inside
    }

    private func segmentDistance(px: Double, py: Double, a: (Double, Double), b: (Double, Double)) -> Double {
        let dx = b.0 - a.0
        let dy = b.1 - a.1
        let lenSq = dx * dx + dy * dy
        let t = lenSq == 0 ? 0 : max(0, min(1, ((px - a.0) * dx + (py - a.1) * dy) / lenSq))
        return hypot(px - (a.0 + t * dx), py - (a.1 + t * dy))
    }

    private nonisolated static func parseBundledCities() -> [CityBoundary] {
        guard let url = Bundle.main.url(forResource: "cities", withExtension: "json"),
              let data = try? Data(contentsOf: url),
              let raw = try? JSONDecoder().decode(RawFeatureCollection.self, from: data) else {
            return []
        }

        var result: [CityBoundary] = []
        result.reserveCapacity(400)

        for feature in raw.features {
            if feature.properties.fogged == true { continue }
            let polys = feature.geometry.polygons
            guard !polys.isEmpty else { continue }

            var west = Double.infinity
            var south = Double.infinity
            var east = -Double.infinity
            var north = -Double.infinity

            for poly in polys {
                if let outer = poly.first {
                    for (lng, lat) in outer {
                        west = min(west, lng)
                        east = max(east, lng)
                        south = min(south, lat)
                        north = max(north, lat)
                    }
                }
            }
            guard west.isFinite else { continue }

            result.append(CityBoundary(
                id: feature.properties.id,
                name: feature.properties.name,
                shortName: GeoMath.stripCitySuffix(feature.properties.name),
                polygons: polys,
                west: west,
                south: south,
                east: east,
                north: north
            ))
        }
        return result
    }
}

// MARK: - Raw GeoJSON Decodable

private struct RawFeatureCollection: Decodable {
    let features: [RawFeature]
}

private struct RawFeature: Decodable {
    let geometry: RawGeometry
    let properties: RawProperties
}

private struct RawProperties: Decodable {
    let id: String
    let name: String
    let fogged: Bool?
}

private struct RawGeometry: Decodable {
    let type: String
    let polygons: [[[(Double, Double)]]]

    enum CodingKeys: String, CodingKey {
        case type, coordinates
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.type = try c.decode(String.self, forKey: .type)
        if type == "Polygon" {
            let rings = try c.decode([[[Double]]].self, forKey: .coordinates)
            self.polygons = [rings.map { $0.compactMap { $0.count >= 2 ? ($0[0], $0[1]) : nil } }]
        } else if type == "MultiPolygon" {
            let rawPolys = try c.decode([[[[Double]]]].self, forKey: .coordinates)
            self.polygons = rawPolys.map { poly in
                poly.map { $0.compactMap { $0.count >= 2 ? ($0[0], $0[1]) : nil } }
            }
        } else {
            self.polygons = []
        }
    }
}
