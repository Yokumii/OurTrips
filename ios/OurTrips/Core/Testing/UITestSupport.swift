#if DEBUG
    import Foundation
    import UIKit

    /// Debug-only UI testing configuration & in-process mock HTTP backend (`URLProtocol`).
    /// Active ONLY when the app is launched with `-UITesting`, keeping Release builds completely untouched.
    enum UITestSupport {
        static var isEnabled: Bool {
            ProcessInfo.processInfo.arguments.contains("-UITesting")
        }

        static var startLoggedOut: Bool {
            ProcessInfo.processInfo.arguments.contains("-UITestLoggedOut")
        }

        static var failSpaceB: Bool {
            ProcessInfo.processInfo.arguments.contains("-UITestFailSpaceB")
        }

        static var expireOnSave: Bool {
            ProcessInfo.processInfo.arguments.contains("-UITestExpireOnSave")
        }

        static var updateScenario: String? {
            let args = ProcessInfo.processInfo.arguments
            guard let index = args.firstIndex(of: "-UITestUpdateScenario"), args.indices.contains(index + 1) else {
                return nil
            }
            return args[index + 1]
        }

        static var initialOpenURL: URL? {
            let args = ProcessInfo.processInfo.arguments
            guard let idx = args.firstIndex(of: "-UITestOpenURL"), args.indices.contains(idx + 1) else {
                return nil
            }
            return URL(string: args[idx + 1])
        }

        static let testOrigin = "https://uitest.ourtrips.local"
        static let testToken = "uitest-bearer-token-001"

        static func installIfNeeded(on config: URLSessionConfiguration) {
            guard isEnabled else { return }
            var classes = config.protocolClasses ?? []
            if !classes.contains(where: { $0 == UITestMockURLProtocol.self }) {
                classes.insert(UITestMockURLProtocol.self, at: 0)
                config.protocolClasses = classes
            }
        }
    }

    final class UITestMockServer: @unchecked Sendable {
        static let shared = UITestMockServer()

        private let lock = NSLock()
        private var isAuthenticated: Bool
        private var snapshots: [String: SpaceSnapshotDTO]
        private var spaces: [SpaceDTO]
        private let user: UserDTO
        private var nextIdCounter = 100
        private let samplePNGData: Data

        private init() {
            self.isAuthenticated = !UITestSupport.startLoggedOut
            self.user = UserDTO(
                id: "u-aming",
                email: "aming@example.com",
                name: "阿明",
                avatarColor: "#3b82f6",
                createdAt: "2024-01-01T00:00:00Z"
            )
            self.samplePNGData = Self.makeSamplePNG()

            let personalSpace = SpaceDTO(
                id: "s-personal",
                slug: "personal",
                name: "我的旅行",
                type: .personal,
                description: "个人旅行档案",
                role: .owner,
                memberCount: 1,
                hasMapboxToken: false,
                mapboxToken: nil,
                createdAt: "2024-01-01T00:00:00Z"
            )
            let familySpace = SpaceDTO(
                id: "s-family",
                slug: "family",
                name: "一家人的旅途",
                type: .organization,
                description: "家庭共享出行",
                role: .owner,
                memberCount: 2,
                hasMapboxToken: false,
                mapboxToken: nil,
                createdAt: "2025-01-01T00:00:00Z"
            )
            self.spaces = [personalSpace, familySpace]

            let amingMember = SpaceMemberDTO(
                userId: "u-aming",
                name: "阿明",
                email: "aming@example.com",
                avatarColor: "#3b82f6",
                role: .owner,
                joinedAt: "2024-01-01T00:00:00Z"
            )
            let xiaohongMember = SpaceMemberDTO(
                userId: "u-xiaohong",
                name: "小红",
                email: "xiaohong@example.com",
                avatarColor: "#10b981",
                role: .member,
                joinedAt: "2025-01-02T00:00:00Z"
            )

            // Space A (personal): 2024 + 2026 data, cross-timezone JPY moment, CNY + RMB + USD + 2022 bill-only year
            let pWestlake = PlaceDTO(
                id: "p-westlake",
                spaceId: personalSpace.id,
                name: "西湖断桥",
                latitude: 30.2590,
                longitude: 120.1512,
                kind: "spot",
                province: "浙江省",
                city: "杭州市",
                district: "西湖区",
                note: "清晨人少景美",
                station: nil,
                createdBy: "u-aming",
                updatedAt: "2026-04-10T10:30:00+08:00"
            )
            let pKyoto = PlaceDTO(
                id: "p-kyoto",
                spaceId: personalSpace.id,
                name: "京都鸭川",
                latitude: 35.0037,
                longitude: 135.7710,
                kind: "restaurant",
                province: "京都府",
                city: "京都市",
                district: "",
                note: "夜晚散步吃拉面",
                station: nil,
                createdBy: "u-aming",
                updatedAt: "2024-11-20T23:30:00-07:00"
            )

            let media1 = MediaDTO(
                id: "med-1",
                momentId: "m-westlake",
                url: "/api/spaces/personal/media/med-1",
                thumbUrl: "/api/spaces/personal/media/med-1-thumb",
                mimeType: "image/png",
                width: 800,
                height: 600,
                sortOrder: 0
            )
            let media2 = MediaDTO(
                id: "med-2",
                momentId: "m-westlake",
                url: "/api/spaces/personal/media/med-2",
                thumbUrl: "/api/spaces/personal/media/med-2-thumb",
                mimeType: "image/png",
                width: 800,
                height: 600,
                sortOrder: 1
            )

            let mWestlake = MomentDTO(
                id: "m-westlake",
                spaceId: personalSpace.id,
                tripId: "t-hangzhou",
                placeId: pWestlake.id,
                authorId: "u-aming",
                authorName: "阿明",
                authorAvatarColor: "#3b82f6",
                kind: .moment,
                occurredAt: "2026-04-10T10:30:00+08:00",
                dateKey: "2026-04-10",
                text: "断桥初晴，湖面泛光",
                cost: CostInfo(
                    kind: .food,
                    items: ["西湖醋鱼", "龙井虾仁"],
                    verdict: .good,
                    amount: 268,
                    currency: "CNY",
                    people: 2
                ),
                media: [media1, media2],
                createdAt: "2026-04-10T10:30:00+08:00",
                updatedAt: "2026-04-10T10:30:00+08:00"
            )

            let mKyoto = MomentDTO(
                id: "m-kyoto",
                spaceId: personalSpace.id,
                tripId: "t-kyoto",
                placeId: pKyoto.id,
                authorId: "u-aming",
                authorName: "阿明",
                authorAvatarColor: "#3b82f6",
                kind: .moment,
                occurredAt: "2024-11-20T23:30:00-07:00",
                dateKey: "2024-11-20",
                text: "深夜拉面店打卡",
                cost: CostInfo(
                    kind: .food,
                    items: ["豚骨拉面"],
                    verdict: nil,
                    amount: 1800,
                    currency: "JPY",
                    people: nil
                ),
                media: [],
                createdAt: "2024-11-20T23:30:00-07:00",
                updatedAt: "2024-11-20T23:30:00-07:00"
            )

            let tHangzhou = TripDTO(
                id: "t-hangzhou",
                spaceId: personalSpace.id,
                slug: "hangzhou-spring",
                title: "杭州春游",
                startDate: "2026-04-10",
                endDate: "2026-04-12",
                description: "西湖漫步与龙井品茶",
                color: "#3b82f6",
                straightLegs: [],
                waypoints: [],
                createdBy: "u-aming",
                dayCount: 3,
                placeIds: [pWestlake.id],
                momentIds: [mWestlake.id],
                photoCount: 2,
                drivingKm: 120,
                totalKm: 120,
                segments: [
                    RouteSegment(
                        fromPlaceId: pWestlake.id,
                        toPlaceId: pWestlake.id,
                        mode: .car,
                        straight: false,
                        coordinates: [[120.12, 30.24], [120.1512, 30.2590]],
                        distanceKm: 120,
                        durationSec: 5400
                    )
                ]
            )

            let tKyoto = TripDTO(
                id: "t-kyoto",
                spaceId: personalSpace.id,
                slug: "kyoto-autumn",
                title: "京都赏枫",
                startDate: "2024-11-20",
                endDate: "2024-11-22",
                description: "秋日鸭川与古寺",
                color: "#8b5cf6",
                straightLegs: [],
                waypoints: [],
                createdBy: "u-aming",
                dayCount: 3,
                placeIds: [pKyoto.id],
                momentIds: [mKyoto.id],
                photoCount: 0,
                drivingKm: 0,
                totalKm: 1800,
                segments: [
                    RouteSegment(
                        fromPlaceId: pWestlake.id,
                        toPlaceId: pKyoto.id,
                        mode: .plane,
                        straight: true,
                        coordinates: [[120.1512, 30.2590], [135.7710, 35.0037]],
                        distanceKm: 1800,
                        durationSec: 7200
                    )
                ]
            )

            let bRMB = BillDTO(
                id: "b-rmb",
                spaceId: personalSpace.id,
                tripId: tHangzhou.id,
                momentId: nil,
                authorId: "u-aming",
                authorName: "阿明",
                authorAvatarColor: "#3b82f6",
                occurredAt: "2026-04-10T12:00:00+08:00",
                dateKey: "2026-04-10",
                kind: .expense,
                amount: 100,
                currency: "RMB",
                category: "交通",
                note: "高铁二等座"
            )
            let bUSD = BillDTO(
                id: "b-usd",
                spaceId: personalSpace.id,
                tripId: tHangzhou.id,
                momentId: nil,
                authorId: "u-aming",
                authorName: "阿明",
                authorAvatarColor: "#3b82f6",
                occurredAt: "2026-04-11T09:00:00+08:00",
                dateKey: "2026-04-11",
                kind: .expense,
                amount: 50,
                currency: "USD",
                category: "门票",
                note: "特展门票"
            )
            let b2022 = BillDTO(
                id: "b-2022",
                spaceId: personalSpace.id,
                tripId: nil,
                momentId: nil,
                authorId: "u-aming",
                authorName: "阿明",
                authorAvatarColor: "#3b82f6",
                occurredAt: "2022-08-15T15:00:00+08:00",
                dateKey: "2022-08-15",
                kind: .expense,
                amount: 88,
                currency: "CNY",
                category: "其他",
                note: "2022年纪念品"
            )

            let personalSnapshot = SpaceSnapshotDTO(
                space: personalSpace,
                effectiveMapboxToken: "",
                members: [amingMember],
                places: [pWestlake, pKyoto],
                trips: [tHangzhou, tKyoto],
                moments: [mWestlake, mKyoto],
                bills: [bRMB, bUSD, b2022]
            )

            // Space B (family): 2026-only org space with multi-currency member contributions
            let pGulangyu = PlaceDTO(
                id: "p-gulangyu",
                spaceId: familySpace.id,
                name: "鼓浪屿日光岩",
                latitude: 24.4446,
                longitude: 118.0650,
                kind: "spot",
                province: "福建省",
                city: "厦门市",
                district: "思明区",
                note: "海风很舒服",
                station: nil,
                createdBy: "u-aming",
                updatedAt: "2026-05-01T14:00:00+08:00"
            )
            let mXiamenAming = MomentDTO(
                id: "m-xiamen-1",
                spaceId: familySpace.id,
                tripId: "t-xiamen",
                placeId: pGulangyu.id,
                authorId: "u-aming",
                authorName: "阿明",
                authorAvatarColor: "#3b82f6",
                kind: .moment,
                occurredAt: "2026-05-01T14:00:00+08:00",
                dateKey: "2026-05-01",
                text: "鼓浪屿看海",
                cost: CostInfo(kind: .food, items: ["沙茶面"], verdict: .good, amount: 200, currency: "CNY", people: 2),
                media: [],
                createdAt: "2026-05-01T14:00:00+08:00",
                updatedAt: "2026-05-01T14:00:00+08:00"
            )
            let mXiamenXiaohong = MomentDTO(
                id: "m-xiamen-2",
                spaceId: familySpace.id,
                tripId: "t-xiamen",
                placeId: pGulangyu.id,
                authorId: "u-xiaohong",
                authorName: "小红",
                authorAvatarColor: "#10b981",
                kind: .moment,
                occurredAt: "2026-05-01T16:00:00+08:00",
                dateKey: "2026-05-01",
                text: "海边喝咖啡",
                cost: CostInfo(kind: .food, items: ["手冲咖啡"], verdict: .ok, amount: 150, currency: "CNY", people: 2),
                media: [],
                createdAt: "2026-05-01T16:00:00+08:00",
                updatedAt: "2026-05-01T16:00:00+08:00"
            )
            let bXiamenUSD = BillDTO(
                id: "b-xiamen-usd",
                spaceId: familySpace.id,
                tripId: "t-xiamen",
                momentId: nil,
                authorId: "u-aming",
                authorName: "阿明",
                authorAvatarColor: "#3b82f6",
                occurredAt: "2026-05-01T17:00:00+08:00",
                dateKey: "2026-05-01",
                kind: .expense,
                amount: 100,
                currency: "USD",
                category: "体验",
                note: "帆船体验"
            )
            let tXiamen = TripDTO(
                id: "t-xiamen",
                spaceId: familySpace.id,
                slug: "xiamen-mayday",
                title: "厦门五一",
                startDate: "2026-05-01",
                endDate: "2026-05-03",
                description: "家庭海岛漫游",
                color: "#10b981",
                straightLegs: [],
                waypoints: [],
                createdBy: "u-aming",
                dayCount: 3,
                placeIds: [pGulangyu.id],
                momentIds: [mXiamenAming.id, mXiamenXiaohong.id],
                photoCount: 0,
                drivingKm: 0,
                totalKm: 60,
                segments: []
            )

            let familySnapshot = SpaceSnapshotDTO(
                space: familySpace,
                effectiveMapboxToken: "",
                members: [amingMember, xiaohongMember],
                places: [pGulangyu],
                trips: [tXiamen],
                moments: [mXiamenAming, mXiamenXiaohong],
                bills: [bXiamenUSD]
            )

            self.snapshots = [
                personalSpace.slug: personalSnapshot,
                familySpace.slug: familySnapshot,
            ]
        }

        private static func makeSamplePNG() -> Data {
            let renderer = UIGraphicsImageRenderer(size: CGSize(width: 240, height: 180))
            let img = renderer.image { ctx in
                UIColor(red: 0.23, green: 0.51, blue: 0.96, alpha: 1).setFill()
                ctx.fill(CGRect(x: 0, y: 0, width: 240, height: 180))
                UIColor.white.withAlphaComponent(0.35).setFill()
                ctx.fill(CGRect(x: 32, y: 32, width: 176, height: 116))
            }
            return img.pngData() ?? Data()
        }

        func handle(_ request: URLRequest) -> (status: Int, contentType: String, body: Data) {
            lock.lock()
            defer { lock.unlock() }

            let method = (request.httpMethod ?? "GET").uppercased()
            let path = request.url?.path ?? ""

            if method == "GET",
                path == "/api/updates/ios" || path == "/repos/Yokumii/OurTrips/releases/latest"
            {
                let scenario = UITestSupport.updateScenario
                if scenario == "failed" || (scenario == "fallback" && path == "/api/updates/ios") {
                    return errorJSON(503, "Update source unavailable")
                }
                if scenario == "invalid-primary", path == "/api/updates/ios" {
                    return (200, "application/json", Data("{}".utf8))
                }
                let installed = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
                let tag = scenario == "current" ? "v\(installed)" : "v9999.0.0"
                return json(
                    200,
                    AppRelease(
                        tagName: tag,
                        body: path.hasPrefix("/repos/")
                            ? "GitHub fallback release notes" : "OurTrips update release notes",
                        htmlURL: URL(string: "https://github.com/Yokumii/OurTrips/releases/tag/\(tag)")!,
                        publishedAt: "2026-11-29T00:00:00Z",
                        draft: false,
                        prerelease: false,
                        assets: [.init(name: "OurTrips-unsigned.ipa", state: "uploaded")]
                    )
                )
            }

            // Media GET
            if method == "GET", path.contains("/media/") {
                return (200, "image/png", samplePNGData)
            }

            // Health
            if method == "GET", path == "/api/health" {
                return json(200, HealthResponse(ok: true, service: "ourtrips-uitest"))
            }

            // Auth
            if method == "GET", path == "/api/auth/me" {
                if isAuthenticated {
                    return json(
                        200,
                        AuthMeResponse(
                            user: user,
                            spaces: spaces,
                            allowRegistration: true,
                            hasUsers: true,
                            hasGlobalMapboxToken: false
                        ))
                } else {
                    return json(
                        200,
                        AuthMeResponse(
                            user: nil,
                            spaces: [],
                            allowRegistration: true,
                            hasUsers: true,
                            hasGlobalMapboxToken: false
                        ))
                }
            }

            if method == "POST", path == "/api/auth/login" {
                isAuthenticated = true
                return json(
                    200,
                    AuthSessionResponse(
                        user: user,
                        spaces: spaces,
                        defaultSpaceSlug: "personal",
                        token: UITestSupport.testToken,
                        expiresAt: "2099-01-01T00:00:00Z"
                    ))
            }

            if method == "POST", path == "/api/auth/logout" {
                isAuthenticated = false
                return json(200, OkResponse(ok: true))
            }

            // Mock invite preview & accept for deep-link UI tests
            if path.hasPrefix("/api/auth/invites/") {
                let parts = path.split(separator: "/").map(String.init)
                if parts.count == 4, method == "GET" {
                    let code = parts[3].uppercased()
                    if code == "ROAD2026" {
                        return json(
                            200,
                            InvitePreviewDTO(
                                code: "ROAD2026",
                                role: .member,
                                spaceName: "川西自驾小队",
                                spaceSlug: "chuanxi-team",
                                spaceDescription: "和好友一起记录川西高原风光与沿途美食。"
                            ))
                    }
                    return errorJSON(400, "该邀请链接已过期")
                }
                if parts.count == 5, parts[4] == "accept", method == "POST" {
                    let code = parts[3].uppercased()
                    guard code == "ROAD2026" else {
                        return errorJSON(400, "邀请码无效或已失效")
                    }
                    let joinedSlug = "chuanxi-team"
                    if !spaces.contains(where: { $0.slug == joinedSlug }) {
                        let joinedSpace = SpaceDTO(
                            id: "s-chuanxi",
                            slug: joinedSlug,
                            name: "川西自驾小队",
                            type: .organization,
                            description: "和好友一起记录川西高原风光与沿途美食。",
                            role: .member,
                            memberCount: 3,
                            hasMapboxToken: false,
                            mapboxToken: nil,
                            createdAt: "2026-06-01T00:00:00Z"
                        )
                        spaces.append(joinedSpace)
                        snapshots[joinedSlug] = SpaceSnapshotDTO(
                            space: joinedSpace,
                            effectiveMapboxToken: "",
                            members: [
                                SpaceMemberDTO(
                                    userId: user.id,
                                    name: user.name,
                                    email: user.email,
                                    avatarColor: user.avatarColor,
                                    role: .member,
                                    joinedAt: "2026-06-01T00:00:00Z"
                                )
                            ],
                            places: [],
                            trips: [],
                            moments: [],
                            bills: []
                        )
                    }
                    return json(200, AcceptInviteResponse(spaceSlug: joinedSlug, spaces: spaces))
                }
            }

            if method == "GET", path == "/api/spaces" {
                return json(200, SpacesListResponse(spaces: spaces))
            }

            // Space-scoped routes: /api/spaces/<slug>/...
            let comps = path.split(separator: "/").map(String.init)
            guard comps.count >= 4, comps[0] == "api", comps[1] == "spaces" else {
                return errorJSON(404, "Not found: \(path)")
            }
            let slug = comps[2]
            let resource = comps[3]

            if resource == "snapshot", method == "GET" {
                if slug == "family", UITestSupport.failSpaceB {
                    return errorJSON(500, "模拟空间 B 加载失败")
                }
                guard let snap = snapshots[slug] else {
                    return errorJSON(404, "空间不存在")
                }
                return json(200, snap)
            }

            // Simulated 401 session expiry on bill/trip save
            if UITestSupport.expireOnSave,
                resource == "bills" || resource == "trips",
                method == "POST" || method == "PATCH"
            {
                isAuthenticated = false
                return errorJSON(401, "登录已失效，请重新登录")
            }

            if resource == "places", method == "POST" {
                guard let snap = snapshots[slug],
                    let bodyData = readBody(request),
                    let raw = try? JSONSerialization.jsonObject(with: bodyData) as? [String: Any]
                else {
                    return errorJSON(400, "无效的地点参数")
                }
                nextIdCounter += 1
                let newPlace = PlaceDTO(
                    id: "p-new-\(nextIdCounter)",
                    spaceId: snap.space.id,
                    name: raw["name"] as? String ?? "新地点",
                    latitude: raw["latitude"] as? Double ?? 30.0,
                    longitude: raw["longitude"] as? Double ?? 120.0,
                    kind: raw["kind"] as? String ?? "spot",
                    province: raw["province"] as? String ?? "",
                    city: raw["city"] as? String ?? "",
                    district: raw["district"] as? String ?? "",
                    note: raw["note"] as? String ?? "",
                    station: nil,
                    createdBy: user.id,
                    updatedAt: "2026-04-12T12:00:00+08:00"
                )
                snapshots[slug] = SpaceSnapshotDTO(
                    space: snap.space,
                    effectiveMapboxToken: snap.effectiveMapboxToken,
                    members: snap.members,
                    places: snap.places + [newPlace],
                    trips: snap.trips,
                    moments: snap.moments,
                    bills: snap.bills
                )
                return json(201, CreatePlaceResponse(place: newPlace))
            }

            if resource == "moments", method == "POST" {
                guard let snap = snapshots[slug],
                    let bodyData = readBody(request),
                    let raw = try? JSONSerialization.jsonObject(with: bodyData) as? [String: Any]
                else {
                    return errorJSON(400, "无效的记录参数")
                }
                nextIdCounter += 1
                let id = "m-new-\(nextIdCounter)"
                let occurredAt = raw["occurredAt"] as? String ?? "2026-04-12T12:00:00+08:00"
                let dateKey = String(occurredAt.prefix(10))
                let costInfo: CostInfo? = decodeNested(raw["cost"])
                let newMoment = MomentDTO(
                    id: id,
                    spaceId: snap.space.id,
                    tripId: raw["tripId"] as? String,
                    placeId: raw["placeId"] as? String,
                    authorId: user.id,
                    authorName: user.name,
                    authorAvatarColor: user.avatarColor,
                    kind: MomentKind(rawValue: raw["kind"] as? String ?? "moment") ?? .moment,
                    occurredAt: occurredAt,
                    dateKey: dateKey,
                    text: raw["text"] as? String ?? "",
                    cost: costInfo,
                    media: [],
                    createdAt: occurredAt,
                    updatedAt: occurredAt
                )
                snapshots[slug] = SpaceSnapshotDTO(
                    space: snap.space,
                    effectiveMapboxToken: snap.effectiveMapboxToken,
                    members: snap.members,
                    places: snap.places,
                    trips: snap.trips,
                    moments: snap.moments + [newMoment],
                    bills: snap.bills
                )
                return json(201, CreateIDResponse(id: id))
            }

            if resource == "moments", method == "PATCH", comps.count >= 5 {
                let momentId = comps[4]
                guard let snap = snapshots[slug],
                    let idx = snap.moments.firstIndex(where: { $0.id == momentId }),
                    let bodyData = readBody(request),
                    let raw = try? JSONSerialization.jsonObject(with: bodyData) as? [String: Any]
                else {
                    return errorJSON(404, "记录不存在")
                }
                let existing = snap.moments[idx]
                let newOccurredAt = (raw["occurredAt"] as? String) ?? existing.occurredAt
                let newDateKey = String(newOccurredAt.prefix(10))
                let newText = (raw["text"] as? String) ?? existing.text
                let newKind = (raw["kind"] as? String).flatMap(MomentKind.init(rawValue:)) ?? existing.kind
                let newTripId: String? = raw.keys.contains("tripId") ? (raw["tripId"] as? String) : existing.tripId
                let newPlaceId: String? = raw.keys.contains("placeId") ? (raw["placeId"] as? String) : existing.placeId
                let newCost: CostInfo?
                if raw.keys.contains("cost") {
                    if raw["cost"] is NSNull {
                        newCost = nil
                    } else {
                        newCost = decodeNested(raw["cost"])
                    }
                } else {
                    newCost = existing.cost
                }

                let updated = MomentDTO(
                    id: existing.id,
                    spaceId: existing.spaceId,
                    tripId: newTripId,
                    placeId: newPlaceId,
                    authorId: existing.authorId,
                    authorName: existing.authorName,
                    authorAvatarColor: existing.authorAvatarColor,
                    kind: newKind,
                    occurredAt: newOccurredAt,
                    dateKey: newDateKey,
                    text: newText,
                    cost: newCost,
                    media: existing.media,
                    createdAt: existing.createdAt,
                    updatedAt: "2026-11-21T10:00:00+08:00"
                )
                var moments = snap.moments
                moments[idx] = updated
                snapshots[slug] = SpaceSnapshotDTO(
                    space: snap.space,
                    effectiveMapboxToken: snap.effectiveMapboxToken,
                    members: snap.members,
                    places: snap.places,
                    trips: snap.trips,
                    moments: moments,
                    bills: snap.bills
                )
                return json(200, OkResponse(ok: true))
            }

            if resource == "bills", method == "POST" {
                guard let snap = snapshots[slug],
                    let bodyData = readBody(request),
                    let raw = try? JSONSerialization.jsonObject(with: bodyData) as? [String: Any]
                else {
                    return errorJSON(400, "无效的账单参数")
                }
                nextIdCounter += 1
                let id = "b-new-\(nextIdCounter)"
                let occurredAt = raw["occurredAt"] as? String ?? "2026-04-12T12:00:00+08:00"
                let newBill = BillDTO(
                    id: id,
                    spaceId: snap.space.id,
                    tripId: raw["tripId"] as? String,
                    momentId: raw["momentId"] as? String,
                    authorId: user.id,
                    authorName: user.name,
                    authorAvatarColor: user.avatarColor,
                    occurredAt: occurredAt,
                    dateKey: String(occurredAt.prefix(10)),
                    kind: BillKind(rawValue: raw["kind"] as? String ?? "expense") ?? .expense,
                    amount: raw["amount"] as? Double ?? 0,
                    currency: raw["currency"] as? String ?? "CNY",
                    category: raw["category"] as? String ?? "其他",
                    note: raw["note"] as? String ?? ""
                )
                snapshots[slug] = SpaceSnapshotDTO(
                    space: snap.space,
                    effectiveMapboxToken: snap.effectiveMapboxToken,
                    members: snap.members,
                    places: snap.places,
                    trips: snap.trips,
                    moments: snap.moments,
                    bills: snap.bills + [newBill]
                )
                return json(201, CreateIDResponse(id: id))
            }

            if resource == "bills", method == "DELETE", comps.count >= 5 {
                let billId = comps[4]
                if let snap = snapshots[slug] {
                    snapshots[slug] = SpaceSnapshotDTO(
                        space: snap.space,
                        effectiveMapboxToken: snap.effectiveMapboxToken,
                        members: snap.members,
                        places: snap.places,
                        trips: snap.trips,
                        moments: snap.moments,
                        bills: snap.bills.filter { $0.id != billId }
                    )
                }
                return json(200, OkResponse(ok: true))
            }

            if resource == "routes", method == "POST" {
                return json(200, RouteSyncResponse(fetched: 0, failed: 0))
            }

            return json(200, OkResponse(ok: true))
        }

        private func readBody(_ request: URLRequest) -> Data? {
            if let body = request.httpBody { return body }
            guard let stream = request.httpBodyStream else { return nil }
            stream.open()
            defer { stream.close() }
            var data = Data()
            let bufferSize = 4096
            let buffer = UnsafeMutablePointer<UInt8>.allocate(capacity: bufferSize)
            defer { buffer.deallocate() }
            while stream.hasBytesAvailable {
                let read = stream.read(buffer, maxLength: bufferSize)
                if read > 0 {
                    data.append(buffer, count: read)
                } else {
                    break
                }
            }
            return data
        }

        private func decodeNested<T: Decodable>(_ obj: Any?) -> T? {
            guard let obj, JSONSerialization.isValidJSONObject(obj),
                let data = try? JSONSerialization.data(withJSONObject: obj)
            else {
                return nil
            }
            return try? JSONDecoder().decode(T.self, from: data)
        }

        private func json<T: Encodable>(_ status: Int, _ value: T) -> (Int, String, Data) {
            let data = (try? JSONEncoder().encode(value)) ?? Data("{}".utf8)
            return (status, "application/json", data)
        }

        private func errorJSON(_ status: Int, _ message: String) -> (Int, String, Data) {
            json(status, APIErrorBody(error: message))
        }
    }

    final class UITestMockURLProtocol: URLProtocol {
        override class func canInit(with request: URLRequest) -> Bool {
            UITestSupport.isEnabled
        }

        override class func canonicalRequest(for request: URLRequest) -> URLRequest {
            request
        }

        override func startLoading() {
            let result = UITestMockServer.shared.handle(request)
            let response = HTTPURLResponse(
                url: request.url ?? URL(string: UITestSupport.testOrigin)!,
                statusCode: result.status,
                httpVersion: "HTTP/1.1",
                headerFields: ["Content-Type": result.contentType]
            )!
            client?.urlProtocol(self, didReceive: response, cacheStoragePolicy: .notAllowed)
            client?.urlProtocol(self, didLoad: result.body)
            client?.urlProtocolDidFinishLoading(self)
        }

        override func stopLoading() {}
    }
#endif
