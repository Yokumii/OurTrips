import CoreLocation
import Foundation
import ImageIO
import MapKit
import UIKit

/// Result of preprocessing a user-selected photo before uploading to OurTrips.
struct PreparedPhoto: Sendable {
    /// Clean JPEG with longest edge <= 2048px and EXIF GPS metadata stripped.
    let mainJPEG: Data
    /// Center-cropped 480x480 JPEG thumbnail.
    let thumbJPEG: Data
    let width: Int
    let height: Int
    /// Original shooting time from EXIF formatted as ISO 8601 with local timezone offset, if available.
    let takenAtISO: String?
    /// Original WGS-84 GPS coordinate from EXIF, if available.
    let latitude: Double?
    let longitude: Double?
}

enum PhotoPreprocessor {
    private static let maxLongEdge: CGFloat = 2048
    private static let thumbSize: CGFloat = 480

    /// Extracts EXIF timestamp & GPS, normalizes orientation, transcodes to clean JPEG (stripping GPS),
    /// and generates a 480x480 center-cropped thumbnail.
    static func prepare(rawData: Data) throws -> PreparedPhoto {
        let metadata = extractExif(from: rawData)

        guard let original = UIImage(data: rawData) else {
            throw APIError.decoding(String(localized: "无法读取所选图片"))
        }

        // Normalize orientation & resize main photo to <= 2048px on longest edge
        let mainImage = renderResized(original, maxDimension: maxLongEdge)
        guard let mainJPEG = mainImage.jpegData(compressionQuality: 0.85) else {
            throw APIError.decoding(String(localized: "JPEG 编码失败"))
        }

        // Render 480x480 center-cropped thumbnail
        let thumbImage = renderSquareThumbnail(mainImage, side: thumbSize)
        guard let thumbJPEG = thumbImage.jpegData(compressionQuality: 0.82) else {
            throw APIError.decoding(String(localized: "缩略图编码失败"))
        }

        return PreparedPhoto(
            mainJPEG: mainJPEG,
            thumbJPEG: thumbJPEG,
            width: Int(mainImage.size.width.rounded()),
            height: Int(mainImage.size.height.rounded()),
            takenAtISO: metadata.takenAtISO,
            latitude: metadata.latitude,
            longitude: metadata.longitude
        )
    }

    private struct ExtractedExif {
        let takenAtISO: String?
        let latitude: Double?
        let longitude: Double?
    }

    private static func extractExif(from data: Data) -> ExtractedExif {
        guard let source = CGImageSourceCreateWithData(data as CFData, nil),
              let props = CGImageSourceCopyPropertiesAtIndex(source, 0, nil) as? [CFString: Any] else {
            return ExtractedExif(takenAtISO: nil, latitude: nil, longitude: nil)
        }

        // Parse EXIF DateTimeOriginal ("yyyy:MM:dd HH:mm:ss") + optional OffsetTimeOriginal
        var takenAtISO: String?
        if let exif = props[kCGImagePropertyExifDictionary] as? [CFString: Any] {
            let rawDate = (exif[kCGImagePropertyExifDateTimeOriginal] as? String)
                ?? (exif[kCGImagePropertyExifDateTimeDigitized] as? String)
            let rawOffset = exif[kCGImagePropertyExifOffsetTimeOriginal] as? String
            if let rawDate {
                takenAtISO = convertExifDateToISO(rawDate, explicitOffset: rawOffset)
            }
        }

        // Parse GPS WGS-84 coordinates
        var latitude: Double?
        var longitude: Double?
        if let gps = props[kCGImagePropertyGPSDictionary] as? [CFString: Any],
           let latVal = gps[kCGImagePropertyGPSLatitude] as? Double,
           let lngVal = gps[kCGImagePropertyGPSLongitude] as? Double {
            let latRef = (gps[kCGImagePropertyGPSLatitudeRef] as? String)?.uppercased() ?? "N"
            let lngRef = (gps[kCGImagePropertyGPSLongitudeRef] as? String)?.uppercased() ?? "E"
            let signedLat = latRef == "S" ? -abs(latVal) : abs(latVal)
            let signedLng = lngRef == "W" ? -abs(lngVal) : abs(lngVal)
            if (-90...90).contains(signedLat), (-180...180).contains(signedLng) {
                latitude = signedLat
                longitude = signedLng
            }
        }

        return ExtractedExif(takenAtISO: takenAtISO, latitude: latitude, longitude: longitude)
    }

    private static func convertExifDateToISO(_ exifString: String, explicitOffset: String?) -> String? {
        let parts = exifString.trimmingCharacters(in: .whitespacesAndNewlines).split(separator: " ")
        guard parts.count >= 2 else { return nil }
        let datePart = parts[0].replacingOccurrences(of: ":", with: "-")
        let timePart = String(parts[1].prefix(8))
        guard datePart.count == 10, timePart.count >= 5 else { return nil }
        let offset: String
        if let explicitOffset, explicitOffset.count >= 5 {
            offset = explicitOffset
        } else {
            offset = GeoMath.localTimezoneOffsetString()
        }
        return "\(datePart)T\(timePart)\(offset)"
    }

    private static func renderResized(_ image: UIImage, maxDimension: CGFloat) -> UIImage {
        let size = image.size
        guard size.width > 0, size.height > 0 else { return image }
        let longest = max(size.width, size.height)
        let scaleFactor = longest > maxDimension ? maxDimension / longest : 1.0
        let targetSize = CGSize(
            width: max(1, (size.width * scaleFactor).rounded()),
            height: max(1, (size.height * scaleFactor).rounded())
        )
        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: targetSize, format: format)
        return renderer.image { _ in
            image.draw(in: CGRect(origin: .zero, size: targetSize))
        }
    }

    private static func renderSquareThumbnail(_ image: UIImage, side: CGFloat) -> UIImage {
        let size = image.size
        guard size.width > 0, size.height > 0 else { return image }
        let ratio = max(side / size.width, side / size.height)
        let drawWidth = size.width * ratio
        let drawHeight = size.height * ratio
        let origin = CGPoint(x: (side - drawWidth) / 2, y: (side - drawHeight) / 2)

        let format = UIGraphicsImageRendererFormat()
        format.scale = 1.0
        format.opaque = true
        let renderer = UIGraphicsImageRenderer(size: CGSize(width: side, height: side), format: format)
        return renderer.image { _ in
            image.draw(in: CGRect(origin: origin, size: CGSize(width: drawWidth, height: drawHeight)))
        }
    }

    /// Best-effort iOS 26 MapKit reverse geocode to pre-fill region/city and speed up place creation.
    @MainActor
    static func reverseGeocode(latitude: Double, longitude: Double) async -> (province: String, city: String, district: String) {
        let location = CLLocation(latitude: latitude, longitude: longitude)
        guard let request = MKReverseGeocodingRequest(location: location) else {
            return ("", "", "")
        }
        request.preferredLocale = AppLocale.currentLocale
        guard let item = try? await request.mapItems.first,
              let rep = item.addressRepresentations else {
            return ("", "", "")
        }
        let city = rep.cityName ?? ""
        let region = rep.regionName ?? ""
        return (region, city, "")
    }
}
