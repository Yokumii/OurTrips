import CoreLocation
import SwiftUI
import UIKit

#if canImport(MapboxMaps)
import MapboxCommon
@_spi(Restricted) import MapboxMaps
#endif

/// Mapbox Maps SDK v11 SwiftUI map view aligned with OurTrips Web (`TripMapHost` / `trip-map`):
/// - Standard 3D styles (`standard` / `faded` / `monochrome`) + Classic 2D (`classic`)
/// - 6 lighting presets (`auto` / `time` with minute refresh / `day` / `dawn` / `dusk` / `night`)
/// - 5 Standard layer toggles (`buildings`, `roads`, `pois`, `transit`, `landmarks`)
/// - Zoom-based auto-tilt (`autoTilt`) respecting manual pitch gestures
/// - Globe / Mercator projection
/// - Toggleable trip routes (`showRoutes`) & city-level Fog of War (`showFog`)
/// - User location 2D puck & map snapshot capture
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
    let settings: MapSettings
    let fogWeights: [String: Int]
    let showUserLocationPuck: Bool
    let selectedPlaceId: String?
    let selectedTripId: String?
    let playingTripId: String?
    let playbackOverlay: PlaybackMapOverlay?
    let isPickingCoordinate: Bool
    let cameraTarget: MapCameraTarget?
    let focusRevision: Int
    let screenshotRequestID: Int

    let onSelectPlace: (String) -> Void
    let onSelectTrip: (String) -> Void
    let onPickCoordinate: (CLLocationCoordinate2D) -> Void
    let onScreenshotCaptured: (UIImage?) -> Void

    #if canImport(MapboxMaps)
    @State private var viewport: Viewport = .camera(
        center: CLLocationCoordinate2D(latitude: 35.0, longitude: 105.0),
        zoom: 3.4,
        bearing: 0,
        pitch: 0
    )
    @State private var clockDate = Date()
    @State private var pitchedByHand = false
    @State private var playbackCameraReleased = false

    private static let citiesGeoJSONURL: URL? = Bundle.main.url(forResource: "cities", withExtension: "json")

    private var filteredTrips: [TripDTO] {
        guard let year = selectedYear else { return trips }
        return trips.filter {
            let sy = Int($0.startDate.prefix(4)) ?? 0
            let ey = Int($0.endDate.prefix(4)) ?? 0
            return sy <= year && ey >= year
        }
    }

    private var focusedTripId: String? {
        playingTripId ?? selectedTripId
    }

    private var visibleTrips: [TripDTO] {
        if let playingTripId {
            return trips.filter { $0.id == playingTripId }
        }
        if settings.showRoutes {
            return filteredTrips
        }
        guard let selectedTripId else { return [] }
        return trips.filter { $0.id == selectedTripId }
    }

    private var visiblePlaces: [PlaceDTO] {
        guard let focusedTripId,
              let trip = trips.first(where: { $0.id == focusedTripId }) else {
            return places
        }
        let allowedIds = Set(trip.placeIds)
        guard !allowedIds.isEmpty else { return places }
        return places.filter { allowedIds.contains($0.id) }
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

    private var isMapDark: Bool {
        settings.isMapDark(systemDark: colorScheme == .dark, date: clockDate)
    }

    private var resolvedStandardLightPreset: StandardLightPreset {
        switch settings.light.resolve(systemDark: colorScheme == .dark, date: clockDate) {
        case .day: .day
        case .dawn: .dawn
        case .dusk: .dusk
        case .night: .night
        }
    }

    private var resolvedStandardTheme: StandardTheme {
        switch settings.style {
        case .standard: .default
        case .faded: .faded
        case .monochrome: .monochrome
        case .classic: .default
        }
    }

    private var resolvedMapStyle: MapStyle {
        switch settings.style {
        case .classic:
            return colorScheme == .dark ? .dark : .light
        case .standard, .faded, .monochrome:
            return .standard(
                theme: resolvedStandardTheme,
                lightPreset: resolvedStandardLightPreset,
                showPointOfInterestLabels: settings.showPOIs,
                showTransitLabels: settings.showTransit,
                showRoadLabels: settings.showRoads,
                showPedestrianRoads: false,
                show3dObjects: settings.showBuildings,
                showLandmarkIconLabels: settings.showLandmarks,
                showLandmarkIcons: settings.showLandmarks
            )
        }
    }

    private func coverMedia(for placeId: String) -> MediaDTO? {
        moments.first(where: { $0.placeId == placeId && !$0.media.isEmpty })?.media.first
    }

    private func momentCount(for placeId: String) -> Int {
        moments.filter { $0.placeId == placeId }.count
    }

    private var ornamentOptions: OrnamentOptions {
        var attribution = AttributionButtonOptions()
        attribution.visibility = .hidden
        return OrnamentOptions(
            scaleBar: ScaleBarViewOptions(margins: CGPoint(x: 14, y: 58)),
            compass: CompassViewOptions(margins: CGPoint(x: 14, y: 58)),
            attributionButton: attribution
        )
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
                    StyleProjection(name: settings.projection == .globe ? .globe : .mercator)

                    if isPickingCoordinate {
                        TapInteraction { context in
                            onPickCoordinate(context.coordinate)
                            return true
                        }
                    } else {
                        TapInteraction(.layer("ourtrips-routes-solid")) { feature, _ in
                            if case .string(let tid) = feature.properties["tripId"] {
                                onSelectTrip(tid)
                                return true
                            }
                            return false
                        }
                        TapInteraction(.layer("ourtrips-routes-dashed")) { feature, _ in
                            if case .string(let tid) = feature.properties["tripId"] {
                                onSelectTrip(tid)
                                return true
                            }
                            return false
                        }
                    }

                    // City-level Fog of War overlay (sits under routes & basemap labels, matching Web `fog-layer.ts`)
                    if settings.showFog, let citiesURL = Self.citiesGeoJSONURL {
                        buildFogSource(url: citiesURL)
                        buildFogLayer()
                    }

                    // Render trip routes or dedicated animated playback layers
                    if let playback = playbackOverlay {
                        GeoJSONSource(id: "ourtrips-playback-planned")
                            .data(.featureCollection(buildPlaybackLineFeatureCollection(points: playback.plannedRoute)))
                        buildPlaybackPlannedLayer(colorHex: playback.tripColorHex)

                        GeoJSONSource(id: "ourtrips-playback-drawn")
                            .data(.featureCollection(buildPlaybackLineFeatureCollection(points: playback.drawnRoute)))
                        buildPlaybackDrawnLayer(colorHex: playback.tripColorHex)

                        GeoJSONSource(id: "ourtrips-playback-stops")
                            .data(.featureCollection(buildPlaybackStopsFeatureCollection(dots: playback.stopDots)))
                        buildPlaybackStopsLayer(colorHex: playback.tripColorHex)

                        if let tip = playback.activeTip {
                            MapViewAnnotation(coordinate: tip.coordinate) {
                                playbackVehicleHeadBadge(mode: playback.activeMode, colorHex: playback.tripColorHex)
                            }
                            .allowOverlap(true)
                            .variableAnchors([ViewAnnotationAnchorConfig(anchor: .center)])
                        }

                        if let label = playback.activeStopLabel {
                            MapViewAnnotation(coordinate: label.coordinate.coordinate) {
                                playbackPlaceLabelPill(text: label.text)
                            }
                            .allowOverlap(true)
                            .variableAnchors([ViewAnnotationAnchorConfig(anchor: .bottom, offsetY: 16)])
                        }
                    } else {
                        GeoJSONSource(id: "ourtrips-routes")
                            .data(.featureCollection(buildRouteFeatureCollection()))

                        buildSolidRouteLayer()
                        buildDashedRouteLayer()

                        if showUserLocationPuck {
                            Puck2D(bearing: .heading)
                                .showsAccuracyRing(true)
                        }

                        // Render photo-framed and balloon place pins colored by visit year (matches Web & year legend)
                        ForEvery(visiblePlaces) { place in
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
                }
                .mapStyle(resolvedMapStyle)
                .ornamentOptions(ornamentOptions)
                .gestureHandlers(MapGestureHandlers(
                    onBegin: { gesture in
                        if gesture == .pitch {
                            pitchedByHand = true
                        }
                        if playbackOverlay != nil {
                            playbackCameraReleased = true
                        }
                    },
                    onEnd: { gesture, willAnimate in
                        if !willAnimate {
                            leanToZoomIfNeeded(proxy: proxy, gesture: gesture)
                        }
                    },
                    onEndAnimation: { gesture in
                        leanToZoomIfNeeded(proxy: proxy, gesture: gesture)
                    }
                ))
                .onStyleLoaded { _ in
                    localizeClassicStyleLabelsIfNeeded(on: proxy.map)
                }
                .ignoresSafeArea()
                .onChange(of: settings.autoTilt) { _, _ in
                    pitchedByHand = false
                    easePitchForCurrentZoom(proxy: proxy)
                }
                .onChange(of: settings.style) { _, _ in
                    pitchedByHand = false
                    easePitchForCurrentZoom(proxy: proxy)
                }
                .onChange(of: screenshotRequestID) { _, newValue in
                    guard newValue > 0 else { return }
                    let snapshot = proxy.captureSnapshot(includeOverlays: true)
                    onScreenshotCaptured(snapshot)
                }
            }
            .task(id: settings.light == .time) {
                guard settings.light == .time else { return }
                clockDate = Date()
                while !Task.isCancelled {
                    try? await Task.sleep(for: .seconds(60))
                    guard !Task.isCancelled else { break }
                    clockDate = Date()
                }
            }
            .onChange(of: focusRevision) { _, _ in
                applyCameraTarget(in: geo.size)
            }
            .onChange(of: playbackOverlay?.slideChangeRevision) { _, _ in
                playbackCameraReleased = false
                applyPlaybackCamera(in: geo.size, isSlideTransition: true)
            }
            .onChange(of: playbackOverlay?.cameraCommandRevision) { _, _ in
                guard !playbackCameraReleased else { return }
                applyPlaybackCamera(in: geo.size, isSlideTransition: false)
            }
            .onChange(of: spaceKey) { _, _ in
                pitchedByHand = false
                fitInitialCamera(in: geo.size, animated: false)
            }
            .onAppear {
                if cameraTarget != nil && focusRevision > 0 {
                    applyCameraTarget(in: geo.size)
                } else {
                    fitInitialCamera(in: geo.size, animated: false)
                }
            }
        }
    }

    // MARK: - Auto-Tilt Camera Helpers

    private func leanToZoomIfNeeded(proxy: MapProxy, gesture: GestureType) {
        let isZoomGesture = gesture == .pinch
            || gesture == .doubleTapToZoomIn
            || gesture == .doubleTouchToZoomOut
            || gesture == .quickZoom
        guard isZoomGesture, !pitchedByHand, settings.style.isStandard3D, settings.autoTilt else { return }
        easePitchForCurrentZoom(proxy: proxy)
    }

    private func easePitchForCurrentZoom(proxy: MapProxy) {
        guard let map = proxy.map else { return }
        let state = map.cameraState
        let targetPitch = settings.targetPitch(forZoom: state.zoom)
        guard abs(state.pitch - targetPitch) > 0.5 else { return }
        proxy.camera?.ease(
            to: CameraOptions(pitch: targetPitch),
            duration: 0.45,
            curve: .easeOut,
            completion: nil
        )
    }

    // MARK: - Fog of War Layer

    private func buildFogSource(url: URL) -> GeoJSONSource {
        var source = GeoJSONSource(id: "ourtrips-fog")
        source.data = .string(url.absoluteString)
        source.maxzoom = 10
        return source
    }

    private func buildFogOpacityExpression() -> Exp {
        let baseOpacity = CityRegionsStore.fogBaseOpacity
        let litEntries = fogWeights
            .filter { $0.value > 0 }
            .sorted { $0.key < $1.key }

        guard !litEntries.isEmpty else {
            return Exp(.literal) { baseOpacity }
        }

        var args: [Exp.Argument] = [.expression(Exp(.get) { "id" })]
        args.reserveCapacity(litEntries.count * 2 + 2)
        for (cityId, weight) in litEntries {
            args.append(.string(cityId))
            args.append(.number(CityRegionsStore.fogOpacity(forWeight: weight)))
        }
        args.append(.number(baseOpacity))
        return Exp(operator: .match, arguments: args)
    }

    private func buildFogLayer() -> FillLayer {
        let inkColor = isMapDark
            ? UIColor(red: 242.0 / 255.0, green: 242.0 / 255.0, blue: 239.0 / 255.0, alpha: 1.0)
            : UIColor(red: 33.0 / 255.0, green: 32.0 / 255.0, blue: 28.0 / 255.0, alpha: 1.0)
        var layer = FillLayer(id: "ourtrips-fog", source: "ourtrips-fog")
            .fillAntialias(false)
            .fillEmissiveStrength(1.0)
            .fillColor(inkColor)
            .fillOpacity(buildFogOpacityExpression())
        if settings.style.isStandard3D {
            layer = layer.slot(.middle)
        }
        return layer
    }

    // MARK: - Classic Style Localization

    /// Classic Mapbox styles (`light-v11` / `dark-v11`) hardcode `name_en` in symbol layer `text-field`
    /// expressions instead of reading `MapboxCommonSettings.language`. Rewrite those symbol expressions
    /// on style load to prefer the active `AppLocale.mapboxLanguageCode` field (e.g. `name_zh-Hans`).
    private func localizeClassicStyleLabelsIfNeeded(on map: MapboxMap?) {
        let lang = AppLocale.mapboxLanguageCode
        guard settings.style == .classic, lang != "en", let map else { return }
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

    // MARK: - Route Layers

    private func buildSolidRouteLayer() -> LineLayer {
        var layer = LineLayer(id: "ourtrips-routes-solid", source: "ourtrips-routes")
            .filter(Exp(.eq) {
                Exp(.get) { "dashed" }
                0
            })
            .lineCap(.round)
            .lineJoin(.round)
            .lineColor(Exp(.get) { "color" })
            .lineWidth(Exp(.get) { "width" })
            .lineOpacity(Exp(.get) { "opacity" })
        if settings.style.isStandard3D {
            layer = layer.slot(.middle)
        }
        return layer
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
        if settings.style.isStandard3D {
            layer = layer.slot(.middle)
        }
        return layer
    }

    private func buildRouteFeatureCollection() -> FeatureCollection {
        var features: [MapboxMaps.Feature] = []
        for trip in visibleTrips {
            let colorHex = OTTheme.tripColorHex(for: trip, allYears: availableYears)
            let isFocused = focusedTripId == nil || focusedTripId == trip.id

            for seg in trip.segments {
                let coords = GeoMath.coordinates(from: seg)
                guard coords.count >= 2 else { continue }
                let isDashed = seg.straight || seg.mode == .plane || seg.mode == .ferry
                let width: Double = isFocused ? (isDashed ? 2.4 : 3.6) : 1.8
                let opacity: Double = isFocused ? (isDashed ? 0.82 : 0.92) : 0.32

                var feature = MapboxMaps.Feature(geometry: .lineString(LineString(coords)))
                feature.properties = [
                    "tripId": .string(trip.id),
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

    // MARK: - Trip Playback Map Layers & Annotations

    private func buildPlaybackLineFeatureCollection(points: [GeoPoint]) -> FeatureCollection {
        guard points.count >= 2 else { return FeatureCollection(features: []) }
        let coords = points.map(\.coordinate)
        let feature = MapboxMaps.Feature(geometry: .lineString(LineString(coords)))
        return FeatureCollection(features: [feature])
    }

    private func buildPlaybackStopsFeatureCollection(dots: [PlaybackStopDot]) -> FeatureCollection {
        let features: [MapboxMaps.Feature] = dots.map { dot in
            var f = MapboxMaps.Feature(geometry: .point(Point(dot.coordinate.coordinate)))
            f.properties = [
                "state": .string(dot.state.rawValue),
            ]
            return f
        }
        return FeatureCollection(features: features)
    }

    private func buildPlaybackPlannedLayer(colorHex: String) -> LineLayer {
        var layer = LineLayer(id: "ourtrips-playback-planned", source: "ourtrips-playback-planned")
            .lineCap(.round)
            .lineJoin(.round)
            .lineColor(StyleColor(UIColor(Color(hexString: colorHex, fallback: OTTheme.ink))))
            .lineWidth(2.2)
            .lineOpacity(0.32)
            .lineEmissiveStrength(1.0)
        layer.lineDasharray = .constant([1.4, 2.4])
        if settings.style.isStandard3D {
            layer = layer.slot(.middle)
        }
        return layer
    }

    private func buildPlaybackDrawnLayer(colorHex: String) -> LineLayer {
        var layer = LineLayer(id: "ourtrips-playback-drawn", source: "ourtrips-playback-drawn")
            .lineCap(.round)
            .lineJoin(.round)
            .lineColor(StyleColor(UIColor(Color(hexString: colorHex, fallback: OTTheme.ink))))
            .lineWidth(3.6)
            .lineOpacity(0.95)
            .lineEmissiveStrength(1.0)
        if settings.style.isStandard3D {
            layer = layer.slot(.middle)
        }
        return layer
    }

    private func buildPlaybackStopsLayer(colorHex: String) -> CircleLayer {
        let accentHex = colorHex.hasPrefix("#") ? colorHex : "#\(colorHex)"
        let paperHex = isMapDark ? "#1A1A18" : "#FDFDFC"
        var layer = CircleLayer(id: "ourtrips-playback-stops", source: "ourtrips-playback-stops")
            .circleColor(Exp(.match) {
                Exp(.get) { "state" }
                "upcoming"
                paperHex
                accentHex
            })
            .circleRadius(Exp(.match) {
                Exp(.get) { "state" }
                "current"
                7.5
                "visited"
                5.0
                4.5
            })
            .circleStrokeColor(Exp(.match) {
                Exp(.get) { "state" }
                "upcoming"
                accentHex
                paperHex
            })
            .circleStrokeWidth(2.0)
            .circleEmissiveStrength(1.0)
        if settings.style.isStandard3D {
            layer = layer.slot(.middle)
        }
        return layer
    }

    private func playbackVehicleHeadBadge(mode: RouteMode, colorHex: String) -> some View {
        let accent = Color(hexString: colorHex, fallback: OTTheme.ink)
        return ZStack {
            Circle()
                .fill(accent)
                .frame(width: 28, height: 28)
                .overlay(Circle().strokeBorder(.white, lineWidth: 2))
                .shadow(color: .black.opacity(0.28), radius: 6, y: 2)
            Image(systemName: mode.sfSymbol)
                .font(.system(size: 12, weight: .semibold))
                .foregroundStyle(.white)
        }
        .allowsHitTesting(false)
    }

    private func playbackPlaceLabelPill(text: String) -> some View {
        Text(text)
            .font(.caption.weight(.semibold))
            .foregroundStyle(OTTheme.ink)
            .lineLimit(1)
            .padding(.horizontal, 10)
            .padding(.vertical, 5)
            .background(OTTheme.surface.opacity(0.94), in: Capsule())
            .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 1))
            .shadow(color: .black.opacity(0.16), radius: 8, y: 3)
            .allowsHitTesting(false)
            .environment(\.colorScheme, isMapDark ? .dark : .light)
    }

    private func applyPlaybackCamera(in size: CGSize, isSlideTransition: Bool) {
        guard let playback = playbackOverlay else { return }
        let duration: Double = isSlideTransition ? 0.65 : 0.28
        let targetViewport: Viewport

        switch playback.cameraCommand {
        case .overview(let points):
            let coords = points.map(\.coordinate)
            targetViewport = fittedViewport(
                for: coords,
                in: size,
                bottomInset: playback.bottomInsetHint,
                maxZoom: 11.0
            )

        case .follow(let tip, let stretch, let heading, let flyover, _):
            let tipCoord = tip.coordinate
            let stretchCoords = stretch.map(\.coordinate)
            let isSpread = stretchCoords.contains {
                abs($0.latitude - tipCoord.latitude) > 1e-5 || abs($0.longitude - tipCoord.longitude) > 1e-5
            }

            // Mirror stretch points around tip so both departure & destination stay in frame (matching Web `camera.ts`)
            var mirrored: [CLLocationCoordinate2D] = [tipCoord]
            for c in stretchCoords {
                mirrored.append(c)
                mirrored.append(CLLocationCoordinate2D(
                    latitude: max(-85, min(85, 2 * tipCoord.latitude - c.latitude)),
                    longitude: max(-180, min(180, 2 * tipCoord.longitude - c.longitude))
                ))
            }

            let baseZoom: Double
            if isSpread {
                let rawZoom = computeZoom(for: mirrored, in: size, bottomInset: playback.bottomInsetHint, maxZoom: 13.0)
                baseZoom = flyover ? max(rawZoom, min(rawZoom + 0.5, 12.0)) : rawZoom
            } else {
                baseZoom = flyover ? 11.5 : 10.5
            }

            let pitch: CGFloat = flyover
                ? 54.0
                : settings.targetPitch(forZoom: baseZoom)
            let bearing: Double = flyover ? heading : 0

            // Shift center backward along the camera's screen-down direction so the moving tip sits comfortably above the bottom card
            let topInset: CGFloat = 100
            func mercatorY(_ lat: Double) -> Double {
                let clamped = max(-85.0, min(85.0, lat))
                let rad = clamped * .pi / 180.0
                return log(tan(.pi / 4.0 + rad / 2.0)) / .pi
            }
            let tipY = mercatorY(tipCoord.latitude)
            let baseShift = Double(playback.bottomInsetHint - topInset) / (2.0 * 512.0 * pow(2.0, baseZoom))
            let shiftScale = flyover ? 0.85 : 1.15
            let shift = baseShift * shiftScale
            let bearingRad = bearing * .pi / 180.0
            let shiftedY = max(-1.0, min(1.0, tipY - cos(bearingRad) * shift))
            let shiftedLng = max(-180.0, min(180.0, tipCoord.longitude - sin(bearingRad) * shift * 180.0))
            let centerLat = (2.0 * atan(exp(shiftedY * .pi)) - .pi / 2.0) * 180.0 / .pi
            let shiftedCenter = CLLocationCoordinate2D(latitude: centerLat, longitude: shiftedLng)

            targetViewport = .camera(
                center: shiftedCenter,
                zoom: baseZoom,
                bearing: bearing,
                pitch: pitch
            )
        }

        let animation: ViewportAnimation = isSlideTransition
            ? .easeInOut(duration: duration)
            : .linear(duration: 0.25)
        withViewportAnimation(animation) {
            viewport = targetViewport
        }
    }

    private func computeZoom(
        for coords: [CLLocationCoordinate2D],
        in size: CGSize,
        bottomInset: CGFloat,
        maxZoom: Double
    ) -> Double {
        guard let first = coords.first, coords.count >= 2 else { return min(maxZoom, 11.0) }
        let minLat = coords.map(\.latitude).min() ?? first.latitude
        let maxLat = coords.map(\.latitude).max() ?? first.latitude
        let minLng = coords.map(\.longitude).min() ?? first.longitude
        let maxLng = coords.map(\.longitude).max() ?? first.longitude

        let topInset: CGFloat = 100
        let sideInset: CGFloat = 44
        let availW = max(160.0, Double(size.width > 0 ? size.width : 390) - Double(sideInset * 2))
        let availH = max(160.0, Double(size.height > 0 ? size.height : 844) - Double(topInset + bottomInset))

        func mercatorY(_ lat: Double) -> Double {
            let clamped = max(-85.0, min(85.0, lat))
            let rad = clamped * .pi / 180.0
            return log(tan(.pi / 4.0 + rad / 2.0)) / .pi
        }

        let latFrac = max(abs(mercatorY(maxLat) - mercatorY(minLat)) / 2.0, 1e-6)
        let lngSpan = max(maxLng - minLng, 1e-6)
        let lngFrac = min(1.0, lngSpan / 360.0)

        let zoomX = log2(availW / (512.0 * lngFrac))
        let zoomY = log2(availH / (512.0 * latFrac))
        return max(1.8, min(maxZoom, min(zoomX, zoomY) - 0.35))
    }

    // MARK: - Camera Framing

    private func applyCameraTarget(in size: CGSize) {
        guard let target = cameraTarget else { return }
        switch target {
        case .place(let point):
            let zoom = 11.5
            withViewportAnimation(.easeInOut(duration: 0.6)) {
                viewport = .camera(
                    center: point.coordinate,
                    zoom: zoom,
                    bearing: 0,
                    pitch: settings.targetPitch(forZoom: zoom)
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
                    maxZoom: 12.0
                )
            }
        case .fitAll:
            pitchedByHand = false
            fitInitialCamera(in: size, animated: true)
        case .userLocation(let point):
            let zoom = 12.5
            withViewportAnimation(.easeInOut(duration: 0.65)) {
                viewport = .camera(
                    center: point.coordinate,
                    zoom: zoom,
                    bearing: 0,
                    pitch: settings.targetPitch(forZoom: zoom)
                )
            }
        }
    }

    private func fitInitialCamera(in size: CGSize, animated: Bool) {
        let targetPlaces: [PlaceDTO] = if selectedYear != nil {
            places.filter { activePlaceIds.contains($0.id) }
        } else {
            places
        }
        let sourcePlaces = targetPlaces.isEmpty ? places : targetPlaces

        let nextViewport: Viewport
        if sourcePlaces.isEmpty {
            let zoom = 3.4
            nextViewport = .camera(
                center: CLLocationCoordinate2D(latitude: 35.0, longitude: 105.0),
                zoom: zoom,
                bearing: 0,
                pitch: settings.targetPitch(forZoom: zoom)
            )
        } else {
            let coords = sourcePlaces.map { CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude) }
            nextViewport = fittedViewport(
                for: coords,
                in: size,
                bottomInset: 120,
                maxZoom: 11.0
            )
        }

        if animated {
            withViewportAnimation(.easeInOut(duration: 0.65)) {
                viewport = nextViewport
            }
        } else {
            viewport = nextViewport
        }
    }

    /// Computes a Mercator camera viewport that fits BOTH latitude and longitude spans cleanly
    /// within the available screen size and padding insets, paired with zoom-responsive pitch.
    private func fittedViewport(
        for coords: [CLLocationCoordinate2D],
        in size: CGSize,
        bottomInset: CGFloat,
        maxZoom: Double
    ) -> Viewport {
        guard let first = coords.first else {
            let zoom = 3.4
            return .camera(
                center: CLLocationCoordinate2D(latitude: 35.0, longitude: 105.0),
                zoom: zoom,
                bearing: 0,
                pitch: settings.targetPitch(forZoom: zoom)
            )
        }
        if coords.count == 1 {
            let zoom = min(maxZoom, 11.0)
            return .camera(
                center: first,
                zoom: zoom,
                bearing: 0,
                pitch: settings.targetPitch(forZoom: zoom)
            )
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
            pitch: settings.targetPitch(forZoom: computedZoom)
        )
    }
    #else
    var body: some View {
        EmptyView()
    }
    #endif
}
