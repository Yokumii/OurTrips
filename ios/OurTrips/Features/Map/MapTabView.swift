import CoreLocation
import SwiftUI

/// Primary Map tab with full-bleed Mapbox / Vector Footprint canvas,
/// floating iOS 26 Liquid Glass chrome, and Apple Maps-style multi-detent detail sheets.
struct MapTabView: View {
    @Environment(AppState.self) private var appState
    @State private var sheetDetent: PresentationDetent = .medium

    private var useMapboxEngine: Bool {
        guard let token = appState.snapshot?.effectiveMapboxToken.trimmingCharacters(in: .whitespacesAndNewlines),
              !token.isEmpty else {
            return false
        }
        return MapboxTravelMapView.isSDKLinked
    }

    private var selectedPlaceId: String? {
        if case .place(let pid) = appState.mapSelection { return pid }
        return nil
    }

    private var selectedTripId: String? {
        if case .trip(let tid) = appState.mapSelection { return tid }
        return nil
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
                        mapStyle: appState.mapStyle,
                        projection: appState.mapProjection,
                        show3DBuildings: appState.mapShow3DBuildings,
                        selectedPlaceId: selectedPlaceId,
                        selectedTripId: selectedTripId,
                        isPickingCoordinate: appState.isPickingCoordinate,
                        cameraTarget: appState.mapCameraTarget,
                        focusRevision: appState.mapFocusRevision,
                        onSelectPlace: { pid in
                            sheetDetent = .medium
                            appState.mapSelection = .place(pid)
                        },
                        onPickCoordinate: { coord in
                            appState.finishPickCoordinate(latitude: coord.latitude, longitude: coord.longitude)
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
                        showFog: appState.mapShowFog,
                        selectedPlaceId: selectedPlaceId,
                        selectedTripId: selectedTripId,
                        isPickingCoordinate: appState.isPickingCoordinate,
                        cameraTarget: appState.mapCameraTarget,
                        focusRevision: appState.mapFocusRevision,
                        onSelectPlace: { pid in
                            sheetDetent = .medium
                            appState.mapSelection = .place(pid)
                        },
                        onPickCoordinate: { coord in
                            appState.finishPickCoordinate(latitude: coord.latitude, longitude: coord.longitude)
                        }
                    )
                }
            } else {
                OTTheme.background.ignoresSafeArea()
                SpaceLoadingPlaceholderView(
                    loadingMessage: "加载空间地图…",
                    errorMessage: appState.snapshotLoadError
                ) {
                    Task { await appState.refreshSnapshot() }
                }
            }

            // Floating Liquid Glass Chrome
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
                }
            }
            .padding(.horizontal, 14)
            .padding(.top, 6)
            .padding(.bottom, 12)
        }
        .sheet(item: $state.mapSelection) { selection in
            mapDetailSheet(for: selection)
                .appGlobalModals(isActive: true)
                .presentationDetents([.height(240), .medium, .large], selection: $sheetDetent)
                .presentationBackgroundInteraction(.enabled(upThrough: .medium))
                .presentationDragIndicator(.visible)
                .presentationCornerRadius(28)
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
                        .background(OTTheme.ink, in: Capsule())
                        .glassEffect(.regular.interactive(), in: .capsule)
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
                .foregroundStyle(Color(hex: 0x3B82F6))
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
                    appState.showingSpaceSettings = true
                }
                .font(.caption2.weight(.semibold))
                .foregroundStyle(OTTheme.ink)
            }
        }
        .padding(.horizontal, 12)
        .padding(.vertical, 6)
        .glassEffect(.regular.interactive(), in: .capsule)
    }

    // MARK: - Bottom Floating Controls (Year Filter + Utility Stack)

    private var bottomControlsBar: some View {
        HStack(alignment: .bottom, spacing: 10) {
            // Unified Year Filter Pill Strip (with year color dots matching pins & default routes)
            if !appState.availableYears.isEmpty {
                YearFilterBar(
                    years: appState.availableYears,
                    selectedYear: appState.mapSelectedYear,
                    allTitle: "全部",
                    showYearDots: true,
                    allowToggleOff: true
                ) { yr in
                    appState.mapSelectedYear = yr
                }
                .frame(maxWidth: .infinity, alignment: .leading)
            } else {
                Spacer()
            }

            // Right Vertical Liquid Glass Map Utility Stack
            GlassEffectContainer(spacing: 8) {
                VStack(spacing: 8) {
                    // Map Layers / Style Menu
                    Menu {
                        if useMapboxEngine {
                            Section("底图风格") {
                                ForEach(MapStyleOption.allCases) { opt in
                                    Button {
                                        appState.mapStyle = opt
                                    } label: {
                                        HStack {
                                            Text(opt.label)
                                            if appState.mapStyle == opt {
                                                Image(systemName: "checkmark")
                                            }
                                        }
                                    }
                                }
                            }
                            Section("投影与图层") {
                                ForEach(MapProjectionOption.allCases) { opt in
                                    Button {
                                        appState.mapProjection = opt
                                    } label: {
                                        HStack {
                                            Text(opt.label)
                                            if appState.mapProjection == opt {
                                                Image(systemName: "checkmark")
                                            }
                                        }
                                    }
                                }
                                Toggle("3D 建筑", isOn: Binding(
                                    get: { appState.mapShow3DBuildings },
                                    set: { appState.mapShow3DBuildings = $0 }
                                ))
                            }
                        } else {
                            Toggle("显示城市足迹迷雾", isOn: Binding(
                                get: { appState.mapShowFog },
                                set: { appState.mapShowFog = $0 }
                            ))
                        }

                        Divider()

                        Button {
                            Task { await appState.syncRoutes() }
                        } label: {
                            Label("同步真实路线轨迹", systemImage: "arrow.triangle.2.circlepath")
                        }
                        .disabled(!appState.isActiveSpaceReady)

                        Button {
                            appState.tripEditorContext = TripEditorContext(editingTrip: nil)
                        } label: {
                            Label("创建新旅程", systemImage: "plus.circle")
                        }
                        .disabled(!appState.isActiveSpaceReady)

                        if appState.snapshot?.trips.isEmpty == true {
                            Button {
                                Task { await appState.seedDemo() }
                            } label: {
                                Label("一键导入演示旅程", systemImage: "sparkles")
                            }
                        }
                    } label: {
                        Image(systemName: "square.3.layers.3d")
                            .font(.system(size: 16, weight: .medium))
                            .foregroundStyle(OTTheme.ink)
                            .frame(width: 40, height: 40)
                            .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)

                    // Sync Routes / Refresh button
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
                        .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                    .disabled(appState.isRefreshingSnapshot || appState.isSyncingRoutes)
                }
            }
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
