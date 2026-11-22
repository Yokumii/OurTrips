import Foundation

/// Build-time backend origin and last selected space per origin/user.
enum ServerConfig {
    private static let lastSpacePrefix = "ourtrips.lastSpace."

    static let currentOrigin: String = {
        guard let raw = Bundle.main.object(forInfoDictionaryKey: "OurTripsAPIOrigin") as? String,
              let origin = normalizeOrigin(raw) else {
            fatalError("Missing or invalid OURTRIPS_API_ORIGIN build setting")
        }
        #if !DEBUG
        guard origin.hasPrefix("https://") else {
            fatalError("OURTRIPS_API_ORIGIN must use HTTPS in Release builds")
        }
        #endif
        return origin
    }()

    static func normalizeOrigin(_ raw: String) -> String? {
        guard let components = URLComponents(string: raw),
              let scheme = components.scheme?.lowercased(),
              (scheme == "https" || scheme == "http"),
              let host = components.host?.lowercased(), !host.isEmpty,
              components.user == nil, components.password == nil,
              components.path.isEmpty || components.path == "/",
              components.query == nil, components.fragment == nil,
              let url = components.url, url.host != nil else {
            return nil
        }
        if let port = components.port {
            guard (1...65535).contains(port) else { return nil }
            let isDefault = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)
            if !isDefault { return "\(scheme)://\(host):\(port)" }
        }
        return "\(scheme)://\(host)"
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
