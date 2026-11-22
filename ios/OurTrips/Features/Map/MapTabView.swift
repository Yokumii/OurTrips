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

    // Cinematic Trip Playback Engine (aligned with Web `trip-map/player`)
    @State private var playbackEngine = TripPlaybackEngine()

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

    private var isPlaybackActive: Bool {
        playingTrip != nil && playbackEngine.isActive
    }

    private var effectiveSelectedPlaceId: String? {
        if isPlaybackActive {
            return playbackEngine.currentStop?.place?.id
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
                        playbackOverlay: playbackEngine.mapOverlay,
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
                        playbackOverlay: playbackEngine.mapOverlay,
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

            // Floating Liquid Glass Chrome vs Dedicated Trip Playback Overlay
            if isPlaybackActive {
                TripPlaybackOverlayView(
                    engine: playbackEngine,
                    supports3DFlyover: useMapboxEngine && appState.mapSettings.style.isStandard3D,
                    onOpenLightbox: { media, index in
                        playbackEngine.pauseForLightbox()
                        appState.openLightbox(media: media, index: index)
                    },
                    onOpenCalendarDate: { dateKey in
                        playbackEngine.stop()
                        appState.stopTripPlayback()
                        appState.openCalendarDate(dateKey)
                    },
                    onExportVideo: {
                        if let tripId = playbackEngine.trip?.id {
                            playbackEngine.pauseForLightbox()
                            appState.openTripVideoExport(tripId: tripId)
                        }
                    },
                    onClose: {
                        playbackEngine.stop()
                        appState.stopTripPlayback()
                    }
                )
                .environment(\.colorScheme, isMapCanvasDark ? .dark : .light)
                .transition(.opacity)
            } else {
                VStack(spacing: 10) {
                    topGlassBar

                    if appState.isPickingCoordinate {
                        coordinatePickBanner
                    } else if !useMapboxEngine, let snapshot = appState.snapshot {
                        fallbackStatusChip(hasToken: !snapshot.effectiveMapboxToken.trimmingCharacters(in: .whitespacesAndNewlines).isEmpty)
                    }

                    Spacer()

                    if !appState.isPickingCoordinate {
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
        }
        .toolbar(isPlaybackActive ? .hidden : .visible, for: .tabBar)
        .onChange(of: appState.playbackSessionRevision) { _, _ in
            syncPlaybackEngineWithAppState()
        }
        .onChange(of: appState.playingTripId) { _, newTripId in
            if newTripId == nil {
                playbackEngine.stop()
            } else if playbackEngine.trip?.id != newTripId {
                syncPlaybackEngineWithAppState()
            }
        }
        .onChange(of: appState.lightbox == nil && appState.videoExportContext == nil) { _, isClosed in
            if isClosed && isPlaybackActive {
                playbackEngine.syncFlyoverFromDefaults()
                playbackEngine.resumeAfterLightboxIfNeeded()
            }
        }
        .onAppear {
            if appState.playingTripId != nil && !playbackEngine.isActive {
                syncPlaybackEngineWithAppState()
            }
        }
        .onDisappear {
            if playbackEngine.isPresentingStage {
                playbackEngine.setStagePresentation(false)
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
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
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
                .lineLimit(1)
                .minimumScaleFactor(0.8)
            Button("取消") {
                appState.cancelPickCoordinate()
            }
            .font(.footnote.weight(.semibold))
            .foregroundStyle(OTTheme.danger)
            .lineLimit(1)
            .fixedSize(horizontal: true, vertical: false)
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
                    .lineLimit(1)
                    .minimumScaleFactor(0.82)
                Button("配置 Mapbox Token") {
                    appState.openSpaceSettings(tab: .general)
                }
                .font(.caption2.weight(.semibold))
                .foregroundStyle(OTTheme.ink)
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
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
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)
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
                    playbackOverlay: nil,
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

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 10) {
                    emptyWelcomeRecordButton(fullWidth: false)
                    emptyWelcomeDemoButton(fullWidth: false)
                }
                .fixedSize(horizontal: true, vertical: false)

                VStack(spacing: 8) {
                    emptyWelcomeRecordButton(fullWidth: true)
                    emptyWelcomeDemoButton(fullWidth: true)
                }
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

    private func emptyWelcomeRecordButton(fullWidth: Bool) -> some View {
        Button {
            appState.openNewMoment()
        } label: {
            Label("记一笔", systemImage: "square.and.pencil")
                .font(.caption.weight(.semibold))
        }
        .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 36, horizontalPadding: 12, fullWidth: fullWidth))
    }

    private func emptyWelcomeDemoButton(fullWidth: Bool) -> some View {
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
        .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 36, horizontalPadding: 12, fullWidth: fullWidth))
        .disabled(appState.isSeedingDemo)
    }

    private func syncPlaybackEngineWithAppState() {
        guard let tid = appState.playingTripId,
              let snapshot = appState.snapshot,
              let trip = appState.tripsById[tid] else {
            playbackEngine.stop()
            return
        }
        playbackEngine.load(
            trip: trip,
            snapshot: snapshot,
            availableYears: appState.availableYears,
            startIndex: appState.playbackStartIndex,
            startMomentId: appState.playbackStartMomentId
        )
        if !playbackEngine.isActive {
            appState.stopTripPlayback()
        }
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
