import Foundation

/// Chinese statutory holiday and adjusted workday lookup (2023–2026),
/// ported from `src/client/lib/china-calendar.ts`.
struct ChinaCalendarDay: Sendable, Hashable {
    enum Kind: Sendable, Hashable {
        case dayOff
        case workday
    }
    let kind: Kind
    let name: String

    var badgeText: String {
        kind == .dayOff ? String(localized: "休") : String(localized: "班")
    }

    var localizedName: String {
        switch name {
        case "元旦": String(localized: "元旦")
        case "新春": String(localized: "新春")
        case "清明": String(localized: "清明")
        case "五一": String(localized: "五一")
        case "端午": String(localized: "端午")
        case "中秋": String(localized: "中秋")
        case "国庆": String(localized: "国庆")
        case "中秋、国庆": String(localized: "中秋、国庆")
        case "国庆、中秋": String(localized: "国庆、中秋")
        default: name
        }
    }

    var descriptionText: String {
        kind == .dayOff
            ? String(localized: "\(localizedName)假期")
            : String(localized: "\(localizedName)调休上班")
    }
}

enum ChinaCalendar {
    private struct Period {
        let name: String
        let start: String
        let end: String
        let workdays: [String]
    }

    private static let periods: [Period] = [
        // 2023
        Period(name: "元旦", start: "2022-12-31", end: "2023-01-02", workdays: []),
        Period(name: "新春", start: "2023-01-21", end: "2023-01-27", workdays: ["2023-01-28", "2023-01-29"]),
        Period(name: "清明", start: "2023-04-05", end: "2023-04-05", workdays: []),
        Period(name: "五一", start: "2023-04-29", end: "2023-05-03", workdays: ["2023-04-23", "2023-05-06"]),
        Period(name: "端午", start: "2023-06-22", end: "2023-06-24", workdays: ["2023-06-25"]),
        Period(name: "中秋、国庆", start: "2023-09-29", end: "2023-10-06", workdays: ["2023-10-07", "2023-10-08"]),
        // 2024
        Period(name: "元旦", start: "2023-12-30", end: "2024-01-01", workdays: []),
        Period(name: "新春", start: "2024-02-10", end: "2024-02-17", workdays: ["2024-02-04", "2024-02-18"]),
        Period(name: "清明", start: "2024-04-04", end: "2024-04-06", workdays: ["2024-04-07"]),
        Period(name: "五一", start: "2024-05-01", end: "2024-05-05", workdays: ["2024-04-28", "2024-05-11"]),
        Period(name: "端午", start: "2024-06-08", end: "2024-06-10", workdays: []),
        Period(name: "中秋", start: "2024-09-15", end: "2024-09-17", workdays: ["2024-09-14"]),
        Period(name: "国庆", start: "2024-10-01", end: "2024-10-07", workdays: ["2024-09-29", "2024-10-12"]),
        // 2025
        Period(name: "元旦", start: "2025-01-01", end: "2025-01-01", workdays: []),
        Period(name: "新春", start: "2025-01-28", end: "2025-02-04", workdays: ["2025-01-26", "2025-02-08"]),
        Period(name: "清明", start: "2025-04-04", end: "2025-04-06", workdays: []),
        Period(name: "五一", start: "2025-05-01", end: "2025-05-05", workdays: ["2025-04-27"]),
        Period(name: "端午", start: "2025-05-31", end: "2025-06-02", workdays: []),
        Period(name: "国庆、中秋", start: "2025-10-01", end: "2025-10-08", workdays: ["2025-09-28", "2025-10-11"]),
        // 2026
        Period(name: "元旦", start: "2026-01-01", end: "2026-01-03", workdays: ["2026-01-04"]),
        Period(name: "新春", start: "2026-02-15", end: "2026-02-23", workdays: ["2026-02-14", "2026-02-28"]),
        Period(name: "清明", start: "2026-04-04", end: "2026-04-06", workdays: []),
        Period(name: "五一", start: "2026-05-01", end: "2026-05-05", workdays: ["2026-05-09"]),
        Period(name: "端午", start: "2026-06-19", end: "2026-06-21", workdays: []),
        Period(name: "中秋", start: "2026-09-25", end: "2026-09-27", workdays: []),
        Period(name: "国庆", start: "2026-10-01", end: "2026-10-07", workdays: ["2026-09-20", "2026-10-10"]),
    ]

    private static let lookup: [String: ChinaCalendarDay] = {
        var result: [String: ChinaCalendarDay] = [:]
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let fmt = DateFormatter()
        fmt.calendar = cal
        fmt.timeZone = cal.timeZone
        fmt.locale = Locale(identifier: "en_US_POSIX")
        fmt.dateFormat = "yyyy-MM-dd"

        for period in periods {
            if let s = fmt.date(from: period.start), let e = fmt.date(from: period.end) {
                var cur = s
                while cur <= e {
                    result[fmt.string(from: cur)] = ChinaCalendarDay(kind: .dayOff, name: period.name)
                    guard let next = cal.date(byAdding: .day, value: 1, to: cur) else { break }
                    cur = next
                }
            }
            for w in period.workdays {
                result[w] = ChinaCalendarDay(kind: .workday, name: period.name)
            }
        }
        return result
    }()

    static func day(for dateKey: String) -> ChinaCalendarDay? {
        lookup[dateKey]
    }
}
