import CoreLocation
import SwiftUI

/// Native interactive WGS-84 vector footprint map powered by bundled `cities.json` (370 Chinese cities).
/// Serves as the zero-token preview engine (matching Web's `MapStage`) and automatic fallback
/// whenever `effectiveMapboxToken` is empty or MapboxMaps SDK is not yet linked.
struct VectorFootprintMapView: View {
    let spaceKey: String
    let places: [PlaceDTO]
    let trips: [TripDTO]
    let moments: [MomentDTO]
    let selectedYear: Int?
    let availableYears: [Int]
    let showFog: Bool
    let showRoutes: Bool
    let fogWeights: [String: Int]
    let userLocation: CLLocationCoordinate2D?
    let selectedPlaceId: String?
    let selectedTripId: String?
    let playingTripId: String?
    let playbackOverlay: PlaybackMapOverlay?
    let isPickingCoordinate: Bool
    let cameraTarget: MapCameraTarget?
    let focusRevision: Int

    let onSelectPlace: (String) -> Void
    let onSelectTrip: (String) -> Void
    let onPickCoordinate: (CLLocationCoordinate2D) -> Void

    @State private var scale: CGFloat = 1.0
    @State private var lastScale: CGFloat = 1.0
    @State private var offset: CGSize = .zero
    @State private var lastOffset: CGSize = .zero
    @State private var playbackCameraReleased = false

    private var cityStore: CityRegionsStore { CityRegionsStore.shared }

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
        if showRoutes {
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

    private var effectiveFogWeights: [String: Int] {
        showFog ? fogWeights : [:]
    }

    private var baseBounds: (west: Double, east: Double, south: Double, north: Double) {
        var west = 73.5, east = 135.0, south = 18.0, north = 53.5
        if !places.isEmpty {
            let lngs = places.map(\.longitude)
            let lats = places.map(\.latitude)
            let minLng = lngs.min() ?? west
            let maxLng = lngs.max() ?? east
            let minLat = lats.min() ?? south
            let maxLat = lats.max() ?? north
            let padLng = max((maxLng - minLng) * 0.25, 2.5)
            let padLat = max((maxLat - minLat) * 0.25, 2.0)
            west = min(west, minLng - padLng)
            east = max(east, maxLng + padLng)
            south = min(south, minLat - padLat)
            north = max(north, maxLat + padLat)
        }
        return (west, east, south, north)
    }

    private func baseProject(lng: Double, lat: Double, in size: CGSize) -> CGPoint {
        let b = baseBounds
        let midLatRad = ((b.south + b.north) / 2.0) * .pi / 180.0
        let cosLat = max(0.25, cos(midLatRad))
        let spanX = max((b.east - b.west) * cosLat, 1.0)
        let spanY = max(b.north - b.south, 1.0)

        let pad: CGFloat = 24
        let availW = max(1, size.width - pad * 2)
        let availH = max(1, size.height - pad * 2)
        let baseScale = min(availW / spanX, availH / spanY)

        let contentW = spanX * baseScale
        let contentH = spanY * baseScale
        let baseX = (size.width - contentW) / 2 + (lng - b.west) * cosLat * baseScale
        let baseY = (size.height - contentH) / 2 + (b.north - lat) * baseScale
        return CGPoint(x: baseX, y: baseY)
    }

    private func project(lng: Double, lat: Double, in size: CGSize) -> CGPoint {
        let base = baseProject(lng: lng, lat: lat, in: size)
        let cx = size.width / 2
        let cy = size.height / 2
        let sx = (base.x - cx) * scale + cx + offset.width
        let sy = (base.y - cy) * scale + cy + offset.height
        return CGPoint(x: sx, y: sy)
    }

    private func unproject(point: CGPoint, in size: CGSize) -> CLLocationCoordinate2D {
        let b = baseBounds
        let midLatRad = ((b.south + b.north) / 2.0) * .pi / 180.0
        let cosLat = max(0.25, cos(midLatRad))
        let spanX = max((b.east - b.west) * cosLat, 1.0)
        let spanY = max(b.north - b.south, 1.0)

        let pad: CGFloat = 24
        let availW = max(1, size.width - pad * 2)
        let availH = max(1, size.height - pad * 2)
        let baseScale = min(availW / spanX, availH / spanY)

        let contentW = spanX * baseScale
        let contentH = spanY * baseScale

        let cx = size.width / 2
        let cy = size.height / 2
        let baseX = (point.x - offset.width - cx) / scale + cx
        let baseY = (point.y - offset.height - cy) / scale + cy

        let lng = b.west + (baseX - (size.width - contentW) / 2) / (cosLat * baseScale)
        let lat = b.north - (baseY - (size.height - contentH) / 2) / baseScale
        return CLLocationCoordinate2D(
            latitude: max(-85, min(85, lat)),
            longitude: max(-180, min(180, lng))
        )
    }

    private func coverMedia(for placeId: String) -> MediaDTO? {
        moments.first(where: { $0.placeId == placeId && !$0.media.isEmpty })?.media.first
    }

    private func momentCount(for placeId: String) -> Int {
        moments.filter { $0.placeId == placeId }.count
    }

    var body: some View {
        GeometryReader { geo in
            let size = geo.size
            let weights = effectiveFogWeights
            let maxWeight = Double(max(1, weights.values.max() ?? 1))

            ZStack {
                OTTheme.background.ignoresSafeArea()

                // Cartographic Canvas: graticule, cities, fog-of-war fills, trip routes or animated playback route
                Canvas { context, canvasSize in
                    drawGraticule(in: &context, size: canvasSize)
                    drawCities(in: &context, size: canvasSize, weights: weights, maxWeight: maxWeight)
                    if let playback = playbackOverlay {
                        drawPlaybackOverlay(playback, in: &context, size: canvasSize)
                    } else {
                        drawRoutes(in: &context, size: canvasSize)
                    }
                }
                .contentShape(Rectangle())
                .accessibilityIdentifier("map.vectorCanvas")
                .gesture(
                    DragGesture(minimumDistance: 4)
                        .onChanged { value in
                            if playbackOverlay != nil {
                                playbackCameraReleased = true
                            }
                            offset = CGSize(
                                width: lastOffset.width + value.translation.width,
                                height: lastOffset.height + value.translation.height
                            )
                        }
                        .onEnded { _ in
                            lastOffset = offset
                        }
                )
                .simultaneousGesture(
                    MagnifyGesture()
                        .onChanged { value in
                            if playbackOverlay != nil {
                                playbackCameraReleased = true
                            }
                            scale = max(0.75, min(16.0, lastScale * value.magnification))
                        }
                        .onEnded { _ in
                            lastScale = scale
                        }
                )
                .onTapGesture(count: 2) {
                    withAnimation(.spring(duration: 0.3)) {
                        if scale > 2.2 {
                            scale = 1.0
                            lastScale = 1.0
                            offset = .zero
                            lastOffset = .zero
                        } else {
                            scale = min(10.0, scale * 2.0)
                            lastScale = scale
                        }
                    }
                }
                .onTapGesture(count: 1) { location in
                    if isPickingCoordinate {
                        let coord = unproject(point: location, in: size)
                        onPickCoordinate(coord)
                    } else if playbackOverlay == nil, let tappedTripId = hitTestTripRoute(at: location, in: size) {
                        onSelectTrip(tappedTripId)
                    }
                }

                // Playback Moving Vehicle Head + Active Stop Place Label
                if let playback = playbackOverlay {
                    if let label = playback.activeStopLabel {
                        let pt = project(lng: label.coordinate.longitude, lat: label.coordinate.latitude, in: size)
                        if pt.x > -80 && pt.x < size.width + 80 && pt.y > -40 && pt.y < size.height + 40 {
                            Text(label.text)
                                .font(.caption.weight(.semibold))
                                .foregroundStyle(OTTheme.ink)
                                .lineLimit(1)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 5)
                                .background(OTTheme.surface.opacity(0.94), in: Capsule())
                                .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 1))
                                .shadow(color: .black.opacity(0.14), radius: 8, y: 3)
                                .position(x: pt.x, y: pt.y - 26)
                                .allowsHitTesting(false)
                                .zIndex(22)
                        }
                    }

                    if let tip = playback.activeTip {
                        let pt = project(lng: tip.longitude, lat: tip.latitude, in: size)
                        if pt.x > -40 && pt.x < size.width + 40 && pt.y > -40 && pt.y < size.height + 40 {
                            let accent = Color(hexString: playback.tripColorHex, fallback: OTTheme.ink)
                            ZStack {
                                Circle()
                                    .fill(accent)
                                    .frame(width: 28, height: 28)
                                    .overlay(Circle().strokeBorder(.white, lineWidth: 2))
                                    .shadow(color: .black.opacity(0.24), radius: 6, y: 2)
                                Image(systemName: playback.activeMode.sfSymbol)
                                    .font(.system(size: 12, weight: .semibold))
                                    .foregroundStyle(.white)
                            }
                            .position(x: pt.x, y: pt.y)
                            .allowsHitTesting(false)
                            .zIndex(25)
                        }
                    }
                } else {
                    // User current GPS location indicator
                    if let userLocation {
                        let pt = project(lng: userLocation.longitude, lat: userLocation.latitude, in: size)
                        if pt.x > -40 && pt.x < size.width + 40 && pt.y > -40 && pt.y < size.height + 40 {
                            ZStack {
                                Circle()
                                    .fill(OTTheme.accent.opacity(0.22))
                                    .frame(width: 28, height: 28)
                                Circle()
                                    .fill(OTTheme.accent)
                                    .frame(width: 12, height: 12)
                                    .overlay(Circle().strokeBorder(.white, lineWidth: 2))
                                    .shadow(color: .black.opacity(0.2), radius: 3, y: 1)
                            }
                            .position(x: pt.x, y: pt.y)
                            .allowsHitTesting(false)
                            .zIndex(15)
                        }
                    }

                    // Place Pins overlay (colored by visit year to match Mapbox, Web & year legend)
                    ForEach(visiblePlaces) { place in
                        let pt = project(lng: place.longitude, lat: place.latitude, in: size)
                        if pt.x > -80 && pt.x < size.width + 80 && pt.y > -80 && pt.y < size.height + 80 {
                            let isDimmed = selectedYear != nil && !activePlaceIds.contains(place.id)
                            let accent = OTTheme.placeYearColor(
                                for: place.id,
                                moments: moments,
                                trips: trips,
                                allYears: availableYears,
                                selectedYear: selectedYear
                            )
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
                                    accentColor: accent,
                                    isSelected: selectedPlaceId == place.id,
                                    isDimmed: isDimmed,
                                    showLabel: scale >= 1.2 || selectedPlaceId == place.id || places.count <= 14
                                )
                            }
                            .buttonStyle(.plain)
                            .accessibilityIdentifier("map.pin.\(place.id)")
                            .position(x: pt.x, y: pt.y - 14)
                            .zIndex(selectedPlaceId == place.id ? 20 : 5)
                        }
                    }
                }
            }
            .onChange(of: focusRevision) { _, _ in
                applyCameraTarget(in: size)
            }
            .onChange(of: playbackOverlay?.slideChangeRevision) { _, _ in
                playbackCameraReleased = false
                applyPlaybackCamera(in: size, isSlideTransition: true)
            }
            .onChange(of: playbackOverlay?.cameraCommandRevision) { _, _ in
                guard !playbackCameraReleased else { return }
                applyPlaybackCamera(in: size, isSlideTransition: false)
            }
            .onChange(of: spaceKey) { _, _ in
                scale = 1.0
                lastScale = 1.0
                offset = .zero
                lastOffset = .zero
            }
            .onAppear {
                if cameraTarget != nil && focusRevision > 0 {
                    applyCameraTarget(in: size)
                }
            }
        }
        .ignoresSafeArea()
    }

    private func applyCameraTarget(in size: CGSize) {
        guard let target = cameraTarget, size.width > 0, size.height > 0 else { return }
        switch target {
        case .place(let point):
            center(on: point.coordinate, in: size, targetScale: max(scale, 3.2))
        case .routeBounds(let points):
            fitRouteBounds(points.map(\.coordinate), in: size)
        case .fitAll:
            withAnimation(.spring(duration: 0.45)) {
                scale = 1.0
                lastScale = 1.0
                offset = .zero
                lastOffset = .zero
            }
        case .userLocation(let point):
            center(on: point.coordinate, in: size, targetScale: max(scale, 3.6))
        }
    }

    private func center(on coord: CLLocationCoordinate2D, in size: CGSize, targetScale: CGFloat) {
        let basePt = baseProject(lng: coord.longitude, lat: coord.latitude, in: size)
        let cx = size.width / 2
        let cy = size.height / 2
        let newOffset = CGSize(
            width: -(basePt.x - cx) * targetScale,
            height: -(basePt.y - cy) * targetScale - 40
        )
        withAnimation(.spring(duration: 0.45)) {
            scale = targetScale
            lastScale = targetScale
            offset = newOffset
            lastOffset = newOffset
        }
    }

    private func fitRouteBounds(_ coords: [CLLocationCoordinate2D], in size: CGSize) {
        guard !coords.isEmpty else { return }
        if coords.count == 1 {
            center(on: coords[0], in: size, targetScale: max(scale, 3.2))
            return
        }
        let basePts = coords.map { baseProject(lng: $0.longitude, lat: $0.latitude, in: size) }
        guard let minX = basePts.map(\.x).min(),
              let maxX = basePts.map(\.x).max(),
              let minY = basePts.map(\.y).min(),
              let maxY = basePts.map(\.y).max() else {
            return
        }

        let spanX = max(maxX - minX, 18)
        let spanY = max(maxY - minY, 18)
        let topPad: CGFloat = 110
        let bottomPad: CGFloat = max(230, size.height * 0.38)
        let sidePad: CGFloat = 44
        let availW = max(120, size.width - sidePad * 2)
        let availH = max(140, size.height - topPad - bottomPad)

        let rawScale = min(availW / spanX, availH / spanY) * 0.88
        let targetScale = max(0.85, min(10.0, rawScale))

        let midX = (minX + maxX) / 2
        let midY = (minY + maxY) / 2
        let cx = size.width / 2
        let cy = size.height / 2
        let visibleCenterY = topPad + availH / 2
        let newOffset = CGSize(
            width: -(midX - cx) * targetScale,
            height: -(midY - cy) * targetScale + (visibleCenterY - cy)
        )

        withAnimation(.spring(duration: 0.5)) {
            scale = targetScale
            lastScale = targetScale
            offset = newOffset
            lastOffset = newOffset
        }
    }

    private func drawGraticule(in context: inout GraphicsContext, size: CGSize) {
        var path = Path()
        for lng in stride(from: 70.0, through: 140.0, by: 10.0) {
            let p1 = project(lng: lng, lat: 15, in: size)
            let p2 = project(lng: lng, lat: 55, in: size)
            path.move(to: p1)
            path.addLine(to: p2)
        }
        for lat in stride(from: 15.0, through: 55.0, by: 10.0) {
            let p1 = project(lng: 70, lat: lat, in: size)
            let p2 = project(lng: 140, lat: lat, in: size)
            path.move(to: p1)
            path.addLine(to: p2)
        }
        context.stroke(path, with: .color(OTTheme.border.opacity(0.45)), lineWidth: 0.6)
    }

    private func drawCities(in context: inout GraphicsContext, size: CGSize, weights: [String: Int], maxWeight: Double) {
        let outlineColor = OTTheme.border
        let unlitFill = OTTheme.inlineFill.opacity(0.65)

        for city in cityStore.cities {
            let topLeft = project(lng: city.west, lat: city.north, in: size)
            let bottomRight = project(lng: city.east, lat: city.south, in: size)
            if bottomRight.x < -20 || topLeft.x > size.width + 20 || bottomRight.y < -20 || topLeft.y > size.height + 20 {
                continue
            }

            var path = Path()
            for poly in city.polygons {
                for ring in poly where ring.count >= 3 {
                    let first = project(lng: ring[0].0, lat: ring[0].1, in: size)
                    path.move(to: first)
                    for i in 1..<ring.count {
                        path.addLine(to: project(lng: ring[i].0, lat: ring[i].1, in: size))
                    }
                    path.closeSubpath()
                }
            }

            if let weight = weights[city.id], weight > 0 {
                let intensity = 0.22 + 0.52 * sqrt(Double(weight) / maxWeight)
                context.fill(path, with: .color(Color(hex: 0x3B82F6, alpha: intensity)))
                context.stroke(path, with: .color(Color(hex: 0x3B82F6, alpha: 0.45)), lineWidth: 0.8)
            } else {
                context.fill(path, with: .color(unlitFill))
                context.stroke(path, with: .color(outlineColor), lineWidth: 0.6)
            }
        }
    }

    private func hitTestTripRoute(at location: CGPoint, in size: CGSize) -> String? {
        var bestTripId: String?
        var bestDist: CGFloat = 18

        for trip in visibleTrips {
            for seg in trip.segments {
                let coords = GeoMath.coordinates(from: seg)
                guard coords.count >= 2 else { continue }
                var prev = project(lng: coords[0].longitude, lat: coords[0].latitude, in: size)
                for coord in coords.dropFirst() {
                    let next = project(lng: coord.longitude, lat: coord.latitude, in: size)
                    let dist = GeoMath.pointToSegmentDistance(location, prev, next)
                    if dist < bestDist {
                        bestDist = dist
                        bestTripId = trip.id
                    }
                    prev = next
                }
            }
        }
        return bestTripId
    }

    private func drawRoutes(in context: inout GraphicsContext, size: CGSize) {
        for trip in visibleTrips {
            let color = OTTheme.tripColor(for: trip, allYears: availableYears)
            let isFocused = focusedTripId == nil || focusedTripId == trip.id

            for seg in trip.segments {
                let coords = GeoMath.coordinates(from: seg)
                guard coords.count >= 2 else { continue }
                var path = Path()
                let first = project(lng: coords[0].longitude, lat: coords[0].latitude, in: size)
                path.move(to: first)
                for coord in coords.dropFirst() {
                    path.addLine(to: project(lng: coord.longitude, lat: coord.latitude, in: size))
                }

                let isDashed = seg.straight || seg.mode == .plane || seg.mode == .ferry
                let style = StrokeStyle(
                    lineWidth: isFocused ? (isDashed ? 2.0 : 2.8) : 1.5,
                    lineCap: .round,
                    lineJoin: .round,
                    dash: isDashed ? [6, 5] : []
                )
                context.stroke(path, with: .color(color.opacity(isFocused ? 0.9 : 0.3)), style: style)
            }
        }
    }

    private func drawPlaybackOverlay(_ playback: PlaybackMapOverlay, in context: inout GraphicsContext, size: CGSize) {
        let color = Color(hexString: playback.tripColorHex, fallback: OTTheme.ink)

        // 1. Full planned route (subtle dashed preview)
        if playback.plannedRoute.count >= 2 {
            var plannedPath = Path()
            let first = project(lng: playback.plannedRoute[0].longitude, lat: playback.plannedRoute[0].latitude, in: size)
            plannedPath.move(to: first)
            for pt in playback.plannedRoute.dropFirst() {
                plannedPath.addLine(to: project(lng: pt.longitude, lat: pt.latitude, in: size))
            }
            let plannedStyle = StrokeStyle(lineWidth: 2.2, lineCap: .round, lineJoin: .round, dash: [4, 6])
            context.stroke(plannedPath, with: .color(color.opacity(0.32)), style: plannedStyle)
        }

        // 2. Drawn route up to current tip (bold solid)
        if playback.drawnRoute.count >= 2 {
            var drawnPath = Path()
            let first = project(lng: playback.drawnRoute[0].longitude, lat: playback.drawnRoute[0].latitude, in: size)
            drawnPath.move(to: first)
            for pt in playback.drawnRoute.dropFirst() {
                drawnPath.addLine(to: project(lng: pt.longitude, lat: pt.latitude, in: size))
            }
            let drawnStyle = StrokeStyle(lineWidth: 3.4, lineCap: .round, lineJoin: .round)
            context.stroke(drawnPath, with: .color(color.opacity(0.95)), style: drawnStyle)
        }

        // 3. Stop dots (upcoming / visited / current)
        for dot in playback.stopDots {
            let pt = project(lng: dot.coordinate.longitude, lat: dot.coordinate.latitude, in: size)
            let radius: CGFloat = switch dot.state {
            case .current: 7.5
            case .visited: 5.0
            case .upcoming: 4.5
            }
            if dot.state == .current {
                let halo = CGRect(x: pt.x - 13, y: pt.y - 13, width: 26, height: 26)
                context.fill(Path(ellipseIn: halo), with: .color(color.opacity(0.22)))
            }
            let rect = CGRect(x: pt.x - radius, y: pt.y - radius, width: radius * 2, height: radius * 2)
            let circle = Path(ellipseIn: rect)
            let fillColor: Color = dot.state == .upcoming ? OTTheme.surface : color
            let strokeColor: Color = dot.state == .upcoming ? color : OTTheme.surface
            context.fill(circle, with: .color(fillColor))
            context.stroke(circle, with: .color(strokeColor), lineWidth: 2)
        }
    }

    private func applyPlaybackCamera(in size: CGSize, isSlideTransition: Bool) {
        guard let playback = playbackOverlay, size.width > 0, size.height > 0 else { return }
        let bottomPad = max(140, min(size.height * 0.52, playback.bottomInsetHint))
        let topPad: CGFloat = 96

        switch playback.cameraCommand {
        case .overview(let points):
            fitPlaybackCoords(points.map(\.coordinate), in: size, topPad: topPad, bottomPad: bottomPad, duration: 0.5)

        case .follow(let tip, let stretch, _, _, _):
            let tipCoord = tip.coordinate
            let stretchCoords = stretch.map(\.coordinate)
            let isSpread = stretchCoords.contains {
                abs($0.latitude - tipCoord.latitude) > 1e-5 || abs($0.longitude - tipCoord.longitude) > 1e-5
            }
            if isSpread {
                var mirrored: [CLLocationCoordinate2D] = [tipCoord]
                for c in stretchCoords {
                    mirrored.append(c)
                    mirrored.append(CLLocationCoordinate2D(
                        latitude: max(-85, min(85, 2 * tipCoord.latitude - c.latitude)),
                        longitude: max(-180, min(180, 2 * tipCoord.longitude - c.longitude))
                    ))
                }
                fitPlaybackCoords(mirrored, in: size, topPad: topPad, bottomPad: bottomPad, duration: isSlideTransition ? 0.5 : 0.25)
            } else {
                let basePt = baseProject(lng: tipCoord.longitude, lat: tipCoord.latitude, in: size)
                let targetScale = max(scale, 3.2)
                let cx = size.width / 2
                let cy = size.height / 2
                let visibleCenterY = topPad + max(80, size.height - topPad - bottomPad) / 2
                let newOffset = CGSize(
                    width: -(basePt.x - cx) * targetScale,
                    height: -(basePt.y - cy) * targetScale + (visibleCenterY - cy)
                )
                withAnimation(.easeInOut(duration: isSlideTransition ? 0.45 : 0.25)) {
                    scale = targetScale
                    lastScale = targetScale
                    offset = newOffset
                    lastOffset = newOffset
                }
            }
        }
    }

    private func fitPlaybackCoords(
        _ coords: [CLLocationCoordinate2D],
        in size: CGSize,
        topPad: CGFloat,
        bottomPad: CGFloat,
        duration: Double
    ) {
        guard !coords.isEmpty else { return }
        let basePts = coords.map { baseProject(lng: $0.longitude, lat: $0.latitude, in: size) }
        guard let minX = basePts.map(\.x).min(),
              let maxX = basePts.map(\.x).max(),
              let minY = basePts.map(\.y).min(),
              let maxY = basePts.map(\.y).max() else {
            return
        }

        let spanX = max(maxX - minX, 18)
        let spanY = max(maxY - minY, 18)
        let sidePad: CGFloat = 44
        let availW = max(120, size.width - sidePad * 2)
        let availH = max(120, size.height - topPad - bottomPad)

        let rawScale = min(availW / spanX, availH / spanY) * 0.85
        let targetScale = max(0.85, min(10.0, rawScale))

        let midX = (minX + maxX) / 2
        let midY = (minY + maxY) / 2
        let cx = size.width / 2
        let cy = size.height / 2
        let visibleCenterY = topPad + availH / 2
        let newOffset = CGSize(
            width: -(midX - cx) * targetScale,
            height: -(midY - cy) * targetScale + (visibleCenterY - cy)
        )

        withAnimation(.easeInOut(duration: duration)) {
            scale = targetScale
            lastScale = targetScale
            offset = newOffset
            lastOffset = newOffset
        }
    }
}
