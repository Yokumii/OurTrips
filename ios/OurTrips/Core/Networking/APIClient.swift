import Foundation

enum APIError: LocalizedError, Sendable {
    case invalidURL
    case network(String)
    case http(status: Int, message: String)
    case decoding(String)

    var statusCode: Int? {
        if case .http(let status, _) = self { return status }
        return nil
    }

    var isUnauthorized: Bool { statusCode == 401 }
    var isForbidden: Bool { statusCode == 403 }

    var errorDescription: String? {
        switch self {
        case .invalidURL:
            return String(localized: "服务器地址无效")
        case .network(let msg):
            return String(localized: "网络连接失败：\(msg)")
        case .http(_, let msg):
            return msg
        case .decoding(let msg):
            return String(localized: "数据解析失败：\(msg)")
        }
    }
}

/// Thread-safe OurTrips HTTP API client using Bearer Token authentication.
actor APIClient {
    private(set) var origin: String
    private(set) var bearerToken: String?

    private let session: URLSession
    private let encoder: JSONEncoder
    private let decoder: JSONDecoder
    private var onUnauthorized: (@Sendable () async -> Void)?

    init(origin: String = ServerConfig.currentOrigin, bearerToken: String? = nil) {
        self.origin = origin
        self.bearerToken = bearerToken

        let config = URLSessionConfiguration.default
        config.timeoutIntervalForRequest = 30
        config.timeoutIntervalForResource = 120
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        #if DEBUG
        UITestSupport.installIfNeeded(on: config)
        #endif
        self.session = URLSession(configuration: config)

        self.encoder = JSONEncoder()
        self.decoder = JSONDecoder()
    }

    func configure(origin: String, bearerToken: String?) {
        self.origin = origin
        self.bearerToken = bearerToken
    }

    func setToken(_ token: String?) {
        self.bearerToken = token
    }

    func setUnauthorizedHandler(_ handler: (@Sendable () async -> Void)?) {
        self.onUnauthorized = handler
    }

    private func encodePathSegment(_ raw: String) -> String {
        var allowed = CharacterSet.urlPathAllowed
        allowed.remove(charactersIn: "/?&=#+%")
        return raw.addingPercentEncoding(withAllowedCharacters: allowed) ?? raw
    }

    private func makeURL(path: String, query: [URLQueryItem] = []) throws -> URL {
        guard var comps = URLComponents(string: origin + path) else {
            throw APIError.invalidURL
        }
        if !query.isEmpty {
            comps.queryItems = query
        }
        guard let url = comps.url else {
            throw APIError.invalidURL
        }
        return url
    }

    private func request<T: Decodable>(
        method: String,
        path: String,
        body: (any Encodable)? = nil,
        extraHeaders: [String: String] = [:],
        notifyUnauthorized: Bool = true
    ) async throws -> T {
        let url = try makeURL(path: path)
        var req = URLRequest(url: url)
        req.httpMethod = method
        req.setValue("application/json", forHTTPHeaderField: "Accept")

        if let bearerToken, !bearerToken.isEmpty {
            req.setValue("Bearer \(bearerToken)", forHTTPHeaderField: "Authorization")
        }
        for (k, v) in extraHeaders {
            req.setValue(v, forHTTPHeaderField: k)
        }
        if let body {
            req.setValue("application/json", forHTTPHeaderField: "Content-Type")
            req.httpBody = try encoder.encode(AnyEncodable(body))
        }

        return try await execute(req, notifyUnauthorized: notifyUnauthorized)
    }

    private func execute<T: Decodable>(_ req: URLRequest, notifyUnauthorized: Bool = true) async throws -> T {
        let sentAuthHeader = req.value(forHTTPHeaderField: "Authorization")
        let data: Data
        let response: URLResponse
        do {
            (data, response) = try await session.data(for: req)
        } catch {
            throw APIError.network(error.localizedDescription)
        }

        guard let http = response as? HTTPURLResponse else {
            throw APIError.network(String(localized: "无效的服务器响应"))
        }

        guard (200...299).contains(http.statusCode) else {
            if http.statusCode == 401,
               notifyUnauthorized,
               let sentAuthHeader,
               let currentToken = bearerToken,
               !currentToken.isEmpty,
               sentAuthHeader == "Bearer \(currentToken)",
               let handler = onUnauthorized {
                await handler()
            }
            let serverMsg = (try? decoder.decode(APIErrorBody.self, from: data))?.error
            let fallback: String = switch http.statusCode {
            case 401: String(localized: "登录已失效，请重新登录")
            case 403: String(localized: "没有权限执行此操作")
            case 404: String(localized: "请求的资源不存在")
            case 409: String(localized: "数据冲突，请检查输入")
            default: String(localized: "请求失败（HTTP \(http.statusCode)）")
            }
            throw APIError.http(status: http.statusCode, message: serverMsg ?? fallback)
        }

        do {
            return try decoder.decode(T.self, from: data)
        } catch {
            throw APIError.decoding(error.localizedDescription)
        }
    }

    // MARK: - Health & Auth

    func checkHealth(at customOrigin: String? = nil) async throws -> HealthResponse {
        let base = customOrigin ?? origin
        guard let url = URL(string: base + "/api/health") else { throw APIError.invalidURL }
        var req = URLRequest(url: url)
        req.httpMethod = "GET"
        req.timeoutInterval = 10
        return try await execute(req, notifyUnauthorized: false)
    }

    func me() async throws -> AuthMeResponse {
        try await request(method: "GET", path: "/api/auth/me", notifyUnauthorized: false)
    }

    func login(email: String, password: String) async throws -> AuthSessionResponse {
        try await request(
            method: "POST",
            path: "/api/auth/login",
            body: LoginRequest(email: email, password: password),
            extraHeaders: ["X-Auth-Mode": "bearer"],
            notifyUnauthorized: false
        )
    }

    func register(email: String, name: String, password: String, inviteCode: String?) async throws -> AuthSessionResponse {
        try await request(
            method: "POST",
            path: "/api/auth/register",
            body: RegisterRequest(email: email, name: name, password: password, inviteCode: inviteCode),
            extraHeaders: ["X-Auth-Mode": "bearer"],
            notifyUnauthorized: false
        )
    }

    func logout() async {
        let _: OkResponse? = try? await request(method: "POST", path: "/api/auth/logout", notifyUnauthorized: false)
    }

    func previewInvite(code: String) async throws -> InvitePreviewDTO {
        let encoded = encodePathSegment(code.trimmingCharacters(in: .whitespacesAndNewlines).uppercased())
        return try await request(method: "GET", path: "/api/auth/invites/\(encoded)", notifyUnauthorized: false)
    }

    func acceptInvite(code: String) async throws -> AcceptInviteResponse {
        let encoded = encodePathSegment(code.trimmingCharacters(in: .whitespacesAndNewlines).uppercased())
        return try await request(method: "POST", path: "/api/auth/invites/\(encoded)/accept")
    }

    // MARK: - Spaces & Members

    func listSpaces() async throws -> SpacesListResponse {
        try await request(method: "GET", path: "/api/spaces")
    }

    func createSpace(name: String, description: String) async throws -> CreateSpaceResponse {
        try await request(
            method: "POST",
            path: "/api/spaces",
            body: CreateSpaceRequest(name: name, description: description)
        )
    }

    func getSnapshot(slug: String) async throws -> SpaceSnapshotDTO {
        try await request(method: "GET", path: "/api/spaces/\(encodePathSegment(slug))/snapshot")
    }

    func updateSpace(slug: String, payload: UpdateSpaceRequest) async throws -> SpacesListResponse {
        try await request(
            method: "PATCH",
            path: "/api/spaces/\(encodePathSegment(slug))",
            body: payload
        )
    }

    func listInvites(slug: String) async throws -> InvitesListResponse {
        try await request(method: "GET", path: "/api/spaces/\(encodePathSegment(slug))/invites")
    }

    func createInvite(slug: String, role: String, maxUses: Int?, expiresInDays: Int?) async throws -> CreateInviteResponse {
        try await request(
            method: "POST",
            path: "/api/spaces/\(encodePathSegment(slug))/invites",
            body: CreateInviteRequest(role: role, maxUses: maxUses, expiresInDays: expiresInDays)
        )
    }

    func deleteInvite(slug: String, inviteId: String) async throws -> OkResponse {
        try await request(
            method: "DELETE",
            path: "/api/spaces/\(encodePathSegment(slug))/invites/\(encodePathSegment(inviteId))"
        )
    }

    func removeMember(slug: String, userId: String) async throws -> OkResponse {
        try await request(
            method: "DELETE",
            path: "/api/spaces/\(encodePathSegment(slug))/members/\(encodePathSegment(userId))"
        )
    }

    func seedDemo(slug: String) async throws -> SeedDemoResponse {
        try await request(method: "POST", path: "/api/spaces/\(encodePathSegment(slug))/seed-demo")
    }

    // MARK: - Places, Trips & Routes

    func createPlace(slug: String, payload: CreatePlaceRequest) async throws -> CreatePlaceResponse {
        try await request(
            method: "POST",
            path: "/api/spaces/\(encodePathSegment(slug))/places",
            body: payload
        )
    }

    func deletePlace(slug: String, placeId: String) async throws -> OkResponse {
        try await request(
            method: "DELETE",
            path: "/api/spaces/\(encodePathSegment(slug))/places/\(encodePathSegment(placeId))"
        )
    }

    func createTrip(slug: String, payload: CreateTripRequest) async throws -> CreateTripResponse {
        try await request(
            method: "POST",
            path: "/api/spaces/\(encodePathSegment(slug))/trips",
            body: payload
        )
    }

    func updateTrip(slug: String, tripId: String, payload: UpdateTripRequest) async throws -> OkResponse {
        try await request(
            method: "PATCH",
            path: "/api/spaces/\(encodePathSegment(slug))/trips/\(encodePathSegment(tripId))",
            body: payload
        )
    }

    func deleteTrip(slug: String, tripId: String) async throws -> OkResponse {
        try await request(
            method: "DELETE",
            path: "/api/spaces/\(encodePathSegment(slug))/trips/\(encodePathSegment(tripId))"
        )
    }

    func syncRoutes(slug: String) async throws -> RouteSyncResponse {
        try await request(method: "POST", path: "/api/spaces/\(encodePathSegment(slug))/routes/sync")
    }

    // MARK: - Moments & Bills

    func createMoment(slug: String, payload: CreateMomentRequest) async throws -> CreateIDResponse {
        try await request(
            method: "POST",
            path: "/api/spaces/\(encodePathSegment(slug))/moments",
            body: payload
        )
    }

    func updateMoment(slug: String, momentId: String, payload: UpdateMomentRequest) async throws -> OkResponse {
        try await request(
            method: "PATCH",
            path: "/api/spaces/\(encodePathSegment(slug))/moments/\(encodePathSegment(momentId))",
            body: payload
        )
    }

    func deleteMoment(slug: String, momentId: String) async throws -> OkResponse {
        try await request(
            method: "DELETE",
            path: "/api/spaces/\(encodePathSegment(slug))/moments/\(encodePathSegment(momentId))"
        )
    }

    func createBill(slug: String, payload: CreateBillRequest) async throws -> CreateIDResponse {
        try await request(
            method: "POST",
            path: "/api/spaces/\(encodePathSegment(slug))/bills",
            body: payload
        )
    }

    func deleteBill(slug: String, billId: String) async throws -> OkResponse {
        try await request(
            method: "DELETE",
            path: "/api/spaces/\(encodePathSegment(slug))/bills/\(encodePathSegment(billId))"
        )
    }

    // MARK: - Media Upload & Cleanup

    func uploadMedia(
        slug: String,
        mainJPEG: Data,
        thumbJPEG: Data?,
        width: Int,
        height: Int
    ) async throws -> UploadMediaResponse {
        let url = try makeURL(path: "/api/spaces/\(encodePathSegment(slug))/media")
        let boundary = "OurTrips-\(UUID().uuidString)"

        var body = Data()
        func appendField(_ name: String, value: String) {
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"\(name)\"\r\n\r\n".data(using: .utf8)!)
            body.append("\(value)\r\n".data(using: .utf8)!)
        }
        func appendFile(_ name: String, filename: String, mimeType: String, data: Data) {
            body.append("--\(boundary)\r\n".data(using: .utf8)!)
            body.append("Content-Disposition: form-data; name=\"\(name)\"; filename=\"\(filename)\"\r\n".data(using: .utf8)!)
            body.append("Content-Type: \(mimeType)\r\n\r\n".data(using: .utf8)!)
            body.append(data)
            body.append("\r\n".data(using: .utf8)!)
        }

        appendFile("file", filename: "photo.jpg", mimeType: "image/jpeg", data: mainJPEG)
        if let thumbJPEG {
            appendFile("thumb", filename: "thumb.jpg", mimeType: "image/jpeg", data: thumbJPEG)
        }
        appendField("width", value: String(width))
        appendField("height", value: String(height))
        body.append("--\(boundary)--\r\n".data(using: .utf8)!)

        var req = URLRequest(url: url)
        req.httpMethod = "POST"
        req.setValue("multipart/form-data; boundary=\(boundary)", forHTTPHeaderField: "Content-Type")
        req.setValue("application/json", forHTTPHeaderField: "Accept")
        if let bearerToken, !bearerToken.isEmpty {
            req.setValue("Bearer \(bearerToken)", forHTTPHeaderField: "Authorization")
        }
        req.httpBody = body
        return try await execute(req)
    }

    func deleteUnboundMedia(slug: String, mediaId: String) async {
        let _: OkResponse? = try? await request(
            method: "DELETE",
            path: "/api/spaces/\(encodePathSegment(slug))/media/\(encodePathSegment(mediaId))"
        )
    }
}

private struct AnyEncodable: Encodable {
    private let encodeClosure: (Encoder) throws -> Void

    init(_ wrapped: any Encodable) {
        self.encodeClosure = { encoder in
            try wrapped.encode(to: encoder)
        }
    }

    func encode(to encoder: Encoder) throws {
        try encodeClosure(encoder)
    }
}
