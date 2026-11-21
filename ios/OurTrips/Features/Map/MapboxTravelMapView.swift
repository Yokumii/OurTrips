import CoreLocation
import SwiftUI

#if canImport(MapboxMaps)
import MapboxCommon
import MapboxMaps
#endif

/// Mapbox Maps SDK v11 SwiftUI map view.
/// When `MapboxMaps` SPM package is linked AND `mapboxToken` is non-empty, renders the native
/// 3D Mapbox map with WGS-84 solid & dashed routes, globe/mercator projection, and year-colored photo-frame pins.
/// Otherwise exposes `isSDKLinked` so `MapTabView` seamlessly falls back to `VectorFootprintMapView`.
struct MapboxTravelMapView: View {
    static var isSDKLinked: Bool {
        #if canImport(MapboxMaps)
        return true
        #else
        return false
        #endif
    }

    #if canImport(MapboxMaps)
    @MainActor
    private static var hasConfiguredLocalization = false

    /// Configures Mapbox Standard / Standard Satellite basemap language and worldview
    /// globally via `MapboxCommon`'s `SettingsService` matching the system / app language.
    @MainActor
    static func configureLocalizationIfNeeded() {
        guard !hasConfiguredLocalization else { return }
        hasConfiguredLocalization = true
        let language = AppLocale.mapboxLanguageCode
        let worldview = AppLocale.mapboxWorldview
        for storageType: SettingsServiceStorageType in [.persistent, .nonPersistent] {
            let settings = SettingsServiceFactory.getInstanceFor(storageType)
            _ = settings.set(key: MapboxCommonSettings.language, value: language)
            if let worldview {
                _ = settings.set(key: MapboxCommonSettings.worldview, value: worldview)
            }
        }
    }
    #else
    @MainActor
    static func configureLocalizationIfNeeded() {}
    #endif

    @Environment(\.colorScheme) private var colorScheme

    let spaceKey: String
    let mapboxToken: String
    let places: [PlaceDTO]
    let trips: [TripDTO]
    let moments: [MomentDTO]
    let selectedYear: Int?
    let availableYears: [Int]
    let mapStyle: MapStyleOption
    let projection: MapProjectionOption
    let show3DBuildings: Bool
    let selectedPlaceId: String?
    let selectedTripId: String?
    let isPickingCoordinate: Bool
    let cameraTarget: MapCameraTarget?
    let focusRevision: Int

    let onSelectPlace: (String) -> Void
    let onPickCoordinate: (CLLocationCoordinate2D) -> Void

    #if canImport(MapboxMaps)
    @State private var viewport: Viewport = .camera(
        center: CLLocationCoordinate2D(latitude: 35.0, longitude: 105.0),
        zoom: 3.4,
        bearing: 0,
        pitch: 18
    )

    private var filteredTrips: [TripDTO] {
        guard let year = selectedYear else { return trips }
        return trips.filter {
            let sy = Int($0.startDate.prefix(4)) ?? 0
            let ey = Int($0.endDate.prefix(4)) ?? 0
            return sy <= year && ey >= year
        }
    }

    private var activePlaceIds: Set<String> {
        guard let year = selectedYear else { return Set(places.map(\.id)) }
        var ids = Set<String>()
        for m in moments where Int(m.dateKey.prefix(4)) == year {
            if let pid = m.placeId { ids.insert(pid) }
        }
        for t in filteredTrips {
            ids.formUnion(t.placeIds)
        }
        return ids
    }

    private var resolvedMapStyle: MapStyle {
        switch mapStyle {
        case .standard:
            return .standard(
                lightPreset: colorScheme == .dark ? .night : .day,
                showPointOfInterestLabels: true,
                show3dObjects: show3DBuildings
            )
        case .light:
            return .light
        case .dark:
            return .dark
        case .satellite:
            return .standardSatellite(lightPreset: colorScheme == .dark ? .dusk : .day)
        }
    }

    private func coverMedia(for placeId: String) -> MediaDTO? {
        moments.first(where: { $0.placeId == placeId && !$0.media.isEmpty })?.media.first
    }

    private func momentCount(for placeId: String) -> Int {
        moments.filter { $0.placeId == placeId }.count
    }

    var body: some View {
        let _ = {
            Self.configureLocalizationIfNeeded()
            if MapboxOptions.accessToken != mapboxToken {
                MapboxOptions.accessToken = mapboxToken
            }
        }()

        GeometryReader { geo in
            MapReader { proxy in
                Map(viewport: $viewport) {
                    StyleProjection(name: projection == .globe ? .globe : .mercator)

                    if isPickingCoordinate {
                        TapInteraction { context in
                            onPickCoordinate(context.coordinate)
                            return true
                        }
                    }

                    // Render trip routes with unified solid vs dashed styling (matches Web & VectorFootprintMapView)
                    GeoJSONSource(id: "ourtrips-routes")
                        .data(.featureCollection(buildRouteFeatureCollection()))

                    buildSolidRouteLayer()
                    buildDashedRouteLayer()

                    // Render photo-framed and balloon place pins colored by visit year (matches Web & year legend)
                    ForEvery(places) { place in
                        let isDimmed = selectedYear != nil && !activePlaceIds.contains(place.id)
                        let color = OTTheme.placeYearColor(
                            for: place.id,
                            moments: moments,
                            trips: trips,
                            allYears: availableYears,
                            selectedYear: selectedYear
                        )
                        MapViewAnnotation(coordinate: CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude)) {
                            Button {
                                if isPickingCoordinate {
                                    onPickCoordinate(CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude))
                                } else {
                                    onSelectPlace(place.id)
                                }
                            } label: {
                                PlacePinView(
                                    place: place,
                                    coverMedia: coverMedia(for: place.id),
                                    momentCount: momentCount(for: place.id),
                                    accentColor: color,
                                    isSelected: selectedPlaceId == place.id,
                                    isDimmed: isDimmed
                                )
                            }
                            .buttonStyle(.plain)
                        }
                        .allowOverlap(true)
                        .variableAnchors([ViewAnnotationAnchorConfig(anchor: .bottom)])
                    }
                }
                .mapStyle(resolvedMapStyle)
                .onStyleLoaded { _ in
                    localizeClassicStyleLabelsIfNeeded(on: proxy.map)
                }
                .ignoresSafeArea()
            }
            .onChange(of: focusRevision) { _, _ in
                applyCameraTarget(in: geo.size)
            }
            .onChange(of: spaceKey) { _, _ in
                fitInitialCamera(in: geo.size)
            }
            .onAppear {
                if cameraTarget != nil && focusRevision > 0 {
                    applyCameraTarget(in: geo.size)
                } else {
                    fitInitialCamera(in: geo.size)
                }
            }
        }
    }

    /// Classic Mapbox styles (`light-v11` / `dark-v11`) hardcode `name_en` in symbol layer `text-field`
    /// expressions instead of reading `MapboxCommonSettings.language`. Rewrite those symbol expressions
    /// on style load to prefer the active `AppLocale.mapboxLanguageCode` field (e.g. `name_zh-Hans`).
    private func localizeClassicStyleLabelsIfNeeded(on map: MapboxMap?) {
        let lang = AppLocale.mapboxLanguageCode
        guard (mapStyle == .light || mapStyle == .dark), lang != "en", let map else { return }
        guard let nameRegex = try? NSRegularExpression(
            pattern: "\\[\"get\",\\s*\"name_(?:en|ar|de|es|fr|it|ja|ko|pt|ru|vi|zh|zh-Hans|zh-Hant)\"\\]",
            options: .caseInsensitive
        ),
              let abbrRegex = try? NSRegularExpression(
            pattern: "\\[\"get\",\\s*\"abbr\"\\]",
            options: .caseInsensitive
        ) else {
            return
        }
        let replacement = "[\"get\",\"name_\(lang)\"]"

        for layer in map.allLayerIdentifiers where layer.type == .symbol {
            let prop = map.layerProperty(for: layer.id, property: "text-field")
            guard prop.kind == .expression,
                  let expr = prop.value as? [Any],
                  let jsonData = try? JSONSerialization.data(withJSONObject: expr),
                  var jsonString = String(data: jsonData, encoding: .utf8) else {
                continue
            }

            let original = jsonString
            let nameRange = NSRange(location: 0, length: (jsonString as NSString).length)
            jsonString = nameRegex.stringByReplacingMatches(in: jsonString, options: [], range: nameRange, withTemplate: replacement)
            let abbrRange = NSRange(location: 0, length: (jsonString as NSString).length)
            jsonString = abbrRegex.stringByReplacingMatches(in: jsonString, options: [], range: abbrRange, withTemplate: replacement)

            if jsonString != original,
               let updatedData = jsonString.data(using: .utf8),
               let updatedExpr = try? JSONSerialization.jsonObject(with: updatedData) {
                try? map.setLayerProperty(for: layer.id, property: "text-field", value: updatedExpr)
            }
        }
    }

    private func buildSolidRouteLayer() -> LineLayer {
        LineLayer(id: "ourtrips-routes-solid", source: "ourtrips-routes")
            .filter(Exp(.eq) {
                Exp(.get) { "dashed" }
                0
            })
            .lineCap(.round)
            .lineJoin(.round)
            .lineColor(Exp(.get) { "color" })
            .lineWidth(Exp(.get) { "width" })
            .lineOpacity(Exp(.get) { "opacity" })
    }

    private func buildDashedRouteLayer() -> LineLayer {
        var layer = LineLayer(id: "ourtrips-routes-dashed", source: "ourtrips-routes")
            .filter(Exp(.eq) {
                Exp(.get) { "dashed" }
                1
            })
            .lineCap(.round)
            .lineJoin(.round)
            .lineColor(Exp(.get) { "color" })
            .lineWidth(Exp(.get) { "width" })
            .lineOpacity(Exp(.get) { "opacity" })
        layer.lineDasharray = .constant([2.5, 2.5])
        return layer
    }

    private func buildRouteFeatureCollection() -> FeatureCollection {
        var features: [MapboxMaps.Feature] = []
        for trip in filteredTrips {
            let colorHex = OTTheme.tripColorHex(for: trip, allYears: availableYears)
            let isFocused = selectedTripId == nil || selectedTripId == trip.id

            for seg in trip.segments {
                let coords = GeoMath.coordinates(from: seg)
                guard coords.count >= 2 else { continue }
                let isDashed = seg.straight || seg.mode == .plane || seg.mode == .ferry
                let width: Double = isFocused ? (isDashed ? 2.4 : 3.6) : 1.8
                let opacity: Double = isFocused ? (isDashed ? 0.82 : 0.92) : 0.32

                var feature = MapboxMaps.Feature(geometry: .lineString(LineString(coords)))
                feature.properties = [
                    "color": .string(colorHex),
                    "dashed": .number(isDashed ? 1 : 0),
                    "width": .number(width),
                    "opacity": .number(opacity),
                ]
                features.append(feature)
            }
        }
        return FeatureCollection(features: features)
    }

    private func applyCameraTarget(in size: CGSize) {
        guard let target = cameraTarget else { return }
        switch target {
        case .place(let point):
            withViewportAnimation(.easeInOut(duration: 0.6)) {
                viewport = .camera(
                    center: point.coordinate,
                    zoom: 11.5,
                    bearing: 0,
                    pitch: show3DBuildings ? 32 : 0
                )
            }
        case .routeBounds(let points):
            let coords = points.map(\.coordinate)
            guard !coords.isEmpty else { return }
            withViewportAnimation(.easeInOut(duration: 0.65)) {
                viewport = fittedViewport(
                    for: coords,
                    in: size,
                    bottomInset: max(220, size.height * 0.38),
                    maxZoom: 12.0,
                    pitch: 12
                )
            }
        }
    }

    private func fitInitialCamera(in size: CGSize) {
        guard !places.isEmpty else { return }
        let coords = places.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
        viewport = fittedViewport(
            for: coords,
            in: size,
            bottomInset: 120,
            maxZoom: 11.0,
            pitch: 15
        )
    }

    /// Computes a Mercator camera viewport that fits BOTH latitude and longitude spans cleanly
    /// within the available screen size and padding insets.
    private func fittedViewport(
        for coords: [CLLocationCoordinate2D],
        in size: CGSize,
        bottomInset: CGFloat,
        maxZoom: Double,
        pitch: CGFloat
    ) -> Viewport {
        guard let first = coords.first else {
            return .camera(center: CLLocationCoordinate2D(latitude: 35.0, longitude: 105.0), zoom: 3.4, bearing: 0, pitch: pitch)
        }
        if coords.count == 1 {
            return .camera(center: first, zoom: min(maxZoom, 11.0), bearing: 0, pitch: pitch)
        }

        let minLat = coords.map(\.latitude).min() ?? first.latitude
        let maxLat = coords.map(\.latitude).max() ?? first.latitude
        let minLng = coords.map(\.longitude).min() ?? first.longitude
        let maxLng = coords.map(\.longitude).max() ?? first.longitude

        let topInset: CGFloat = 110
        let sideInset: CGFloat = 44
        let availW = max(160.0, Double(size.width > 0 ? size.width : 390) - Double(sideInset * 2))
        let availH = max(180.0, Double(size.height > 0 ? size.height : 844) - Double(topInset + bottomInset))

        func mercatorY(_ lat: Double) -> Double {
            let clamped = max(-85.0, min(85.0, lat))
            let rad = clamped * .pi / 180.0
            return log(tan(.pi / 4.0 + rad / 2.0)) / .pi
        }

        let latFrac = max(abs(mercatorY(maxLat) - mercatorY(minLat)) / 2.0, 1e-6)
        let lngSpan = max(maxLng - minLng, 1e-6)
        let lngFrac = min(1.0, lngSpan / 360.0)

        // Mapbox GL uses 512px world tiles at zoom 0
        let zoomX = log2(availW / (512.0 * lngFrac))
        let zoomY = log2(availH / (512.0 * latFrac))
        let computedZoom = max(1.5, min(maxZoom, min(zoomX, zoomY) - 0.35))

        // Offset latitude slightly south when a bottom sheet occupies the lower viewport
        let midY = (mercatorY(minLat) + mercatorY(maxLat)) / 2.0
        let sheetShiftFraction = Double(bottomInset - topInset) / (2.0 * 512.0 * pow(2.0, computedZoom))
        let shiftedY = max(-1.0, min(1.0, midY - sheetShiftFraction * 1.4))
        let centerLat = (2.0 * atan(exp(shiftedY * .pi)) - .pi / 2.0) * 180.0 / .pi
        let centerLng = (minLng + maxLng) / 2.0

        return .camera(
            center: CLLocationCoordinate2D(latitude: centerLat, longitude: centerLng),
            zoom: computedZoom,
            bearing: 0,
            pitch: pitch
        )
    }
    #else
    var body: some View {
        EmptyView()
    }
    #endif
}
