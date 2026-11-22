import CoreLocation
import Foundation
import SwiftUI
import UIKit

// MARK: - Playback Domain Models

struct PlaybackStop: Identifiable, Hashable, Sendable {
    let id: String
    let stopIndex: Int
    let moment: MomentDTO
    private let storedPlace: PlaceDTO?
    let day: Int
    let dateKey: String
    let time: String?

    // Swift 6.3.3's CopyPropagation pass can extend a borrowed stop's place
    // past its lifetime. Return an owned optional across a non-inlined getter.
    var place: PlaceDTO? {
        @inline(never) get { storedPlace }
    }

    init(id: String, stopIndex: Int, moment: MomentDTO, place: PlaceDTO?, day: Int, dateKey: String, time: String?) {
        self.id = id
        self.stopIndex = stopIndex
        self.moment = moment
        self.storedPlace = place
        self.day = day
        self.dateKey = dateKey
        self.time = time
    }

    var images: [MediaDTO] { moment.media }
    var placeName: String { place?.name ?? String(localized: "旅途中") }
    var shortPlaceName: String { place.map { GeoMath.shortPlaceName($0.name) } ?? String(localized: "旅途中") }
    var coordinate: CLLocationCoordinate2D? {
        guard let place else { return nil }
        return CLLocationCoordinate2D(latitude: place.latitude, longitude: place.longitude)
    }
}

struct PlaybackMeasuredLine: Sendable {
    let coordinates: [CLLocationCoordinate2D]
    let segmentLengths: [Double]
    let totalLength: Double

    static let empty = PlaybackMeasuredLine(coordinates: [])

    init(coordinates: [CLLocationCoordinate2D]) {
        self.coordinates = coordinates
        guard coordinates.count >= 2 else {
            self.segmentLengths = []
            self.totalLength = 0
            return
        }
        let projected = coordinates.map(Self.toMercator)
        var lengths: [Double] = []
        lengths.reserveCapacity(coordinates.count - 1)
        var sum = 0.0
        for idx in 1..<projected.count {
            let d = hypot(projected[idx].x - projected[idx - 1].x, projected[idx].y - projected[idx - 1].y)
            lengths.append(d)
            sum += d
        }
        self.segmentLengths = lengths
        self.totalLength = sum
    }

    private static func toMercator(_ coord: CLLocationCoordinate2D) -> (x: Double, y: Double) {
        let clamped = max(-85.051129, min(85.051129, coord.latitude))
        let rad = clamped * .pi / 180.0
        let y = log(tan(.pi / 4.0 + rad / 2.0)) * 180.0 / .pi
        return (coord.longitude, y)
    }

    /// Walks `fraction` (`0...1`) along the line in Mercator space for uniform visual speed.
    func walk(fraction: Double) -> (passed: [CLLocationCoordinate2D], tip: CLLocationCoordinate2D, heading: Double)? {
        guard let first = coordinates.first else { return nil }
        if coordinates.count == 1 || totalLength <= 1e-9 {
            return ([first], first, 0)
        }
        let share = max(0, min(1, fraction))
        var remaining = share * totalLength
        var seg = 0
        while seg < segmentLengths.count - 1 && remaining > segmentLengths[seg] {
            remaining -= segmentLengths[seg]
            seg += 1
        }
        if share >= 1 {
            seg = max(0, segmentLengths.count - 1)
        }
        let start = coordinates[seg]
        let end = coordinates[min(seg + 1, coordinates.count - 1)]
        let segLen = segmentLengths[seg]
        let ratio = (share >= 1 || segLen <= 1e-12) ? 1.0 : max(0, min(1, remaining / segLen))
        let tip = CLLocationCoordinate2D(
            latitude: start.latitude + (end.latitude - start.latitude) * ratio,
            longitude: start.longitude + (end.longitude - start.longitude) * ratio
        )
        var passed = Array(coordinates.prefix(seg + 1))
        if let last = passed.last,
           abs(last.latitude - tip.latitude) > 1e-7 || abs(last.longitude - tip.longitude) > 1e-7 {
            passed.append(tip)
        }
        let heading = GeoMath.bearingDegrees(from: start, to: end)
        return (passed, tip, heading)
    }
}

struct PlaybackLeg: Sendable {
    let fromStopIndex: Int
    let toStopIndex: Int
    let mode: RouteMode
    let line: PlaybackMeasuredLine
    let distanceKm: Double
    let headingDegrees: Double

    var isZeroLength: Bool {
        line.totalLength <= 1e-9
    }
}

enum PlaybackSlide: Identifiable, Equatable, Sendable {
    case intro
    case day(day: Int, dateKey: String, placeNames: [String], firstStopIndex: Int)
    case stop(stopIndex: Int)
    case summary

    var id: String {
        switch self {
        case .intro: "intro"
        case .day(let day, _, _, let firstStop): "day-\(day)-\(firstStop)"
        case .stop(let idx): "stop-\(idx)"
        case .summary: "summary"
        }
    }

    var isDayOpener: Bool {
        if case .day = self { return true }
        return false
    }
}

struct PlaybackClock: Equatable, Sendable {
    let day: Int
    let dateKey: String
    let time: String?

    var formattedDayLabel: String {
        String(localized: "第 \(day) 天")
    }

    var formattedDateAndTime: String {
        let dateStr = GeoMath.formatDateZh(dateKey)
        if let time, !time.isEmpty {
            return "\(dateStr) \(time)"
        }
        return dateStr
    }
}

enum PlaybackStopDotState: String, Equatable, Sendable {
    case upcoming
    case visited
    case current
}

struct PlaybackStopDot: Identifiable, Equatable, Sendable {
    let id: String
    let coordinate: GeoPoint
    let name: String
    let state: PlaybackStopDotState
}

enum PlaybackCameraCommand: Equatable, Sendable {
    case overview(points: [GeoPoint])
    case follow(tip: GeoPoint, stretch: [GeoPoint], heading: Double, flyover: Bool, snap: Bool)
}

/// Snapshot consumed by both `MapboxTravelMapView` and `VectorFootprintMapView`.
struct PlaybackMapOverlay: Equatable, Sendable {
    let tripId: String
    let tripColorHex: String
    let plannedRoute: [GeoPoint]
    let drawnRoute: [GeoPoint]
    let activeTip: GeoPoint?
    let activeMode: RouteMode
    let activeHeading: Double
    let stopDots: [PlaybackStopDot]
    let activeStopLabel: (coordinate: GeoPoint, text: String)?
    let cameraCommand: PlaybackCameraCommand
    let cameraCommandRevision: Int
    let slideChangeRevision: Int
    let bottomInsetHint: CGFloat
    let isFlyover: Bool

    static func == (lhs: PlaybackMapOverlay, rhs: PlaybackMapOverlay) -> Bool {
        lhs.tripId == rhs.tripId
            && lhs.tripColorHex == rhs.tripColorHex
            && lhs.plannedRoute == rhs.plannedRoute
            && lhs.drawnRoute == rhs.drawnRoute
            && lhs.activeTip == rhs.activeTip
            && lhs.activeMode == rhs.activeMode
            && lhs.activeHeading == rhs.activeHeading
            && lhs.stopDots == rhs.stopDots
            && lhs.activeStopLabel?.coordinate == rhs.activeStopLabel?.coordinate
            && lhs.activeStopLabel?.text == rhs.activeStopLabel?.text
            && lhs.cameraCommand == rhs.cameraCommand
            && lhs.cameraCommandRevision == rhs.cameraCommandRevision
            && lhs.slideChangeRevision == rhs.slideChangeRevision
            && lhs.bottomInsetHint == rhs.bottomInsetHint
            && lhs.isFlyover == rhs.isFlyover
    }
}

// MARK: - Trip Playback Engine

/// Full-featured native Trip Playback choreography engine aligned with OurTrips Web (`trip-map/player`):
/// - Slide timeline: Intro -> Day Opener -> Stops (with multi-photo auto-stepping) -> Summary
/// - Real-time Mercator-measured route drawing with moving transport icon & interpolated clock
/// - Smooth camera overview / follow / 3D Flyover choreography
/// - Interactive progress bar scrubbing, photo swiping, next-stop image preloading, and Story Stage mode
@Observable
@MainActor
final class TripPlaybackEngine {
    // Supported playback speeds matching Web (`SPEEDS = [1, 1.5, 2]`)
    static let speeds: [Double] = [1.0, 1.5, 2.0]

    private static let speedKey = "ourtrips.playback.speed.v1"
    private static let flyoverKey = "ourtrips.playback.flyover.v1"

    // Timing constants aligned with Web `slides.ts` & `route-drawer.ts`
    private static let introDuration: Double = 3.0
    private static let dayBaseDuration: Double = 1.6
    private static let dayCharDuration: Double = 0.03
    private static let dayMaxDuration: Double = 2.8
    private static let stopMinDuration: Double = 3.0
    private static let photoSlotDuration: Double = 1.5
    private static let characterDuration: Double = 0.12
    private static let shortLegDuration: Double = 1.4
    private static let longLegDuration: Double = 2.4
    private static let longLegKm: Double = 400.0

    // Loaded trip & plan
    private(set) var trip: TripDTO?
    private(set) var isOrganization: Bool = false
    private(set) var spaceName: String = "OurTrips"
    private(set) var tripColorHex: String = "#3b82f6"
    private(set) var stops: [PlaybackStop] = []
    private(set) var legs: [PlaybackLeg] = []
    private(set) var slides: [PlaybackSlide] = []
    private(set) var covers: [MediaDTO] = []
    private(set) var drivingHours: Double = 0
    private(set) var uniquePlaceCount: Int = 0

    // Playback state
    private(set) var slideIndex: Int = 0
    private(set) var slideElapsed: Double = 0
    private(set) var slideDuration: Double? = nil
    private(set) var photoIndex: Int = 0
    private(set) var isPlaying: Bool = false
    private(set) var isPresentingStage: Bool = false
    var isCardCollapsed: Bool = false

    // Preferences
    private(set) var speed: Double = 1.0
    private(set) var isFlyover: Bool = false

    // Route drawing state (expressed along stops 0..stops.count-1)
    private(set) var drawnStopIndex: Int = 0
    private var activeLegFrom: Int? = nil
    private var activeLegTo: Int? = nil
    private var activeLegFraction: Double = 0
    private var arrivalDelay: Double = 0
    private var arrivalLegFrom: Int? = nil
    private var driveElapsed: Double = 0
    private var lastCameraFollowEmitTime: Date = .distantPast
    private var cameraCommandRevision: Int = 0
    private var slideChangeRevision: Int = 0
    private(set) var mapOverlay: PlaybackMapOverlay? = nil

    // Runtime helpers
    private var tickTask: Task<Void, Never>?
    private var lastTickDate: Date?
    private var preloadedPaths = Set<String>()
    private var wasPlayingBeforeLightbox = false
    private var plannedRoutePoints: [GeoPoint] = []
    private var stopBaseDrawnRoutes: [[GeoPoint]] = []

    init() {
        let savedSpeed = UserDefaults.standard.double(forKey: Self.speedKey)
        if Self.speeds.contains(savedSpeed) {
            self.speed = savedSpeed
        }
        self.isFlyover = UserDefaults.standard.bool(forKey: Self.flyoverKey)
    }

    var isActive: Bool {
        trip != nil && !slides.isEmpty
    }

    var currentSlide: PlaybackSlide? {
        guard slides.indices.contains(slideIndex) else { return nil }
        return slides[slideIndex]
    }

    var currentStop: PlaybackStop? {
        guard case .stop(let idx) = currentSlide, stops.indices.contains(idx) else { return nil }
        return stops[idx]
    }

    var currentClock: PlaybackClock? {
        guard !stops.isEmpty else { return nil }
        if let from = activeLegFrom, let to = activeLegTo,
           stops.indices.contains(from), stops.indices.contains(to) {
            return interpolatedClock(from: stops[from], to: stops[to], fraction: activeLegFraction)
        }
        switch currentSlide {
        case .intro:
            let first = stops[0]
            return PlaybackClock(day: first.day, dateKey: first.dateKey, time: first.time)
        case .day(let day, let dateKey, _, let firstStopIdx):
            let time = stops.indices.contains(firstStopIdx) ? stops[firstStopIdx].time : nil
            return PlaybackClock(day: day, dateKey: dateKey, time: time)
        case .stop(let idx):
            if stops.indices.contains(idx) {
                let s = stops[idx]
                return PlaybackClock(day: s.day, dateKey: s.dateKey, time: s.time)
            }
        case .summary:
            if let last = stops.last {
                return PlaybackClock(day: last.day, dateKey: last.dateKey, time: last.time)
            }
        case nil:
            break
        }
        let clamped = max(0, min(drawnStopIndex, stops.count - 1))
        let s = stops[clamped]
        return PlaybackClock(day: s.day, dateKey: s.dateKey, time: s.time)
    }

    var speedLabel: String {
        if abs(speed - speed.rounded()) < 0.01 {
            return "\(Int(speed.rounded()))×"
        }
        return String(format: "%.1f×", speed)
    }

    var summaryStats: [(value: String, label: String)] {
        guard let trip else { return [] }
        var list: [(String, String)] = [
            (trip.dayCount.formatted(), String(localized: "天")),
            (stops.count.formatted(), String(localized: "条记录")),
            (max(uniquePlaceCount, trip.placeIds.count).formatted(), String(localized: "个地点")),
            (trip.photoCount.formatted(), String(localized: "张照片")),
        ]
        if trip.drivingKm > 0 {
            list.append((Int(trip.drivingKm.rounded()).formatted(), String(localized: "公里自驾")))
            if drivingHours >= 0.1 {
                let hrText = abs(drivingHours - drivingHours.rounded()) < 0.05
                    ? "\(Int(drivingHours.rounded()))"
                    : String(format: "%.1f", drivingHours)
                list.append((hrText, String(localized: "小时车程")))
            }
        } else if trip.totalKm > 0 {
            list.append((Int(trip.totalKm.rounded()).formatted(), String(localized: "公里总里程")))
        }
        return list
    }

    // MARK: - Lifecycle

    func load(
        trip: TripDTO,
        snapshot: SpaceSnapshotDTO,
        availableYears: [Int],
        startIndex: Int = 0,
        startMomentId: String? = nil
    ) {
        stop()

        let placesById = Dictionary(uniqueKeysWithValues: snapshot.places.map { ($0.id, $0) })
        let idSet = Set(trip.momentIds)
        let allTripMoments = snapshot.moments
            .filter { idSet.contains($0.id) }
            .sorted { $0.occurredAt < $1.occurredAt }

        let geoMoments = allTripMoments.filter { m in
            guard let pid = m.placeId else { return false }
            return placesById[pid] != nil
        }
        let effectiveMoments = geoMoments.isEmpty ? allTripMoments : geoMoments
        guard !effectiveMoments.isEmpty else { return }

        self.trip = trip
        self.isOrganization = snapshot.space.isOrganization
        self.spaceName = snapshot.space.name
        self.tripColorHex = OTTheme.tripColorHex(for: trip, allYears: availableYears)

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
        self.stops = builtStops
        self.uniquePlaceCount = Set(builtStops.compactMap { $0.place?.id }).count

        // Build consecutive legs between stops using cached TripDTO.segments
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
                builtLegs.append(PlaybackLeg(
                    fromStopIndex: idx - 1,
                    toStopIndex: idx,
                    mode: .car,
                    line: .empty,
                    distanceKm: 0,
                    headingDegrees: 0
                ))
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
                let measured = PlaybackMeasuredLine(coordinates: coords)
                builtLegs.append(PlaybackLeg(
                    fromStopIndex: idx - 1,
                    toStopIndex: idx,
                    mode: seg.mode,
                    line: measured,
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
                let measured = PlaybackMeasuredLine(coordinates: coords)
                builtLegs.append(PlaybackLeg(
                    fromStopIndex: idx - 1,
                    toStopIndex: idx,
                    mode: mode,
                    line: measured,
                    distanceKm: dist,
                    headingDegrees: GeoMath.bearingDegrees(from: fromCoord, to: toCoord)
                ))
                if mode == .car {
                    totalDrivingSec += (dist / 75.0) * 3600.0
                }
            }
        }
        self.legs = builtLegs
        self.drivingHours = (totalDrivingSec / 3600.0 * 10.0).rounded() / 10.0

        // Precompute full planned route & cumulative drawn routes per stop index
        self.stopBaseDrawnRoutes = Self.buildStopBaseRoutes(stops: builtStops, legs: builtLegs)
        self.plannedRoutePoints = stopBaseDrawnRoutes.last ?? builtStops.compactMap { $0.coordinate.map(GeoPoint.init) }

        // Build slides: Intro -> Day Opener (each new day) -> Stops -> Summary
        self.slides = Self.buildSlides(stops: builtStops)
        self.covers = Self.pickCovers(stops: builtStops, limit: 6)

        // Resolve initial slide
        var initialSlide = 0
        if let startMomentId,
           let stopIdx = builtStops.firstIndex(where: { $0.id == startMomentId }),
           let matchSlide = slides.firstIndex(where: {
               if case .stop(let idx) = $0 { return idx == stopIdx }
               return false
           }) {
            initialSlide = matchSlide
        } else if startIndex > 0,
                  let matchSlide = slides.firstIndex(where: {
                      if case .stop(let idx) = $0 { return idx == min(startIndex, builtStops.count - 1) }
                      return false
                  }) {
            initialSlide = matchSlide
        }

        self.isPresentingStage = false
        self.isCardCollapsed = false
        self.preloadedPaths.removeAll()
        self.jumpToSlide(initialSlide, play: true, animateArrival: false)
    }

    func stop() {
        tickTask?.cancel()
        tickTask = nil
        lastTickDate = nil
        if isPresentingStage {
            UIApplication.shared.isIdleTimerDisabled = false
        }
        isPresentingStage = false
        isPlaying = false
        trip = nil
        stops = []
        legs = []
        slides = []
        covers = []
        mapOverlay = nil
        plannedRoutePoints = []
        stopBaseDrawnRoutes = []
        preloadedPaths.removeAll()
    }

    // MARK: - Transport & Controls

    func togglePlayPause() {
        guard isActive else { return }
        if !isPlaying && slideIndex >= slides.count - 1 {
            replay()
            return
        }
        isPlaying.toggle()
        if isPlaying {
            startTickLoopIfNeeded()
        } else {
            stopTickLoop()
        }
    }

    func replay() {
        guard isActive else { return }
        let startIdx = isPresentingStage ? resolveSlideIndex(from: 0, requested: 0) : 0
        jumpToSlide(startIdx, play: true, animateArrival: false)
    }

    func nextSlide() {
        guard isActive else { return }
        let target = slideIndex + 1
        guard target < slides.count else { return }
        jumpToSlide(target, play: isPlaying, animateArrival: true)
    }

    func previousSlide() {
        guard isActive else { return }
        let target = slideIndex - 1
        guard target >= 0 else { return }
        jumpToSlide(target, play: isPlaying, animateArrival: false)
    }

    func stepDay(_ direction: Int) {
        guard isActive else { return }
        let openers: [Int] = slides.indices.filter { idx in
            if isPresentingStage {
                return !slides[idx].isDayOpener && idx > 0 && slides[idx - 1].isDayOpener
            }
            return slides[idx].isDayOpener
        }
        let target: Int
        if direction > 0 {
            target = openers.first(where: { $0 > slideIndex }) ?? (slides.count - 1)
        } else {
            target = openers.last(where: { $0 < slideIndex }) ?? 0
        }
        jumpToSlide(target, play: isPlaying, animateArrival: false)
    }

    func cycleSpeed() {
        let idx = Self.speeds.firstIndex(of: speed) ?? 0
        speed = Self.speeds[(idx + 1) % Self.speeds.count]
        UserDefaults.standard.set(speed, forKey: Self.speedKey)
    }

    func toggleFlyover() {
        isFlyover.toggle()
        UserDefaults.standard.set(isFlyover, forKey: Self.flyoverKey)
        slideChangeRevision += 1
        emitMapOverlay(cameraRefresh: true, snap: false)
    }

    func syncFlyoverFromDefaults() {
        let saved = UserDefaults.standard.bool(forKey: Self.flyoverKey)
        guard saved != isFlyover else { return }
        isFlyover = saved
        if isActive {
            slideChangeRevision += 1
            emitMapOverlay(cameraRefresh: true, snap: false)
        }
    }

    func toggleStagePresentation() {
        setStagePresentation(!isPresentingStage)
    }

    func setStagePresentation(_ presenting: Bool) {
        guard isActive, isPresentingStage != presenting else { return }
        isPresentingStage = presenting
        UIApplication.shared.isIdleTimerDisabled = presenting
        if presenting {
            isCardCollapsed = false
            // If currently on a day opener, advance cleanly onto the day's first stop
            if slides[slideIndex].isDayOpener {
                let resolved = resolveSlideIndex(from: slideIndex, requested: slideIndex + 1)
                jumpToSlide(resolved, play: isPlaying, animateArrival: false)
                return
            }
        }
        slideChangeRevision += 1
        emitMapOverlay(cameraRefresh: true, snap: false)
    }

    func setCardCollapsed(_ collapsed: Bool) {
        guard isCardCollapsed != collapsed else { return }
        isCardCollapsed = collapsed
        slideChangeRevision += 1
        emitMapOverlay(cameraRefresh: true, snap: false)
    }

    func pauseForLightbox() {
        wasPlayingBeforeLightbox = isPlaying
        if isPlaying {
            isPlaying = false
            stopTickLoop()
        }
    }

    func resumeAfterLightboxIfNeeded() {
        if wasPlayingBeforeLightbox {
            wasPlayingBeforeLightbox = false
            if isActive && slideIndex < slides.count - 1 {
                isPlaying = true
                startTickLoopIfNeeded()
            }
        }
    }

    // MARK: - Photo Selection & Swiping

    func selectPhoto(index nextPhoto: Int) {
        guard let stop = currentStop, stop.images.indices.contains(nextPhoto) else { return }
        photoIndex = nextPhoto
        if let totalDur = slideDuration {
            let contentDur = max(0.1, totalDur - arrivalDelay)
            let share = Double(nextPhoto) / Double(max(1, stop.images.count))
            slideElapsed = arrivalDelay + contentDur * share
        }
    }

    func stepPhoto(direction: Int) {
        guard let stop = currentStop else {
            if direction > 0 { nextSlide() } else { previousSlide() }
            return
        }
        let next = photoIndex + direction
        if stop.images.indices.contains(next) {
            selectPhoto(index: next)
        } else if direction > 0 {
            nextSlide()
        } else {
            let oldIndex = slideIndex
            previousSlide()
            if slideIndex != oldIndex, let prevStop = currentStop, prevStop.images.count > 1 {
                selectPhoto(index: prevStop.images.count - 1)
            }
        }
    }

    // MARK: - Progress Bar Helpers

    func progressAmount(for index: Int) -> Double {
        if index < slideIndex { return 1.0 }
        if index > slideIndex { return 0.0 }
        guard let dur = slideDuration, dur > 0 else { return 1.0 }
        return max(0, min(1, slideElapsed / dur))
    }

    func label(for slide: PlaybackSlide) -> String {
        switch slide {
        case .intro:
            return String(localized: "开头")
        case .day(let day, let dateKey, _, _):
            return "\(String(localized: "第 \(day) 天")) · \(GeoMath.formatDateZh(dateKey))"
        case .stop(let idx):
            guard stops.indices.contains(idx) else { return "" }
            let s = stops[idx]
            return "\(String(localized: "第 \(s.day) 天")) · \(s.shortPlaceName)"
        case .summary:
            return String(localized: "旅程回顾")
        }
    }

    // MARK: - Core Slide Navigation

    func jumpToSlide(_ requested: Int, play: Bool? = nil, animateArrival: Bool = false) {
        guard !slides.isEmpty else { return }
        let clampedReq = max(0, min(requested, slides.count - 1))
        let targetIndex = resolveSlideIndex(from: slideIndex, requested: clampedReq)
        let slide = slides[targetIndex]

        if let play {
            isPlaying = play
        }

        let previousDrawnStop = drawnStopIndex
        slideIndex = targetIndex
        slideElapsed = 0
        driveElapsed = 0
        photoIndex = 0
        arrivalDelay = 0
        arrivalLegFrom = nil
        activeLegFrom = nil
        activeLegTo = nil
        activeLegFraction = 0

        switch slide {
        case .intro:
            drawnStopIndex = 0
            slideDuration = Self.introDuration

        case .day(_, _, let placeNames, let firstStopIdx):
            drawnStopIndex = max(0, firstStopIdx - 1)
            let charCount = placeNames.reduce(0) { $0 + $1.count }
            slideDuration = min(Self.dayBaseDuration + Double(charCount) * Self.dayCharDuration, Self.dayMaxDuration)

        case .stop(let stopIdx):
            let stop = stops[stopIdx]
            let baseDur = Self.baseStopDuration(for: stop)
            let canAnimateLeg = animateArrival
                && stopIdx > 0
                && previousDrawnStop < stopIdx
                && legs.indices.contains(stopIdx - 1)
                && !legs[stopIdx - 1].isZeroLength

            if canAnimateLeg {
                let leg = legs[stopIdx - 1]
                let legDur = Self.legDuration(distanceKm: leg.distanceKm)
                arrivalDelay = legDur
                arrivalLegFrom = stopIdx - 1
                drawnStopIndex = stopIdx - 1
                activeLegFrom = stopIdx - 1
                activeLegTo = stopIdx
                activeLegFraction = 0
                slideDuration = baseDur + legDur
            } else {
                drawnStopIndex = stopIdx
                slideDuration = baseDur
            }

        case .summary:
            drawnStopIndex = max(0, stops.count - 1)
            slideDuration = nil
            isPlaying = false
        }

        preloadNextStopMedia()
        slideChangeRevision += 1
        emitMapOverlay(cameraRefresh: true, snap: false)

        if isPlaying && slideDuration != nil {
            startTickLoopIfNeeded()
        } else {
            stopTickLoop()
        }
    }

    private func resolveSlideIndex(from current: Int, requested: Int) -> Int {
        guard isPresentingStage else { return requested }
        var idx = requested
        let dir = requested < current ? -1 : 1
        while slides.indices.contains(idx) && slides[idx].isDayOpener {
            let next = idx + dir
            if !slides.indices.contains(next) { break }
            idx = next
        }
        return idx
    }

    // MARK: - Animation Tick Loop (~30 fps)

    private func startTickLoopIfNeeded() {
        guard tickTask == nil else { return }
        lastTickDate = Date()
        tickTask = Task { [weak self] in
            while !Task.isCancelled {
                try? await Task.sleep(for: .milliseconds(33))
                guard !Task.isCancelled else { break }
                guard let self, self.isPlaying, self.isActive else { break }
                self.tick()
            }
        }
    }

    private func stopTickLoop() {
        tickTask?.cancel()
        tickTask = nil
        lastTickDate = nil
    }

    private func tick() {
        let now = Date()
        let rawDt = lastTickDate.map { now.timeIntervalSince($0) } ?? 0.033
        lastTickDate = now
        let dt = min(max(rawDt, 0.001), 0.08) * speed

        guard let slide = currentSlide, let duration = slideDuration else {
            isPlaying = false
            stopTickLoop()
            return
        }

        slideElapsed += dt
        driveElapsed += dt

        var shouldUpdateOverlay = false
        var shouldFollowCamera = false

        if case .stop(let stopIdx) = slide {
            // Phase 1: Arrival leg animation (driving from previous stop into this stop)
            if arrivalDelay > 0, let fromIdx = arrivalLegFrom {
                let rawT = min(1.0, driveElapsed / max(arrivalDelay, 0.001))
                let eased = Self.easeInOut(rawT)
                if rawT >= 1.0 {
                    drawnStopIndex = stopIdx
                    arrivalLegFrom = nil
                    activeLegFrom = nil
                    activeLegTo = nil
                    activeLegFraction = 0
                } else {
                    activeLegFrom = fromIdx
                    activeLegTo = stopIdx
                    activeLegFraction = eased
                }
                shouldUpdateOverlay = true
                shouldFollowCamera = true
            } else if stopIdx + 1 < stops.count,
                      legs.indices.contains(stopIdx),
                      !legs[stopIdx].isZeroLength {
                // Phase 2: Gentle onward drive toward the next stop during the stop's remaining hold
                let onwardWindow = max(0.4, duration - arrivalDelay)
                let onwardElapsed = max(0, driveElapsed - arrivalDelay)
                let rawT = min(1.0, onwardElapsed / onwardWindow)
                if rawT >= 1.0 {
                    drawnStopIndex = stopIdx + 1
                    activeLegFrom = nil
                    activeLegTo = nil
                    activeLegFraction = 0
                } else {
                    drawnStopIndex = stopIdx
                    activeLegFrom = stopIdx
                    activeLegTo = stopIdx + 1
                    activeLegFraction = Self.easeInOut(rawT)
                }
                shouldUpdateOverlay = true
                shouldFollowCamera = true
            }

            // Sync multi-photo index smoothly after arrival delay
            let stop = stops[stopIdx]
            if stop.images.count > 1 {
                let contentDur = max(0.1, duration - arrivalDelay)
                let share = max(0, min(0.9999, (slideElapsed - arrivalDelay) / contentDur))
                let nextPhotoIdx = min(stop.images.count - 1, Int(share * Double(stop.images.count)))
                if nextPhotoIdx != photoIndex {
                    photoIndex = nextPhotoIdx
                }
            }
        }

        if slideElapsed >= duration {
            if slideIndex + 1 < slides.count {
                jumpToSlide(slideIndex + 1, play: true, animateArrival: true)
            } else {
                isPlaying = false
                stopTickLoop()
            }
            return
        }

        if shouldUpdateOverlay {
            let throttleCamera = now.timeIntervalSince(lastCameraFollowEmitTime) >= 0.22
            if shouldFollowCamera && throttleCamera {
                lastCameraFollowEmitTime = now
            }
            emitMapOverlay(cameraRefresh: shouldFollowCamera && throttleCamera, snap: false)
        }
    }

    // MARK: - Map Overlay & Camera Command Synthesis

    private func emitMapOverlay(cameraRefresh: Bool, snap: Bool) {
        guard let trip else {
            mapOverlay = nil
            return
        }

        // Build drawn polyline up to current tip
        let baseIdx = max(0, min(drawnStopIndex, max(0, stopBaseDrawnRoutes.count - 1)))
        var drawn = stopBaseDrawnRoutes.isEmpty ? [] : stopBaseDrawnRoutes[baseIdx]

        var tipCoord: CLLocationCoordinate2D? = nil
        var activeMode: RouteMode = .car
        var activeHeading: Double = 0

        if let from = activeLegFrom, let to = activeLegTo,
           legs.indices.contains(from), to == from + 1 {
            let leg = legs[from]
            activeMode = leg.mode
            if let walked = leg.line.walk(fraction: activeLegFraction) {
                let extra = walked.passed.map(GeoPoint.init)
                if drawn.isEmpty {
                    drawn = extra
                } else {
                    drawn.append(contentsOf: extra.dropFirst())
                }
                tipCoord = walked.tip
                activeHeading = leg.headingDegrees
            }
        } else if stops.indices.contains(baseIdx) {
            tipCoord = stops[baseIdx].coordinate
            if legs.indices.contains(baseIdx) {
                activeMode = legs[baseIdx].mode
                activeHeading = legs[baseIdx].headingDegrees
            } else if baseIdx > 0, legs.indices.contains(baseIdx - 1) {
                activeMode = legs[baseIdx - 1].mode
                activeHeading = legs[baseIdx - 1].headingDegrees
            }
        }

        // Build stop dots (deduplicated by place coordinate while preserving highest priority state)
        let activeStopIdx: Int? = if case .stop(let idx) = currentSlide { idx } else { nil }
        var dots: [PlaybackStopDot] = []
        var seenDotIndexByPlace: [String: Int] = [:]

        for stop in stops {
            guard let coord = stop.coordinate else { continue }
            let placeKey = stop.place?.id ?? stop.id
            let state: PlaybackStopDotState
            if stop.stopIndex == activeStopIdx && activeLegFrom == nil {
                state = .current
            } else if stop.stopIndex <= drawnStopIndex {
                state = .visited
            } else {
                state = .upcoming
            }

            if let existingIdx = seenDotIndexByPlace[placeKey] {
                let prev = dots[existingIdx].state
                let merged: PlaybackStopDotState
                if prev == .current || state == .current {
                    merged = .current
                } else if prev == .visited || state == .visited {
                    merged = .visited
                } else {
                    merged = .upcoming
                }
                dots[existingIdx] = PlaybackStopDot(
                    id: placeKey,
                    coordinate: GeoPoint(coord),
                    name: stop.shortPlaceName,
                    state: merged
                )
            } else {
                seenDotIndexByPlace[placeKey] = dots.count
                dots.append(PlaybackStopDot(
                    id: placeKey,
                    coordinate: GeoPoint(coord),
                    name: stop.shortPlaceName,
                    state: state
                ))
            }
        }

        // Active stop floating map label
        var stopLabel: (coordinate: GeoPoint, text: String)? = nil
        if let activeStop = currentStop, let coord = activeStop.coordinate {
            stopLabel = (GeoPoint(coord), activeStop.shortPlaceName)
        }

        // Compute camera command
        let command = buildCameraCommand(tip: tipCoord, heading: activeHeading, snap: snap)
        if cameraRefresh {
            cameraCommandRevision += 1
        }

        // Bottom inset hint so the map keeps active route/stop cleanly above the bottom card
        let bottomInset: CGFloat
        if isPresentingStage {
            bottomInset = (currentSlide == .intro || currentSlide == .summary) ? 80 : 430
        } else if isCardCollapsed {
            bottomInset = 110
        } else {
            switch currentSlide {
            case .stop(let idx) where stops.indices.contains(idx) && !stops[idx].images.isEmpty:
                bottomInset = 365
            case .summary:
                bottomInset = 330
            case .intro:
                bottomInset = 285
            default:
                bottomInset = 235
            }
        }

        // Show vehicle head only while moving along a leg or on a stop/day when multi-place route exists
        let showTip: GeoPoint? = if case .intro = currentSlide {
            nil
        } else if case .summary = currentSlide {
            nil
        } else if let tipCoord {
            GeoPoint(tipCoord)
        } else {
            nil
        }

        mapOverlay = PlaybackMapOverlay(
            tripId: trip.id,
            tripColorHex: tripColorHex,
            plannedRoute: plannedRoutePoints,
            drawnRoute: drawn,
            activeTip: showTip,
            activeMode: activeMode,
            activeHeading: activeHeading,
            stopDots: dots,
            activeStopLabel: stopLabel,
            cameraCommand: command,
            cameraCommandRevision: cameraCommandRevision,
            slideChangeRevision: slideChangeRevision,
            bottomInsetHint: bottomInset,
            isFlyover: isFlyover
        )
    }

    private func buildCameraCommand(tip: CLLocationCoordinate2D?, heading: Double, snap: Bool) -> PlaybackCameraCommand {
        let allPoints = plannedRoutePoints.isEmpty
            ? fallbackRoutePoints()
            : plannedRoutePoints
        let tipPoint: GeoPoint? = if let tip { GeoPoint(tip) } else { nil }

        switch currentSlide {
        case .intro, .summary, nil:
            return .overview(points: allPoints)

        case .day(_, _, _, let firstStopIdx):
            let stretch = stretchPoints(forStop: firstStopIdx, preferIncoming: false)
            let focus = tipPoint
                ?? stretch.first
                ?? allPoints.first
                ?? GeoPoint(latitude: 35.0, longitude: 105.0)
            return .follow(tip: focus, stretch: stretch, heading: heading, flyover: isFlyover, snap: snap)

        case .stop(let stopIdx):
            let preferIncoming = arrivalLegFrom != nil
            let stretch = stretchPoints(forStop: stopIdx, preferIncoming: preferIncoming)
            let stopPoint = stopGeoPoint(at: stopIdx)
            let focus = tipPoint
                ?? stopPoint
                ?? allPoints.first
                ?? GeoPoint(latitude: 35.0, longitude: 105.0)
            return .follow(tip: focus, stretch: stretch, heading: heading, flyover: isFlyover, snap: snap)
        }
    }

    @inline(never)
    private func fallbackRoutePoints() -> [GeoPoint] {
        var points: [GeoPoint] = []
        points.reserveCapacity(stops.count)
        for stop in stops {
            if let place = stop.place {
                points.append(GeoPoint(latitude: place.latitude, longitude: place.longitude))
            }
        }
        return points
    }

    @inline(never)
    private func stopGeoPoint(at index: Int) -> GeoPoint? {
        guard stops.indices.contains(index), let place = stops[index].place else { return nil }
        return GeoPoint(latitude: place.latitude, longitude: place.longitude)
    }

    private func stretchPoints(forStop stopIdx: Int, preferIncoming: Bool) -> [GeoPoint] {
        if preferIncoming && stopIdx > 0 && legs.indices.contains(stopIdx - 1) && !legs[stopIdx - 1].isZeroLength {
            return legs[stopIdx - 1].line.coordinates.map(GeoPoint.init)
        }
        if legs.indices.contains(stopIdx) && !legs[stopIdx].isZeroLength {
            return legs[stopIdx].line.coordinates.map(GeoPoint.init)
        }
        if stopIdx > 0 && legs.indices.contains(stopIdx - 1) && !legs[stopIdx - 1].isZeroLength {
            return legs[stopIdx - 1].line.coordinates.map(GeoPoint.init)
        }
        if let point = stopGeoPoint(at: stopIdx) {
            return [point]
        }
        return plannedRoutePoints
    }

    // MARK: - Media Preloading

    private func preloadNextStopMedia() {
        let upcomingStop = slides.dropFirst(slideIndex + 1).first { slide in
            if case .stop = slide { return true }
            return false
        }
        guard case .stop(let nextIdx) = upcomingStop, stops.indices.contains(nextIdx) else { return }
        let mediaToLoad = stops[nextIdx].images
        for item in mediaToLoad {
            let paths = [item.url, item.thumbUrl].filter { !$0.isEmpty && !preloadedPaths.contains($0) }
            for path in paths {
                preloadedPaths.insert(path)
                Task.detached(priority: .utility) {
                    _ = await AuthenticatedImageLoader.shared.load(path: path, mimeTypeHint: item.mimeType)
                }
            }
        }
    }

    // MARK: - Pure Static Helpers (Aligned with Web `slides.ts` & `route.ts`)

    private static func buildSlides(stops: [PlaybackStop]) -> [PlaybackSlide] {
        var result: [PlaybackSlide] = [.intro]
        var lastDay: Int? = nil

        for stop in stops {
            if lastDay != stop.day {
                let dayStops = stops.filter { $0.day == stop.day }
                var uniqueNames: [String] = []
                for s in dayStops {
                    let name = s.shortPlaceName
                    if !uniqueNames.contains(name) {
                        uniqueNames.append(name)
                    }
                }
                result.append(.day(
                    day: stop.day,
                    dateKey: stop.dateKey,
                    placeNames: uniqueNames,
                    firstStopIndex: stop.stopIndex
                ))
                lastDay = stop.day
            }
            result.append(.stop(stopIndex: stop.stopIndex))
        }

        result.append(.summary)
        return result
    }

    private static func pickCovers(stops: [PlaybackStop], limit: Int) -> [MediaDTO] {
        var seenDays = Set<Int>()
        var seenIds = Set<String>()
        var picks: [MediaDTO] = []

        // First pass: one representative photo per day
        for stop in stops {
            if !seenDays.contains(stop.day), let first = stop.images.first {
                seenDays.insert(stop.day)
                if seenIds.insert(first.id).inserted {
                    picks.append(first)
                }
            }
            if picks.count >= limit { return picks }
        }
        // Second pass: remaining stops' first photos
        for stop in stops {
            if let first = stop.images.first, seenIds.insert(first.id).inserted {
                picks.append(first)
            }
            if picks.count >= limit { return picks }
        }
        // Third pass: additional photos from stops
        for stop in stops {
            for img in stop.images where seenIds.insert(img.id).inserted {
                picks.append(img)
                if picks.count >= limit { return picks }
            }
        }
        return picks
    }

    private static func buildStopBaseRoutes(stops: [PlaybackStop], legs: [PlaybackLeg]) -> [[GeoPoint]] {
        guard !stops.isEmpty else { return [] }
        var result: [[GeoPoint]] = []
        result.reserveCapacity(stops.count)
        var cumulative: [GeoPoint] = []
        if let first = stops[0].coordinate {
            cumulative.append(GeoPoint(first))
        }
        result.append(cumulative)

        for idx in 1..<stops.count {
            if legs.indices.contains(idx - 1) {
                let legCoords = legs[idx - 1].line.coordinates.map(GeoPoint.init)
                if !legCoords.isEmpty {
                    if cumulative.isEmpty {
                        cumulative.append(contentsOf: legCoords)
                    } else {
                        cumulative.append(contentsOf: legCoords.dropFirst())
                    }
                }
            }
            if let coord = stops[idx].coordinate {
                let pt = GeoPoint(coord)
                if cumulative.last != pt {
                    cumulative.append(pt)
                }
            }
            result.append(cumulative)
        }
        return result
    }

    private static func baseStopDuration(for stop: PlaybackStop) -> Double {
        let photoDur = Double(stop.images.count) * photoSlotDuration
        let textDur = Double(stop.moment.text.count) * characterDuration
        return max(stopMinDuration, max(photoDur, textDur))
    }

    private static func legDuration(distanceKm: Double) -> Double {
        let ratio = min(max(distanceKm / longLegKm, 0), 1)
        return shortLegDuration + (longLegDuration - shortLegDuration) * sqrt(ratio)
    }

    private static func easeInOut(_ t: Double) -> Double {
        let clamped = max(0, min(1, t))
        return (1.0 - cos(.pi * clamped)) / 2.0
    }

    /// Interpolates day & `HH:mm` clock along a leg (matches Web `getClock`).
    private func interpolatedClock(from: PlaybackStop, to: PlaybackStop, fraction: Double) -> PlaybackClock {
        if fraction >= 1.0 {
            return PlaybackClock(day: to.day, dateKey: to.dateKey, time: to.time)
        }
        let nights = to.day - from.day
        guard fraction > 0,
              nights >= 0, nights <= 1,
              let startMin = Self.parseMinutes(from.time),
              let endMin = Self.parseMinutes(to.time),
              endMin + nights * 1440 >= startMin else {
            return PlaybackClock(day: from.day, dateKey: from.dateKey, time: from.time)
        }
        let totalMin = Int(floor(Double(startMin) + Double(endMin + nights * 1440 - startMin) * fraction))
        let clockMin = totalMin % 1440
        let formatted = String(format: "%d:%02d", clockMin / 60, clockMin % 60)
        let target = totalMin >= 1440 ? to : from
        return PlaybackClock(day: target.day, dateKey: target.dateKey, time: formatted)
    }

    private static func parseMinutes(_ hm: String?) -> Int? {
        guard let hm else { return nil }
        let parts = hm.split(separator: ":").compactMap { Int($0) }
        guard parts.count == 2 else { return nil }
        return parts[0] * 60 + parts[1]
    }
}
