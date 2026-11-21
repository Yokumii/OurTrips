import SwiftUI

/// Detailed Trip view displaying hero photo collage, 4-metric grid, route sync & write actions,
/// and the signature chat-style day-by-day timeline (Moments on right, Bills on left).
struct TripDetailView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let trip: TripDTO
    let isEmbeddedInMapSheet: Bool

    @State private var confirmDeleteTrip = false

    private var liveTrip: TripDTO {
        appState.tripsById[trip.id] ?? trip
    }

    /// Strictly reads `TripDTO.momentIds` from server snapshot per `docs/mobile-integration.md`.
    private var tripMoments: [MomentDTO] {
        let idSet = Set(liveTrip.momentIds)
        return (appState.snapshot?.moments ?? [])
            .filter { idSet.contains($0.id) }
            .sorted { $0.occurredAt < $1.occurredAt }
    }

    private var tripBills: [BillDTO] {
        (appState.snapshot?.bills ?? [])
            .filter { bill in
                bill.tripId == liveTrip.id ||
                (bill.tripId == nil && bill.dateKey >= liveTrip.startDate && bill.dateKey <= liveTrip.endDate)
            }
            .sorted { $0.occurredAt < $1.occurredAt }
    }

    private var collageMedia: [MediaDTO] {
        Array(tripMoments.flatMap(\.media).prefix(6))
    }

    private var spendingTotals: [(currency: String, total: Double)] {
        GeoMath.aggregateSpending(moments: tripMoments, bills: tripBills)
    }

    private var isOrganization: Bool {
        appState.currentSpace?.isOrganization ?? false
    }

    private var isAdmin: Bool {
        appState.currentSpace?.isAdmin ?? false
    }

    private var currentUserId: String {
        appState.user?.id ?? ""
    }

    private var canDeleteTrip: Bool {
        isAdmin || liveTrip.createdBy == currentUserId
    }

    private enum TimelineItem: Identifiable {
        case moment(MomentDTO)
        case bill(BillDTO)

        var id: String {
            switch self {
            case .moment(let m): "m-\(m.id)"
            case .bill(let b): "b-\(b.id)"
            }
        }

        var dateKey: String {
            switch self {
            case .moment(let m): m.dateKey
            case .bill(let b): b.dateKey
            }
        }

        var occurredAt: String {
            switch self {
            case .moment(let m): m.occurredAt
            case .bill(let b): b.occurredAt
            }
        }
    }

    private var groupedDays: [(dateKey: String, items: [TimelineItem])] {
        var byDay: [String: [TimelineItem]] = [:]
        for m in tripMoments {
            byDay[m.dateKey, default: []].append(.moment(m))
        }
        for b in tripBills {
            byDay[b.dateKey, default: []].append(.bill(b))
        }
        return byDay
            .map { (dateKey: $0.key, items: $0.value.sorted { $0.occurredAt < $1.occurredAt }) }
            .sorted { $0.dateKey < $1.dateKey }
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 16) {
                // Header eyebrow & description
                VStack(alignment: .leading, spacing: 4) {
                    Text(GeoMath.formatDateRangeZh(startDate: liveTrip.startDate, endDate: liveTrip.endDate))
                        .font(.caption.monospaced())
                        .foregroundStyle(OTTheme.inkTertiary)
                    Text(liveTrip.title)
                        .font(.title2.weight(.bold))
                        .tracking(-0.3)
                        .foregroundStyle(OTTheme.ink)
                    if !liveTrip.description.isEmpty {
                        Text(liveTrip.description)
                            .font(.subheadline)
                            .foregroundStyle(OTTheme.inkSecondary)
                            .padding(.top, 2)
                    }
                }

                // Cover Collage
                if !collageMedia.isEmpty {
                    MomentPhotoGrid(media: collageMedia) { idx in
                        appState.openLightbox(media: collageMedia, index: idx)
                    }
                }

                // 4-metric editorial figures grid
                metricsGrid

                // Primary & quick write action rows
                actionButtons

                Divider().overlay(OTTheme.border)

                // Day-by-day Chat Timeline
                if groupedDays.isEmpty {
                    VStack(spacing: 10) {
                        Image(systemName: "bubble.left.and.bubble.right")
                            .font(.title2)
                            .foregroundStyle(OTTheme.inkTertiary)
                        Text("这段旅程还没有记录，点击上方「追加记录」开始共同记录吧。")
                            .font(.footnote)
                            .foregroundStyle(OTTheme.inkSecondary)
                            .multilineTextAlignment(.center)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 28)
                } else {
                    LazyVStack(spacing: 12) {
                        ForEach(groupedDays, id: \.dateKey) { day in
                            VStack(spacing: 10) {
                                // Centered day capsule
                                HStack {
                                    Spacer()
                                    Text("\(GeoMath.formatDateZh(day.dateKey)) · \(GeoMath.weekdayShortZh(day.dateKey))")
                                        .font(.caption2.monospaced().weight(.medium))
                                        .foregroundStyle(OTTheme.inkSecondary)
                                        .padding(.horizontal, 12)
                                        .padding(.vertical, 5)
                                        .background(OTTheme.bubbleFill, in: Capsule())
                                    Spacer()
                                }
                                .padding(.top, 8)

                                ForEach(day.items) { item in
                                    switch item {
                                    case .moment(let m):
                                        let place = m.placeId.flatMap { appState.placesById[$0] }
                                        TripChatMomentBubble(
                                            moment: m,
                                            place: place,
                                            isOrganization: isOrganization,
                                            canModify: isAdmin || m.authorId == currentUserId,
                                            onSelectPlace: { pid in
                                                appState.openPlaceOnMap(pid)
                                            }
                                        )
                                    case .bill(let b):
                                        TripChatBillBubble(
                                            bill: b,
                                            isOrganization: isOrganization,
                                            canDelete: isAdmin || b.authorId == currentUserId
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 10)
            .padding(.bottom, 32)
        }
        .background(OTTheme.background)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Menu {
                    if !isEmbeddedInMapSheet {
                        Button {
                            appState.openTripOnMap(liveTrip.id)
                        } label: {
                            Label("在地图上查看路线", systemImage: "map")
                        }
                    }

                    Button {
                        appState.tripEditorContext = TripEditorContext(editingTrip: liveTrip)
                    } label: {
                        Label("编辑旅程", systemImage: "pencil")
                    }

                    Button {
                        Task { await appState.syncRoutes() }
                    } label: {
                        Label("规划真实路线", systemImage: "arrow.triangle.2.circlepath")
                    }

                    if canDeleteTrip {
                        Divider()
                        Button(role: .destructive) {
                            confirmDeleteTrip = true
                        } label: {
                            Label("删除旅程", systemImage: "trash")
                        }
                    }
                } label: {
                    Image(systemName: "ellipsis")
                }
                .accessibilityLabel("更多操作")
            }

            if isEmbeddedInMapSheet {
                ToolbarItem(placement: .topBarTrailing) {
                    Button {
                        appState.mapSelection = nil
                    } label: {
                        Image(systemName: "xmark")
                    }
                    .accessibilityLabel("关闭")
                }
            }
        }
        .confirmationDialog("确定删除旅程「\(liveTrip.title)」吗？（记录不会被删除）", isPresented: $confirmDeleteTrip, titleVisibility: .visible) {
            Button("删除旅程", role: .destructive) {
                Task {
                    await appState.deleteTrip(liveTrip.id)
                    dismiss()
                }
            }
            Button("取消", role: .cancel) {}
        }
    }

    private var metricsGrid: some View {
        let primarySpend = spendingTotals.first(where: { $0.total > 0 })
        let columns = [GridItem(.flexible(), spacing: 10), GridItem(.flexible(), spacing: 10)]

        return LazyVGrid(columns: columns, alignment: .leading, spacing: 10) {
            metricTile(
                value: "\(liveTrip.dayCount)",
                unit: String(localized: "天"),
                note: String(localized: "\(liveTrip.placeIds.count) 个地点")
            )

            metricTile(
                value: "\(tripMoments.count)",
                unit: String(localized: "条"),
                note: String(localized: "\(liveTrip.photoCount) 张照片")
            )

            if liveTrip.totalKm > 0 {
                metricTile(
                    value: Int(liveTrip.totalKm.rounded()).formatted(),
                    unit: "km",
                    note: liveTrip.drivingKm > 0
                        ? String(localized: "驾车 \(Int(liveTrip.drivingKm.rounded())) km")
                        : String(localized: "总里程")
                )
            }

            if let primarySpend {
                metricTile(
                    value: GeoMath.formatCurrency(primarySpend.total, currency: primarySpend.currency),
                    unit: "",
                    note: spendingTotals.count > 1
                        ? String(localized: "含 \(spendingTotals.count) 种币种")
                        : String(localized: "累计花销")
                )
            }
        }
    }

    private func metricTile(value: String, unit: String, note: String) -> some View {
        VStack(alignment: .leading, spacing: 2) {
            HStack(alignment: .firstTextBaseline, spacing: 2) {
                Text(value)
                    .font(.title3.monospacedDigit().weight(.bold))
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)
                    .minimumScaleFactor(0.8)
                if !unit.isEmpty {
                    Text(unit)
                        .font(.caption.weight(.medium))
                        .foregroundStyle(OTTheme.inkSecondary)
                }
            }
            Text(note)
                .font(.caption2)
                .foregroundStyle(OTTheme.inkTertiary)
                .lineLimit(1)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
        .otCard(padding: 12, cornerRadius: 14)
    }

    private var actionButtons: some View {
        VStack(spacing: 8) {
            HStack(spacing: 8) {
                Button {
                    appState.openNewMoment(defaultTripId: liveTrip.id)
                } label: {
                    Label("追加记录", systemImage: "plus")
                        .font(.subheadline.weight(.semibold))
                        .frame(maxWidth: .infinity)
                        .frame(height: 40)
                }
                .buttonStyle(.glassProminent)

                Button {
                    appState.billEditorContext = BillEditorContext(defaultTripId: liveTrip.id)
                } label: {
                    Label("记花销", systemImage: "yensign.circle")
                        .font(.subheadline.weight(.medium))
                        .frame(maxWidth: .infinity)
                        .frame(height: 40)
                }
                .buttonStyle(.glass)
            }

            HStack(spacing: 8) {
                if !isEmbeddedInMapSheet {
                    Button {
                        appState.openTripOnMap(liveTrip.id)
                    } label: {
                        Label("地图路线", systemImage: "map")
                            .font(.caption.weight(.medium))
                            .frame(maxWidth: .infinity)
                            .frame(height: 34)
                    }
                    .buttonStyle(.glass)
                }

                Button {
                    Task { await appState.syncRoutes() }
                } label: {
                    HStack(spacing: 5) {
                        if appState.isSyncingRoutes {
                            ProgressView().controlSize(.mini)
                        } else {
                            Image(systemName: "arrow.triangle.2.circlepath")
                        }
                        Text(appState.isSyncingRoutes ? String(localized: "规划中…") : String(localized: "规划真实路线"))
                    }
                    .font(.caption.weight(.medium))
                    .frame(maxWidth: .infinity)
                    .frame(height: 34)
                }
                .buttonStyle(.glass)
                .disabled(appState.isSyncingRoutes)
            }
        }
    }
}
