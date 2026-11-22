import Foundation

/// Parsed invite payload arriving via Universal Link (`https://<host>/invite/<CODE>`),
/// custom URL scheme (`ourtrips://invite/<CODE>`), or pasted URL.
struct PendingInviteLink: Identifiable, Equatable, Sendable {
    let id: UUID
    let code: String
    let sourceOrigin: String?
    let rawURL: String?

    init(id: UUID = UUID(), code: String, sourceOrigin: String? = nil, rawURL: String? = nil) {
        self.id = id
        self.code = code
        self.sourceOrigin = sourceOrigin
        self.rawURL = rawURL
    }
}

/// Supported incoming deep links aligned with OurTrips Web routes (`/invite/<CODE>`, `/s/<slug>/<view>`).
enum AppDeepLink: Equatable, Sendable {
    case invite(PendingInviteLink)
    case space(slug: String, tab: MainTab?, sourceOrigin: String?)
}

/// Pure URL parser for Universal Links, custom `ourtrips://` URLs, and pasted invite links.
enum DeepLinkRouter {
    static let urlScheme = "ourtrips"

    /// Parses an incoming Universal Link or custom `ourtrips://` URL into a structured `AppDeepLink`.
    static func parse(_ url: URL) -> AppDeepLink? {
        guard let scheme = url.scheme?.lowercased() else { return nil }
        let components = URLComponents(url: url, resolvingAgainstBaseURL: false)
        let queryItems = components?.queryItems ?? []
        let queryMap = Dictionary(
            queryItems.compactMap { item -> (String, String)? in
                guard let value = item.value else { return nil }
                return (item.name.lowercased(), value)
            },
            uniquingKeysWith: { first, _ in first }
        )

        if scheme == urlScheme {
            let host = url.host?.lowercased() ?? ""
            let pathParts = normalizedPathSegments(from: url)
            let originParam = queryMap["origin"].flatMap { ServerConfig.normalizeOrigin($0) }

            // ourtrips://invite/<CODE> or ourtrips://invite?code=<CODE>
            if host == "invite" {
                let rawCode = pathParts.first ?? queryMap["code"] ?? ""
                if let code = sanitizeInviteCode(rawCode) {
                    return .invite(PendingInviteLink(
                        code: code,
                        sourceOrigin: originParam,
                        rawURL: url.absoluteString
                    ))
                }
                return nil
            }

            // ourtrips:///invite/<CODE>
            if pathParts.count >= 2 && pathParts[0].lowercased() == "invite" {
                if let code = sanitizeInviteCode(pathParts[1]) {
                    return .invite(PendingInviteLink(
                        code: code,
                        sourceOrigin: originParam,
                        rawURL: url.absoluteString
                    ))
                }
                return nil
            }

            // ourtrips://s/<slug>/<tab?>
            if host == "s", let slug = pathParts.first, !slug.isEmpty {
                let tab = pathParts.count >= 2 ? parseTab(pathParts[1]) : nil
                return .space(slug: slug, tab: tab, sourceOrigin: originParam)
            }

            // ourtrips:///s/<slug>/<tab?>
            if pathParts.count >= 2 && pathParts[0].lowercased() == "s" {
                let slug = pathParts[1]
                guard !slug.isEmpty else { return nil }
                let tab = pathParts.count >= 3 ? parseTab(pathParts[2]) : nil
                return .space(slug: slug, tab: tab, sourceOrigin: originParam)
            }

            return nil
        }

        if scheme == "https" || scheme == "http" {
            let pathParts = normalizedPathSegments(from: url)
            let origin = originString(from: url)

            // https://<host>/invite/<CODE>
            if pathParts.count >= 2 && pathParts[0].lowercased() == "invite" {
                if let code = sanitizeInviteCode(pathParts[1]) {
                    return .invite(PendingInviteLink(
                        code: code,
                        sourceOrigin: origin,
                        rawURL: url.absoluteString
                    ))
                }
                return nil
            }

            // https://<host>/s/<slug>/<view?>
            if pathParts.count >= 2 && pathParts[0].lowercased() == "s" {
                let slug = pathParts[1]
                guard !slug.isEmpty else { return nil }
                let tab = pathParts.count >= 3 ? parseTab(pathParts[2]) : nil
                return .space(slug: slug, tab: tab, sourceOrigin: origin)
            }
        }

        return nil
    }

    /// Extracts an invite code whether the user typed `ABCD1234` or pasted a full link
    /// like `https://trips.yokumi.cn/invite/ABCD1234` or `ourtrips://invite/ABCD1234`.
    static func extractInviteCode(from rawInput: String) -> String {
        let trimmed = rawInput.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return "" }

        if let url = URL(string: trimmed),
           case .invite(let link) = parse(url) {
            return link.code
        }

        // Handle pasted text containing a link (e.g. "加入 OurTrips：https://trips.yokumi.cn/invite/ABCD1234")
        if let detector = try? NSDataDetector(types: NSTextCheckingResult.CheckingType.link.rawValue) {
            let range = NSRange(trimmed.startIndex..<trimmed.endIndex, in: trimmed)
            for match in detector.matches(in: trimmed, options: [], range: range) {
                if let detectedURL = match.url, case .invite(let link) = parse(detectedURL) {
                    return link.code
                }
            }
        }

        return trimmed
    }

    /// Builds a custom-scheme invite URL suitable for in-app fallback buttons or local testing.
    static func customSchemeInviteURL(code: String, origin: String? = nil) -> URL? {
        var comps = URLComponents()
        comps.scheme = urlScheme
        comps.host = "invite"
        comps.path = "/\(code)"
        if let origin, origin != ServerConfig.productionOrigin {
            comps.queryItems = [URLQueryItem(name: "origin", value: origin)]
        }
        return comps.url
    }

    // MARK: - Helpers

    private static func normalizedPathSegments(from url: URL) -> [String] {
        url.pathComponents
            .filter { $0 != "/" && !$0.isEmpty }
            .map { $0.removingPercentEncoding ?? $0 }
    }

    private static func originString(from url: URL) -> String? {
        guard let scheme = url.scheme?.lowercased(),
              let host = url.host?.lowercased(),
              !host.isEmpty else {
            return nil
        }
        if let port = url.port {
            let isDefault = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
            return isDefault ? "\(scheme)://\(host)" : "\(scheme)://\(host):\(port)"
        }
        return "\(scheme)://\(host)"
    }

    private static func sanitizeInviteCode(_ raw: String) -> String? {
        let cleaned = raw
            .trimmingCharacters(in: .whitespacesAndNewlines)
            .uppercased()
        guard cleaned.count >= 2, cleaned.count <= 64 else { return nil }
        let allowed = CharacterSet.alphanumerics.union(CharacterSet(charactersIn: "-_"))
        guard cleaned.unicodeScalars.allSatisfy({ allowed.contains($0) }) else { return nil }
        return cleaned
    }

    private static func parseTab(_ segment: String) -> MainTab? {
        switch segment.lowercased() {
        case "map": .map
        case "trip", "trips": .trips
        case "calendar": .calendar
        case "review": .review
        default: nil
        }
    }
}
