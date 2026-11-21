import PhotosUI
import SwiftUI

/// Single source of truth for a Moment Editor draft's fields, photo uploads, and exit lifecycle
/// (`editing`, `suspendedForMapPick`, `submitting`, `committed`, `abandoned`).
/// Owned by `AppState` so map coordinate picking and swipe/cancel dismissal never lose track of uploads.
@Observable
@MainActor
final class MomentDraftSession {
    enum LifecycleState {
        case editing
        case suspendedForMapPick
        case submitting
        case committed
        case abandoned
    }

    let context: MomentEditorContext
    let spaceSlug: String

    var lifecycleState: LifecycleState = .editing

    var text = ""
    var kind: MomentKind = .moment
    var occurredAt = Date()
    var originalOccurredAtISO: String? = nil
    var occurredAtTimeZone: TimeZone = .current
    var occurredAtModified = false

    var tripId = ""
    var placeId = ""

    // Inline new place creation
    var creatingPlace = false
    var newPlaceName = ""
    var newPlaceKind = BuiltInPlaceKind.spot.rawValue
    var newPlaceLat = ""
    var newPlaceLng = ""
    var newPlaceNote = ""

    // Food / Cost verdict (preserves original currency, optional verdict, optional people)
    var hasCost = false
    var costKind: CostKind = .food
    var costVerdict: CostVerdict? = nil
    var costItems = ""
    var costAmount = ""
    var costCurrency = "CNY"
    var costPeople = ""

    // Media uploads owned by this draft lifecycle
    var uploadedMedia: [MediaDTO] = []
    var mediaModified = false
    var newlyUploadedIds: Set<String> = []
    var isUploading = false
    var exifHint: String? = nil

    var isSaving = false
    var errorMessage: String? = nil

    private var uploadTask: Task<Void, Never>?

    var isEditing: Bool { context.editingMoment != nil }

    init(context: MomentEditorContext, spaceSlug: String) {
        self.context = context
        self.spaceSlug = spaceSlug

        if let m = context.editingMoment {
            self.text = m.text
            self.kind = m.kind
            self.originalOccurredAtISO = m.occurredAt
            self.occurredAtTimeZone = GeoMath.extractTimeZone(from: m.occurredAt) ?? .current
            self.occurredAt = GeoMath.parseOccurredAt(m.occurredAt)
            self.occurredAtModified = false
            self.tripId = m.tripId ?? ""
            self.placeId = m.placeId ?? ""
            self.uploadedMedia = m.media
            if let c = m.cost {
                self.hasCost = true
                self.costKind = c.kind
                self.costVerdict = c.verdict
                self.costItems = c.items.joined(separator: "、")
                self.costAmount = c.amount.map { Self.formatEditableAmount($0) } ?? ""
                self.costCurrency = GeoMath.normalizeCurrency(c.currency)
                self.costPeople = c.people.map { String($0) } ?? ""
            }
        } else {
            self.tripId = context.defaultTripId ?? ""
            self.placeId = context.defaultPlaceId ?? ""
            self.occurredAtTimeZone = .current
            if let dk = context.defaultDateKey, let d = GeoMath.parseDateKey(dk) {
                self.occurredAt = d
            } else {
                self.occurredAt = Date()
            }
        }
    }

    private static func formatEditableAmount(_ value: Double) -> String {
        if abs(value.rounded() - value) < 0.0001 {
            return String(Int(value.rounded()))
        }
        return String(value)
    }

    func startUploading(items: [PhotosPickerItem], api: APIClient) {
        guard !items.isEmpty, lifecycleState == .editing, !isSaving else { return }
        uploadTask?.cancel()
        uploadTask = Task { [weak self] in
            guard let self else { return }
            await self.performUpload(items: items, api: api)
        }
    }

    private func performUpload(items: [PhotosPickerItem], api: APIClient) async {
        isUploading = true
        errorMessage = nil
        defer {
            isUploading = false
            uploadTask = nil
        }

        var detectedTime = false
        var detectedGPS = false
        let slug = spaceSlug

        for item in items {
            if Task.isCancelled || lifecycleState == .abandoned { break }
            do {
                guard let rawData = try await item.loadTransferable(type: Data.self) else { continue }
                if Task.isCancelled || lifecycleState == .abandoned { break }

                let prepared = try await Task.detached(priority: .userInitiated) {
                    try PhotoPreprocessor.prepare(rawData: rawData)
                }.value
                if Task.isCancelled || lifecycleState == .abandoned { break }

                if let iso = prepared.takenAtISO, !isEditing, !occurredAtModified, !detectedTime {
                    originalOccurredAtISO = iso
                    occurredAtTimeZone = GeoMath.extractTimeZone(from: iso) ?? .current
                    occurredAt = GeoMath.parseOccurredAt(iso)
                    detectedTime = true
                }
                if let lat = prepared.latitude, let lng = prepared.longitude,
                   placeId.isEmpty, newPlaceLat.isEmpty, !detectedGPS {
                    creatingPlace = true
                    newPlaceLat = String(format: "%.6f", lat)
                    newPlaceLng = String(format: "%.6f", lng)
                    detectedGPS = true
                }

                let res = try await api.uploadMedia(
                    slug: slug,
                    mainJPEG: prepared.mainJPEG,
                    thumbJPEG: prepared.thumbJPEG,
                    width: prepared.width,
                    height: prepared.height
                )

                // If the draft was abandoned while this upload was in flight, immediately clean up the server file.
                if Task.isCancelled || lifecycleState == .abandoned {
                    let orphanId = res.media.id
                    Task { await api.deleteUnboundMedia(slug: slug, mediaId: orphanId) }
                    break
                }

                uploadedMedia.append(res.media)
                newlyUploadedIds.insert(res.media.id)
                mediaModified = true
            } catch is CancellationError {
                break
            } catch {
                if lifecycleState != .abandoned {
                    errorMessage = String(localized: "部分照片上传失败：\(error.localizedDescription)")
                }
            }
        }

        guard lifecycleState != .abandoned else { return }
        if detectedTime && detectedGPS {
            exifHint = String(localized: "已从照片 EXIF 自动读取拍摄时间与 GPS 坐标（上传图片已剥离敏感位置信息）")
        } else if detectedTime {
            exifHint = String(localized: "已从照片 EXIF 自动读取拍摄时间")
        } else if detectedGPS {
            exifHint = String(localized: "已从照片 EXIF 自动读取 GPS 坐标（上传图片已剥离敏感位置信息）")
        }
    }

    func removeMedia(_ item: MediaDTO, api: APIClient) {
        guard !isSaving else { return }
        uploadedMedia.removeAll { $0.id == item.id }
        mediaModified = true
        if newlyUploadedIds.remove(item.id) != nil {
            let slug = spaceSlug
            let mediaId = item.id
            Task { await api.deleteUnboundMedia(slug: slug, mediaId: mediaId) }
        }
    }

    func abandon(api: APIClient) {
        guard lifecycleState != .submitting,
              lifecycleState != .committed,
              lifecycleState != .abandoned else {
            return
        }
        lifecycleState = .abandoned
        uploadTask?.cancel()
        uploadTask = nil
        isUploading = false

        let orphans = Array(newlyUploadedIds)
        newlyUploadedIds.removeAll()
        if !orphans.isEmpty {
            let slug = spaceSlug
            Task {
                for id in orphans {
                    await api.deleteUnboundMedia(slug: slug, mediaId: id)
                }
            }
        }
    }

    func buildCostInfo() -> CostInfo? {
        guard hasCost else { return nil }
        let items = costItems
            .components(separatedBy: CharacterSet(charactersIn: "、,，\n"))
            .map { $0.trimmingCharacters(in: .whitespacesAndNewlines) }
            .filter { !$0.isEmpty }
        let amt = Double(costAmount.trimmingCharacters(in: .whitespaces))
        let ppl = Int(costPeople.trimmingCharacters(in: .whitespaces))
        return CostInfo(
            kind: costKind,
            items: items,
            verdict: costVerdict,
            amount: (amt != nil && amt! >= 0) ? amt : nil,
            currency: GeoMath.normalizeCurrency(costCurrency),
            people: (ppl != nil && ppl! > 0) ? ppl : nil
        )
    }

    private func resolvedOccurredAtISO() -> String {
        if !occurredAtModified, let original = originalOccurredAtISO, !original.isEmpty {
            return original
        }
        return GeoMath.isoString(from: occurredAt, timeZone: occurredAtTimeZone)
    }

    func save(appState: AppState) async -> Bool {
        guard !isSaving, !isUploading, lifecycleState == .editing else { return false }
        errorMessage = nil
        isSaving = true
        lifecycleState = .submitting

        do {
            var finalPlaceId: String? = placeId.isEmpty ? nil : placeId

            if creatingPlace {
                let trimmedName = newPlaceName.trimmingCharacters(in: .whitespacesAndNewlines)
                guard !trimmedName.isEmpty,
                      let lat = Double(newPlaceLat.trimmingCharacters(in: .whitespaces)),
                      let lng = Double(newPlaceLng.trimmingCharacters(in: .whitespaces)),
                      (-90...90).contains(lat), (-180...180).contains(lng) else {
                    errorMessage = String(localized: "新建地点请填写名称及有效的经纬度（或点击地图选点）")
                    isSaving = false
                    lifecycleState = .editing
                    return false
                }
                let geo = await PhotoPreprocessor.reverseGeocode(latitude: lat, longitude: lng)
                let createdPlace = try await appState.api.createPlace(
                    slug: spaceSlug,
                    payload: CreatePlaceRequest(
                        name: trimmedName,
                        latitude: lat,
                        longitude: lng,
                        kind: newPlaceKind,
                        province: geo.province,
                        city: geo.city,
                        district: geo.district,
                        note: newPlaceNote.trimmingCharacters(in: .whitespacesAndNewlines)
                    )
                )
                finalPlaceId = createdPlace.place.id
            }

            let parsedCost = buildCostInfo()

            if let existing = context.editingMoment {
                let occurredAtPatch: PatchField<String> = occurredAtModified
                    ? .value(resolvedOccurredAtISO())
                    : .unchanged

                let costPatch: PatchField<CostInfo>
                if parsedCost == existing.cost {
                    costPatch = .unchanged
                } else if let parsedCost {
                    costPatch = .value(parsedCost)
                } else {
                    costPatch = .null
                }

                let patch = UpdateMomentRequest(
                    tripId: tripId.isEmpty ? .null : .value(tripId),
                    placeId: finalPlaceId.map { .value($0) } ?? .null,
                    kind: .value(kind),
                    occurredAt: occurredAtPatch,
                    text: .value(text),
                    cost: costPatch,
                    mediaIds: mediaModified ? .value(uploadedMedia.map(\.id)) : .unchanged
                )
                _ = try await appState.api.updateMoment(slug: spaceSlug, momentId: existing.id, payload: patch)
            } else {
                let payload = CreateMomentRequest(
                    tripId: tripId.isEmpty ? nil : tripId,
                    placeId: finalPlaceId,
                    kind: kind,
                    occurredAt: resolvedOccurredAtISO(),
                    text: text,
                    cost: parsedCost,
                    mediaIds: uploadedMedia.map(\.id)
                )
                _ = try await appState.api.createMoment(slug: spaceSlug, payload: payload)
            }

            newlyUploadedIds.removeAll()
            lifecycleState = .committed
            isSaving = false
            await appState.refreshSnapshot(slug: spaceSlug)
            appState.showToast(isEditing ? String(localized: "记录已更新") : String(localized: "已保存旅行记录"))
            return true
        } catch {
            errorMessage = error.localizedDescription
            isSaving = false
            if lifecycleState == .submitting {
                lifecycleState = .editing
            }
            return false
        }
    }
}

/// Create / Edit Moment sheet backed by `MomentDraftSession`:
/// - Multi-photo PhotosPicker with client-side EXIF DateTimeOriginal & GPS extraction + clean JPEG/thumb upload
/// - Preserves original timezone offset on edit and EXIF photo time (uses `.unchanged` when untouched)
/// - Preserves original cost currency, optional verdict, and optional people count
/// - Unified lifecycle exit (commit / abandon / suspend-to-map-pick) eliminating orphan leaks and races
struct MomentEditorSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let context: MomentEditorContext

    @State private var pickerItems: [PhotosPickerItem] = []

    private let builtInCurrencies = ["CNY", "USD", "JPY", "EUR", "HKD", "GBP", "KRW"]

    private var session: MomentDraftSession? {
        guard let active = appState.activeMomentDraft, active.context.id == context.id else {
            return nil
        }
        return active
    }

    var body: some View {
        if let session {
            editorContent(session: session)
        } else {
            ProgressView()
                .onAppear { dismiss() }
        }
    }

    @ViewBuilder
    private func editorContent(session: MomentDraftSession) -> some View {
        @Bindable var draft = session
        let isEditing = session.isEditing
        let currencies = builtInCurrencies.contains(draft.costCurrency)
            ? builtInCurrencies
            : [draft.costCurrency] + builtInCurrencies
        let showsOriginalTZ = draft.occurredAtTimeZone.secondsFromGMT(for: draft.occurredAt)
            != TimeZone.current.secondsFromGMT(for: draft.occurredAt)
        let occurredAtBinding = Binding<Date>(
            get: { draft.occurredAt },
            set: { newValue in
                if abs(newValue.timeIntervalSince(draft.occurredAt)) >= 1 {
                    draft.occurredAt = newValue
                    draft.occurredAtModified = true
                }
            }
        )

        NavigationStack {
            Form {
                if let errorMessage = draft.errorMessage {
                    Section {
                        Text(errorMessage)
                            .font(.footnote)
                            .foregroundStyle(OTTheme.danger)
                    }
                    .otFormSurfaceRow()
                }

                if let exifHint = draft.exifHint {
                    Section {
                        Label(exifHint, systemImage: "sparkles")
                            .font(.caption)
                            .foregroundStyle(OTTheme.inkSecondary)
                    }
                    .otFormSurfaceRow()
                }

                // Photos Section
                Section("照片（自动剥离 GPS 隐私信息）") {
                    let uploadingNow = draft.isUploading
                    ScrollView(.horizontal, showsIndicators: false) {
                        HStack(spacing: 10) {
                            PhotosPicker(
                                selection: $pickerItems,
                                maxSelectionCount: 9,
                                matching: .images,
                                photoLibrary: .shared()
                            ) {
                                VStack(spacing: 6) {
                                    if uploadingNow {
                                        ProgressView()
                                    } else {
                                        Image(systemName: "photo.badge.plus")
                                            .font(.title3)
                                    }
                                    Text(uploadingNow ? String(localized: "上传中…") : String(localized: "选图"))
                                        .font(.caption2.weight(.medium))
                                }
                                .foregroundStyle(OTTheme.inkSecondary)
                                .frame(width: 82, height: 82)
                                .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))
                                .overlay(
                                    RoundedRectangle(cornerRadius: 12, style: .continuous)
                                        .strokeBorder(OTTheme.border, style: StrokeStyle(lineWidth: 1, dash: [4]))
                                )
                            }
                            .disabled(uploadingNow || draft.isSaving)

                            ForEach(draft.uploadedMedia) { item in
                                ZStack(alignment: .topTrailing) {
                                    AuthenticatedImageView(path: item.thumbUrl, mimeTypeHint: item.mimeType, contentMode: .fill)
                                        .frame(width: 82, height: 82)
                                        .clipShape(RoundedRectangle(cornerRadius: 12, style: .continuous))

                                    Button {
                                        draft.removeMedia(item, api: appState.api)
                                    } label: {
                                        Image(systemName: "xmark.circle.fill")
                                            .font(.body)
                                            .symbolRenderingMode(.palette)
                                            .foregroundStyle(.white, .black.opacity(0.65))
                                    }
                                    .disabled(draft.isSaving)
                                    .offset(x: 4, y: -4)
                                }
                            }
                        }
                        .padding(.vertical, 4)
                    }
                }
                .otFormSurfaceRow()

                // Content & Time
                Section("记录内容") {
                    TextEditor(text: $draft.text)
                        .frame(minHeight: 88)
                        .scrollContentBackground(.hidden)
                        .accessibilityIdentifier("momentEditor.textEditor")
                        .overlay(alignment: .topLeading) {
                            if draft.text.isEmpty {
                                Text("写下此刻的见闻、心情或同行趣事…")
                                    .font(.body)
                                    .foregroundStyle(OTTheme.inkTertiary)
                                    .padding(.top, 8)
                                    .padding(.leading, 4)
                                    .allowsHitTesting(false)
                            }
                        }

                    DatePicker("拍摄 / 发生时间", selection: occurredAtBinding)
                        .environment(\.timeZone, draft.occurredAtTimeZone)

                    if showsOriginalTZ {
                        Label(
                            "保留原记录时区 UTC\(GeoMath.timezoneOffsetString(for: draft.occurredAt, in: draft.occurredAtTimeZone))，不会因当前设备时区改变日期归属",
                            systemImage: "globe"
                        )
                        .font(.caption2)
                        .foregroundStyle(OTTheme.inkSecondary)
                        .accessibilityIdentifier("momentEditor.timezoneNotice")
                    }

                    Picker("类型", selection: $draft.kind) {
                        Text("图文记录").tag(MomentKind.moment)
                        Text("快速签到").tag(MomentKind.checkin)
                    }
                    .pickerStyle(.segmented)
                }
                .otFormSurfaceRow()

                // Trip & Place Association
                Section("旅程与地点") {
                    Picker("所属旅程", selection: $draft.tripId) {
                        Text("按日期自动匹配").tag("")
                        ForEach(appState.snapshot?.trips ?? []) { t in
                            Text(t.title).tag(t.id)
                        }
                    }

                    Toggle("新建地点", isOn: $draft.creatingPlace.animation())
                        .accessibilityIdentifier("momentEditor.createPlaceToggle")

                    if draft.creatingPlace {
                        TextField("地点名称（如：西湖断桥）", text: $draft.newPlaceName)
                            .accessibilityIdentifier("momentEditor.newPlaceNameField")

                        Picker("地点分类", selection: $draft.newPlaceKind) {
                            ForEach(BuiltInPlaceKind.allCases) { k in
                                Label(k.label, systemImage: k.sfSymbol).tag(k.rawValue)
                            }
                        }

                        HStack {
                            TextField("纬度 Latitude", text: $draft.newPlaceLat)
                                .keyboardType(.decimalPad)
                                .font(.footnote.monospaced())
                                .accessibilityIdentifier("momentEditor.newPlaceLatField")
                            TextField("经度 Longitude", text: $draft.newPlaceLng)
                                .keyboardType(.decimalPad)
                                .font(.footnote.monospaced())
                                .accessibilityIdentifier("momentEditor.newPlaceLngField")
                        }

                        Button {
                            appState.beginPickCoordinate()
                        } label: {
                            Label(
                                draft.isUploading ? String(localized: "照片上传完成后可在地图选点") : String(localized: "在地图上点选坐标"),
                                systemImage: "scope"
                            )
                        }
                        .disabled(draft.isUploading || draft.isSaving)
                        .accessibilityIdentifier("momentEditor.pickCoordinateButton")

                        TextField("地点备注（可选）", text: $draft.newPlaceNote)
                    } else {
                        Picker("关联地点", selection: $draft.placeId) {
                            Text("暂不关联地点").tag("")
                            ForEach(appState.snapshot?.places ?? []) { p in
                                Text(p.name).tag(p.id)
                            }
                        }
                    }
                }
                .otFormSurfaceRow()

                // Optional Food / Cost Verdict
                Section("美食评分 / 附带花销") {
                    Toggle("记录美食评价或花销", isOn: $draft.hasCost.animation())

                    if draft.hasCost {
                        Picker("类别", selection: $draft.costKind) {
                            Text("美食餐饮").tag(CostKind.food)
                            Text("通用体验").tag(CostKind.general)
                        }
                        .pickerStyle(.segmented)

                        Picker("评价", selection: $draft.costVerdict) {
                            Text("未评").tag(Optional<CostVerdict>.none)
                            Text(CostVerdict.good.label(for: draft.costKind)).tag(Optional<CostVerdict>.some(.good))
                            Text(CostVerdict.ok.label(for: draft.costKind)).tag(Optional<CostVerdict>.some(.ok))
                            Text(CostVerdict.bad.label(for: draft.costKind)).tag(Optional<CostVerdict>.some(.bad))
                        }
                        .pickerStyle(.segmented)

                        TextField(draft.costKind == .food ? String(localized: "菜品 / 关键词（顿号分隔）") : String(localized: "项目 / 关键词（顿号分隔）"), text: $draft.costItems)

                        HStack(spacing: 8) {
                            Picker("币种", selection: $draft.costCurrency) {
                                ForEach(currencies, id: \.self) { c in
                                    Text(c).tag(c)
                                }
                            }
                            .labelsHidden()
                            .frame(width: 78)

                            TextField("总金额", text: $draft.costAmount)
                                .keyboardType(.decimalPad)
                                .font(.body.monospaced())

                            Divider()

                            TextField("人数", text: $draft.costPeople)
                                .keyboardType(.numberPad)
                                .font(.body.monospaced())
                                .frame(width: 64)
                                .accessibilityIdentifier("momentEditor.costPeopleField")
                        }
                    }
                }
                .otFormSurfaceRow()
            }
            .otEditorialForm()
            .navigationTitle(isEditing ? String(localized: "编辑旅行记录") : String(localized: "记一笔"))
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(draft.isSaving || draft.isUploading)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") {
                        appState.dismissMomentEditor()
                    }
                    .disabled(draft.isSaving)
                    .accessibilityIdentifier("momentEditor.cancelButton")
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(draft.isSaving ? String(localized: "保存中…") : String(localized: "保存")) {
                        Task {
                            if await draft.save(appState: appState) {
                                dismiss()
                            }
                        }
                    }
                    .fontWeight(.semibold)
                    .disabled(draft.isSaving || draft.isUploading)
                    .accessibilityIdentifier("momentEditor.saveButton")
                }
            }
            .onChange(of: pickerItems) { _, items in
                guard !items.isEmpty else { return }
                let picked = items
                pickerItems = []
                draft.startUploading(items: picked, api: appState.api)
            }
        }
    }
}
