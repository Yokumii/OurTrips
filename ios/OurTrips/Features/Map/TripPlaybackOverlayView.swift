import SwiftUI
import UIKit

/// Native iOS 26 editorial Trip Playback UI harmonizing OurTrips Web's `trip-map` story player
/// with mobile ergonomics:
/// - Standard Mode: Floating top live-clock glass pill + sleek bottom editorial story card
///   (scrubbable segmented progress bar with floating preview tooltip, Intro mosaic, Day opener
///   itinerary, Stop card with swipeable photo viewer + interactive thumbnails + caption + cost badge,
///   Summary stats grid + Replay, and collapsible mini-bar).
/// - Full-Screen Story Presentation Mode ("沉浸放映"): Rolling editorial day/time header,
///   brand pill, fanned intro collage, alternating-tilt Polaroid photo cards, bottom progress bar,
///   and auto-hiding glass controls.
struct TripPlaybackOverlayView: View {
    let engine: TripPlaybackEngine
    let supports3DFlyover: Bool
    let onOpenLightbox: ([MediaDTO], Int) -> Void
    let onOpenCalendarDate: (String) -> Void
    let onExportVideo: () -> Void
    let onClose: () -> Void

    @State private var scrubbingSlideIndex: Int? = nil
    @State private var scrubbingProgressX: CGFloat = 0
    @State private var stageControlsVisible: Bool = true
    @State private var stageIdleTask: Task<Void, Never>? = nil

    private let selectionHaptic = UISelectionFeedbackGenerator()

    private var tripAccent: Color {
        Color(hexString: engine.tripColorHex, fallback: OTTheme.accent)
    }

    var body: some View {
        Group {
            if engine.isPresentingStage {
                storyStageOverlay
                    .transition(.opacity)
            } else {
                standardPlaybackOverlay
                    .transition(.opacity)
            }
        }
        .animation(.spring(duration: 0.34, bounce: 0.14), value: engine.isPresentingStage)
        .onChange(of: engine.isPresentingStage) { _, presenting in
            if presenting {
                wakeStageControls()
            } else {
                stageIdleTask?.cancel()
                stageIdleTask = nil
                stageControlsVisible = true
            }
        }
        .onChange(of: engine.isPlaying) { _, _ in
            if engine.isPresentingStage {
                wakeStageControls()
            }
        }
        .onDisappear {
            stageIdleTask?.cancel()
            stageIdleTask = nil
        }
    }

    // MARK: - 1. Standard Playback Mode (Top Pill + Collapsible Editorial Card)

    private var standardPlaybackOverlay: some View {
        VStack(spacing: 10) {
            standardTopBar

            Spacer(minLength: 8)

            if engine.isCardCollapsed {
                collapsedMiniBar
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            } else {
                editorialPlaybackCard
                    .transition(.move(edge: .bottom).combined(with: .opacity))
            }
        }
        .padding(.horizontal, 14)
        .padding(.top, 6)
        .padding(.bottom, 10)
        .animation(.spring(duration: 0.32, bounce: 0.12), value: engine.isCardCollapsed)
    }

    private var standardTopBar: some View {
        GlassEffectContainer(spacing: 8) {
            HStack(spacing: 8) {
                // Live transport mode + day + rolling clock + active stop pill
                HStack(spacing: 8) {
                    ZStack {
                        Circle()
                            .fill(tripAccent.opacity(0.18))
                            .frame(width: 24, height: 24)
                        Image(systemName: (engine.mapOverlay?.activeMode ?? .car).sfSymbol)
                            .font(.system(size: 11, weight: .semibold))
                            .foregroundStyle(tripAccent)
                    }

                    if let clock = engine.currentClock {
                        HStack(spacing: 5) {
                            Text(clock.formattedDayLabel)
                                .font(.caption2.monospaced().weight(.semibold))
                                .foregroundStyle(OTTheme.ink)
                                .contentTransition(.numericText())
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)

                            Text(clock.formattedDateAndTime)
                                .font(.caption2.monospaced())
                                .foregroundStyle(OTTheme.inkSecondary)
                                .contentTransition(.numericText())
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                    } else if let trip = engine.trip {
                        Text(trip.title)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }

                    if let stop = engine.currentStop {
                        Circle()
                            .fill(OTTheme.inkTertiary.opacity(0.5))
                            .frame(width: 3, height: 3)
                        Text(stop.shortPlaceName)
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                            .truncationMode(.tail)
                    }
                }
                .padding(.leading, 6)
                .padding(.trailing, 12)
                .frame(height: 38)
                .glassEffect(.regular, in: .capsule)
                .accessibilityIdentifier("playback.liveClockPill")

                Spacer(minLength: 4)

                // Collapse / Expand card button so user can admire the full animated map
                Button {
                    engine.setCardCollapsed(!engine.isCardCollapsed)
                } label: {
                    Image(systemName: engine.isCardCollapsed ? "chevron.up" : "chevron.down")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(OTTheme.ink)
                        .frame(width: 38, height: 38)
                        .contentShape(.circle)
                        .glassEffect(.regular.interactive(), in: .circle)
                }
                .buttonStyle(.plain)
                .accessibilityLabel(engine.isCardCollapsed ? String(localized: "展开回放卡片") : String(localized: "收起回放卡片"))
                .accessibilityIdentifier("playback.collapseButton")

                // Close playback
                Button {
                    onClose()
                } label: {
                    Image(systemName: "xmark")
                        .font(.system(size: 13, weight: .semibold))
                        .foregroundStyle(OTTheme.ink)
                        .frame(width: 38, height: 38)
                        .contentShape(.circle)
                        .glassEffect(.regular.interactive(), in: .circle)
                }
                .buttonStyle(.plain)
                .accessibilityLabel("退出回放")
                .accessibilityIdentifier("playback.closeButton")
            }
        }
    }

    // MARK: - Collapsed Mini Bar

    private var collapsedMiniBar: some View {
        VStack(spacing: 0) {
            segmentedProgressBar(includeDayOpeners: true, height: 2.5, showsTooltip: false)
                .padding(.horizontal, 14)
                .padding(.top, 9)

            HStack(spacing: 10) {
                Button {
                    engine.setCardCollapsed(false)
                } label: {
                    VStack(alignment: .leading, spacing: 2) {
                        if let trip = engine.trip {
                            Text(trip.title)
                                .font(.caption2.weight(.medium))
                                .foregroundStyle(OTTheme.inkTertiary)
                                .lineLimit(1)
                        }
                        if let slide = engine.currentSlide {
                            Text(engine.label(for: slide))
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(OTTheme.ink)
                                .lineLimit(1)
                        }
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .contentShape(Rectangle())
                }
                .buttonStyle(.plain)

                HStack(spacing: 6) {
                    Button {
                        engine.previousSlide()
                    } label: {
                        Image(systemName: "chevron.left")
                            .font(.caption.weight(.semibold))
                            .frame(width: 32, height: 32)
                    }
                    .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))
                    .disabled(engine.slideIndex <= 0)

                    Button {
                        engine.togglePlayPause()
                    } label: {
                        Image(systemName: engine.isPlaying ? "pause.fill" : "play.fill")
                            .font(.caption.weight(.semibold))
                            .frame(width: 34, height: 32)
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))

                    Button {
                        engine.nextSlide()
                    } label: {
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .frame(width: 32, height: 32)
                    }
                    .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))
                    .disabled(engine.slideIndex >= engine.slides.count - 1)
                }
            }
            .padding(.horizontal, 14)
            .padding(.vertical, 10)
        }
        .background(OTTheme.surface.opacity(0.95), in: RoundedRectangle(cornerRadius: 20, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 20, style: .continuous)
                .strokeBorder(OTTheme.border, lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.16), radius: 18, y: 6)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("playback.miniBar")
    }

    // MARK: - Main Editorial Bottom Card

    private var editorialPlaybackCard: some View {
        VStack(alignment: .leading, spacing: 0) {
            // Segmented Story Progress Bar (interactive tap + scrub with floating tooltip)
            segmentedProgressBar(includeDayOpeners: true, height: 3, showsTooltip: true)
                .padding(.horizontal, 14)
                .padding(.top, 11)
                .padding(.bottom, 6)

            // Dynamic Slide Body
            Group {
                if let slide = engine.currentSlide, let trip = engine.trip {
                    switch slide {
                    case .intro:
                        introSlideContent(trip: trip)
                    case .day(let day, let dateKey, let placeNames, _):
                        dayOpenerSlideContent(day: day, dateKey: dateKey, placeNames: placeNames)
                    case .stop(let stopIdx):
                        if engine.stops.indices.contains(stopIdx) {
                            stopSlideContent(stop: engine.stops[stopIdx])
                        }
                    case .summary:
                        summarySlideContent(trip: trip)
                    }
                }
            }
            .id(engine.currentSlide?.id ?? "none")
            .transition(.opacity.combined(with: .scale(scale: 0.985)))
            .animation(.easeOut(duration: 0.22), value: engine.currentSlide?.id)
            .padding(.horizontal, 14)
            .padding(.bottom, 10)

            Divider()
                .overlay(OTTheme.border)

            // Unified Footer Controls
            footerControlDock
                .padding(.horizontal, 10)
                .padding(.vertical, 8)
        }
        .background(OTTheme.surface.opacity(0.96), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(OTTheme.border, lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.18), radius: 22, y: 10)
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("playback.card")
    }

    // MARK: - Slide Views (Standard Card)

    private func introSlideContent(trip: TripDTO) -> some View {
        VStack(alignment: .leading, spacing: 10) {
            VStack(alignment: .leading, spacing: 3) {
                HStack(spacing: 6) {
                    Circle()
                        .fill(tripAccent)
                        .frame(width: 7, height: 7)
                    Text("旅程回放")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(OTTheme.inkTertiary)
                }

                Text(trip.title)
                    .font(.title3.weight(.bold))
                    .tracking(-0.3)
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(2)

                let range = GeoMath.formatDateRangeZh(startDate: trip.startDate, endDate: trip.endDate)
                let meta = String(localized: "\(range) · \(trip.dayCount) 天 · \(engine.stops.count) 条记录")
                Text(meta)
                    .font(.caption.monospacedDigit())
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
            }

            let introCovers = Array(engine.covers.prefix(3))
            if !introCovers.isEmpty {
                coverMosaicRow(media: introCovers)
            }
        }
        .padding(.top, 2)
    }

    private func dayOpenerSlideContent(day: Int, dateKey: String, placeNames: [String]) -> some View {
        VStack(alignment: .leading, spacing: 8) {
            Text(String(localized: "第 \(day) 天"))
                .font(.caption.monospaced().weight(.semibold))
                .foregroundStyle(tripAccent)
                .lineLimit(1)
                .fixedSize()
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(tripAccent.opacity(0.12), in: Capsule())

            HStack(alignment: .firstTextBaseline, spacing: 8) {
                Text(GeoMath.formatDateZh(dateKey))
                    .font(.title3.weight(.bold))
                    .tracking(-0.3)
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
                Text(GeoMath.weekdayShortZh(dateKey))
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(1)
                    .fixedSize()
            }

            if !placeNames.isEmpty {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(Array(placeNames.enumerated()), id: \.offset) { idx, name in
                            if idx > 0 {
                                Image(systemName: "arrow.right")
                                    .font(.system(size: 9, weight: .semibold))
                                    .foregroundStyle(OTTheme.inkTertiary)
                            }
                            Text(name)
                                .font(.caption.weight(.medium))
                                .foregroundStyle(OTTheme.inkSecondary)
                                .lineLimit(1)
                                .fixedSize()
                                .padding(.horizontal, 8)
                                .padding(.vertical, 4)
                                .background(OTTheme.inlineFill, in: Capsule())
                        }
                    }
                }
            }
        }
        .padding(.vertical, 4)
    }

    private func stopSlideContent(stop: PlaybackStop) -> some View {
        let images = stop.images
        let safePhotoIdx = images.isEmpty ? 0 : max(0, min(engine.photoIndex, images.count - 1))

        return VStack(alignment: .leading, spacing: 8) {
            // Compact stop header: Place name + Author (org) + Date/Calendar shortcut
            HStack(alignment: .center, spacing: 8) {
                VStack(alignment: .leading, spacing: 1) {
                    Text(stop.placeName)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)

                    HStack(spacing: 6) {
                        Text("\(String(localized: "第 \(stop.day) 天")) · \(GeoMath.formatDateZh(stop.dateKey))\(stop.time.map { " \($0)" } ?? "")")
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.85)

                        if engine.isOrganization {
                            Text("· \(stop.moment.authorName)")
                                .font(.caption2.weight(.medium))
                                .foregroundStyle(OTTheme.inkSecondary)
                                .lineLimit(1)
                                .truncationMode(.tail)
                        }
                    }
                }

                Spacer(minLength: 4)

                Button {
                    onOpenCalendarDate(stop.dateKey)
                } label: {
                    Image(systemName: "calendar")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(OTTheme.inkSecondary)
                        .frame(width: 28, height: 28)
                        .background(OTTheme.inlineFill, in: Circle())
                }
                .buttonStyle(.plain)
                .accessibilityLabel("查看当天记录")
            }

            // Hero Photo Viewer (swipeable left/right + tappable for Lightbox)
            if !images.isEmpty {
                let activeMedia = images[safePhotoIdx]
                ZStack(alignment: .topTrailing) {
                    AuthenticatedImageView(
                        path: activeMedia.url,
                        mimeTypeHint: activeMedia.mimeType,
                        contentMode: .fill
                    )
                    .id(activeMedia.id)
                    .transition(.opacity)
                    .animation(.easeInOut(duration: 0.28), value: activeMedia.id)
                    .frame(maxWidth: .infinity)
                    .frame(height: images.count > 1 ? 164 : 182)
                    .clipped()
                    .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                    .overlay(
                        RoundedRectangle(cornerRadius: 13, style: .continuous)
                            .strokeBorder(OTTheme.border.opacity(0.6), lineWidth: 0.5)
                    )
                    .contentShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                    .onTapGesture {
                        onOpenLightbox(images, safePhotoIdx)
                    }
                    .gesture(
                        DragGesture(minimumDistance: 28)
                            .onEnded { value in
                                guard abs(value.translation.width) > abs(value.translation.height) * 1.25 else { return }
                                if value.translation.width < -28 {
                                    engine.stepPhoto(direction: 1)
                                } else if value.translation.width > 28 {
                                    engine.stepPhoto(direction: -1)
                                }
                            }
                    )

                    if images.count > 1 {
                        Text("\(safePhotoIdx + 1) / \(images.count)")
                            .font(.system(size: 10, weight: .semibold, design: .monospaced))
                            .foregroundStyle(.white)
                            .padding(.horizontal, 7)
                            .padding(.vertical, 3)
                            .background(.black.opacity(0.55), in: Capsule())
                            .padding(8)
                    }
                }

                // Interactive Thumbnail Strip when multiple photos exist
                if images.count > 1 {
                    ScrollViewReader { proxy in
                        ScrollView(.horizontal, showsIndicators: false) {
                            HStack(spacing: 6) {
                                ForEach(Array(images.enumerated()), id: \.element.id) { idx, media in
                                    let isSelected = idx == safePhotoIdx
                                    Button {
                                        engine.selectPhoto(index: idx)
                                    } label: {
                                        AuthenticatedImageView(
                                            path: media.thumbUrl,
                                            mimeTypeHint: media.mimeType,
                                            contentMode: .fill,
                                            showsPlaceholderChrome: false
                                        )
                                        .frame(width: 40, height: 40)
                                        .clipShape(RoundedRectangle(cornerRadius: 7, style: .continuous))
                                        .opacity(isSelected ? 1.0 : 0.52)
                                        .overlay(
                                            RoundedRectangle(cornerRadius: 7, style: .continuous)
                                                .strokeBorder(isSelected ? OTTheme.ink : .clear, lineWidth: 2)
                                        )
                                    }
                                    .buttonStyle(.plain)
                                    .id(idx)
                                    .accessibilityLabel(String(localized: "查看第 \(idx + 1) 张照片"))
                                }
                            }
                        }
                        .onChange(of: safePhotoIdx) { _, nextIdx in
                            withAnimation(.easeOut(duration: 0.2)) {
                                proxy.scrollTo(nextIdx, anchor: .center)
                            }
                        }
                    }
                }
            }

            // Editorial caption: tight-fitting for short captions, scrollable for multi-line stories
            if !stop.moment.text.isEmpty {
                let isLongCaption = stop.moment.text.count > (images.isEmpty ? 120 : 54) || stop.moment.text.contains("\n")
                if isLongCaption {
                    ScrollView(.vertical, showsIndicators: false) {
                        Text(stop.moment.text)
                            .font(.footnote)
                            .foregroundStyle(OTTheme.inkSecondary)
                            .lineSpacing(3)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    }
                    .frame(height: images.isEmpty ? 112 : 64)
                } else {
                    Text(stop.moment.text)
                        .font(.footnote)
                        .foregroundStyle(OTTheme.inkSecondary)
                        .lineSpacing(3)
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .fixedSize(horizontal: false, vertical: true)
                }
            }

            // Optional Cost / Food verdict chip
            if let cost = stop.moment.cost {
                stopCostBadge(cost)
            }
        }
        .padding(.top, 2)
    }

    @ViewBuilder
    private func stopCostBadge(_ cost: CostInfo) -> some View {
        let isFood = cost.kind == .food
        let itemText = cost.items.joined(separator: "、")
        let title = itemText.isEmpty ? (isFood ? String(localized: "美食") : String(localized: "花费")) : itemText

        HStack(spacing: 6) {
            Image(systemName: isFood ? "fork.knife" : "receipt")
                .font(.system(size: 10, weight: .semibold))
                .foregroundStyle(OTTheme.inkTertiary)

            Text(title)
                .font(.caption2.weight(.medium))
                .foregroundStyle(OTTheme.ink)
                .lineLimit(1)

            if let verdict = cost.verdict {
                Text(verdict.label(for: cost.kind))
                    .font(.system(size: 10, weight: .semibold))
                    .foregroundStyle(OTTheme.colorForVerdict(verdict))
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                    .padding(.horizontal, 5)
                    .padding(.vertical, 1.5)
                    .background(OTTheme.colorForVerdict(verdict).opacity(0.12), in: Capsule())
            }

            Spacer(minLength: 4)

            if let amount = cost.amount {
                Text(GeoMath.formatCurrency(amount, currency: cost.currency))
                    .font(.caption2.monospacedDigit().weight(.semibold))
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
            }
        }
        .padding(.horizontal, 9)
        .padding(.vertical, 6)
        .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 9, style: .continuous))
    }

    private func summarySlideContent(trip: TripDTO) -> some View {
        let stats = engine.summaryStats
        let colCount = stats.count <= 4 ? 2 : 3
        let cols = Array(repeating: GridItem(.flexible(), spacing: 6), count: colCount)

        return VStack(alignment: .leading, spacing: 10) {
            ViewThatFits(in: .horizontal) {
                HStack(alignment: .center, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("旅程回顾")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(tripAccent)
                            .lineLimit(1)
                        Text(trip.title)
                            .font(.title3.weight(.bold))
                            .tracking(-0.3)
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                    }
                    .fixedSize(horizontal: true, vertical: false)

                    Spacer(minLength: 8)

                    HStack(spacing: 6) {
                        summaryExportVideoButton(fullWidth: false)
                        summaryReplayButton(fullWidth: false)
                    }
                    .fixedSize(horizontal: true, vertical: false)
                }

                VStack(alignment: .leading, spacing: 8) {
                    VStack(alignment: .leading, spacing: 2) {
                        Text("旅程回顾")
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(tripAccent)
                            .lineLimit(1)
                        Text(trip.title)
                            .font(.title3.weight(.bold))
                            .tracking(-0.3)
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(2)
                            .fixedSize(horizontal: false, vertical: true)
                    }

                    HStack(spacing: 8) {
                        summaryExportVideoButton(fullWidth: true)
                        summaryReplayButton(fullWidth: true)
                    }
                }
            }

            LazyVGrid(columns: cols, spacing: 6) {
                ForEach(stats, id: \.label) { stat in
                    VStack(alignment: .leading, spacing: 1) {
                        Text(stat.value)
                            .font(.subheadline.monospacedDigit().weight(.bold))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                        Text(stat.label)
                            .font(.system(size: 10.5))
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 10)
                    .padding(.vertical, 7)
                    .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
            }

            let summaryCovers = Array(engine.covers.prefix(3))
            if !summaryCovers.isEmpty {
                coverMosaicRow(media: summaryCovers)
            }
        }
        .padding(.top, 2)
    }

    private func summaryExportVideoButton(fullWidth: Bool) -> some View {
        Button {
            onExportVideo()
        } label: {
            Label("导出视频", systemImage: "film")
                .font(.caption.weight(.semibold))
        }
        .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 11, fullWidth: fullWidth))
    }

    private func summaryReplayButton(fullWidth: Bool) -> some View {
        Button {
            engine.replay()
        } label: {
            Label("重新播放", systemImage: "arrow.counterclockwise")
                .font(.caption.weight(.semibold))
        }
        .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 12, fullWidth: fullWidth))
        .accessibilityIdentifier("playback.replayButton")
    }

    private func coverMosaicRow(media: [MediaDTO]) -> some View {
        HStack(spacing: 5) {
            ForEach(media) { item in
                AuthenticatedImageView(
                    path: item.thumbUrl,
                    mimeTypeHint: item.mimeType,
                    contentMode: .fill,
                    showsPlaceholderChrome: false
                )
                .frame(maxWidth: .infinity)
                .frame(height: 82)
                .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
            }
        }
    }

    // MARK: - Footer Control Dock

    private var footerControlDock: some View {
        HStack(spacing: 5) {
            // Left transport cluster
            HStack(spacing: 5) {
                Button {
                    engine.previousSlide()
                } label: {
                    Image(systemName: "chevron.left")
                        .font(.system(size: 13, weight: .semibold))
                        .frame(width: 34, height: 34)
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 34, horizontalPadding: 0))
                .disabled(engine.slideIndex <= 0)
                .contextMenu {
                    Button {
                        engine.stepDay(-1)
                    } label: {
                        Label("上一天", systemImage: "backward.end")
                    }
                    Button {
                        engine.jumpToSlide(0, play: engine.isPlaying)
                    } label: {
                        Label("回到开头", systemImage: "arrow.uturn.left")
                    }
                }
                .accessibilityLabel("上一站")
                .accessibilityIdentifier("playback.prevButton")

                Button {
                    engine.togglePlayPause()
                } label: {
                    HStack(spacing: 5) {
                        Image(systemName: engine.isPlaying ? "pause.fill" : "play.fill")
                            .font(.system(size: 12, weight: .semibold))
                        Text(engine.isPlaying ? String(localized: "暂停") : (engine.slideIndex >= engine.slides.count - 1 ? String(localized: "重播") : String(localized: "播放")))
                            .font(.caption.weight(.semibold))
                    }
                    .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 34, horizontalPadding: 12))
                .accessibilityIdentifier("playback.playPauseButton")

                Button {
                    engine.nextSlide()
                } label: {
                    Image(systemName: "chevron.right")
                        .font(.system(size: 13, weight: .semibold))
                        .frame(width: 34, height: 34)
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 34, horizontalPadding: 0))
                .disabled(engine.slideIndex >= engine.slides.count - 1)
                .contextMenu {
                    Button {
                        engine.stepDay(1)
                    } label: {
                        Label("下一天", systemImage: "forward.end")
                    }
                    Button {
                        engine.jumpToSlide(engine.slides.count - 1, play: false)
                    } label: {
                        Label("跳到回顾", systemImage: "flag.checkered")
                    }
                }
                .accessibilityLabel("下一站")
                .accessibilityIdentifier("playback.nextButton")
            }

            Spacer(minLength: 4)

            // Right experience cluster: Speed + 3D Flyover + Story Stage Presentation + Video Export
            HStack(spacing: 4) {
                Button {
                    engine.cycleSpeed()
                } label: {
                    Text(engine.speedLabel)
                        .font(.caption.monospaced().weight(.semibold))
                        .contentTransition(.numericText())
                        .frame(minWidth: 24)
                        .fixedSize(horizontal: true, vertical: false)
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 8))
                .accessibilityLabel("切换回放倍速")
                .accessibilityValue(engine.speedLabel)
                .accessibilityIdentifier("playback.speedButton")

                if supports3DFlyover {
                    Button {
                        engine.toggleFlyover()
                    } label: {
                        Image(systemName: engine.isFlyover ? "mountain.2.fill" : "mountain.2")
                            .font(.system(size: 13, weight: .medium))
                            .foregroundStyle(engine.isFlyover ? OTTheme.background : OTTheme.ink)
                            .frame(width: 32, height: 32)
                            .background(engine.isFlyover ? OTTheme.ink : OTTheme.surface, in: Circle())
                            .overlay(
                                Circle().strokeBorder(engine.isFlyover ? OTTheme.ink : OTTheme.border, lineWidth: 1)
                            )
                    }
                    .buttonStyle(.plain)
                    .accessibilityLabel("飞越视角")
                    .accessibilityIdentifier("playback.flyoverButton")
                }

                Button {
                    engine.setStagePresentation(true)
                } label: {
                    Image(systemName: "play.rectangle")
                        .font(.system(size: 13, weight: .medium))
                        .frame(width: 32, height: 32)
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))
                .accessibilityLabel("沉浸放映")
                .accessibilityIdentifier("playback.stageButton")

                Button {
                    onExportVideo()
                } label: {
                    Image(systemName: "film")
                        .font(.system(size: 13, weight: .medium))
                        .frame(width: 32, height: 32)
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 0))
                .accessibilityLabel("导出回放视频")
                .accessibilityIdentifier("playback.exportVideoButton")
            }
        }
    }

    // MARK: - Interactive Scrubbable Segmented Progress Bar

    private func segmentedProgressBar(includeDayOpeners: Bool, height: CGFloat, showsTooltip: Bool) -> some View {
        let indexedSlides: [(index: Int, slide: PlaybackSlide)] = engine.slides.enumerated().compactMap { idx, slide in
            if !includeDayOpeners && slide.isDayOpener {
                return nil
            }
            return (idx, slide)
        }

        return GeometryReader { geo in
            let barWidth = max(1, geo.size.width)
            let count = max(1, indexedSlides.count)

            ZStack(alignment: .topLeading) {
                HStack(spacing: count > 24 ? 2 : 3) {
                    ForEach(indexedSlides, id: \.index) { entry in
                        let fill = engine.progressAmount(for: entry.index)
                        let isScrubTarget = scrubbingSlideIndex == entry.index

                        GeometryReader { segGeo in
                            ZStack(alignment: .leading) {
                                Capsule()
                                    .fill(OTTheme.border.opacity(isScrubTarget ? 1.0 : 0.85))
                                Capsule()
                                    .fill(isScrubTarget ? tripAccent : OTTheme.ink)
                                    .frame(width: segGeo.size.width * fill)
                            }
                        }
                        .frame(height: isScrubTarget ? height + 1.5 : height)
                    }
                }
                .frame(maxWidth: .infinity, maxHeight: .infinity, alignment: .center)

                // Floating scrub preview tooltip above finger
                if showsTooltip,
                   let scrubIdx = scrubbingSlideIndex,
                   engine.slides.indices.contains(scrubIdx) {
                    let tipText = engine.label(for: engine.slides[scrubIdx])
                    let clampedX = max(72, min(barWidth - 72, scrubbingProgressX))
                    Text(tipText)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)
                        .padding(.horizontal, 10)
                        .padding(.vertical, 5)
                        .background(OTTheme.surface.opacity(0.96), in: Capsule())
                        .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 1))
                        .shadow(color: .black.opacity(0.14), radius: 8, y: 2)
                        .position(x: clampedX, y: -16)
                        .allowsHitTesting(false)
                        .transition(.opacity)
                }
            }
            .contentShape(Rectangle())
            .gesture(
                DragGesture(minimumDistance: 0)
                    .onChanged { value in
                        let frac = max(0, min(0.9999, value.location.x / barWidth))
                        let visualIdx = min(indexedSlides.count - 1, max(0, Int(frac * Double(indexedSlides.count))))
                        let actualIdx = indexedSlides[visualIdx].index
                        if scrubbingSlideIndex != actualIdx {
                            selectionHaptic.selectionChanged()
                            scrubbingSlideIndex = actualIdx
                        }
                        scrubbingProgressX = value.location.x
                    }
                    .onEnded { value in
                        let frac = max(0, min(0.9999, value.location.x / barWidth))
                        let visualIdx = min(indexedSlides.count - 1, max(0, Int(frac * Double(indexedSlides.count))))
                        let actualIdx = indexedSlides[visualIdx].index
                        scrubbingSlideIndex = nil
                        engine.jumpToSlide(actualIdx, play: engine.isPlaying, animateArrival: false)
                    }
            )
        }
        .frame(height: 18)
    }

    // MARK: - 2. Full-Screen Story Presentation Mode ("沉浸放映" / Stage)

    private var storyStageOverlay: some View {
        ZStack {
            // Subtle top & bottom editorial gradient scrims (matching Web `.trip-map-stage::before/after`)
            VStack(spacing: 0) {
                LinearGradient(
                    colors: [OTTheme.background.opacity(0.88), OTTheme.background.opacity(0.35), .clear],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(height: 170)

                Spacer()

                LinearGradient(
                    colors: [.clear, OTTheme.background.opacity(0.75)],
                    startPoint: .top,
                    endPoint: .bottom
                )
                .frame(height: 120)
            }
            .ignoresSafeArea()
            .allowsHitTesting(false)

            // Full-screen gesture receiver (tap wakes/hides controls; swipe steps slides)
            Color.clear
                .contentShape(Rectangle())
                .onTapGesture {
                    if stageControlsVisible && engine.isPlaying {
                        withAnimation(.easeOut(duration: 0.22)) {
                            stageControlsVisible = false
                        }
                    } else {
                        wakeStageControls()
                    }
                }
                .gesture(
                    DragGesture(minimumDistance: 32)
                        .onEnded { value in
                            guard abs(value.translation.width) > abs(value.translation.height) * 1.2 else { return }
                            wakeStageControls()
                            if value.translation.width < -32 {
                                engine.nextSlide()
                            } else if value.translation.width > 32 {
                                engine.previousSlide()
                            }
                        }
                )

            VStack(spacing: 0) {
                // Top Rolling Editorial Header + Brand Pill
                HStack(alignment: .top, spacing: 12) {
                    if let clock = engine.currentClock {
                        VStack(alignment: .leading, spacing: 2) {
                            Text(clock.formattedDayLabel)
                                .font(.caption.monospaced().weight(.semibold))
                                .tracking(1.6)
                                .foregroundStyle(OTTheme.inkTertiary)
                                .contentTransition(.numericText())
                                .lineLimit(1)
                            Text(clock.formattedDateAndTime)
                                .font(.title2.weight(.bold).monospacedDigit())
                                .tracking(-0.4)
                                .foregroundStyle(OTTheme.ink)
                                .contentTransition(.numericText())
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                        }
                    }

                    Spacer(minLength: 8)

                    HStack(spacing: 6) {
                        BrandIconView(size: 16, style: .mark)
                        Text(engine.spaceName)
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                    }
                    .padding(.horizontal, 10)
                    .padding(.vertical, 6)
                    .background(OTTheme.surface.opacity(0.86), in: Capsule())
                    .overlay(Capsule().strokeBorder(OTTheme.border.opacity(0.8), lineWidth: 1))
                }
                .padding(.horizontal, 20)
                .padding(.top, 12)
                .allowsHitTesting(false)

                Spacer(minLength: engine.currentStop != nil ? 120 : 16)

                // Center / Lower-Half Stage Card (keeps upper map & moving route clear during stops)
                if let slide = engine.currentSlide, let trip = engine.trip {
                    Group {
                        switch slide {
                        case .intro:
                            stageIntroCard(trip: trip)
                        case .stop(let stopIdx):
                            if engine.stops.indices.contains(stopIdx) {
                                stagePolaroidCard(stop: engine.stops[stopIdx], stopIdx: stopIdx)
                            }
                        case .summary:
                            stageSummaryCard(trip: trip)
                        case .day:
                            EmptyView()
                        }
                    }
                    .id("stage-\(slide.id)")
                    .transition(.asymmetric(
                        insertion: .opacity.combined(with: .scale(scale: 0.94)).combined(with: .offset(y: 18)),
                        removal: .opacity.combined(with: .scale(scale: 0.96)).combined(with: .offset(y: -12))
                    ))
                    .animation(.spring(duration: 0.44, bounce: 0.16), value: slide.id)
                    .padding(.horizontal, 22)
                }

                if engine.currentStop != nil {
                    Spacer(minLength: 14)
                        .frame(maxHeight: 28)
                } else {
                    Spacer(minLength: 16)
                }

                // Auto-hiding floating Stage Controls + Bottom Progress Bar
                VStack(spacing: 12) {
                    if stageControlsVisible || !engine.isPlaying {
                        GlassEffectContainer(spacing: 6) {
                            HStack(spacing: 6) {
                                Button {
                                    wakeStageControls()
                                    engine.previousSlide()
                                } label: {
                                    Image(systemName: "chevron.left")
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(OTTheme.ink)
                                        .frame(width: 38, height: 38)
                                        .contentShape(.circle)
                                        .glassEffect(.regular.interactive(), in: .circle)
                                }
                                .buttonStyle(.plain)
                                .disabled(engine.slideIndex <= 0)
                                .opacity(engine.slideIndex <= 0 ? 0.4 : 1)

                                Button {
                                    wakeStageControls()
                                    engine.togglePlayPause()
                                } label: {
                                    Image(systemName: engine.isPlaying ? "pause.fill" : "play.fill")
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(OTTheme.background)
                                        .frame(width: 44, height: 38)
                                        .contentShape(.capsule)
                                        .glassEffect(.regular.tint(OTTheme.ink).interactive(), in: .capsule)
                                }
                                .buttonStyle(.plain)

                                Button {
                                    wakeStageControls()
                                    engine.nextSlide()
                                } label: {
                                    Image(systemName: "chevron.right")
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(OTTheme.ink)
                                        .frame(width: 38, height: 38)
                                        .contentShape(.circle)
                                        .glassEffect(.regular.interactive(), in: .circle)
                                }
                                .buttonStyle(.plain)
                                .disabled(engine.slideIndex >= engine.slides.count - 1)
                                .opacity(engine.slideIndex >= engine.slides.count - 1 ? 0.4 : 1)

                                Button {
                                    wakeStageControls()
                                    engine.cycleSpeed()
                                } label: {
                                    Text(engine.speedLabel)
                                        .font(.caption.monospaced().weight(.semibold))
                                        .foregroundStyle(OTTheme.ink)
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                        .frame(minWidth: 38, minHeight: 38)
                                        .padding(.horizontal, 4)
                                        .contentShape(.capsule)
                                        .glassEffect(.regular.interactive(), in: .capsule)
                                }
                                .buttonStyle(.plain)

                                if supports3DFlyover {
                                    Button {
                                        wakeStageControls()
                                        engine.toggleFlyover()
                                    } label: {
                                        Image(systemName: engine.isFlyover ? "mountain.2.fill" : "mountain.2")
                                            .font(.system(size: 14, weight: .medium))
                                            .foregroundStyle(engine.isFlyover ? tripAccent : OTTheme.ink)
                                            .frame(width: 38, height: 38)
                                            .contentShape(.circle)
                                            .glassEffect(.regular.interactive(), in: .circle)
                                    }
                                    .buttonStyle(.plain)
                                }

                                Button {
                                    wakeStageControls()
                                    onExportVideo()
                                } label: {
                                    Image(systemName: "film")
                                        .font(.system(size: 14, weight: .medium))
                                        .foregroundStyle(OTTheme.ink)
                                        .frame(width: 38, height: 38)
                                        .contentShape(.circle)
                                        .glassEffect(.regular.interactive(), in: .circle)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("导出回放视频")

                                Button {
                                    engine.setStagePresentation(false)
                                } label: {
                                    Image(systemName: "xmark")
                                        .font(.system(size: 14, weight: .semibold))
                                        .foregroundStyle(OTTheme.ink)
                                        .frame(width: 38, height: 38)
                                        .contentShape(.circle)
                                        .glassEffect(.regular.interactive(), in: .circle)
                                }
                                .buttonStyle(.plain)
                                .accessibilityLabel("退出放映")
                                .accessibilityIdentifier("playback.exitStageButton")
                            }
                        }
                        .transition(.opacity.combined(with: .move(edge: .bottom)))
                    }

                    segmentedProgressBar(includeDayOpeners: false, height: 3, showsTooltip: true)
                }
                .padding(.horizontal, 14)
                .padding(.bottom, 14)
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("playback.stageOverlay")
    }

    private func stageIntroCard(trip: TripDTO) -> some View {
        let covers = Array(engine.covers.prefix(3))
        let range = GeoMath.formatDateRangeZh(startDate: trip.startDate, endDate: trip.endDate)
        let meta = String(localized: "\(range) · \(trip.dayCount) 天 · \(engine.stops.count) 条记录")

        return VStack(spacing: 14) {
            Text(trip.title)
                .font(.title.weight(.bold))
                .tracking(-0.5)
                .foregroundStyle(OTTheme.ink)
                .multilineTextAlignment(.center)

            Text(meta)
                .font(.footnote.monospacedDigit())
                .foregroundStyle(OTTheme.inkSecondary)
                .multilineTextAlignment(.center)

            if !covers.isEmpty {
                HStack(spacing: -14) {
                    ForEach(Array(covers.enumerated()), id: \.element.id) { idx, media in
                        let angle: Double = idx == 0 ? -6 : (idx == 2 ? 6 : 0)
                        AuthenticatedImageView(
                            path: media.thumbUrl,
                            mimeTypeHint: media.mimeType,
                            contentMode: .fill,
                            showsPlaceholderChrome: false
                        )
                        .frame(width: 78, height: 78)
                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                        .padding(3.5)
                        .background(OTTheme.surface, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                        .shadow(color: .black.opacity(0.2), radius: 8, y: 4)
                        .rotationEffect(.degrees(angle))
                        .zIndex(idx == 1 ? 2 : 1)
                    }
                }
                .padding(.top, 4)
            }
        }
        .padding(.horizontal, 24)
        .padding(.vertical, 26)
        .frame(maxWidth: 330)
        .background(OTTheme.surface.opacity(0.92), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(OTTheme.border, lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.18), radius: 24, y: 10)
    }

    private func stagePolaroidCard(stop: PlaybackStop, stopIdx: Int) -> some View {
        let images = stop.images
        let safeIdx = images.isEmpty ? 0 : max(0, min(engine.photoIndex, images.count - 1))
        let tilt: Double = stopIdx % 2 == 0 ? -1.8 : 1.8

        return VStack(alignment: .leading, spacing: 10) {
            if !images.isEmpty {
                let activeMedia = images[safeIdx]
                AuthenticatedImageView(
                    path: activeMedia.url,
                    mimeTypeHint: activeMedia.mimeType,
                    contentMode: .fill
                )
                .id(activeMedia.id)
                .transition(.opacity)
                .animation(.easeInOut(duration: 0.36), value: activeMedia.id)
                .frame(maxWidth: .infinity)
                .frame(height: 220)
                .clipped()
                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                .onTapGesture {
                    onOpenLightbox(images, safeIdx)
                }
            }

            VStack(alignment: .leading, spacing: 4) {
                HStack(spacing: 6) {
                    Image(systemName: "mappin.and.ellipse")
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(tripAccent)
                    Text(stop.shortPlaceName)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)
                    if images.count > 1 {
                        Spacer()
                        Text("\(safeIdx + 1)/\(images.count)")
                            .font(.caption2.monospaced())
                            .foregroundStyle(OTTheme.inkTertiary)
                    }
                }

                if !stop.moment.text.isEmpty {
                    Text(stop.moment.text)
                        .font(.footnote)
                        .foregroundStyle(OTTheme.inkSecondary)
                        .lineSpacing(3)
                        .lineLimit(4)
                }
            }
            .padding(.horizontal, 2)
            .padding(.bottom, 4)
        }
        .padding(11)
        .frame(maxWidth: 318)
        .background(OTTheme.surface, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
        .shadow(color: .black.opacity(0.24), radius: 24, y: 12)
        .rotationEffect(.degrees(tilt))
    }

    private func stageSummaryCard(trip: TripDTO) -> some View {
        let stats = engine.summaryStats
        let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]

        return VStack(spacing: 16) {
            VStack(spacing: 4) {
                Text("旅程回顾")
                    .font(.caption.weight(.semibold))
                    .foregroundStyle(tripAccent)
                Text(trip.title)
                    .font(.title2.weight(.bold))
                    .tracking(-0.4)
                    .foregroundStyle(OTTheme.ink)
                    .multilineTextAlignment(.center)
            }

            LazyVGrid(columns: cols, spacing: 8) {
                ForEach(stats, id: \.label) { stat in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(stat.value)
                            .font(.title3.monospacedDigit().weight(.bold))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                        Text(stat.label)
                            .font(.caption2)
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .padding(.horizontal, 12)
                    .padding(.vertical, 9)
                    .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                }
            }

            VStack(spacing: 8) {
                HStack(spacing: 8) {
                    Button {
                        engine.replay()
                    } label: {
                        Label("重新播放", systemImage: "arrow.counterclockwise")
                            .font(.footnote.weight(.semibold))
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 38, horizontalPadding: 12, fullWidth: true))

                    Button {
                        onExportVideo()
                    } label: {
                        Label("导出视频", systemImage: "film")
                            .font(.footnote.weight(.medium))
                    }
                    .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 38, horizontalPadding: 12, fullWidth: true))
                }

                Button {
                    engine.setStagePresentation(false)
                } label: {
                    Text("返回卡片")
                        .font(.footnote.weight(.medium))
                }
                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 34, horizontalPadding: 14, fullWidth: true))
            }
        }
        .padding(.horizontal, 22)
        .padding(.vertical, 24)
        .frame(maxWidth: 336)
        .background(OTTheme.surface.opacity(0.94), in: RoundedRectangle(cornerRadius: 24, style: .continuous))
        .overlay(
            RoundedRectangle(cornerRadius: 24, style: .continuous)
                .strokeBorder(OTTheme.border, lineWidth: 1)
        )
        .shadow(color: .black.opacity(0.18), radius: 24, y: 10)
    }

    private func wakeStageControls() {
        stageIdleTask?.cancel()
        withAnimation(.easeOut(duration: 0.2)) {
            stageControlsVisible = true
        }
        guard engine.isPlaying else { return }
        stageIdleTask = Task {
            try? await Task.sleep(for: .seconds(2.8))
            guard !Task.isCancelled, engine.isPresentingStage, engine.isPlaying else { return }
            withAnimation(.easeOut(duration: 0.35)) {
                stageControlsVisible = false
            }
        }
    }
}
