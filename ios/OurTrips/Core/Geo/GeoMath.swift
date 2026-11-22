import CoreGraphics
import CoreLocation
import Foundation

/// Geo math, route arcs, spending aggregation, and timezone-preserving date/currency formatting
/// aligned with `src/shared/geo.ts` and `docs/api.md`.
enum GeoMath {
    static let earthRadiusKm = 6371.0

    static func distanceKm(from: CLLocationCoordinate2D, to: CLLocationCoordinate2D) -> Double {
        let toRad = { (deg: Double) in deg * .pi / 180.0 }
        let dLat = toRad(to.latitude - from.latitude)
        let dLng = toRad(to.longitude - from.longitude)
        let lat1 = toRad(from.latitude)
        let lat2 = toRad(to.latitude)
        let a = pow(sin(dLat / 2), 2) + cos(lat1) * cos(lat2) * pow(sin(dLng / 2), 2)
        return earthRadiusKm * 2 * atan2(sqrt(a), sqrt(max(0, 1 - a)))
    }

    /// Generates bowed arc coordinates for flight / ferry legs (matches `buildGreatCircleArc`).
    static func greatCircleArc(
        from: CLLocationCoordinate2D,
        to: CLLocationCoordinate2D,
        steps: Int = 32
    ) -> [CLLocationCoordinate2D] {
        let dist = distanceKm(from: from, to: to)
        let arch = min(dist / 2000.0, 1.0) * 2.2
        return (0...steps).map { i in
            let t = Double(i) / Double(steps)
            let lng = from.longitude + (to.longitude - from.longitude) * t
            let lat = from.latitude + (to.latitude - from.latitude) * t + sin(t * .pi) * arch
            return CLLocationCoordinate2D(latitude: lat, longitude: lng)
        }
    }

    /// Converts GeoJSON `[longitude, latitude]` array to `CLLocationCoordinate2D` list.
    static func coordinates(from segment: RouteSegment) -> [CLLocationCoordinate2D] {
        let raw = segment.coordinates.compactMap { pair -> CLLocationCoordinate2D? in
            guard pair.count >= 2 else { return nil }
            return CLLocationCoordinate2D(latitude: pair[1], longitude: pair[0])
        }
        if segment.straight && (segment.mode == .plane || segment.mode == .ferry),
           let first = raw.first, let last = raw.last, raw.count == 2 {
            return greatCircleArc(from: first, to: last)
        }
        return raw
    }

    // MARK: - Date & Time Formatting (Preserves server dateKey & occurredAt offset!)

    static func timezoneOffsetString(for date: Date = Date(), in timeZone: TimeZone = .current) -> String {
        let seconds = timeZone.secondsFromGMT(for: date)
        let sign = seconds >= 0 ? "+" : "-"
        let absMin = abs(seconds) / 60
        return String(format: "%@%02d:%02d", sign, absMin / 60, absMin % 60)
    }

    static func localTimezoneOffsetString(for date: Date = Date()) -> String {
        timezoneOffsetString(for: date, in: .current)
    }

    /// Parses the trailing ISO 8601 timezone offset (`Z`, `±HH:mm`, `±HHmm`) into a fixed-offset `TimeZone`.
    static func extractTimeZone(from iso: String) -> TimeZone? {
        let trimmed = iso.trimmingCharacters(in: .whitespacesAndNewlines)
        guard let tIdx = trimmed.firstIndex(of: "T") else { return nil }
        let timePart = trimmed[trimmed.index(after: tIdx)...]
        if timePart.hasSuffix("Z") || timePart.hasSuffix("z") {
            return TimeZone(secondsFromGMT: 0)
        }
        guard let signIdx = timePart.lastIndex(where: { $0 == "+" || $0 == "-" }) else {
            return nil
        }
        let sign = timePart[signIdx] == "-" ? -1 : 1
        let offsetDigits = timePart[timePart.index(after: signIdx)...].replacingOccurrences(of: ":", with: "")
        guard offsetDigits.count == 4,
              let hours = Int(offsetDigits.prefix(2)),
              let minutes = Int(offsetDigits.suffix(2)),
              hours <= 14, minutes < 60 else {
            return nil
        }
        return TimeZone(secondsFromGMT: sign * (hours * 3600 + minutes * 60))
    }

    static func isoString(from date: Date, timeZone: TimeZone) -> String {
        let fmt = DateFormatter()
        fmt.calendar = Calendar(identifier: .gregorian)
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = "yyyy-MM-dd'T'HH:mm:ss"
        return fmt.string(from: date) + timezoneOffsetString(for: date, in: timeZone)
    }

    static func isoWithLocalOffset(from date: Date) -> String {
        isoString(from: date, timeZone: .current)
    }

    static func dateKey(from date: Date, in timeZone: TimeZone = .current) -> String {
        let fmt = DateFormatter()
        fmt.calendar = Calendar(identifier: .gregorian)
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.timeZone = timeZone
        fmt.dateFormat = "yyyy-MM-dd"
        return fmt.string(from: date)
    }

    static func parseDateKey(_ key: String, in timeZone: TimeZone = .current) -> Date? {
        let parts = key.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return nil }
        var comps = DateComponents()
        comps.calendar = Calendar(identifier: .gregorian)
        comps.timeZone = timeZone
        comps.year = parts[0]
        comps.month = parts[1]
        comps.day = parts[2]
        comps.hour = 12
        return comps.date
    }

    /// Parses an ISO 8601 `occurredAt` string into a local `Date` for editing controls.
    static func parseOccurredAt(_ iso: String) -> Date {
        let f1 = ISO8601DateFormatter()
        f1.formatOptions = [.withInternetDateTime, .withFractionalSeconds]
        if let d = f1.date(from: iso) { return d }
        let f2 = ISO8601DateFormatter()
        f2.formatOptions = [.withInternetDateTime]
        if let d = f2.date(from: iso) { return d }
        if let fallback = parseDateKey(String(iso.prefix(10))) { return fallback }
        return Date()
    }

    /// Extracts `HH:mm` directly from `occurredAt` without converting to device timezone.
    static func formatTimeHM(_ occurredAt: String) -> String {
        guard let tIdx = occurredAt.firstIndex(of: "T") else { return "" }
        let afterT = occurredAt[occurredAt.index(after: tIdx)...]
        guard afterT.count >= 5 else { return "" }
        return String(afterT.prefix(5))
    }

    static let englishShortMonths = ["", "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"]

    static var weekdayColumnHeaders: [String] {
        AppLocale.isChinese
            ? ["一", "二", "三", "四", "五", "六", "日"]
            : ["Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"]
    }

    static func formatMonthYear(year: Int, month: Int) -> String {
        if AppLocale.isChinese {
            return "\(year) 年 \(month) 月"
        }
        let mName = (1...12).contains(month) ? englishShortMonths[month] : "\(month)"
        return "\(mName) \(year)"
    }

    static func formatMonthLabel(month: Int) -> String {
        if AppLocale.isChinese {
            return "\(month) 月"
        }
        return (1...12).contains(month) ? englishShortMonths[month] : "\(month)"
    }

    static func formatMonthCompact(month: Int) -> String {
        if AppLocale.isChinese {
            return "\(month)月"
        }
        return (1...12).contains(month) ? englishShortMonths[month] : "\(month)"
    }

    static func formatDateZh(_ dateKey: String, includeYear: Bool = false) -> String {
        let parts = dateKey.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return dateKey }
        if AppLocale.isChinese {
            return includeYear
                ? "\(parts[0]) 年 \(parts[1]) 月 \(parts[2]) 日"
                : "\(parts[1]) 月 \(parts[2]) 日"
        }
        let mName = (1...12).contains(parts[1]) ? englishShortMonths[parts[1]] : "\(parts[1])"
        return includeYear
            ? "\(mName) \(parts[2]), \(parts[0])"
            : "\(mName) \(parts[2])"
    }

    static func formatDateRangeZh(startDate: String, endDate: String) -> String {
        let s = startDate.split(separator: "-").compactMap { Int($0) }
        let e = endDate.split(separator: "-").compactMap { Int($0) }
        guard s.count == 3 else { return startDate }
        if AppLocale.isChinese {
            if startDate == endDate {
                return "\(s[0]) 年 \(s[1]) 月 \(s[2]) 日"
            }
            guard e.count == 3 else { return startDate }
            if s[0] == e[0] && s[1] == e[1] {
                return "\(s[0]) 年 \(s[1]) 月 \(s[2])–\(e[2]) 日"
            }
            if s[0] == e[0] {
                return "\(s[0]) 年 \(s[1]) 月 \(s[2]) 日 – \(e[1]) 月 \(e[2]) 日"
            }
            return "\(s[0]).\(s[1]).\(s[2]) – \(e[0]).\(e[1]).\(e[2])"
        }
        let sm = (1...12).contains(s[1]) ? englishShortMonths[s[1]] : "\(s[1])"
        if startDate == endDate {
            return "\(sm) \(s[2]), \(s[0])"
        }
        guard e.count == 3 else { return startDate }
        let em = (1...12).contains(e[1]) ? englishShortMonths[e[1]] : "\(e[1])"
        if s[0] == e[0] && s[1] == e[1] {
            return "\(sm) \(s[2])–\(e[2]), \(s[0])"
        }
        if s[0] == e[0] {
            return "\(sm) \(s[2]) – \(em) \(e[2]), \(s[0])"
        }
        return "\(sm) \(s[2]), \(s[0]) – \(em) \(e[2]), \(e[0])"
    }

    static func weekdayShortZh(_ dateKey: String) -> String {
        let gmt = TimeZone(secondsFromGMT: 0)!
        guard let date = parseDateKey(dateKey, in: gmt) else { return "" }
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = gmt
        let weekday = cal.component(.weekday, from: date)
        let labels = AppLocale.isChinese
            ? ["", "周日", "周一", "周二", "周三", "周四", "周五", "周六"]
            : ["", "Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"]
        return (1...7).contains(weekday) ? labels[weekday] : ""
    }

    // MARK: - Currency & Spending Aggregation (Unified across Web/iOS/Android)

    /// Normalizes currency aliases (e.g. `RMB`, empty string) to canonical ISO codes (`CNY`).
    static func normalizeCurrency(_ raw: String?) -> String {
        let cleaned = (raw ?? "").trimmingCharacters(in: .whitespacesAndNewlines).uppercased()
        if cleaned.isEmpty || cleaned == "RMB" || cleaned == "¥" || cleaned == "￥" {
            return "CNY"
        }
        return cleaned
    }

    static func formatCurrency(_ amount: Double, currency: String = "CNY") -> String {
        let normalized = normalizeCurrency(currency)
        let symbols: [String: String] = [
            "CNY": "¥",
            "USD": "$",
            "EUR": "€",
            "JPY": "¥",
            "HKD": "HK$",
            "GBP": "£",
            "KRW": "₩",
        ]
        let sym = symbols[normalized] ?? "\(normalized) "
        let nf = NumberFormatter()
        nf.numberStyle = .decimal
        nf.locale = AppLocale.currentLocale
        let isInt = abs(amount.rounded() - amount) < 0.001
        nf.minimumFractionDigits = isInt ? 0 : 1
        nf.maximumFractionDigits = isInt ? 0 : 2
        let formatted = nf.string(from: NSNumber(value: amount)) ?? String(format: "%.2f", amount)
        return "\(sym)\(formatted)"
    }

    /// Computes total spending grouped by canonical currency:
    /// net bills (`expense` +, `refund` -) + `moment.cost.amount`.
    static func aggregateSpending(moments: [MomentDTO], bills: [BillDTO]) -> [(currency: String, total: Double)] {
        var map: [String: Double] = [:]
        for bill in bills {
            let cur = normalizeCurrency(bill.currency)
            let delta = bill.kind == .refund ? -bill.amount : bill.amount
            map[cur, default: 0] += delta
        }
        for moment in moments {
            if let cost = moment.cost, let amt = cost.amount, amt > 0 {
                let cur = normalizeCurrency(cost.currency)
                map[cur, default: 0] += amt
            }
        }
        return map
            .map { (currency: $0.key, total: $0.value) }
            .sorted { lhs, rhs in
                if lhs.currency == "CNY", rhs.currency != "CNY", lhs.total > 0 { return true }
                if rhs.currency == "CNY", lhs.currency != "CNY", rhs.total > 0 { return false }
                if lhs.total != rhs.total { return lhs.total > rhs.total }
                return lhs.currency < rhs.currency
            }
    }

    static func formatSpendingSummary(_ totals: [(currency: String, total: Double)]) -> String {
        totals
            .filter { $0.total > 0.004 }
            .map { formatCurrency($0.total, currency: $0.currency) }
            .joined(separator: " · ")
    }

    static func stripCitySuffix(_ name: String) -> String {
        let suffixes = ["特别行政区", "自治州", "地区", "市", "盟"]
        for suffix in suffixes where name.hasSuffix(suffix) {
            return String(name.dropLast(suffix.count))
        }
        return name
    }

    /// Formats latitude/longitude with proper hemisphere suffixes (`°N`/`°S`, `°E`/`°W`).
    static func formatCoordinate(latitude: Double, longitude: Double) -> String {
        let latDir = latitude >= 0 ? "N" : "S"
        let lngDir = longitude >= 0 ? "E" : "W"
        return String(format: "%.4f°%@, %.4f°%@", abs(latitude), latDir, abs(longitude), lngDir)
    }

    /// Shortest Euclidean distance from point `p` to line segment `a`–`b` in screen space.
    static func pointToSegmentDistance(_ p: CGPoint, _ a: CGPoint, _ b: CGPoint) -> CGFloat {
        let dx = b.x - a.x
        let dy = b.y - a.y
        let lenSq = dx * dx + dy * dy
        if lenSq <= 0.0001 {
            return hypot(p.x - a.x, p.y - a.y)
        }
        let t = max(0, min(1, ((p.x - a.x) * dx + (p.y - a.y) * dy) / lenSq))
        let projX = a.x + t * dx
        let projY = a.y + t * dy
        return hypot(p.x - projX, p.y - projY)
    }

    /// Initial compass bearing in degrees clockwise from true north (`0..<360`).
    static func bearingDegrees(from: CLLocationCoordinate2D, to: CLLocationCoordinate2D) -> Double {
        let lat1 = from.latitude * .pi / 180.0
        let lat2 = to.latitude * .pi / 180.0
        let dLng = (to.longitude - from.longitude) * .pi / 180.0
        let y = sin(dLng) * cos(lat2)
        let x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLng)
        let rad = atan2(y, x)
        let deg = rad * 180.0 / .pi
        return (deg + 360.0).truncatingRemainder(dividingBy: 360.0)
    }

    /// 1-based day index of `dateKey` relative to `startDate` (`YYYY-MM-DD`).
    static func tripDayNumber(dateKey: String, startDate: String) -> Int {
        let gmt = TimeZone(secondsFromGMT: 0)!
        guard let start = parseDateKey(startDate, in: gmt),
              let current = parseDateKey(dateKey, in: gmt) else {
            return 1
        }
        let days = Int((current.timeIntervalSince(start) / 86_400.0).rounded()) + 1
        return max(1, days)
    }

    /// Strips parenthetical branch suffixes for compact map labels, matching Web `getShortPlaceName`.
    static func shortPlaceName(_ name: String) -> String {
        let stripped = name
            .replacingOccurrences(of: "[（(][^（）()]*[）)]", with: " ", options: .regularExpression)
            .replacingOccurrences(of: "\\s+", with: " ", options: .regularExpression)
            .trimmingCharacters(in: .whitespacesAndNewlines)
        return stripped.isEmpty ? name : stripped
    }
}
