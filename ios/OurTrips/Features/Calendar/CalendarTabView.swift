import SwiftUI

/// Native iOS Calendar tab combining a rounded photo-backed month grid (with Chinese holiday badges)
/// and an interactive day/month agenda feed below.
struct CalendarTabView: View {
    @Environment(AppState.self) private var appState

    enum DisplayMode: String, CaseIterable {
        case grid
        case agenda

        var label: String {
            switch self {
            case .grid: String(localized: "月历")
            case .agenda: String(localized: "时间流")
            }
        }
    }

    @State private var year: Int = Calendar.current.component(.year, from: Date())
    @State private var month: Int = Calendar.current.component(.month, from: Date())
    @State private var selectedDateKey: String? = nil
    @State private var displayMode: DisplayMode = .grid
    @State private var showMonthPicker = false
    @State private var hasInitializedCursor = false

    private var weekdays: [String] { GeoMath.weekdayColumnHeaders }

    private var monthPrefix: String {
        String(format: "%04d-%02d", year, month)
    }

    private var todayKey: String {
        GeoMath.dateKey(from: Date())
    }

    private var momentsByDate: [String: [MomentDTO]] {
        Dictionary(grouping: appState.snapshot?.moments ?? [], by: \.dateKey)
    }

    private var billsByDate: [String: [BillDTO]] {
        Dictionary(grouping: appState.snapshot?.bills ?? [], by: \.dateKey)
    }

    private var activeMonthKeys: Set<String> {
        var set = Set<String>()
        for m in appState.snapshot?.moments ?? [] { set.insert(String(m.dateKey.prefix(7))) }
        for b in appState.snapshot?.bills ?? [] { set.insert(String(b.dateKey.prefix(7))) }
        return set
    }

    private struct DayCell: Identifiable {
        let id: String
        let dateKey: String?
        let dayNumber: Int?
        let chinaDay: ChinaCalendarDay?
        let moments: [MomentDTO]
        let bills: [BillDTO]
        let thumbMedia: MediaDTO?
    }

    private var monthCells: [DayCell] {
        var cal = Calendar(identifier: .gregorian)
        cal.timeZone = TimeZone(secondsFromGMT: 0)!
        let firstComps = DateComponents(year: year, month: month, day: 1)
        guard let firstDate = cal.date(from: firstComps),
              let range = cal.range(of: .day, in: .month, for: firstDate) else {
            return []
        }
        // Monday-first offset (0 = Mon ... 6 = Sun)
        let weekday = cal.component(.weekday, from: firstDate) // 1 = Sun, 2 = Mon
        let leadingBlanks = (weekday + 5) % 7

        var cells: [DayCell] = (0..<leadingBlanks).map {
            DayCell(id: "lead-\($0)", dateKey: nil, dayNumber: nil, chinaDay: nil, moments: [], bills: [], thumbMedia: nil)
        }

        let mMap = momentsByDate
        let bMap = billsByDate

        for day in range {
            let dk = String(format: "%04d-%02d-%02d", year, month, day)
            let ms = (mMap[dk] ?? []).sorted { $0.occurredAt < $1.occurredAt }
            let bs = (bMap[dk] ?? []).sorted { $0.occurredAt < $1.occurredAt }
            let thumb = ms.flatMap(\.media).first
            cells.append(DayCell(
                id: dk,
                dateKey: dk,
                dayNumber: day,
                chinaDay: ChinaCalendar.day(for: dk),
                moments: ms,
                bills: bs,
                thumbMedia: thumb
            ))
        }

        while cells.count % 7 != 0 {
            let idx = cells.count
            cells.append(DayCell(id: "trail-\(idx)", dateKey: nil, dayNumber: nil, chinaDay: nil, moments: [], bills: [], thumbMedia: nil))
        }
        return cells
    }

    private var activeDaysInMonth: [DayCell] {
        monthCells.filter { $0.dateKey != nil && (!$0.moments.isEmpty || !$0.bills.isEmpty) }.reversed()
    }

    private var allActiveDateKeys: [String] {
        var set = Set<String>()
        for m in appState.snapshot?.moments ?? [] { set.insert(m.dateKey) }
        for b in appState.snapshot?.bills ?? [] { set.insert(b.dateKey) }
        return set.sorted()
    }

    private var prevActiveDateKey: String? {
        guard let sel = selectedDateKey else { return nil }
        return allActiveDateKeys.last { $0 < sel }
    }

    private var nextActiveDateKey: String? {
        guard let sel = selectedDateKey else { return nil }
        return allActiveDateKeys.first { $0 > sel }
    }

    private var isViewingCurrentMonth: Bool {
        let now = Date()
        return year == Calendar.current.component(.year, from: now)
            && month == Calendar.current.component(.month, from: now)
    }

    private func jumpToDate(_ dateKey: String) {
        let parts = dateKey.split(separator: "-").compactMap { Int($0) }
        guard parts.count == 3 else { return }
        withAnimation(.spring(duration: 0.24)) {
            year = parts[0]
            month = parts[1]
            selectedDateKey = dateKey
        }
    }

    private func jumpToToday() {
        let now = Date()
        withAnimation(.spring(duration: 0.24)) {
            year = Calendar.current.component(.year, from: now)
            month = Calendar.current.component(.month, from: now)
            selectedDateKey = todayKey
        }
    }

    var body: some View {
        NavigationStack {
            ZStack {
                OTTheme.background.ignoresSafeArea()

                if appState.snapshot != nil {
                    ScrollViewReader { scrollProxy in
                        ScrollView {
                            VStack(spacing: 14) {
                                Picker("视图", selection: $displayMode) {
                                    ForEach(DisplayMode.allCases, id: \.self) { m in
                                        Text(m.label).tag(m)
                                    }
                                }
                                .pickerStyle(.segmented)

                                monthNavigationHeader

                                if displayMode == .grid {
                                    calendarPhotoGrid
                                    selectedDaySection
                                } else {
                                    monthAgendaList(scrollProxy: scrollProxy)
                                }
                            }
                            .padding(.horizontal, 16)
                            .padding(.top, 10)
                            .padding(.bottom, 24)
                        }
                        .refreshable {
                            await appState.refreshSnapshot()
                        }
                    }
                } else {
                    SpaceLoadingPlaceholderView(
                        loadingMessage: String(localized: "正在加载日历…"),
                        errorMessage: appState.snapshotLoadError
                    ) {
                        Task { await appState.refreshSnapshot() }
                    }
                }
            }
            .navigationTitle("日历")
            .navigationBarTitleDisplayMode(.large)
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    SpaceSwitcherMenu(isInToolbar: true)
                }

                ToolbarItemGroup(placement: .topBarTrailing) {
                    if !isViewingCurrentMonth || selectedDateKey != todayKey {
                        Button("今天") {
                            jumpToToday()
                        }
                        .font(.subheadline.weight(.medium))
                        .accessibilityIdentifier("calendar.todayButton")
                    }

                    Button {
                        appState.openNewMoment(defaultDateKey: selectedDateKey)
                    } label: {
                        Image(systemName: "square.and.pencil")
                    }
                    .disabled(!appState.isActiveSpaceReady)
                    .accessibilityLabel("记一笔")
                }
            }
            .sheet(isPresented: $showMonthPicker) {
                monthPickerSheet
                    .presentationDetents([.medium])
                    .presentationCornerRadius(26)
            }
            .onAppear {
                initializeCursorIfNeeded()
                applyFocusDateIfNeeded()
            }
            .onChange(of: appState.calendarFocusDateKey) { _, _ in
                applyFocusDateIfNeeded()
            }
            .onChange(of: appState.spaceSessionRevision) { _, _ in
                resetSpaceState()
            }
            .onChange(of: appState.snapshot?.space.slug) { _, _ in
                initializeCursorIfNeeded()
            }
        }
    }

    private func resetSpaceState() {
        let now = Date()
        year = Calendar.current.component(.year, from: now)
        month = Calendar.current.component(.month, from: now)
        selectedDateKey = nil
        showMonthPicker = false
        hasInitializedCursor = false
        initializeCursorIfNeeded()
    }

    private func initializeCursorIfNeeded() {
        guard !hasInitializedCursor, appState.isActiveSpaceReady, let snapshot = appState.snapshot else { return }
        hasInitializedCursor = true
        let latestMomentKey = snapshot.moments.map(\.dateKey).max()
        let latestBillKey = snapshot.bills.map(\.dateKey).max()
        if let latest = [latestMomentKey, latestBillKey].compactMap({ $0 }).max() {
            let parts = latest.split(separator: "-").compactMap { Int($0) }
            if parts.count == 3 {
                year = parts[0]
                month = parts[1]
            }
        }
    }

    private func applyFocusDateIfNeeded() {
        guard let focus = appState.calendarFocusDateKey else { return }
        let parts = focus.split(separator: "-").compactMap { Int($0) }
        if parts.count == 3 {
            year = parts[0]
            month = parts[1]
            selectedDateKey = focus
        }
        appState.calendarFocusDateKey = nil
    }

    private func stepMonth(_ delta: Int) {
        let comps = DateComponents(year: year, month: month, day: 1)
        let cal = Calendar(identifier: .gregorian)
        if let base = cal.date(from: comps),
           let moved = cal.date(byAdding: .month, value: delta, to: base) {
            year = cal.component(.year, from: moved)
            month = cal.component(.month, from: moved)
            selectedDateKey = nil
        }
    }

    // MARK: - Month Header

    private var monthNavigationHeader: some View {
        HStack(spacing: 8) {
            GlassEffectContainer(spacing: 6) {
                HStack(spacing: 6) {
                    Button {
                        stepMonth(-1)
                    } label: {
                        Image(systemName: "chevron.left")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(OTTheme.ink)
                            .frame(width: 32, height: 32)
                            .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)

                    Button {
                        showMonthPicker = true
                    } label: {
                        HStack(spacing: 4) {
                            Text(GeoMath.formatMonthYear(year: year, month: month))
                                .font(.subheadline.monospacedDigit().weight(.semibold))
                                .foregroundStyle(OTTheme.ink)
                                .lineLimit(1)
                                .minimumScaleFactor(0.82)
                            Image(systemName: "chevron.down")
                                .font(.caption2.weight(.semibold))
                                .foregroundStyle(OTTheme.inkSecondary)
                        }
                        .padding(.horizontal, 12)
                        .frame(height: 32)
                        .glassEffect(.regular.interactive(), in: .capsule)
                    }
                    .buttonStyle(.plain)
                    .accessibilityIdentifier("calendar.monthPickerButton")

                    Button {
                        stepMonth(1)
                    } label: {
                        Image(systemName: "chevron.right")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(OTTheme.ink)
                            .frame(width: 32, height: 32)
                            .glassEffect(.regular.interactive(), in: .circle)
                    }
                    .buttonStyle(.plain)
                }
            }
            .layoutPriority(1)

            Spacer(minLength: 4)

            Button {
                appState.openYearReview(year)
            } label: {
                Label("\(String(year)) 回顾", systemImage: "sparkles")
                    .font(.caption.monospacedDigit().weight(.medium))
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)
                    .minimumScaleFactor(0.82)
                    .padding(.horizontal, 11)
                    .frame(height: 32)
                    .glassEffect(.regular.interactive(), in: .capsule)
            }
            .buttonStyle(.plain)
            .fixedSize(horizontal: true, vertical: false)
        }
    }

    // MARK: - Rounded Photo Month Grid

    private var calendarPhotoGrid: some View {
        let cols = Array(repeating: GridItem(.flexible(), spacing: 6), count: 7)

        return VStack(spacing: 8) {
            LazyVGrid(columns: cols, spacing: 6) {
                ForEach(weekdays, id: \.self) { wd in
                    Text(wd)
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(OTTheme.inkTertiary)
                        .frame(maxWidth: .infinity)
                }
            }

            LazyVGrid(columns: cols, spacing: 6) {
                ForEach(monthCells) { cell in
                    if let dk = cell.dateKey, let dayNum = cell.dayNumber {
                        dayTile(cell: cell, dateKey: dk, dayNumber: dayNum)
                    } else {
                        Color.clear.aspectRatio(0.88, contentMode: .fit)
                    }
                }
            }
        }
        .otCard(padding: 12, cornerRadius: 20)
    }

    private func dayTile(cell: DayCell, dateKey: String, dayNumber: Int) -> some View {
        let isSelected = selectedDateKey == dateKey
        let isToday = dateKey == todayKey
        let hasActivity = !cell.moments.isEmpty || !cell.bills.isEmpty

        return Button {
            withAnimation(.spring(duration: 0.22)) {
                selectedDateKey = (selectedDateKey == dateKey) ? nil : dateKey
            }
        } label: {
            Color.clear
                .aspectRatio(0.88, contentMode: .fit)
                .overlay {
                    if let thumb = cell.thumbMedia {
                        AuthenticatedImageView(path: thumb.thumbUrl, mimeTypeHint: thumb.mimeType, contentMode: .fill)
                            .overlay(
                                LinearGradient(
                                    colors: [.black.opacity(0.45), .clear, .black.opacity(0.35)],
                                    startPoint: .top,
                                    endPoint: .bottom
                                )
                            )
                    } else {
                        hasActivity ? OTTheme.bubbleFill : OTTheme.inlineFill.opacity(0.75)
                    }
                }
                .overlay {
                    VStack(spacing: 0) {
                        HStack(alignment: .top, spacing: 1) {
                            Text("\(dayNumber)")
                                .font(.caption.monospacedDigit().weight(isToday || hasActivity ? .bold : .medium))
                                .foregroundStyle(cell.thumbMedia != nil ? .white : (hasActivity ? OTTheme.ink : OTTheme.inkSecondary))
                                .lineLimit(1)
                                .minimumScaleFactor(0.75)

                            Spacer(minLength: 0)

                            if let chinaDay = cell.chinaDay {
                                Text(chinaDay.badgeText)
                                    .font(.system(size: 8.5, weight: .bold))
                                    .foregroundStyle(.white)
                                    .lineLimit(1)
                                    .fixedSize()
                                    .padding(.horizontal, 3)
                                    .padding(.vertical, 1)
                                    .background(
                                        chinaDay.kind == .dayOff ? OTTheme.goodFill : OTTheme.warnFill,
                                        in: RoundedRectangle(cornerRadius: 3, style: .continuous)
                                    )
                            }
                        }

                        Spacer(minLength: 0)

                        if hasActivity {
                            HStack(spacing: 3) {
                                if !cell.moments.isEmpty {
                                    Circle()
                                        .fill(cell.thumbMedia != nil ? .white : OTTheme.ink)
                                        .frame(width: 4.5, height: 4.5)
                                }
                                if !cell.bills.isEmpty {
                                    Circle()
                                        .fill(OTTheme.warn)
                                        .frame(width: 4.5, height: 4.5)
                                }
                                Spacer(minLength: 0)
                                if cell.moments.count > 1 {
                                    Text("\(cell.moments.count)")
                                        .font(.system(size: 9, weight: .bold, design: .monospaced))
                                        .foregroundStyle(cell.thumbMedia != nil ? .white : OTTheme.inkSecondary)
                                        .lineLimit(1)
                                }
                            }
                        }
                    }
                    .padding(4)
                }
                .clipShape(RoundedRectangle(cornerRadius: 11, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 11, style: .continuous)
                        .strokeBorder(
                            isSelected ? OTTheme.ink : (isToday ? OTTheme.accent : .clear),
                            lineWidth: isSelected ? 2.2 : (isToday ? 1.5 : 0)
                        )
                )
        }
        .buttonStyle(.plain)
    }

    // MARK: - Selected Day Section (below grid)

    @ViewBuilder
    private var selectedDaySection: some View {
        if let dk = selectedDateKey {
            let dayMoments = (momentsByDate[dk] ?? []).sorted { $0.occurredAt < $1.occurredAt }
            let dayBills = (billsByDate[dk] ?? []).sorted { $0.occurredAt < $1.occurredAt }
            let chinaDay = ChinaCalendar.day(for: dk)
            let dayTrip = (appState.snapshot?.trips ?? []).first { $0.startDate <= dk && dk <= $0.endDate }

            VStack(alignment: .leading, spacing: 12) {
                VStack(alignment: .leading, spacing: 8) {
                    HStack(alignment: .center, spacing: 8) {
                        HStack(spacing: 6) {
                            Text("\(GeoMath.formatDateZh(dk, includeYear: true)) · \(GeoMath.weekdayShortZh(dk))")
                                .font(.headline)
                                .foregroundStyle(OTTheme.ink)
                                .lineLimit(1)
                                .minimumScaleFactor(0.8)
                            if let chinaDay {
                                Text(chinaDay.descriptionText)
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(chinaDay.kind == .dayOff ? OTTheme.good : OTTheme.warn)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background((chinaDay.kind == .dayOff ? OTTheme.good : OTTheme.warn).opacity(0.16), in: Capsule())
                            }
                        }

                        Spacer(minLength: 4)

                        if prevActiveDateKey != nil || nextActiveDateKey != nil {
                            HStack(spacing: 6) {
                                if let prev = prevActiveDateKey {
                                    Button {
                                        jumpToDate(prev)
                                    } label: {
                                        Image(systemName: "chevron.left")
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(OTTheme.ink)
                                            .frame(width: 28, height: 28)
                                            .background(OTTheme.surface, in: Circle())
                                            .overlay(Circle().strokeBorder(OTTheme.border, lineWidth: 1))
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel("上一个有记录的日子")
                                }

                                if let next = nextActiveDateKey {
                                    Button {
                                        jumpToDate(next)
                                    } label: {
                                        Image(systemName: "chevron.right")
                                            .font(.caption2.weight(.semibold))
                                            .foregroundStyle(OTTheme.ink)
                                            .frame(width: 28, height: 28)
                                            .background(OTTheme.surface, in: Circle())
                                            .overlay(Circle().strokeBorder(OTTheme.border, lineWidth: 1))
                                    }
                                    .buttonStyle(.plain)
                                    .accessibilityLabel("下一个有记录的日子")
                                }
                            }
                            .fixedSize(horizontal: true, vertical: false)
                        }
                    }

                    HStack(alignment: .center, spacing: 8) {
                        if let dayTrip {
                            Button {
                                appState.openTripOnMap(dayTrip.id)
                            } label: {
                                Label("属于旅程：\(dayTrip.title)", systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                                    .font(.caption.weight(.medium))
                                    .foregroundStyle(OTTheme.accent)
                                    .lineLimit(2)
                                    .multilineTextAlignment(.leading)
                            }
                            .buttonStyle(.plain)
                        } else if !dayMoments.isEmpty || !dayBills.isEmpty {
                            let summaryParts: [String] = [
                                dayMoments.isEmpty ? nil : String(localized: "\(dayMoments.count) 条记录"),
                                dayBills.isEmpty ? nil : String(localized: "\(dayBills.count) 笔花销"),
                            ].compactMap { $0 }
                            Text(summaryParts.joined(separator: " · "))
                                .font(.caption.monospacedDigit())
                                .foregroundStyle(OTTheme.inkTertiary)
                                .lineLimit(1)
                        }

                        Spacer(minLength: 6)

                        Button {
                            appState.openNewMoment(defaultDateKey: dk)
                        } label: {
                            Label("记一笔", systemImage: "square.and.pencil")
                                .font(.caption.weight(.semibold))
                        }
                        .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 28, horizontalPadding: 10))
                        .fixedSize(horizontal: true, vertical: false)
                        .disabled(!appState.isActiveSpaceReady)
                    }
                }

                if dayMoments.isEmpty && dayBills.isEmpty {
                    Text("这一天还没有旅行记录或花销。")
                        .font(.footnote)
                        .foregroundStyle(OTTheme.inkTertiary)
                        .frame(maxWidth: .infinity, alignment: .center)
                        .padding(.vertical, 20)
                        .otCard(padding: 12, cornerRadius: 16)
                } else {
                    dayItemsStack(moments: dayMoments, bills: dayBills)
                }
            }
        } else {
            monthAgendaList(scrollProxy: nil)
        }
    }

    // MARK: - Month Agenda Feed

    private func monthAgendaList(scrollProxy: ScrollViewProxy?) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            HStack {
                Text("\(GeoMath.formatMonthLabel(month: month)) 动态")
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(1)
                Spacer(minLength: 8)
                Text("\(activeDaysInMonth.count) 天有记录")
                    .font(.caption.monospaced())
                    .foregroundStyle(OTTheme.inkTertiary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
            }

            // Quick day index pills in agenda feed mode (matching Web .calendar-agenda__index)
            if displayMode == .agenda, let scrollProxy, activeDaysInMonth.count > 1 {
                ScrollView(.horizontal, showsIndicators: false) {
                    HStack(spacing: 6) {
                        ForEach(Array(activeDaysInMonth.reversed())) { day in
                            if let dk = day.dateKey, let num = day.dayNumber {
                                Button {
                                    withAnimation(.easeInOut(duration: 0.3)) {
                                        scrollProxy.scrollTo("agenda-\(dk)", anchor: .top)
                                    }
                                } label: {
                                    Text(String(format: "%02d", num))
                                        .font(.caption2.monospacedDigit().weight(.semibold))
                                        .foregroundStyle(OTTheme.ink)
                                        .frame(width: 30, height: 26)
                                        .background(OTTheme.surface, in: Capsule())
                                        .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 1))
                                }
                                .buttonStyle(.plain)
                            }
                        }
                    }
                }
            }

            if activeDaysInMonth.isEmpty {
                VStack(spacing: 10) {
                    Image(systemName: "calendar.badge.plus")
                        .font(.title2)
                        .foregroundStyle(OTTheme.inkTertiary)
                    Text("\(GeoMath.formatMonthYear(year: year, month: month))暂无旅行记录")
                        .font(.subheadline)
                        .foregroundStyle(OTTheme.inkSecondary)
                    Button("为本月记一笔") {
                        appState.openNewMoment(defaultDateKey: String(format: "%04d-%02d-01", year, month))
                    }
                    .font(.caption.weight(.semibold))
                    .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 14))
                }
                .frame(maxWidth: .infinity)
                .padding(.vertical, 28)
                .otCard(padding: 16, cornerRadius: 18)
            } else {
                LazyVStack(alignment: .leading, spacing: 16) {
                    ForEach(activeDaysInMonth) { day in
                        if let dk = day.dateKey {
                            VStack(alignment: .leading, spacing: 10) {
                                HStack {
                                    Text("\(GeoMath.formatDateZh(dk)) · \(GeoMath.weekdayShortZh(dk))")
                                        .font(.caption.monospaced().weight(.semibold))
                                        .foregroundStyle(OTTheme.inkSecondary)
                                        .lineLimit(1)
                                    if let china = day.chinaDay {
                                        Text(china.localizedName)
                                            .font(.caption2)
                                            .foregroundStyle(china.kind == .dayOff ? OTTheme.good : OTTheme.warn)
                                            .lineLimit(1)
                                    }
                                    Spacer()
                                }
                                .padding(.leading, 4)

                                dayItemsStack(moments: day.moments, bills: day.bills)
                            }
                            .id("agenda-\(dk)")
                        }
                    }
                }
            }
        }
    }

    @ViewBuilder
    private func dayItemsStack(moments: [MomentDTO], bills: [BillDTO]) -> some View {
        let isOrg = appState.currentSpace?.isOrganization ?? false
        let isAdmin = appState.currentSpace?.isAdmin ?? false
        let uid = appState.user?.id ?? ""

        ForEach(moments) { m in
            EditorialMomentCard(
                moment: m,
                place: m.placeId.flatMap { appState.placesById[$0] },
                trip: m.tripId.flatMap { appState.tripsById[$0] },
                isOrganization: isOrg,
                canModify: isAdmin || m.authorId == uid,
                showDateInHeader: false,
                onTapPlace: { appState.openPlaceOnMap($0) },
                onTapTrip: { appState.openTripOnMap($0) }
            )
        }

        ForEach(bills) { b in
            EditorialBillCard(
                bill: b,
                isOrganization: isOrg,
                canDelete: isAdmin || b.authorId == uid
            )
        }
    }

    // MARK: - Quick Year/Month Picker Sheet

    private var monthPickerSheet: some View {
        let currentYr = Calendar.current.component(.year, from: Date())
        let activeYears = activeMonthKeys.compactMap { Int($0.prefix(4)) }
        let years = Array(Set([year, currentYr] + activeYears + appState.availableYears)).sorted(by: >)
        let cols = Array(repeating: GridItem(.flexible(), spacing: 8), count: 4)

        return NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 18) {
                    ForEach(years, id: \.self) { yr in
                        VStack(alignment: .leading, spacing: 8) {
                            HStack {
                                Text("\(String(yr)) 年")
                                    .font(.subheadline.monospaced().weight(.semibold))
                                    .foregroundStyle(OTTheme.inkSecondary)
                                Spacer()
                                Button {
                                    showMonthPicker = false
                                    appState.openYearReview(yr)
                                } label: {
                                    HStack(spacing: 2) {
                                        Text("年度回顾")
                                        Image(systemName: "chevron.right")
                                            .font(.system(size: 10, weight: .semibold))
                                    }
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(OTTheme.inkTertiary)
                                }
                                .buttonStyle(.plain)
                            }

                            LazyVGrid(columns: cols, spacing: 8) {
                                ForEach(1...12, id: \.self) { m in
                                    let key = String(format: "%04d-%02d", yr, m)
                                    let hasData = activeMonthKeys.contains(key)
                                    let isCurrent = yr == year && m == month
                                    Button {
                                        year = yr
                                        month = m
                                        selectedDateKey = nil
                                        showMonthPicker = false
                                    } label: {
                                        HStack(spacing: 4) {
                                            Text(GeoMath.formatMonthLabel(month: m))
                                                .font(.subheadline.monospacedDigit().weight(isCurrent ? .bold : .medium))
                                                .lineLimit(1)
                                                .minimumScaleFactor(0.8)
                                            if hasData {
                                                Circle()
                                                    .fill(isCurrent ? OTTheme.background : OTTheme.accent)
                                                    .frame(width: 5, height: 5)
                                            }
                                        }
                                        .foregroundStyle(isCurrent ? OTTheme.background : (hasData ? OTTheme.ink : OTTheme.inkTertiary))
                                        .frame(maxWidth: .infinity)
                                        .frame(height: 38)
                                        .background(isCurrent ? OTTheme.ink : OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                        }
                    }
                }
                .padding(16)
            }
            .accessibilityIdentifier("calendar.monthPickerScroll")
            .background(OTTheme.background)
            .navigationTitle("选择月份")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .topBarTrailing) {
                    Button("完成") { showMonthPicker = false }
                }
            }
        }
    }
}
