import SwiftUI

/// Dedicated Map Settings sheet mirroring OurTrips Web's `TripMapHost` settings drawer:
/// - 样式 (Standard / Faded / Monochrome / Classic)
/// - 光照 (Auto / Time / Day / Dawn / Dusk / Night) — Standard 3D only
/// - 显示 (3D Buildings / Roads / POIs / Transit / Landmarks) — Standard 3D only
/// - 视角 (Auto-tilt with zoom) — Standard 3D only
/// - 投影 (Globe / Mercator)
/// - 旅程 (Show all routes vs selected only)
/// - 迷雾 (Fog of War city clearing overlay + lit stats)
/// - 底部操作 (恢复默认 / 保存截图) + 快捷操作 (同步路线 / 创建旅程 / 导入演示)
struct MapSettingsSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    @AppStorage("MGLMapboxMetricsEnabled") private var mapboxTelemetryEnabled: Bool = true

    let useMapboxEngine: Bool
    let fogResult: FogOfWarResult
    let isCapturingScreenshot: Bool
    let onRequestScreenshot: () -> Void

    private var isClassic: Bool {
        !appState.mapSettings.style.isStandard3D
    }

    private var standardControlsDisabled: Bool {
        !useMapboxEngine || isClassic
    }

    var body: some View {
        @Bindable var state = appState

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    if !useMapboxEngine {
                        fallbackNoticeBanner
                    }

                    // 1. 样式
                    sectionBlock(title: String(localized: "样式")) {
                        LazyVGrid(
                            columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)],
                            spacing: 10
                        ) {
                            ForEach(MapStyleOption.allCases) { option in
                                choiceCard(
                                    title: option.label,
                                    hint: option.hint,
                                    isSelected: appState.mapSettings.style == option,
                                    isDisabled: !useMapboxEngine
                                ) {
                                    appState.mapSettings.style = option
                                }
                            }
                        }
                    }

                    // 2. 光照
                    sectionBlock(
                        title: String(localized: "光照"),
                        note: isClassic && useMapboxEngine ? String(localized: "经典样式没有这项设置") : nil
                    ) {
                        LazyVGrid(
                            columns: [
                                GridItem(.flexible(), spacing: 8),
                                GridItem(.flexible(), spacing: 8),
                                GridItem(.flexible(), spacing: 8),
                            ],
                            spacing: 8
                        ) {
                            ForEach(MapLightOption.allCases) { option in
                                chipChoice(
                                    title: option.label,
                                    isSelected: appState.mapSettings.light == option,
                                    isDisabled: standardControlsDisabled
                                ) {
                                    appState.mapSettings.light = option
                                }
                            }
                        }
                    }

                    // 3. 显示
                    sectionBlock(
                        title: String(localized: "显示"),
                        note: isClassic && useMapboxEngine ? String(localized: "经典样式没有这些设置") : nil
                    ) {
                        VStack(spacing: 0) {
                            settingToggleRow(
                                title: String(localized: "3D 建筑与地标"),
                                hint: String(localized: "楼房、树木和地标模型"),
                                isOn: $state.mapSettings.showBuildings,
                                isDisabled: standardControlsDisabled
                            )
                            rowDivider
                            settingToggleRow(
                                title: String(localized: "道路名称"),
                                hint: String(localized: "路名和道路编号"),
                                isOn: $state.mapSettings.showRoads,
                                isDisabled: standardControlsDisabled
                            )
                            rowDivider
                            settingToggleRow(
                                title: String(localized: "商铺与场所"),
                                hint: String(localized: "餐厅、商店、景点等"),
                                isOn: $state.mapSettings.showPOIs,
                                isDisabled: standardControlsDisabled
                            )
                            rowDivider
                            settingToggleRow(
                                title: String(localized: "交通站点"),
                                hint: String(localized: "地铁、车站和机场"),
                                isOn: $state.mapSettings.showTransit,
                                isDisabled: standardControlsDisabled
                            )
                            rowDivider
                            settingToggleRow(
                                title: String(localized: "地标图标"),
                                hint: String(localized: "著名建筑的插画图标"),
                                isOn: $state.mapSettings.showLandmarks,
                                isDisabled: standardControlsDisabled
                            )
                        }
                        .otCard(padding: 0, cornerRadius: 16)
                    }

                    // 4. 视角
                    sectionBlock(
                        title: String(localized: "视角"),
                        note: isClassic && useMapboxEngine ? String(localized: "经典样式始终平视") : nil
                    ) {
                        settingToggleRow(
                            title: String(localized: "随缩放倾斜"),
                            hint: String(localized: "看全国时平视，靠近街道时倾斜"),
                            isOn: $state.mapSettings.autoTilt,
                            isDisabled: standardControlsDisabled
                        )
                        .otCard(padding: 0, cornerRadius: 16)
                    }

                    // 5. 投影
                    sectionBlock(title: String(localized: "投影")) {
                        LazyVGrid(
                            columns: [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)],
                            spacing: 10
                        ) {
                            ForEach(MapProjectionOption.allCases) { option in
                                choiceCard(
                                    title: option.label,
                                    hint: option.hint,
                                    isSelected: appState.mapSettings.projection == option,
                                    isDisabled: !useMapboxEngine
                                ) {
                                    appState.mapSettings.projection = option
                                }
                            }
                        }
                    }

                    // 6. 旅程
                    sectionBlock(title: String(localized: "旅程")) {
                        settingToggleRow(
                            title: String(localized: "旅程路线"),
                            hint: String(localized: "关闭后只显示选中的旅程"),
                            isOn: $state.mapSettings.showRoutes,
                            isDisabled: false
                        )
                        .otCard(padding: 0, cornerRadius: 16)
                    }

                    // 7. 迷雾
                    sectionBlock(title: String(localized: "迷雾")) {
                        VStack(spacing: 0) {
                            settingToggleRow(
                                title: String(localized: "迷雾地图"),
                                hint: String(localized: "去过的城市拨开迷雾，记录越多越清晰"),
                                isOn: $state.mapSettings.showFog,
                                isDisabled: false
                            )
                            if appState.mapSettings.showFog {
                                rowDivider
                                HStack(spacing: 6) {
                                    Image(systemName: "cloud.fog")
                                        .font(.caption)
                                        .foregroundStyle(OTTheme.accent)
                                    Text(String(localized: "已点亮 \(fogResult.provincesCount) 省 · \(fogResult.citiesCount) 城"))
                                        .font(.caption.monospaced())
                                        .foregroundStyle(OTTheme.inkSecondary)
                                    Spacer()
                                }
                                .padding(.horizontal, 14)
                                .padding(.vertical, 10)
                            }
                        }
                        .otCard(padding: 0, cornerRadius: 16)
                    }

                    // 8. 恢复默认 & 保存截图 (Matches Web's bottom action pair)
                    HStack(spacing: 10) {
                        Button {
                            appState.resetMapSettings()
                        } label: {
                            Text("恢复默认")
                                .font(.subheadline.weight(.medium))
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                                .foregroundStyle(OTTheme.ink)
                                .padding(.horizontal, 10)
                                .frame(maxWidth: .infinity)
                                .frame(height: 44)
                                .background(OTTheme.surface, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 14, style: .continuous)
                                        .strokeBorder(OTTheme.border, lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                        .disabled(appState.mapSettings == .default)
                        .opacity(appState.mapSettings == .default ? 0.5 : 1)
                        .accessibilityIdentifier("mapSettings.resetButton")

                        Button {
                            onRequestScreenshot()
                        } label: {
                            HStack(spacing: 6) {
                                if isCapturingScreenshot {
                                    ProgressView()
                                        .controlSize(.small)
                                        .tint(OTTheme.background)
                                } else {
                                    Image(systemName: "camera")
                                        .font(.subheadline.weight(.medium))
                                }
                                Text("保存截图")
                                    .font(.subheadline.weight(.semibold))
                            }
                        }
                        .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(14), height: 44, fullWidth: true))
                        .disabled(!appState.isActiveSpaceReady || isCapturingScreenshot)
                        .accessibilityIdentifier("mapSettings.screenshotButton")
                    }

                    // 9. 空间快捷操作 (Preserves previous map utility menu actions)
                    sectionBlock(title: String(localized: "空间操作")) {
                        VStack(spacing: 0) {
                            quickActionRow(
                                title: String(localized: "同步真实路线轨迹"),
                                systemImage: "arrow.triangle.2.circlepath",
                                isLoading: appState.isSyncingRoutes,
                                isDisabled: !appState.isActiveSpaceReady || appState.isSyncingRoutes
                            ) {
                                dismiss()
                                Task { await appState.syncRoutes() }
                            }
                            rowDivider
                            quickActionRow(
                                title: String(localized: "创建新旅程"),
                                systemImage: "plus.circle",
                                isLoading: false,
                                isDisabled: !appState.isActiveSpaceReady
                            ) {
                                dismiss()
                                appState.tripEditorContext = TripEditorContext(editingTrip: nil)
                            }
                            if appState.snapshot?.trips.isEmpty == true {
                                rowDivider
                                quickActionRow(
                                    title: String(localized: "一键导入演示旅程"),
                                    systemImage: "sparkles",
                                    isLoading: appState.isSeedingDemo,
                                    isDisabled: !appState.isActiveSpaceReady || appState.isSeedingDemo
                                ) {
                                    dismiss()
                                    Task { await appState.seedDemo() }
                                }
                            }
                        }
                        .otCard(padding: 0, cornerRadius: 16)
                    }

                    // 10. Mapbox 地图归属与隐私 (Replaces hidden map canvas attribution button)
                    if useMapboxEngine {
                        sectionBlock(title: String(localized: "地图归属与隐私")) {
                            VStack(spacing: 0) {
                                settingToggleRow(
                                    title: String(localized: "Mapbox 遥测数据"),
                                    hint: String(localized: "帮助改进 Mapbox 地图数据，可随时关闭"),
                                    isOn: $mapboxTelemetryEnabled,
                                    isDisabled: false
                                )
                                rowDivider
                                externalLinkRow(
                                    title: String(localized: "改进此地图"),
                                    url: URL(string: "https://www.mapbox.com/map-feedback/")!
                                )
                                rowDivider
                                externalLinkRow(
                                    title: String(localized: "Mapbox 隐私政策"),
                                    url: URL(string: "https://www.mapbox.com/legal/privacy#product-privacy-policy")!
                                )
                            }
                            .otCard(padding: 0, cornerRadius: 16)

                            HStack(spacing: 6) {
                                Link("© Mapbox", destination: URL(string: "https://www.mapbox.com/about/maps/")!)
                                Text("·")
                                Link("© OpenStreetMap", destination: URL(string: "https://www.openstreetmap.org/copyright/")!)
                                Spacer()
                            }
                            .font(.caption2)
                            .foregroundStyle(OTTheme.inkTertiary)
                            .padding(.horizontal, 4)
                            .padding(.top, 2)
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 24)
            }
            .background(OTTheme.background.ignoresSafeArea())
            .navigationTitle("地图设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .principal) {
                    VStack(spacing: 1) {
                        Text("地图设置")
                            .font(.headline)
                            .foregroundStyle(OTTheme.ink)
                        Text("保存在此设备")
                            .font(.caption2)
                            .foregroundStyle(OTTheme.inkTertiary)
                    }
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") {
                        dismiss()
                    }
                    .accessibilityIdentifier("mapSettings.doneButton")
                }
            }
        }
    }

    // MARK: - Reusable Setting Components

    private var fallbackNoticeBanner: some View {
        HStack(spacing: 8) {
            Image(systemName: "info.circle")
                .font(.footnote)
                .foregroundStyle(OTTheme.accent)
            Text("当前为矢量足迹预览模式，配置 Mapbox Token 后可启用 3D 底图、光照与投影设置。")
                .font(.caption)
                .foregroundStyle(OTTheme.inkSecondary)
                .fixedSize(horizontal: false, vertical: true)
        }
        .padding(12)
        .frame(maxWidth: .infinity, alignment: .leading)
        .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
    }

    private var rowDivider: some View {
        Divider()
            .overlay(OTTheme.border)
            .padding(.leading, 14)
    }

    private func sectionBlock<Content: View>(
        title: String,
        note: String? = nil,
        @ViewBuilder content: () -> Content
    ) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(title)
                .font(.caption.weight(.semibold))
                .foregroundStyle(OTTheme.inkSecondary)
                .padding(.horizontal, 4)

            content()

            if let note {
                Text(note)
                    .font(.caption2)
                    .foregroundStyle(OTTheme.inkTertiary)
                    .padding(.horizontal, 4)
            }
        }
    }

    private func choiceCard(
        title: String,
        hint: String,
        isSelected: Bool,
        isDisabled: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Text(title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(isSelected ? OTTheme.accent : OTTheme.ink)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                    Spacer(minLength: 4)
                    if isSelected {
                        Image(systemName: "checkmark.circle.fill")
                            .font(.subheadline)
                            .foregroundStyle(OTTheme.accent)
                    }
                }
                Text(hint)
                    .font(.caption2)
                    .foregroundStyle(OTTheme.inkTertiary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
            }
            .padding(.horizontal, 12)
            .padding(.vertical, 11)
            .frame(maxWidth: .infinity, alignment: .leading)
            .background(
                isSelected ? OTTheme.accent.opacity(0.08) : OTTheme.surface,
                in: RoundedRectangle(cornerRadius: 14, style: .continuous)
            )
            .overlay(
                RoundedRectangle(cornerRadius: 14, style: .continuous)
                    .strokeBorder(isSelected ? OTTheme.accent : OTTheme.border, lineWidth: isSelected ? 1.5 : 1)
            )
        }
        .buttonStyle(.plain)
        .disabled(isDisabled)
        .opacity(isDisabled ? 0.45 : 1)
    }

    private func chipChoice(
        title: String,
        isSelected: Bool,
        isDisabled: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            Text(title)
                .font(.footnote.weight(isSelected ? .semibold : .medium))
                .foregroundStyle(isSelected ? OTTheme.background : OTTheme.ink)
                .lineLimit(1)
                .minimumScaleFactor(0.8)
                .padding(.horizontal, 6)
                .frame(maxWidth: .infinity)
                .frame(height: 36)
                .background(
                    isSelected ? OTTheme.ink : OTTheme.surface,
                    in: RoundedRectangle(cornerRadius: 12, style: .continuous)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                        .strokeBorder(isSelected ? OTTheme.ink : OTTheme.border, lineWidth: 1)
                )
        }
        .buttonStyle(.plain)
        .disabled(isDisabled)
        .opacity(isDisabled ? 0.45 : 1)
    }

    private func settingToggleRow(
        title: String,
        hint: String,
        isOn: Binding<Bool>,
        isDisabled: Bool
    ) -> some View {
        Toggle(isOn: isOn) {
            VStack(alignment: .leading, spacing: 2) {
                Text(title)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(OTTheme.ink)
                Text(hint)
                    .font(.caption2)
                    .foregroundStyle(OTTheme.inkTertiary)
                    .fixedSize(horizontal: false, vertical: true)
            }
        }
        .tint(OTTheme.accent)
        .disabled(isDisabled)
        .opacity(isDisabled ? 0.45 : 1)
        .padding(.horizontal, 14)
        .padding(.vertical, 11)
    }

    private func quickActionRow(
        title: String,
        systemImage: String,
        isLoading: Bool,
        isDisabled: Bool,
        action: @escaping () -> Void
    ) -> some View {
        Button(action: action) {
            HStack(spacing: 10) {
                Image(systemName: systemImage)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(OTTheme.accent)
                    .frame(width: 22)
                Text(title)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(OTTheme.ink)
                Spacer()
                if isLoading {
                    ProgressView().controlSize(.small)
                } else {
                    Image(systemName: "chevron.right")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(OTTheme.inkTertiary)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .disabled(isDisabled)
        .opacity(isDisabled ? 0.45 : 1)
    }

    private func externalLinkRow(title: String, url: URL) -> some View {
        Link(destination: url) {
            HStack(spacing: 10) {
                Text(title)
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(OTTheme.ink)
                Spacer()
                Image(systemName: "arrow.up.right")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(OTTheme.inkTertiary)
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 12)
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
    }
}
