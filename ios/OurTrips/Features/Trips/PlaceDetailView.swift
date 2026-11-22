import SwiftUI

/// Place detail view used inside the Map multi-detent Liquid Glass sheet or navigated from Calendar.
struct PlaceDetailView: View {
    @Environment(AppState.self) private var appState

    let place: PlaceDTO
    let isEmbeddedInMapSheet: Bool

    @State private var confirmDelete = false

    private var livePlace: PlaceDTO {
        appState.placesById[place.id] ?? place
    }

    private var placeMoments: [MomentDTO] {
        (appState.snapshot?.moments ?? [])
            .filter { $0.placeId == livePlace.id }
            .sorted { $0.occurredAt > $1.occurredAt }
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

    private var canDeletePlace: Bool {
        isAdmin || livePlace.createdBy == currentUserId
    }

    var body: some View {
        ScrollView {
            VStack(alignment: .leading, spacing: 14) {
                // Header metadata
                VStack(alignment: .leading, spacing: 5) {
                    HStack(spacing: 6) {
                        Label(BuiltInPlaceKind.label(for: livePlace.kind), systemImage: BuiltInPlaceKind.sfSymbol(for: livePlace.kind))
                            .font(.caption2.weight(.semibold))
                            .foregroundStyle(.white)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                            .padding(.horizontal, 8)
                            .padding(.vertical, 3)
                            .background(OTTheme.colorForPlaceKind(livePlace.kind), in: Capsule())

                        if !livePlace.regionText.isEmpty {
                            Text(livePlace.regionText)
                                .font(.caption)
                                .foregroundStyle(OTTheme.inkSecondary)
                                .lineLimit(1)
                                .truncationMode(.tail)
                        }

                        Text("· \(placeMoments.count) 条记录")
                            .font(.caption.monospaced())
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                    }

                    Text(livePlace.name)
                        .font(.title2.weight(.bold))
                        .foregroundStyle(OTTheme.ink)

                    if !livePlace.note.isEmpty {
                        Text(livePlace.note)
                            .font(.subheadline)
                            .foregroundStyle(OTTheme.inkSecondary)
                    }

                    Text(GeoMath.formatCoordinate(latitude: livePlace.latitude, longitude: livePlace.longitude))
                        .font(.caption2.monospaced())
                        .foregroundStyle(OTTheme.inkTertiary)
                }

                // Actions
                HStack(spacing: 8) {
                    Button {
                        appState.openNewMoment(defaultPlaceId: livePlace.id)
                    } label: {
                        Label("在此记一笔", systemImage: "square.and.pencil")
                            .font(.subheadline.weight(.semibold))
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(13), height: 42, fullWidth: true))

                    if canDeletePlace {
                        Button(role: .destructive) {
                            confirmDelete = true
                        } label: {
                            Image(systemName: "trash")
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(OTTheme.danger)
                                .frame(width: 42, height: 42)
                                .background(OTTheme.surface, in: RoundedRectangle(cornerRadius: 13, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 13, style: .continuous)
                                        .strokeBorder(OTTheme.danger.opacity(0.32), lineWidth: 1)
                                )
                        }
                        .buttonStyle(.plain)
                    }
                }

                // Chronological Moments List
                if placeMoments.isEmpty {
                    VStack(spacing: 8) {
                        Image(systemName: "mappin.and.ellipse")
                            .font(.title2)
                            .foregroundStyle(OTTheme.inkTertiary)
                        Text("这个地点还没有旅行记录")
                            .font(.footnote)
                            .foregroundStyle(OTTheme.inkSecondary)
                    }
                    .frame(maxWidth: .infinity)
                    .padding(.vertical, 28)
                } else {
                    LazyVStack(spacing: 12) {
                        ForEach(placeMoments) { moment in
                            let trip = moment.tripId.flatMap { appState.tripsById[$0] }
                            EditorialMomentCard(
                                moment: moment,
                                place: nil,
                                trip: trip,
                                isOrganization: isOrganization,
                                canModify: isAdmin || moment.authorId == currentUserId,
                                showDateInHeader: true,
                                onTapTrip: { tid in
                                    appState.openTripOnMap(tid)
                                }
                            )
                        }
                    }
                }
            }
            .padding(.horizontal, 16)
            .padding(.top, 10)
            .padding(.bottom, 28)
        }
        .accessibilityIdentifier("placeDetail.scrollView")
        .background(OTTheme.background)
        .navigationBarTitleDisplayMode(.inline)
        .toolbar {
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
        .confirmationDialog("确定删除地点「\(livePlace.name)」吗？（已有记录不会被删除，仅取消地点关联）", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除地点", role: .destructive) {
                Task { await appState.deletePlace(livePlace.id) }
            }
            Button("取消", role: .cancel) {}
        }
    }
}
