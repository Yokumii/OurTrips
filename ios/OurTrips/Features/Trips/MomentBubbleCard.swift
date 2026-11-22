import SwiftUI

/// Adaptive photo gallery mirroring OurTrips Web's `.moment-gallery` & `.chat-bubble__media`:
/// 1 photo = 4:3 full width; 2 photos = side-by-side; 3+ photos = 1 large left + 2 stacked right (+N badge).
struct MomentPhotoGrid: View {
    let media: [MediaDTO]
    let onTap: (Int) -> Void

    var body: some View {
        if media.count == 1 {
            photoTile(media[0], index: 0)
                .aspectRatio(4 / 3, contentMode: .fit)
                .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        } else if media.count == 2 {
            HStack(spacing: 3) {
                photoTile(media[0], index: 0)
                    .aspectRatio(3 / 4, contentMode: .fill)
                    .clipped()
                photoTile(media[1], index: 1)
                    .aspectRatio(3 / 4, contentMode: .fill)
                    .clipped()
            }
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        } else if media.count >= 3 {
            GeometryReader { geo in
                let totalW = geo.size.width
                let leftW = (totalW - 3) * 0.58
                let rightW = totalW - 3 - leftW
                let totalH = totalW * 0.66
                let smallH = (totalH - 3) / 2

                HStack(spacing: 3) {
                    photoTile(media[0], index: 0)
                        .frame(width: leftW, height: totalH)
                        .clipped()

                    VStack(spacing: 3) {
                        photoTile(media[1], index: 1)
                            .frame(width: rightW, height: smallH)
                            .clipped()

                        ZStack {
                            photoTile(media[2], index: 2)
                                .frame(width: rightW, height: smallH)
                                .clipped()

                            if media.count > 3 {
                                Color.black.opacity(0.45)
                                Text("+\(media.count - 3)")
                                    .font(.headline.monospaced().weight(.semibold))
                                    .foregroundStyle(.white)
                            }
                        }
                        .frame(width: rightW, height: smallH)
                        .contentShape(Rectangle())
                        .onTapGesture { onTap(2) }
                    }
                }
            }
            .aspectRatio(3 / 2, contentMode: .fit)
            .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))
        }
    }

    private func photoTile(_ item: MediaDTO, index: Int) -> some View {
        AuthenticatedImageView(path: item.thumbUrl, mimeTypeHint: item.mimeType, contentMode: .fill)
            .contentShape(Rectangle())
            .onTapGesture { onTap(index) }
            .accessibilityElement(children: .ignore)
            .accessibilityLabel("照片 \(index + 1)")
            .accessibilityAddTraits(.isButton)
            .accessibilityIdentifier("momentPhoto.\(item.id)")
    }
}

/// Editorial chips for food/general verdict, items, and per-person price.
struct CostChipsView: View {
    let cost: CostInfo

    var body: some View {
        FlowWrapLayout(spacing: 6) {
            if let verdict = cost.verdict {
                let color = OTTheme.colorForVerdict(verdict)
                Text(verdict.label(for: cost.kind))
                    .font(.caption2.weight(.semibold))
                    .foregroundStyle(color)
                    .lineLimit(1)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(color.opacity(0.15), in: Capsule())
            }

            if !cost.items.isEmpty {
                HStack(spacing: 4) {
                    Image(systemName: cost.kind == .food ? "fork.knife" : "tag")
                        .font(.system(size: 10))
                        .foregroundStyle(OTTheme.inkTertiary)
                    Text(cost.items.joined(separator: " · "))
                        .font(.caption2)
                        .foregroundStyle(OTTheme.inkSecondary)
                        .lineLimit(1)
                }
                .padding(.horizontal, 8)
                .padding(.vertical, 3)
                .background(OTTheme.surface, in: Capsule())
                .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 0.75))
            }

            if let amount = cost.amount, amount > 0 {
                let formattedAmount = GeoMath.formatCurrency(amount, currency: cost.currency)
                let label = (cost.people ?? 1) > 1
                    ? String(localized: "\(formattedAmount) / \(cost.people!)人")
                    : formattedAmount
                Text(label)
                    .font(.caption2.monospaced().weight(.medium))
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)
                    .padding(.horizontal, 8)
                    .padding(.vertical, 3)
                    .background(OTTheme.surface, in: Capsule())
                    .overlay(Capsule().strokeBorder(OTTheme.border, lineWidth: 0.75))
            }
        }
    }
}

/// Right-aligned chat-style moment bubble for Trip Details (`trip-chat.css` aesthetic).
struct TripChatMomentBubble: View {
    @Environment(AppState.self) private var appState

    let moment: MomentDTO
    let place: PlaceDTO?
    let isOrganization: Bool
    let canModify: Bool
    let onSelectPlace: ((String) -> Void)?
    var onPlayFromHere: (() -> Void)? = nil

    @State private var confirmDelete = false

    var body: some View {
        HStack {
            Spacer(minLength: 30)

            VStack(alignment: .leading, spacing: 8) {
                // Organization author row
                if isOrganization {
                    HStack(spacing: 6) {
                        AuthorAvatarView(
                            name: moment.authorName,
                            hexColor: moment.authorAvatarColor,
                            email: appState.memberEmail(for: moment.authorId),
                            size: 18
                        )
                        Text(moment.authorName)
                            .font(.caption.weight(.medium))
                            .foregroundStyle(OTTheme.inkSecondary)
                            .lineLimit(1)
                            .truncationMode(.tail)
                        Spacer(minLength: 6)
                        Text(GeoMath.formatTimeHM(moment.occurredAt))
                            .font(.caption2.monospaced())
                            .foregroundStyle(OTTheme.inkTertiary)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                    }
                    .padding(.horizontal, 12)
                    .padding(.top, 10)
                }

                // Photos edge-to-edge at top of bubble
                if !moment.media.isEmpty {
                    MomentPhotoGrid(media: moment.media) { idx in
                        appState.openLightbox(media: moment.media, index: idx)
                    }
                    .padding(.horizontal, isOrganization ? 8 : 0)
                }

                VStack(alignment: .leading, spacing: 6) {
                    if moment.kind == .checkin && moment.text.isEmpty, let place {
                        HStack(spacing: 5) {
                            Image(systemName: "mappin.circle.fill")
                                .foregroundStyle(OTTheme.inkSecondary)
                            Text("打卡 · \(place.name)")
                                .font(.subheadline.weight(.medium))
                                .foregroundStyle(OTTheme.ink)
                        }
                    }

                    if !moment.text.isEmpty {
                        Text(moment.text)
                            .font(.subheadline)
                            .foregroundStyle(OTTheme.ink)
                            .fixedSize(horizontal: false, vertical: true)
                    }

                    if let cost = moment.cost {
                        CostChipsView(cost: cost)
                            .padding(.top, 2)
                    }

                    // Footer: place link + time + edit/delete
                    HStack(spacing: 8) {
                        if let place {
                            Button {
                                onSelectPlace?(place.id)
                            } label: {
                                Label(place.name, systemImage: "mappin")
                                    .font(.caption2.weight(.medium))
                                    .foregroundStyle(OTTheme.inkSecondary)
                                    .lineLimit(1)
                            }
                            .buttonStyle(.plain)
                        }

                        if !isOrganization {
                            Text(GeoMath.formatTimeHM(moment.occurredAt))
                                .font(.caption2.monospaced())
                                .foregroundStyle(OTTheme.inkTertiary)
                                .lineLimit(1)
                                .fixedSize(horizontal: true, vertical: false)
                        }

                        Spacer(minLength: 6)

                        if canModify || onPlayFromHere != nil {
                            RecordActionMenu(
                                editLabel: String(localized: "编辑记录"),
                                deleteLabel: String(localized: "删除记录"),
                                extraLabel: onPlayFromHere != nil ? String(localized: "从此回放") : nil,
                                extraSystemImage: onPlayFromHere != nil ? "play.fill" : nil,
                                onExtra: onPlayFromHere,
                                onEdit: canModify ? { appState.openEditMoment(moment) } : nil,
                                onDelete: canModify ? { confirmDelete = true } : nil
                            )
                        }
                    }
                    .padding(.top, 2)
                }
                .padding(.horizontal, 12)
                .padding(.top, moment.media.isEmpty && !isOrganization ? 10 : 2)
                .padding(.bottom, 10)
            }
            .background(OTTheme.bubbleFill, in: UnevenRoundedRectangle(
                topLeadingRadius: 18,
                bottomLeadingRadius: 18,
                bottomTrailingRadius: 5,
                topTrailingRadius: 18,
                style: .continuous
            ))
            .frame(maxWidth: 340, alignment: .trailing)
        }
        .confirmationDialog("确定删除这条记录吗？", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除记录", role: .destructive) {
                Task { await appState.deleteMoment(moment.id) }
            }
            Button("取消", role: .cancel) {}
        }
    }
}

/// Shared bill row body reused by both `TripChatBillBubble` (Trip chat layout)
/// and `EditorialBillCard` (Calendar full-width agenda layout).
struct BillContentBody: View {
    @Environment(AppState.self) private var appState

    let bill: BillDTO
    let isOrganization: Bool
    let canDelete: Bool
    let onRequestDelete: () -> Void

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            HStack(spacing: 8) {
                Image(systemName: BillCategories.sfSymbol(for: bill.category))
                    .font(.caption)
                    .foregroundStyle(OTTheme.inkSecondary)
                Text(BillCategories.displayName(for: bill.category))
                    .font(.subheadline.weight(.semibold))
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                Spacer(minLength: 8)
                Text("\(bill.kind == .refund ? "+" : "-")\(GeoMath.formatCurrency(bill.amount, currency: bill.currency))")
                    .font(.subheadline.monospaced().weight(.semibold))
                    .foregroundStyle(bill.kind == .refund ? OTTheme.good : OTTheme.ink)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
            }

            if !bill.note.isEmpty {
                Text(bill.note)
                    .font(.caption)
                    .foregroundStyle(OTTheme.inkSecondary)
                    .lineLimit(2)
                    .fixedSize(horizontal: false, vertical: true)
            }

            HStack(spacing: 6) {
                if isOrganization {
                    AuthorAvatarView(
                        name: bill.authorName,
                        hexColor: bill.authorAvatarColor,
                        email: appState.memberEmail(for: bill.authorId),
                        size: 18
                    )
                    Text(bill.authorName)
                        .font(.caption2.weight(.medium))
                        .foregroundStyle(OTTheme.inkSecondary)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }
                Text(GeoMath.formatTimeHM(bill.occurredAt))
                    .font(.caption2.monospaced())
                    .foregroundStyle(OTTheme.inkTertiary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)
                Spacer(minLength: 6)
                if canDelete {
                    RecordActionMenu(
                        deleteLabel: String(localized: "删除账单"),
                        onEdit: nil,
                        onDelete: onRequestDelete
                    )
                }
            }
        }
    }
}

/// Left-aligned outlined bill bubble for Trip Details (`chat-received` aesthetic).
struct TripChatBillBubble: View {
    @Environment(AppState.self) private var appState

    let bill: BillDTO
    let isOrganization: Bool
    let canDelete: Bool

    @State private var confirmDelete = false

    var body: some View {
        HStack {
            BillContentBody(
                bill: bill,
                isOrganization: isOrganization,
                canDelete: canDelete,
                onRequestDelete: { confirmDelete = true }
            )
            .padding(.horizontal, 12)
            .padding(.vertical, 9)
            .background(OTTheme.surface, in: UnevenRoundedRectangle(
                topLeadingRadius: 16,
                bottomLeadingRadius: 4,
                bottomTrailingRadius: 16,
                topTrailingRadius: 16,
                style: .continuous
            ))
            .overlay(
                UnevenRoundedRectangle(
                    topLeadingRadius: 16,
                    bottomLeadingRadius: 4,
                    bottomTrailingRadius: 16,
                    topTrailingRadius: 16,
                    style: .continuous
                )
                .strokeBorder(OTTheme.border, lineWidth: 1)
            )
            .frame(maxWidth: 320, alignment: .leading)

            Spacer(minLength: 30)
        }
        .confirmationDialog("确定删除这笔账单吗？", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除账单", role: .destructive) {
                Task { await appState.deleteBill(bill.id) }
            }
            Button("取消", role: .cancel) {}
        }
    }
}

/// Full-width editorial bill card matching `EditorialMomentCard` in Calendar day/month agenda.
struct EditorialBillCard: View {
    @Environment(AppState.self) private var appState

    let bill: BillDTO
    let isOrganization: Bool
    let canDelete: Bool

    @State private var confirmDelete = false

    var body: some View {
        BillContentBody(
            bill: bill,
            isOrganization: isOrganization,
            canDelete: canDelete,
            onRequestDelete: { confirmDelete = true }
        )
        .otCard(padding: 14, cornerRadius: 18)
        .confirmationDialog("确定删除这笔账单吗？", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除账单", role: .destructive) {
                Task { await appState.deleteBill(bill.id) }
            }
            Button("取消", role: .cancel) {}
        }
    }
}

/// Editorial Moment card used in Place Details and Calendar Day Agenda.
struct EditorialMomentCard: View {
    @Environment(AppState.self) private var appState

    let moment: MomentDTO
    let place: PlaceDTO?
    let trip: TripDTO?
    let isOrganization: Bool
    let canModify: Bool
    var showDateInHeader: Bool = true
    var onTapPlace: ((String) -> Void)? = nil
    var onTapTrip: ((String) -> Void)? = nil

    @State private var confirmDelete = false

    var body: some View {
        VStack(alignment: .leading, spacing: 10) {
            // Header
            HStack(spacing: 8) {
                if isOrganization {
                    AuthorAvatarView(
                        name: moment.authorName,
                        hexColor: moment.authorAvatarColor,
                        email: appState.memberEmail(for: moment.authorId),
                        size: 22
                    )
                    Text(moment.authorName)
                        .font(.caption.weight(.semibold))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)
                        .truncationMode(.tail)
                }

                if showDateInHeader {
                    Text(GeoMath.formatDateZh(moment.dateKey, includeYear: true))
                        .font(.caption.monospaced())
                        .foregroundStyle(OTTheme.inkSecondary)
                        .lineLimit(1)
                        .fixedSize(horizontal: true, vertical: false)
                }

                Text(GeoMath.formatTimeHM(moment.occurredAt))
                    .font(.caption.monospaced())
                    .foregroundStyle(OTTheme.inkTertiary)
                    .lineLimit(1)
                    .fixedSize(horizontal: true, vertical: false)

                Spacer(minLength: 4)

                if canModify {
                    RecordActionMenu(
                        editLabel: String(localized: "编辑记录"),
                        deleteLabel: String(localized: "删除记录"),
                        onEdit: { appState.openEditMoment(moment) },
                        onDelete: { confirmDelete = true }
                    )
                }
            }

            if !moment.media.isEmpty {
                MomentPhotoGrid(media: moment.media) { idx in
                    appState.openLightbox(media: moment.media, index: idx)
                }
            }

            if !moment.text.isEmpty {
                Text(moment.text)
                    .font(.subheadline)
                    .foregroundStyle(OTTheme.ink)
                    .fixedSize(horizontal: false, vertical: true)
            }

            if let cost = moment.cost {
                CostChipsView(cost: cost)
            }

            if place != nil || trip != nil {
                FlowWrapLayout(spacing: 6) {
                    if let place {
                        Button {
                            onTapPlace?(place.id)
                        } label: {
                            Label(place.name, systemImage: "mappin")
                                .font(.caption.weight(.medium))
                                .foregroundStyle(OTTheme.inkSecondary)
                                .lineLimit(1)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 5)
                                .background(OTTheme.inlineFill, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }

                    if let trip {
                        Button {
                            onTapTrip?(trip.id)
                        } label: {
                            Label(trip.title, systemImage: "point.topleft.down.to.point.bottomright.curvepath")
                                .font(.caption.weight(.medium))
                                .foregroundStyle(OTTheme.inkSecondary)
                                .lineLimit(1)
                                .padding(.horizontal, 9)
                                .padding(.vertical, 5)
                                .background(OTTheme.inlineFill, in: Capsule())
                        }
                        .buttonStyle(.plain)
                    }
                }
            }
        }
        .otCard(padding: 14, cornerRadius: 18)
        .confirmationDialog("确定删除这条旅行记录吗？", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("删除记录", role: .destructive) {
                Task { await appState.deleteMoment(moment.id) }
            }
            Button("取消", role: .cancel) {}
        }
    }
}

/// Lightweight native SwiftUI flow/wrap layout for tags and chips.
/// Clamps individual wide items to the container width so long chips truncate/wrap instead of overflowing.
struct FlowWrapLayout: Layout {
    var spacing: CGFloat = 6

    private func measuredSize(for subview: LayoutSubview, maxWidth: CGFloat) -> CGSize {
        let natural = subview.sizeThatFits(.unspecified)
        if maxWidth.isFinite, natural.width > maxWidth {
            let clamped = subview.sizeThatFits(ProposedViewSize(width: maxWidth, height: nil))
            return CGSize(width: min(clamped.width, maxWidth), height: clamped.height)
        }
        return natural
    }

    func sizeThatFits(proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) -> CGSize {
        let maxW = proposal.width ?? .infinity
        var x: CGFloat = 0
        var y: CGFloat = 0
        var rowH: CGFloat = 0
        var maxRowW: CGFloat = 0

        for subview in subviews {
            let sz = measuredSize(for: subview, maxWidth: maxW)
            if x + sz.width > maxW && x > 0 {
                maxRowW = max(maxRowW, x - spacing)
                x = 0
                y += rowH + spacing
                rowH = 0
            }
            rowH = max(rowH, sz.height)
            x += sz.width + spacing
        }
        if x > 0 {
            maxRowW = max(maxRowW, x - spacing)
        }
        let finalW = maxW.isFinite ? maxW : maxRowW
        return CGSize(width: subviews.isEmpty ? 0 : finalW, height: y + rowH)
    }

    func placeSubviews(in bounds: CGRect, proposal: ProposedViewSize, subviews: Subviews, cache: inout ()) {
        let maxW = bounds.width
        var x = bounds.minX
        var y = bounds.minY
        var rowH: CGFloat = 0

        for subview in subviews {
            let sz = measuredSize(for: subview, maxWidth: maxW)
            if x + sz.width > bounds.maxX + 0.5 && x > bounds.minX {
                x = bounds.minX
                y += rowH + spacing
                rowH = 0
            }
            subview.place(
                at: CGPoint(x: x, y: y),
                proposal: ProposedViewSize(width: sz.width, height: sz.height)
            )
            rowH = max(rowH, sz.height)
            x += sz.width + spacing
        }
    }
}
