import CoreLocation
import Foundation

/// Lightweight on-demand GPS locator for the Map "定位到我的位置" utility button.
@Observable
@MainActor
final class MapLocationController: NSObject, CLLocationManagerDelegate {
    private let manager = CLLocationManager()
    private var pendingOnLocated: ((CLLocationCoordinate2D) -> Void)?
    private var pendingOnError: ((String) -> Void)?

    private(set) var isLocating = false
    private(set) var lastCoordinate: CLLocationCoordinate2D? = nil
    private(set) var hasLocatedOnce = false

    override init() {
        super.init()
        manager.delegate = self
        manager.desiredAccuracy = kCLLocationAccuracyHundredMeters
    }

    func requestCurrentLocation(
        onLocated: @escaping (CLLocationCoordinate2D) -> Void,
        onError: @escaping (String) -> Void
    ) {
        pendingOnLocated = onLocated
        pendingOnError = onError

        switch manager.authorizationStatus {
        case .authorizedWhenInUse, .authorizedAlways:
            isLocating = true
            manager.requestLocation()
        case .notDetermined:
            isLocating = true
            manager.requestWhenInUseAuthorization()
        case .denied, .restricted:
            isLocating = false
            pendingOnLocated = nil
            pendingOnError = nil
            onError(String(localized: "未开启定位权限，请在系统设置中允许访问位置"))
        @unknown default:
            isLocating = false
            pendingOnLocated = nil
            pendingOnError = nil
            onError(String(localized: "无法获取当前位置"))
        }
    }

    nonisolated func locationManagerDidChangeAuthorization(_ manager: CLLocationManager) {
        let status = manager.authorizationStatus
        Task { @MainActor [weak self] in
            guard let self, self.isLocating else { return }
            switch status {
            case .authorizedWhenInUse, .authorizedAlways:
                self.manager.requestLocation()
            case .denied, .restricted:
                self.isLocating = false
                let err = self.pendingOnError
                self.pendingOnLocated = nil
                self.pendingOnError = nil
                err?(String(localized: "未开启定位权限，请在系统设置中允许访问位置"))
            case .notDetermined:
                break
            @unknown default:
                self.isLocating = false
            }
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didUpdateLocations locations: [CLLocation]) {
        guard let coord = locations.last?.coordinate else { return }
        Task { @MainActor [weak self] in
            guard let self else { return }
            self.isLocating = false
            self.lastCoordinate = coord
            self.hasLocatedOnce = true
            let callback = self.pendingOnLocated
            self.pendingOnLocated = nil
            self.pendingOnError = nil
            callback?(coord)
        }
    }

    nonisolated func locationManager(_ manager: CLLocationManager, didFailWithError error: Error) {
        let message = error.localizedDescription
        Task { @MainActor [weak self] in
            guard let self else { return }
            self.isLocating = false
            let callback = self.pendingOnError
            self.pendingOnLocated = nil
            self.pendingOnError = nil
            callback?(String(localized: "定位失败：\(message)"))
        }
    }
}
