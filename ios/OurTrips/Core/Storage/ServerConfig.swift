import Foundation

/// Manages the active backend origin and last selected space per origin/user.
enum ServerConfig {
    static let productionOrigin = "https://trips.yokumi.cn"
    static let localDevOrigin = "http://localhost:5173"

    private static let originKey = "ourtrips.server.origin"
    private static let lastSpacePrefix = "ourtrips.lastSpace."

    static var currentOrigin: String {
        get {
            let stored = UserDefaults.standard.string(forKey: originKey) ?? productionOrigin
            return normalizeOrigin(stored) ?? productionOrigin
        }
        set {
            if let normalized = normalizeOrigin(newValue) {
                UserDefaults.standard.set(normalized, forKey: originKey)
            }
        }
    }

    static func normalizeOrigin(_ raw: String) -> String? {
        var trimmed = raw.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmed.isEmpty else { return nil }
        if !trimmed.contains("://") {
            trimmed = "https://\(trimmed)"
        }
        while trimmed.hasSuffix("/") {
            trimmed.removeLast()
        }
        guard let url = URL(string: trimmed),
              let scheme = url.scheme?.lowercased(),
              (scheme == "https" || scheme == "http"),
              url.host != nil else {
            return nil
        }
        return trimmed
    }

    static func lastSpaceSlug(origin: String, userId: String) -> String? {
        UserDefaults.standard.string(forKey: "\(lastSpacePrefix)\(origin)::\(userId)")
    }

    static func setLastSpaceSlug(_ slug: String?, origin: String, userId: String) {
        let key = "\(lastSpacePrefix)\(origin)::\(userId)"
        if let slug {
            UserDefaults.standard.set(slug, forKey: key)
        } else {
            UserDefaults.standard.removeObject(forKey: key)
        }
    }
}
