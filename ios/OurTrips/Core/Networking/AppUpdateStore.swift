import Foundation
import OSLog
import Observation

struct AppVersion: Comparable, Sendable {
    let components: [Int]

    init?(_ value: String) {
        let normalized = value.hasPrefix("v") ? String(value.dropFirst()) : value
        let parts = normalized.split(separator: ".", omittingEmptySubsequences: false)
        guard parts.count == 3 else { return nil }
        var numbers: [Int] = []
        for part in parts {
            guard !part.isEmpty, part.utf8.allSatisfy({ (48...57).contains($0) }),
                part.count == 1 || part.first != "0", let number = Int(part)
            else { return nil }
            numbers.append(number)
        }
        components = numbers
    }

    var description: String { components.map(String.init).joined(separator: ".") }

    static func < (lhs: AppVersion, rhs: AppVersion) -> Bool {
        lhs.components.lexicographicallyPrecedes(rhs.components)
    }
}

struct AppRelease: Codable, Identifiable, Sendable {
    struct Asset: Codable, Sendable {
        let name: String
        let state: String
    }

    let tagName: String
    let body: String?
    let htmlURL: URL
    let publishedAt: String
    let draft: Bool
    let prerelease: Bool
    let assets: [Asset]

    var id: String { tagName }

    enum CodingKeys: String, CodingKey {
        case tagName = "tag_name"
        case body
        case htmlURL = "html_url"
        case publishedAt = "published_at"
        case draft, prerelease, assets
    }

    var publishedDate: Date? {
        if let date = try? Date.ISO8601FormatStyle().parse(publishedAt) {
            return date
        }
        return try? Date.ISO8601FormatStyle(includingFractionalSeconds: true).parse(publishedAt)
    }

    func validatedVersion() throws -> AppVersion {
        guard let version = AppVersion(tagName), !draft, !prerelease,
            htmlURL.absoluteString == "https://github.com/Yokumii/OurTrips/releases/tag/\(tagName)",
            publishedDate != nil,
            assets.contains(where: { $0.name == "OurTrips-unsigned.ipa" && $0.state == "uploaded" })
        else {
            throw AppUpdateError.invalidRelease
        }
        return version
    }
}

private enum AppUpdateError: LocalizedError {
    case invalidRelease
    case invalidInstalledVersion
    case http(Int)
    case sourcesFailed(String, String)

    var errorDescription: String? {
        switch self {
        case .invalidRelease:
            String(localized: "更新信息无效或尚未提供 iOS 安装包")
        case .invalidInstalledVersion:
            String(localized: "当前应用版本号无效")
        case .http(404):
            String(localized: "尚无可用的正式版本")
        case .http(let status):
            String(localized: "请求失败（HTTP \(status)）")
        case .sourcesFailed(let primary, let github):
            String(localized: "检查更新失败。更新服务：\(primary)；GitHub：\(github)")
        }
    }
}

@Observable
@MainActor
final class AppUpdateStore {
    private static let automaticKey = "appUpdates.automatic"
    private static let checkedKey = "appUpdates.lastCheckedAt"
    private static let skippedKey = "appUpdates.skippedVersion"
    private static let logger = Logger(subsystem: "cn.yokumi.ourtrips", category: "AppUpdates")

    let installedVersion = Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? ""
    let installedBuild = Bundle.main.object(forInfoDictionaryKey: "CFBundleVersion") as? String ?? ""

    var automaticChecksEnabled: Bool {
        didSet {
            defaults.set(automaticChecksEnabled, forKey: Self.automaticKey)
            if !automaticChecksEnabled { pendingAutomaticRelease = nil }
        }
    }
    private(set) var isChecking = false
    private(set) var lastCheckedAt: Date?
    private(set) var lastError: String?
    private(set) var availableRelease: AppRelease?
    var pendingAutomaticRelease: AppRelease?

    @ObservationIgnored private let defaults = UserDefaults.standard
    @ObservationIgnored private var didCheckOnLaunch = false

    init() {
        automaticChecksEnabled = UserDefaults.standard.object(forKey: Self.automaticKey) as? Bool ?? true
        lastCheckedAt = UserDefaults.standard.object(forKey: Self.checkedKey) as? Date
    }

    func checkOnLaunch(origin: String) async {
        guard !didCheckOnLaunch else { return }
        didCheckOnLaunch = true
        guard automaticChecksEnabled else { return }
        if let lastCheckedAt, Date().timeIntervalSince(lastCheckedAt) < 24 * 60 * 60 { return }
        await check(origin: origin, automatically: true)
    }

    func check(origin: String, automatically: Bool = false) async {
        guard !isChecking else { return }
        isChecking = true
        lastError = nil
        availableRelease = nil
        pendingAutomaticRelease = nil
        defer { isChecking = false }

        do {
            guard let current = AppVersion(installedVersion) else {
                throw AppUpdateError.invalidInstalledVersion
            }
            let (release, version) = try await fetchLatestRelease(origin: origin)
            let checkedAt = Date()
            lastCheckedAt = checkedAt
            defaults.set(checkedAt, forKey: Self.checkedKey)
            guard version > current else { return }
            availableRelease = release
            if automatically, defaults.string(forKey: Self.skippedKey) != version.description,
                automaticChecksEnabled
            {
                pendingAutomaticRelease = release
            }
        } catch is CancellationError {
            return
        } catch {
            lastError = error.localizedDescription
            Self.logger.error("Update check failed: \(error.localizedDescription, privacy: .public)")
        }
    }

    func skip(_ release: AppRelease) {
        if let version = AppVersion(release.tagName) {
            defaults.set(version.description, forKey: Self.skippedKey)
        }
        pendingAutomaticRelease = nil
    }

    private func fetchLatestRelease(origin: String) async throws -> (AppRelease, AppVersion) {
        let config = URLSessionConfiguration.ephemeral
        config.timeoutIntervalForRequest = 8
        config.timeoutIntervalForResource = 12
        config.httpShouldSetCookies = false
        #if DEBUG
            UITestSupport.installIfNeeded(on: config)
        #endif
        let session = URLSession(configuration: config)
        defer { session.invalidateAndCancel() }

        do {
            guard let primaryURL = URL(string: origin + "/api/updates/ios") else {
                throw APIError.invalidURL
            }
            return try await fetchRelease(primaryURL, session: session)
        } catch {
            try Task.checkCancellation()
            let primaryError = error.localizedDescription
            Self.logger.warning("Update service failed, trying GitHub: \(primaryError, privacy: .public)")
            do {
                let githubURL = URL(string: "https://api.github.com/repos/Yokumii/OurTrips/releases/latest")!
                return try await fetchRelease(githubURL, session: session)
            } catch {
                try Task.checkCancellation()
                throw AppUpdateError.sourcesFailed(primaryError, error.localizedDescription)
            }
        }
    }

    private func fetchRelease(_ url: URL, session: URLSession) async throws -> (AppRelease, AppVersion) {
        var request = URLRequest(url: url)
        request.setValue("application/vnd.github+json", forHTTPHeaderField: "Accept")
        request.setValue("2022-11-28", forHTTPHeaderField: "X-GitHub-Api-Version")
        let (data, response) = try await session.data(for: request)
        guard let http = response as? HTTPURLResponse else {
            throw AppUpdateError.invalidRelease
        }
        guard (200...299).contains(http.statusCode) else {
            throw AppUpdateError.http(http.statusCode)
        }
        let release = try JSONDecoder().decode(AppRelease.self, from: data)
        return (release, try release.validatedVersion())
    }
}
