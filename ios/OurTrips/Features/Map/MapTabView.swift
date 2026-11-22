import CoreLocation
import SwiftUI
import UIKit

/// Primary Map tab with full-bleed Mapbox / Vector Footprint canvas,
/// floating iOS 26 Liquid Glass chrome, Web-aligned Map Settings sheet,
/// reset view / GPS locate / screenshot export, and Apple Maps-style multi-detent detail sheets.
struct MapTabView: View {
    private struct ScreenshotSharePayload: Identifiable {
        let id = UUID()
        let image: UIImage
    }

    @Environment(AppState.self) private var appState
    @Environment(\.colorScheme) private var colorScheme

    @State private var sheetDetent: PresentationDetent = .medium
    @State private var settingsDetent: PresentationDetent = .medium
    @State private var locationController = MapLocationController()
    @State private var screenshotRequestID = 0
    @State private var isCapturingScreenshot = false
    @State private var screenshotSharePayload: ScreenshotSharePayload? = nil

    // Lightweight Trip Playback state
    @State private var playIndex: Int = 0
    @State private var isPlaying: Bool = true
    @State private var playSpeed: Int = 1 // 1, 2, 4

    private var useMapboxEngine: Bool {
        guard let token = appState.snapshot?.effectiveMapboxToken.trimmingCharacters(in: .whitespacesAndNewlines),
              !token.isEmpty else {
            return false
        }
        return MapboxTravelMapView.isSDKLinked
    }

    private var isMapCanvasDark: Bool {
        if useMapboxEngine {
            return appState.mapSettings.isMapDark(systemDark: colorScheme == .dark)
        }
        return colorScheme == .dark
    }

    private var selectedPlaceId: String? {
        if case .place(let pid) = appState.mapSelection { return pid }
        return nil
    }

    private var selectedTripId: String? {
        if case .trip(let tid) = appState.mapSelection { return tid }
        return nil
    }

    private var playingTrip: TripDTO? {
        guard let tid = appState.playingTripId else { return nil }
        return appState.tripsById[tid]
    }

    private var playingStops: [MomentDTO] {
        guard let trip = playingTrip else { return [] }
        let idSet = Set(trip.momentIds)
        return (appState.snapshot?.moments ?? [])
            .filter { idSet.contains($0.id) }
            .sorted { $0.occurredAt < $1.occurredAt }
    }

    private var currentPlaybackStop: MomentDTO? {
        guard !playingStops.isEmpty else { return nil }
        let clamped = max(0, min(playIndex, playingStops.count - 1))
        return playingStops[clamped]
    }

    private var effectiveSelectedPlaceId: String? {
        if playingTrip != nil {
            return currentPlaybackStop?.placeId
        }
        return selectedPlaceId
    }

    /// Weighted city Fog of War result aligned with Web (`TripMapHost.tsx`: weight = max(1, momentCount)).
    private var fogResult: FogOfWarResult {
        guard let snapshot = appState.snapshot else {
            return FogOfWarResult(citiesCount: 0, provincesCount: 0, weights: [:], topCities: [])
        }
        let year = appState.mapSelectedYear
        var momentCountsByPlace: [String: Int] = [:]
        var activeIds = Set<String>()

        for m in snapshot.moments {
            if let year, Int(m.dateKey.prefix(4)) != year { continue }
            if let pid = m.placeId {
                momentCountsByPlace[pid, default: 0] += 1
                activeIds.insert(pid)
            }
        }
        if let year {
            for t in snapshot.trips {
                let sy = Int(t.startDate.prefix(4)) ?? 0
                let ey = Int(t.endDate.prefix(4)) ?? 0
                if sy <= year && ey >= year {
                    activeIds.formUnion(t.placeIds)
                }
            }
        }

        let weighted: [(coordinate: CLLocationCoordinate2D, weight: Int)] = snapshot.places
            .filter { year == nil || activeIds.contains($0.id) }
            .map { place in
                let coord = CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude)
                return (coord, max(1, momentCountsByPlace[place.id] ?? 0))
            }

        return CityRegionsStore.shared.computeFogOfWar(weightedCoordinates: weighted)
    }

    var body: some View {
        @Bindable var state = appState

        ZStack {
            if let snapshot = appState.snapshot {
                if useMapboxEngine {
                    MapboxTravelMapView(
                        spaceKey: snapshot.space.slug,
                        mapboxToken: snapshot.effectiveMapboxToken,
                        places: snapshot.places,
                        trips: snapshot.trips,
                        moments: snapshot.moments,
                        selectedYear: appState.mapSelectedYear,
                        availableYears: appState.availableYears,
                        settings: appState.mapSettings,
                        fogWeights: fogResult.weights,
                        showUserLocationPuck: locationController.hasLocatedOnce,
                        selectedPlaceId: effectiveSelectedPlaceId,
                        selectedTripId: selectedTripId,
                        playingTripId: appState.playingTripId,
                        isPickingCoordinate: appState.isPickingCoordinate,
                        cameraTarget: appState.mapCameraTarget,
                        focusRevision: appState.mapFocusRevision,
                        screenshotRequestID: screenshotRequestID,
                        onSelectPlace: { pid in
                            sheetDetent = .medium
                            appState.showingMapSettings = false
                            appState.stopTripPlayback()
                            appState.mapSelection = .place(pid)
                        },
                        onSelectTrip: { tid in
                            sheetDetent = .medium
                            appState.showingMapSettings = false
                            appState.openTripOnMap(tid)
                        },
                        onPickCoordinate: { coord in
                            appState.finishPickCoordinate(latitude: coord.latitude, longitude: coord.longitude)
                        },
                        onScreenshotCaptured: { rawImage in
                            handleCapturedMapImage(rawImage, snapshot: snapshot, isMapbox: true)
                        }
                    )
                } else {
                    VectorFootprintMapView(
                        spaceKey: snapshot.space.slug,
                        places: snapshot.places,
                        trips: snapshot.trips,
                        moments: snapshot.moments,
                        selectedYear: appState.mapSelectedYear,
                        availableYears: appState.availableYears,
                        showFog: appState.mapSettings.showFog,
                        showRoutes: appState.mapSettings.showRoutes,
                        fogWeights: fogResult.weights,
                        userLocation: locationController.lastCoordinate,
                        selectedPlaceId: effectiveSelectedPlaceId,
                        selectedTripId: selectedTripId,
                        playingTripId: appState.playingTripId,
                        isPickingCoordinate: appState.isPickingCoordinate,
                        cameraTarget: appState.mapCameraTarget,
                        focusRevision: appState.mapFocusRevision,
                        onSelectPlace: { pid in
                            sheetDetent = .medium
                            appState.showingMapSettings = false
                            appState.stopTripPlayback()
                            appState.mapSelection = .place(pid)
                        },
                        onSelectTrip: { tid in
                            sheetDetent = .medium
                            appState.showingMapSettings = false
                            appState.openTripOnMap(tid)
                        },
                        onPickCoordinate: { coord in
                            appState.finishPickCoordinate(latitude: coord.latitude, longitude: coord.longitude)
                        }
                    )
                }
            } else {
                OTTheme.background.ignoresSafeArea()
                SpaceLoadingPlaceholderView(
                    loadingMessage: String(localized: "加载空间地图…"),
                    errorMessage: appState.snapshotLoadError
                ) {
                    Task { await appState.refreshSnapshot() }
                }
            }

            // Empty space editorial welcome card (matching Web MapStage empty overlay)
            if let snapshot = appState.snapshot,
               snapshot.places.isEmpty,
               !appState.isPickingCoordinate,
               playingTrip == nil {
                emptySpaceWelcomeCard
                    .padding(.horizontal, 28)
                    .environment(\.colorScheme, isMapCanvasDark ? .dark : .light)
            }

            // Floating Liquid Glass Chrome (adapts scheme to active map lighting for crisp contrast)
            VStack(spacing: 10) {
                topGlassBar

                if appState.isPickingCoordinate {
                    coordinatePickBanner
                } else if !useMapboxEngine, let snapshot = appState.snapshot {
                    fallbackStatusChip(hasToken: !snapshot.effectiveMapboxToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                }

                Spacer()

                if let trip = playingTrip, let stop = currentPlaybackStop {
                    tripPlaybackCard(trip: trip, stop: stop)
                        .transition(.move(edge: .bottom).combined(with: .opacity))
                } else if !appState.isPickingCoordinate {
                    bottomControlsBar
                        .opacity(appState.mapSelection == nil ? 1 : 0)
                        .allowsHitTesting(appState.mapSelection == nil)
                        .animation(.easeOut(duration: 0.2), value: appState.mapSelection != nil)
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 6)
            .padding(.bottom, 12)
            .environment(\.colorScheme, isMapCanvasDark ? .dark : .light)
        }
        .onChange(of: appState.playingTripId) { _, newTripId in
            guard newTripId != nil else { return }
            let stops = playingStops
            guard !stops.isEmpty else {
                appState.stopTripPlayback()
                return
            }
            playIndex = max(0, min(appState.playbackStartIndex, stops.count - 1))
            isPlaying = true
            focusCameraOnPlaybackStop()
        }
        .onChange(of: playIndex) { _, _ in
            if playingTrip != nil {
                focusCameraOnPlaybackStop()
            }
        }
        .task(id: "\(appState.playingTripId ?? "")-\(playIndex)-\(isPlaying)-\(playSpeed)") {
            guard playingTrip != nil, isPlaying, !playingStops.isEmpty else { return }
            let delay = 4.2 / Double(max(1, playSpeed))
            try? await Task.sleep(for: .seconds(delay))
            guard !Task.isCancelled, playingTrip != nil, isPlaying else { return }
            if playIndex < playingStops.count - 1 {
                withAnimation(.easeInOut(duration: 0.25)) {
                    playIndex += 1
                }
            } else {
                isPlaying = false
            }
        }
        .sheet(item: $state.mapSelection) { selection in
            mapDetailSheet(for: selection)
                .appGlobalModals(isActive: true)
                .presentationDetents([.height(240), .medium, .large], selection: $sheetDetent)
                .presentationBackgroundInteraction(.enabled(upThrough: .medium))
                .presentationDragIndicator(.visible)
                .presentationCornerRadius(28)
        }
        .sheet(isPresented: $state.showingMapSettings) {
            MapSettingsSheet(
                useMapboxEngine: useMapboxEngine,
                fogResult: fogResult,
                isCapturingScreenshot: isCapturingScreenshot,
                onRequestScreenshot: requestScreenshot
            )
            .presentationDetents([.medium, .large], selection: $settingsDetent)
            .presentationBackgroundInteraction(.enabled(upThrough: .medium))
            .presentationDragIndicator(.visible)
            .presentationCornerRadius(28)
        }
        .sheet(item: $screenshotSharePayload) { payload in
            MapShareActivitySheet(items: [payload.image])
                .ignoresSafeArea()
        }
    }

    // MARK: - Top Floating Liquid Glass Bar

    private var topGlassBar: some View {
        GlassEffectContainer(spacing: 10) {
            HStack(spacing: 8) {
                SpaceSwitcherMenu()

                Spacer(minLength: 4)

                Button {
                    appState.openNewMoment(
                        defaultPlaceId: selectedPlaceId,
                        defaultTripId: selectedTripId
                    )
                } label: {
                    Label("记一笔", systemImage: "square.and.pencil")
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(OTTheme.background)
                        .padding(.horizontal, 13)
                        .frame(height: 38)
                        .glassEffect(.regular.tint(OTTheme.ink).interactive(), in: .capsule)
                }
                .buttonStyle(.plain)
                .disabled(!appState.isActiveSpaceReady)
                .opacity(appState.isActiveSpaceReady ? 1 : 0.45)
                .accessibilityIdentifier("map.newMomentButton")

                UserAvatarMenu()
            }
        }
    }

    // MARK: - Coordinate Picking Banner

    private var coordinatePickBanner: some View {
        HStack(spacing: 10) {
            Image(systemName: "scope")
                .font(.subheadline.weight(.semibold))
                .foregroundStyle(OTTheme.accent)
            Text("轻点地图任意位置选取坐标")
                .font(.footnote.weight(.medium))
                .foregroundStyle(OTTheme.ink)
            Button("取消") {
                appState.cancelPickCoordinate()
            }
            .font(.footnote.weight(.semibold))
            .foregroundStyle(OTTheme.danger)
        }
        .padding(.horizontal, 16)
        .padding(.vertical, 10)
        .glassEffect(.regular.interactive(), in: .capsule)
        .shadow(color: .black.opacity(0.08), radius: 10, y: 3)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("map.coordinatePickBanner")
    }

    // MARK: - Fallback / Mapbox Status Chip

    @ViewBuilder
    private func fallbackStatusChip(hasToken: Bool) -> some View {
        HStack(spacing: 6) {
            Image(systemName: "map")
                .font(.caption2)
                .foregroundStyle(OTTheme.inkSecondary)
            if hasToken && !MapboxTravelMapView.isSDKLinked {
                Text("矢量足迹预览 · 在 Xcode 接入 MapboxMaps SPM 后自动启用 3D 地图")
                    .font(.caption2)
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(1)
            } else {
                Text("矢量足迹预览模式")
                    .font(.caption2)
                    .foregroundStyle(OTTheme.inkSecondary)
                Button("配置 Mapbox Token") {
                    appState.openSpaceSettings(tab: .general)
                }
                .font(.caption2.weight(.semibold))
                .foregroundStyle(OTTheme.ink)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .glassEffect(.regular.interactive(), in: .capsule)
    }

    // MARK: - Bottom Floating Controls (Fog Badge + Year Filter + Utility Stack)

    private var bottomControlsBar: some View {
        HStack(alignment: .bottom, spacing: 10) {
            VStack(alignment: .leading, spacing: 8) {
                if appState.mapSettings.showFog && appState.snapshot != nil {
                    HStack(spacing: 5) {
                        Image(systemName: "cloud.fog")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(OTTheme.accent)
                        Text(String(localized: "已点亮 \(fogResult.provincesCount) 省 · \(fogResult.citiesCount) 城"))
                            .font(.caption2.monospaced().weight(.medium))
                            .foregroundStyle(OTTheme.ink)
                    }
                    .padding(.horizontal, 11)
                    .padding(.vertical, 6)
                    .glassEffect(.regular, in: .capsule)
                    .accessibilityIdentifier("map.fogStatsBadge")
                }

                // Unified Year Filter Pill Strip (with year color dots matching pins & default routes)
                if !appState.availableYears.isEmpty {
                    YearFilterBar(
                        years: appState.availableYears,
                        selectedYear: appState.mapSelectedYear,
                        allTitle: String(localized: "全部"),
                        showYearDots: true,
                        allowToggleOff: true
                    ) { yr in
                        appState.mapSelectedYear = yr
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)

            // Right Vertical Liquid Glass Map Utility Stack (aligned with Web's reset / locate / settings + refresh)
            GlassEffectContainer(spacing: 8) {
                VStack(spacing: 8) {
                    // Reset View (回到初始视图)
                    Button {
                        appState.resetMapView()
                    } label: {
                        Image(systemName: "house")
                            .font(.system(size: 15, weight: .medium))
                            .foregroundStyle(OTTheme.ink)
                            .frame(width: 40, height: 40)
                            .contentShape(.circle)
                            .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                    .disabled(appState.snapshot == nil)
                    .accessibilityLabel("回到初始视图")
                    .accessibilityIdentifier("map.resetViewButton")

                    // Locate Me (定位到我的位置)
                    Button {
                        locationController.requestCurrentLocation(
                            onLocated: { coord in
                                appState.focusUserLocation(coord)
                            },
                            onError: { msg in
                                appState.showToast(msg)
                            }
                        )
                    } label: {
                        Group {
                            if locationController.isLocating {
                                ProgressView().controlSize(.small)
                            } else {
                                Image(systemName: locationController.hasLocatedOnce ? "location.fill" : "location")
                                    .font(.system(size: 15, weight: .medium))
                                    .foregroundStyle(locationController.hasLocatedOnce ? OTTheme.accent : OTTheme.ink)
                            }
                        }
                        .frame(width: 40, height: 40)
                        .contentShape(.circle)
                        .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                    .disabled(locationController.isLocating)
                    .accessibilityLabel("定位到我的位置")
                    .accessibilityIdentifier("map.locateButton")

                    // Map Settings Sheet Opener (地图设置)
                    Button {
                        appState.mapSelection = nil
                        settingsDetent = .medium
                        appState.showingMapSettings = true
                    } label: {
                        Image(systemName: "square.3.layers.3d")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(OTTheme.ink)
                            .frame(width: 40, height: 40)
                            .contentShape(.circle)
                            .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("地图设置")
                    .accessibilityIdentifier("map.settingsButton")

                    // Refresh snapshot button
                    Button {
                        Task { await appState.refreshSnapshot() }
                    } label: {
                        Group {
                            if appState.isRefreshingSnapshot || appState.isSyncingRoutes {
                                ProgressView().controlSize(.small)
                            } else {
                                Image(systemName: "arrow.clockwise")
                                    .font(.system(size: 15, weight: .medium))
                                    .foregroundStyle(OTTheme.ink)
                            }
                        }
                        .frame(width: 40, height: 40)
                        .contentShape(.circle)
                        .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                    .disabled(appState.isRefreshingSnapshot || appState.isSyncingRoutes)
                    .accessibilityLabel("刷新地图数据")
                    .accessibilityIdentifier("map.refreshButton")
                }
            }
        }
    }

    // MARK: - Screenshot Export

    private func requestScreenshot() {
        guard let snapshot = appState.snapshot, !isCapturingScreenshot else { return }
        isCapturingScreenshot = true
        appState.showingMapSettings = false

        Task {
            // Allow the settings sheet to dismiss so the map is fully unobstructed
            try? await Task.sleep(for: .milliseconds(380))
            if useMapboxEngine {
                screenshotRequestID += 1
            } else {
                let vectorView = VectorFootprintMapView(
                    spaceKey: snapshot.space.slug,
                    places: snapshot.places,
                    trips: snapshot.trips,
                    moments: snapshot.moments,
                    selectedYear: appState.mapSelectedYear,
                    availableYears: appState.availableYears,
                    showFog: appState.mapSettings.showFog,
                    showRoutes: appState.mapSettings.showRoutes,
                    fogWeights: fogResult.weights,
                    userLocation: locationController.lastCoordinate,
                    selectedPlaceId: nil,
                    selectedTripId: nil,
                    playingTripId: nil,
                    isPickingCoordinate: false,
                    cameraTarget: nil,
                    focusRevision: 0,
                    onSelectPlace: { _ in },
                    onSelectTrip: { _ in },
                    onPickCoordinate: { _ in }
                )
                .frame(width: 390, height: 480)
                .environment(\.colorScheme, colorScheme)

                let renderer = ImageRenderer(content: vectorView)
                renderer.scale = 3.0
                renderer.isOpaque = true
                handleCapturedMapImage(renderer.uiImage, snapshot: snapshot, isMapbox: false)
            }
        }
    }

    private func handleCapturedMapImage(_ rawImage: UIImage?, snapshot: SpaceSnapshotDTO, isMapbox: Bool) {
        defer { isCapturingScreenshot = false }
        guard let rawImage else {
            appState.showToast(String(localized: "地图截图生成失败"))
            return
        }

        let year = appState.mapSelectedYear
        let filteredMoments = year == nil
            ? snapshot.moments
            : snapshot.moments.filter { Int($0.dateKey.prefix(4)) == year }
        let filteredTrips = year == nil
            ? snapshot.trips
            : snapshot.trips.filter {
                let sy = Int($0.startDate.prefix(4)) ?? 0
                let ey = Int($0.endDate.prefix(4)) ?? 0
                return sy <= year! && ey >= year!
            }
        let filteredPlaceCount: Int = if year == nil {
            snapshot.places.count
        } else {
            Set(filteredMoments.compactMap(\.placeId)).union(filteredTrips.flatMap(\.placeIds)).count
        }
        let drivingKm = Int(filteredTrips.reduce(0.0) { $0 + $1.drivingKm }.rounded())

        let isDarkCard = isMapbox
            ? appState.mapSettings.isMapDark(systemDark: colorScheme == .dark)
            : (colorScheme == .dark)

        let metadata = MapScreenshotRenderer.Metadata(
            spaceName: snapshot.space.name,
            selectedYear: year,
            availableYears: appState.availableYears,
            placesCount: filteredPlaceCount,
            momentsCount: filteredMoments.count,
            tripsCount: filteredTrips.count,
            drivingKm: drivingKm,
            showFog: appState.mapSettings.showFog,
            fogProvincesCount: fogResult.provincesCount,
            fogCitiesCount: fogResult.citiesCount,
            isMapbox: isMapbox,
            isDark: isDarkCard
        )

        if let card = MapScreenshotRenderer.composeCard(mapImage: rawImage, metadata: metadata) {
            screenshotSharePayload = ScreenshotSharePayload(image: card)
        } else {
            screenshotSharePayload = ScreenshotSharePayload(image: rawImage)
        }
    }

    // MARK: - Empty Space Welcome & Lightweight Trip Playback

    private var emptySpaceWelcomeCard: some View {
        VStack(spacing: 12) {
            Image(systemName: "safari")
                .font(.system(size: 28, weight: .medium))
                .foregroundStyle(OTTheme.inkSecondary)

            Text("开启你的第一段旅程")
                .font(.headline)
                .foregroundStyle(OTTheme.ink)

            Text("点击右上角「记一笔」上传带定位的照片，或一键导入示例旅程体验地图、迷雾与逐站回放。")
                .font(.caption)
                .foregroundStyle(OTTheme.inkSecondary)
                .multilineTextAlignment(.center)
                .lineSpacing(3)

            HStack(spacing: 10) {
                Button {
                    appState.openNewMoment()
                } label: {
                    Label("记一笔", systemImage: "square.and.pencil")
                        .font(.caption.weight(.semibold))
                }
                .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 36, horizontalPadding: 14))

                Button {
                    Task { await appState.seedDemo() }
                } label: {
                    if appState.isSeedingDemo {
                        ProgressView().controlSize(.small)
                    } else {
                        Label("导入演示旅程", systemImage: "sparkles")
                            .font(.caption.weight(.medium))
                    }
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 36, horizontalPadding: 14))
                .disabled(appState.isSeedingDemo)
            }
            .padding(.top, 2)
        }
        .padding(20)
        .frame(maxWidth: 320)
        .background(OTTheme.surface.opacity(0.95), in: RoundedRectangle(cornerRadius: 22, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 22, style: .continuous)
                .strokeBorder(OTTheme.border, lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.12), radius: 18, y: 6)
    }

    private func focusCameraOnPlaybackStop() {
        guard let stop = currentPlaybackStop,
              let pid = stop.placeId,
              let place = appState.placesById[pid] else {
            return
        }
        appState.mapCameraTarget = .place(GeoPoint(latitude: place.latitude, longitude: place.longitude))
        appState.mapFocusRevision += 1
    }

    private func tripPlaybackCard(trip: TripDTO, stop: MomentDTO) -> some View {
        let total = max(1, playingStops.count)
        let currentNumber = min(playIndex + 1, total)
        let progress = Double(currentNumber) / Double(total)
        let stopPlace = stop.placeId.flatMap { appState.placesById[$0] }
        let coverMedia = stop.media.first

        return VStack(alignment: .leading, spacing: 0) {
            // Top progress hairline
            GeometryReader { geo in
                ZStack(alignment: .leading) {
                    Rectangle().fill(OTTheme.border)
                    Rectangle()
                        .fill(OTTheme.tripColor(for: trip, allYears: appState.availableYears))
                        .frame(width: geo.size.width * progress)
                        .animation(.easeInOut(duration: 0.35), value: progress)
                }
            }
            .frame(height: 3)

            VStack(alignment: .leading, spacing: 10) {
                HStack(alignment: .top, spacing: 12) {
                    if let coverMedia {
                        Button {
                            appState.openLightbox(media: stop.media, index: 0)
                        } label: {
                            AuthenticatedImageView(path: coverMedia.thumbUrl, mimeTypeHint: coverMedia.mimeType, contentMode: .fill)
                                .frame(width: 64, height: 64)
                                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                        }
                        .buttonStyle(.plain)
                    }

                    VStack(alignment: .leading, spacing: 3) {
                        HStack(spacing: 6) {
                            Text("\(trip.title) · \(currentNumber)/\(total)")
                                .font(.caption2.monospaced().weight(.medium))
                                .foregroundStyle(OTTheme.inkTertiary)
                                .lineLimit(1)
                            Spacer(minLength: 4)
                            Text("\(GeoMath.formatDateZh(stop.dateKey)) \(GeoMath.formatTimeHM(stop.occurredAt))")
                                .font(.caption2.monospaced())
                                .foregroundStyle(OTTheme.inkTertiary)
                                .lineLimit(1)
                        }

                        Text(stopPlace?.name ?? String(localized: "旅途中"))
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)

                        if !stop.text.isEmpty {
                            Text(stop.text)
                                .font(.caption)
                                .foregroundStyle(OTTheme.inkSecondary)
                                .lineLimit(2)
                        }
                    }
                }

                // Playback controls row
                HStack(spacing: 8) {
                    Button {
                        if playIndex > 0 {
                            playIndex -= 1
                        }
                    } label: {
                        Image(systemName: "backward.end.fill")
                            .font(.caption)
                            .frame(width: 34, height: 32)
                    }
                    .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))
                    .disabled(playIndex <= 0)
                    .accessibilityLabel("上一站")

                    Button {
                        if !isPlaying && playIndex >= playingStops.count - 1 {
                            playIndex = 0
                        }
                        isPlaying.toggle()
                    } label: {
                        HStack(spacing: 5) {
                            Image(systemName: isPlaying ? "pause.fill" : "play.fill")
                                .font(.caption)
                            Text(isPlaying ? String(localized: "暂停") : String(localized: "继续"))
                                .font(.caption.weight(.semibold))
                        }
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 14))

                    Button {
                        if playIndex < playingStops.count - 1 {
                            playIndex += 1
                        }
                    } label: {
                        Image(systemName: "forward.end.fill")
                            .font(.caption)
                            .frame(width: 34, height: 32)
                    }
                    .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))
                    .disabled(playIndex >= playingStops.count - 1)
                    .accessibilityLabel("下一站")

                    Spacer(minLength: 4)

                    Button {
                        playSpeed = playSpeed == 1 ? 2 : (playSpeed == 2 ? 4 : 1)
                    } label: {
                        Text("\(playSpeed)x")
                            .font(.caption.monospaced().weight(.semibold))
                    }
                    .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 11))
                    .accessibilityLabel("切换回放倍速")

                    Button {
                        appState.stopTripPlayback()
                    } label: {
                        Image(systemName: "xmark")
                            .font(.caption.weight(.semibold))
                            .frame(width: 32, height: 32)
                    }
                    .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))
                    .accessibilityLabel("退出回放")
                }
            }
            .padding(14)
        }
        .background(OTTheme.surface.opacity(0.96), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(OTTheme.border, lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.16), radius: 20, y: 8)
    }

    // MARK: - Multi-Detent Sheet Content

    @ViewBuilder
    private func mapDetailSheet(for selection: MapDetailSelection) -> some View {
        switch selection {
        case .place(let placeId):
            if let place = appState.placesById[placeId] {
                NavigationStack {
                    PlaceDetailView(place: place, isEmbeddedInMapSheet: true)
                }
            } else {
                ContentUnavailableView("地点不存在", systemImage: "mappin.slash")
            }
        case .trip(let tripId):
            if let trip = appState.tripsById[tripId] {
                NavigationStack {
                    TripDetailView(trip: trip, isEmbeddedInMapSheet: true)
                }
            } else {
                ContentUnavailableView("旅程不存在", systemImage: "point.topleft.down.to.point.bottomright.curvepath")
            }
        }
    }
}

private struct MapShareActivitySheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
