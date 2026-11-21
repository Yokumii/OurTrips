import CoreLocation
import SwiftUI
import UIKit

/// Annual & All-Time ("人生") Review tab mirroring OurTrips Web's `ReviewView`:
/// Photo-cutout giant title, big tabular metrics (with multi-currency support), 365-day mosaic,
/// interactive city footprint canvas, route-glyph trip cards, interactive editorial food menu,
/// per-currency org member contributions, and full-content long-image export.
struct ReviewTabView: View {
    @Environment(AppState.self) private var appState

    private struct ExportedSharePayload: Identifiable {
        let id = UUID()
        let image: UIImage
    }

    @State private var selectedYear: Int? = nil // nil = 人生
    @State private var highlightedCityId: String? = nil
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

    private var fogResult: FogOfWarResult {
        let placesById = appState.placesById
        let coords = filteredMoments.compactMap { m -> CLLocationCoordinate2D? in
            guard let pid = m.placeId, let p = placesById[pid] else { return nil }
            return CLLocationCoordinate2D(latitude: p.latitude, longitude: p.longitude)
        }
        return cityStore.computeFogOfWar(coordinates: coords)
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

    fileprivate struct HighlightItem: Identifiable {
        let id: String
        let kicker: String
        let title: String
        let date: String
        let thumb: MediaDTO?
        let dateKey: String
    }

    private var highlightItems: [HighlightItem] {
        let moments = filteredMoments
        guard !moments.isEmpty else { return [] }
        let byDay = Dictionary(grouping: moments, by: \.dateKey)
        let busiest = byDay.max { $0.value.count < $1.value.count }
        let first = moments.first!
        let last = moments.last!
        let streak = computeLongestStreak(dayKeys: Array(byDay.keys).sorted())

        var items: [HighlightItem] = [
            HighlightItem(
                id: "first",
                kicker: String(localized: "第一条"),
                title: first.text.isEmpty ? (first.placeId.flatMap { appState.placesById[$0]?.name } ?? String(localized: "一张照片")) : String(first.text.prefix(18)),
                date: GeoMath.formatDateZh(first.dateKey),
                thumb: first.media.first,
                dateKey: first.dateKey
            )
        ]

        if let busiest, busiest.value.count > 1 {
            items.append(HighlightItem(
                id: "busiest",
                kicker: String(localized: "最满的一天"),
                title: String(localized: "记了 \(busiest.value.count) 条"),
                date: GeoMath.formatDateZh(busiest.key),
                thumb: busiest.value.flatMap(\.media).first,
                dateKey: busiest.key
            ))
        }

        if streak.length > 1 {
            items.append(HighlightItem(
                id: "streak",
                kicker: String(localized: "最长连续记录"),
                title: String(localized: "连续 \(streak.length) 天"),
                date: String(localized: "\(GeoMath.formatDateZh(streak.startKey))起"),
                thumb: byDay[streak.startKey]?.flatMap(\.media).first,
                dateKey: streak.startKey
            ))
        }

        if last.id != first.id {
            items.append(HighlightItem(
                id: "last",
                kicker: String(localized: "最近一条"),
                title: last.text.isEmpty ? (last.placeId.flatMap { appState.placesById[$0]?.name } ?? String(localized: "一张照片")) : String(last.text.prefix(18)),
                date: GeoMath.formatDateZh(last.dateKey),
                thumb: last.media.first,
                dateKey: last.dateKey
            ))
        }

        return items
    }

    fileprivate struct FoodCourse: Identifiable {
        let title: String
        let color: Color
        let exportColor: Color
        let items: [MomentDTO]
        var id: String { title }
    }

    private var foodCourses: (total: Int, courses: [FoodCourse]) {
        let foodMoments = filteredMoments.filter { m in
            guard let c = m.cost else { return false }
            return c.kind == .food || c.verdict != nil
        }
        let signature = foodMoments.filter { $0.cost?.verdict == .good }
        let daily = foodMoments.filter { $0.cost?.verdict == .ok || $0.cost?.verdict == nil }
        let avoid = foodMoments.filter { $0.cost?.verdict == .bad }
        let courses = [
            FoodCourse(title: String(localized: "招牌"), color: OTTheme.good, exportColor: Color(hex: 0x15803D), items: signature),
            FoodCourse(title: String(localized: "家常"), color: OTTheme.warn, exportColor: Color(hex: 0xD97706), items: daily),
            FoodCourse(title: String(localized: "避雷"), color: OTTheme.danger, exportColor: Color(hex: 0xDC2626), items: avoid),
        ].filter { !$0.items.isEmpty }
        return (foodMoments.count, courses)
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

    var body: some View {
        NavigationStack {
            ZStack {
                OTTheme.background.ignoresSafeArea()

                if appState.snapshot != nil {
                    ScrollView {
                        VStack(alignment: .leading, spacing: 26) {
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
                        .padding(.horizontal, 16)
                        .padding(.vertical, 12)
                        .padding(.bottom, 24)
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

    // MARK: - Photo-Collage Cutout Hero & Stat Counters

    private var reviewHeroSection: some View {
        let space = appState.currentSpace
        let roleSuffix = (space?.isOrganization ?? false)
            ? String(localized: "\(appState.snapshot?.members.count ?? 0) 人共建")
            : String(localized: "个人旅行档案")
        let subtitle = "\(space?.name ?? "OurTrips") · \(roleSuffix)"
        let heroText = isLife ? String(localized: "人生") : String(selectedYear ?? 0)
        let collagePicks = Array(allMedia.prefix(8))
        let stats = heroStats

        return VStack(alignment: .leading, spacing: 14) {
            Text(subtitle)
                .font(.caption)
                .foregroundStyle(OTTheme.inkTertiary)

            // Cutout Giant Title filled with photo collage
            ZStack(alignment: .leading) {
                if !collagePicks.isEmpty {
                    let cols = Array(repeating: GridItem(.flexible(), spacing: 0), count: min(4, max(2, collagePicks.count)))
                    LazyVGrid(columns: cols, spacing: 0) {
                        ForEach(0..<min(8, max(collagePicks.count, 4)), id: \.self) { idx in
                            let item = collagePicks[idx % collagePicks.count]
                            AuthenticatedImageView(path: item.thumbUrl, mimeTypeHint: item.mimeType, contentMode: .fill)
                                .frame(height: 54)
                                .clipped()
                        }
                    }
                    .frame(height: 108)
                    .mask(
                        Text(heroText)
                            .font(.system(size: isLife ? 84 : 92, weight: .black, design: .rounded))
                            .tracking(-3)
                            .frame(maxWidth: .infinity, alignment: .leading)
                    )
                } else {
                    Text(heroText)
                        .font(.system(size: isLife ? 80 : 88, weight: .black, design: .rounded))
                        .tracking(-3)
                        .foregroundStyle(OTTheme.ink)
                }
            }

            let statCols = Array(repeating: GridItem(.flexible(), spacing: 10), count: 3)
            LazyVGrid(columns: statCols, alignment: .leading, spacing: 12) {
                ForEach(stats, id: \.label) { stat in
                    VStack(alignment: .leading, spacing: 2) {
                        Text(stat.value)
                            .font(.title2.monospacedDigit().weight(.bold))
                            .foregroundStyle(OTTheme.ink)
                            .lineLimit(1)
                            .minimumScaleFactor(0.7)
                        Text(stat.label)
                            .font(.caption2)
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                    }
                    .frame(maxWidth: .infinity, alignment: .leading)
                    .otCard(padding: 12, cornerRadius: 14)
                }
            }
        }
    }

    // MARK: - Life Mode: Every Year List

    @ViewBuilder
    private var lifeYearRowsSection: some View {
        let rows = lifeYearRows
        if !rows.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                sectionHeading(String(localized: "每一年"), detail: String(localized: "\(rows.count) 年"))

                VStack(spacing: 8) {
                    ForEach(rows) { row in
                        Button {
                            withAnimation(.spring(duration: 0.25)) {
                                selectedYear = row.year
                                highlightedCityId = nil
                            }
                        } label: {
                            HStack {
                                Text(String(row.year))
                                    .font(.title3.monospaced().weight(.bold))
                                    .foregroundStyle(OTTheme.ink)
                                Spacer()
                                let baseSummary = String(localized: "\(row.moments) 时刻 · \(row.days) 天 · \(row.cities) 城")
                                let tripsSuffix = row.trips == 0 ? "" : " · " + String(localized: "\(row.trips) 旅程")
                                Text(baseSummary + tripsSuffix)
                                    .font(.caption.monospaced())
                                    .foregroundStyle(OTTheme.inkSecondary)
                                Image(systemName: "chevron.right")
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(OTTheme.inkTertiary)
                            }
                            .otCard(padding: 14, cornerRadius: 16)
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
    }

    // MARK: - Single Year 365-Day Mosaic Wall

    private func yearMosaicSection(year: Int) -> some View {
        let byDay = Dictionary(grouping: filteredMoments, by: \.dateKey)
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!

        return VStack(alignment: .leading, spacing: 10) {
            sectionHeading(String(localized: "每一天"), detail: String(localized: "\(totalDays) 天有迹可循"))

            VStack(spacing: 5) {
                ForEach(1...12, id: \.self) { m in
                    let daysCount = cal.range(of: .day, in: .month, for: cal.date(from: DateComponents(year: year, month: m, day: 1))!)?.count ?? 30
                    let monthTotal = (1...daysCount).reduce(0) { sum, d in
                        sum + (byDay[String(format: "%04d-%02d-%02d", year, m, d)]?.count ?? 0)
                    }

                    HStack(spacing: 6) {
                        Text(GeoMath.formatMonthCompact(month: m))
                            .font(.system(size: 10, weight: .medium, design: .monospaced))
                            .foregroundStyle(OTTheme.inkTertiary)
                            .frame(width: 28, alignment: .trailing)

                        HStack(spacing: 2) {
                            ForEach(1...daysCount, id: \.self) { d in
                                let dk = String(format: "%04d-%02d-%02d", year, m, d)
                                let list = byDay[dk] ?? []
                                let hasPhoto = list.contains { !$0.media.isEmpty }
                                let isTripDay = filteredTrips.contains { $0.startDate <= dk && dk <= $0.endDate }

                                RoundedRectangle(cornerRadius: 2.5, style: .continuous)
                                    .fill(
                                        hasPhoto ? OTTheme.accent
                                        : !list.isEmpty ? OTTheme.ink
                                        : isTripDay ? OTTheme.accent.opacity(0.26)
                                        : OTTheme.border.opacity(0.65)
                                    )
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 11)
                                    .onTapGesture {
                                        if !list.isEmpty {
                                            appState.openCalendarDate(dk)
                                        }
                                    }
                            }
                        }

                        Text(monthTotal > 0 ? "\(monthTotal)" : "")
                            .font(.system(size: 10, design: .monospaced))
                            .foregroundStyle(OTTheme.inkTertiary)
                            .frame(width: 20, alignment: .trailing)
                    }
                }
            }
            .otCard(padding: 12, cornerRadius: 18)
        }
    }

    // MARK: - Single Year Highlights

    @ViewBuilder
    private var yearHighlightsSection: some View {
        let items = highlightItems
        if !items.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                sectionHeading(String(localized: "高光时刻"), detail: nil)
                let cols = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]
                LazyVGrid(columns: cols, spacing: 10) {
                    ForEach(items) { item in
                        highlightCard(item)
                    }
                }
            }
        }
    }

    private func highlightCard(_ item: HighlightItem) -> some View {
        Button {
            appState.openCalendarDate(item.dateKey)
        } label: {
            VStack(alignment: .leading, spacing: 6) {
                if let thumb = item.thumb {
                    Color.clear
                        .frame(height: 88)
                        .overlay {
                            AuthenticatedImageView(path: thumb.thumbUrl, mimeTypeHint: thumb.mimeType, contentMode: .fill)
                        }
                        .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                }
                Text(item.kicker)
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(OTTheme.inkTertiary)
                Text(item.title)
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)
                Text(item.date)
                    .font(.caption2.monospaced())
                    .foregroundStyle(OTTheme.inkSecondary)
            }
            .frame(maxWidth: .infinity, alignment: .leading)
            .otCard(padding: 12, cornerRadius: 16)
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

    // MARK: - City Footprint Map & Top Cities Ranking

    private var footprintMapSection: some View {
        let fog = fogResult
        return VStack(alignment: .leading, spacing: 10) {
            sectionHeading(
                String(localized: "足迹版图"),
                detail: fog.citiesCount > 0 ? String(localized: "\(fog.provincesCount) 省 · \(fog.citiesCount) 城") : nil
            )

            VStack(spacing: 12) {
                ReviewFootprintCanvas(
                    cities: cityStore.cities,
                    weights: fog.weights,
                    trips: filteredTrips,
                    availableYears: appState.availableYears,
                    highlightedCityId: highlightedCityId
                )
                .frame(height: 220)
                .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))

                if !fog.topCities.isEmpty {
                    let topSix = Array(fog.topCities.prefix(6))
                    let maxCount = max(1, topSix.first?.count ?? 1)
                    VStack(spacing: 8) {
                        ForEach(topSix, id: \.id) { city in
                            let isHighlighted = highlightedCityId == city.id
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

                                    GeometryReader { g in
                                        let ratio = CGFloat(city.count) / CGFloat(maxCount)
                                        RoundedRectangle(cornerRadius: 4, style: .continuous)
                                            .fill(isHighlighted ? OTTheme.accent : OTTheme.ink.opacity(0.75))
                                            .frame(width: max(8, g.size.width * ratio), height: 8)
                                            .frame(maxHeight: .infinity, alignment: .center)
                                    }
                                    .frame(height: 16)

                                    Text("\(city.count) 条")
                                        .font(.caption.monospaced())
                                        .foregroundStyle(OTTheme.inkSecondary)
                                }
                            }
                            .buttonStyle(.plain)
                        }
                    }
                }
            }
            .otCard(padding: 14, cornerRadius: 18)
        }
    }

    // MARK: - Trip Cards with Route Outline Glyphs

    private var tripRouteCardsSection: some View {
        VStack(alignment: .leading, spacing: 10) {
            sectionHeading(String(localized: "旅程轨迹"), detail: String(localized: "\(filteredTrips.count) 段旅程"))

            VStack(spacing: 10) {
                ForEach(filteredTrips) { trip in
                    let cover = trip.momentIds.compactMap { appState.momentsById[$0] }.flatMap(\.media).first
                    Button {
                        appState.openTripOnMap(trip.id)
                    } label: {
                        HStack(spacing: 12) {
                            TripRouteGlyphView(
                                trip: trip,
                                placesById: appState.placesById,
                                availableYears: appState.availableYears
                            )
                            .frame(width: 56, height: 56)
                            .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))

                            VStack(alignment: .leading, spacing: 4) {
                                Text(trip.title)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(OTTheme.ink)
                                    .lineLimit(1)
                                let daysPart = String(localized: "\(trip.dayCount) 天")
                                let kmPart = trip.totalKm > 0 ? " · \(Int(trip.totalKm.rounded())) km" : ""
                                Text("\(GeoMath.formatDateRangeZh(startDate: trip.startDate, endDate: trip.endDate)) · \(daysPart)\(kmPart)")
                                    .font(.caption2.monospaced())
                                    .foregroundStyle(OTTheme.inkSecondary)
                                    .lineLimit(1)
                            }

                            Spacer(minLength: 4)

                            if let cover {
                                AuthenticatedImageView(path: cover.thumbUrl, mimeTypeHint: cover.mimeType, contentMode: .fill)
                                    .frame(width: 48, height: 48)
                                    .clipShape(RoundedRectangle(cornerRadius: 10, style: .continuous))
                            }
                        }
                        .otCard(padding: 12, cornerRadius: 16)
                    }
                    .buttonStyle(.plain)
                }
            }
        }
    }

    // MARK: - Editorial Food Menu (招牌 / 家常 / 避雷)

    @ViewBuilder
    private var foodMenuSection: some View {
        let placesById = appState.placesById
        let menu = foodCourses

        if !menu.courses.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                sectionHeading(String(localized: "旅途风味菜单"), detail: String(localized: "\(menu.total) 餐"))

                VStack(alignment: .leading, spacing: 14) {
                    ForEach(menu.courses) { course in
                        VStack(alignment: .leading, spacing: 8) {
                            Text(course.title)
                                .font(.caption.weight(.bold))
                                .foregroundStyle(course.color)
                                .padding(.horizontal, 8)
                                .padding(.vertical, 3)
                                .background(course.color.opacity(0.15), in: Capsule())

                            ForEach(course.items) { m in
                                let place = m.placeId.flatMap { placesById[$0] }
                                let c = m.cost!
                                let title = !c.items.isEmpty ? c.items.joined(separator: "、") : (place?.name ?? String(localized: "旅途美食"))
                                let city = place.map { GeoMath.stripCitySuffix($0.city) } ?? ""

                                Button {
                                    if !m.media.isEmpty {
                                        appState.openLightbox(media: m.media, index: 0)
                                    } else {
                                        appState.openCalendarDate(m.dateKey)
                                    }
                                } label: {
                                    HStack(spacing: 10) {
                                        if let thumb = m.media.first {
                                            AuthenticatedImageView(path: thumb.thumbUrl, mimeTypeHint: thumb.mimeType, contentMode: .fill)
                                                .frame(width: 40, height: 40)
                                                .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                        }
                                        VStack(alignment: .leading, spacing: 2) {
                                            Text(title)
                                                .font(.subheadline.weight(.medium))
                                                .foregroundStyle(OTTheme.ink)
                                                .lineLimit(1)
                                            Text("\(city.isEmpty ? "" : "\(city) · ")\(GeoMath.formatDateZh(m.dateKey))")
                                                .font(.caption2.monospaced())
                                                .foregroundStyle(OTTheme.inkTertiary)
                                        }
                                        Spacer()
                                        if let amt = c.amount, amt > 0 {
                                            let ppl = max(1, c.people ?? 1)
                                            let perPerson = amt / Double(ppl)
                                            let formatted = GeoMath.formatCurrency(perPerson, currency: c.currency)
                                            Text(ppl > 1 ? String(localized: "\(formatted)/人") : formatted)
                                                .font(.caption.monospaced().weight(.medium))
                                                .foregroundStyle(OTTheme.inkSecondary)
                                        }
                                        Image(systemName: m.media.isEmpty ? "calendar" : "chevron.right")
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(OTTheme.inkTertiary)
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
                .otCard(padding: 14, cornerRadius: 18)
            }
        }
    }

    // MARK: - Organization Member Contribution Leaderboard

    @ViewBuilder
    private var memberContributionsSection: some View {
        let rows = memberContributionRows
        if !rows.isEmpty {
            VStack(alignment: .leading, spacing: 10) {
                sectionHeading(String(localized: "同行贡献"), detail: String(localized: "\(rows.count) 位成员"))

                VStack(spacing: 10) {
                    ForEach(rows) { row in
                        HStack(spacing: 10) {
                            AuthorAvatarView(name: row.member.name, hexColor: row.member.avatarColor, size: 32)
                            VStack(alignment: .leading, spacing: 2) {
                                Text(row.member.name)
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(OTTheme.ink)
                                Text("\(row.moments) 条记录 · \(row.photos) 张照片")
                                    .font(.caption2.monospaced())
                                    .foregroundStyle(OTTheme.inkSecondary)
                            }
                            Spacer()
                            if !row.spendingTotals.isEmpty {
                                VStack(alignment: .trailing, spacing: 2) {
                                    ForEach(row.spendingTotals, id: \.currency) { entry in
                                        Text(GeoMath.formatCurrency(entry.total, currency: entry.currency))
                                            .font(.caption.monospaced().weight(.semibold))
                                            .foregroundStyle(OTTheme.ink)
                                    }
                                }
                            }
                        }
                    }
                }
                .otCard(padding: 14, cornerRadius: 18)
            }
        }
    }

    private func sectionHeading(_ title: String, detail: String?) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(title)
                .font(.title3.weight(.bold))
                .foregroundStyle(OTTheme.ink)
            if let detail {
                Text(detail)
                    .font(.caption.monospaced())
                    .foregroundStyle(OTTheme.inkTertiary)
            }
            Spacer()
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
        let collageMedia = Array(allMedia.prefix(8))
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
            if let t = h.thumb { thumbPaths.insert(t.thumbUrl) }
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

        let exportView = ReviewLongImageExportView(
            spaceName: space?.name ?? "OurTrips",
            subtitle: subtitle,
            isLife: isLife,
            selectedYear: selectedYear,
            heroStats: heroStats,
            collageThumbPaths: collageMedia.map(\.thumbUrl),
            lifeYearRows: isLife ? lifeYearRows : [],
            filteredMoments: filteredMoments,
            filteredTrips: trips,
            highlights: highlights,
            fogResult: fogResult,
            cities: cityStore.cities,
            placesById: placesById,
            momentsById: momentsById,
            availableYears: appState.availableYears,
            foodTotal: menu.total,
            foodCourses: menu.courses,
            memberRows: memberRows,
            preloadedImages: preloadedImages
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
}

// MARK: - Native Canvas Footprint Map for Review

struct ReviewFootprintCanvas: View {
    let cities: [CityBoundary]
    let weights: [String: Int]
    let trips: [TripDTO]
    let availableYears: [Int]
    let highlightedCityId: String?
    var forceLightStyle: Bool = false

    var body: some View {
        let canvasBg = forceLightStyle ? Color(hex: 0xF7F7F5) : OTTheme.inlineFill
        let canvasInk = forceLightStyle ? Color(hex: 0x21201C) : OTTheme.ink
        let canvasBorder = forceLightStyle ? Color(hex: 0xE9E9E7) : OTTheme.border
        let canvasAccent = forceLightStyle ? Color(hex: 0x2563EB) : OTTheme.accent

        Canvas { context, size in
            context.fill(Path(CGRect(origin: .zero, size: size)), with: .color(canvasBg))

            let litCities = cities.filter { weights[$0.id] != nil }
            var west = 73.5, east = 135.0, south = 18.0, north = 53.5
            if !litCities.isEmpty {
                west = min(west, litCities.map(\.west).min() ?? west)
                east = max(east, litCities.map(\.east).max() ?? east)
                south = min(south, litCities.map(\.south).min() ?? south)
                north = max(north, litCities.map(\.north).max() ?? north)
            }

            let midLatRad = ((south + north) / 2.0) * .pi / 180.0
            let squeeze = max(0.3, cos(midLatRad))
            let spanX = max((east - west) * squeeze, 1.0)
            let spanY = max(north - south, 1.0)
            let pad: CGFloat = 14
            let scale = min((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
            let ox = (size.width - spanX * scale) / 2
            let oy = (size.height - spanY * scale) / 2

            func project(_ lng: Double, _ lat: Double) -> CGPoint {
                CGPoint(x: ox + (lng - west) * squeeze * scale, y: oy + (north - lat) * scale)
            }

            let maxW = Double(max(1, weights.values.max() ?? 1))

            for city in cities {
                var path = Path()
                for poly in city.polygons {
                    for ring in poly where ring.count >= 3 {
                        path.move(to: project(ring[0].0, ring[0].1))
                        for pt in ring.dropFirst() {
                            path.addLine(to: project(pt.0, pt.1))
                        }
                        path.closeSubpath()
                    }
                }
                if let w = weights[city.id] {
                    let isHi = highlightedCityId == city.id
                    let alpha = isHi ? 0.92 : (0.28 + 0.55 * sqrt(Double(w) / maxW))
                    context.fill(path, with: .color(isHi ? canvasAccent.opacity(alpha) : canvasInk.opacity(alpha)))
                } else {
                    context.stroke(path, with: .color(canvasBorder), lineWidth: 0.45)
                }
            }

            // Draw trip routes over footprint using unified color & dash rules
            for trip in trips {
                let routeColor = OTTheme.tripColor(for: trip, allYears: availableYears)
                for seg in trip.segments {
                    let coords = GeoMath.coordinates(from: seg)
                    guard coords.count >= 2 else { continue }
                    var path = Path()
                    path.move(to: project(coords[0].longitude, coords[0].latitude))
                    for c in coords.dropFirst() {
                        path.addLine(to: project(c.longitude, c.latitude))
                    }
                    let isDash = seg.mode == .plane || seg.mode == .ferry || seg.straight
                    context.stroke(
                        path,
                        with: .color(routeColor.opacity(0.8)),
                        style: StrokeStyle(lineWidth: 1.5, lineCap: .round, dash: isDash ? [4, 3] : [])
                    )
                }
            }
        }
    }
}

/// Miniature route silhouette glyph rendered beside each trip card in Review.
struct TripRouteGlyphView: View {
    let trip: TripDTO
    let placesById: [String: PlaceDTO]
    let availableYears: [Int]

    var body: some View {
        Canvas { context, size in
            var lines: [[CLLocationCoordinate2D]] = trip.segments.compactMap { seg in
                let coords = GeoMath.coordinates(from: seg)
                return coords.count >= 2 ? coords : nil
            }
            if lines.isEmpty {
                let pts = trip.placeIds.compactMap { placesById[$0] }.map {
                    CLLocationCoordinate2D(latitude: $0.latitude, longitude: $0.longitude)
                }
                if pts.count >= 2 { lines = [pts] }
            }
            let flat = lines.flatMap { $0 }
            guard flat.count >= 2 else { return }

            let minLng = flat.map(\.longitude).min()!
            let maxLng = flat.map(\.longitude).max()!
            let minLat = flat.map(\.latitude).min()!
            let maxLat = flat.map(\.latitude).max()!
            let cosLat = max(0.3, cos(((minLat + maxLat) / 2) * .pi / 180))
            let spanX = max((maxLng - minLng) * cosLat, 0.05)
            let spanY = max(maxLat - minLat, 0.05)
            let pad: CGFloat = 9
            let scale = min((size.width - pad * 2) / spanX, (size.height - pad * 2) / spanY)
            let ox = (size.width - spanX * scale) / 2
            let oy = (size.height - spanY * scale) / 2

            let color = OTTheme.tripColor(for: trip, allYears: availableYears)
            for line in lines {
                var p = Path()
                p.move(to: CGPoint(x: ox + (line[0].longitude - minLng) * cosLat * scale, y: oy + (maxLat - line[0].latitude) * scale))
                for pt in line.dropFirst() {
                    p.addLine(to: CGPoint(x: ox + (pt.longitude - minLng) * cosLat * scale, y: oy + (maxLat - pt.latitude) * scale))
                }
                context.stroke(p, with: .color(color), style: StrokeStyle(lineWidth: 2.2, lineCap: .round, lineJoin: .round))
            }
        }
    }
}

// MARK: - Complete Long-Image Export View (Mirrors Full Review Content)

private struct ReviewLongImageExportView: View {
    let spaceName: String
    let subtitle: String
    let isLife: Bool
    let selectedYear: Int?
    let heroStats: [(value: String, label: String)]
    let collageThumbPaths: [String]
    let lifeYearRows: [ReviewTabView.LifeYearRow]
    let filteredMoments: [MomentDTO]
    let filteredTrips: [TripDTO]
    let highlights: [ReviewTabView.HighlightItem]
    let fogResult: FogOfWarResult
    let cities: [CityBoundary]
    let placesById: [String: PlaceDTO]
    let momentsById: [String: MomentDTO]
    let availableYears: [Int]
    let foodTotal: Int
    let foodCourses: [ReviewTabView.FoodCourse]
    let memberRows: [ReviewTabView.MemberContributionRow]
    let preloadedImages: [String: UIImage]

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

        VStack(alignment: .leading, spacing: 22) {
            // Top bar
            HStack {
                Text(subtitle)
                    .font(.caption.weight(.medium))
                    .foregroundStyle(ink3)
                Spacer()
                Text("OurTrips")
                    .font(.caption.monospaced().weight(.bold))
                    .foregroundStyle(ink3)
            }

            // Hero Cutout Title
            if !collageImgs.isEmpty {
                let colCount = min(4, max(2, collageImgs.count))
                VStack(spacing: 0) {
                    ForEach(0..<2, id: \.self) { row in
                        HStack(spacing: 0) {
                            ForEach(0..<colCount, id: \.self) { col in
                                let idx = (row * colCount + col) % collageImgs.count
                                Image(uiImage: collageImgs[idx])
                                    .resizable()
                                    .scaledToFill()
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 52)
                                    .clipped()
                            }
                        }
                    }
                }
                .frame(height: 104)
                .mask(
                    Text(heroText)
                        .font(.system(size: isLife ? 80 : 88, weight: .black, design: .rounded))
                        .tracking(-3)
                        .frame(maxWidth: .infinity, alignment: .leading)
                )
            } else {
                Text(heroText)
                    .font(.system(size: isLife ? 76 : 84, weight: .black, design: .rounded))
                    .tracking(-3)
                    .foregroundStyle(ink)
            }

            // Full Stats Grid (eager rows for reliable ImageRenderer capture)
            let statRows = stride(from: 0, to: heroStats.count, by: 3).map {
                Array(heroStats[$0..<min($0 + 3, heroStats.count)])
            }
            VStack(spacing: 8) {
                ForEach(Array(statRows.enumerated()), id: \.offset) { _, rowStats in
                    HStack(spacing: 8) {
                        ForEach(rowStats, id: \.label) { stat in
                            VStack(alignment: .leading, spacing: 2) {
                                Text(stat.value)
                                    .font(.headline.monospacedDigit().weight(.bold))
                                    .foregroundStyle(ink)
                                    .lineLimit(1)
                                    .minimumScaleFactor(0.7)
                                Text(stat.label)
                                    .font(.caption2)
                                    .foregroundStyle(ink3)
                                    .lineLimit(1)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(10)
                            .background(cardBg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                        }
                    }
                }
            }

            // Life mode: Every Year rows
            if isLife && !lifeYearRows.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    exportHeading(String(localized: "每一年"), detail: String(localized: "\(lifeYearRows.count) 年"))
                    VStack(spacing: 6) {
                        ForEach(lifeYearRows) { row in
                            HStack {
                                Text(String(row.year))
                                    .font(.subheadline.monospaced().weight(.bold))
                                    .foregroundStyle(ink)
                                Spacer()
                                let baseSummary = String(localized: "\(row.moments) 时刻 · \(row.days) 天 · \(row.cities) 城")
                                let tripsSuffix = row.trips == 0 ? "" : " · " + String(localized: "\(row.trips) 旅程")
                                Text(baseSummary + tripsSuffix)
                                    .font(.caption2.monospaced())
                                    .foregroundStyle(ink2)
                            }
                            .padding(.horizontal, 12)
                            .padding(.vertical, 10)
                            .background(cardBg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                        }
                    }
                }
            }

            // Single-year 365-day Mosaic + Highlights
            if !isLife, let yr = selectedYear {
                exportMosaicSection(year: yr)

                if !highlights.isEmpty {
                    VStack(alignment: .leading, spacing: 8) {
                        exportHeading(String(localized: "高光时刻"), detail: nil)
                        let cols = [GridItem(.flexible(), spacing: 8), GridItem(.flexible(), spacing: 8)]
                        LazyVGrid(columns: cols, spacing: 8) {
                            ForEach(highlights) { item in
                                VStack(alignment: .leading, spacing: 5) {
                                    if let thumb = item.thumb, let uiImg = preloadedImages[thumb.thumbUrl] {
                                        Image(uiImage: uiImg)
                                            .resizable()
                                            .scaledToFill()
                                            .frame(height: 76)
                                            .frame(maxWidth: .infinity)
                                            .clipped()
                                            .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                    }
                                    Text(item.kicker)
                                        .font(.caption2.weight(.semibold))
                                        .foregroundStyle(ink3)
                                    Text(item.title)
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(ink)
                                        .lineLimit(1)
                                    Text(item.date)
                                        .font(.caption2.monospaced())
                                        .foregroundStyle(ink2)
                                }
                                .frame(maxWidth: .infinity, alignment: .leading)
                                .padding(10)
                                .background(cardBg, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(RoundedRectangle(cornerRadius: 12, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                            }
                        }
                    }
                }
            }

            // Footprint Map & Top Cities
            VStack(alignment: .leading, spacing: 8) {
                exportHeading(
                    String(localized: "足迹版图"),
                    detail: fogResult.citiesCount > 0 ? String(localized: "\(fogResult.provincesCount) 省 · \(fogResult.citiesCount) 城") : nil
                )
                VStack(spacing: 10) {
                    ReviewFootprintCanvas(
                        cities: cities,
                        weights: fogResult.weights,
                        trips: filteredTrips,
                        availableYears: availableYears,
                        highlightedCityId: nil,
                        forceLightStyle: true
                    )
                    .frame(width: 344, height: 205)
                    .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                    if !fogResult.topCities.isEmpty {
                        let topSix = Array(fogResult.topCities.prefix(6))
                        let maxCount = max(1, topSix.first?.count ?? 1)
                        VStack(spacing: 6) {
                            ForEach(topSix, id: \.id) { city in
                                HStack(spacing: 8) {
                                    Text(city.name)
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(ink)
                                        .frame(width: 58, alignment: .leading)
                                    ZStack(alignment: .leading) {
                                        Capsule().fill(inlineBg).frame(height: 7)
                                        Capsule()
                                            .fill(ink.opacity(0.75))
                                            .frame(width: max(8, 190 * CGFloat(city.count) / CGFloat(maxCount)), height: 7)
                                    }
                                    .frame(width: 190, alignment: .leading)
                                    Spacer()
                                    Text("\(city.count) 条")
                                        .font(.caption2.monospaced())
                                        .foregroundStyle(ink2)
                                }
                            }
                        }
                    }
                }
                .padding(12)
                .background(cardBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
            }

            // Trip Route Cards
            if !filteredTrips.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    exportHeading(String(localized: "旅程轨迹"), detail: String(localized: "\(filteredTrips.count) 段旅程"))
                    VStack(spacing: 8) {
                        ForEach(filteredTrips) { trip in
                            let coverPath = trip.momentIds.compactMap { momentsById[$0] }.flatMap(\.media).first?.thumbUrl
                            HStack(spacing: 10) {
                                TripRouteGlyphView(
                                    trip: trip,
                                    placesById: placesById,
                                    availableYears: availableYears
                                )
                                .frame(width: 46, height: 46)
                                .background(inlineBg, in: RoundedRectangle(cornerRadius: 10, style: .continuous))

                                VStack(alignment: .leading, spacing: 3) {
                                    Text(trip.title)
                                        .font(.subheadline.weight(.semibold))
                                        .foregroundStyle(ink)
                                        .lineLimit(1)
                                    let daysPart = String(localized: "\(trip.dayCount) 天")
                                    let kmPart = trip.totalKm > 0 ? " · \(Int(trip.totalKm.rounded())) km" : ""
                                    Text("\(GeoMath.formatDateRangeZh(startDate: trip.startDate, endDate: trip.endDate)) · \(daysPart)\(kmPart)")
                                        .font(.caption2.monospaced())
                                        .foregroundStyle(ink2)
                                        .lineLimit(1)
                                }
                                Spacer(minLength: 4)
                                if let coverPath, let uiImg = preloadedImages[coverPath] {
                                    Image(uiImage: uiImg)
                                        .resizable()
                                        .scaledToFill()
                                        .frame(width: 42, height: 42)
                                        .clipShape(RoundedRectangle(cornerRadius: 8, style: .continuous))
                                }
                            }
                            .padding(10)
                            .background(cardBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                            .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                        }
                    }
                }
            }

            // Food Menu
            if !foodCourses.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    exportHeading(String(localized: "旅途风味菜单"), detail: String(localized: "\(foodTotal) 餐"))
                    VStack(alignment: .leading, spacing: 12) {
                        ForEach(foodCourses) { course in
                            VStack(alignment: .leading, spacing: 6) {
                                Text(course.title)
                                    .font(.caption2.weight(.bold))
                                    .foregroundStyle(course.exportColor)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(course.exportColor.opacity(0.12), in: Capsule())

                                ForEach(course.items) { m in
                                    let place = m.placeId.flatMap { placesById[$0] }
                                    let c = m.cost!
                                    let title = !c.items.isEmpty ? c.items.joined(separator: "、") : (place?.name ?? String(localized: "旅途美食"))
                                    let city = place.map { GeoMath.stripCitySuffix($0.city) } ?? ""

                                    HStack(spacing: 8) {
                                        if let thumb = m.media.first, let uiImg = preloadedImages[thumb.thumbUrl] {
                                            Image(uiImage: uiImg)
                                                .resizable()
                                                .scaledToFill()
                                                .frame(width: 34, height: 34)
                                                .clipShape(RoundedRectangle(cornerRadius: 7, style: .continuous))
                                        }
                                        VStack(alignment: .leading, spacing: 1) {
                                            Text(title)
                                                .font(.caption.weight(.medium))
                                                .foregroundStyle(ink)
                                                .lineLimit(1)
                                            Text("\(city.isEmpty ? "" : "\(city) · ")\(GeoMath.formatDateZh(m.dateKey))")
                                                .font(.caption2.monospaced())
                                                .foregroundStyle(ink3)
                                        }
                                        Spacer()
                                        if let amt = c.amount, amt > 0 {
                                            let ppl = max(1, c.people ?? 1)
                                            let perPerson = amt / Double(ppl)
                                            let formatted = GeoMath.formatCurrency(perPerson, currency: c.currency)
                                            Text(ppl > 1 ? String(localized: "\(formatted)/人") : formatted)
                                                .font(.caption2.monospaced().weight(.medium))
                                                .foregroundStyle(ink2)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .padding(12)
                    .background(cardBg, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                    .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(borderColor, lineWidth: 1))
                }
            }

            // Organization Member Contributions
            if !memberRows.isEmpty {
                VStack(alignment: .leading, spacing: 8) {
                    exportHeading(String(localized: "同行贡献"), detail: String(localized: "\(memberRows.count) 位成员"))
                    VStack(spacing: 8) {
                        ForEach(memberRows) { row in
                            HStack(spacing: 8) {
                                AuthorAvatarView(name: row.member.name, hexColor: row.member.avatarColor, size: 28)
                                VStack(alignment: .leading, spacing: 1) {
                                    Text(row.member.name)
                                        .font(.caption.weight(.semibold))
                                        .foregroundStyle(ink)
                                    Text("\(row.moments) 条记录 · \(row.photos) 张照片")
                                        .font(.caption2.monospaced())
                                        .foregroundStyle(ink2)
                                }
                                Spacer()
                                if !row.spendingTotals.isEmpty {
                                    VStack(alignment: .trailing, spacing: 1) {
                                        ForEach(row.spendingTotals, id: \.currency) { entry in
                                            Text(GeoMath.formatCurrency(entry.total, currency: entry.currency))
                                                .font(.caption2.monospaced().weight(.semibold))
                                                .foregroundStyle(ink)
                                        }
                                    }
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
                    .font(.caption2.monospaced())
                    .foregroundStyle(ink3)
            }
            .padding(.top, 4)
        }
        .padding(20)
        .frame(width: 408)
        .background(paperBg)
        .environment(\.colorScheme, .light)
    }

    private func exportHeading(_ title: String, detail: String?) -> some View {
        HStack(alignment: .firstTextBaseline) {
            Text(title)
                .font(.headline.weight(.bold))
                .foregroundStyle(ink)
            if let detail {
                Text(detail)
                    .font(.caption2.monospaced())
                    .foregroundStyle(ink3)
            }
            Spacer()
        }
    }

    private func exportMosaicSection(year: Int) -> some View {
        let byDay = Dictionary(grouping: filteredMoments, by: \.dateKey)
        let activeDays = Set(filteredMoments.map(\.dateKey)).count
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!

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
                                let list = byDay[dk] ?? []
                                let hasPhoto = list.contains { !$0.media.isEmpty }
                                let isTripDay = filteredTrips.contains { $0.startDate <= dk && dk <= $0.endDate }

                                RoundedRectangle(cornerRadius: 2, style: .continuous)
                                    .fill(
                                        hasPhoto ? Color(hex: 0x3B82F6)
                                        : !list.isEmpty ? ink
                                        : isTripDay ? Color(hex: 0x3B82F6, alpha: 0.22)
                                        : borderColor
                                    )
                                    .frame(maxWidth: .infinity)
                                    .frame(height: 9)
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
