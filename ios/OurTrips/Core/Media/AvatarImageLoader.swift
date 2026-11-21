import Foundation
import UIKit

/// Resolves automatic avatar URLs from user email addresses (currently numeric QQ emails).
enum AvatarResolver {
    private static let qqEmailRegex = try! NSRegularExpression(
        pattern: "^([1-9]\\d{4,10})@qq\\.com$",
        options: [.caseInsensitive]
    )

    /// Extracts pure numeric QQ number from `<qq>@qq.com`, or returns `nil` for non-QQ / alias emails.
    static func qqNumber(from email: String?) -> String? {
        guard let raw = email?.trimmingCharacters(in: .whitespacesAndNewlines), !raw.isEmpty else {
            return nil
        }
        let range = NSRange(raw.startIndex..<raw.endIndex, in: raw)
        guard let match = qqEmailRegex.firstMatch(in: raw, range: range),
              match.numberOfRanges > 1,
              let numRange = Range(match.range(at: 1), in: raw) else {
            return nil
        }
        return String(raw[numRange])
    }

    static func qqAvatarURL(for email: String?, size: Int = 640) -> URL? {
        guard let qq = qqNumber(from: email) else { return nil }
        return URL(string: "https://q1.qlogo.cn/g?b=qq&nk=\(qq)&s=\(size)")
    }
}

/// Thread-safe synchronous memory cache shared by SwiftUI views and `AvatarImageLoader`
/// so avatars never flicker when scrolling or switching tabs.
private final class AvatarMemoryStore: @unchecked Sendable {
    static let shared = AvatarMemoryStore()

    private let cache = NSCache<NSString, UIImage>()

    init() {
        cache.countLimit = 128
        cache.totalCostLimit = 24 * 1024 * 1024
    }

    func image(forKey key: String) -> UIImage? {
        cache.object(forKey: key as NSString)
    }

    func store(_ image: UIImage, forKey key: String) {
        let cost = Int(image.size.width * image.size.height * image.scale * 4)
        cache.setObject(image, forKey: key as NSString, cost: max(cost, 1))
    }

    func clear() {
        cache.removeAllObjects()
    }
}

/// Cached QQ avatar loader with:
/// - L1 in-memory `NSCache` (instant synchronous reads for SwiftUI)
/// - L2 persistent disk cache (`Caches/OurTripsAvatars/`) with 7-day TTL and stale-on-error fallback
/// - In-flight request deduplication and 30-minute negative failure caching
actor AvatarImageLoader {
    static let shared = AvatarImageLoader()

    /// Cached avatars stay fresh for 7 days before refreshing from `qlogo.cn`.
    static let cacheTTL: TimeInterval = 7 * 24 * 60 * 60
    /// Failed fetches are negatively cached for 30 minutes to avoid repeated retries on scroll.
    private static let failureTTL: TimeInterval = 30 * 60

    private let fm = FileManager.default
    private let session: URLSession
    private var inFlight: [String: Task<UIImage?, Never>] = [:]
    private var failedAt: [String: Date] = [:]

    init() {
        let config = URLSessionConfiguration.default
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.timeoutIntervalForRequest = 10
        config.timeoutIntervalForResource = 15
        config.urlCache = nil
        self.session = URLSession(configuration: config)
    }

    /// Instant synchronous memory lookup for SwiftUI views.
    nonisolated static func cachedImage(for email: String?) -> UIImage? {
        guard let qq = AvatarResolver.qqNumber(from: email) else { return nil }
        return AvatarMemoryStore.shared.image(forKey: qq)
    }

    private var cacheDirectory: URL {
        fm.urls(for: .cachesDirectory, in: .userDomainMask).first!
            .appendingPathComponent("OurTripsAvatars", isDirectory: true)
    }

    private func diskFileURL(for qq: String) -> URL {
        cacheDirectory.appendingPathComponent("qq-\(qq).img")
    }

    func clearAll() {
        AvatarMemoryStore.shared.clear()
        failedAt.removeAll()
        try? fm.removeItem(at: cacheDirectory)
    }

    /// Loads the avatar image for `email` if it resolves to a numeric QQ account.
    /// Returns immediately from memory or fresh disk cache without hitting the network.
    func load(email: String?) async -> UIImage? {
        guard let qq = AvatarResolver.qqNumber(from: email) else { return nil }

        #if DEBUG
        if UITestSupport.isEnabled {
            return nil
        }
        #endif

        if let mem = AvatarMemoryStore.shared.image(forKey: qq) {
            return mem
        }

        let fileURL = diskFileURL(for: qq)
        var staleDiskImage: UIImage? = nil

        if fm.fileExists(atPath: fileURL.path) {
            let attrs = try? fm.attributesOfItem(atPath: fileURL.path)
            let mtime = attrs?[.modificationDate] as? Date
            if let data = try? Data(contentsOf: fileURL), let img = UIImage(data: data) {
                if let mtime, Date().timeIntervalSince(mtime) < Self.cacheTTL {
                    AvatarMemoryStore.shared.store(img, forKey: qq)
                    return img
                }
                staleDiskImage = img
            }
        }

        if let lastFailure = failedAt[qq], Date().timeIntervalSince(lastFailure) < Self.failureTTL {
            if let staleDiskImage {
                AvatarMemoryStore.shared.store(staleDiskImage, forKey: qq)
            }
            return staleDiskImage
        }

        if let existing = inFlight[qq] {
            return await existing.value
        }

        let fallbackImage = staleDiskImage
        let targetDir = cacheDirectory
        let targetFile = fileURL
        let urlSession = session

        let task = Task<UIImage?, Never> {
            guard let url = URL(string: "https://q1.qlogo.cn/g?b=qq&nk=\(qq)&s=640") else {
                return fallbackImage
            }
            var req = URLRequest(url: url)
            req.setValue("image/*", forHTTPHeaderField: "Accept")

            guard let (data, response) = try? await urlSession.data(for: req),
                  let http = response as? HTTPURLResponse,
                  (200...299).contains(http.statusCode),
                  let image = UIImage(data: data) else {
                return nil
            }

            try? FileManager.default.createDirectory(at: targetDir, withIntermediateDirectories: true)
            try? data.write(to: targetFile, options: .atomic)
            return image
        }

        inFlight[qq] = task
        let fetched = await task.value
        inFlight[qq] = nil

        if let fetched {
            failedAt.removeValue(forKey: qq)
            AvatarMemoryStore.shared.store(fetched, forKey: qq)
            return fetched
        }

        failedAt[qq] = Date()
        if let staleDiskImage {
            AvatarMemoryStore.shared.store(staleDiskImage, forKey: qq)
            return staleDiskImage
        }
        return nil
    }
}
