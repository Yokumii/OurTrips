import SwiftUI

/// Create Bill sheet for recording trip expenses and refunds.
struct BillEditorSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let defaultTripId: String?

    @State private var kind: BillKind = .expense
    @State private var category: String = BillCategories.builtIn[0]
    @State private var amountText = ""
    @State private var currency = "CNY"
    @State private var occurredAt = Date()
    @State private var tripId = ""
    @State private var note = ""

    @State private var isSaving = false
    @State private var errorMessage: String? = nil

    private let currencies = ["CNY", "USD", "JPY", "EUR", "HKD", "GBP", "KRW"]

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

                Section("金额与类型") {
                    Picker("收支类型", selection: $kind) {
                        Text("支出").tag(BillKind.expense)
                        Text("退款 / AA 返还").tag(BillKind.refund)
                    }
                    .pickerStyle(.segmented)

                    HStack {
                        Picker("币种", selection: $currency) {
                            ForEach(currencies, id: \.self) { c in
                                Text(c).tag(c)
                            }
                        }
                        .labelsHidden()
                        .frame(width: 82)

                        TextField("0.00", text: $amountText)
                            .keyboardType(.decimalPad)
                            .font(.title3.monospaced().weight(.semibold))
                            .accessibilityIdentifier("billEditor.amountField")
                    }
                }
                .otFormSurfaceRow()

                Section("分类与详情") {
                    Picker("分类", selection: $category) {
                        ForEach(BillCategories.builtIn, id: \.self) { cat in
                            Label(BillCategories.displayName(for: cat), systemImage: BillCategories.sfSymbol(for: cat)).tag(cat)
                        }
                    }

                    DatePicker("时间", selection: $occurredAt)

                    Picker("关联旅程", selection: $tripId) {
                        Text("按日期自动匹配").tag("")
                        ForEach(appState.snapshot?.trips ?? []) { t in
                            Text(t.title).tag(t.id)
                        }
                    }

                    TextField("备注（如：高铁二等座、民宿两晚）", text: $note)
                }
                .otFormSurfaceRow()
            }
            .otEditorialForm()
            .navigationTitle("记一笔花销")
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
                    .disabled(isSaving || amountText.trimmingCharacters(in: .whitespaces).isEmpty)
                    .accessibilityIdentifier("billEditor.saveButton")
                }
            }
            .onAppear {
                tripId = defaultTripId ?? ""
            }
        }
    }

    private func save() async {
        guard let slug = appState.activeSpaceSlug else { return }
        guard let amount = Double(amountText.trimmingCharacters(in: .whitespaces)), amount > 0 else {
            errorMessage = String(localized: "请输入大于 0 的有效金额")
            return
        }

        isSaving = true
        errorMessage = nil
        defer { isSaving = false }

        do {
            let payload = CreateBillRequest(
                tripId: tripId.isEmpty ? nil : tripId,
                momentId: nil,
                occurredAt: GeoMath.isoWithLocalOffset(from: occurredAt),
                kind: kind,
                amount: amount,
                currency: currency,
                category: category,
                note: note.trimmingCharacters(in: .whitespacesAndNewlines)
            )
            _ = try await appState.api.createBill(slug: slug, payload: payload)
            await appState.refreshSnapshot(slug: slug)
            appState.showToast(String(localized: "账单已保存"))
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
