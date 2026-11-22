import SwiftUI

/// Dedicated Trips tab showing year-grouped trips, cumulative stats, search, and push navigation into TripDetailView.
struct TripsTabView: View {
    @Environment(AppState.self) private var appState
    @State private var searchText = ""
    @State private var selectedYear: Int? = nil
    @State private var navigationPath: [String] = []

    private var trips: [TripDTO] {
        guard let all = appState.snapshot?.trips else { return [] }
        return all.filter { trip in
            if let year = selectedYear {
                let sy = Int(trip.startDate.prefix(4)) ?? 0
                let ey = Int(trip.endDate.prefix(4)) ?? 0
                if !(sy <= year && ey >= year) { return false }
            }
            let q = searchText.trimmingCharacters(in: .whitespacesAndNewlines)
            if !q.isEmpty {
                return trip.title.localizedCaseInsensitiveContains(q)
                    || trip.description.localizedCaseInsensitiveContains(q)
            }
            return true
        }
    }

    private var groupedByYear: [(year: String, trips: [TripDTO])] {
        let grouped = Dictionary(grouping: trips) { String($0.startDate.prefix(4)) }
        return grouped
            .map { (year: $0.key, trips: $0.value) }
            .sorted { $0.year > $1.year }
    }

    var body: some View {
        NavigationStack(path: $navigationPath) {
            ZStack {
                OTTheme.background.ignoresSafeArea()

                if let snapshot = appState.snapshot {
                    if snapshot.trips.isEmpty {
                        emptyStateView
                    } else {
                        ScrollView {
                            LazyVStack(alignment: .leading, spacing: 18) {
                                // Summary + Year filter bar
                                summaryHeader(trips: trips)

                                if trips.isEmpty {
                                    ContentUnavailableView.search(text: searchText)
                                        .padding(.top, 32)
                                } else {
                                    ForEach(groupedByYear, id: \.year) { group in
                                        VStack(alignment: .leading, spacing: 10) {
                                            Text(group.year)
                                                .font(.caption.monospaced().weight(.semibold))
                                                .foregroundStyle(OTTheme.inkTertiary)
                                                .padding(.leading, 4)

                                            ForEach(group.trips) { trip in
                                                NavigationLink(value: trip.id) {
                                                    tripRowCard(trip: trip, momentsById: appState.momentsById)
                                                }
                                                .buttonStyle(.plain)
                                            }
                                        }
                                    }
                                }
                            }
                            .padding(.horizontal, 16)
                            .padding(.top, 12)
                            .padding(.bottom, 24)
                        }
                        .refreshable {
                            await appState.refreshSnapshot()
                        }
                    }
                } else {
                    SpaceLoadingPlaceholderView(
                        loadingMessage: String(localized: "正在加载旅程…"),
                        errorMessage: appState.snapshotLoadError
                    ) {
                        Task { await appState.refreshSnapshot() }
                    }
                }
            }
            .navigationTitle("旅程")
            .navigationBarTitleDisplayMode(.large)
            .searchable(text: $searchText, prompt: "搜索旅程名称或简介")
            .toolbar {
                ToolbarItem(placement: .topBarLeading) {
                    SpaceSwitcherMenu(isInToolbar: true)
                }
                ToolbarItemGroup(placement: .topBarTrailing) {
                    Button {
                        appState.openNewMoment()
                    } label: {
                        Image(systemName: "square.and.pencil")
                    }
                    .disabled(!appState.isActiveSpaceReady)
                    .accessibilityLabel("记一笔")

                    Button {
                        appState.tripEditorContext = TripEditorContext(editingTrip: nil)
                    } label: {
                        Image(systemName: "plus")
                    }
                    .disabled(!appState.isActiveSpaceReady)
                    .accessibilityLabel("创建新旅程")
                }
            }
            .navigationDestination(for: String.self) { tripId in
                if let trip = appState.tripsById[tripId] {
                    TripDetailView(trip: trip, isEmbeddedInMapSheet: false)
                } else {
                    ContentUnavailableView("旅程已删除", systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                }
            }
            .onChange(of: appState.spaceSessionRevision) { _, _ in
                searchText = ""
                selectedYear = nil
                navigationPath = []
            }
            .onChange(of: appState.availableYears) { _, years in
                if let yr = selectedYear, !years.contains(yr) {
                    selectedYear = nil
                }
            }
        }
    }

    private func summaryHeader(trips: [TripDTO]) -> some View {
        let totalDays = trips.reduce(0) { $0 + $1.dayCount }
        let totalKm = Int(trips.reduce(0.0) { $0 + $1.totalKm }.rounded())

        return VStack(alignment: .leading, spacing: 10) {
            HStack(spacing: 12) {
                let kmSuffix = totalKm > 0 ? " · \(totalKm.formatted()) km" : ""
                Text(String(localized: "\(trips.count) 段旅程 · \(totalDays) 天\(kmSuffix)"))
                    .font(.caption.monospaced())
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(1)
                    .minimumScaleFactor(0.85)
                Spacer()
            }

            if !appState.availableYears.isEmpty {
                YearFilterBar(
                    years: appState.availableYears,
                    selectedYear: selectedYear,
                    allTitle: String(localized: "全部"),
                    showYearDots: false,
                    allowToggleOff: true
                ) { yr in
                    withAnimation(.spring(duration: 0.22)) {
                        selectedYear = yr
                    }
                }
            }
        }
    }

    private func tripRowCard(trip: TripDTO, momentsById: [String: MomentDTO]) -> some View {
        let cover = trip.momentIds
            .compactMap { momentsById[$0] }
            .flatMap(\.media)
            .first
        let accent = OTTheme.tripColor(for: trip, allYears: appState.availableYears)

        return HStack(spacing: 12) {
            ZStack {
                if let cover {
                    AuthenticatedImageView(path: cover.thumbUrl, mimeTypeHint: cover.mimeType, contentMode: .fill)
                } else {
                    OTTheme.inlineFill
                    Image(systemName: "point.topleft.down.to.point.bottomright.curvepath")
                        .font(.title3)
                        .foregroundStyle(accent)
                }
            }
            .frame(width: 66, height: 66)
            .clipShape(RoundedRectangle(cornerRadius: 14, style: .continuous))
            .overlay(alignment: .bottomLeading) {
                Circle()
                    .fill(accent)
                    .frame(width: 10, height: 10)
                    .overlay(Circle().strokeBorder(.white, lineWidth: 1.5))
                    .padding(5)
            }

            VStack(alignment: .leading, spacing: 5) {
                Text(trip.title)
                    .font(.headline)
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)

                if !trip.description.isEmpty {
                    Text(trip.description)
                        .font(.caption)
                        .foregroundStyle(OTTheme.inkSecondary)
                        .lineLimit(1)
                }

                Text(metaLine(for: trip))
                    .font(.caption2.monospaced())
                    .foregroundStyle(OTTheme.inkTertiary)
                    .lineLimit(1)
            }

            Spacer(minLength: 4)

            Image(systemName: "chevron.right")
                .font(.caption.weight(.semibold))
                .foregroundStyle(OTTheme.inkTertiary)
        }
        .otCard(padding: 12, cornerRadius: 18)
    }

    private func metaLine(for trip: TripDTO) -> String {
        var parts = [
            GeoMath.formatDateRangeZh(startDate: trip.startDate, endDate: trip.endDate),
            String(localized: "\(trip.dayCount) 天"),
        ]
        if !trip.placeIds.isEmpty {
            parts.append(String(localized: "\(trip.placeIds.count) 站"))
        }
        if trip.totalKm > 0 {
            parts.append("\(Int(trip.totalKm.rounded())) km")
        }
        return parts.joined(separator: " · ")
    }

    private var emptyStateView: some View {
        VStack(spacing: 16) {
            Image(systemName: "point.topleft.down.to.point.bottomright.curvepath")
                .font(.system(size: 42))
                .foregroundStyle(OTTheme.inkTertiary)
            Text("还没有旅程记录")
                .font(.headline)
                .foregroundStyle(OTTheme.ink)
            Text("创建你的第一段旅程，或一键导入示例数据体验完整地图、时间线与回顾。")
                .font(.subheadline)
                .foregroundStyle(OTTheme.inkSecondary)
                .multilineTextAlignment(.center)
                .padding(.horizontal, 28)

            ViewThatFits(in: .horizontal) {
                HStack(spacing: 12) {
                    emptyCreateTripButton(fullWidth: false)
                    emptySeedDemoButton(fullWidth: false)
                }
                .fixedSize(horizontal: true, vertical: false)

                VStack(spacing: 10) {
                    emptyCreateTripButton(fullWidth: true)
                    emptySeedDemoButton(fullWidth: true)
                }
                .frame(maxWidth: 260)
            }
        }
        .padding(24)
    }

    private func emptyCreateTripButton(fullWidth: Bool) -> some View {
        Button {
            appState.tripEditorContext = TripEditorContext(editingTrip: nil)
        } label: {
            Label("创建旅程", systemImage: "plus")
                .font(.subheadline.weight(.semibold))
        }
        .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 42, horizontalPadding: 18, fullWidth: fullWidth))
    }

    private func emptySeedDemoButton(fullWidth: Bool) -> some View {
        Button {
            Task { await appState.seedDemo() }
        } label: {
            if appState.isSeedingDemo {
                ProgressView().controlSize(.small)
            } else {
                Label("导入演示旅程", systemImage: "sparkles")
                    .font(.subheadline.weight(.medium))
            }
        }
        .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 42, horizontalPadding: 16, fullWidth: fullWidth))
        .disabled(appState.isSeedingDemo)
    }
}
