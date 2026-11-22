import CoreLocation
import SwiftUI
import UIKit

/// Annual & All-Time ("人生") Review tab harmonizing OurTrips Web's warm editorial design
/// with native iOS mobile ergonomics:
/// Tight-fitting photo-collage cutout giant title, editorial stat grid (multi-currency),
/// refined 365-day wall with trip bands, multi-layout highlight collage cards,
/// auto-fitted interactive footprint map with flight arcs & place dots,
/// 2-column cover-photo trip cards with white route silhouettes,
/// double-bordered serif restaurant food menu with circular plates,
/// organization contribution bars, and full-content native `ImageRenderer` long-image export.
struct ReviewTabView: View {
    @Environment(AppState.self) private var appState

    private struct ExportedSharePayload: Identifiable {
        let id = UUID()
        let image: UIImage
    }

    @State private var selectedYear: Int? = nil // nil = 人生
    @State private var highlightedCityId: String? = nil
    @State private var fitFootprintToVisited = true
    @State private var sharePayload: ExportedSharePayload? = nil
    @State private var isExporting = false

    private var isLife: Bool { selectedYear == nil }
    private var cityStore: CityRegionsStore { CityRegionsStore.shared }

    private var filteredMoments: [MomentDTO] {
        let all = appState.snapshot?.moments ?? []
        let list = if let yr = selectedYear {
            all.filter { $0.dateKey.hasPrefix("\(yr)-") }
        } else {
            all
        }
        return list.sorted { $0.occurredAt < $1.occurredAt }
    }

    private var filteredTrips: [TripDTO] {
        let all = appState.snapshot?.trips ?? []
        if let yr = selectedYear {
            return all.filter { $0.startDate.hasPrefix("\(yr)-") }
        }
        return all
    }

    private var filteredBills: [BillDTO] {
        let all = appState.snapshot?.bills ?? []
        if let yr = selectedYear {
            return all.filter { $0.dateKey.hasPrefix("\(yr)-") }
        }
        return all
    }

    private var allMedia: [MediaDTO] {
        filteredMoments.flatMap(\.media)
    }

    private var visitedCoordinates: [CLLocationCoordinate2D] {
        let placesById = appState.placesById
        return filteredMoments.compactMap { m -> CLLocationCoordinate2D? in
            guard let pid = m.placeId, let p = placesById[pid] else { return nil }
            return CLLocationCoordinate2D(latitude: p.latitude, longitude: p.longitude)
        }
    }

    private var fogResult: FogOfWarResult {
        cityStore.computeFogOfWar(coordinates: visitedCoordinates)
    }

    private var cityCount: Int {
        if fogResult.citiesCount > 0 { return fogResult.citiesCount }
        let placesById = appState.placesById
        return Set(filteredMoments.compactMap { $0.placeId.flatMap { placesById[$0]?.city } }.filter { !$0.isEmpty }).count
    }

    private var totalDays: Int {
        Set(filteredMoments.map(\.dateKey)).count
    }

    private var drivingKm: Int {
        Int(filteredTrips.reduce(0.0) { $0 + $1.drivingKm }.rounded())
    }

    private var totalKm: Int {
        Int(filteredTrips.reduce(0.0) { $0 + $1.totalKm }.rounded())
    }

    private var positiveSpendingTotals: [(currency: String, total: Double)] {
        GeoMath.aggregateSpending(moments: filteredMoments, bills: filteredBills)
            .filter { $0.total > 0.004 }
    }

    private var heroStats: [(value: String, label: String)] {
        var list: [(value: String, label: String)] = [
            (filteredMoments.count.formatted(), String(localized: "个时刻")),
            (allMedia.count.formatted(), String(localized: "张照片")),
            (totalDays.formatted(), String(localized: "天有记录")),
            (cityCount.formatted(), String(localized: "个城市")),
        ]
        if totalKm > 0 {
            list.append((
                (drivingKm > 0 ? drivingKm : totalKm).formatted(),
                drivingKm > 0 ? String(localized: "公里自驾") : String(localized: "公里旅程")
            ))
        }
        for item in positiveSpendingTotals {
            if item.currency == "CNY" {
                list.append((Int(item.total.rounded()).formatted(), String(localized: "元累计花销")))
            } else {
                list.append((GeoMath.formatCurrency(item.total, currency: item.currency), String(localized: "\(item.currency) 花销")))
            }
        }
        return list
    }

    fileprivate enum HighlightLayout {
        case single
        case grid
        case strips
    }

    fileprivate struct HighlightItem: Identifiable {
        let id: String
        let kicker: String
        let title: String
        let date: String
        let layout: HighlightLayout
        let photos: [MediaDTO]
        let dateKey: String
    }

    private var highlightItems: [HighlightItem] {
        let moments = filteredMoments
        guard !moments.isEmpty else { return [] }
        let byDay = Dictionary(grouping: moments, by: \.dateKey)
        let sortedDayKeys = Array(byDay.keys).sorted()
        let busiest = byDay.max { lhs, rhs in
            if lhs.value.count == rhs.value.count { return lhs.key > rhs.key }
            return lhs.value.count < rhs.value.count
        }
        let first = moments.first!
        let last = moments.last!
        let streak = computeLongestStreak(dayKeys: sortedDayKeys)

        var items: [HighlightItem] = [
            HighlightItem(
                id: "first",
                kicker: String(localized: "第一条"),
                title: first.text.isEmpty ? (first.placeId.flatMap { appState.placesById[$0]?.name } ?? String(localized: "一张照片")) : String(first.text.prefix(20)),
                date: GeoMath.formatDateZh(first.dateKey),
                layout: .single,
                photos: Array(first.media.prefix(1)),
                dateKey: first.dateKey
            )
        ]

        if let busiest, busiest.value.count > 1 {
            items.append(HighlightItem(
                id: "busiest",
                kicker: String(localized: "最满的一天"),
                title: String(localized: "记了 \(busiest.value.count) 条"),
                date: GeoMath.formatDateZh(busiest.key),
                layout: .grid,
                photos: Array(busiest.value.flatMap(\.media).prefix(4)),
                dateKey: busiest.key
            ))
        }

        if streak.length > 1 {
            let gmt = TimeZone(secondsFromGMT: 0)!
            var stripPhotos: [MediaDTO] = []
            if let startDate = GeoMath.parseDateKey(streak.startKey, in: gmt) {
                for offset in 0..<min(streak.length, 7) {
                    let date = startDate.addingTimeInterval(Double(offset) * 86_400)
                    let dk = GeoMath.dateKey(from: date, in: gmt)
                    if let p = byDay[dk]?.flatMap(\.media).first {
                        stripPhotos.append(p)
                    }
                }
            }
            items.append(HighlightItem(
                id: "streak",
                kicker: String(localized: "最长连续记录"),
                title: String(localized: "连续 \(streak.length) 天"),
                date: String(localized: "\(GeoMath.formatDateZh(streak.startKey))起"),
                layout: .strips,
                photos: stripPhotos,
                dateKey: streak.startKey
            ))
        }

        if last.id != first.id {
            items.append(HighlightItem(
                id: "last",
                kicker: String(localized: "最近一条"),
                title: last.text.isEmpty ? (last.placeId.flatMap { appState.placesById[$0]?.name } ?? String(localized: "一张照片")) : String(last.text.prefix(20)),
                date: GeoMath.formatDateZh(last.dateKey),
                layout: .single,
                photos: Array(last.media.prefix(1)),
                dateKey: last.dateKey
            ))
        }

        return items
    }

    fileprivate struct FoodCourse: Identifiable {
        let title: String
        let isAvoid: Bool
        let color: Color
        let exportColor: Color
        let items: [MomentDTO]
        var id: String { title }
    }

    private var foodCourses: (total: Int, citiesCount: Int, courses: [FoodCourse]) {
        let placesById = appState.placesById
        let foodMoments = filteredMoments.filter { m in
            guard let c = m.cost else { return false }
            return c.kind == .food || c.verdict != nil
        }
        let citiesCount = Set(
            foodMoments
                .compactMap { $0.placeId.flatMap { placesById[$0]?.city } }
                .map { GeoMath.stripCitySuffix($0) }
                .filter { !$0.isEmpty }
        ).count

        let signature = foodMoments.filter { $0.cost?.verdict == .good }
        let daily = foodMoments.filter { $0.cost?.verdict == .ok || $0.cost?.verdict == nil }
        let avoid = foodMoments.filter { $0.cost?.verdict == .bad }
        let courses = [
            FoodCourse(title: String(localized: "招牌"), isAvoid: false, color: OTTheme.good, exportColor: Color(hex: 0x15803D), items: signature),
            FoodCourse(title: String(localized: "家常"), isAvoid: false, color: OTTheme.warn, exportColor: Color(hex: 0xD97706), items: daily),
            FoodCourse(title: String(localized: "避雷"), isAvoid: true, color: OTTheme.danger, exportColor: Color(hex: 0xDC2626), items: avoid),
        ].filter { !$0.items.isEmpty }
        return (foodMoments.count, citiesCount, courses)
    }

    fileprivate struct MemberContributionRow: Identifiable {
        let member: SpaceMemberDTO
        let moments: Int
        let photos: Int
        let spendingTotals: [(currency: String, total: Double)]
        var id: String { member.userId }
    }

    private var memberContributionRows: [MemberContributionRow] {
        let members = appState.snapshot?.members ?? []
        return members.map { mem in
            let ms = filteredMoments.filter { $0.authorId == mem.userId }
            let bs = filteredBills.filter { $0.authorId == mem.userId }
            let photos = ms.reduce(0) { $0 + $1.media.count }
            let totals = GeoMath.aggregateSpending(moments: ms, bills: bs).filter { $0.total > 0.004 }
            return MemberContributionRow(member: mem, moments: ms.count, photos: photos, spendingTotals: totals)
        }.sorted { $0.moments > $1.moments }
    }

    fileprivate struct LifeYearRow: Identifiable {
        let year: Int
        let moments: Int
        let days: Int
        let cities: Int
        let trips: Int
        var id: Int { year }
    }

    private var lifeYearRows: [LifeYearRow] {
        let placesById = appState.placesById
        return appState.availableYears.map { yr in
            let ym = (appState.snapshot?.moments ?? []).filter { $0.dateKey.hasPrefix("\(yr)-") }
            let yt = (appState.snapshot?.trips ?? []).filter { $0.startDate.hasPrefix("\(yr)-") }
            let days = Set(ym.map(\.dateKey)).count
            let cities = Set(ym.compactMap { $0.placeId.flatMap { placesById[$0]?.city } }.filter { !$0.isEmpty }).count
            return LifeYearRow(year: yr, moments: ym.count, days: days, cities: cities, trips: yt.count)
        }
    }

    private var menuYearSpanLabel: String {
        if isLife {
            let sorted = appState.availableYears.sorted()
            if let first = sorted.first, let last = sorted.last {
                return first == last ? "\(first)" : "\(first)–\(last)"
            }
            return "OurTrips"
        }
        return String(selectedYear ?? 0)
    }

    var body: some View {
        NavigationStack {
            ZStack {
                OTTheme.background.ignoresSafeArea()

                if appState.snapshot != nil {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 30) {
                            YearFilterBar(
                                years: appState.availableYears,
                                selectedYear: selectedYear,
                                allTitle: String(localized: "人生"),
                                showYearDots: false,
                                allowToggleOff: false
                            ) { yr in
                                withAnimation(.spring(duration: 0.25)) {
                                    selectedYear = yr
                                    highlightedCityId = nil
                                }
                            }

                            reviewHeroSection

                            if filteredMoments.isEmpty && filteredTrips.isEmpty {
                                reviewEmptyStateCard
                            } else {
                                if isLife {
                                    lifeYearRowsSection
                                } else if let yr = selectedYear {
                                    yearMosaicSection(year: yr)
                                    yearHighlightsSection
                                }

                                footprintMapSection

                                if !filteredTrips.isEmpty {
                                    tripRouteCardsSection
                                }

                                foodMenuSection

                                if appState.currentSpace?.isOrganization == true {
                                    memberContributionsSection
                                }
                            }
                        }
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .padding(.bottom, 28)
                    }
                    .refreshable {
                        await appState.refreshSnapshot()
                    }
                } else {
                    SpaceLoadingPlaceholderView(
                        loadingMessage: String(localized: "正在加载回顾…"),
                        errorMessage: appState.snapshotLoadError
                    ) {
                        Task { await appState.refreshSnapshot() }
                    }
                }
            }
            .navigationTitle("回顾")
            .navigationBarTitleDisplayMode(.large)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    SpaceSwitcherMenu(isInToolbar: true)
                }
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        Task { await exportReviewLongImage() }
                    } label: {
                        if isExporting {
                            ProgressView().controlSize(.small)
                        } else {
                            Label("导出长图", systemImage: "square.and.arrow.up")
                        }
                    }
                    .disabled(isExporting || filteredMoments.isEmpty || !appState.isActiveSpaceReady)
                    .accessibilityIdentifier("review.exportButton")
                }
            }
            .sheet(item: $sharePayload) { payload in
                ShareActivitySheet(items: [payload.image])
                    .presentationDetents([.medium, .large])
            }
            .onAppear {
                cityStore.ensureLoaded()
                applyReviewFocusIfNeeded()
            }
            .onChange(of: appState.reviewFocusRequest) { _, _ in
                applyReviewFocusIfNeeded()
            }
            .onChange(of: appState.spaceSessionRevision) { _, _ in
                selectedYear = nil
                highlightedCityId = nil
                sharePayload = nil
            }
            .onChange(of: appState.availableYears) { _, years in
                if let yr = selectedYear, !years.contains(yr) {
                    selectedYear = nil
                    highlightedCityId = nil
                }
            }
        }
    }

    private func applyReviewFocusIfNeeded() {
        guard let req = appState.reviewFocusRequest else { return }
        switch req.target {
        case .life:
            selectedYear = nil
        case .year(let yr):
            selectedYear = yr
        }
        highlightedCityId = nil
        appState.reviewFocusRequest = nil
    }

    // MARK: - Photo-Collage Cutout Hero & Editorial Stat Grid

    private var reviewHeroSection: some View {
        let space = appState.currentSpace
        let roleSuffix = (space?.isOrganization ?? false)
            ? String(localized: "\(appState.snapshot?.members.count ?? 0) 人共建")
            : String(localized: "个人旅行档案")
        let subtitle = "\(space?.name ?? "OurTrips") · \(roleSuffix)"
        let heroText = isLife ? String(localized: "人生") : String(selectedYear ?? 0)
        let collagePicks = Array(allMedia.prefix(12))
        let stats = heroStats
        let statColCount = stats.count <= 4 ? 2 : 3

        return VStack(alignment: .leading, spacing: 16) {
            VStack(alignment: .leading, spacing: 4) {
                Text(subtitle)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(OTTheme.inkTertiary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)

                HeroCutoutTitleView(
                    text: heroText,
                    isLife: isLife,
                    media: collagePicks,
                    fontSize: isLife ? 92 : 96,
                    fallbackInk: OTTheme.ink
                )
                .id("hero-\(heroText)-\(collagePicks.count)")
            }

            let statCols = Array(repeating: GridItem(.flexible(), spacing: 10), count: statColCount)
            LazyVGrid(columns: statCols, alignment: .leading, spacing: 10) {
                ForEach(stats, id: \.label) { stat in
                    VStack(alignment: .leading, spacing: 3) {
                        Text(stat.value)
                            .font(.system(size: statColCount == 2 ? 26 : 22, weight: .bold).monospacedDigit())
                            .tracking(-0.6)
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                            .minimumScaleFactor(0.68)
                        Text(stat.label)
                            .font(.caption2.weight(.medium))
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.8)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .otCard(padding: 13, cornerRadius: 15)
                }
            }
        }
    }

    // MARK: - Life Mode: Every Year List (Editorial Grouped Table)

    @ViewBuilder
    private var lifeYearRowsSection: some View {
        let rows = lifeYearRows
        if !rows.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                editorialSectionHeader(
                    title: String(localized: "每一年"),
                    leads: [(value: "\(rows.count)", unit: String(localized: "年"))]
                )

                VStack(spacing: 0) {
                    ForEach(Array(rows.enumerated()), id: \.element.id) { idx, row in
                        Button {
                            withAnimation(.spring(duration: 0.25)) {
                                selectedYear = row.year
                                highlightedCityId = nil
                            }
                        } label: {
                            HStack(alignment: .center, spacing: 12) {
                                Text(String(row.year))
                                    .font(.title2.monospacedDigit().weight(.bold))
                                    .tracking(-0.5)
                                    .foregroundStyle(OTTheme.ink)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)

                                Spacer(minLength: 8)

                                let baseSummary = String(localized: "\(row.moments) 时刻 · \(row.days) 天 · \(row.cities) 城")
                                let tripsSuffix = row.trips == 0 ? "" : " · " + String(localized: "\(row.trips) 旅程")
                                Text(baseSummary + tripsSuffix)
                                    .font(.caption.monospacedDigit())
                                    .foregroundStyle(OTTheme.inkSecondary)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.78)

                                Image(systemName: "chevron.right")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(OTTheme.inkTertiary)
                            }
                            .padding(.horizontal, 16)
                            .padding(.vertical, 14)
                            .contentShape(Rectangle())
                        }
                        .buttonStyle(.plain)

                        if idx < rows.count - 1 {
                            Divider()
                                .overlay(OTTheme.border)
                                .padding(.leading, 16)
                        }
                    }
                }
                .otCard(padding: 0, cornerRadius: 18)
            }
        }
    }

    // MARK: - Single Year 365-Day Wall (Dots + Active Tiles + Continuous Trip Bands)

    private func yearMosaicSection(year: Int) -> some View {
        let byDay = Dictionary(grouping: filteredMoments, by: \.dateKey)
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let tripRanges = filteredTrips.map { ($0.startDate, $0.endDate) }

        func isTripDay(_ dk: String) -> Bool {
            tripRanges.contains { $0.0 <= dk && dk <= $0.1 }
        }

        return VStack(alignment: .leading, spacing: 12) {
            editorialSectionHeader(
                title: String(localized: "每一天"),
                detail: String(localized: "\(totalDays) 天有迹可循")
            )

            VStack(spacing: 6) {
                ForEach(1...12, id: \.self) { m in
                    let daysCount = cal.range(of: .day, in: .month, for: cal.date(from: DateComponents(year: year, month: m, day: 1))!)?.count ?? 30
                    let monthTotal = (1...daysCount).reduce(0) { sum, d in
                        sum + (byDay[String(format: "%04d-%02d-%02d", year, m, d)]?.count ?? 0)
                    }

                    HStack(spacing: 5) {
                        Text(GeoMath.formatMonthCompact(month: m))
                            .font(.system(size: 10, weight: .medium, design: .monospaced))
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                            .frame(width: 26, alignment: .trailing)

                        HStack(spacing: 2) {
                            ForEach(1...daysCount, id: \.self) { d in
                                let dk = String(format: "%04d-%02d-%02d", year, m, d)
                                let prevDk = d > 1 ? String(format: "%04d-%02d-%02d", year, m, d - 1) : nil
                                let nextDk = d < daysCount ? String(format: "%04d-%02d-%02d", year, m, d + 1) : nil
                                let list = byDay[dk] ?? []
                                let hasPhoto = list.contains { !$0.media.isEmpty }
                                let hasWords = !list.isEmpty && !hasPhoto
                                let inTrip = isTripDay(dk)
                                let prevInTrip = prevDk.map(isTripDay) ?? false
                                let nextInTrip = nextDk.map(isTripDay) ?? false

                                ZStack {
                                    if inTrip {
                                        UnevenRoundedRectangle(
                                            topLeadingRadius: prevInTrip ? 0 : 4,
                                            bottomLeadingRadius: prevInTrip ? 0 : 4,
                                            bottomTrailingRadius: nextInTrip ? 0 : 4,
                                            topTrailingRadius: nextInTrip ? 0 : 4,
                                            style: .continuous
                                        )
                                        .fill(OTTheme.accent.opacity(0.16))
                                        .padding(.horizontal, -1)
                                        .padding(.vertical, -1.5)
                                    }

                                    if hasPhoto {
                                        RoundedRectangle(cornerRadius: 2.5, style: .continuous)
                                            .fill(OTTheme.accent)
                                            .padding(.vertical, 1)
                                    } else if hasWords {
                                        RoundedRectangle(cornerRadius: 2.5, style: .continuous)
                                            .fill(OTTheme.ink.opacity(0.72))
                                            .padding(.vertical, 1)
                                    } else {
                                        Circle()
                                            .fill(inTrip ? OTTheme.accent.opacity(0.38) : OTTheme.border)
                                            .frame(width: 3, height: 3)
                                    }
                                }
                                .frame(maxWidth: .infinity)
                                .frame(height: 11)
                                .contentShape(Rectangle())
                                .onTapGesture {
                                    if !list.isEmpty {
                                        appState.openCalendarDate(dk)
                                    }
                                }
                            }
                            if daysCount < 31 {
                                ForEach(0..<(31 - daysCount), id: \.self) { _ in
                                    Color.clear
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 11)
                                }
                            }
                        }

                        Text(monthTotal > 0 ? "\(monthTotal)" : "")
                            .font(.system(size: 10, design: .monospaced))
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .minimumScaleFactor(0.75)
                            .frame(width: 20, alignment: .trailing)
                    }
                }

                Divider()
                    .overlay(OTTheme.border)
                    .padding(.top, 4)

                HStack(spacing: 14) {
                    mosaicLegendItem(color: OTTheme.accent, label: String(localized: "有照片"), isBand: false)
                    mosaicLegendItem(color: OTTheme.ink.opacity(0.72), label: String(localized: "有记录"), isBand: false)
                    mosaicLegendItem(color: OTTheme.accent.opacity(0.22), label: String(localized: "旅程中"), isBand: true)
                    Spacer()
                }
                .padding(.top, 2)
            }
            .otCard(padding: 13, cornerRadius: 18)
        }
    }

    private func mosaicLegendItem(color: Color, label: String, isBand: Bool) -> some View {
        HStack(spacing: 5) {
            if isBand {
                Capsule()
                    .fill(color)
                    .frame(width: 14, height: 7)
            } else {
                RoundedRectangle(cornerRadius: 2, style: .continuous)
                    .fill(color)
                    .frame(width: 8, height: 8)
            }
            Text(label)
                .font(.caption2)
                .foregroundStyle(OTTheme.inkTertiary)
                .lineLimit(1)
        }
    }

    private var reviewEmptyStateCard: some View {
        VStack(spacing: 12) {
            Image(systemName: "sparkles")
                .font(.system(size: 28, weight: .medium))
                .foregroundStyle(OTTheme.inkTertiary)
            Text("还没有可回顾的旅行记录")
                .font(.headline)
                .foregroundStyle(OTTheme.ink)
            Text("记录下第一张照片或旅程后，这里会自动生成年度日历墙、足迹版图与专属菜单。")
                .font(.caption)
                .foregroundStyle(OTTheme.inkSecondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 12)
            Button {
                appState.openNewMoment()
            } label: {
                Label("记一笔", systemImage: "square.and.pencil")
                    .font(.subheadline.weight(.semibold))
            }
            .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 38, horizontalPadding: 18))
            .disabled(!appState.isActiveSpaceReady)
            .padding(.top, 2)
        }
        .frame(maxWidth: .infinity)
        .otCard(padding: 24, cornerRadius: 20)
    }

    // MARK: - Single Year Highlights (Web-aligned Collage Artwork Cards)

    @ViewBuilder
    private var yearHighlightsSection: some View {
        let items = highlightItems
        if !items.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                editorialSectionHeader(title: String(localized: "高光时刻"))
                if items.count == 1 {
                    wideHighlightCard(items[0])
                } else if items.count % 2 == 1 {
                    wideHighlightCard(items[0])
                    let cols = [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]
                    LazyVGrid(columns: cols, spacing: 14) {
                        ForEach(Array(items.dropFirst())) { item in
                            highlightCard(item)
                        }
                    }
                } else {
                    let cols = [GridItem(.flexible(), spacing: 12), GridItem(.flexible(), spacing: 12)]
                    LazyVGrid(columns: cols, spacing: 14) {
                        ForEach(items) { item in
                            highlightCard(item)
                        }
                    }
                }
            }
        }
    }

    private func wideHighlightCard(_ item: HighlightItem) -> some View {
        Button {
            appState.openCalendarDate(item.dateKey)
        } label: {
            HStack(spacing: 14) {
                HighlightArtworkView(layout: item.layout, photos: item.photos)
                    .frame(width: 108, height: 108)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay {
                        if item.photos.isEmpty {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(OTTheme.border, lineWidth: 1)
                        }
                    }

                VStack(alignment: .leading, spacing: 5) {
                    Text(item.kicker)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(OTTheme.inkTertiary)
                    Text(item.title)
                        .font(.headline.weight(.semibold))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(2)
                    Text(item.date)
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(OTTheme.inkSecondary)
                }

                Spacer(minLength: 4)

                Image(systemName: "chevron.right")
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(OTTheme.inkTertiary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .otCard(padding: 12, cornerRadius: 16)
        }
        .buttonStyle(.plain)
    }

    private func highlightCard(_ item: HighlightItem) -> some View {
        Button {
            appState.openCalendarDate(item.dateKey)
        } label: {
            VStack(alignment: .leading, spacing: 8) {
                HighlightArtworkView(layout: item.layout, photos: item.photos)
                    .aspectRatio(1, contentMode: .fit)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
                    .overlay {
                        if item.photos.isEmpty {
                            RoundedRectangle(cornerRadius: 12, style: .continuous)
                                .strokeBorder(OTTheme.border, lineWidth: 1)
                        }
                    }

                VStack(alignment: .leading, spacing: 2) {
                    Text(item.kicker)
                        .font(.caption2.weight(.semibold))
                        .foregroundStyle(OTTheme.inkTertiary)
                    Text(item.title)
                        .font(.subheadline.weight(.semibold))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)
                    Text(item.date)
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(OTTheme.inkSecondary)
                }
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .otCard(padding: 10, cornerRadius: 16)
        }
        .buttonStyle(.plain)
    }

    private func computeLongestStreak(dayKeys: [String]) -> (startKey: String, length: Int) {
        guard let first = dayKeys.first else { return ("", 0) }
        var bestStart = first
        var bestLen = 1
        var runStart = first
        var runLen = 1
        for i in 1..<dayKeys.count {
            if let d1 = GeoMath.parseDateKey(dayKeys[i - 1]),
               let d2 = GeoMath.parseDateKey(dayKeys[i]),
               abs(d2.timeIntervalSince(d1) - 86_400) < 3600 {
                runLen += 1
                if runLen > bestLen {
                    bestLen = runLen
                    bestStart = runStart
                }
            } else {
                runStart = dayKeys[i]
                runLen = 1
            }
        }
        return (bestStart, bestLen)
    }

    // MARK: - City Footprint Map (Auto-Fit + Interactive Tap + Place Dots + Flight Arcs)

    private var footprintMapSection: some View {
        let fog = fogResult
        let leads: [(value: String, unit: String)] = fog.citiesCount > 0
            ? [
                (value: "\(fog.provincesCount)", unit: String(localized: "个省")),
                (value: "\(fog.citiesCount)", unit: String(localized: "座城市")),
            ]
            : []

        return VStack(alignment: .leading, spacing: 12) {
            editorialSectionHeader(
                title: String(localized: "足迹版图"),
                leads: leads
            )

            VStack(spacing: 14) {
                ZStack(alignment: .topTrailing) {
                    ReviewFootprintCanvas(
                        cities: cityStore.cities,
                        weights: fog.weights,
                        trips: filteredTrips,
                        placeCoordinates: visitedCoordinates,
                        availableYears: appState.availableYears,
                        highlightedCityId: highlightedCityId,
                        fitToVisited: fitFootprintToVisited,
                        onSelectCity: { tappedId in
                            withAnimation(.easeInOut(duration: 0.2)) {
                                highlightedCityId = tappedId
                            }
                        }
                    )
                    .frame(height: 236)
                    .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                    if fog.citiesCount > 0 {
                        Button {
                            withAnimation(.easeInOut(duration: 0.25)) {
                                fitFootprintToVisited.toggle()
                            }
                        } label: {
                            HStack(spacing: 4) {
                                Image(systemName: fitFootprintToVisited ? "globe.asia.australia" : "scope")
                                    .font(.caption2.weight(.semibold))
                                Text(fitFootprintToVisited ? String(localized: "全国") : String(localized: "聚焦"))
                                    .font(.caption2.weight(.semibold))
                                    .lineLimit(1)
                                    .fixedSize()
                            }
                            .foregroundStyle(OTTheme.inkSecondary)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 5)
                            .background(.ultraThinMaterial, in: Capsule())
                            .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 0.75))
                        }
                        .buttonStyle(.plain)
                        .padding(10)
                    }
                }

                if !fog.topCities.isEmpty {
                    let topSix = Array(fog.topCities.prefix(6))
                    let maxCount = max(1, topSix.first?.count ?? 1)
                    VStack(spacing: 9) {
                        ForEach(topSix, id: \.id) { city in
                            let isHighlighted = highlightedCityId == city.id
                            let isDimmed = highlightedCityId != nil && !isHighlighted
                            Button {
                                withAnimation(.easeInOut(duration: 0.2)) {
                                    highlightedCityId = isHighlighted ? nil : city.id
                                }
                            } label: {
                                HStack(spacing: 10) {
                                    Text(city.name)
                                        .font(.subheadline.weight(isHighlighted ? .bold : .medium))
                                        .foregroundStyle(isHighlighted ? OTTheme.accent : OTTheme.ink)
                                        .frame(width: 68, alignment: .leading)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.82)

                                    GeometryReader { g in
                                        let ratio = CGFloat(city.count) / CGFloat(maxCount)
                                        Capsule()
                                            .fill(
                                                isHighlighted
                                                ? OTTheme.accent
                                                : OTTheme.ink.opacity(0.28 + 0.55 * Double(ratio))
                                            )
                                            .frame(width: max(10, g.size.width * ratio), height: 9)
                                            .frame(maxHeight: .infinity, alignment: .center)
                                    }
                                    .frame(height: 16)

                                    Text("\(city.count) 条")
                                        .font(.caption.monospacedDigit())
                                        .foregroundStyle(OTTheme.inkSecondary)
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                }
                                .opacity(isDimmed ? 0.35 : 1.0)
                                .contentShape(Rectangle())
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .otCard(padding: 14, cornerRadius: 18)
        }
    }

    // MARK: - Trip Cards (Editorial Cover + Floating White Route Silhouette)

    private var tripRouteCardsSection: some View {
        let totalTripDays = filteredTrips.reduce(0) { $0 + $1.dayCount }
        let singleTrip = filteredTrips.count == 1
        let cols = singleTrip
            ? [GridItem(.flexible())]
            : [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]

        return VStack(alignment: .leading, spacing: 12) {
            editorialSectionHeader(
                title: String(localized: "旅程轨迹"),
                leads: [
                    (value: "\(filteredTrips.count)", unit: String(localized: "次")),
                    (value: "\(totalTripDays)", unit: String(localized: "天在路上")),
                ]
            )

            LazyVGrid(columns: cols, spacing: 10) {
                ForEach(filteredTrips) { trip in
                    let cover = trip.momentIds.compactMap { appState.momentsById[$0] }.flatMap(\.media).first
                    let tint = OTTheme.tripColor(for: trip, allYears: appState.availableYears)

                    Button {
                        appState.openTripOnMap(trip.id)
                    } label: {
                        ZStack {
                            if let cover {
                                Color.clear
                                    .overlay {
                                        AuthenticatedImageView(
                                            path: cover.thumbUrl,
                                            mimeTypeHint: cover.mimeType,
                                            contentMode: .fill,
                                            placeholderColor: Color(hex: 0x2A2925),
                                            showsPlaceholderChrome: false
                                        )
                                        .brightness(-0.18)
                                        .saturation(1.08)
                                    }
                                    .clipped()
                            } else {
                                LinearGradient(
                                    colors: [
                                        tint.opacity(0.75),
                                        Color(hex: 0x1E1D1A),
                                    ],
                                    startPoint: .topLeading,
                                    endPoint: .bottomTrailing
                                )
                            }

                            LinearGradient(
                                colors: [
                                    Color.black.opacity(0.28),
                                    Color.black.opacity(0.08),
                                    Color.black.opacity(0.74),
                                ],
                                startPoint: .top,
                                endPoint: .bottom
                            )

                            // Centered white route silhouette floating over cover
                            TripRouteGlyphView(
                                trip: trip,
                                placesById: appState.placesById,
                                availableYears: appState.availableYears,
                                strokeColor: .white.opacity(0.95),
                                lineWidth: 2.3
                            )
                            .padding(.horizontal, singleTrip ? 72 : 24)
                            .padding(.top, 22)
                            .padding(.bottom, 42)
                            .shadow(color: .black.opacity(0.45), radius: 3, x: 0, y: 1)

                            // Top-left date & bottom-left title + meta
                            VStack(alignment: .leading) {
                                HStack {
                                    Text(shortTripDate(trip.startDate))
                                        .font(.caption2.monospacedDigit().weight(.semibold))
                                        .foregroundStyle(.white.opacity(0.9))
                                    Spacer()
                                }
                                Spacer()
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(trip.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(.white)
                                        .lineLimit(1)
                                    let daysPart = String(localized: "\(trip.dayCount) 天")
                                    let kmPart = trip.totalKm > 0 ? " · \(Int(trip.totalKm.rounded()).formatted()) km" : ""
                                    Text(daysPart + kmPart)
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(.white.opacity(0.78))
                                        .lineLimit(1)
                                }
                            }
                            .padding(12)
                        }
                        .aspectRatio(singleTrip ? 16 / 9 : 4 / 3, contentMode: .fit)
                        .clipShape(RoundedRectangle(cornerRadius: 16, style: .continuous))
                        .overlay(
                            RoundedRectangle(cornerRadius: 16, style: .continuous)
                                .strokeBorder(Color.white.opacity(0.12), lineWidth: 0.75)
                        )
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    private func shortTripDate(_ dateKey: String) -> String {
        let parts = dateKey.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return dateKey }
        if isLife {
            return "\(parts[0]).\(parts[1]).\(parts[2])"
        }
        return "\(parts[1]).\(parts[2])"
    }

    // MARK: - Editorial Framed Restaurant Menu (招牌 / 家常 / 避雷)

    @ViewBuilder
    private var foodMenuSection: some View {
        let placesById = appState.placesById
        let menu = foodCourses

        if !menu.courses.isEmpty {
            VStack(alignment: .leading, spacing: 12) {
                VStack(spacing: 20) {
                    // Restaurant Menu Header
                    VStack(spacing: 5) {
                        HStack(spacing: 10) {
                            Rectangle()
                                .fill(OTTheme.inkTertiary.opacity(0.5))
                                .frame(width: 28, height: 0.75)
                            Text(menuYearSpanLabel)
                                .font(.caption2.monospacedDigit().weight(.medium))
                                .tracking(2.5)
                                .foregroundStyle(OTTheme.inkTertiary)
                            Rectangle()
                                .fill(OTTheme.inkTertiary.opacity(0.5))
                                .frame(width: 28, height: 0.75)
                        }

                        Text(isLife ? String(localized: "人生菜单") : String(localized: "年度菜单"))
                            .font(.system(size: 22, weight: .bold, design: .serif))
                            .tracking(AppLocale.isChinese ? 6 : 1.5)
                            .foregroundStyle(OTTheme.ink)
                            .padding(.leading, AppLocale.isChinese ? 6 : 0)

                        let dishPart = String(localized: "\(menu.total) 道")
                        let cityPart = menu.citiesCount > 1 ? " · " + String(localized: "\(menu.citiesCount) 城") : ""
                        Text(dishPart + cityPart)
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(OTTheme.inkSecondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.top, 4)

                    // Courses
                    ForEach(menu.courses) { course in
                        VStack(alignment: .leading, spacing: 10) {
                            HStack(spacing: 8) {
                                Circle()
                                    .fill(course.color)
                                    .frame(width: 6, height: 6)
                                Text(course.title)
                                    .font(.system(size: 16, weight: .bold, design: .serif))
                                    .tracking(AppLocale.isChinese ? 3 : 0.5)
                                    .foregroundStyle(OTTheme.ink)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                Rectangle()
                                    .fill(OTTheme.border)
                                    .frame(height: 1)
                                Text(String(localized: "\(course.items.count) 道"))
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(OTTheme.inkTertiary)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                            }

                            VStack(spacing: 10) {
                                ForEach(course.items) { m in
                                    let place = m.placeId.flatMap { placesById[$0] }
                                    let c = m.cost!
                                    let title = !c.items.isEmpty ? c.items.joined(separator: "、") : (place?.name ?? String(localized: "旅途美食"))
                                    let rawCity = place.map { GeoMath.stripCitySuffix($0.city) } ?? ""
                                    let displayCity = (!rawCity.isEmpty && !title.contains(rawCity)) ? rawCity : ""

                                    Button {
                                        if !m.media.isEmpty {
                                            appState.openLightbox(media: m.media, index: 0)
                                        } else {
                                            appState.openCalendarDate(m.dateKey)
                                        }
                                    } label: {
                                        HStack(spacing: 10) {
                                            // Circular dish plate with rim
                                            ZStack {
                                                Circle()
                                                    .fill(OTTheme.surface)
                                                if let thumb = m.media.first {
                                                    Color.clear
                                                        .overlay {
                                                            AuthenticatedImageView(
                                                                path: thumb.thumbUrl,
                                                                mimeTypeHint: thumb.mimeType,
                                                                contentMode: .fill,
                                                                showsPlaceholderChrome: false
                                                            )
                                                            .saturation(course.isAvoid ? 0 : 1)
                                                        }
                                                        .clipShape(Circle())
                                                        .padding(2.5)
                                                } else {
                                                    Image(systemName: "fork.knife")
                                                        .font(.caption2)
                                                        .foregroundStyle(OTTheme.inkTertiary)
                                                }
                                            }
                                            .frame(width: 40, height: 40)
                                            .overlay(Circle().strokeBorder(OTTheme.border, lineWidth: 1))

                                            VStack(alignment: .leading, spacing: 2) {
                                                Text(title)
                                                    .font(.subheadline.weight(.medium))
                                                    .foregroundStyle(course.isAvoid ? OTTheme.inkSecondary : OTTheme.ink)
                                                    .strikethrough(course.isAvoid, color: OTTheme.inkSecondary)
                                                    .lineLimit(1)

                                                HStack(spacing: 6) {
                                                    Text(GeoMath.formatDateZh(m.dateKey, includeYear: isLife))
                                                    if let amt = c.amount, amt > 0 {
                                                        let ppl = max(1, c.people ?? 1)
                                                        let perPerson = amt / Double(ppl)
                                                        let formatted = GeoMath.formatCurrency(perPerson, currency: c.currency)
                                                        Text(ppl > 1 ? String(localized: "\(formatted)/人") : formatted)
                                                            .foregroundStyle(OTTheme.inkSecondary)
                                                    }
                                                }
                                                .font(.caption2.monospacedDigit())
                                                .foregroundStyle(OTTheme.inkTertiary)
                                                .lineLimit(1)
                                                .minimumScaleFactor(0.85)
                                            }
                                            .layoutPriority(1)

                                            if !displayCity.isEmpty {
                                                DottedLeaderLine()
                                                    .stroke(
                                                        OTTheme.inkTertiary.opacity(0.45),
                                                        style: StrokeStyle(lineWidth: 1, lineCap: .round, dash: [1, 4])
                                                    )
                                                    .frame(minWidth: 14, maxHeight: 1)

                                                Text(displayCity)
                                                    .font(.caption2.weight(.medium))
                                                    .foregroundStyle(OTTheme.inkSecondary)
                                                    .lineLimit(1)
                                                    .fixedSize()
                                            } else {
                                                Spacer(minLength: 4)
                                            }
                                        }
                                        .contentShape(Rectangle())
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityIdentifier("review.foodItem.\(m.id)")
                                    .contextMenu {
                                        if !m.media.isEmpty {
                                            Button {
                                                appState.openLightbox(media: m.media, index: 0)
                                            } label: {
                                                Label("查看照片", systemImage: "photo")
                                            }
                                        }
                                        Button {
                                            appState.openCalendarDate(m.dateKey)
                                        } label: {
                                            Label("在日历中查看当天", systemImage: "calendar")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 20)
                .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 18, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 18, style: .continuous)
                        .strokeBorder(OTTheme.border, lineWidth: 1)
                )
                .overlay(
                    RoundedRectangle(cornerRadius: 13, style: .continuous)
                        .strokeBorder(OTTheme.border, lineWidth: 1)
                        .padding(5)
                )
            }
        }
    }

    // MARK: - Organization Member Contribution Leaderboard (With Share Bars & Multi-Currency)

    @ViewBuilder
    private var memberContributionsSection: some View {
        let rows = memberContributionRows
        if !rows.isEmpty {
            let maxMoments = max(1, rows.first?.moments ?? 1)
            VStack(alignment: .leading, spacing: 12) {
                editorialSectionHeader(
                    title: String(localized: "同行贡献"),
                    detail: String(localized: "\(rows.count) 位成员")
                )

                VStack(spacing: 14) {
                    ForEach(rows) { row in
                        let share = max(0.06, Double(row.moments) / Double(maxMoments))
                        VStack(alignment: .leading, spacing: 7) {
                            HStack(spacing: 10) {
                                AuthorAvatarView(name: row.member.name, hexColor: row.member.avatarColor, email: row.member.email, size: 32)
                                VStack(alignment: .leading, spacing: 2) {
                                    Text(row.member.name)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(OTTheme.ink)
                                        .lineLimit(1)
                                        .truncationMode(.tail)
                                    Text("\(row.moments) 条记录 · \(row.photos) 张照片")
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(OTTheme.inkSecondary)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.85)
                                }
                                Spacer(minLength: 6)
                                if !row.spendingTotals.isEmpty {
                                    VStack(alignment: .trailing, spacing: 2) {
                                        ForEach(row.spendingTotals, id: \.currency) { entry in
                                            Text(GeoMath.formatCurrency(entry.total, currency: entry.currency))
                                                .font(.caption.monospacedDigit().weight(.semibold))
                                                .foregroundStyle(OTTheme.ink)
                                                .lineLimit(1)
                                                .fixedSize(horizontal: true, vertical: false)
                                        }
                                    }
                                }
                            }

                            GeometryReader { g in
                                ZStack(alignment: .leading) {
                                    Capsule()
                                        .fill(OTTheme.inlineFill)
                                        .frame(height: 6)
                                    Capsule()
                                        .fill(Color(hexString: row.member.avatarColor, fallback: OTTheme.ink).opacity(0.85))
                                        .frame(width: max(12, g.size.width * share), height: 6)
                                }
                            }
                            .frame(height: 6)
                        }
                    }
                }
                .otCard(padding: 15, cornerRadius: 18)
            }
        }
    }

    // MARK: - Editorial Section Header

    private func editorialSectionHeader(
        title: String,
        detail: String? = nil,
        leads: [(value: String, unit: String)] = []
    ) -> some View {
        VStack(alignment: .leading, spacing: 4) {
            HStack(alignment: .firstTextBaseline) {
                Text(title)
                    .font(.subheadline.weight(.semibold))
                    .tracking(0.8)
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(1)
                if let detail {
                    Spacer(minLength: 8)
                    Text(detail)
                        .font(.caption.monospacedDigit())
                        .foregroundStyle(OTTheme.inkTertiary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }
            }

            if !leads.isEmpty {
                HStack(alignment: .firstTextBaseline, spacing: 18) {
                    ForEach(Array(leads.enumerated()), id: \.offset) { _, lead in
                        HStack(alignment: .firstTextBaseline, spacing: 4) {
                            Text(lead.value)
                                .font(.system(size: 32, weight: .bold).monospacedDigit())
                                .tracking(-1)
                                .foregroundStyle(OTTheme.ink)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                            Text(lead.unit)
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(OTTheme.inkSecondary)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }
                    }
                }
            }
        }
    }

    // MARK: - Full Long-Image Export via SwiftUI ImageRenderer

    private func exportReviewLongImage() async {
        isExporting = true
        defer { isExporting = false }

        let space = appState.currentSpace
        let roleSuffix = (space?.isOrganization ?? false)
            ? String(localized: "\(appState.snapshot?.members.count ?? 0) 人共建")
            : String(localized: "个人旅行档案")
        let subtitle = "\(space?.name ?? "OurTrips") · \(roleSuffix)"
        let collageMedia = Array(allMedia.prefix(12))
        let highlights = isLife ? [] : highlightItems
        let trips = filteredTrips
        let momentsById = appState.momentsById
        let placesById = appState.placesById
        let menu = foodCourses
        let memberRows = (space?.isOrganization == true) ? memberContributionRows : []

        // Collect all unique thumbnail URLs needed for synchronous ImageRenderer snapshot
        var thumbPaths = Set<String>()
        for m in collageMedia { thumbPaths.insert(m.thumbUrl) }
        for h in highlights {
            for p in h.photos { thumbPaths.insert(p.thumbUrl) }
        }
        for trip in trips {
            if let cover = trip.momentIds.compactMap({ momentsById[$0] }).flatMap(\.media).first {
                thumbPaths.insert(cover.thumbUrl)
            }
        }
        for course in menu.courses {
            for m in course.items {
                if let thumb = m.media.first { thumbPaths.insert(thumb.thumbUrl) }
            }
        }

        let preloadedImages = await preloadRasterImages(paths: Array(thumbPaths))
        let preloadedAvatars = await preloadMemberAvatars(emails: memberRows.map(\.member.email))

        let exportView = ReviewLongImageExportView(
            spaceName: space?.name ?? "OurTrips",
            subtitle: subtitle,
            isLife: isLife,
            selectedYear: selectedYear,
            menuYearSpanLabel: menuYearSpanLabel,
            heroStats: heroStats,
            collageThumbPaths: collageMedia.map(\.thumbUrl),
            lifeYearRows: isLife ? lifeYearRows : [],
            filteredMoments: filteredMoments,
            filteredTrips: trips,
            visitedCoordinates: visitedCoordinates,
            highlights: highlights,
            fogResult: fogResult,
            cities: cityStore.cities,
            placesById: placesById,
            momentsById: momentsById,
            availableYears: appState.availableYears,
            foodTotal: menu.total,
            foodCitiesCount: menu.citiesCount,
            foodCourses: menu.courses,
            memberRows: memberRows,
            preloadedImages: preloadedImages,
            preloadedAvatars: preloadedAvatars
        )

        let renderer = ImageRenderer(content: exportView)
        renderer.scale = 2.0
        if let uiImg = renderer.uiImage {
            sharePayload = ExportedSharePayload(image: uiImg)
        } else {
            appState.showToast(String(localized: "生成回顾长图失败"))
        }
    }

    private func preloadRasterImages(paths: [String]) async -> [String: UIImage] {
        guard !paths.isEmpty else { return [:] }
        var map: [String: UIImage] = [:]
        await withTaskGroup(of: (String, UIImage?).self) { group in
            for path in paths {
                group.addTask {
                    if case .image(let img) = await AuthenticatedImageLoader.shared.load(path: path) {
                        return (path, img)
                    }
                    return (path, nil)
                }
            }
            for await (path, img) in group {
                if let img { map[path] = img }
            }
        }
        return map
    }

    private func preloadMemberAvatars(emails: [String]) async -> [String: UIImage] {
        let unique = Array(Set(emails.filter { !$0.isEmpty }))
        guard !unique.isEmpty else { return [:] }
        var map: [String: UIImage] = [:]
        await withTaskGroup(of: (String, UIImage?).self) { group in
            for email in unique {
                group.addTask {
                    let img = await AvatarImageLoader.shared.load(email: email)
                    return (email, img)
                }
            }
            for await (email, img) in group {
                if let img { map[email] = img }
            }
        }
        return map
    }
}

// MARK: - Tight-Fitting Photo-Collage Cutout Giant Title

/// Renders the giant "人生" or year numeral tightly sized to the text bounds, with every tile
/// in a 1x1 / 1x2 / 2xN grid completely filled and masked to the letterforms.
private struct HeroCutoutTitleView: View {
    let text: String
    let isLife: Bool
    let media: [MediaDTO]
    let fontSize: CGFloat
    let fallbackInk: Color

    private var gridDimensions: (rows: Int, cols: Int) {
        if media.count <= 1 { return (1, 1) }
        if media.count == 2 { return (1, 2) }
        let maxCols = isLife ? 4 : 5
        let cols = min(maxCols, max(2, (media.count + 1) / 2))
        return (2, cols)
    }

    private var titleLabel: some View {
        Text(text)
            .font(.system(size: fontSize, weight: .black, design: .default))
            .tracking(isLife ? -2 : -4)
            .lineLimit(1)
            .minimumScaleFactor(0.65)
            .fixedSize(horizontal: false, vertical: true)
    }

    var body: some View {
        if media.isEmpty {
            titleLabel
                .foregroundStyle(fallbackInk)
        } else {
            let dims = gridDimensions
            titleLabel
                .hidden()
                .overlay {
                    ZStack {
                        fallbackInk
                        VStack(spacing: 0) {
                            ForEach(0..<dims.rows, id: \.self) { row in
                                HStack(spacing: 0) {
                                    ForEach(0..<dims.cols, id: \.self) { col in
                                        let item = media[(row * dims.cols + col) % media.count]
                                        Color.clear
                                            .overlay {
                                                AuthenticatedImageView(
                                                    path: item.thumbUrl,
                                                    mimeTypeHint: item.mimeType,
                                                    contentMode: .fill,
                                                    placeholderColor: fallbackInk,
                                                    showsPlaceholderChrome: false
                                                )
                                                .saturation(1.1)
                                            }
                                            .clipped()
                                    }
                                }
                            }
                        }
                    }
                }
                .compositingGroup()
                .mask(alignment: .leading) {
                    titleLabel
                }
        }
    }
}

/// Export variant backed by preloaded `UIImage` tiles for deterministic `ImageRenderer` capture.
private struct ExportHeroCutoutTitleView: View {
    let text: String
    let isLife: Bool
    let images: [UIImage]
    let fontSize: CGFloat
    let fallbackInk: Color

    private var gridDimensions: (rows: Int, cols: Int) {
        if images.count <= 1 { return (1, 1) }
        if images.count == 2 { return (1, 2) }
        let maxCols = isLife ? 4 : 5
        let cols = min(maxCols, max(2, (images.count + 1) / 2))
        return (2, cols)
    }

    private var titleLabel: some View {
        Text(text)
            .font(.system(size: fontSize, weight: .black, design: .default))
            .tracking(isLife ? -2 : -4)
            .lineLimit(1)
            .minimumScaleFactor(0.65)
            .fixedSize(horizontal: false, vertical: true)
    }

    var body: some View {
        if images.isEmpty {
            titleLabel
                .foregroundStyle(fallbackInk)
        } else {
            let dims = gridDimensions
            titleLabel
                .hidden()
                .overlay {
                    ZStack {
                        fallbackInk
                        VStack(spacing: 0) {
                            ForEach(0..<dims.rows, id: \.self) { row in
                                HStack(spacing: 0) {
                                    ForEach(0..<dims.cols, id: \.self) { col in
                                        let uiImg = images[(row * dims.cols + col) % images.count]
                                        Color.clear
                                            .overlay {
                                                Image(uiImage: uiImg)
                                                    .resizable()
                                                    .scaledToFill()
                                                    .saturation(1.1)
                                            }
                                            .clipped()
                                    }
                                }
                            }
                        }
                    }
                }
                .compositingGroup()
                .mask(alignment: .leading) {
                    titleLabel
                }
        }
    }
}

// MARK: - Highlight Artwork Collage (Single / 2x2 Grid / Vertical Strips)

private struct HighlightArtworkView: View {
    let layout: ReviewTabView.HighlightLayout
    let photos: [MediaDTO]

    var body: some View {
        if photos.isEmpty {
            ZStack {
                OTTheme.inlineFill
                Image(systemName: "text.quote")
                    .font(.title3)
                    .foregroundStyle(OTTheme.inkTertiary.opacity(0.7))
            }
        } else {
            switch layout {
            case .single:
                tile(photos[0])
            case .grid:
                gridArtwork
            case .strips:
                HStack(spacing: 2) {
                    ForEach(Array(photos.prefix(7).enumerated()), id: \.offset) { _, p in
                        tile(p)
                    }
                }
            }
        }
    }

    @ViewBuilder
    private var gridArtwork: some View {
        let count = photos.count
        if count == 1 {
            tile(photos[0])
        } else if count == 2 {
            HStack(spacing: 2) {
                tile(photos[0])
                tile(photos[1])
            }
        } else if count == 3 {
            HStack(spacing: 2) {
                tile(photos[0])
                VStack(spacing: 2) {
                    tile(photos[1])
                    tile(photos[2])
                }
            }
        } else {
            VStack(spacing: 2) {
                HStack(spacing: 2) {
                    tile(photos[0])
                    tile(photos[1])
                }
                HStack(spacing: 2) {
                    tile(photos[2])
                    tile(photos[3])
                }
            }
        }
    }

    private func tile(_ media: MediaDTO) -> some View {
        Color.clear
            .overlay {
                AuthenticatedImageView(
                    path: media.thumbUrl,
                    mimeTypeHint: media.mimeType,
                    contentMode: .fill,
                    showsPlaceholderChrome: false
                )
            }
            .clipped()
    }
}

private struct ExportHighlightArtworkView: View {
    let layout: ReviewTabView.HighlightLayout
    let images: [UIImage]
    let placeholderBg: Color
    let placeholderIcon: Color

    var body: some View {
        if images.isEmpty {
            ZStack {
                placeholderBg
                Image(systemName: "text.quote")
                    .font(.body)
                    .foregroundStyle(placeholderIcon.opacity(0.65))
            }
        } else {
            switch layout {
            case .single:
                tile(images[0])
            case .grid:
                if images.count == 1 {
                    tile(images[0])
                } else if images.count == 2 {
                    HStack(spacing: 2) {
                        tile(images[0])
                        tile(images[1])
                    }
                } else if images.count == 3 {
                    HStack(spacing: 2) {
                        tile(images[0])
                        VStack(spacing: 2) {
                            tile(images[1])
                            tile(images[2])
                        }
                    }
                } else {
                    VStack(spacing: 2) {
                        HStack(spacing: 2) {
                            tile(images[0])
                            tile(images[1])
                        }
                        HStack(spacing: 2) {
                            tile(images[2])
                            tile(images[3])
                        }
                    }
                }
            case .strips:
                HStack(spacing: 2) {
                    ForEach(Array(images.prefix(7).enumerated()), id: \.offset) { _, img in
                        tile(img)
                    }
                }
            }
        }
    }

    private func tile(_ img: UIImage) -> some View {
        Color.clear
            .overlay {
                Image(uiImage: img)
                    .resizable()
                    .scaledToFill()
            }
            .clipped()
    }
}

// MARK: - Dotted Menu Leader Line

private struct DottedLeaderLine: Shape {
    func path(in rect: CGRect) -> Path {
        var path = Path()
        path.move(to: CGPoint(x: rect.minX, y: rect.midY))
        path.addLine(to: CGPoint(x: rect.maxX, y: rect.midY))
        return path
    }
}

// MARK: - Native Canvas Footprint Map (Auto-Fit, Curved Flight Arcs, Place Dots, Tap Highlight)

private struct FootprintProjection {
    let west: Double
    let east: Double
    let south: Double
    let north: Double
    let squeeze: Double
    let scale: CGFloat
    let ox: CGFloat
    let oy: CGFloat

    init(
        size: CGSize,
        cities: [CityBoundary],
        weights: [String: Int],
        trips: [TripDTO],
        placeCoordinates: [CLLocationCoordinate2D],
        fitToVisited: Bool
    ) {
        let litCities = cities.filter { weights[$0.id] != nil }
        var w = 73.5, e = 135.0, s = 18.0, n = 53.5

        if fitToVisited && (!litCities.isEmpty || !placeCoordinates.isEmpty || !trips.isEmpty) {
            var minLng = Double.infinity
            var maxLng = -Double.infinity
            var minLat = Double.infinity
            var maxLat = -Double.infinity

            for city in litCities {
                minLng = min(minLng, city.west)
                maxLng = max(maxLng, city.east)
                minLat = min(minLat, city.south)
                maxLat = max(maxLat, city.north)
            }
            for coord in placeCoordinates {
                minLng = min(minLng, coord.longitude)
                maxLng = max(maxLng, coord.longitude)
                minLat = min(minLat, coord.latitude)
                maxLat = max(maxLat, coord.latitude)
            }
            for trip in trips {
                for seg in trip.segments {
                    for coord in GeoMath.coordinates(from: seg) {
                        minLng = min(minLng, coord.longitude)
                        maxLng = max(maxLng, coord.longitude)
                        minLat = min(minLat, coord.latitude)
                        maxLat = max(maxLat, coord.latitude)
                    }
                }
            }

            if minLng.isFinite && maxLng.isFinite && minLat.isFinite && maxLat.isFinite {
                // Ensure comfortable surrounding context around small regions
                let minSpanLng = 6.5
                let minSpanLat = 4.5
                let rawSpanLng = maxLng - minLng
                let rawSpanLat = maxLat - minLat
                if rawSpanLng < minSpanLng {
                    let pad = (minSpanLng - rawSpanLng) / 2
                    minLng -= pad
                    maxLng += pad
                }
                if rawSpanLat < minSpanLat {
                    let pad = (minSpanLat - rawSpanLat) / 2
                    minLat -= pad
                    maxLat += pad
                }
                let marginLng = (maxLng - minLng) * 0.08
                let marginLat = (maxLat - minLat) * 0.08
                w = minLng - marginLng
                e = maxLng + marginLng
                s = minLat - marginLat
                n = maxLat + marginLat
            }
        } else if !litCities.isEmpty {
            w = min(w, litCities.map(\.west).min() ?? w)
            e = max(e, litCities.map(\.east).max() ?? e)
            s = min(s, litCities.map(\.south).min() ?? s)
            n = max(n, litCities.map(\.north).max() ?? n)
        }

        let midLatRad = ((s + n) / 2.0) * .pi / 180.0
        let sq = max(0.3, cos(midLatRad))
        let spanX = max((e - w) * sq, 1.0)
        let spanY = max(n - s, 1.0)
        let pad: CGFloat = 14
        let sc = min((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)

        self.west = w
        self.east = e
        self.south = s
        self.north = n
        self.squeeze = sq
        self.scale = sc
        self.ox = (size.width - spanX * sc) / 2
        self.oy = (size.height - spanY * sc) / 2
    }

    var visibleLonLatBounds: (west: Double, south: Double, east: Double, north: Double) {
        let marginX = Double(ox / scale) / squeeze
        let marginY = Double(oy / scale)
        return (west - marginX, south - marginY, east + marginX, north + marginY)
    }

    func project(_ lng: Double, _ lat: Double) -> CGPoint {
        CGPoint(
            x: ox + (lng - west) * squeeze * scale,
            y: oy + (north - lat) * scale
        )
    }

    func unproject(_ pt: CGPoint) -> (lng: Double, lat: Double) {
        let lng = west + Double(pt.x - ox) / (Double(scale) * squeeze)
        let lat = north - Double(pt.y - oy) / Double(scale)
        return (lng, lat)
    }
}

struct ReviewFootprintCanvas: View {
    let cities: [CityBoundary]
    let weights: [String: Int]
    let trips: [TripDTO]
    var placeCoordinates: [CLLocationCoordinate2D] = []
    let availableYears: [Int]
    let highlightedCityId: String?
    var fitToVisited: Bool = true
    var forceLightStyle: Bool = false
    var onSelectCity: ((String?) -> Void)? = nil

    @State private var canvasSize: CGSize = .zero

    var body: some View {
        let canvasBg = forceLightStyle ? Color(hex: 0xF7F7F5) : OTTheme.inlineFill
        let canvasInk = forceLightStyle ? Color(hex: 0x21201C) : OTTheme.ink
        let canvasBorder = forceLightStyle ? Color(hex: 0xDFDFDB) : OTTheme.border
        let canvasAccent = forceLightStyle ? Color(hex: 0x2563EB) : OTTheme.accent

        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(canvasBg))

            let proj = FootprintProjection(
                size: size,
                cities: cities,
                weights: weights,
                trips: trips,
                placeCoordinates: placeCoordinates,
                fitToVisited: fitToVisited
            )
            let bounds = proj.visibleLonLatBounds
            let maxW = Double(max(1, weights.values.max() ?? 1))

            // 1. Faint neighbor outlines for cities in view
            for city in cities {
                guard city.east >= bounds.west, city.west <= bounds.east,
                      city.north >= bounds.south, city.south <= bounds.north else { continue }
                guard weights[city.id] == nil else { continue }
                let path = cityPath(for: city, projection: proj)
                context.stroke(path, with: .color(canvasBorder), lineWidth: 0.55)
            }

            // 2. Lit cities filled by log/sqrt weight
            for city in cities where weights[city.id] != nil {
                let w = weights[city.id]!
                let path = cityPath(for: city, projection: proj)
                let isHi = highlightedCityId == city.id
                let hasOtherHi = highlightedCityId != nil && !isHi
                let baseAlpha = 0.22 + 0.52 * sqrt(Double(w) / maxW)
                let alpha = isHi ? 0.92 : (hasOtherHi ? baseAlpha * 0.45 : baseAlpha)
                context.fill(path, with: .color(isHi ? canvasAccent.opacity(alpha) : canvasInk.opacity(alpha)))
                context.stroke(path, with: .color(canvasBg), lineWidth: 0.65)
            }

            // 3. Trip routes (bowed arcs for flights/ferries, solid lines for land)
            for trip in trips {
                let routeColor = OTTheme.tripColor(for: trip, allYears: availableYears)
                for seg in trip.segments {
                    let coords = GeoMath.coordinates(from: seg)
                    guard coords.count >= 2 else { continue }
                    let isAirOrSea = seg.mode == .plane || seg.mode == .ferry
                    var path = Path()
                    if isAirOrSea {
                        let start = proj.project(coords.first!.longitude, coords.first!.latitude)
                        let end = proj.project(coords.last!.longitude, coords.last!.latitude)
                        let dx = end.x - start.x
                        let dy = end.y - start.y
                        let control = CGPoint(
                            x: (start.x + end.x) / 2 + dy * 0.18,
                            y: (start.y + end.y) / 2 - dx * 0.18
                        )
                        path.move(to: start)
                        path.addQuadCurve(to: end, control: control)
                        context.stroke(
                            path,
                            with: .color(canvasInk.opacity(0.35)),
                            style: StrokeStyle(lineWidth: 1.2, lineCap: .round, dash: [3.5, 3])
                        )
                    } else {
                        path.move(to: proj.project(coords[0].longitude, coords[0].latitude))
                        for c in coords.dropFirst() {
                            path.addLine(to: proj.project(c.longitude, c.latitude))
                        }
                        context.stroke(
                            path,
                            with: .color(routeColor.opacity(0.85)),
                            style: StrokeStyle(
                                lineWidth: 1.75,
                                lineCap: .round,
                                lineJoin: .round,
                                dash: seg.straight ? [4, 3] : []
                            )
                        )
                    }
                }
            }

            // 4. Deduplicated place dots (matching Web's .year-footprint__dot)
            var seenDots = Set<String>()
            for coord in placeCoordinates {
                let pt = proj.project(coord.longitude, coord.latitude)
                let key = "\(Int((pt.x / 3).rounded())),\(Int((pt.y / 3).rounded()))"
                guard seenDots.insert(key).inserted else { continue }
                let r: CGFloat = 2.6
                let dotRect = CGRect(x: pt.x - r, y: pt.y - r, width: r * 2, height: r * 2)
                let dotPath = Path(ellipseIn: dotRect)
                context.fill(dotPath, with: .color(canvasBg))
                context.stroke(dotPath, with: .color(canvasInk), lineWidth: 1.3)
            }
        }
        .background(
            GeometryReader { geo in
                Color.clear
                    .onAppear { canvasSize = geo.size }
                    .onChange(of: geo.size) { _, newSize in canvasSize = newSize }
            }
        )
        .contentShape(Rectangle())
        .onTapGesture { location in
            guard let onSelectCity, canvasSize.width > 1, canvasSize.height > 1 else { return }
            let proj = FootprintProjection(
                size: canvasSize,
                cities: cities,
                weights: weights,
                trips: trips,
                placeCoordinates: placeCoordinates,
                fitToVisited: fitToVisited
            )
            let tapped = hitTestLitCity(at: location, projection: proj)
            if let tapped {
                onSelectCity(tapped == highlightedCityId ? nil : tapped)
            } else if highlightedCityId != nil {
                onSelectCity(nil)
            }
        }
    }

    private func cityPath(for city: CityBoundary, projection: FootprintProjection) -> Path {
        var path = Path()
        for poly in city.polygons {
            for ring in poly where ring.count >= 3 {
                path.move(to: projection.project(ring[0].0, ring[0].1))
                for pt in ring.dropFirst() {
                    path.addLine(to: projection.project(pt.0, pt.1))
                }
                path.closeSubpath()
            }
        }
        return path
    }

    private func hitTestLitCity(at location: CGPoint, projection: FootprintProjection) -> String? {
        let (lng, lat) = projection.unproject(location)
        let litCities = cities.filter { weights[$0.id] != nil }

        // Direct polygon hit first
        for city in litCities {
            guard lng >= city.west, lng <= city.east, lat >= city.south, lat <= city.north else { continue }
            for poly in city.polygons {
                if let outer = poly.first, ringContains(outer, x: lng, y: lat) {
                    let inHole = poly.dropFirst().contains { ringContains($0, x: lng, y: lat) }
                    if !inHole { return city.id }
                }
            }
        }

        // Friendly touch radius fallback (~18pt) for compact cities
        var closestId: String?
        var bestDist: CGFloat = 18
        for city in litCities {
            let center = projection.project((city.west + city.east) / 2, (city.south + city.north) / 2)
            let d = hypot(center.x - location.x, center.y - location.y)
            if d < bestDist {
                bestDist = d
                closestId = city.id
            }
        }
        return closestId
    }

    private func ringContains(_ ring: [(Double, Double)], x: Double, y: Double) -> Bool {
        guard ring.count >= 3 else { return false }
        var inside = false
        var j = ring.count - 1
        for i in 0..<ring.count {
            let (x1, y1) = ring[i]
            let (x2, y2) = ring[j]
            if (y1 > y) != (y2 > y) && x < ((x2 - x1) * (y - y1)) / (y2 - y1) + x1 {
                inside.toggle()
            }
            j = i
        }
        return inside
    }
}

/// Miniature route silhouette glyph rendered over trip cover cards.
/// Mirrors Web's `buildRouteGlyph`: strips leading/trailing flight legs when ground legs exist
/// so long-haul flights don't squash the destination route shape.
struct TripRouteGlyphView: View {
    let trip: TripDTO
    let placesById: [String: PlaceDTO]
    let availableYears: [Int]
    var strokeColor: Color? = nil
    var lineWidth: CGFloat = 2.2

    var body: some View {
        Canvas { context, size in
            let validSegs = trip.segments.compactMap { seg -> (mode: RouteMode, coords: [CLLocationCoordinate2D])? in
                let coords = GeoMath.coordinates(from: seg)
                return coords.count >= 2 ? (seg.mode, coords) : nil
            }

            let shownLines: [[CLLocationCoordinate2D]]
            if !validSegs.isEmpty {
                let firstPlane = validSegs.firstIndex { $0.mode == .plane }
                let lastPlane = validSegs.lastIndex { $0.mode == .plane }
                let interior: [(mode: RouteMode, coords: [CLLocationCoordinate2D])]
                if let firstPlane {
                    let startIdx = firstPlane + 1
                    let endIdx = (firstPlane == lastPlane) ? validSegs.count : (lastPlane ?? validSegs.count)
                    interior = startIdx < endIdx ? Array(validSegs[startIdx..<endIdx]) : []
                } else {
                    interior = validSegs
                }
                shownLines = (interior.isEmpty ? validSegs : interior).map(\.coords)
            } else {
                let pts = trip.placeIds.compactMap { placesById[$0] }.map {
                    CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude)
                }
                shownLines = pts.count >= 2 ? [pts] : []
            }

            let flat = shownLines.flatMap { $0 }
            guard flat.count >= 2 else { return }

            let minLng = flat.map(\.longitude).min()!
            let maxLng = flat.map(\.longitude).max()!
            let minLat = flat.map(\.latitude).min()!
            let maxLat = flat.map(\.latitude).max()!
            let cosLat = max(0.3, cos(((minLat + maxLat) / 2) * .pi / 180))
            let spanX = max((maxLng - minLng) * cosLat, 0.05)
            let spanY = max(maxLat - minLat, 0.05)
            let pad: CGFloat = 6
            let scale = min((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
            let ox = (size.width - spanX * scale) / 2
            let oy = (size.height - spanY * scale) / 2

            let color = strokeColor ?? OTTheme.tripColor(for: trip, allYears: availableYears)
            for line in shownLines {
                var p = Path()
                p.move(to: CGPoint(x: ox + (line[0].longitude - minLng) * cosLat * scale, y: oy + (maxLat - line[0].latitude) * scale))
                for pt in line.dropFirst() {
                    p.addLine(to: CGPoint(x: ox + (pt.longitude - minLng) * cosLat * scale, y: oy + (maxLat - pt.latitude) * scale))
                }
                context.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: lineWidth, lineCap: .round, lineJoin: .round))
            }
        }
    }
}

// MARK: - Complete Long-Image Export View (Mirrors Upgraded Review Content)

private struct ReviewLongImageExportView: View {
    let spaceName: String
    let subtitle: String
    let isLife: Bool
    let selectedYear: Int?
    let menuYearSpanLabel: String
    let heroStats: [(value: String, label: String)]
    let collageThumbPaths: [String]
    let lifeYearRows: [ReviewTabView.LifeYearRow]
    let filteredMoments: [MomentDTO]
    let filteredTrips: [TripDTO]
    let visitedCoordinates: [CLLocationCoordinate2D]
    let highlights: [ReviewTabView.HighlightItem]
    let fogResult: FogOfWarResult
    let cities: [CityBoundary]
    let placesById: [String: PlaceDTO]
    let momentsById: [String: MomentDTO]
    let availableYears: [Int]
    let foodTotal: Int
    let foodCitiesCount: Int
    let foodCourses: [ReviewTabView.FoodCourse]
    let memberRows: [ReviewTabView.MemberContributionRow]
    let preloadedImages: [String: UIImage]
    let preloadedAvatars: [String: UIImage]

    private let paperBg = Color(hex: 0xFDFDFC)
    private let cardBg = Color(hex: 0xFFFFFF)
    private let inlineBg = Color(hex: 0xF7F7F5)
    private let borderColor = Color(hex: 0xE9E9E7)
    private let ink = Color(hex: 0x21201C)
    private let ink2 = Color(hex: 0x63635E)
    private let ink3 = Color(hex: 0x83827A)

    var body: some View {
        let heroText = isLife ? String(localized: "人生") : String(selectedYear ?? 0)
        let collageImgs = collageThumbPaths.compactMap { preloadedImages[$0] }
        let statColCount = heroStats.count <= 4 ? 2 : 3

        VStack(alignment: .leading, spacing: 24) {
            // Top bar
            HStack {
                Text(subtitle)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(ink3)
                Spacer()
                HStack(spacing: 4) {
                    BrandIconView(size: 13, style: .monochrome)
                        .foregroundStyle(ink3)
                    Text("OurTrips")
                        .font(.caption.monospaced().weight(.bold))
                        .foregroundStyle(ink3)
                }
            }

            // Tight-fitting Hero Cutout Title
            ExportHeroCutoutTitleView(
                text: heroText,
                isLife: isLife,
                images: collageImgs,
                fontSize: isLife ? 84 : 88,
                fallbackInk: ink
            )

            // Full Stats Grid (eager rows for reliable ImageRenderer capture)
            let statRows = stride(from: 0, to: heroStats.count, by: statColCount).map {
                Array(heroStats[$0..<min($0 + statColCount, heroStats.count)])
            }
            VStack(spacing: 8) {
                ForEach(Array(statRows.enumerated()), id: \.offset) { _, rowStats in
                    HStack(spacing: 8) {
                        ForEach(rowStats, id: \.label) { stat in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(stat.value)
                                    .font(.system(size: statColCount == 2 ? 22 : 19, weight: .bold).monospacedDigit())
                                    .foregroundStyle(ink)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.7)
                                Text(stat.label)
                                    .font(.caption2)
                                    .foregroundStyle(ink3)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(11)
                            .background(cardBg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                        }
                    }
                }
            }

            // Life mode: Every Year rows
            if isLife && !lifeYearRows.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    exportHeading(String(localized: "每一年"), leads: [(value: "\(lifeYearRows.count)", unit: String(localized: "年"))])
                    VStack(spacing: 0) {
                        ForEach(Array(lifeYearRows.enumerated()), id: \.element.id) { idx, row in
                            HStack {
                                Text(String(row.year))
                                    .font(.headline.monospacedDigit().weight(.bold))
                                    .foregroundStyle(ink)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                Spacer(minLength: 8)
                                let baseSummary = String(localized: "\(row.moments) 时刻 · \(row.days) 天 · \(row.cities) 城")
                                let tripsSuffix = row.trips == 0 ? "" : " · " + String(localized: "\(row.trips) 旅程")
                                Text(baseSummary + tripsSuffix)
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(ink2)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.8)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            if idx < lifeYearRows.count - 1 {
                                Rectangle().fill(borderColor).frame(height: 1).padding(.leading, 12)
                            }
                        }
                    }
                    .background(cardBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                }
            }

            // Single-year 365-day Mosaic + Multi-Photo Highlights
            if !isLife, let yr = selectedYear {
                exportMosaicSection(year: yr)

                if !highlights.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        exportHeading(String(localized: "高光时刻"))
                        let pairs = stride(from: 0, to: highlights.count, by: 2).map {
                            Array(highlights[$0..<min($0 + 2, highlights.count)])
                        }
                        VStack(spacing: 8) {
                            ForEach(Array(pairs.enumerated()), id: \.offset) { _, pair in
                                HStack(spacing: 8) {
                                    ForEach(pair) { item in
                                        let imgs = item.photos.compactMap { preloadedImages[$0.thumbUrl] }
                                        VStack(alignment: .leading, spacing: 6) {
                                            ExportHighlightArtworkView(
                                                layout: item.layout,
                                                images: imgs,
                                                placeholderBg: inlineBg,
                                                placeholderIcon: ink3
                                            )
                                            .frame(height: 140)
                                            .clipShape(RoundedRectangle(cornerRadius: 9, style: .continuous))
                                            Text(item.kicker)
                                                .font(.caption2.weight(.semibold))
                                                .foregroundStyle(ink3)
                                            Text(item.title)
                                                .font(.caption.weight(.semibold))
                                                .foregroundStyle(ink)
                                                .lineLimit(1)
                                            Text(item.date)
                                                .font(.caption2.monospacedDigit())
                                                .foregroundStyle(ink2)
                                        }
                                        .frame(maxWidth: .infinity, alignment: .leading)
                                        .padding(9)
                                        .background(cardBg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                        .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                                    }
                                    if pair.count == 1 {
                                        Color.clear.frame(maxWidth: .infinity)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Footprint Map & Top Cities
            VStack(alignment: .leading, spacing: 8) {
                exportHeading(
                    String(localized: "足迹版图"),
                    leads: fogResult.citiesCount > 0 ? [
                        (value: "\(fogResult.provincesCount)", unit: String(localized: "个省")),
                        (value: "\(fogResult.citiesCount)", unit: String(localized: "座城市")),
                    ] : []
                )
                VStack(spacing: 10) {
                    ReviewFootprintCanvas(
                        cities: cities,
                        weights: fogResult.weights,
                        trips: filteredTrips,
                        placeCoordinates: visitedCoordinates,
                        availableYears: availableYears,
                        highlightedCityId: nil,
                        fitToVisited: true,
                        forceLightStyle: true
                    )
                    .frame(width: 344, height: 210)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    if !fogResult.topCities.isEmpty {
                        let topSix = Array(fogResult.topCities.prefix(6))
                        let maxCount = max(1, topSix.first?.count ?? 1)
                        VStack(spacing: 6) {
                            ForEach(topSix, id: \.id) { city in
                                let ratio = CGFloat(city.count) / CGFloat(maxCount)
                                HStack(spacing: 8) {
                                    Text(city.name)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(ink)
                                        .lineLimit(1)
                                        .minimumScaleFactor(0.82)
                                        .frame(width: 58, alignment: .leading)
                                    ZStack(alignment: .leading) {
                                        Capsule().fill(inlineBg).frame(height: 7)
                                        Capsule()
                                            .fill(ink.opacity(0.28 + 0.55 * Double(ratio)))
                                            .frame(width: max(8, 190 * ratio), height: 7)
                                    }
                                    .frame(width: 190, alignment: .leading)
                                    Spacer(minLength: 4)
                                    Text("\(city.count) 条")
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(ink2)
                                        .lineLimit(1)
                                        .fixedSize(horizontal: true, vertical: false)
                                }
                            }
                        }
                    }
                }
                .padding(12)
                .background(cardBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
            }

            // Trip Cover Cards with Floating White Route Silhouette
            if !filteredTrips.isEmpty {
                let totalTripDays = filteredTrips.reduce(0) { $0 + $1.dayCount }
                let pairs = stride(from: 0, to: filteredTrips.count, by: 2).map {
                    Array(filteredTrips[$0..<min($0 + 2, filteredTrips.count)])
                }
                VStack(alignment: .leading, spacing: 8) {
                    exportHeading(
                        String(localized: "旅程轨迹"),
                        leads: [
                            (value: "\(filteredTrips.count)", unit: String(localized: "次")),
                            (value: "\(totalTripDays)", unit: String(localized: "天在路上")),
                        ]
                    )
                    VStack(spacing: 8) {
                        ForEach(Array(pairs.enumerated()), id: \.offset) { _, pair in
                            HStack(spacing: 8) {
                                ForEach(pair) { trip in
                                    let coverPath = trip.momentIds.compactMap { momentsById[$0] }.flatMap(\.media).first?.thumbUrl
                                    let coverImg = coverPath.flatMap { preloadedImages[$0] }
                                    let tint = OTTheme.tripColor(for: trip, allYears: availableYears)
                                    let isSingleRow = filteredTrips.count == 1

                                    ZStack {
                                        if let coverImg {
                                            Color.clear
                                                .overlay {
                                                    Image(uiImage: coverImg)
                                                        .resizable()
                                                        .scaledToFill()
                                                        .brightness(-0.18)
                                                }
                                                .clipped()
                                        } else {
                                            LinearGradient(
                                                colors: [tint.opacity(0.75), Color(hex: 0x1E1D1A)],
                                                startPoint: .topLeading,
                                                endPoint: .bottomTrailing
                                            )
                                        }

                                        LinearGradient(
                                            colors: [Color.black.opacity(0.25), Color.black.opacity(0.08), Color.black.opacity(0.72)],
                                            startPoint: .top,
                                            endPoint: .bottom
                                        )

                                        TripRouteGlyphView(
                                            trip: trip,
                                            placesById: placesById,
                                            availableYears: availableYears,
                                            strokeColor: .white.opacity(0.95),
                                            lineWidth: 2.1
                                        )
                                        .padding(.horizontal, isSingleRow ? 64 : 22)
                                        .padding(.top, 18)
                                        .padding(.bottom, 36)

                                        VStack(alignment: .leading) {
                                            HStack {
                                                Text(shortExportDate(trip.startDate))
                                                    .font(.caption2.monospacedDigit().weight(.semibold))
                                                    .foregroundStyle(.white.opacity(0.9))
                                                Spacer()
                                            }
                                            Spacer()
                                            VStack(alignment: .leading, spacing: 1) {
                                                Text(trip.title)
                                                    .font(.caption.weight(.semibold))
                                                    .foregroundStyle(.white)
                                                    .lineLimit(1)
                                                let daysPart = String(localized: "\(trip.dayCount) 天")
                                                let kmPart = trip.totalKm > 0 ? " · \(Int(trip.totalKm.rounded()).formatted()) km" : ""
                                                Text(daysPart + kmPart)
                                                    .font(.caption2.monospacedDigit())
                                                    .foregroundStyle(.white.opacity(0.78))
                                                    .lineLimit(1)
                                            }
                                        }
                                        .padding(10)
                                    }
                                    .frame(maxWidth: .infinity)
                                    .frame(height: isSingleRow ? 180 : 132)
                                    .clipShape(RoundedRectangle(cornerRadius: 13, style: .continuous))
                                }
                                if pair.count == 1 && filteredTrips.count > 1 {
                                    Color.clear.frame(maxWidth: .infinity)
                                }
                            }
                        }
                    }
                }
            }

            // Editorial Framed Restaurant Menu
            if !foodCourses.isEmpty {
                VStack(spacing: 16) {
                    VStack(spacing: 4) {
                        HStack(spacing: 8) {
                            Rectangle().fill(ink3.opacity(0.5)).frame(width: 24, height: 0.75)
                            Text(menuYearSpanLabel)
                                .font(.caption2.monospacedDigit().weight(.medium))
                                .tracking(2)
                                .foregroundStyle(ink3)
                            Rectangle().fill(ink3.opacity(0.5)).frame(width: 24, height: 0.75)
                        }
                        Text(isLife ? String(localized: "人生菜单") : String(localized: "年度菜单"))
                            .font(.system(size: 20, weight: .bold, design: .serif))
                            .tracking(AppLocale.isChinese ? 5 : 1)
                            .foregroundStyle(ink)
                        let dishPart = String(localized: "\(foodTotal) 道")
                        let cityPart = foodCitiesCount > 1 ? " · " + String(localized: "\(foodCitiesCount) 城") : ""
                        Text(dishPart + cityPart)
                            .font(.caption2.monospacedDigit())
                            .foregroundStyle(ink2)
                    }
                    .frame(maxWidth: .infinity)

                    ForEach(foodCourses) { course in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack(spacing: 6) {
                                Circle().fill(course.exportColor).frame(width: 5, height: 5)
                                Text(course.title)
                                    .font(.system(size: 14, weight: .bold, design: .serif))
                                    .tracking(AppLocale.isChinese ? 2.5 : 0.5)
                                    .foregroundStyle(ink)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                Rectangle().fill(borderColor).frame(height: 1)
                                Text(String(localized: "\(course.items.count) 道"))
                                    .font(.caption2.monospacedDigit())
                                    .foregroundStyle(ink3)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                            }

                            ForEach(course.items) { m in
                                let place = m.placeId.flatMap { placesById[$0] }
                                let c = m.cost!
                                let title = !c.items.isEmpty ? c.items.joined(separator: "、") : (place?.name ?? String(localized: "旅途美食"))
                                let rawCity = place.map { GeoMath.stripCitySuffix($0.city) } ?? ""
                                let displayCity = (!rawCity.isEmpty && !title.contains(rawCity)) ? rawCity : ""

                                HStack(spacing: 8) {
                                    ZStack {
                                        Circle().fill(cardBg)
                                        if let thumb = m.media.first, let uiImg = preloadedImages[thumb.thumbUrl] {
                                            Image(uiImage: uiImg)
                                                .resizable()
                                                .scaledToFill()
                                                .saturation(course.isAvoid ? 0 : 1)
                                                .clipShape(Circle())
                                                .padding(2)
                                        } else {
                                            Image(systemName: "fork.knife")
                                                .font(.system(size: 10))
                                                .foregroundStyle(ink3)
                                        }
                                    }
                                    .frame(width: 34, height: 34)
                                    .overlay(Circle().strokeBorder(borderColor, lineWidth: 1))

                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(title)
                                            .font(.caption.weight(.medium))
                                            .foregroundStyle(course.isAvoid ? ink2 : ink)
                                            .strikethrough(course.isAvoid, color: ink2)
                                            .lineLimit(1)
                                        HStack(spacing: 5) {
                                            Text(GeoMath.formatDateZh(m.dateKey, includeYear: isLife))
                                            if let amt = c.amount, amt > 0 {
                                                let ppl = max(1, c.people ?? 1)
                                                let perPerson = amt / Double(ppl)
                                                let formatted = GeoMath.formatCurrency(perPerson, currency: c.currency)
                                                Text(ppl > 1 ? String(localized: "\(formatted)/人") : formatted)
                                                    .foregroundStyle(ink2)
                                            }
                                        }
                                        .font(.caption2.monospacedDigit())
                                        .foregroundStyle(ink3)
                                    }
                                    .layoutPriority(1)

                                    if !displayCity.isEmpty {
                                        DottedLeaderLine()
                                            .stroke(ink3.opacity(0.45), style: StrokeStyle(lineWidth: 1, lineCap: .round, dash: [1, 3.5]))
                                            .frame(minWidth: 10, maxHeight: 1)
                                        Text(displayCity)
                                            .font(.caption2.weight(.medium))
                                            .foregroundStyle(ink2)
                                            .fixedSize()
                                    } else {
                                        Spacer(minLength: 4)
                                    }
                                }
                            }
                        }
                    }
                }
                .padding(.horizontal, 14)
                .padding(.vertical, 16)
                .background(inlineBg, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 16, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                .overlay(RoundedRectangle(cornerRadius: 11, style: .continuous).strokeBorder(borderColor, lineWidth: 1).padding(4.5))
            }

            // Organization Member Contributions
            if !memberRows.isEmpty {
                let maxMoments = max(1, memberRows.first?.moments ?? 1)
                VStack(alignment: .leading, spacing: 8) {
                    exportHeading(String(localized: "同行贡献"), detail: String(localized: "\(memberRows.count) 位成员"))
                    VStack(spacing: 10) {
                        ForEach(memberRows) { row in
                            let share = max(0.06, Double(row.moments) / Double(maxMoments))
                            VStack(alignment: .leading, spacing: 5) {
                                HStack(spacing: 8) {
                                    AuthorAvatarView(
                                        name: row.member.name,
                                        hexColor: row.member.avatarColor,
                                        email: row.member.email,
                                        size: 28,
                                        preloadedImage: preloadedAvatars[row.member.email]
                                    )
                                    VStack(alignment: .leading, spacing: 1) {
                                        Text(row.member.name)
                                            .font(.caption.weight(.semibold))
                                            .foregroundStyle(ink)
                                        Text("\(row.moments) 条记录 · \(row.photos) 张照片")
                                            .font(.caption2.monospacedDigit())
                                            .foregroundStyle(ink2)
                                    }
                                    Spacer()
                                    if !row.spendingTotals.isEmpty {
                                        VStack(alignment: .trailing, spacing: 1) {
                                            ForEach(row.spendingTotals, id: \.currency) { entry in
                                                Text(GeoMath.formatCurrency(entry.total, currency: entry.currency))
                                                    .font(.caption2.monospacedDigit().weight(.semibold))
                                                    .foregroundStyle(ink)
                                            }
                                        }
                                    }
                                }
                                ZStack(alignment: .leading) {
                                    Capsule().fill(inlineBg).frame(width: 344, height: 5)
                                    Capsule()
                                        .fill(Color(hexString: row.member.avatarColor, fallback: ink).opacity(0.85))
                                        .frame(width: max(12, 344 * share), height: 5)
                                }
                            }
                        }
                    }
                    .padding(12)
                    .background(cardBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                }
            }

            // Editorial Footer
            HStack {
                Text(spaceName)
                    .font(.caption2.weight(.medium))
                    .foregroundStyle(ink3)
                Spacer()
                Text(isLife
                     ? String(localized: "OurTrips · 人生旅行档案")
                     : String(localized: "OurTrips · \(String(selectedYear ?? 0)) 年度回顾"))
                    .font(.caption2.monospacedDigit())
                    .foregroundStyle(ink3)
            }
            .padding(.top, 4)
        }
        .padding(20)
        .frame(width: 408)
        .background(paperBg)
        .environment(\.colorScheme, .light)
    }

    private func shortExportDate(_ dateKey: String) -> String {
        let parts = dateKey.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return dateKey }
        return isLife ? "\(parts[0]).\(parts[1]).\(parts[2])" : "\(parts[1]).\(parts[2])"
    }

    private func exportHeading(
        _ title: String,
        detail: String? = nil,
        leads: [(value: String, unit: String)] = []
    ) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline) {
                Text(title)
                    .font(.caption.weight(.semibold))
                    .tracking(0.6)
                    .foregroundStyle(ink2)
                if let detail {
                    Spacer()
                    Text(detail)
                        .font(.caption2.monospacedDigit())
                        .foregroundStyle(ink3)
                }
            }
            if !leads.isEmpty {
                HStack(alignment: .firstTextBaseline, spacing: 14) {
                    ForEach(Array(leads.enumerated()), id: \.offset) { _, lead in
                        HStack(alignment: .firstTextBaseline, spacing: 3) {
                            Text(lead.value)
                                .font(.system(size: 26, weight: .bold).monospacedDigit())
                                .tracking(-0.8)
                                .foregroundStyle(ink)
                            Text(lead.unit)
                                .font(.caption.weight(.medium))
                                .foregroundStyle(ink2)
                        }
                    }
                }
            }
        }
    }

    private func exportMosaicSection(year: Int) -> some View {
        let byDay = Dictionary(grouping: filteredMoments, by: \.dateKey)
        let activeDays = Set(filteredMoments.map(\.dateKey)).count
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let tripRanges = filteredTrips.map { ($0.startDate, $0.endDate) }
        func isTripDay(_ dk: String) -> Bool {
            tripRanges.contains { $0.0 <= dk && dk <= $0.1 }
        }

        return VStack(alignment: .leading, spacing: 8) {
            exportHeading(String(localized: "每一天"), detail: String(localized: "\(activeDays) 天有迹可循"))
            VStack(spacing: 4) {
                ForEach(1...12, id: \.self) { m in
                    let daysCount = cal.range(of: .day, in: .month, for: cal.date(from: DateComponents(year: year, month: m, day: 1))!)?.count ?? 30
                    let monthTotal = (1...daysCount).reduce(0) { sum, d in
                        sum + (byDay[String(format: "%04d-%02d-%02d", year, m, d)]?.count ?? 0)
                    }
                    HStack(spacing: 5) {
                        Text(GeoMath.formatMonthCompact(month: m))
                            .font(.system(size: 9, weight: .medium, design: .monospaced))
                            .foregroundStyle(ink3)
                            .frame(width: 24, alignment: .trailing)

                        HStack(spacing: 1.5) {
                            ForEach(1...daysCount, id: \.self) { d in
                                let dk = String(format: "%04d-%02d-%02d", year, m, d)
                                let prevDk = d > 1 ? String(format: "%04d-%02d-%02d", year, m, d - 1) : nil
                                let nextDk = d < daysCount ? String(format: "%04d-%02d-%02d", year, m, d + 1) : nil
                                let list = byDay[dk] ?? []
                                let hasPhoto = list.contains { !$0.media.isEmpty }
                                let hasWords = !list.isEmpty && !hasPhoto
                                let inTrip = isTripDay(dk)
                                let prevInTrip = prevDk.map(isTripDay) ?? false
                                let nextInTrip = nextDk.map(isTripDay) ?? false

                                ZStack {
                                    if inTrip {
                                        UnevenRoundedRectangle(
                                            topLeadingRadius: prevInTrip ? 0 : 3,
                                            bottomLeadingRadius: prevInTrip ? 0 : 3,
                                            bottomTrailingRadius: nextInTrip ? 0 : 3,
                                            topTrailingRadius: nextInTrip ? 0 : 3,
                                            style: .continuous
                                        )
                                        .fill(Color(hex: 0x3B82F6, alpha: 0.16))
                                        .padding(.horizontal, -0.75)
                                        .padding(.vertical, -1)
                                    }
                                    if hasPhoto {
                                        RoundedRectangle(cornerRadius: 2, style: .continuous)
                                            .fill(Color(hex: 0x2563EB))
                                            .padding(.vertical, 0.5)
                                    } else if hasWords {
                                        RoundedRectangle(cornerRadius: 2, style: .continuous)
                                            .fill(ink.opacity(0.72))
                                            .padding(.vertical, 0.5)
                                    } else {
                                        Circle()
                                            .fill(inTrip ? Color(hex: 0x2563EB, alpha: 0.35) : borderColor)
                                            .frame(width: 2.5, height: 2.5)
                                    }
                                }
                                .frame(maxWidth: .infinity)
                                .frame(height: 9)
                            }
                            if daysCount < 31 {
                                ForEach(0..<(31 - daysCount), id: \.self) { _ in
                                    Color.clear.frame(maxWidth: .infinity).frame(height: 9)
                                }
                            }
                        }

                        Text(monthTotal > 0 ? "\(monthTotal)" : "")
                            .font(.system(size: 9, design: .monospaced))
                            .foregroundStyle(ink3)
                            .frame(width: 18, alignment: .trailing)
                    }
                }
            }
            .padding(10)
            .background(cardBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
        }
    }
}

private struct ShareActivitySheet: UIViewControllerRepresentable {
    let items: [Any]

    func makeUIViewController(context: Context) -> UIActivityViewController {
        UIActivityViewController(activityItems: items, applicationActivities: nil)
    }

    func updateUIViewController(_ uiViewController: UIActivityViewController, context: Context) {}
}
