import SwiftUI

/// Create / Edit Trip modal sheet with date pickers, route color swatches, and straight-leg configuration.
struct TripEditorSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let editingTrip: TripDTO?

    @State private var title = ""
    @State private var startDate = Date()
    @State private var endDate = Date()
    @State private var descriptionText = ""
    @State private var colorHex = OTTheme.yearPaletteHex[0]
    @State private var straightLegs: [StraightLeg] = []

    @State private var isSaving = false
    @State private var errorMessage: String? = nil

    private var places: [PlaceDTO] {
        appState.snapshot?.places ?? []
    }

    var body: some View {
        NavigationStack {
            Form {
                if let errorMessage {
                    Section {
                        Text(errorMessage)
                            .font(.footnote)
                            .foregroundStyle(OTTheme.danger)
                    }
                    .otFormSurfaceRow()
                }

                Section("基本信息") {
                    TextField("旅程名称（如：国庆东北自驾、京都赏枫五日）", text: $title)

                    DatePicker("开始日期", selection: $startDate, displayedComponents: .date)
                        .onChange(of: startDate) { _, newStart in
                            if endDate < newStart { endDate = newStart }
                        }

                    DatePicker("结束日期", selection: $endDate, in: startDate..., displayedComponents: .date)

                    TextField("简介（可选）", text: $descriptionText, axis: .vertical)
                        .lineLimit(2...5)
                }
                .otFormSurfaceRow()

                Section("路线主题色") {
                    HStack(spacing: 12) {
                        ForEach(OTTheme.yearPaletteHex, id: \.self) { hex in
                            Button {
                                colorHex = hex
                            } label: {
                                Circle()
                                    .fill(Color(hexString: hex))
                                    .frame(width: 28, height: 28)
                                    .overlay(
                                        Circle()
                                            .strokeBorder(colorHex.lowercased() == hex.lowercased() ? OTTheme.ink : .clear, lineWidth: 2.5)
                                            .padding(-3)
                                    )
                            }
                            .buttonStyle(.plain)
                        }
                    }
                    .padding(.vertical, 4)
                }
                .otFormSurfaceRow()

                if places.count >= 2 {
                    Section {
                        ForEach(straightLegs.indices, id: \.self) { idx in
                            VStack(spacing: 8) {
                                HStack {
                                    Picker("起点", selection: $straightLegs[idx].from) {
                                        ForEach(places) { p in Text(p.name).tag(p.id) }
                                    }
                                    .labelsHidden()
                                    .lineLimit(1)
                                    .frame(maxWidth: .infinity, alignment: .leading)
                                    Image(systemName: "arrow.right")
                                        .font(.caption)
                                        .foregroundStyle(OTTheme.inkTertiary)
                                    Picker("终点", selection: $straightLegs[idx].to) {
                                        ForEach(places) { p in Text(p.name).tag(p.id) }
                                    }
                                    .labelsHidden()
                                    .lineLimit(1)
                                    .frame(maxWidth: .infinity, alignment: .trailing)
                                }
                                HStack {
                                    Picker("方式", selection: $straightLegs[idx].mode) {
                                        Text("飞机").tag(RouteMode.plane)
                                        Text("铁路").tag(RouteMode.train)
                                        Text("轮渡").tag(RouteMode.ferry)
                                    }
                                    .pickerStyle(.segmented)

                                    Button(role: .destructive) {
                                        straightLegs.remove(at: idx)
                                    } label: {
                                        Image(systemName: "minus.circle.fill")
                                            .foregroundStyle(OTTheme.danger)
                                    }
                                    .buttonStyle(.plain)
                                }
                            }
                            .padding(.vertical, 2)
                        }

                        Button {
                            straightLegs.append(StraightLeg(from: places[0].id, to: places[1].id, mode: .plane))
                        } label: {
                            Label("添加特殊交通段（飞机/铁路/轮渡）", systemImage: "plus.circle")
                        }
                    } header: {
                        Text("特殊交通段")
                    }
                    .otFormSurfaceRow()
                }
            }
            .otEditorialForm()
            .navigationTitle(editingTrip == nil ? String(localized: "创建新旅程") : String(localized: "编辑旅程"))
            .navigationBarTitleDisplayMode(.inline)
            .interactiveDismissDisabled(isSaving)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("取消") { dismiss() }
                        .disabled(isSaving)
                }
                ToolbarItem(placement: .confirmationAction) {
                    Button(isSaving ? String(localized: "保存中…") : String(localized: "保存")) {
                        Task { await save() }
                    }
                    .fontWeight(.semibold)
                    .disabled(isSaving || title.trimmingCharacters(in: .whitespaces).isEmpty)
                }
            }
            .onAppear {
                if let t = editingTrip {
                    title = t.title
                    startDate = GeoMath.parseDateKey(t.startDate) ?? Date()
                    endDate = GeoMath.parseDateKey(t.endDate) ?? startDate
                    descriptionText = t.description
                    colorHex = OTTheme.tripColorHex(for: t, allYears: appState.availableYears)
                    straightLegs = t.straightLegs
                }
            }
        }
    }

    private func save() async {
        guard let slug = appState.activeSpaceSlug else { return }
        let trimmedTitle = title.trimmingCharacters(in: .whitespacesAndNewlines)
        guard !trimmedTitle.isEmpty else { return }

        let sKey = GeoMath.dateKey(from: startDate)
        let eKey = GeoMath.dateKey(from: endDate)
        guard eKey >= sKey else {
            errorMessage = String(localized: "结束日期不能早于开始日期")
            return
        }

        isSaving = true
        errorMessage = nil
        defer { isSaving = false }

        do {
            if let existing = editingTrip {
                let patch = UpdateTripRequest(
                    title: .value(trimmedTitle),
                    startDate: .value(sKey),
                    endDate: .value(eKey),
                    description: .value(descriptionText.trimmingCharacters(in: .whitespacesAndNewlines)),
                    color: .value(colorHex),
                    straightLegs: .value(straightLegs)
                )
                _ = try await appState.api.updateTrip(slug: slug, tripId: existing.id, payload: patch)
            } else {
                let payload = CreateTripRequest(
                    title: trimmedTitle,
                    startDate: sKey,
                    endDate: eKey,
                    description: descriptionText.trimmingCharacters(in: .whitespacesAndNewlines),
                    color: colorHex,
                    straightLegs: straightLegs,
                    waypoints: []
                )
                _ = try await appState.api.createTrip(slug: slug, payload: payload)
            }
            await appState.refreshSnapshot(slug: slug)
            appState.showToast(editingTrip == nil ? String(localized: "旅程已创建") : String(localized: "旅程已更新"))
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
