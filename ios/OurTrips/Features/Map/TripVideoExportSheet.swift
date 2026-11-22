import AVKit
import CoreLocation
import SwiftUI
import UIKit

/// Native warm-editorial Trip Playback Video Export sheet:
/// 1. Setup stage: live ratio mockup (9:16 Portrait / 16:9 Landscape), short-video safe area toggle,
///    speed & appearance controls, and accurate estimated duration.
/// 2. Rendering stage: real-time rendered frame preview, progress bar, and instant cancel.
/// 3. Result stage: inline looping MP4 preview (`AVPlayer`), Save to Photos, system Share sheet,
///    and copyable video chapter timestamps aligned with OurTrips Web.
struct TripVideoExportSheet: View {
    private struct SharePayload: Identifiable {
        let id = UUID()
        let url: URL
    }

    @Environment(AppState.self) private var appState
    @Environment(\.colorScheme) private var colorScheme
    @Environment(\.dismiss) private var dismiss

    let trip: TripDTO

    @State private var config = TripVideoExportConfig.loadDefaults()
    @State private var isExporting = false
    @State private var progress: TripVideoExportProgress?
    @State private var exportTask: Task<Void, Never>?
    @State private var result: TripVideoExportResult?
    @State private var errorMessage: String?

    @State private var player: AVPlayer?
    @State private var playerEndObserver: NSObjectProtocol?
    @State private var sharePayload: SharePayload?
    @State private var isSavingToPhotos = false
    @State private var savedToPhotos = false
    @State private var copiedChapters = false

    private var isMapDark: Bool {
        guard let token = appState.snapshot?.effectiveMapboxToken.trimmingCharacters(in: .whitespacesAndNewlines),
              !token.isEmpty,
              MapboxTravelMapView.isSDKLinked else {
            return colorScheme == .dark
        }
        return appState.mapSettings.isMapDark(systemDark: colorScheme == .dark)
    }

    private var hasMapboxToken: Bool {
        guard let token = appState.snapshot?.effectiveMapboxToken.trimmingCharacters(in: .whitespacesAndNewlines) else {
            return false
        }
        return !token.isEmpty
    }

    private var previewPlan: TripVideoPlan? {
        guard let snapshot = appState.snapshot else { return nil }
        return TripVideoPlan.build(
            trip: trip,
            snapshot: snapshot,
            availableYears: appState.availableYears,
            speed: config.speed
        )
    }

    private var tripAccent: Color {
        OTTheme.tripColor(for: trip, allYears: appState.availableYears)
    }

    var body: some View {
        NavigationStack {
            ScrollView {
                VStack(spacing: 16) {
                    if let result {
                        completedStageView(result)
                            .transition(.opacity.combined(with: .scale(scale: 0.98)))
                    } else if isExporting {
                        renderingStageView
                            .transition(.opacity.combined(with: .scale(scale: 0.98)))
                    } else {
                        setupStageView
                            .transition(.opacity)
                    }
                }
                .padding(.horizontal, 18)
                .padding(.top, 10)
                .padding(.bottom, 28)
                .animation(.spring(duration: 0.32, bounce: 0.12), value: result != nil)
                .animation(.spring(duration: 0.32, bounce: 0.12), value: isExporting)
            }
            .background(OTTheme.background.ignoresSafeArea())
            .navigationTitle("导出回放视频")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button(isExporting ? String(localized: "取消") : String(localized: "关闭")) {
                        cancelExportAndCleanup()
                        dismiss()
                    }
                }
            }
            .sheet(item: $sharePayload) { payload in
                VideoShareActivitySheet(items: [payload.url])
                    .ignoresSafeArea()
            }
            .onDisappear {
                exportTask?.cancel()
                teardownPlayer()
                if let url = result?.fileURL {
                    try? FileManager.default.removeItem(at: url)
                }
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("videoExport.sheet")
    }

    // MARK: - 1. Setup Stage

    @ViewBuilder
    private var setupStageView: some View {
        // Live Proportional Mini-Stage Preview
        stageMockupPreview

        if let errorMessage {
            HStack(spacing: 8) {
                Image(systemName: "exclamationmark.circle.fill")
                Text(errorMessage)
                    .font(.caption)
                Spacer()
            }
            .foregroundStyle(OTTheme.danger)
            .padding(12)
            .background(OTTheme.danger.opacity(0.1), in: RoundedRectangle(cornerRadius: 12, style: .continuous))
        }

        // Aspect Ratio Cards
        VStack(alignment: .leading, spacing: 10) {
            Text("画幅比例")
                .font(.caption.weight(.semibold))
                .foregroundStyle(OTTheme.inkSecondary)

            HStack(spacing: 10) {
                ForEach(TripVideoAspectRatio.allCases) { ratio in
                    let selected = config.aspectRatio == ratio
                    Button {
                        withAnimation(.spring(duration: 0.25)) {
                            config.aspectRatio = ratio
                            config.saveDefaults()
                        }
                    } label: {
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                RoundedRectangle(cornerRadius: 4, style: .continuous)
                                    .strokeBorder(selected ? OTTheme.background : OTTheme.inkSecondary, lineWidth: 1.8)
                                    .frame(width: ratio == .portrait ? 16 : 26, height: ratio == .portrait ? 26 : 16)
                                Spacer()
                                if selected {
                                    Image(systemName: "checkmark.circle.fill")
                                        .font(.subheadline)
                                        .foregroundStyle(OTTheme.background)
                                }
                            }
                            VStack(alignment: .leading, spacing: 2) {
                                Text(ratio.title)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(selected ? OTTheme.background : OTTheme.ink)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.85)
                                Text(ratio.subtitle)
                                    .font(.caption2)
                                    .foregroundStyle(selected ? OTTheme.background.opacity(0.76) : OTTheme.inkTertiary)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.8)
                            }
                        }
                        .padding(12)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .background(
                            selected ? OTTheme.ink : OTTheme.surface,
                            in: RoundedRectangle(cornerRadius: 16, style: .continuous)
                        )
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .strokeBorder(selected ? OTTheme.ink : OTTheme.border, lineWidth: 1)
                        )
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("videoExport.ratio.\(ratio.rawValue)")
                }
            }
        }
        .otCard(padding: 14, cornerRadius: 20)

        // 3D Flyover Camera Toggle (aligned with Web playback & live iOS Flyover)
        Toggle(isOn: Binding(
            get: { config.flyover },
            set: { next in
                withAnimation(.easeOut(duration: 0.2)) {
                    config.flyover = next
                    config.saveDefaults()
                }
            }
        )) {
            VStack(alignment: .leading, spacing: 2) {
                HStack(spacing: 6) {
                    Image(systemName: "paperplane.fill")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(config.flyover ? tripAccent : OTTheme.inkTertiary)
                    Text("3D 飞越视角（Flyover）")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(OTTheme.ink)
                }
                Text("54° 立体俯视并顺着行进方向平滑旋转，与回放预览保持一致")
                    .font(.caption)
                    .foregroundStyle(OTTheme.inkSecondary)
            }
        }
        .tint(tripAccent)
        .otCard(padding: 14, cornerRadius: 20)
        .accessibilityIdentifier("videoExport.flyoverToggle")

        // Short-Video Safe Area Toggle (Portrait only, aligned with Web)
        if config.aspectRatio == .portrait {
            Toggle(isOn: Binding(
                get: { config.respectsSafeArea },
                set: { next in
                    withAnimation(.easeOut(duration: 0.2)) {
                        config.respectsSafeArea = next
                        config.saveDefaults()
                    }
                }
            )) {
                VStack(alignment: .leading, spacing: 2) {
                    Text("预留短视频安全区")
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(OTTheme.ink)
                    Text("避开右侧点赞栏与底部文案区，适合发布到小红书、抖音与视频号")
                        .font(.caption)
                        .foregroundStyle(OTTheme.inkSecondary)
                }
            }
            .tint(OTTheme.accent)
            .otCard(padding: 14, cornerRadius: 20)
            .transition(.opacity.combined(with: .move(edge: .top)))
        }

        // Speed & Appearance Controls
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 8) {
                HStack {
                    Text("节奏倍速")
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(OTTheme.inkSecondary)
                    Spacer()
                    if let plan = previewPlan {
                        let secs = max(1, Int(plan.totalDuration.rounded()))
                        Text(String(localized: "预计约 \(secs) 秒"))
                            .font(.caption.monospacedDigit().weight(.medium))
                            .foregroundStyle(tripAccent)
                    }
                }

                Picker("节奏倍速", selection: Binding(
                    get: { config.speed },
                    set: { next in
                        config.speed = next
                        config.saveDefaults()
                    }
                )) {
                    Text("1× 标准").tag(1.0)
                    Text("1.5× 紧凑").tag(1.5)
                    Text("2× 快节奏").tag(2.0)
                }
                .pickerStyle(.segmented)
            }

            Divider().overlay(OTTheme.border)

            VStack(alignment: .leading, spacing: 8) {
                Text("画面明暗")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(OTTheme.inkSecondary)

                Picker("画面明暗", selection: $config.appearance) {
                    ForEach(TripVideoAppearance.allCases) { mode in
                        Text(mode.label).tag(mode)
                    }
                }
                .pickerStyle(.segmented)
            }
        }
        .otCard(padding: 14, cornerRadius: 20)

        // Technical Specs Pill Strip
        HStack(spacing: 8) {
            specPill(icon: "aspectratio", text: config.aspectRatio.resolutionLabel)
            specPill(icon: "film", text: "30 fps · MP4")
            specPill(
                icon: config.flyover ? "paperplane.fill" : (hasMapboxToken ? "globe.asia.australia" : "map"),
                text: hasMapboxToken && MapboxTravelMapView.isSDKLinked
                    ? (config.flyover ? String(localized: "Mapbox 3D 飞越") : String(localized: "Mapbox 底图"))
                    : (config.flyover ? String(localized: "3D 矢量飞越") : String(localized: "矢量足迹"))
            )
        }

        // Primary CTA
        Button {
            startExport()
        } label: {
            Label("开始生成回放视频", systemImage: "film.stack")
                .font(.subheadline.weight(.semibold))
        }
        .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(16), height: 50, fullWidth: true))
        .disabled(previewPlan == nil)
        .accessibilityIdentifier("videoExport.startButton")
    }

    private var stageMockupPreview: some View {
        let darkPreview = config.appearance.resolveDark(mapIsDark: isMapDark)
        let paperBg = darkPreview ? Color(hex: 0x111110) : Color(hex: 0xFDFDFC)
        let cardBg = darkPreview ? Color(hex: 0x1A1A18) : Color.white
        let ink = darkPreview ? Color(hex: 0xF2F2EF) : Color(hex: 0x21201C)
        let inkMuted = darkPreview ? Color(hex: 0x918F88) : Color(hex: 0x63635E)
        let border = darkPreview ? Color(hex: 0x32322F) : Color(hex: 0xE5E5E0)

        let previewW: CGFloat = config.aspectRatio == .portrait ? 154 : 268
        let previewH: CGFloat = config.aspectRatio == .portrait ? 274 : 151

        return VStack(spacing: 10) {
            ZStack {
                paperBg

                // Decorative editorial route curve (tilts in 3D when Flyover is active)
                Canvas { context, sz in
                    var path = Path()
                    path.move(to: CGPoint(x: sz.width * 0.16, y: sz.height * 0.34))
                    path.addCurve(
                        to: CGPoint(x: sz.width * 0.78, y: sz.height * 0.28),
                        control1: CGPoint(x: sz.width * 0.38, y: sz.height * 0.18),
                        control2: CGPoint(x: sz.width * 0.56, y: sz.height * 0.44)
                    )
                    context.stroke(path, with: .color(tripAccent.opacity(0.3)), style: StrokeStyle(lineWidth: 2, dash: [4, 4]))

                    var drawn = Path()
                    drawn.move(to: CGPoint(x: sz.width * 0.16, y: sz.height * 0.34))
                    drawn.addQuadCurve(
                        to: CGPoint(x: sz.width * 0.52, y: sz.height * 0.31),
                        control: CGPoint(x: sz.width * 0.35, y: sz.height * 0.22)
                    )
                    context.stroke(drawn, with: .color(tripAccent), style: StrokeStyle(lineWidth: 2.8, lineCap: .round))
                }
                .rotation3DEffect(
                    .degrees(config.flyover ? 28 : 0),
                    axis: (x: 1, y: 0, z: 0),
                    perspective: 0.55
                )
                .rotationEffect(.degrees(config.flyover ? -8 : 0))
                .animation(.spring(duration: 0.35, bounce: 0.12), value: config.flyover)

                // Mini Header + Card Composition
                VStack(alignment: .leading, spacing: 6) {
                    HStack {
                        VStack(alignment: .leading, spacing: 1) {
                            Text("第 1 天")
                                .font(.system(size: 7, weight: .semibold, design: .monospaced))
                                .foregroundStyle(inkMuted)
                            Text(GeoMath.formatDateZh(trip.startDate))
                                .font(.system(size: 10, weight: .bold))
                                .foregroundStyle(ink)
                        }
                        Spacer()
                        BrandIconView(size: 11, style: .mark)
                    }

                    Spacer()

                    if config.aspectRatio == .portrait {
                        VStack(alignment: .leading, spacing: 4) {
                            if let cover = previewPlan?.covers.first {
                                AuthenticatedImageView(path: cover.thumbUrl, mimeTypeHint: cover.mimeType, contentMode: .fill, showsPlaceholderChrome: false)
                                    .frame(height: 68)
                                    .clipShape(RoundedRectangle(cornerRadius: 6, style: .continuous))
                            }
                            Text(trip.title)
                                .font(.system(size: 9, weight: .bold))
                                .foregroundStyle(ink)
                                .lineLimit(1)
                        }
                        .padding(6)
                        .background(cardBg, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 9, style: .continuous).strokeBorder(border, lineWidth: 0.6))
                        .rotationEffect(.degrees(-1.5))
                    } else {
                        HStack(alignment: .bottom) {
                            Spacer()
                            VStack(alignment: .leading, spacing: 3) {
                                if let cover = previewPlan?.covers.first {
                                    AuthenticatedImageView(path: cover.thumbUrl, mimeTypeHint: cover.mimeType, contentMode: .fill, showsPlaceholderChrome: false)
                                        .frame(width: 84, height: 52)
                                        .clipShape(RoundedRectangle(cornerRadius: 5, style: .continuous))
                                }
                                Text(trip.title)
                                    .font(.system(size: 8.5, weight: .bold))
                                    .foregroundStyle(ink)
                                    .lineLimit(1)
                            }
                            .padding(5)
                            .frame(width: 94)
                            .background(cardBg, in: RoundedRectangle(cornerRadius: 8, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 8, style: .continuous).strokeBorder(border, lineWidth: 0.6))
                            .rotationEffect(.degrees(1.5))
                        }
                    }

                    // Mini progress bar
                    HStack(spacing: 2) {
                        Capsule().fill(ink).frame(height: 2)
                        Capsule().fill(ink).frame(height: 2)
                        Capsule().fill(border).frame(height: 2)
                        Capsule().fill(border).frame(height: 2)
                    }
                    .padding(.top, 2)
                }
                .padding(.top, config.aspectRatio == .portrait && config.respectsSafeArea ? 14 : 10)
                .padding(.leading, 10)
                .padding(.trailing, config.aspectRatio == .portrait && config.respectsSafeArea ? 18 : 10)
                .padding(.bottom, config.aspectRatio == .portrait && config.respectsSafeArea ? 34 : 10)

                // Subtle safe-area dashed guide when enabled
                if config.aspectRatio == .portrait && config.respectsSafeArea {
                    VStack {
                        Spacer()
                        HStack {
                            Spacer()
                            VStack(spacing: 6) {
                                Circle().fill(inkMuted.opacity(0.22)).frame(width: 8, height: 8)
                                Circle().fill(inkMuted.opacity(0.22)).frame(width: 8, height: 8)
                                Circle().fill(inkMuted.opacity(0.22)).frame(width: 8, height: 8)
                            }
                            .padding(.trailing, 5)
                            .padding(.bottom, 34)
                        }
                    }
                    .allowsHitTesting(false)
                }
            }
            .frame(width: previewW, height: previewH)
            .clipShape(RoundedRectangle(cornerRadius: 18, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 18, style: .continuous)
                    .strokeBorder(OTTheme.border, lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.14), radius: 16, y: 6)
            .animation(.spring(duration: 0.34, bounce: 0.14), value: config.aspectRatio)
            .animation(.easeOut(duration: 0.2), value: config.respectsSafeArea)

            Text(trip.title)
                .font(.footnote.weight(.semibold))
                .foregroundStyle(OTTheme.ink)
            if let plan = previewPlan {
                Text(String(localized: "\(plan.stops.count) 站 · \(plan.chapters.count) 个视频章节 · 自动生成章节目录"))
                    .font(.caption2)
                    .foregroundStyle(OTTheme.inkTertiary)
            }
        }
        .frame(maxWidth: .infinity)
        .padding(.vertical, 6)
    }

    private func specPill(icon: String, text: String) -> some View {
        HStack(spacing: 4) {
            Image(systemName: icon)
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(OTTheme.inkTertiary)
            Text(text)
                .font(.caption2.monospaced().weight(.medium))
                .foregroundStyle(OTTheme.inkSecondary)
                .lineLimit(1)
                .minimumScaleFactor(0.72)
        }
        .frame(maxWidth: .infinity)
        .padding(.horizontal, 8)
        .padding(.vertical, 8)
        .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
    }

    // MARK: - 2. Rendering Progress Stage

    private var renderingStageView: some View {
        let frac = max(0.02, min(1.0, progress?.fraction ?? 0.02))
        let pct = Int((frac * 100).rounded())
        let isPortrait = config.aspectRatio == .portrait
        let previewW: CGFloat = isPortrait ? 196 : 312
        let previewH: CGFloat = isPortrait ? 348 : 176

        return VStack(spacing: 18) {
            ZStack {
                OTTheme.inlineFill
                if let img = progress?.previewImage {
                    Image(uiImage: img)
                        .resizable()
                        .scaledToFill()
                } else {
                    VStack(spacing: 10) {
                        BrandIconView(size: 46, style: .mark, animated: true, looping: true)
                        Text("正在准备画布…")
                            .font(.caption)
                            .foregroundStyle(OTTheme.inkTertiary)
                    }
                }
            }
            .frame(maxWidth: previewW)
            .aspectRatio(previewW / previewH, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 20, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 20, style: .continuous)
                    .strokeBorder(OTTheme.border, lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.16), radius: 20, y: 8)
            .padding(.top, 8)

            VStack(spacing: 10) {
                HStack {
                    Text(progress?.phase.label ?? String(localized: "正在生成回放视频…"))
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)
                        .minimumScaleFactor(0.85)
                    Spacer(minLength: 8)
                    Text("\(pct)%")
                        .font(.subheadline.monospacedDigit().weight(.bold))
                        .foregroundStyle(tripAccent)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }

                ProgressView(value: frac, total: 1.0)
                    .tint(tripAccent)

                Text("全程本地硬件编码，不消耗额外流量，请保持应用在前台")
                    .font(.caption)
                    .foregroundStyle(OTTheme.inkTertiary)
                    .frame(maxWidth: .infinity, alignment: .leading)
            }
            .otCard(padding: 16, cornerRadius: 20)

            Button("取消导出", role: .destructive) {
                cancelExportAndCleanup()
            }
            .font(.subheadline.weight(.medium))
            .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 42, horizontalPadding: 28))
        }
    }

    // MARK: - 3. Export Completed Stage (Preview + Save + Share + Chapters)

    private func completedStageView(_ res: TripVideoExportResult) -> some View {
        let isPortrait = res.height > res.width
        let playerH: CGFloat = isPortrait ? 370 : 210

        return VStack(spacing: 16) {
            // Inline Looping Video Preview
            ZStack {
                Color.black
                if let player {
                    VideoPlayer(player: player)
                }
            }
            .frame(maxWidth: .infinity)
            .frame(height: playerH)
            .clipShape(RoundedRectangle(cornerRadius: 22, style: .continuous))
            .overlay(
                RoundedRectangle(cornerRadius: 22, style: .continuous)
                    .strokeBorder(OTTheme.border, lineWidth: 1)
            )
            .shadow(color: .black.opacity(0.16), radius: 18, y: 6)
            .accessibilityIdentifier("videoExport.resultPreview")

            // Metadata Strip
            HStack(spacing: 8) {
                specPill(icon: "checkmark.circle.fill", text: "\(res.width)×\(res.height)")
                specPill(icon: "clock", text: res.formattedDuration)
                specPill(icon: "doc", text: res.formattedFileSize)
            }

            if let errorMessage {
                HStack(spacing: 8) {
                    Image(systemName: "exclamationmark.circle.fill")
                    Text(errorMessage).font(.caption)
                    Spacer()
                }
                .foregroundStyle(OTTheme.danger)
                .padding(10)
                .background(OTTheme.danger.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }

            // Primary Save & Share Actions
            HStack(spacing: 10) {
                Button {
                    Task { await saveToPhotos(url: res.fileURL) }
                } label: {
                    HStack(spacing: 6) {
                        if isSavingToPhotos {
                            ProgressView().controlSize(.small).tint(OTTheme.background)
                        } else {
                            Image(systemName: savedToPhotos ? "checkmark" : "square.and.arrow.down")
                        }
                        Text(savedToPhotos ? String(localized: "已存相册") : String(localized: "保存到相册"))
                    }
                    .font(.subheadline.weight(.semibold))
                }
                .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(14), height: 46, fullWidth: true))
                .disabled(isSavingToPhotos)
                .accessibilityIdentifier("videoExport.saveToPhotosButton")

                Button {
                    sharePayload = SharePayload(url: res.fileURL)
                } label: {
                    Label("分享视频", systemImage: "square.and.arrow.up")
                        .font(.subheadline.weight(.semibold))
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .rounded(14), height: 46, fullWidth: true))
                .accessibilityIdentifier("videoExport.shareButton")
            }

            // Chapter Timestamps Card (matching Web's exported chapters file)
            if !res.chapters.isEmpty {
                VStack(alignment: .leading, spacing: 10) {
                    HStack {
                        Label("视频章节目录", systemImage: "list.bullet.rectangle")
                            .font(.subheadline.weight(.semibold))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                        Spacer(minLength: 8)
                        Button {
                            UIPasteboard.general.string = res.chapterCopyText
                            copiedChapters = true
                            appState.showToast(String(localized: "已复制视频章节目录"))
                        } label: {
                            Label(copiedChapters ? String(localized: "已复制") : String(localized: "复制章节"), systemImage: copiedChapters ? "checkmark" : "doc.on.doc")
                                .font(.caption.weight(.semibold))
                        }
                        .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 28, horizontalPadding: 10))
                        .fixedSize(horizontal: true, vertical: false)
                        .accessibilityIdentifier("videoExport.copyChaptersButton")
                    }

                    VStack(alignment: .leading, spacing: 6) {
                        ForEach(res.chapters) { chapter in
                            HStack(spacing: 10) {
                                Text(chapter.timestamp)
                                    .font(.caption.monospaced().weight(.semibold))
                                    .foregroundStyle(tripAccent)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.85)
                                    .frame(width: 44, alignment: .leading)
                                Text(chapter.title)
                                    .font(.caption)
                                    .foregroundStyle(OTTheme.inkSecondary)
                                    .lineLimit(1)
                                Spacer()
                            }
                        }
                    }
                    .padding(10)
                    .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
                .otCard(padding: 14, cornerRadius: 20)
            }

            Button {
                teardownPlayer()
                try? FileManager.default.removeItem(at: res.fileURL)
                result = nil
                savedToPhotos = false
                copiedChapters = false
                errorMessage = nil
            } label: {
                Label("重新调整比例并导出", systemImage: "slider.horizontal.3")
                    .font(.footnote.weight(.medium))
                    .foregroundStyle(OTTheme.inkSecondary)
            }
            .padding(.top, 4)
        }
    }

    // MARK: - Actions & Player Lifecycle

    private func startExport() {
        guard let snapshot = appState.snapshot else { return }
        config.saveDefaults()
        errorMessage = nil
        savedToPhotos = false
        copiedChapters = false
        isExporting = true
        progress = TripVideoExportProgress(phase: .preparingMedia(loaded: 0, total: 0), fraction: 0.02, previewImage: nil)

        // Compute fog weights matching MapTabView
        var momentCountsByPlace: [String: Int] = [:]
        for m in snapshot.moments {
            if let pid = m.placeId { momentCountsByPlace[pid, default: 0] += 1 }
        }
        let weighted = snapshot.places.map { place in
            (CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude), max(1, momentCountsByPlace[place.id] ?? 0))
        }
        let fog = CityRegionsStore.shared.computeFogOfWar(weightedCoordinates: weighted)

        exportTask = Task {
            do {
                let output = try await TripPlaybackVideoExporter.export(
                    trip: trip,
                    snapshot: snapshot,
                    availableYears: appState.availableYears,
                    fogWeights: fog.weights,
                    showFog: appState.mapSettings.showFog,
                    isMapDark: isMapDark,
                    mapSettings: appState.mapSettings,
                    systemDark: colorScheme == .dark,
                    config: config
                ) { update in
                    self.progress = update
                }
                guard !Task.isCancelled else {
                    try? FileManager.default.removeItem(at: output.fileURL)
                    return
                }
                self.isExporting = false
                self.result = output
                setupLoopingPlayer(for: output.fileURL)
            } catch let err as TripVideoExportError where err == .cancelled {
                self.isExporting = false
            } catch is CancellationError {
                self.isExporting = false
            } catch {
                self.isExporting = false
                self.errorMessage = error.localizedDescription
            }
        }
    }

    private func cancelExportAndCleanup() {
        exportTask?.cancel()
        exportTask = nil
        isExporting = false
    }

    private func saveToPhotos(url: URL) async {
        isSavingToPhotos = true
        errorMessage = nil
        defer { isSavingToPhotos = false }
        do {
            try await TripPlaybackVideoExporter.saveToPhotoLibrary(fileURL: url)
            savedToPhotos = true
            appState.showToast(String(localized: "回放视频已保存到相册"))
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func setupLoopingPlayer(for url: URL) {
        teardownPlayer()
        let item = AVPlayerItem(url: url)
        let avPlayer = AVPlayer(playerItem: item)
        avPlayer.isMuted = true
        playerEndObserver = NotificationCenter.default.addObserver(
            forName: .AVPlayerItemDidPlayToEndTime,
            object: item,
            queue: .main
        ) { [weak avPlayer] _ in
            Task { @MainActor in
                avPlayer?.seek(to: .zero)
                avPlayer?.play()
            }
        }
        self.player = avPlayer
        avPlayer.play()
    }

    private func teardownPlayer() {
        player?.pause()
        if let obs = playerEndObserver {
            NotificationCenter.default.removeObserver(obs)
            playerEndObserver = nil
        }
        player = nil
    }
}

private struct VideoShareActivitySheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
