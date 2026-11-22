@preconcurrency import AVFoundation
import CoreGraphics
import CoreLocation
import CoreVideo
import Foundation
import Photos
import SwiftUI
import UIKit
import WebKit

// MARK: - Video Export Configuration & Output Models

enum TripVideoAspectRatio: String, CaseIterable, Identifiable, Sendable {
    case portrait
    case landscape

    var id: String { rawValue }

    var width: Int {
        switch self {
        case .portrait: 1080
        case .landscape: 1920
        }
    }

    var height: Int {
        switch self {
        case .portrait: 1920
        case .landscape: 1080
        }
    }

    var size: CGSize {
        CGSize(width: width, height: height)
    }

    var title: String {
        switch self {
        case .portrait: String(localized: "竖屏 9:16")
        case .landscape: String(localized: "横屏 16:9")
        }
    }

    var subtitle: String {
        switch self {
        case .portrait: String(localized: "小红书 · 抖音 · 视频号")
        case .landscape: String(localized: "B站 · YouTube · 投屏")
        }
    }

    var resolutionLabel: String {
        "\(width)×\(height)"
    }

    var fileSuffix: String {
        switch self {
        case .portrait: "portrait"
        case .landscape: "landscape"
        }
    }
}

enum TripVideoAppearance: String, CaseIterable, Identifiable, Sendable {
    case auto
    case light
    case dark

    var id: String { rawValue }

    var label: String {
        switch self {
        case .auto: String(localized: "跟随地图")
        case .light: String(localized: "浅色纸面")
        case .dark: String(localized: "深色暗夜")
        }
    }

    func resolveDark(mapIsDark: Bool) -> Bool {
        switch self {
        case .auto: mapIsDark
        case .light: false
        case .dark: true
        }
    }
}

struct TripVideoExportConfig: Equatable, Sendable {
    var aspectRatio: TripVideoAspectRatio = .portrait
    var respectsSafeArea: Bool = true
    var speed: Double = 1.0
    var appearance: TripVideoAppearance = .auto

    static let supportedSpeeds: [Double] = [1.0, 1.5, 2.0]

    private static let ratioKey = "ourtrips.videoExport.ratio.v1"
    private static let safeAreaKey = "ourtrips.videoExport.safeArea.v1"
    private static let speedKey = "ourtrips.videoExport.speed.v1"

    static func loadDefaults() -> TripVideoExportConfig {
        let defaults = UserDefaults.standard
        let ratio = defaults.string(forKey: ratioKey).flatMap(TripVideoAspectRatio.init(rawValue:)) ?? .portrait
        let safeArea = defaults.object(forKey: safeAreaKey) == nil ? true : defaults.bool(forKey: safeAreaKey)
        let savedSpeed = defaults.double(forKey: speedKey)
        let speed = supportedSpeeds.contains(savedSpeed) ? savedSpeed : 1.0
        return TripVideoExportConfig(aspectRatio: ratio, respectsSafeArea: safeArea, speed: speed, appearance: .auto)
    }

    func saveDefaults() {
        let defaults = UserDefaults.standard
        defaults.set(aspectRatio.rawValue, forKey: Self.ratioKey)
        defaults.set(respectsSafeArea, forKey: Self.safeAreaKey)
        defaults.set(speed, forKey: Self.speedKey)
    }
}

struct TripVideoChapter: Identifiable, Hashable, Sendable {
    let id: String
    let seconds: Int
    let title: String

    var timestamp: String {
        let mins = seconds / 60
        let secs = seconds % 60
        return String(format: "%02d:%02d", mins, secs)
    }

    var formattedLine: String {
        "\(timestamp) \(title)"
    }
}

enum TripVideoExportPhase: Sendable, Equatable {
    case preparingMedia(loaded: Int, total: Int)
    case preparingMap
    case rendering(frame: Int, totalFrames: Int)
    case finishing

    var label: String {
        switch self {
        case .preparingMedia(let loaded, let total):
            return total > 0
                ? String(localized: "正在预加载旅程照片（\(loaded)/\(total)）…")
                : String(localized: "正在准备旅程数据…")
        case .preparingMap:
            return String(localized: "正在准备高清地图底图…")
        case .rendering(let frame, let total):
            let pct = total > 0 ? Int((Double(frame) / Double(total) * 100.0).rounded()) : 0
            return String(localized: "正在渲染回放视频（\(pct)%）…")
        case .finishing:
            return String(localized: "正在封装 MP4 视频…")
        }
    }
}

struct TripVideoExportProgress: Sendable {
    let phase: TripVideoExportPhase
    let fraction: Double
    let previewImage: UIImage?
}

struct TripVideoExportResult: Identifiable, Sendable {
    let id = UUID()
    let fileURL: URL
    let width: Int
    let height: Int
    let durationSeconds: Double
    let fileSizeBytes: Int64
    let chapters: [TripVideoChapter]
    let tripTitle: String
    let usedMapboxTiles: Bool

    var formattedDuration: String {
        let total = max(1, Int(durationSeconds.rounded()))
        return String(format: "%d:%02d", total / 60, total % 60)
    }

    var formattedFileSize: String {
        ByteCountFormatter.string(fromByteCount: fileSizeBytes, countStyle: .file)
    }

    var chapterCopyText: String {
        chapters.map(\.formattedLine).joined(separator: "\n")
    }
}

enum TripVideoExportError: LocalizedError, Equatable, Sendable {
    case emptyTrip
    case cancelled
    case writerInitFailed(String)
    case encodingFailed(String)
    case photoLibraryDenied
    case photoLibrarySaveFailed(String)

    var errorDescription: String? {
        switch self {
        case .emptyTrip:
            String(localized: "该旅程暂无可导出的记录")
        case .cancelled:
            String(localized: "已取消视频导出")
        case .writerInitFailed(let msg):
            String(localized: "视频编码器初始化失败：\(msg)")
        case .encodingFailed(let msg):
            String(localized: "视频生成失败：\(msg)")
        case .photoLibraryDenied:
            String(localized: "未获得相册写入权限，请在系统设置中允许访问照片")
        case .photoLibrarySaveFailed(let msg):
            String(localized: "保存到相册失败：\(msg)")
        }
    }
}

// MARK: - Deterministic Video Timeline Plan

struct TripVideoTimelineSegment: Sendable {
    let slide: PlaybackSlide
    let startTime: Double
    let duration: Double
    let arrivalDelay: Double
    let arrivalLegIndex: Int?

    var endTime: Double { startTime + duration }
}

struct TripVideoPlan: Sendable {
    let trip: TripDTO
    let spaceName: String
    let isOrganization: Bool
    let tripColorHex: String
    let stops: [PlaybackStop]
    let legs: [PlaybackLeg]
    let covers: [MediaDTO]
    let plannedRoute: [GeoPoint]
    let stopBaseRoutes: [[GeoPoint]]
    let segments: [TripVideoTimelineSegment]
    let chapters: [TripVideoChapter]
    let totalDuration: Double
    let summaryStats: [(value: String, label: String)]
    let dateRangeText: String

    static let fps: Int = 30
    private static let introDuration: Double = 2.8
    private static let summaryHoldDuration: Double = 3.5
    private static let stopMinDuration: Double = 2.8
    private static let stopMaxDuration: Double = 9.0
    private static let photoSlotDuration: Double = 1.5
    private static let characterDuration: Double = 0.095
    private static let shortLegDuration: Double = 1.25
    private static let longLegDuration: Double = 2.15
    private static let longLegKm: Double = 400.0

    var totalFrames: Int {
        max(Self.fps, Int((totalDuration * Double(Self.fps)).rounded()))
    }

    static func build(
        trip: TripDTO,
        snapshot: SpaceSnapshotDTO,
        availableYears: [Int],
        speed: Double
    ) -> TripVideoPlan? {
        let clampedSpeed = max(0.5, min(3.0, speed))
        let placesById = Dictionary(uniqueKeysWithValues: snapshot.places.map { ($0.id, $0) })
        let idSet = Set(trip.momentIds)
        let allMoments = snapshot.moments
            .filter { idSet.contains($0.id) }
            .sorted { $0.occurredAt < $1.occurredAt }
        let geoMoments = allMoments.filter { m in
            guard let pid = m.placeId else { return false }
            return placesById[pid] != nil
        }
        let effectiveMoments = geoMoments.isEmpty ? allMoments : geoMoments
        guard !effectiveMoments.isEmpty else { return nil }

        let builtStops: [PlaybackStop] = effectiveMoments.enumerated().map { idx, m in
            let place = m.placeId.flatMap { placesById[$0] }
            let day = GeoMath.tripDayNumber(dateKey: m.dateKey, startDate: trip.startDate)
            let hm = GeoMath.formatTimeHM(m.occurredAt)
            return PlaybackStop(
                id: m.id,
                stopIndex: idx,
                moment: m,
                place: place,
                day: day,
                dateKey: m.dateKey,
                time: hm.isEmpty ? nil : hm
            )
        }

        // Build consecutive legs
        var segLookup: [String: RouteSegment] = [:]
        for seg in trip.segments {
            segLookup["\(seg.fromPlaceId)->\(seg.toPlaceId)"] = seg
        }
        var straightLookup: [String: RouteMode] = [:]
        for leg in trip.straightLegs {
            straightLookup["\(leg.from)->\(leg.to)"] = leg.mode
        }

        var builtLegs: [PlaybackLeg] = []
        var totalDrivingSec: Double = 0
        for idx in 1..<builtStops.count {
            let fromStop = builtStops[idx - 1]
            let toStop = builtStops[idx]
            guard let fromPlace = fromStop.place, let toPlace = toStop.place else {
                builtLegs.append(PlaybackLeg(fromStopIndex: idx - 1, toStopIndex: idx, mode: .car, line: .empty, distanceKm: 0, headingDegrees: 0))
                continue
            }
            let fromCoord = CLLocationCoordinate2D(latitude: fromPlace.latitude, longitude: fromPlace.longitude)
            let toCoord = CLLocationCoordinate2D(latitude: toPlace.latitude, longitude: toPlace.longitude)

            if fromPlace.id == toPlace.id {
                builtLegs.append(PlaybackLeg(
                    fromStopIndex: idx - 1,
                    toStopIndex: idx,
                    mode: .car,
                    line: PlaybackMeasuredLine(coordinates: [fromCoord]),
                    distanceKm: 0,
                    headingDegrees: 0
                ))
                continue
            }

            let key = "\(fromPlace.id)->\(toPlace.id)"
            let dist = GeoMath.distanceKm(from: fromCoord, to: toCoord)
            if let seg = segLookup[key] {
                var coords = GeoMath.coordinates(from: seg)
                if coords.count < 2 {
                    coords = (seg.mode == .plane || seg.mode == .ferry)
                        ? GeoMath.greatCircleArc(from: fromCoord, to: toCoord)
                        : [fromCoord, toCoord]
                }
                builtLegs.append(PlaybackLeg(
                    fromStopIndex: idx - 1,
                    toStopIndex: idx,
                    mode: seg.mode,
                    line: PlaybackMeasuredLine(coordinates: coords),
                    distanceKm: seg.distanceKm > 0 ? seg.distanceKm : dist,
                    headingDegrees: GeoMath.bearingDegrees(from: fromCoord, to: toCoord)
                ))
                if seg.mode == .car {
                    totalDrivingSec += seg.durationSec > 0 ? seg.durationSec : (dist / 75.0) * 3600.0
                }
            } else {
                let mode = straightLookup[key] ?? (dist > 1100 ? .plane : .car)
                let coords: [CLLocationCoordinate2D] = (mode == .plane || mode == .ferry)
                    ? GeoMath.greatCircleArc(from: fromCoord, to: toCoord)
                    : [fromCoord, toCoord]
                builtLegs.append(PlaybackLeg(
                    fromStopIndex: idx - 1,
                    toStopIndex: idx,
                    mode: mode,
                    line: PlaybackMeasuredLine(coordinates: coords),
                    distanceKm: dist,
                    headingDegrees: GeoMath.bearingDegrees(from: fromCoord, to: toCoord)
                ))
                if mode == .car {
                    totalDrivingSec += (dist / 75.0) * 3600.0
                }
            }
        }

        // Cumulative stop routes
        var stopBaseRoutes: [[GeoPoint]] = []
        var cumulative: [GeoPoint] = []
        if let first = builtStops[0].coordinate {
            cumulative.append(GeoPoint(first))
        }
        stopBaseRoutes.append(cumulative)
        for idx in 1..<builtStops.count {
            if builtLegs.indices.contains(idx - 1) {
                let legPts = builtLegs[idx - 1].line.coordinates.map(GeoPoint.init)
                if !legPts.isEmpty {
                    if cumulative.isEmpty {
                        cumulative.append(contentsOf: legPts)
                    } else {
                        cumulative.append(contentsOf: legPts.dropFirst())
                    }
                }
            }
            if let coord = builtStops[idx].coordinate {
                let pt = GeoPoint(coord)
                if cumulative.last != pt {
                    cumulative.append(pt)
                }
            }
            stopBaseRoutes.append(cumulative)
        }
        let plannedRoute = stopBaseRoutes.last ?? builtStops.compactMap { $0.coordinate.map(GeoPoint.init) }

        // Representative covers (max 4)
        let covers = pickCovers(stops: builtStops, limit: 4)

        // Build Story Stage timeline: Intro -> Stops -> Summary + Chapter timestamps
        var segments: [TripVideoTimelineSegment] = []
        var chapters: [TripVideoChapter] = []
        var cursor: Double = 0

        let introDur = introDuration / clampedSpeed
        segments.append(TripVideoTimelineSegment(
            slide: .intro,
            startTime: cursor,
            duration: introDur,
            arrivalDelay: 0,
            arrivalLegIndex: nil
        ))
        chapters.append(TripVideoChapter(id: "intro", seconds: 0, title: trip.title))
        cursor += introDur

        var lastRecordedDay: Int? = nil
        for stop in builtStops {
            if lastRecordedDay != stop.day {
                let dateLabel = "\(GeoMath.formatDateZh(stop.dateKey)) \(GeoMath.weekdayShortZh(stop.dateKey))"
                chapters.append(TripVideoChapter(
                    id: "day-\(stop.day)-\(stop.stopIndex)",
                    seconds: Int(cursor.rounded(.down)),
                    title: "\(String(localized: "第 \(stop.day) 天")) · \(dateLabel)"
                ))
                lastRecordedDay = stop.day
            }

            let hasArrivalLeg = stop.stopIndex > 0
                && builtLegs.indices.contains(stop.stopIndex - 1)
                && !builtLegs[stop.stopIndex - 1].isZeroLength
            let arrivalDur: Double = if hasArrivalLeg {
                legDuration(distanceKm: builtLegs[stop.stopIndex - 1].distanceKm) / clampedSpeed
            } else {
                0
            }
            let baseDur = baseStopDuration(for: stop) / clampedSpeed
            let totalStopDur = arrivalDur + baseDur

            segments.append(TripVideoTimelineSegment(
                slide: .stop(stopIndex: stop.stopIndex),
                startTime: cursor,
                duration: totalStopDur,
                arrivalDelay: arrivalDur,
                arrivalLegIndex: hasArrivalLeg ? (stop.stopIndex - 1) : nil
            ))
            cursor += totalStopDur
        }

        chapters.append(TripVideoChapter(
            id: "summary",
            seconds: Int(cursor.rounded(.down)),
            title: String(localized: "旅程回顾")
        ))
        segments.append(TripVideoTimelineSegment(
            slide: .summary,
            startTime: cursor,
            duration: summaryHoldDuration,
            arrivalDelay: 0,
            arrivalLegIndex: nil
        ))
        cursor += summaryHoldDuration

        // Summary stats
        let uniquePlaces = Set(builtStops.compactMap { $0.place?.id }).count
        let drivingHours = (totalDrivingSec / 3600.0 * 10.0).rounded() / 10.0
        var stats: [(String, String)] = [
            (trip.dayCount.formatted(), String(localized: "天")),
            (builtStops.count.formatted(), String(localized: "条记录")),
            (max(uniquePlaces, trip.placeIds.count).formatted(), String(localized: "个地点")),
            (trip.photoCount.formatted(), String(localized: "张照片")),
        ]
        if trip.drivingKm > 0 {
            stats.append((Int(trip.drivingKm.rounded()).formatted(), String(localized: "公里自驾")))
            if drivingHours >= 0.1 {
                let hrText = abs(drivingHours - drivingHours.rounded()) < 0.05
                    ? "\(Int(drivingHours.rounded()))"
                    : String(format: "%.1f", drivingHours)
                stats.append((hrText, String(localized: "小时车程")))
            }
        } else if trip.totalKm > 0 {
            stats.append((Int(trip.totalKm.rounded()).formatted(), String(localized: "公里总里程")))
        }

        let tripColorHex = OTTheme.tripColorHex(for: trip, allYears: availableYears)
        let dateRange = GeoMath.formatDateRangeZh(startDate: trip.startDate, endDate: trip.endDate)

        return TripVideoPlan(
            trip: trip,
            spaceName: snapshot.space.name,
            isOrganization: snapshot.space.isOrganization,
            tripColorHex: tripColorHex,
            stops: builtStops,
            legs: builtLegs,
            covers: covers,
            plannedRoute: plannedRoute,
            stopBaseRoutes: stopBaseRoutes,
            segments: segments,
            chapters: chapters,
            totalDuration: cursor,
            summaryStats: stats,
            dateRangeText: dateRange
        )
    }

    private static func baseStopDuration(for stop: PlaybackStop) -> Double {
        let photoDur = Double(stop.images.count) * photoSlotDuration
        let textDur = Double(stop.moment.text.count) * characterDuration
        return min(stopMaxDuration, max(stopMinDuration, max(photoDur, textDur)))
    }

    private static func legDuration(distanceKm: Double) -> Double {
        let ratio = min(max(distanceKm / longLegKm, 0), 1)
        return shortLegDuration + (longLegDuration - shortLegDuration) * sqrt(ratio)
    }

    private static func pickCovers(stops: [PlaybackStop], limit: Int) -> [MediaDTO] {
        var seenDays = Set<Int>()
        var seenIds = Set<String>()
        var picks: [MediaDTO] = []

        for stop in stops {
            if !seenDays.contains(stop.day), let first = stop.images.first {
                seenDays.insert(stop.day)
                if seenIds.insert(first.id).inserted { picks.append(first) }
            }
            if picks.count >= limit { return picks }
        }
        for stop in stops {
            if let first = stop.images.first, seenIds.insert(first.id).inserted {
                picks.append(first)
            }
            if picks.count >= limit { return picks }
        }
        for stop in stops {
            for img in stop.images where seenIds.insert(img.id).inserted {
                picks.append(img)
                if picks.count >= limit { return picks }
            }
        }
        return picks
    }
}

// MARK: - Mapbox Raster Tile Key & Preloader

private struct MapTileKey: Hashable, Sendable {
    let z: Int
    let x: Int
    let y: Int
}

private struct RenderAssetsBundle: Sendable {
    let mediaImages: [String: CGImage]
    let mapTiles: [MapTileKey: CGImage]
    let mapTileZoomLevels: [Int]
    let cities: [CityBoundary]
    let fogWeights: [String: Int]
    let showFog: Bool
    let brandIcon: CGImage?
    let modeIcons: [RouteMode: CGImage]
    let pinIcon: CGImage?
    let foodIcon: CGImage?
    let receiptIcon: CGImage?
}

// MARK: - Native H.264 MP4 Video Exporter

enum TripPlaybackVideoExporter {
    @MainActor
    static func export(
        trip: TripDTO,
        snapshot: SpaceSnapshotDTO,
        availableYears: [Int],
        fogWeights: [String: Int],
        showFog: Bool,
        isMapDark: Bool,
        config: TripVideoExportConfig,
        onProgress: @escaping @MainActor (TripVideoExportProgress) -> Void
    ) async throws -> TripVideoExportResult {
        guard let plan = TripVideoPlan.build(
            trip: trip,
            snapshot: snapshot,
            availableYears: availableYears,
            speed: config.speed
        ) else {
            throw TripVideoExportError.emptyTrip
        }

        let darkCanvas = config.appearance.resolveDark(mapIsDark: isMapDark)
        let width = config.aspectRatio.width
        let height = config.aspectRatio.height

        // 1. Preload all stop & cover media (with SVG rasterization for demo trips)
        let uniqueMedia = collectUniqueMedia(plan: plan)
        onProgress(TripVideoExportProgress(
            phase: .preparingMedia(loaded: 0, total: uniqueMedia.count),
            fraction: 0.02,
            previewImage: nil
        ))

        var mediaCGImages: [String: CGImage] = [:]
        mediaCGImages.reserveCapacity(uniqueMedia.count)

        for (idx, item) in uniqueMedia.enumerated() {
            try Task.checkCancellation()
            if let cg = await loadMediaCGImage(item) {
                mediaCGImages[item.id] = cg
            }
            let mediaFrac = uniqueMedia.isEmpty ? 0.14 : (0.02 + 0.12 * Double(idx + 1) / Double(uniqueMedia.count))
            onProgress(TripVideoExportProgress(
                phase: .preparingMedia(loaded: idx + 1, total: uniqueMedia.count),
                fraction: mediaFrac,
                previewImage: nil
            ))
        }

        // 2. Prepare crisp icons & brand mark on MainActor so background frame loop is 100% thread-safe
        let brandIcon = renderBrandMarkCGImage(size: 48)
        var modeIcons: [RouteMode: CGImage] = [:]
        for mode in RouteMode.allCases {
            if let cg = renderSFSymbolCGImage(name: mode.sfSymbol, pointSize: 22, weight: .semibold, color: .white) {
                modeIcons[mode] = cg
            }
        }
        let accentUIColor = UIColor(Color(hexString: plan.tripColorHex, fallback: OTTheme.accent))
        let pinIcon = renderSFSymbolCGImage(name: "mappin.and.ellipse", pointSize: 22, weight: .semibold, color: accentUIColor)
        let iconTint = darkCanvas ? UIColor(red: 0.65, green: 0.64, blue: 0.60, alpha: 1) : UIColor(red: 0.45, green: 0.44, blue: 0.41, alpha: 1)
        let foodIcon = renderSFSymbolCGImage(name: "fork.knife", pointSize: 18, weight: .semibold, color: iconTint)
        let receiptIcon = renderSFSymbolCGImage(name: "receipt", pointSize: 18, weight: .semibold, color: iconTint)

        // 3. Pre-fetch Mapbox Raster Tiles if token is available (graceful fallback to vector map if offline/empty)
        onProgress(TripVideoExportProgress(phase: .preparingMap, fraction: 0.15, previewImage: nil))
        let cities = CityRegionsStore.shared.cities
        let token = snapshot.effectiveMapboxToken.trimmingCharacters(in: .whitespacesAndNewlines)
        var mapTiles: [MapTileKey: CGImage] = [:]
        if !token.isEmpty {
            mapTiles = await prefetchMapboxTiles(
                plan: plan,
                token: token,
                isDark: darkCanvas,
                canvasSize: config.aspectRatio.size
            )
        }
        try Task.checkCancellation()

        let tileZooms = Array(Set(mapTiles.keys.map(\.z))).sorted()
        let assets = RenderAssetsBundle(
            mediaImages: mediaCGImages,
            mapTiles: mapTiles,
            mapTileZoomLevels: tileZooms,
            cities: cities,
            fogWeights: fogWeights,
            showFog: showFog,
            brandIcon: brandIcon,
            modeIcons: modeIcons,
            pinIcon: pinIcon,
            foodIcon: foodIcon,
            receiptIcon: receiptIcon
        )

        // 4. Prepare output MP4 URL in temporary directory
        let safeTitle = sanitizeFilename(trip.title)
        let outputURL = FileManager.default.temporaryDirectory
            .appendingPathComponent("OurTrips-\(safeTitle)-\(config.aspectRatio.fileSuffix)-\(UUID().uuidString.prefix(6)).mp4")
        try? FileManager.default.removeItem(at: outputURL)

        // 5. Render & encode frames on a dedicated background task
        let totalFrames = plan.totalFrames
        let usedMapbox = !mapTiles.isEmpty

        let renderTask = Task.detached(priority: .userInitiated) {
            try await Self.encodeVideoFile(
                outputURL: outputURL,
                plan: plan,
                config: config,
                isDark: darkCanvas,
                assets: assets,
                onProgress: onProgress
            )
        }

        do {
            try await renderTask.value
        } catch is CancellationError {
            try? FileManager.default.removeItem(at: outputURL)
            throw TripVideoExportError.cancelled
        } catch {
            try? FileManager.default.removeItem(at: outputURL)
            throw error
        }

        let attrs = try? FileManager.default.attributesOfItem(atPath: outputURL.path)
        let fileSize = (attrs?[.size] as? NSNumber)?.int64Value ?? 0

        onProgress(TripVideoExportProgress(
            phase: .finishing,
            fraction: 1.0,
            previewImage: nil
        ))

        return TripVideoExportResult(
            fileURL: outputURL,
            width: width,
            height: height,
            durationSeconds: Double(totalFrames) / Double(TripVideoPlan.fps),
            fileSizeBytes: fileSize,
            chapters: plan.chapters,
            tripTitle: trip.title,
            usedMapboxTiles: usedMapbox
        )
    }

    /// Saves the exported `.mp4` video directly into the user's Photos library.
    static func saveToPhotoLibrary(fileURL: URL) async throws {
        let status = await PHPhotoLibrary.requestAuthorization(for: .addOnly)
        guard status == .authorized || status == .limited else {
            throw TripVideoExportError.photoLibraryDenied
        }
        try await withCheckedThrowingContinuation { (cont: CheckedContinuation<Void, Error>) in
            PHPhotoLibrary.shared().performChanges({
                PHAssetChangeRequest.creationRequestForAssetFromVideo(atFileURL: fileURL)
            }) { success, error in
                if success {
                    cont.resume()
                } else {
                    cont.resume(throwing: TripVideoExportError.photoLibrarySaveFailed(error?.localizedDescription ?? ""))
                }
            }
        }
    }

    // MARK: - Media & Icon Preloading

    private static func collectUniqueMedia(plan: TripVideoPlan) -> [MediaDTO] {
        var seen = Set<String>()
        var result: [MediaDTO] = []
        for item in plan.covers where seen.insert(item.id).inserted {
            result.append(item)
        }
        for stop in plan.stops {
            for item in stop.images where seen.insert(item.id).inserted {
                result.append(item)
            }
        }
        return result
    }

    @MainActor
    private static func loadMediaCGImage(_ media: MediaDTO) async -> CGImage? {
        guard let loaded = await AuthenticatedImageLoader.shared.load(path: media.url, mimeTypeHint: media.mimeType) else {
            return nil
        }
        switch loaded {
        case .image(let uiImage):
            return normalizedUpCGImage(uiImage, maxDimension: 1440)
        case .svg(let markup):
            return await rasterizeSVG(markup: markup, size: CGSize(width: 960, height: 720))
        }
    }

    private static func normalizedUpCGImage(_ image: UIImage, maxDimension: CGFloat) -> CGImage? {
        let rawSize = image.size
        guard rawSize.width > 0, rawSize.height > 0 else { return image.cgImage }
        let longest = max(rawSize.width, rawSize.height)
        let scale = longest > maxDimension ? (maxDimension / longest) : 1.0
        let targetSize = CGSize(
            width: max(1, (rawSize.width * scale).rounded()),
            height: max(1, (rawSize.height * scale).rounded())
        )
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        let rendered = renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }
        return rendered.cgImage
    }

    @MainActor
    private static func rasterizeSVG(markup: String, size: CGSize) async -> CGImage? {
        let webView = WKWebView(frame: CGRect(origin: .zero, size: size))
        webView.isOpaque = false
        webView.backgroundColor = .clear
        let html = """
        <!doctype html>
        <html><head><meta name="viewport" content="width=device-width,initial-scale=1">
        <style>html,body{margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:#F2F1EF;}svg{width:100%;height:100%;object-fit:cover;display:block;}</style>
        </head><body>\(markup)</body></html>
        """
        let delegate = SVGLoadDelegate()
        webView.navigationDelegate = delegate
        webView.loadHTMLString(html, baseURL: nil)
        await delegate.wait(timeoutSeconds: 1.5)
        try? await Task.sleep(for: .milliseconds(60))

        let snapConfig = WKSnapshotConfiguration()
        snapConfig.rect = CGRect(origin: .zero, size: size)
        snapConfig.snapshotWidth = NSNumber(value: Int(size.width))
        if let snapshot = try? await webView.takeSnapshot(configuration: snapConfig) {
            return snapshot.cgImage
        }
        return nil
    }

    @MainActor
    private static func renderBrandMarkCGImage(size: CGFloat) -> CGImage? {
        let renderer = ImageRenderer(content: BrandIconView(size: size, style: .mark))
        renderer.scale = 2.0
        return renderer.uiImage?.cgImage
    }

    @MainActor
    private static func renderSFSymbolCGImage(
        name: String,
        pointSize: CGFloat,
        weight: UIImage.SymbolWeight,
        color: UIColor
    ) -> CGImage? {
        let cfg = UIImage.SymbolConfiguration(pointSize: pointSize, weight: weight)
        guard let img = UIImage(systemName: name, withConfiguration: cfg)?.withTintColor(color, renderingMode: .alwaysOriginal) else {
            return nil
        }
        let format = UIGraphicsImageRendererFormat()
        format.scale = 2.0
        format.opaque = false
        let renderer = UIGraphicsImageRenderer(size: img.size, format: format)
        return renderer.image { _ in
            img.draw(at: .zero)
        }.cgImage
    }

    // MARK: - Mapbox 512px@2x Raster Tile Preloader

    private static func prefetchMapboxTiles(
        plan: TripVideoPlan,
        token: String,
        isDark: Bool,
        canvasSize: CGSize
    ) async -> [MapTileKey: CGImage] {
        let allPoints = plan.plannedRoute.isEmpty
            ? plan.stops.compactMap { $0.coordinate.map(GeoPoint.init) }
            : plan.plannedRoute
        guard !allPoints.isEmpty else { return [:] }

        let overviewCam = VideoCamera.overview(for: allPoints, in: canvasSize, mapRect: CGRect(origin: .zero, size: canvasSize))
        let overviewZ = max(2, min(11, Int(overviewCam.zoom.rounded())))

        var tileKeys = Set<MapTileKey>()
        // Overview tiles covering full route bounding box with 1-tile margin
        let lats = allPoints.map(\.latitude)
        let lngs = allPoints.map(\.longitude)
        if let minLat = lats.min(), let maxLat = lats.max(), let minLng = lngs.min(), let maxLng = lngs.max() {
            let nw = tileXY(lat: maxLat, lng: minLng, z: overviewZ)
            let se = tileXY(lat: minLat, lng: maxLng, z: overviewZ)
            let maxIndex = (1 << overviewZ) - 1
            for x in max(0, nw.x - 1)...min(maxIndex, se.x + 1) {
                for y in max(0, nw.y - 1)...min(maxIndex, se.y + 1) {
                    tileKeys.insert(MapTileKey(z: overviewZ, x: x, y: y))
                    if tileKeys.count >= 16 { break }
                }
                if tileKeys.count >= 16 { break }
            }
        }

        // Higher-detail tiles around stops if overview zoom is wide
        let detailZ = min(11, overviewZ + 2)
        if detailZ > overviewZ && tileKeys.count < 24 {
            let uniqueStopCoords = plan.stops.compactMap(\.coordinate)
            for coord in uniqueStopCoords.prefix(6) {
                let xy = tileXY(lat: coord.latitude, lng: coord.longitude, z: detailZ)
                let maxIndex = (1 << detailZ) - 1
                for dx in -1...1 {
                    for dy in -1...1 {
                        let nx = xy.x + dx
                        let ny = xy.y + dy
                        if nx >= 0 && nx <= maxIndex && ny >= 0 && ny <= maxIndex {
                            tileKeys.insert(MapTileKey(z: detailZ, x: nx, y: ny))
                        }
                        if tileKeys.count >= 28 { break }
                    }
                    if tileKeys.count >= 28 { break }
                }
                if tileKeys.count >= 28 { break }
            }
        }

        let styleId = isDark ? "dark-v11" : "light-v11"
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 4.5
        config.timeoutIntervalForResource = 7.0
        let session = URLSession(configuration: config)
        defer { session.finishTasksAndInvalidate() }

        let keysList = Array(tileKeys)
        return await withTaskGroup(of: (MapTileKey, CGImage)?.self) { group in
            for key in keysList {
                group.addTask {
                    let urlStr = "https://api.mapbox.com/styles/v1/mapbox/\(styleId)/tiles/512/\(key.z)/\(key.x)/\(key.y)@2x?access_token=\(token)"
                    guard let url = URL(string: urlStr),
                          let (data, response) = try? await session.data(from: url),
                          let http = response as? HTTPURLResponse,
                          (200...299).contains(http.statusCode),
                          let img = UIImage(data: data)?.cgImage else {
                        return nil
                    }
                    return (key, img)
                }
            }
            var loaded: [MapTileKey: CGImage] = [:]
            for await pair in group {
                if let (k, cg) = pair {
                    loaded[k] = cg
                }
            }
            return loaded
        }
    }

    private static func tileXY(lat: Double, lng: Double, z: Int) -> (x: Int, y: Int) {
        let n = Double(1 << z)
        let x = Int(floor((lng + 180.0) / 360.0 * n))
        let clampedLat = max(-85.051129, min(85.051129, lat))
        let latRad = clampedLat * .pi / 180.0
        let y = Int(floor((1.0 - log(tan(latRad) + 1.0 / cos(latRad)) / .pi) / 2.0 * n))
        let maxIdx = (1 << z) - 1
        return (max(0, min(maxIdx, x)), max(0, min(maxIdx, y)))
    }

    private static func sanitizeFilename(_ title: String) -> String {
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-_"))
        let cleaned = title.unicodeScalars.map { allowed.contains($0) ? Character($0) : "-" }
        let str = String(cleaned).trimmingCharacters(in: CharacterSet(charactersIn: "-"))
        return str.isEmpty ? "Trip" : String(str.prefix(24))
    }

    // MARK: - Core AVAssetWriter Encoding Pipeline

    private static func encodeVideoFile(
        outputURL: URL,
        plan: TripVideoPlan,
        config: TripVideoExportConfig,
        isDark: Bool,
        assets: RenderAssetsBundle,
        onProgress: @escaping @MainActor (TripVideoExportProgress) -> Void
    ) async throws {
        let width = config.aspectRatio.width
        let height = config.aspectRatio.height
        let fps = TripVideoPlan.fps
        let totalFrames = plan.totalFrames

        let writer: AVAssetWriter
        do {
            writer = try AVAssetWriter(outputURL: outputURL, fileType: .mp4)
        } catch {
            throw TripVideoExportError.writerInitFailed(error.localizedDescription)
        }

        let videoSettings: [String: Any] = [
            AVVideoCodecKey: AVVideoCodecType.h264,
            AVVideoWidthKey: width,
            AVVideoHeightKey: height,
            AVVideoCompressionPropertiesKey: [
                AVVideoAverageBitRateKey: 10_000_000,
                AVVideoProfileLevelKey: AVVideoProfileLevelH264HighAutoLevel,
                AVVideoMaxKeyFrameIntervalKey: fps * 2,
            ],
        ]

        let input = AVAssetWriterInput(mediaType: .video, outputSettings: videoSettings)
        input.expectsMediaDataInRealTime = false

        let pixelBufferAttrs: [String: Any] = [
            kCVPixelBufferPixelFormatTypeKey as String: Int(kCVPixelFormatType_32BGRA),
            kCVPixelBufferWidthKey as String: width,
            kCVPixelBufferHeightKey as String: height,
            kCVPixelBufferCGImageCompatibilityKey as String: true,
            kCVPixelBufferCGBitmapContextCompatibilityKey as String: true,
        ]
        let adaptor = AVAssetWriterInputPixelBufferAdaptor(
            assetWriterInput: input,
            sourcePixelBufferAttributes: pixelBufferAttrs
        )

        guard writer.canAdd(input) else {
            throw TripVideoExportError.writerInitFailed(String(localized: "无法添加视频轨道"))
        }
        writer.add(input)

        guard writer.startWriting() else {
            throw TripVideoExportError.writerInitFailed(writer.error?.localizedDescription ?? "startWriting failed")
        }
        writer.startSession(atSourceTime: .zero)

        let renderer = TripVideoFrameRenderer(
            plan: plan,
            config: config,
            isDark: isDark,
            assets: assets
        )
        let colorSpace = CGColorSpaceCreateDeviceRGB()
        let bitmapInfo = CGBitmapInfo.byteOrder32Little.rawValue | CGImageAlphaInfo.premultipliedFirst.rawValue

        for frameIdx in 0..<totalFrames {
            try Task.checkCancellation()

            while !input.isReadyForMoreMediaData {
                try Task.checkCancellation()
                try await Task.sleep(for: .milliseconds(4))
            }

            guard let pool = adaptor.pixelBufferPool else {
                throw TripVideoExportError.encodingFailed(String(localized: "无法分配帧缓冲区"))
            }

            var pixelBufferOpt: CVPixelBuffer?
            let status = CVPixelBufferPoolCreatePixelBuffer(kCFAllocatorDefault, pool, &pixelBufferOpt)
            guard status == kCVReturnSuccess, let pixelBuffer = pixelBufferOpt else {
                throw TripVideoExportError.encodingFailed(String(localized: "帧缓冲创建失败（\(status)）"))
            }

            let timestamp = Double(frameIdx) / Double(fps)
            let shouldProducePreview = (frameIdx == 0) || (frameIdx % 12 == 0) || (frameIdx == totalFrames - 1)
            var previewImage: UIImage? = nil

            autoreleasepool {
                CVPixelBufferLockBaseAddress(pixelBuffer, [])
                defer { CVPixelBufferUnlockBaseAddress(pixelBuffer, []) }

                if let baseAddr = CVPixelBufferGetBaseAddress(pixelBuffer),
                   let ctx = CGContext(
                       data: baseAddr,
                       width: width,
                       height: height,
                       bitsPerComponent: 8,
                       bytesPerRow: CVPixelBufferGetBytesPerRow(pixelBuffer),
                       space: colorSpace,
                       bitmapInfo: bitmapInfo
                   ) {
                    // Flip to UIKit top-left origin for crisp CoreGraphics + NSAttributedString + UIImage drawing
                    ctx.translateBy(x: 0, y: CGFloat(height))
                    ctx.scaleBy(x: 1, y: -1)

                    UIGraphicsPushContext(ctx)
                    renderer.renderFrame(at: timestamp, frameIndex: frameIdx, in: ctx)
                    UIGraphicsPopContext()

                    if shouldProducePreview, let cgSnap = ctx.makeImage() {
                        previewImage = UIImage(cgImage: cgSnap)
                    }
                }
            }

            let pts = CMTime(value: CMTimeValue(frameIdx), timescale: CMTimeScale(fps))
            if !adaptor.append(pixelBuffer, withPresentationTime: pts) {
                throw TripVideoExportError.encodingFailed(writer.error?.localizedDescription ?? "append failed")
            }

            if shouldProducePreview || frameIdx % 6 == 0 {
                let renderFrac = 0.16 + 0.80 * (Double(frameIdx + 1) / Double(totalFrames))
                let snap = previewImage
                await onProgress(TripVideoExportProgress(
                    phase: .rendering(frame: frameIdx + 1, totalFrames: totalFrames),
                    fraction: renderFrac,
                    previewImage: snap
                ))
            }
        }

        input.markAsFinished()
        await onProgress(TripVideoExportProgress(phase: .finishing, fraction: 0.98, previewImage: nil))

        await withCheckedContinuation { (cont: CheckedContinuation<Void, Never>) in
            writer.finishWriting {
                cont.resume()
            }
        }

        if writer.status != .completed {
            throw TripVideoExportError.encodingFailed(writer.error?.localizedDescription ?? "finishWriting failed")
        }
    }
}

// MARK: - Mercator Camera Math

private struct VideoCamera {
    /// World Mercator normalized X (`0...1`, where `0 = -180°`, `1 = +180°`)
    var centerX: Double
    /// World Mercator normalized Y (`0...1`, where `0 = +85.05°`, `1 = -85.05°`)
    var centerY: Double
    /// Mapbox-compatible zoom (`512 * 2^zoom` pixels across full world)
    var zoom: Double

    static func mercatorX(_ lng: Double) -> Double {
        (lng + 180.0) / 360.0
    }

    static func mercatorY(_ lat: Double) -> Double {
        let clamped = max(-85.051129, min(85.051129, lat))
        let rad = clamped * .pi / 180.0
        return (1.0 - log(tan(rad) + 1.0 / cos(rad)) / .pi) / 2.0
    }

    func project(lat: Double, lng: Double, in canvasSize: CGSize) -> CGPoint {
        let worldPixels = 512.0 * pow(2.0, zoom)
        let dx = (Self.mercatorX(lng) - centerX) * worldPixels
        let dy = (Self.mercatorY(lat) - centerY) * worldPixels
        return CGPoint(x: Double(canvasSize.width) / 2.0 + dx, y: Double(canvasSize.height) / 2.0 + dy)
    }

    static func overview(for points: [GeoPoint], in canvasSize: CGSize, mapRect: CGRect) -> VideoCamera {
        guard let first = points.first else {
            return VideoCamera(centerX: mercatorX(105.0), centerY: mercatorY(35.0), zoom: 3.4)
        }
        let xs = points.map { mercatorX($0.longitude) }
        let ys = points.map { mercatorY($0.latitude) }
        let minX = xs.min() ?? mercatorX(first.longitude)
        let maxX = xs.max() ?? mercatorX(first.longitude)
        let minY = ys.min() ?? mercatorY(first.latitude)
        let maxY = ys.max() ?? mercatorY(first.latitude)

        let spanX = max(maxX - minX, 0.0008)
        let spanY = max(maxY - minY, 0.0008)

        let availW = max(240.0, Double(mapRect.width) * 0.78)
        let availH = max(240.0, Double(mapRect.height) * 0.72)

        let zoomX = log2(availW / (512.0 * spanX))
        let zoomY = log2(availH / (512.0 * spanY))
        let z = max(2.2, min(11.0, min(zoomX, zoomY)))

        let worldPixels = 512.0 * pow(2.0, z)
        let offsetX = (Double(canvasSize.width) / 2.0 - Double(mapRect.midX)) / worldPixels
        let offsetY = (Double(canvasSize.height) / 2.0 - Double(mapRect.midY)) / worldPixels

        return VideoCamera(
            centerX: (minX + maxX) / 2.0 + offsetX,
            centerY: (minY + maxY) / 2.0 + offsetY,
            zoom: z
        )
    }

    static func follow(
        tip: GeoPoint,
        stretch: [GeoPoint],
        in canvasSize: CGSize,
        mapRect: CGRect
    ) -> VideoCamera {
        let tipX = mercatorX(tip.longitude)
        let tipY = mercatorY(tip.latitude)

        var maxDX: Double = 0.0004
        var maxDY: Double = 0.0004
        for p in stretch {
            maxDX = max(maxDX, abs(mercatorX(p.longitude) - tipX))
            maxDY = max(maxDY, abs(mercatorY(p.latitude) - tipY))
        }

        let availW = max(240.0, Double(mapRect.width) * 0.72)
        let availH = max(240.0, Double(mapRect.height) * 0.68)

        let zoomX = log2(availW / (512.0 * maxDX * 2.15))
        let zoomY = log2(availH / (512.0 * maxDY * 2.15))
        let z = max(3.2, min(11.6, min(zoomX, zoomY)))

        let worldPixels = 512.0 * pow(2.0, z)
        let offsetX = (Double(canvasSize.width) / 2.0 - Double(mapRect.midX)) / worldPixels
        let offsetY = (Double(canvasSize.height) / 2.0 - Double(mapRect.midY)) / worldPixels

        return VideoCamera(
            centerX: tipX + offsetX,
            centerY: tipY + offsetY,
            zoom: z
        )
    }
}

// MARK: - Editorial 30fps Frame Renderer (CoreGraphics + UIKit)

private final class TripVideoFrameRenderer {
    let plan: TripVideoPlan
    let config: TripVideoExportConfig
    let isDark: Bool
    let assets: RenderAssetsBundle

    private let size: CGSize
    private let isPortrait: Bool
    private let safeInsets: UIEdgeInsets

    // Editorial adaptive palette matching `OTTheme`
    private let bgColor: UIColor
    private let surfaceColor: UIColor
    private let inlineFillColor: UIColor
    private let borderColor: UIColor
    private let inkColor: UIColor
    private let inkSecondaryColor: UIColor
    private let inkTertiaryColor: UIColor
    private let accentColor: UIColor

    private var camera: VideoCamera

    init(plan: TripVideoPlan, config: TripVideoExportConfig, isDark: Bool, assets: RenderAssetsBundle) {
        self.plan = plan
        self.config = config
        self.isDark = isDark
        self.assets = assets
        self.size = config.aspectRatio.size
        self.isPortrait = config.aspectRatio == .portrait

        if isPortrait && config.respectsSafeArea {
            // Respects TikTok / Xiaohongshu / Douyin / Reels right action bar & bottom caption area
            self.safeInsets = UIEdgeInsets(top: 108, left: 48, bottom: 248, right: 112)
        } else if isPortrait {
            self.safeInsets = UIEdgeInsets(top: 72, left: 48, bottom: 72, right: 48)
        } else {
            self.safeInsets = UIEdgeInsets(top: 52, left: 68, bottom: 52, right: 68)
        }

        if isDark {
            self.bgColor = UIColor(red: 17/255, green: 17/255, blue: 16/255, alpha: 1)
            self.surfaceColor = UIColor(red: 26/255, green: 26/255, blue: 24/255, alpha: 1)
            self.inlineFillColor = UIColor(red: 36/255, green: 36/255, blue: 34/255, alpha: 1)
            self.borderColor = UIColor(red: 54/255, green: 54/255, blue: 50/255, alpha: 1)
            self.inkColor = UIColor(red: 242/255, green: 242/255, blue: 239/255, alpha: 1)
            self.inkSecondaryColor = UIColor(red: 184/255, green: 182/255, blue: 176/255, alpha: 1)
            self.inkTertiaryColor = UIColor(red: 145/255, green: 143/255, blue: 136/255, alpha: 1)
        } else {
            self.bgColor = UIColor(red: 253/255, green: 253/255, blue: 252/255, alpha: 1)
            self.surfaceColor = UIColor.white
            self.inlineFillColor = UIColor(red: 247/255, green: 247/255, blue: 245/255, alpha: 1)
            self.borderColor = UIColor(red: 230/255, green: 230/255, blue: 226/255, alpha: 1)
            self.inkColor = UIColor(red: 33/255, green: 32/255, blue: 28/255, alpha: 1)
            self.inkSecondaryColor = UIColor(red: 99/255, green: 99/255, blue: 94/255, alpha: 1)
            self.inkTertiaryColor = UIColor(red: 131/255, green: 130/255, blue: 122/255, alpha: 1)
        }
        self.accentColor = UIColor(Color(hexString: plan.tripColorHex, fallback: OTTheme.accent))

        let allPoints = plan.plannedRoute.isEmpty
            ? plan.stops.compactMap { $0.coordinate.map(GeoPoint.init) }
            : plan.plannedRoute
        self.camera = VideoCamera.overview(for: allPoints, in: size, mapRect: CGRect(origin: .zero, size: size))
    }

    private var safeRect: CGRect {
        CGRect(
            x: safeInsets.left,
            y: safeInsets.top,
            width: size.width - safeInsets.left - safeInsets.right,
            height: size.height - safeInsets.top - safeInsets.bottom
        )
    }

    /// Map region left unobstructed by the header and Stop Polaroid card so the animated route is always hero-framed.
    private func activeMapWindow(for slide: PlaybackSlide) -> CGRect {
        let safe = safeRect
        switch slide {
        case .intro, .summary:
            return safe
        case .stop, .day:
            if isPortrait {
                return CGRect(
                    x: safe.minX,
                    y: safe.minY + 130,
                    width: safe.width,
                    height: max(360, safe.height * 0.42)
                )
            } else {
                return CGRect(
                    x: safe.minX,
                    y: safe.minY + 120,
                    width: safe.width * 0.54,
                    height: safe.height - 170
                )
            }
        }
    }

    func renderFrame(at time: Double, frameIndex: Int, in ctx: CGContext) {
        let segIdx = segmentIndex(at: time)
        let segment = plan.segments[segIdx]
        let elapsed = max(0, time - segment.startTime)

        // Compute route drawing progress, moving tip, active stop dots, and clock
        let frameState = evaluateFrameState(segment: segment, segIndex: segIdx, elapsed: elapsed)

        // Smooth camera interpolation (snapped on frame 0 so video opens clean and still)
        let targetCamera = computeTargetCamera(for: segment.slide, state: frameState)
        if frameIndex == 0 {
            camera = targetCamera
        } else {
            let dt = 1.0 / Double(TripVideoPlan.fps)
            let alpha = 1.0 - exp(-dt * 4.4)
            camera.centerX += (targetCamera.centerX - camera.centerX) * alpha
            camera.centerY += (targetCamera.centerY - camera.centerY) * alpha
            camera.zoom += (targetCamera.zoom - camera.zoom) * alpha
        }

        // 1. Map Basemap (Mapbox Retina Tiles if available, else Editorial Vector Cartographic Canvas)
        drawMapBackdrop(in: ctx)

        // 2. Animated Route Polylines, Stop Dots, Vehicle Badge & Place Label Pill
        drawRouteAndStops(state: frameState, in: ctx)

        // 3. Soft Top & Bottom Editorial Scrims for typography contrast
        drawEditorialScrims(in: ctx)

        // 4. Top Rolling Editorial Header (Day + Date/Clock) & Orbit Brand Pill
        drawTopHeader(clock: frameState.clock, in: ctx)

        // 5. Story Stage Card (Intro / Polaroid Stop / Summary)
        switch segment.slide {
        case .intro:
            let appearT = easeOutCubic(min(1.0, elapsed / 0.55))
            drawIntroCard(appear: appearT, in: ctx)

        case .stop(let stopIdx):
            if plan.stops.indices.contains(stopIdx) {
                let stop = plan.stops[stopIdx]
                // Card fades & lifts in smoothly as the route arrives (matching Web `stage.ts`)
                let cardStart = max(0, segment.arrivalDelay - 0.35)
                let cardElapsed = elapsed - cardStart
                if cardElapsed > 0 {
                    let appearT = easeOutCubic(min(1.0, cardElapsed / 0.42))
                    drawStopPolaroidCard(
                        stop: stop,
                        stopIndex: stopIdx,
                        photoIndex: frameState.photoIndex,
                        photoCrossfade: frameState.photoCrossfade,
                        appear: appearT,
                        in: ctx
                    )
                }
            }

        case .summary:
            let appearT = easeOutCubic(min(1.0, elapsed / 0.55))
            drawSummaryCard(appear: appearT, in: ctx)

        case .day:
            break
        }

        // 6. Bottom Segmented Story Progress Bar
        drawSegmentedProgressBar(activeSegmentIndex: segIdx, segmentFraction: min(1, elapsed / max(0.01, segment.duration)), in: ctx)
    }

    // MARK: - Frame State Evaluation

    private struct EvaluatedFrameState {
        let drawnRoute: [GeoPoint]
        let activeTip: GeoPoint?
        let activeMode: RouteMode
        let activeStopIndex: Int?
        let drawnStopIndex: Int
        let activePlaceLabel: (GeoPoint, String)?
        let clock: PlaybackClock
        let photoIndex: Int
        let photoCrossfade: CGFloat
        let stretchPoints: [GeoPoint]
    }

    private func segmentIndex(at time: Double) -> Int {
        for (idx, seg) in plan.segments.enumerated() {
            if time < seg.endTime || idx == plan.segments.count - 1 {
                return idx
            }
        }
        return max(0, plan.segments.count - 1)
    }

    private func evaluateFrameState(segment: TripVideoTimelineSegment, segIndex: Int, elapsed: Double) -> EvaluatedFrameState {
        let firstStop = plan.stops[0]
        let lastStop = plan.stops[plan.stops.count - 1]

        switch segment.slide {
        case .intro:
            return EvaluatedFrameState(
                drawnRoute: [],
                activeTip: nil,
                activeMode: .car,
                activeStopIndex: nil,
                drawnStopIndex: -1,
                activePlaceLabel: nil,
                clock: PlaybackClock(day: firstStop.day, dateKey: firstStop.dateKey, time: firstStop.time),
                photoIndex: 0,
                photoCrossfade: 1,
                stretchPoints: plan.plannedRoute
            )

        case .summary:
            return EvaluatedFrameState(
                drawnRoute: plan.plannedRoute,
                activeTip: nil,
                activeMode: .car,
                activeStopIndex: nil,
                drawnStopIndex: plan.stops.count - 1,
                activePlaceLabel: nil,
                clock: PlaybackClock(day: lastStop.day, dateKey: lastStop.dateKey, time: lastStop.time),
                photoIndex: 0,
                photoCrossfade: 1,
                stretchPoints: plan.plannedRoute
            )

        case .stop(let stopIdx):
            let stop = plan.stops[stopIdx]
            var drawnStopIdx = stopIdx
            var drawn = plan.stopBaseRoutes[max(0, min(stopIdx, plan.stopBaseRoutes.count - 1))]
            var tip = stop.coordinate.map(GeoPoint.init)
            var activeMode: RouteMode = .car
            var clock = PlaybackClock(day: stop.day, dateKey: stop.dateKey, time: stop.time)
            var stretch: [GeoPoint] = []

            if let legIdx = segment.arrivalLegIndex,
               segment.arrivalDelay > 0,
               elapsed < segment.arrivalDelay,
               plan.legs.indices.contains(legIdx) {
                let leg = plan.legs[legIdx]
                let frac = easeInOut(elapsed / segment.arrivalDelay)
                drawnStopIdx = max(0, stopIdx - 1)
                var base = plan.stopBaseRoutes[max(0, min(drawnStopIdx, plan.stopBaseRoutes.count - 1))]
                if let walked = leg.line.walk(fraction: frac) {
                    let extra = walked.passed.map(GeoPoint.init)
                    if base.isEmpty { base = extra } else { base.append(contentsOf: extra.dropFirst()) }
                    tip = GeoPoint(walked.tip)
                }
                drawn = base
                activeMode = leg.mode
                clock = interpolateClock(from: plan.stops[stopIdx - 1], to: stop, fraction: frac)
                stretch = leg.line.coordinates.map(GeoPoint.init)
            } else {
                if plan.legs.indices.contains(stopIdx) && !plan.legs[stopIdx].isZeroLength {
                    activeMode = plan.legs[stopIdx].mode
                    stretch = plan.legs[stopIdx].line.coordinates.map(GeoPoint.init)
                } else if stopIdx > 0 && plan.legs.indices.contains(stopIdx - 1) {
                    activeMode = plan.legs[stopIdx - 1].mode
                    stretch = plan.legs[stopIdx - 1].line.coordinates.map(GeoPoint.init)
                }
            }

            if stretch.isEmpty, let coord = stop.coordinate {
                stretch = [GeoPoint(coord)]
            }

            // Multi-photo stepping with gentle crossfade
            var photoIdx = 0
            var crossfade: CGFloat = 1.0
            if stop.images.count > 1 {
                let contentDur = max(0.2, segment.duration - segment.arrivalDelay)
                let contentElapsed = max(0, elapsed - segment.arrivalDelay)
                let slotDur = contentDur / Double(stop.images.count)
                photoIdx = min(stop.images.count - 1, Int(contentElapsed / max(0.05, slotDur)))
                let slotElapsed = contentElapsed - Double(photoIdx) * slotDur
                crossfade = CGFloat(min(1.0, slotElapsed / 0.28))
            }

            let label: (GeoPoint, String)? = stop.coordinate.map { (GeoPoint($0), stop.shortPlaceName) }

            return EvaluatedFrameState(
                drawnRoute: drawn,
                activeTip: tip,
                activeMode: activeMode,
                activeStopIndex: stopIdx,
                drawnStopIndex: drawnStopIdx,
                activePlaceLabel: label,
                clock: clock,
                photoIndex: photoIdx,
                photoCrossfade: crossfade,
                stretchPoints: stretch
            )

        case .day:
            return EvaluatedFrameState(
                drawnRoute: [],
                activeTip: nil,
                activeMode: .car,
                activeStopIndex: nil,
                drawnStopIndex: 0,
                activePlaceLabel: nil,
                clock: PlaybackClock(day: firstStop.day, dateKey: firstStop.dateKey, time: firstStop.time),
                photoIndex: 0,
                photoCrossfade: 1,
                stretchPoints: plan.plannedRoute
            )
        }
    }

    private func computeTargetCamera(for slide: PlaybackSlide, state: EvaluatedFrameState) -> VideoCamera {
        let mapWindow = activeMapWindow(for: slide)
        let allPoints = plan.plannedRoute.isEmpty
            ? plan.stops.compactMap { $0.coordinate.map(GeoPoint.init) }
            : plan.plannedRoute

        switch slide {
        case .intro, .summary, .day:
            return VideoCamera.overview(for: allPoints, in: size, mapRect: mapWindow)
        case .stop:
            if let tip = state.activeTip {
                return VideoCamera.follow(tip: tip, stretch: state.stretchPoints, in: size, mapRect: mapWindow)
            }
            return VideoCamera.overview(for: allPoints, in: size, mapRect: mapWindow)
        }
    }

    // MARK: - 1. Map Backdrop (Mapbox Tiles + Editorial Vector Fallback)

    private func drawMapBackdrop(in ctx: CGContext) {
        ctx.setFillColor(bgColor.cgColor)
        ctx.fill(CGRect(origin: .zero, size: size))

        if !assets.mapTiles.isEmpty {
            drawMapboxTiles(in: ctx)
            // Subtle editorial paper/charcoal wash harmonizing map tiles with cards
            ctx.setFillColor((isDark ? UIColor.black.withAlphaComponent(0.16) : bgColor.withAlphaComponent(0.14)).cgColor)
            ctx.fill(CGRect(origin: .zero, size: size))
        } else {
            drawVectorCartographicBackdrop(in: ctx)
        }
    }

    private func drawMapboxTiles(in ctx: CGContext) {
        // Choose closest available zoom level (preferring <= ceil(camera.zoom))
        let desiredZ = Int(camera.zoom.rounded())
        let chosenZ = assets.mapTileZoomLevels.min(by: { abs($0 - desiredZ) < abs($1 - desiredZ) }) ?? desiredZ
        let n = Double(1 << chosenZ)
        let worldPixels = 512.0 * pow(2.0, camera.zoom)
        let tileScreenSize = worldPixels / n

        let halfW = Double(size.width) / 2.0
        let halfH = Double(size.height) / 2.0

        // Draw lower zoom tiles first if available as seamless underlayer, then chosen zoom
        let orderedZooms = assets.mapTileZoomLevels.filter { $0 <= chosenZ }
        let zoomsToDraw = orderedZooms.isEmpty ? [chosenZ] : orderedZooms

        ctx.saveGState()
        ctx.interpolationQuality = .high
        for z in zoomsToDraw {
            let nz = Double(1 << z)
            let tSize = worldPixels / nz
            let minTX = max(0, Int(floor((camera.centerX - halfW / worldPixels) * nz)) - 1)
            let maxTX = min((1 << z) - 1, Int(ceil((camera.centerX + halfW / worldPixels) * nz)) + 1)
            let minTY = max(0, Int(floor((camera.centerY - halfH / worldPixels) * nz)) - 1)
            let maxTY = min((1 << z) - 1, Int(ceil((camera.centerY + halfH / worldPixels) * nz)) + 1)

            guard minTX <= maxTX, minTY <= maxTY else { continue }
            for tx in minTX...maxTX {
                for ty in minTY...maxTY {
                    guard let tileImg = assets.mapTiles[MapTileKey(z: z, x: tx, y: ty)] else { continue }
                    let screenX = halfW + (Double(tx) / nz - camera.centerX) * worldPixels
                    let screenY = halfH + (Double(ty) / nz - camera.centerY) * worldPixels
                    let rect = CGRect(x: screenX - 0.5, y: screenY - 0.5, width: tSize + 1.0, height: tSize + 1.0)
                    UIImage(cgImage: tileImg).draw(in: rect)
                }
            }
        }
        ctx.restoreGState()
        _ = tileScreenSize
    }

    private func drawVectorCartographicBackdrop(in ctx: CGContext) {
        // Subtle editorial lat/lng graticule
        ctx.saveGState()
        ctx.setStrokeColor(borderColor.withAlphaComponent(isDark ? 0.35 : 0.65).cgColor)
        ctx.setLineWidth(1.0)

        let step: Double = camera.zoom > 6.5 ? 2.0 : (camera.zoom > 4.5 ? 5.0 : 10.0)
        var lng = -180.0
        while lng <= 180.0 {
            let p1 = camera.project(lat: 80, lng: lng, in: size)
            if p1.x >= -20 && p1.x <= size.width + 20 {
                ctx.move(to: CGPoint(x: p1.x, y: 0))
                ctx.addLine(to: CGPoint(x: p1.x, y: size.height))
            }
            lng += step
        }
        var lat = -60.0
        while lat <= 75.0 {
            let p1 = camera.project(lat: lat, lng: 0, in: size)
            if p1.y >= -20 && p1.y <= size.height + 20 {
                ctx.move(to: CGPoint(x: 0, y: p1.y))
                ctx.addLine(to: CGPoint(x: size.width, y: p1.y))
            }
            lat += step
        }
        ctx.strokePath()

        // Bundled cities.json boundaries + Fog of War illumination
        let maxWeight = Double(max(1, assets.fogWeights.values.max() ?? 1))
        let landFill = isDark
            ? UIColor(red: 31/255, green: 31/255, blue: 29/255, alpha: 1)
            : UIColor(red: 244/255, green: 243/255, blue: 240/255, alpha: 1)
        let landStroke = isDark
            ? UIColor(red: 58/255, green: 57/255, blue: 53/255, alpha: 0.75)
            : UIColor(red: 217/255, green: 215/255, blue: 210/255, alpha: 0.9)

        for city in assets.cities {
            // Fast screen-bounds reject
            let nw = camera.project(lat: city.north, lng: city.west, in: size)
            let se = camera.project(lat: city.south, lng: city.east, in: size)
            if se.x < -20 || nw.x > size.width + 20 || se.y < -20 || nw.y > size.height + 20 {
                continue
            }

            let path = CGMutablePath()
            for poly in city.polygons {
                for ring in poly where ring.count >= 3 {
                    let firstPt = camera.project(lat: ring[0].1, lng: ring[0].0, in: size)
                    path.move(to: firstPt)
                    for pair in ring.dropFirst() {
                        path.addLine(to: camera.project(lat: pair.1, lng: pair.0, in: size))
                    }
                    path.closeSubpath()
                }
            }

            let w = assets.showFog ? (assets.fogWeights[city.id] ?? 0) : 0
            if w > 0 {
                let ratio = log(1.0 + Double(w)) / log(1.0 + maxWeight)
                let litAlpha = CGFloat(0.14 + 0.24 * ratio)
                ctx.addPath(path)
                ctx.setFillColor(accentColor.withAlphaComponent(litAlpha).cgColor)
                ctx.fillPath()
            } else {
                ctx.addPath(path)
                ctx.setFillColor(landFill.cgColor)
                ctx.fillPath()
            }

            ctx.addPath(path)
            ctx.setStrokeColor(landStroke.cgColor)
            ctx.setLineWidth(1.0)
            ctx.strokePath()
        }
        ctx.restoreGState()
    }

    // MARK: - 2. Animated Route Polylines, Stop Dots, Vehicle Badge & Label Pill

    private func drawRouteAndStops(state: EvaluatedFrameState, in ctx: CGContext) {
        ctx.saveGState()

        // Planned dashed full route
        if plan.plannedRoute.count >= 2 {
            let path = CGMutablePath()
            for (idx, pt) in plan.plannedRoute.enumerated() {
                let p = camera.project(lat: pt.latitude, lng: pt.longitude, in: size)
                if idx == 0 { path.move(to: p) } else { path.addLine(to: p) }
            }
            ctx.addPath(path)
            ctx.setStrokeColor(accentColor.withAlphaComponent(0.30).cgColor)
            ctx.setLineWidth(5.0)
            ctx.setLineCap(.round)
            ctx.setLineJoin(.round)
            ctx.setLineDash(phase: 0, lengths: [10, 12])
            ctx.strokePath()
            ctx.setLineDash(phase: 0, lengths: [])
        }

        // Drawn active route with subtle outer glow + crisp core
        if state.drawnRoute.count >= 2 {
            let path = CGMutablePath()
            for (idx, pt) in state.drawnRoute.enumerated() {
                let p = camera.project(lat: pt.latitude, lng: pt.longitude, in: size)
                if idx == 0 { path.move(to: p) } else { path.addLine(to: p) }
            }
            // Soft halo
            ctx.addPath(path)
            ctx.setStrokeColor(accentColor.withAlphaComponent(0.24).cgColor)
            ctx.setLineWidth(16.0)
            ctx.setLineCap(.round)
            ctx.setLineJoin(.round)
            ctx.strokePath()

            // Crisp casing
            ctx.addPath(path)
            ctx.setStrokeColor(surfaceColor.withAlphaComponent(0.9).cgColor)
            ctx.setLineWidth(10.0)
            ctx.strokePath()

            // Core route stroke
            ctx.addPath(path)
            ctx.setStrokeColor(accentColor.cgColor)
            ctx.setLineWidth(6.5)
            ctx.strokePath()
        }

        // Stop dots (deduplicated per place)
        var seenPlaces = Set<String>()
        for stop in plan.stops {
            guard let coord = stop.coordinate else { continue }
            let key = stop.place?.id ?? stop.id
            let isCurrent = stop.stopIndex == state.activeStopIndex
            if !isCurrent && !seenPlaces.insert(key).inserted { continue }
            seenPlaces.insert(key)

            let pt = camera.project(lat: coord.latitude, lng: coord.longitude, in: size)
            let isVisited = stop.stopIndex <= state.drawnStopIndex
            let r: CGFloat = isCurrent ? 13 : (isVisited ? 9 : 7.5)

            if isCurrent {
                ctx.setFillColor(accentColor.withAlphaComponent(0.22).cgColor)
                ctx.fillEllipse(in: CGRect(x: pt.x - 24, y: pt.y - 24, width: 48, height: 48))
            }

            let dotRect = CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)
            ctx.setFillColor((isVisited || isCurrent ? accentColor : surfaceColor).cgColor)
            ctx.fillEllipse(in: dotRect)
            ctx.setStrokeColor((isVisited || isCurrent ? surfaceColor : accentColor).cgColor)
            ctx.setLineWidth(3.5)
            ctx.strokeEllipse(in: dotRect)
        }

        // Moving transport vehicle head badge
        if let tip = state.activeTip {
            let pt = camera.project(lat: tip.latitude, lng: tip.longitude, in: size)
            let badgeR: CGFloat = 24
            let badgeRect = CGRect(x: pt.x - badgeR, y: pt.y - badgeR, width: badgeR * 2, height: badgeR * 2)

            ctx.saveGState()
            ctx.setShadow(offset: CGSize(width: 0, height: 4), blur: 14, color: UIColor.black.withAlphaComponent(0.28).cgColor)
            ctx.setFillColor(accentColor.cgColor)
            ctx.fillEllipse(in: badgeRect)
            ctx.restoreGState()

            ctx.setStrokeColor(UIColor.white.cgColor)
            ctx.setLineWidth(3.5)
            ctx.strokeEllipse(in: badgeRect)

            if let iconCG = assets.modeIcons[state.activeMode] {
                let iw = CGFloat(iconCG.width) / 2.0
                let ih = CGFloat(iconCG.height) / 2.0
                let iconRect = CGRect(x: pt.x - iw / 2, y: pt.y - ih / 2, width: iw, height: ih)
                UIImage(cgImage: iconCG).draw(in: iconRect)
            }
        }

        // Active stop floating place label pill
        if let (labelCoord, text) = state.activePlaceLabel, !text.isEmpty {
            let pt = camera.project(lat: labelCoord.latitude, lng: labelCoord.longitude, in: size)
            let font = UIFont.systemFont(ofSize: 25, weight: .semibold)
            let attrs: [NSAttributedString.Key: Any] = [
                .font: font,
                .foregroundColor: inkColor,
            ]
            let attrStr = NSAttributedString(string: text, attributes: attrs)
            let textSize = attrStr.size()
            let pillW = min(360, textSize.width + 38)
            let pillH: CGFloat = 46
            let mapWin = activeMapWindow(for: .stop(stopIndex: 0))
            let rawX = pt.x - pillW / 2
            let rawY = pt.y - 78
            let clampedX = max(mapWin.minX + 12, min(mapWin.maxX - pillW - 12, rawX))
            let clampedY = max(mapWin.minY + 10, min(mapWin.maxY - pillH - 12, rawY))
            let pillRect = CGRect(x: clampedX, y: clampedY, width: pillW, height: pillH)

            drawRoundedCard(rect: pillRect, cornerRadius: pillH / 2, fill: surfaceColor.withAlphaComponent(0.94), border: borderColor, shadowAlpha: 0.16, in: ctx)
            attrStr.draw(in: CGRect(x: pillRect.minX + 19, y: pillRect.midY - textSize.height / 2, width: pillW - 38, height: textSize.height))
        }

        ctx.restoreGState()
    }

    // MARK: - 3. Editorial Gradient Scrims

    private func drawEditorialScrims(in ctx: CGContext) {
        let colorSpace = CGColorSpaceCreateDeviceRGB()

        // Top scrim
        let topColors = [bgColor.withAlphaComponent(0.86).cgColor, bgColor.withAlphaComponent(0.32).cgColor, bgColor.withAlphaComponent(0.0).cgColor] as CFArray
        if let topGrad = CGGradient(colorsSpace: colorSpace, colors: topColors, locations: [0, 0.55, 1]) {
            ctx.drawLinearGradient(topGrad, start: CGPoint(x: 0, y: 0), end: CGPoint(x: 0, y: safeInsets.top + 220), options: [])
        }

        // Bottom scrim
        let bottomColors = [bgColor.withAlphaComponent(0.0).cgColor, bgColor.withAlphaComponent(0.74).cgColor] as CFArray
        if let botGrad = CGGradient(colorsSpace: colorSpace, colors: bottomColors, locations: [0, 1]) {
            ctx.drawLinearGradient(botGrad, start: CGPoint(x: 0, y: size.height - safeInsets.bottom - 180), end: CGPoint(x: 0, y: size.height), options: [])
        }
    }

    // MARK: - 4. Top Rolling Editorial Header + Brand Pill

    private func drawTopHeader(clock: PlaybackClock, in ctx: CGContext) {
        let safe = safeRect

        // Left: Day eyebrow + Bold date/time
        let dayAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.monospacedSystemFont(ofSize: 24, weight: .semibold),
            .foregroundColor: inkTertiaryColor,
            .kern: 2.2,
        ]
        let dateAttrs: [NSAttributedString.Key: Any] = [
            .font: UIFont.monospacedDigitSystemFont(ofSize: 44, weight: .bold),
            .foregroundColor: inkColor,
            .kern: -0.6,
        ]
        NSAttributedString(string: clock.formattedDayLabel, attributes: dayAttrs)
            .draw(at: CGPoint(x: safe.minX, y: safe.minY))
        NSAttributedString(string: clock.formattedDateAndTime, attributes: dateAttrs)
            .draw(at: CGPoint(x: safe.minX, y: safe.minY + 34))

        // Right: Brand Pill
        let brandFont = UIFont.systemFont(ofSize: 24, weight: .semibold)
        let brandStr = NSAttributedString(string: plan.spaceName, attributes: [.font: brandFont, .foregroundColor: inkColor])
        let brandSize = brandStr.size()
        let pillH: CGFloat = 54
        let iconSpace: CGFloat = assets.brandIcon != nil ? 38 : 0
        let pillW = min(340, brandSize.width + iconSpace + 44)
        let pillRect = CGRect(x: safe.maxX - pillW, y: safe.minY + 8, width: pillW, height: pillH)

        drawRoundedCard(rect: pillRect, cornerRadius: pillH / 2, fill: surfaceColor.withAlphaComponent(0.90), border: borderColor, shadowAlpha: 0.12, in: ctx)

        var textX = pillRect.minX + 20
        if let brandCG = assets.brandIcon {
            let iconRect = CGRect(x: textX, y: pillRect.midY - 14, width: 28, height: 28)
            UIImage(cgImage: brandCG).draw(in: iconRect)
            textX += 38
        }
        brandStr.draw(in: CGRect(x: textX, y: pillRect.midY - brandSize.height / 2, width: pillRect.maxX - textX - 18, height: brandSize.height))
    }

    // MARK: - 5A. Intro Editorial Card

    private func drawIntroCard(appear: CGFloat, in ctx: CGContext) {
        let safe = safeRect
        let cardW: CGFloat = isPortrait ? min(safe.width, 820) : 820
        let hasCovers = !plan.covers.isEmpty
        let cardH: CGFloat = hasCovers ? 500 : 310
        let yOffset = (1.0 - appear) * 34
        let cardRect = CGRect(
            x: safe.midX - cardW / 2,
            y: safe.midY - cardH / 2 + yOffset,
            width: cardW,
            height: cardH
        )

        ctx.saveGState()
        ctx.setAlpha(appear)
        drawRoundedCard(rect: cardRect, cornerRadius: 42, fill: surfaceColor.withAlphaComponent(0.94), border: borderColor, shadowAlpha: 0.20, in: ctx)

        // Eyebrow pill
        let eyebrow = NSAttributedString(
            string: String(localized: "旅程回放"),
            attributes: [.font: UIFont.systemFont(ofSize: 24, weight: .semibold), .foregroundColor: accentColor]
        )
        let ebSize = eyebrow.size()
        let ebPill = CGRect(x: cardRect.midX - (ebSize.width + 36) / 2, y: cardRect.minY + 42, width: ebSize.width + 36, height: 42)
        let ebPath = UIBezierPath(roundedRect: ebPill, cornerRadius: 21)
        ctx.addPath(ebPath.cgPath)
        ctx.setFillColor(accentColor.withAlphaComponent(0.12).cgColor)
        ctx.fillPath()
        eyebrow.draw(at: CGPoint(x: ebPill.midX - ebSize.width / 2, y: ebPill.midY - ebSize.height / 2))

        // Trip Title
        let titlePara = NSMutableParagraphStyle()
        titlePara.alignment = .center
        titlePara.lineBreakMode = .byTruncatingTail
        let titleStr = NSAttributedString(
            string: plan.trip.title,
            attributes: [
                .font: UIFont.systemFont(ofSize: 54, weight: .bold),
                .foregroundColor: inkColor,
                .paragraphStyle: titlePara,
                .kern: -0.8,
            ]
        )
        titleStr.draw(in: CGRect(x: cardRect.minX + 44, y: ebPill.maxY + 26, width: cardW - 88, height: 120))

        // Date range & stats meta
        let metaText = String(localized: "\(plan.dateRangeText) · \(plan.trip.dayCount) 天 · \(plan.stops.count) 条记录")
        let metaPara = NSMutableParagraphStyle()
        metaPara.alignment = .center
        let metaStr = NSAttributedString(
            string: metaText,
            attributes: [
                .font: UIFont.monospacedDigitSystemFont(ofSize: 26, weight: .medium),
                .foregroundColor: inkSecondaryColor,
                .paragraphStyle: metaPara,
            ]
        )
        metaStr.draw(in: CGRect(x: cardRect.minX + 36, y: ebPill.maxY + 114, width: cardW - 72, height: 40))

        // Fanned 3-Photo Polaroid Collage
        let covers = Array(plan.covers.prefix(3))
        if !covers.isEmpty {
            let thumbSize: CGFloat = 174
            let step: CGFloat = 148
            let totalW = thumbSize + CGFloat(max(0, covers.count - 1)) * step
            let startX = cardRect.midX - totalW / 2
            let baseY = cardRect.maxY - thumbSize - 44

            // Draw side thumbs first, center on top
            let order: [Int] = covers.count == 3 ? [0, 2, 1] : Array(covers.indices)
            for idx in order {
                let media = covers[idx]
                let angleDeg: CGFloat = covers.count == 3 ? (idx == 0 ? -6.5 : (idx == 2 ? 6.5 : 0)) : (idx == 0 ? -4 : 4)
                let frameRect = CGRect(x: startX + CGFloat(idx) * step, y: baseY + (idx == 1 ? -8 : 4), width: thumbSize, height: thumbSize)
                ctx.saveGState()
                ctx.translateBy(x: frameRect.midX, y: frameRect.midY)
                ctx.rotate(by: angleDeg * .pi / 180.0)
                let localRect = CGRect(x: -thumbSize / 2, y: -thumbSize / 2, width: thumbSize, height: thumbSize)
                drawRoundedCard(rect: localRect, cornerRadius: 20, fill: surfaceColor, border: borderColor, shadowAlpha: 0.22, in: ctx)
                let imgRect = localRect.insetBy(dx: 8, dy: 8)
                drawAspectFillImage(assets.mediaImages[media.id], in: imgRect, cornerRadius: 14, ctx: ctx)
                ctx.restoreGState()
            }
        }

        ctx.restoreGState()
    }

    // MARK: - 5B. Stop Polaroid Story Card

    private func drawStopPolaroidCard(
        stop: PlaybackStop,
        stopIndex: Int,
        photoIndex: Int,
        photoCrossfade: CGFloat,
        appear: CGFloat,
        in ctx: CGContext
    ) {
        let safe = safeRect
        let hasPhoto = !stop.images.isEmpty
        let hasText = !stop.moment.text.isEmpty
        let hasCost = stop.moment.cost != nil

        let cardW: CGFloat = isPortrait ? min(safe.width - 16, 780) : min(safe.width * 0.40, 680)
        let photoH: CGFloat = hasPhoto ? (isPortrait ? 470 : 390) : 0
        let captionH: CGFloat = hasText ? 126 : 0
        let costH: CGFloat = hasCost ? 62 : 0
        let cardH: CGFloat = 24 + photoH + (hasPhoto ? 22 : 8) + 46 + captionH + costH + 26

        let yOffset = (1.0 - appear) * 30
        let cardRect: CGRect
        if isPortrait {
            let bottomAnchor = safe.maxY - 56
            cardRect = CGRect(
                x: safe.midX - cardW / 2,
                y: bottomAnchor - cardH + yOffset,
                width: cardW,
                height: cardH
            )
        } else {
            cardRect = CGRect(
                x: safe.maxX - cardW,
                y: safe.midY - cardH / 2 + 24 + yOffset,
                width: cardW,
                height: cardH
            )
        }

        let tiltDeg: CGFloat = (stopIndex % 2 == 0) ? -1.4 : 1.4

        ctx.saveGState()
        ctx.setAlpha(appear)
        ctx.translateBy(x: cardRect.midX, y: cardRect.midY)
        ctx.rotate(by: tiltDeg * .pi / 180.0)
        let local = CGRect(x: -cardW / 2, y: -cardH / 2, width: cardW, height: cardH)

        drawRoundedCard(rect: local, cornerRadius: 30, fill: surfaceColor, border: borderColor, shadowAlpha: 0.24, in: ctx)

        var cursorY = local.minY + 22
        let padX: CGFloat = 22
        let innerW = cardW - padX * 2

        // Hero photo (with crossfade when stepping across multi-photo stops)
        if hasPhoto {
            let photoRect = CGRect(x: local.minX + padX, y: cursorY, width: innerW, height: photoH)
            let safeIdx = max(0, min(photoIndex, stop.images.count - 1))
            if photoCrossfade < 0.99 && safeIdx > 0 {
                drawAspectFillImage(assets.mediaImages[stop.images[safeIdx - 1].id], in: photoRect, cornerRadius: 18, ctx: ctx)
                ctx.saveGState()
                ctx.setAlpha(appear * photoCrossfade)
                drawAspectFillImage(assets.mediaImages[stop.images[safeIdx].id], in: photoRect, cornerRadius: 18, ctx: ctx)
                ctx.restoreGState()
            } else {
                drawAspectFillImage(assets.mediaImages[stop.images[safeIdx].id], in: photoRect, cornerRadius: 18, ctx: ctx)
            }

            if stop.images.count > 1 {
                let badgeStr = NSAttributedString(
                    string: "\(safeIdx + 1) / \(stop.images.count)",
                    attributes: [
                        .font: UIFont.monospacedDigitSystemFont(ofSize: 20, weight: .semibold),
                        .foregroundColor: UIColor.white,
                    ]
                )
                let bSize = badgeStr.size()
                let bRect = CGRect(x: photoRect.maxX - bSize.width - 34, y: photoRect.minY + 14, width: bSize.width + 22, height: 34)
                let bPath = UIBezierPath(roundedRect: bRect, cornerRadius: 17)
                ctx.addPath(bPath.cgPath)
                ctx.setFillColor(UIColor.black.withAlphaComponent(0.58).cgColor)
                ctx.fillPath()
                badgeStr.draw(at: CGPoint(x: bRect.midX - bSize.width / 2, y: bRect.midY - bSize.height / 2))
            }

            cursorY += photoH + 22
        } else {
            cursorY += 8
        }

        // Place Header Row
        var headerX = local.minX + padX + 4
        if let pinCG = assets.pinIcon {
            UIImage(cgImage: pinCG).draw(in: CGRect(x: headerX, y: cursorY + 4, width: 24, height: 24))
            headerX += 32
        }
        let placeTitle = plan.isOrganization
            ? "\(stop.shortPlaceName)  ·  \(stop.moment.authorName)"
            : stop.shortPlaceName
        let placeStr = NSAttributedString(
            string: placeTitle,
            attributes: [.font: UIFont.systemFont(ofSize: 28, weight: .semibold), .foregroundColor: inkColor]
        )
        placeStr.draw(in: CGRect(x: headerX, y: cursorY, width: local.maxX - padX - headerX, height: 38))
        cursorY += 46

        // Editorial Caption
        if hasText {
            let para = NSMutableParagraphStyle()
            para.lineSpacing = 7
            para.lineBreakMode = .byTruncatingTail
            let captionStr = NSAttributedString(
                string: stop.moment.text,
                attributes: [
                    .font: UIFont.systemFont(ofSize: 25, weight: .regular),
                    .foregroundColor: inkSecondaryColor,
                    .paragraphStyle: para,
                ]
            )
            captionStr.draw(with: CGRect(x: local.minX + padX + 4, y: cursorY, width: innerW - 8, height: 112), options: [.usesLineFragmentOrigin, .truncatesLastVisibleLine], context: nil)
            cursorY += captionH
        }

        // Optional Cost / Food Badge
        if let cost = stop.moment.cost {
            let chipRect = CGRect(x: local.minX + padX, y: cursorY, width: innerW, height: 50)
            let chipPath = UIBezierPath(roundedRect: chipRect, cornerRadius: 14)
            ctx.addPath(chipPath.cgPath)
            ctx.setFillColor(inlineFillColor.cgColor)
            ctx.fillPath()

            var cx = chipRect.minX + 16
            if let icon = (cost.kind == .food ? assets.foodIcon : assets.receiptIcon) {
                UIImage(cgImage: icon).draw(in: CGRect(x: cx, y: chipRect.midY - 10, width: 20, height: 20))
                cx += 28
            }

            let itemsJoined = cost.items.joined(separator: "、")
            let label = itemsJoined.isEmpty ? (cost.kind == .food ? String(localized: "美食") : String(localized: "花费")) : itemsJoined
            let amountText = cost.amount.map { GeoMath.formatCurrency($0, currency: cost.currency) } ?? ""
            let amountAttr = NSAttributedString(
                string: amountText,
                attributes: [.font: UIFont.monospacedDigitSystemFont(ofSize: 22, weight: .semibold), .foregroundColor: inkSecondaryColor]
            )
            let amountW = amountText.isEmpty ? 0 : amountAttr.size().width + 18

            let labelAttr = NSAttributedString(
                string: label,
                attributes: [.font: UIFont.systemFont(ofSize: 22, weight: .medium), .foregroundColor: inkColor]
            )
            labelAttr.draw(in: CGRect(x: cx, y: chipRect.midY - 14, width: max(60, chipRect.maxX - cx - amountW - 16), height: 28))

            if !amountText.isEmpty {
                amountAttr.draw(at: CGPoint(x: chipRect.maxX - amountAttr.size().width - 16, y: chipRect.midY - amountAttr.size().height / 2))
            }
        }

        ctx.restoreGState()
    }

    // MARK: - 5C. Summary Card

    private func drawSummaryCard(appear: CGFloat, in ctx: CGContext) {
        let safe = safeRect
        let cardW: CGFloat = isPortrait ? min(safe.width, 840) : 880
        let stats = plan.summaryStats
        let cols = stats.count <= 4 ? 2 : 3
        let rows = Int(ceil(Double(stats.count) / Double(cols)))
        let covers = Array(plan.covers.prefix(3))
        let cardH: CGFloat = 210 + CGFloat(rows) * 126 + (covers.isEmpty ? 0 : 182) + 84

        let yOffset = (1.0 - appear) * 30
        let cardRect = CGRect(
            x: safe.midX - cardW / 2,
            y: safe.midY - cardH / 2 + yOffset,
            width: cardW,
            height: cardH
        )

        ctx.saveGState()
        ctx.setAlpha(appear)
        drawRoundedCard(rect: cardRect, cornerRadius: 42, fill: surfaceColor.withAlphaComponent(0.95), border: borderColor, shadowAlpha: 0.22, in: ctx)

        var y = cardRect.minY + 42

        // Eyebrow
        let eyebrowPara = NSMutableParagraphStyle()
        eyebrowPara.alignment = .center
        NSAttributedString(
            string: String(localized: "旅程回顾"),
            attributes: [.font: UIFont.systemFont(ofSize: 25, weight: .semibold), .foregroundColor: accentColor, .paragraphStyle: eyebrowPara]
        ).draw(in: CGRect(x: cardRect.minX + 40, y: y, width: cardW - 80, height: 34))
        y += 40

        // Title
        NSAttributedString(
            string: plan.trip.title,
            attributes: [.font: UIFont.systemFont(ofSize: 48, weight: .bold), .foregroundColor: inkColor, .paragraphStyle: eyebrowPara, .kern: -0.6]
        ).draw(in: CGRect(x: cardRect.minX + 40, y: y, width: cardW - 80, height: 64))
        y += 78

        // Editorial stats grid
        let gridPad: CGFloat = 40
        let gap: CGFloat = 16
        let cellW = (cardW - gridPad * 2 - gap * CGFloat(cols - 1)) / CGFloat(cols)
        let cellH: CGFloat = 110

        for (idx, stat) in stats.enumerated() {
            let r = idx / cols
            let c = idx % cols
            let cellRect = CGRect(
                x: cardRect.minX + gridPad + CGFloat(c) * (cellW + gap),
                y: y + CGFloat(r) * (cellH + gap),
                width: cellW,
                height: cellH
            )
            let cellPath = UIBezierPath(roundedRect: cellRect, cornerRadius: 20)
            ctx.addPath(cellPath.cgPath)
            ctx.setFillColor(inlineFillColor.cgColor)
            ctx.fillPath()

            NSAttributedString(
                string: stat.value,
                attributes: [.font: UIFont.monospacedDigitSystemFont(ofSize: 38, weight: .bold), .foregroundColor: inkColor]
            ).draw(in: CGRect(x: cellRect.minX + 20, y: cellRect.minY + 18, width: cellW - 40, height: 46))

            NSAttributedString(
                string: stat.label,
                attributes: [.font: UIFont.systemFont(ofSize: 21, weight: .medium), .foregroundColor: inkTertiaryColor]
            ).draw(in: CGRect(x: cellRect.minX + 20, y: cellRect.minY + 68, width: cellW - 40, height: 28))
        }
        y += CGFloat(rows) * (cellH + gap) + 12

        // Cover mosaic strip
        if !covers.isEmpty {
            let stripGap: CGFloat = 12
            let tileW = (cardW - gridPad * 2 - stripGap * CGFloat(covers.count - 1)) / CGFloat(covers.count)
            let tileH: CGFloat = 152
            for (idx, media) in covers.enumerated() {
                let rect = CGRect(
                    x: cardRect.minX + gridPad + CGFloat(idx) * (tileW + stripGap),
                    y: y,
                    width: tileW,
                    height: tileH
                )
                drawAspectFillImage(assets.mediaImages[media.id], in: rect, cornerRadius: 18, ctx: ctx)
            }
            y += tileH + 26
        }

        // Watermark footer
        let footerText = "OurTrips · \(plan.spaceName)"
        let footerAttr = NSAttributedString(
            string: footerText,
            attributes: [.font: UIFont.systemFont(ofSize: 22, weight: .semibold), .foregroundColor: inkTertiaryColor]
        )
        let fSize = footerAttr.size()
        let totalFootW = fSize.width + (assets.brandIcon != nil ? 34 : 0)
        var fx = cardRect.midX - totalFootW / 2
        let fy = cardRect.maxY - 54
        if let brandCG = assets.brandIcon {
            UIImage(cgImage: brandCG).draw(in: CGRect(x: fx, y: fy + (fSize.height - 24) / 2, width: 24, height: 24))
            fx += 34
        }
        footerAttr.draw(at: CGPoint(x: fx, y: fy))

        ctx.restoreGState()
    }

    // MARK: - 6. Bottom Segmented Story Progress Bar

    private func drawSegmentedProgressBar(activeSegmentIndex: Int, segmentFraction: Double, in ctx: CGContext) {
        let safe = safeRect
        let count = max(1, plan.segments.count)
        let gap: CGFloat = count > 24 ? 5 : 8
        let barH: CGFloat = 7
        let barY = safe.maxY - barH
        let segW = max(4, (safe.width - gap * CGFloat(count - 1)) / CGFloat(count))

        for idx in 0..<count {
            let x = safe.minX + CGFloat(idx) * (segW + gap)
            let track = CGRect(x: x, y: barY, width: segW, height: barH)
            let trackPath = UIBezierPath(roundedRect: track, cornerRadius: barH / 2)
            ctx.addPath(trackPath.cgPath)
            ctx.setFillColor(borderColor.withAlphaComponent(0.9).cgColor)
            ctx.fillPath()

            let fillFrac: Double = idx < activeSegmentIndex ? 1.0 : (idx == activeSegmentIndex ? segmentFraction : 0.0)
            if fillFrac > 0 {
                let fillW = max(barH, segW * CGFloat(fillFrac))
                let fillRect = CGRect(x: x, y: barY, width: min(segW, fillW), height: barH)
                let fillPath = UIBezierPath(roundedRect: fillRect, cornerRadius: barH / 2)
                ctx.addPath(fillPath.cgPath)
                ctx.setFillColor(inkColor.cgColor)
                ctx.fillPath()
            }
        }
    }

    // MARK: - Drawing Primitives

    private func drawRoundedCard(
        rect: CGRect,
        cornerRadius: CGFloat,
        fill: UIColor,
        border: UIColor,
        shadowAlpha: CGFloat,
        in ctx: CGContext
    ) {
        let path = UIBezierPath(roundedRect: rect, cornerRadius: cornerRadius)
        ctx.saveGState()
        ctx.setShadow(offset: CGSize(width: 0, height: 14), blur: 36, color: UIColor.black.withAlphaComponent(shadowAlpha).cgColor)
        ctx.addPath(path.cgPath)
        ctx.setFillColor(fill.cgColor)
        ctx.fillPath()
        ctx.restoreGState()

        ctx.addPath(path.cgPath)
        ctx.setStrokeColor(border.cgColor)
        ctx.setLineWidth(1.8)
        ctx.strokePath()
    }

    private func drawAspectFillImage(_ cgImage: CGImage?, in rect: CGRect, cornerRadius: CGFloat, ctx: CGContext) {
        ctx.saveGState()
        let clipPath = UIBezierPath(roundedRect: rect, cornerRadius: cornerRadius)
        ctx.addPath(clipPath.cgPath)
        ctx.clip()

        ctx.setFillColor(inlineFillColor.cgColor)
        ctx.fill(rect)

        if let cgImage {
            let iw = CGFloat(cgImage.width)
            let ih = CGFloat(cgImage.height)
            if iw > 0 && ih > 0 {
                let scale = max(rect.width / iw, rect.height / ih)
                let drawW = iw * scale
                let drawH = ih * scale
                let drawRect = CGRect(
                    x: rect.midX - drawW / 2,
                    y: rect.midY - drawH / 2,
                    width: drawW,
                    height: drawH
                )
                UIImage(cgImage: cgImage).draw(in: drawRect)
            }
        }
        ctx.restoreGState()
    }

    // MARK: - Easing & Clock Interpolation

    private func easeInOut(_ t: Double) -> Double {
        let c = max(0, min(1, t))
        return (1.0 - cos(.pi * c)) / 2.0
    }

    private func easeOutCubic(_ t: Double) -> CGFloat {
        let c = max(0, min(1, t))
        return CGFloat(1.0 - pow(1.0 - c, 3.0))
    }

    private func interpolateClock(from: PlaybackStop, to: PlaybackStop, fraction: Double) -> PlaybackClock {
        if fraction >= 1.0 {
            return PlaybackClock(day: to.day, dateKey: to.dateKey, time: to.time)
        }
        let nights = to.day - from.day
        guard fraction > 0,
              nights >= 0, nights <= 1,
              let startMin = parseMinutes(from.time),
              let endMin = parseMinutes(to.time),
              endMin + nights * 1440 >= startMin else {
            return PlaybackClock(day: from.day, dateKey: from.dateKey, time: from.time)
        }
        let totalMin = Int(floor(Double(startMin) + Double(endMin + nights * 1440 - startMin) * fraction))
        let clockMin = totalMin % 1440
        let formatted = String(format: "%d:%02d", clockMin / 60, clockMin % 60)
        let target = totalMin >= 1440 ? to : from
        return PlaybackClock(day: target.day, dateKey: target.dateKey, time: formatted)
    }

    private func parseMinutes(_ hm: String?) -> Int? {
        guard let hm else { return nil }
        let parts = hm.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 2 else { return nil }
        return parts[0] * 60 + parts[1]
    }
}

// MARK: - Lightweight SVG Load Delegate

@MainActor
private final class SVGLoadDelegate: NSObject, WKNavigationDelegate {
    private var continuation: CheckedContinuation<Void, Never>?
    private var finished = false

    func wait(timeoutSeconds: Double) async {
        if finished { return }
        await withCheckedContinuation { cont in
            self.continuation = cont
            Task { @MainActor in
                try? await Task.sleep(for: .seconds(timeoutSeconds))
                self.complete()
            }
        }
    }

    func webView(_ webView: WKWebView, didFinish navigation: WKNavigation!) {
        complete()
    }

    func webView(_ webView: WKWebView, didFail navigation: WKNavigation!, withError error: Error) {
        complete()
    }

    private func complete() {
        guard !finished else { return }
        finished = true
        continuation?.resume()
        continuation = nil
    }
}
