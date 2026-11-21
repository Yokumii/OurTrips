import CryptoKit
import Foundation

/// Persists one SpaceSnapshotDTO per `(origin, userId, spaceSlug)` namespace for instant cold start.
actor SnapshotCache {
    static let shared = SnapshotCache()

    private let fm = FileManager.default
    private let encoder = JSONEncoder()
    private let decoder = JSONDecoder()

    private var baseDirectory: URL {
        let caches = fm.urls(for: .cachesDirectory, in: .userDomainMask).first!
        return caches.appendingPathComponent("OurTripsSnapshots", isDirectory: true)
    }

    private func hashed(_ input: String) -> String {
        let digest = SHA256.hash(data: Data(input.utf8))
        return digest.prefix(16).map { String(format: "%02x", $0) }.joined()
    }

    private func fileURL(origin: String, userId: String, spaceSlug: String) -> URL {
        let userDir = baseDirectory.appendingPathComponent(hashed("\(origin)::\(userId)"), isDirectory: true)
        return userDir.appendingPathComponent("\(hashed(spaceSlug)).json")
    }

    func load(origin: String, userId: String, spaceSlug: String) -> SpaceSnapshotDTO? {
        let url = fileURL(origin: origin, userId: userId, spaceSlug: spaceSlug)
        guard let data = try? Data(contentsOf: url) else { return nil }
        return try? decoder.decode(SpaceSnapshotDTO.self, from: data)
    }

    func save(_ snapshot: SpaceSnapshotDTO, origin: String, userId: String, spaceSlug: String) {
        let url = fileURL(origin: origin, userId: userId, spaceSlug: spaceSlug)
        let dir = url.deletingLastPathComponent()
        try? fm.createDirectory(at: dir, withIntermediateDirectories: true)
        if let data = try? encoder.encode(snapshot) {
            try? data.write(to: url, options: .atomic)
        }
    }

    func removeSpace(origin: String, userId: String, spaceSlug: String) {
        let url = fileURL(origin: origin, userId: userId, spaceSlug: spaceSlug)
        try? fm.removeItem(at: url)
    }

    func clearUser(origin: String, userId: String) {
        let userDir = baseDirectory.appendingPathComponent(hashed("\(origin)::\(userId)"), isDirectory: true)
        try? fm.removeItem(at: userDir)
    }

    func clearAll() {
        try? fm.removeItem(at: baseDirectory)
    }
}
