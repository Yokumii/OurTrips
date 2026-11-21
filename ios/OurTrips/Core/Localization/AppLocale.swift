import Foundation

/// Centralized system-language & locale helper so dynamic Swift strings, dates,
/// numbers, reverse geocoding, and Mapbox basemap labels all adapt seamlessly
/// to iOS system language and per-app language preferences.
enum AppLocale {
    /// Active bundle localization chosen by iOS (respects System Language,
    /// Settings -> OurTrips -> Language, and `-AppleLanguages`).
    static var preferredLanguageIdentifier: String {
        Bundle.main.preferredLocalizations.first
            ?? Locale.preferredLanguages.first
            ?? Locale.autoupdatingCurrent.identifier
    }

    static var isChinese: Bool {
        preferredLanguageIdentifier.lowercased().hasPrefix("zh")
    }

    static var currentLocale: Locale {
        Locale(identifier: preferredLanguageIdentifier)
    }

    /// Mapbox Standard / Streets v8 BCP-47 language code derived from the active system/app language.
    static var mapboxLanguageCode: String {
        let lower = preferredLanguageIdentifier.lowercased()
        if lower.hasPrefix("zh") {
            if lower.contains("hant") || lower.contains("tw") || lower.contains("hk") || lower.contains("mo") {
                return "zh-Hant"
            }
            return "zh-Hans"
        }
        let supportedPrefixes = ["en", "ja", "ko", "fr", "de", "es", "it", "pt", "ru", "ar", "vi"]
        for code in supportedPrefixes where lower == code || lower.hasPrefix("\(code)-") || lower.hasPrefix("\(code)_") {
            return code
        }
        return "en"
    }

    /// Mapbox worldview code matching user locale/region (`"CN"` for Simplified Chinese or China mainland region).
    static var mapboxWorldview: String? {
        if mapboxLanguageCode == "zh-Hans" || Locale.autoupdatingCurrent.region?.identifier == "CN" {
            return "CN"
        }
        return nil
    }
}
