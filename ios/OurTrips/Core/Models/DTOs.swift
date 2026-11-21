import Foundation

// MARK: - Tri-state PATCH Field

/// Distinguishes omitted fields (`.unchanged`), explicit null clears (`.null`), and updated values (`.value`).
enum PatchField<T: Encodable & Sendable>: Sendable {
    case unchanged
    case null
    case value(T)

    var isChanged: Bool {
        if case .unchanged = self { return false }
        return true
    }
}

extension KeyedEncodingContainer {
    mutating func encodePatch<T: Encodable & Sendable>(_ field: PatchField<T>, forKey key: Key) throws {
        switch field {
        case .unchanged:
            break
        case .null:
            try encodeNil(forKey: key)
        case .value(let val):
            try encode(val, forKey: key)
        }
    }
}

// MARK: - Domain Enums (Forward-Compatible)

enum SpaceType: String, Codable, Sendable, Hashable {
    case personal
    case organization
    case unknown

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = SpaceType(rawValue: raw) ?? .unknown
    }
}

enum SpaceRole: String, Codable, Sendable, Hashable {
    case owner
    case admin
    case member
    case unknown

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = SpaceRole(rawValue: raw) ?? .unknown
    }

    var isAdmin: Bool {
        self == .owner || self == .admin
    }

    var displayName: String {
        switch self {
        case .owner: String(localized: "创建者")
        case .admin: String(localized: "管理员")
        case .member: String(localized: "成员")
        case .unknown: String(localized: "成员")
        }
    }
}

enum MomentKind: String, Codable, Sendable, Hashable {
    case moment
    case checkin
    case unknown

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = MomentKind(rawValue: raw) ?? .moment
    }
}

enum CostKind: String, Codable, Sendable, Hashable {
    case food
    case general

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = CostKind(rawValue: raw) ?? .general
    }
}

enum CostVerdict: String, Codable, Sendable, Hashable {
    case good
    case ok
    case bad

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = CostVerdict(rawValue: raw) ?? .ok
    }

    func label(for kind: CostKind) -> String {
        switch (kind, self) {
        case (.food, .good): String(localized: "好吃")
        case (.food, .ok): String(localized: "还行")
        case (.food, .bad): String(localized: "踩雷")
        case (.general, .good): String(localized: "值")
        case (.general, .ok): String(localized: "还行")
        case (.general, .bad): String(localized: "不值")
        }
    }
}

enum BillKind: String, Codable, Sendable, Hashable {
    case expense
    case refund

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = BillKind(rawValue: raw) ?? .expense
    }
}

enum RouteMode: String, Codable, Sendable, Hashable, CaseIterable {
    case car
    case train
    case plane
    case ferry

    init(from decoder: Decoder) throws {
        let raw = try decoder.singleValueContainer().decode(String.self)
        self = RouteMode(rawValue: raw) ?? .car
    }

    var displayName: String {
        switch self {
        case .car: String(localized: "自驾")
        case .train: String(localized: "铁路")
        case .plane: String(localized: "飞机")
        case .ferry: String(localized: "轮渡")
        }
    }

    var sfSymbol: String {
        switch self {
        case .car: "car.fill"
        case .train: "tram.fill"
        case .plane: "airplane"
        case .ferry: "ferry.fill"
        }
    }
}

enum BuiltInPlaceKind: String, CaseIterable, Identifiable, Sendable {
    case spot
    case restaurant
    case cafe
    case hotel
    case station
    case airport
    case park
    case museum
    case shop
    case city

    var id: String { rawValue }

    var label: String {
        switch self {
        case .spot: String(localized: "景点")
        case .restaurant: String(localized: "餐厅")
        case .cafe: String(localized: "咖啡")
        case .hotel: String(localized: "住宿")
        case .station: String(localized: "车站")
        case .airport: String(localized: "机场")
        case .park: String(localized: "公园/自然")
        case .museum: String(localized: "博物馆/展馆")
        case .shop: String(localized: "购物")
        case .city: String(localized: "城市")
        }
    }

    var sfSymbol: String {
        switch self {
        case .spot: "camera.aperture"
        case .restaurant: "fork.knife"
        case .cafe: "cup.and.saucer.fill"
        case .hotel: "bed.double.fill"
        case .station: "tram.fill"
        case .airport: "airplane"
        case .park: "leaf.fill"
        case .museum: "building.columns.fill"
        case .shop: "bag.fill"
        case .city: "building.2.fill"
        }
    }

    static func label(for rawKind: String) -> String {
        BuiltInPlaceKind(rawValue: rawKind)?.label ?? (rawKind.isEmpty ? String(localized: "地点") : rawKind)
    }

    static func sfSymbol(for rawKind: String) -> String {
        BuiltInPlaceKind(rawValue: rawKind)?.sfSymbol ?? "mappin"
    }
}

enum BillCategories {
    /// Canonical category values persisted to the backend API.
    static let builtIn: [String] = ["餐饮", "交通", "住宿", "门票", "购物", "体验", "其他"]

    static func displayName(for category: String) -> String {
        switch category {
        case "餐饮": String(localized: "餐饮")
        case "交通": String(localized: "交通")
        case "住宿": String(localized: "住宿")
        case "门票": String(localized: "门票")
        case "购物": String(localized: "购物")
        case "体验": String(localized: "体验")
        case "其他": String(localized: "其他")
        default: category
        }
    }

    static func sfSymbol(for category: String) -> String {
        switch category {
        case "餐饮": "fork.knife"
        case "交通": "tram.fill"
        case "住宿": "bed.double.fill"
        case "门票": "ticket.fill"
        case "购物": "bag.fill"
        case "体验": "sparkles"
        default: "receipt"
        }
    }
}

// MARK: - Core DTOs

struct UserDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let email: String
    let name: String
    let avatarColor: String
    let createdAt: String
}

struct SpaceDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let slug: String
    let name: String
    let type: SpaceType
    let description: String
    let role: SpaceRole
    let memberCount: Int
    let hasMapboxToken: Bool
    let mapboxToken: String?
    let createdAt: String

    var isOrganization: Bool { type == .organization }
    var isAdmin: Bool { role.isAdmin }
}

struct SpaceMemberDTO: Codable, Identifiable, Sendable, Hashable {
    let userId: String
    let name: String
    let email: String
    let avatarColor: String
    let role: SpaceRole
    let joinedAt: String

    var id: String { userId }
}

struct SpaceInviteDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let code: String
    let role: SpaceRole
    let maxUses: Int?
    let usedCount: Int
    let expiresAt: String?
    let createdAt: String
}

struct StationPoint: Codable, Sendable, Hashable {
    let name: String
    let latitude: Double
    let longitude: Double
}

struct PlaceDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let spaceId: String
    let name: String
    let latitude: Double
    let longitude: Double
    let kind: String
    let province: String
    let city: String
    let district: String
    let note: String
    let station: StationPoint?
    let createdBy: String
    let updatedAt: String

    var regionText: String {
        [province, city, district].filter { !$0.isEmpty }.joined(separator: " · ")
    }
}

struct MediaDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let momentId: String?
    let url: String
    let thumbUrl: String
    let mimeType: String
    let width: Int?
    let height: Int?
    let sortOrder: Int

    var isSVG: Bool {
        mimeType.lowercased().contains("svg")
    }
}

struct CostInfo: Codable, Sendable, Hashable {
    let kind: CostKind
    let items: [String]
    let verdict: CostVerdict?
    let amount: Double?
    let currency: String
    let people: Int?

    init(
        kind: CostKind = .general,
        items: [String] = [],
        verdict: CostVerdict? = nil,
        amount: Double? = nil,
        currency: String = "CNY",
        people: Int? = nil
    ) {
        self.kind = kind
        self.items = items
        self.verdict = verdict
        self.amount = amount
        self.currency = currency
        self.people = people
    }

    init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        self.kind = (try? c.decode(CostKind.self, forKey: .kind)) ?? .general
        self.items = (try? c.decode([String].self, forKey: .items)) ?? []
        self.verdict = try? c.decodeIfPresent(CostVerdict.self, forKey: .verdict)
        self.amount = try? c.decodeIfPresent(Double.self, forKey: .amount)
        self.currency = (try? c.decode(String.self, forKey: .currency)) ?? "CNY"
        self.people = try? c.decodeIfPresent(Int.self, forKey: .people)
    }
}

struct MomentDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let spaceId: String
    let tripId: String?
    let placeId: String?
    let authorId: String
    let authorName: String
    let authorAvatarColor: String
    let kind: MomentKind
    let occurredAt: String
    let dateKey: String
    let text: String
    let cost: CostInfo?
    let media: [MediaDTO]
    let createdAt: String
    let updatedAt: String
}

struct BillDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let spaceId: String
    let tripId: String?
    let momentId: String?
    let authorId: String
    let authorName: String
    let authorAvatarColor: String
    let occurredAt: String
    let dateKey: String
    let kind: BillKind
    let amount: Double
    let currency: String
    let category: String
    let note: String
}

struct StraightLeg: Codable, Sendable, Hashable, Identifiable {
    var from: String
    var to: String
    var mode: RouteMode

    var id: String { "\(from)->\(to):\(mode.rawValue)" }
}

struct RouteSegment: Codable, Sendable, Hashable {
    let fromPlaceId: String
    let toPlaceId: String
    let mode: RouteMode
    let straight: Bool
    /// GeoJSON coordinate order: [longitude, latitude]
    let coordinates: [[Double]]
    let distanceKm: Double
    let durationSec: Double
}

struct TripDTO: Codable, Identifiable, Sendable, Hashable {
    let id: String
    let spaceId: String
    let slug: String
    let title: String
    let startDate: String
    let endDate: String
    let description: String
    let color: String?
    let straightLegs: [StraightLeg]
    let waypoints: [String]
    let createdBy: String
    let dayCount: Int
    let placeIds: [String]
    let momentIds: [String]
    let photoCount: Int
    let drivingKm: Double
    let totalKm: Double
    let segments: [RouteSegment]

    var startYear: Int {
        Int(startDate.prefix(4)) ?? 0
    }
}

struct SpaceSnapshotDTO: Codable, Sendable, Hashable {
    let space: SpaceDTO
    let effectiveMapboxToken: String
    let members: [SpaceMemberDTO]
    let places: [PlaceDTO]
    let trips: [TripDTO]
    let moments: [MomentDTO]
    let bills: [BillDTO]
}

// MARK: - API Request / Response Envelopes

struct HealthResponse: Codable, Sendable {
    let ok: Bool
    let service: String?
}

struct AuthMeResponse: Codable, Sendable {
    let user: UserDTO?
    let spaces: [SpaceDTO]
    let allowRegistration: Bool
    let hasUsers: Bool
    let hasGlobalMapboxToken: Bool
}

struct AuthSessionResponse: Codable, Sendable {
    let user: UserDTO
    let spaces: [SpaceDTO]
    let defaultSpaceSlug: String?
    let token: String?
    let expiresAt: String?
}

struct InvitePreviewDTO: Codable, Sendable, Hashable {
    let code: String
    let role: SpaceRole
    let spaceName: String
    let spaceSlug: String
    let spaceDescription: String
}

struct AcceptInviteResponse: Codable, Sendable {
    let spaceSlug: String
    let spaces: [SpaceDTO]
}

struct SpacesListResponse: Codable, Sendable {
    let spaces: [SpaceDTO]
}

struct CreateSpaceResponse: Codable, Sendable {
    let space: SpaceDTO
    let spaces: [SpaceDTO]
}

struct InvitesListResponse: Codable, Sendable {
    let invites: [SpaceInviteDTO]
}

struct CreateInviteResponse: Codable, Sendable {
    let invite: SpaceInviteDTO
}

struct CreatePlaceResponse: Codable, Sendable {
    let place: PlaceDTO
}

struct CreateTripResponse: Codable, Sendable {
    let id: String
    let slug: String
}

struct CreateIDResponse: Codable, Sendable {
    let id: String
}

struct UploadMediaResponse: Codable, Sendable {
    let media: MediaDTO
}

struct RouteSyncResponse: Codable, Sendable {
    let fetched: Int
    let failed: Int
}

struct SeedDemoResponse: Codable, Sendable {
    let ok: Bool
    let trips: Int?
    let places: Int?
    let moments: Int?
}

struct OkResponse: Codable, Sendable {
    let ok: Bool
}

struct APIErrorBody: Codable, Sendable {
    let error: String
}

// MARK: - Mutation Payloads

struct LoginRequest: Encodable, Sendable {
    let email: String
    let password: String
}

struct RegisterRequest: Encodable, Sendable {
    let email: String
    let name: String
    let password: String
    let inviteCode: String?
}

struct CreateSpaceRequest: Encodable, Sendable {
    let name: String
    let description: String
}

struct UpdateSpaceRequest: Encodable, Sendable {
    var name: PatchField<String> = .unchanged
    var description: PatchField<String> = .unchanged
    var mapboxToken: PatchField<String> = .unchanged

    enum CodingKeys: String, CodingKey {
        case name, description, mapboxToken
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encodePatch(name, forKey: .name)
        try c.encodePatch(description, forKey: .description)
        try c.encodePatch(mapboxToken, forKey: .mapboxToken)
    }
}

struct CreateInviteRequest: Encodable, Sendable {
    let role: String
    let maxUses: Int?
    let expiresInDays: Int?
}

struct CreatePlaceRequest: Encodable, Sendable {
    let name: String
    let latitude: Double
    let longitude: Double
    let kind: String
    let province: String
    let city: String
    let district: String
    let note: String
}

struct CreateTripRequest: Encodable, Sendable {
    let title: String
    let startDate: String
    let endDate: String
    let description: String
    let color: String?
    let straightLegs: [StraightLeg]
    let waypoints: [String]
}

struct UpdateTripRequest: Encodable, Sendable {
    var title: PatchField<String> = .unchanged
    var startDate: PatchField<String> = .unchanged
    var endDate: PatchField<String> = .unchanged
    var description: PatchField<String> = .unchanged
    var color: PatchField<String> = .unchanged
    var straightLegs: PatchField<[StraightLeg]> = .unchanged
    var waypoints: PatchField<[String]> = .unchanged

    enum CodingKeys: String, CodingKey {
        case title, startDate, endDate, description, color, straightLegs, waypoints
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encodePatch(title, forKey: .title)
        try c.encodePatch(startDate, forKey: .startDate)
        try c.encodePatch(endDate, forKey: .endDate)
        try c.encodePatch(description, forKey: .description)
        try c.encodePatch(color, forKey: .color)
        try c.encodePatch(straightLegs, forKey: .straightLegs)
        try c.encodePatch(waypoints, forKey: .waypoints)
    }
}

struct CreateMomentRequest: Encodable, Sendable {
    let tripId: String?
    let placeId: String?
    let kind: MomentKind
    let occurredAt: String
    let text: String
    let cost: CostInfo?
    let mediaIds: [String]
}

struct UpdateMomentRequest: Encodable, Sendable {
    var tripId: PatchField<String> = .unchanged
    var placeId: PatchField<String> = .unchanged
    var kind: PatchField<MomentKind> = .unchanged
    var occurredAt: PatchField<String> = .unchanged
    var text: PatchField<String> = .unchanged
    var cost: PatchField<CostInfo> = .unchanged
    var mediaIds: PatchField<[String]> = .unchanged

    enum CodingKeys: String, CodingKey {
        case tripId, placeId, kind, occurredAt, text, cost, mediaIds
    }

    func encode(to encoder: Encoder) throws {
        var c = encoder.container(keyedBy: CodingKeys.self)
        try c.encodePatch(tripId, forKey: .tripId)
        try c.encodePatch(placeId, forKey: .placeId)
        try c.encodePatch(kind, forKey: .kind)
        try c.encodePatch(occurredAt, forKey: .occurredAt)
        try c.encodePatch(text, forKey: .text)
        try c.encodePatch(cost, forKey: .cost)
        try c.encodePatch(mediaIds, forKey: .mediaIds)
    }
}

struct CreateBillRequest: Encodable, Sendable {
    let tripId: String?
    let momentId: String?
    let occurredAt: String
    let kind: BillKind
    let amount: Double
    let currency: String
    let category: String
    let note: String
}
