import CryptoKit
import SwiftUI
import UIKit
import WebKit

/// Loaded media payload supporting both raster images (JPEG/PNG/WebP) and demo SVGs.
enum LoadedMedia: Sendable {
    case image(UIImage)
    case svg(String)
}

/// Authenticated media loader with memory + disk cache isolated by `(origin, userId, spaceSlug)`.
actor AuthenticatedImageLoader {
    static let shared = AuthenticatedImageLoader()

    private let memoryImages = NSCache<NSString, UIImage>()
    private var memorySVGs: [String: String] = [:]
    private var inFlight: [String: Task<LoadedMedia?, Never>] = [:]
    private let fm = FileManager.default
    private let session: URLSession
    private var onUnauthorized: (@Sendable () async -> Void)?

    private(set) var origin: String = ServerConfig.currentOrigin
    private(set) var userId: String = "anon"
    private(set) var spaceSlug: String = "default"
    private(set) var bearerToken: String?

    init() {
        let config = URLSessionConfiguration.default
        config.httpShouldSetCookies = false
        config.httpCookieAcceptPolicy = .never
        config.urlCache = nil
        #if DEBUG
        UITestSupport.installIfNeeded(on: config)
        #endif
        self.session = URLSession(configuration: config)
        memoryImages.countLimit = 220
        memoryImages.totalCostLimit = 90 * 1024 * 1024
    }

    func setUnauthorizedHandler(_ handler: (@Sendable () async -> Void)?) {
        self.onUnauthorized = handler
    }

    func clearToken() {
        self.bearerToken = nil
    }

    private func notifyUnauthorizedIfCurrent(token: String?) async {
        guard let token, !token.isEmpty, token == bearerToken, let handler = onUnauthorized else { return }
        await handler()
    }

    func configure(origin: String, userId: String, spaceSlug: String, token: String?) {
        let changedNamespace = self.origin != origin || self.userId != userId || self.spaceSlug != spaceSlug
        self.origin = origin
        self.userId = userId
        self.spaceSlug = spaceSlug
        self.bearerToken = token
        if changedNamespace {
            memoryImages.removeAllObjects()
            memorySVGs.removeAll()
        }
    }

    func clearNamespace(origin: String, userId: String, spaceSlug: String? = nil) {
        memoryImages.removeAllObjects()
        memorySVGs.removeAll()
        if let spaceSlug {
            let dir = namespaceDirectory(origin: origin, userId: userId, spaceSlug: spaceSlug)
            try? fm.removeItem(at: dir)
        } else {
            let dir = userDirectory(origin: origin, userId: userId)
            try? fm.removeItem(at: dir)
        }
    }

    func clearAll() {
        memoryImages.removeAllObjects()
        memorySVGs.removeAll()
        try? fm.removeItem(at: baseDirectory)
    }

    private var baseDirectory: URL {
        fm.urls(for: .cachesDirectory, in: .userDomainMask).first!
            .appendingPathComponent("OurTripsMedia", isDirectory: true)
    }

    private func hashed(_ text: String) -> String {
        SHA256.hash(data: Data(text.utf8)).prefix(16).map { String(format: "%02x", $0) }.joined()
    }

    private func userDirectory(origin: String, userId: String) -> URL {
        baseDirectory.appendingPathComponent(hashed("\(origin)::\(userId)"), isDirectory: true)
    }

    private func namespaceDirectory(origin: String, userId: String, spaceSlug: String) -> URL {
        userDirectory(origin: origin, userId: userId)
            .appendingPathComponent(hashed(spaceSlug), isDirectory: true)
    }

    private func resolveURL(relativePath: String) -> URL? {
        if relativePath.hasPrefix("http://") || relativePath.hasPrefix("https://") {
            return URL(string: relativePath)
        }
        return URL(string: origin + (relativePath.hasPrefix("/") ? relativePath : "/\(relativePath)"))
    }

    func load(path: String, mimeTypeHint: String? = nil) async -> LoadedMedia? {
        let cacheKey = "\(origin)|\(userId)|\(spaceSlug)|\(path)"
        if let img = memoryImages.object(forKey: cacheKey as NSString) {
            return .image(img)
        }
        if let svg = memorySVGs[cacheKey] {
            return .svg(svg)
        }

        if let existing = inFlight[cacheKey] {
            return await existing.value
        }

        let currentOrigin = origin
        let currentUserId = userId
        let currentSlug = spaceSlug
        let currentToken = bearerToken

        let task = Task<LoadedMedia?, Never> {
            let dir = namespaceDirectory(origin: currentOrigin, userId: currentUserId, spaceSlug: currentSlug)
            let fileName = hashed(path)
            let dataFile = dir.appendingPathComponent(fileName)
            let svgFile = dir.appendingPathComponent("\(fileName).svg")

            // Check disk cache
            if let svgStr = try? String(contentsOf: svgFile, encoding: .utf8) {
                return .svg(svgStr)
            }
            if let cachedData = try? Data(contentsOf: dataFile), let img = UIImage(data: cachedData) {
                return .image(img)
            }

            guard let url = resolveURL(relativePath: path) else { return nil }
            var req = URLRequest(url: url)
            if let currentToken, !currentToken.isEmpty {
                req.setValue("Bearer \(currentToken)", forHTTPHeaderField: "Authorization")
            }

            guard let (data, response) = try? await session.data(for: req),
                  let http = response as? HTTPURLResponse else {
                return nil
            }

            if http.statusCode == 401 {
                await self.notifyUnauthorizedIfCurrent(token: currentToken)
                return nil
            }

            guard (200...299).contains(http.statusCode) else {
                return nil
            }

            let contentType = (http.value(forHTTPHeaderField: "Content-Type") ?? mimeTypeHint ?? "").lowercased()
            let looksSVG = contentType.contains("svg") ||
                (String(data: data.prefix(200), encoding: .utf8)?.contains("<svg") == true)

            try? fm.createDirectory(at: dir, withIntermediateDirectories: true)

            if looksSVG, let svgString = String(data: data, encoding: .utf8) {
                try? data.write(to: svgFile, options: .atomic)
                return .svg(svgString)
            }

            if let image = UIImage(data: data) {
                try? data.write(to: dataFile, options: .atomic)
                return .image(image)
            }
            return nil
        }

        inFlight[cacheKey] = task
        let result = await task.value
        inFlight[cacheKey] = nil

        if let result {
            switch result {
            case .image(let img):
                let cost = Int(img.size.width * img.size.height * img.scale * 4)
                memoryImages.setObject(img, forKey: cacheKey as NSString, cost: max(cost, 1))
            case .svg(let svg):
                memorySVGs[cacheKey] = svg
            }
        }
        return result
    }
}

// MARK: - SwiftUI Authenticated Image View (Raster + SVG)

struct AuthenticatedImageView: View {
    let path: String
    var mimeTypeHint: String? = nil
    var contentMode: ContentMode = .fill
    var placeholderColor: Color = OTTheme.inlineFill
    var showsPlaceholderChrome: Bool = true

    @State private var loaded: LoadedMedia?
    @State private var failed = false

    var body: some View {
        ZStack {
            placeholderColor
            switch loaded {
            case .image(let uiImage):
                Image(uiImage: uiImage)
                    .resizable()
                    .aspectRatio(contentMode: contentMode)
            case .svg(let svgMarkup):
                SVGCanvasWebView(svgMarkup: svgMarkup, contentMode: contentMode)
                    .allowsHitTesting(false)
            case nil:
                if showsPlaceholderChrome {
                    if failed {
                        Image(systemName: "photo")
                            .font(.callout)
                            .foregroundStyle(OTTheme.inkTertiary)
                    } else {
                        ProgressView()
                            .controlSize(.small)
                            .tint(OTTheme.inkTertiary)
                    }
                }
            }
        }
        .task(id: path) {
            failed = false
            let result = await AuthenticatedImageLoader.shared.load(path: path, mimeTypeHint: mimeTypeHint)
            loaded = result
            if result == nil {
                failed = true
            }
        }
    }
}

/// Lightweight read-only WKWebView for rendering `seed-demo` `image/svg+xml` cards cleanly on iOS.
private struct SVGCanvasWebView: UIViewRepresentable {
    let svgMarkup: String
    let contentMode: ContentMode

    func makeUIView(context: Context) -> WKWebView {
        let config = WKWebViewConfiguration()
        let webView = WKWebView(frame: .zero, configuration: config)
        webView.isOpaque = false
        webView.backgroundColor = .clear
        webView.scrollView.isScrollEnabled = false
        webView.isUserInteractionEnabled = false
        return webView
    }

    func updateUIView(_ webView: WKWebView, context: Context) {
        let fit = contentMode == .fill ? "cover" : "contain"
        let html = """
        <!doctype html>
        <html><head><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1">
        <style>
        html,body{margin:0;padding:0;width:100%;height:100%;overflow:hidden;background:transparent;display:flex;align-items:center;justify-content:center;}
        svg{width:100%;height:100%;object-fit:\(fit);display:block;}
        </style></head><body>\(svgMarkup)</body></html>
        """
        webView.loadHTMLString(html, baseURL: nil)
    }
}
