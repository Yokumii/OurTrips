import CoreLocation
import SwiftUI

enum MainTab: String, Hashable, CaseIterable {
    case map
    case trips
    case calendar
    case review
}

struct GeoPoint: Equatable, Hashable, Sendable {
    let latitude: Double
    let longitude: Double

    var coordinate: CLLocationCoordinate2D {
        CLLocationCoordinate2D(latitude: latitude, longitude: longitude)
    }

    init(latitude: Double, longitude: Double) {
        self.latitude = latitude
        self.longitude = longitude
    }

    init(_ coord: CLLocationCoordinate2D) {
        self.latitude = coord.latitude
        self.longitude = coord.longitude
    }
}

enum MapCameraTarget: Equatable, Sendable {
    case place(GeoPoint)
    case routeBounds([GeoPoint])
    case fitAll
    case userLocation(GeoPoint)
}

enum ReviewFocusTarget: Hashable, Sendable {
    case life
    case year(Int)
}

struct ReviewFocusRequest: Equatable, Sendable {
    let id = UUID()
    let target: ReviewFocusTarget
}

struct LightboxState: Identifiable, Hashable {
    let id = UUID()
    let media: [MediaDTO]
    let initialIndex: Int
}

struct MomentEditorContext: Identifiable {
    let id = UUID()
    let editingMoment: MomentDTO?
    let defaultPlaceId: String?
    let defaultTripId: String?
    let defaultDateKey: String?
}

struct TripEditorContext: Identifiable {
    let id = UUID()
    let editingTrip: TripDTO?
}

struct BillEditorContext: Identifiable {
    let id = UUID()
    let defaultTripId: String?
}

struct TripVideoExportContext: Identifiable, Hashable {
    let id = UUID()
    let tripId: String
}

enum SpaceSettingsTab: String, CaseIterable, Identifiable, Hashable, Sendable {
    case general
    case members
    case orgs

    var id: String { rawValue }

    var label: String {
        switch self {
        case .general: String(localized: "空间设置")
        case .members: String(localized: "成员与邀请")
        case .orgs: String(localized: "组织与账号")
        }
    }
}

enum MapDetailSelection: Identifiable, Hashable {
    case place(String)
    case trip(String)

    var id: String {
        switch self {
        case .place(let pid): "place::\(pid)"
        case .trip(let tid): "trip::\(tid)"
        }
    }
}

@Observable
@MainActor
final class AppState {
    let api: APIClient

    // Server & Auth
    var serverOrigin: String
    var isBooting = true
    var user: UserDTO?
    var spaces: [SpaceDTO] = []
    var allowRegistration = true
    var hasUsers = true
    var hasGlobalMapboxToken = false

    // Active Space & Snapshot (kept strictly synchronized via spaceSwitchGeneration)
    var activeSpaceSlug: String?
    var snapshot: SpaceSnapshotDTO?
    var snapshotLoadError: String? = nil
    var isRefreshingSnapshot = false
    var isSyncingRoutes = false
    var isSeedingDemo = false

    /// Increments on every space switch / logout / server switch so per-tab view state resets atomically.
    var spaceSessionRevision = 0
    private var spaceSwitchGeneration = 0
    private var refreshGeneration = 0
    private var isHandlingUnauthorized = false

    // Navigation & Map Controls
    var selectedTab: MainTab = .map
    var mapSelectedYear: Int? = nil
    var mapSettings: MapSettings = MapSettings.load() {
        didSet {
            if mapSettings != oldValue {
                mapSettings.save()
            }
        }
    }
    var mapSelection: MapDetailSelection? = nil
    var mapCameraTarget: MapCameraTarget? = nil
    var mapFocusRevision = 0
    var showingMapSettings = false

    // Trip Playback on Map
    var playingTripId: String? = nil
    var playbackStartIndex: Int = 0
    var playbackStartMomentId: String? = nil
    var playbackSessionRevision: Int = 0

    // Coordinate Picking Flow & Unified Moment Draft Lifecycle
    var isPickingCoordinate = false
    var activeMomentDraft: MomentDraftSession? = nil

    // Cross-Tab Deep Links
    var calendarFocusDateKey: String? = nil
    var reviewFocusRequest: ReviewFocusRequest? = nil

    // Global Modals & Feedback
    var momentEditorContext: MomentEditorContext? = nil
    var tripEditorContext: TripEditorContext? = nil
    var billEditorContext: BillEditorContext? = nil
    var videoExportContext: TripVideoExportContext? = nil
    var showingSpaceSettings = false
    var spaceSettingsInitialTab: SpaceSettingsTab = .general
    var lightbox: LightboxState? = nil
    var toastMessage: String? = nil
    var errorBanner: String? = nil

    // Incoming Deep Links & Invite Flow (Universal Links + `ourtrips://`)
    var pendingInvite: PendingInviteLink? = nil
    var incomingInviteSheet: PendingInviteLink? = nil
    private var deferredDeepLink: AppDeepLink? = nil

    init() {
        #if DEBUG
        if UITestSupport.isEnabled {
            let origin = UITestSupport.testOrigin
            let token = UITestSupport.startLoggedOut ? nil : UITestSupport.testToken
            self.serverOrigin = origin
            self.api = APIClient(origin: origin, bearerToken: token)
            return
        }
        #endif
        let origin = ServerConfig.currentOrigin
        let token = KeychainStore.loadToken(for: origin)
        self.serverOrigin = origin
        self.api = APIClient(origin: origin, bearerToken: token)
    }

    // MARK: - Derived Lookups

    /// True only when the currently loaded snapshot belongs to `activeSpaceSlug`.
    var isActiveSpaceReady: Bool {
        guard let slug = activeSpaceSlug, let snapshot else { return false }
        return snapshot.space.slug == slug
    }

    var currentSpace: SpaceDTO? {
        if let slug = activeSpaceSlug {
            if let snap = snapshot, snap.space.slug == slug {
                return snap.space
            }
            if let match = spaces.first(where: { $0.slug == slug }) {
                return match
            }
        }
        return snapshot?.space ?? spaces.first
    }

    var placesById: [String: PlaceDTO] {
        Dictionary(uniqueKeysWithValues: (snapshot?.places ?? []).map { ($0.id, $0) })
    }

    var momentsById: [String: MomentDTO] {
        Dictionary(uniqueKeysWithValues: (snapshot?.moments ?? []).map { ($0.id, $0) })
    }

    var tripsById: [String: TripDTO] {
        Dictionary(uniqueKeysWithValues: (snapshot?.trips ?? []).map { ($0.id, $0) })
    }

    var membersById: [String: SpaceMemberDTO] {
        Dictionary(uniqueKeysWithValues: (snapshot?.members ?? []).map { ($0.userId, $0) })
    }

    func memberEmail(for userId: String) -> String? {
        if let member = membersById[userId] {
            return member.email
        }
        if user?.id == userId {
            return user?.email
        }
        return nil
    }

    var availableYears: [Int] {
        guard let snapshot else { return [] }
        var set = Set<Int>()
        for m in snapshot.moments {
            if let y = Int(m.dateKey.prefix(4)) { set.insert(y) }
        }
        for t in snapshot.trips {
            if let y = Int(t.startDate.prefix(4)) { set.insert(y) }
        }
        return set.sorted(by: >)
    }

    // MARK: - Boot & Authentication

    private func installUnauthorizedHandlers() async {
        let handler: @Sendable () async -> Void = { [weak self] in
            await MainActor.run {
                guard let self else { return }
                Task { await self.handleUnauthorizedSession() }
            }
        }
        await api.setUnauthorizedHandler(handler)
        await AuthenticatedImageLoader.shared.setUnauthorizedHandler(handler)
    }

    func boot() async {
        CityRegionsStore.shared.ensureLoaded()
        await installUnauthorizedHandlers()

        isBooting = true
        errorBanner = nil

        let token: String?
        #if DEBUG
        if UITestSupport.isEnabled {
            await SnapshotCache.shared.clearAll()
            await AuthenticatedImageLoader.shared.clearAll()
            ServerConfig.setLastSpaceSlug(nil, origin: serverOrigin, userId: "u-aming")
            token = UITestSupport.startLoggedOut ? nil : UITestSupport.testToken
        } else {
            token = KeychainStore.loadToken(for: serverOrigin)
        }
        #else
        token = KeychainStore.loadToken(for: serverOrigin)
        #endif
        await api.configure(origin: serverOrigin, bearerToken: token)

        do {
            let me = try await api.me()
            self.allowRegistration = me.allowRegistration
            self.hasUsers = me.hasUsers
            self.hasGlobalMapboxToken = me.hasGlobalMapboxToken

            if let u = me.user {
                self.user = u
                self.spaces = me.spaces
                let preferred = ServerConfig.lastSpaceSlug(origin: serverOrigin, userId: u.id)
                let resolved = me.spaces.first(where: { $0.slug == preferred })?.slug ?? me.spaces.first?.slug
                if let resolved {
                    await activateSpace(slug: resolved, userId: u.id, token: token, forceReset: true)
                } else {
                    clearActiveSpaceState()
                }
            } else {
                // Stored token expired or invalid
                if token != nil {
                    KeychainStore.deleteToken(for: serverOrigin)
                    await api.setToken(nil)
                    await AuthenticatedImageLoader.shared.clearToken()
                }
                self.user = nil
                self.spaces = []
                clearActiveSpaceState()
            }
        } catch {
            self.errorBanner = error.localizedDescription
        }
        isBooting = false

        #if DEBUG
        if deferredDeepLink == nil, let testURL = UITestSupport.initialOpenURL {
            if let parsed = DeepLinkRouter.parse(testURL) {
                deferredDeepLink = parsed
            }
        }
        #endif

        if let link = deferredDeepLink {
            deferredDeepLink = nil
            await applyDeepLink(link)
        }
    }

    func switchServerOrigin(_ newOrigin: String) async {
        guard let normalized = ServerConfig.normalizeOrigin(newOrigin) else { return }
        abandonActiveMomentDraft()
        dismissAllModals()
        ServerConfig.currentOrigin = normalized
        serverOrigin = normalized
        user = nil
        spaces = []
        clearActiveSpaceState()
        await boot()
    }

    func completeAuthentication(
        user: UserDTO,
        spaces: [SpaceDTO],
        token: String?,
        preferredSlug: String? = nil
    ) async {
        await installUnauthorizedHandlers()
        if let token, !token.isEmpty {
            KeychainStore.saveToken(token, for: serverOrigin)
            await api.setToken(token)
        }
        self.user = user
        self.spaces = spaces
        self.errorBanner = nil
        self.pendingInvite = nil
        self.incomingInviteSheet = nil

        let savedSlug = ServerConfig.lastSpaceSlug(origin: serverOrigin, userId: user.id)
        let targetSlug = spaces.first(where: { $0.slug == preferredSlug })?.slug
            ?? spaces.first(where: { $0.slug == savedSlug })?.slug
            ?? spaces.first?.slug

        if let targetSlug {
            await activateSpace(
                slug: targetSlug,
                userId: user.id,
                token: token ?? KeychainStore.loadToken(for: serverOrigin),
                forceReset: true
            )
        } else {
            clearActiveSpaceState()
        }
    }

    func handleUnauthorizedSession() async {
        guard user != nil, !isHandlingUnauthorized else { return }
        isHandlingUnauthorized = true
        defer { isHandlingUnauthorized = false }
        showToast(String(localized: "登录状态已过期，请重新登录"))
        await logout(skipServerRequest: true)
    }

    func logout(skipServerRequest: Bool = false) async {
        let oldUser = user
        let oldOrigin = serverOrigin
        abandonActiveMomentDraft()
        dismissAllModals()
        if !skipServerRequest {
            await api.logout()
        }
        KeychainStore.deleteToken(for: oldOrigin)
        await api.setToken(nil)
        await AuthenticatedImageLoader.shared.clearToken()
        if let oldUser {
            await SnapshotCache.shared.clearUser(origin: oldOrigin, userId: oldUser.id)
            await AuthenticatedImageLoader.shared.clearNamespace(origin: oldOrigin, userId: oldUser.id)
        }
        user = nil
        spaces = []
        clearActiveSpaceState()
        selectedTab = .map
    }

    private func dismissAllModals() {
        isPickingCoordinate = false
        playingTripId = nil
        momentEditorContext = nil
        tripEditorContext = nil
        billEditorContext = nil
        videoExportContext = nil
        incomingInviteSheet = nil
        showingSpaceSettings = false
        showingMapSettings = false
        lightbox = nil
        mapSelection = nil
    }

    private func clearActiveSpaceState() {
        spaceSwitchGeneration += 1
        spaceSessionRevision += 1
        activeSpaceSlug = nil
        snapshot = nil
        snapshotLoadError = nil
        mapSelection = nil
        playingTripId = nil
        mapSelectedYear = nil
        mapCameraTarget = nil
        calendarFocusDateKey = nil
        reviewFocusRequest = nil
    }

    // MARK: - Space Switching & Snapshot Refresh

    func selectSpace(slug: String) async {
        guard let user else { return }
        if activeSpaceSlug == slug, snapshot?.space.slug == slug {
            await refreshSnapshot(slug: slug)
            return
        }
        #if DEBUG
        let token = UITestSupport.isEnabled ? UITestSupport.testToken : KeychainStore.loadToken(for: serverOrigin)
        #else
        let token = KeychainStore.loadToken(for: serverOrigin)
        #endif
        await activateSpace(slug: slug, userId: user.id, token: token, forceReset: true)
    }

    /// Atomically transitions active space & snapshot together so old space data can never
    /// be displayed or written under a newly selected space.
    private func activateSpace(slug: String, userId: String, token: String?, forceReset: Bool) async {
        abandonActiveMomentDraft()
        if forceReset {
            isPickingCoordinate = false
            playingTripId = nil
            momentEditorContext = nil
            tripEditorContext = nil
            billEditorContext = nil
            lightbox = nil
            mapSelection = nil
            mapSelectedYear = nil
            mapCameraTarget = nil
            calendarFocusDateKey = nil
            reviewFocusRequest = nil
            spaceSessionRevision += 1
        }

        spaceSwitchGeneration += 1
        let generation = spaceSwitchGeneration

        activeSpaceSlug = slug
        snapshot = nil
        snapshotLoadError = nil

        await AuthenticatedImageLoader.shared.configure(
            origin: serverOrigin,
            userId: userId,
            spaceSlug: slug,
            token: token
        )
        guard spaceSwitchGeneration == generation, activeSpaceSlug == slug else { return }

        // Instant render from disk cache only if it matches this exact transition generation
        if let cached = await SnapshotCache.shared.load(origin: serverOrigin, userId: userId, spaceSlug: slug) {
            guard spaceSwitchGeneration == generation, activeSpaceSlug == slug else { return }
            self.snapshot = cached
        }

        await refreshSnapshot(slug: slug, generation: generation)
    }

    func refreshSnapshot(slug: String? = nil, generation: Int? = nil) async {
        guard let targetSlug = slug ?? activeSpaceSlug, let user else { return }
        let expectedGen = generation ?? spaceSwitchGeneration
        refreshGeneration += 1
        let reqGen = refreshGeneration
        isRefreshingSnapshot = true
        defer {
            if refreshGeneration == reqGen {
                isRefreshingSnapshot = false
            }
        }

        do {
            let fresh = try await api.getSnapshot(slug: targetSlug)
            guard spaceSwitchGeneration == expectedGen, activeSpaceSlug == targetSlug else { return }
            self.snapshot = fresh
            self.snapshotLoadError = nil
            // Keep space metadata synced in the switcher list
            if let idx = spaces.firstIndex(where: { $0.slug == targetSlug }) {
                spaces[idx] = fresh.space
            }
            await SnapshotCache.shared.save(fresh, origin: serverOrigin, userId: user.id, spaceSlug: targetSlug)
            ServerConfig.setLastSpaceSlug(targetSlug, origin: serverOrigin, userId: user.id)
        } catch let err as APIError {
            guard spaceSwitchGeneration == expectedGen, activeSpaceSlug == targetSlug else { return }
            if self.snapshot == nil && !err.isUnauthorized {
                self.snapshotLoadError = err.localizedDescription
            }
            await handleAPIError(err, failedSpaceSlug: targetSlug)
        } catch {
            guard spaceSwitchGeneration == expectedGen, activeSpaceSlug == targetSlug else { return }
            if self.snapshot == nil {
                self.snapshotLoadError = error.localizedDescription
            }
            showToast(error.localizedDescription)
        }
    }

    func handleAPIError(_ error: APIError, failedSpaceSlug: String? = nil) async {
        if error.isUnauthorized {
            await handleUnauthorizedSession()
            return
        }
        if error.isForbidden, let failedSpaceSlug, let user {
            await SnapshotCache.shared.removeSpace(origin: serverOrigin, userId: user.id, spaceSlug: failedSpaceSlug)
            await AuthenticatedImageLoader.shared.clearNamespace(origin: serverOrigin, userId: user.id, spaceSlug: failedSpaceSlug)
            if let refreshed = try? await api.listSpaces() {
                self.spaces = refreshed.spaces
                if let fallback = refreshed.spaces.first(where: { $0.slug != failedSpaceSlug }) ?? refreshed.spaces.first {
                    showToast(String(localized: "已失去原空间访问权限，已切换至「\(fallback.name)」"))
                    await selectSpace(slug: fallback.slug)
                    return
                }
            }
            showToast(error.localizedDescription)
            return
        }
        showToast(error.localizedDescription)
    }

    // MARK: - Actions (Sync Routes, Seed Demo, Delete Mutations)

    func syncRoutes() async {
        guard let slug = activeSpaceSlug, isActiveSpaceReady else { return }
        isSyncingRoutes = true
        defer { isSyncingRoutes = false }
        do {
            let res = try await api.syncRoutes(slug: slug)
            await refreshSnapshot(slug: slug)
            if res.fetched > 0 {
                showToast(String(localized: "已规划 \(res.fetched) 段真实路线"))
            } else {
                showToast(String(localized: "所有路线已是最新"))
            }
        } catch let err as APIError {
            await handleAPIError(err, failedSpaceSlug: slug)
        } catch {
            showToast(error.localizedDescription)
        }
    }

    func seedDemo() async {
        guard let slug = activeSpaceSlug else { return }
        isSeedingDemo = true
        defer { isSeedingDemo = false }
        do {
            _ = try await api.seedDemo(slug: slug)
            await refreshSnapshot(slug: slug)
            showToast(String(localized: "已导入示例旅程"))
        } catch let err as APIError {
            await handleAPIError(err, failedSpaceSlug: slug)
        } catch {
            showToast(error.localizedDescription)
        }
    }

    func deletePlace(_ placeId: String) async {
        guard let slug = activeSpaceSlug, isActiveSpaceReady else { return }
        do {
            _ = try await api.deletePlace(slug: slug, placeId: placeId)
            if case .place(placeId) = mapSelection {
                mapSelection = nil
            }
            await refreshSnapshot(slug: slug)
            showToast(String(localized: "已删除地点"))
        } catch let err as APIError {
            await handleAPIError(err, failedSpaceSlug: slug)
        } catch {
            showToast(error.localizedDescription)
        }
    }

    func deleteTrip(_ tripId: String) async {
        guard let slug = activeSpaceSlug, isActiveSpaceReady else { return }
        do {
            _ = try await api.deleteTrip(slug: slug, tripId: tripId)
            if case .trip(tripId) = mapSelection {
                mapSelection = nil
            }
            if playingTripId == tripId {
                playingTripId = nil
            }
            await refreshSnapshot(slug: slug)
            showToast(String(localized: "已删除旅程"))
        } catch let err as APIError {
            await handleAPIError(err, failedSpaceSlug: slug)
        } catch {
            showToast(error.localizedDescription)
        }
    }

    func deleteMoment(_ momentId: String) async {
        guard let slug = activeSpaceSlug, isActiveSpaceReady else { return }
        do {
            _ = try await api.deleteMoment(slug: slug, momentId: momentId)
            await refreshSnapshot(slug: slug)
            showToast(String(localized: "已删除记录"))
        } catch let err as APIError {
            await handleAPIError(err, failedSpaceSlug: slug)
        } catch {
            showToast(error.localizedDescription)
        }
    }

    func deleteBill(_ billId: String) async {
        guard let slug = activeSpaceSlug, isActiveSpaceReady else { return }
        do {
            _ = try await api.deleteBill(slug: slug, billId: billId)
            await refreshSnapshot(slug: slug)
            showToast(String(localized: "已删除账单"))
        } catch let err as APIError {
            await handleAPIError(err, failedSpaceSlug: slug)
        } catch {
            showToast(error.localizedDescription)
        }
    }

    // MARK: - Map Settings & Camera Controls

    func resetMapSettings() {
        mapSettings = .default
    }

    func resetMapView() {
        mapCameraTarget = .fitAll
        mapFocusRevision += 1
    }

    func focusUserLocation(_ coordinate: CLLocationCoordinate2D) {
        mapCameraTarget = .userLocation(GeoPoint(coordinate))
        mapFocusRevision += 1
    }

    func openSpaceSettings(tab: SpaceSettingsTab = .general) {
        spaceSettingsInitialTab = tab
        showingSpaceSettings = true
    }

    func startTripPlayback(tripId: String, startIndex: Int = 0, startMomentId: String? = nil) {
        showingMapSettings = false
        mapSelection = nil
        mapSelectedYear = nil
        playbackStartIndex = max(0, startIndex)
        playbackStartMomentId = startMomentId
        playingTripId = tripId
        playbackSessionRevision += 1
        selectedTab = .map
    }

    func stopTripPlayback() {
        playingTripId = nil
        playbackStartMomentId = nil
    }

    // MARK: - Cross-View Navigation & Coordinate Pick

    func openPlaceOnMap(_ placeId: String) {
        playingTripId = nil
        if let yr = mapSelectedYear, let snapshot {
            let hasMomentInYear = snapshot.moments.contains { $0.placeId == placeId && Int($0.dateKey.prefix(4)) == yr }
            let hasTripInYear = snapshot.trips.contains { t in
                guard t.placeIds.contains(placeId) else { return false }
                let sy = Int(t.startDate.prefix(4)) ?? 0
                let ey = Int(t.endDate.prefix(4)) ?? 0
                return sy <= yr && ey >= yr
            }
            if !hasMomentInYear && !hasTripInYear {
                mapSelectedYear = nil
            }
        }
        selectedTab = .map
        mapSelection = .place(placeId)
        if let p = placesById[placeId] {
            mapCameraTarget = .place(GeoPoint(latitude: p.latitude, longitude: p.longitude))
            mapFocusRevision += 1
        }
    }

    func openTripOnMap(_ tripId: String) {
        playingTripId = nil
        mapSelectedYear = nil
        selectedTab = .map
        mapSelection = .trip(tripId)

        if let trip = tripsById[tripId] {
            var points: [GeoPoint] = []
            for seg in trip.segments {
                let coords = GeoMath.coordinates(from: seg)
                points.append(contentsOf: coords.map { GeoPoint($0) })
            }
            for pid in trip.placeIds {
                if let p = placesById[pid] {
                    points.append(GeoPoint(latitude: p.latitude, longitude: p.longitude))
                }
            }
            if points.count >= 2 {
                mapCameraTarget = .routeBounds(points)
                mapFocusRevision += 1
            } else if let only = points.first {
                mapCameraTarget = .place(only)
                mapFocusRevision += 1
            }
        }
    }

    func openCalendarDate(_ dateKey: String) {
        calendarFocusDateKey = dateKey
        selectedTab = .calendar
    }

    func openYearReview(_ year: Int?) {
        reviewFocusRequest = ReviewFocusRequest(target: year.map { .year($0) } ?? .life)
        selectedTab = .review
    }

    // MARK: - Unified Moment Editor Draft Lifecycle

    func openNewMoment(defaultPlaceId: String? = nil, defaultTripId: String? = nil, defaultDateKey: String? = nil) {
        guard let slug = activeSpaceSlug, isActiveSpaceReady else { return }
        abandonActiveMomentDraft()
        let ctx = MomentEditorContext(
            editingMoment: nil,
            defaultPlaceId: defaultPlaceId,
            defaultTripId: defaultTripId,
            defaultDateKey: defaultDateKey
        )
        let session = MomentDraftSession(context: ctx, spaceSlug: slug)
        activeMomentDraft = session
        momentEditorContext = ctx
    }

    func openEditMoment(_ moment: MomentDTO) {
        guard let slug = activeSpaceSlug, isActiveSpaceReady else { return }
        abandonActiveMomentDraft()
        let ctx = MomentEditorContext(
            editingMoment: moment,
            defaultPlaceId: moment.placeId,
            defaultTripId: moment.tripId,
            defaultDateKey: moment.dateKey
        )
        let session = MomentDraftSession(context: ctx, spaceSlug: slug)
        activeMomentDraft = session
        momentEditorContext = ctx
    }

    func dismissMomentEditor() {
        momentEditorContext = nil
    }

    /// Unified exit handler invoked by the Moment sheet's `onDismiss`:
    /// handles Committed, Suspended-for-Map-Pick, and Abandoned (Cancel / Swipe-down) in one place.
    func handleMomentSheetDismissed() {
        guard let draft = activeMomentDraft else { return }
        switch draft.lifecycleState {
        case .suspendedForMapPick:
            // Keep draft & any media intact while user picks a coordinate on the map.
            return
        case .committed:
            activeMomentDraft = nil
        case .editing, .submitting, .abandoned:
            draft.abandon(api: api)
            activeMomentDraft = nil
        }
    }

    func abandonActiveMomentDraft() {
        isPickingCoordinate = false
        if let draft = activeMomentDraft {
            draft.abandon(api: api)
            activeMomentDraft = nil
        }
    }

    func beginPickCoordinate() {
        guard let draft = activeMomentDraft, !draft.isUploading, !draft.isSaving else { return }
        draft.lifecycleState = .suspendedForMapPick
        momentEditorContext = nil
        mapSelection = nil
        playingTripId = nil
        selectedTab = .map
        isPickingCoordinate = true
    }

    func finishPickCoordinate(latitude: Double, longitude: Double) {
        isPickingCoordinate = false
        guard let draft = activeMomentDraft, draft.lifecycleState == .suspendedForMapPick else { return }
        draft.creatingPlace = true
        draft.newPlaceLat = String(format: "%.6f", latitude)
        draft.newPlaceLng = String(format: "%.6f", longitude)
        draft.lifecycleState = .editing
        momentEditorContext = draft.context
    }

    func cancelPickCoordinate() {
        isPickingCoordinate = false
        guard let draft = activeMomentDraft, draft.lifecycleState == .suspendedForMapPick else { return }
        draft.lifecycleState = .editing
        momentEditorContext = draft.context
    }

    func openLightbox(media: [MediaDTO], index: Int) {
        guard !media.isEmpty else { return }
        lightbox = LightboxState(media: media, initialIndex: max(0, min(index, media.count - 1)))
    }

    func openTripVideoExport(tripId: String) {
        guard isActiveSpaceReady, tripsById[tripId] != nil else { return }
        showingMapSettings = false
        videoExportContext = TripVideoExportContext(tripId: tripId)
    }

    // MARK: - Deep Link & Invite Handling (Universal Links + Custom URL Scheme)

    func handleIncomingURL(_ url: URL) {
        guard let link = DeepLinkRouter.parse(url) else { return }
        if isBooting {
            deferredDeepLink = link
            return
        }
        Task {
            await applyDeepLink(link)
        }
    }

    private func applyDeepLink(_ link: AppDeepLink) async {
        switch link {
        case .invite(let invite):
            if user == nil {
                pendingInvite = invite
            } else {
                showingMapSettings = false
                showingSpaceSettings = false
                incomingInviteSheet = invite
            }

        case .space(let slug, let tab, _):
            guard user != nil else { return }
            if spaces.contains(where: { $0.slug == slug }) {
                await selectSpace(slug: slug)
                if let tab {
                    selectedTab = tab
                }
            } else {
                showToast(String(localized: "当前账号无法访问该旅行空间"))
            }
        }
    }

    func clearPendingInvite() {
        pendingInvite = nil
    }

    func switchServerOriginForInvite(_ newOrigin: String, invite: PendingInviteLink) async {
        guard let normalized = ServerConfig.normalizeOrigin(newOrigin) else { return }
        let refreshedInvite = PendingInviteLink(
            code: invite.code,
            sourceOrigin: normalized,
            rawURL: invite.rawURL
        )
        deferredDeepLink = .invite(refreshedInvite)
        await switchServerOrigin(normalized)
    }

    func showToast(_ message: String) {
        toastMessage = message
        Task {
            try? await Task.sleep(for: .seconds(2.6))
            if self.toastMessage == message {
                withAnimation(.easeOut(duration: 0.25)) {
                    self.toastMessage = nil
                }
            }
        }
    }
}
