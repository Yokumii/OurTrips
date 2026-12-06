import SwiftUI

struct AppUpdateSettingsView: View {
    @Environment(AppState.self) private var appState
    @State private var presentedRelease: AppRelease?
    @State private var didCheck = false
    @State private var checkTask: Task<Void, Never>?

    var body: some View {
        @Bindable var updates = appState.updates

        Form {
            Section {
                LabeledContent("当前版本", value: "\(updates.installedVersion) (\(updates.installedBuild))")
                Toggle("启动时检查更新", isOn: $updates.automaticChecksEnabled)
                    .accessibilityIdentifier("appUpdates.automaticToggle")
                Button {
                    checkTask?.cancel()
                    checkTask = Task {
                        didCheck = true
                        await updates.check(origin: appState.serverOrigin)
                        guard !Task.isCancelled else { return }
                        presentedRelease = updates.availableRelease
                    }
                } label: {
                    HStack {
                        Text(updates.isChecking ? String(localized: "正在检查…") : String(localized: "检查更新"))
                        Spacer()
                        if updates.isChecking { ProgressView() }
                    }
                }
                .disabled(updates.isChecking)
                .accessibilityIdentifier("appUpdates.checkButton")
                if let date = updates.lastCheckedAt {
                    LabeledContent("上次检查") {
                        Text(date, format: .dateTime.year().month().day().hour().minute())
                            .foregroundStyle(OTTheme.inkSecondary)
                    }
                }
            } header: {
                Text("应用版本")
            } footer: {
                Text("成功检查后 24 小时内不再自动检查。更新需下载安装包并重新签名安装。")
            }
            .otFormSurfaceRow()

            if let error = updates.lastError {
                Section {
                    Text(error)
                        .font(.footnote)
                        .foregroundStyle(OTTheme.danger)
                        .accessibilityIdentifier("appUpdates.error")
                }
                .otFormSurfaceRow()
            } else if let release = updates.availableRelease {
                Section {
                    Button {
                        presentedRelease = release
                    } label: {
                        LabeledContent("发现新版本") {
                            Text(release.tagName)
                                .font(.subheadline.monospaced())
                                .foregroundStyle(OTTheme.accent)
                        }
                    }
                    .accessibilityIdentifier("appUpdates.availableButton")
                }
                .otFormSurfaceRow()
            } else if didCheck && !updates.isChecking {
                Section {
                    Text("当前已是最新版本")
                        .foregroundStyle(OTTheme.good)
                }
                .otFormSurfaceRow()
            }
        }
        .otEditorialForm()
        .navigationTitle("应用更新")
        .navigationBarTitleDisplayMode(.inline)
        .onDisappear {
            checkTask?.cancel()
        }
        .sheet(item: $presentedRelease) { release in
            AppUpdateSheet(release: release)
        }
    }
}

struct AppUpdateSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss
    @Environment(\.openURL) private var openURL
    @State private var openFailed = false

    let release: AppRelease

    var body: some View {
        let notes = release.body?.trimmingCharacters(in: .whitespacesAndNewlines) ?? ""

        NavigationStack {
            ScrollView {
                VStack(alignment: .leading, spacing: 20) {
                    VStack(alignment: .leading, spacing: 8) {
                        Label("发现新版本", systemImage: "arrow.down.app")
                            .font(.title2.weight(.semibold))
                        Text(release.tagName)
                            .font(.headline.monospaced())
                        if let date = release.publishedDate {
                            Text(date, format: .dateTime.year().month().day())
                                .font(.footnote)
                                .foregroundStyle(OTTheme.inkSecondary)
                        }
                    }

                    VStack(alignment: .leading, spacing: 10) {
                        Text("更新说明").font(.headline)
                        if notes.isEmpty {
                            Text("此版本未提供更新说明")
                                .font(.subheadline)
                                .foregroundStyle(OTTheme.inkSecondary)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        } else {
                            ReleaseNotesMarkdownView(markdown: notes)
                                .frame(maxWidth: .infinity, alignment: .leading)
                        }
                    }
                    .otCard(padding: 16, cornerRadius: 16)

                    Text("下载后需要使用自己的证书重新签名安装。")
                        .font(.footnote)
                        .foregroundStyle(OTTheme.inkSecondary)

                    if openFailed {
                        Text("无法打开下载页面，请稍后重试")
                            .font(.footnote)
                            .foregroundStyle(OTTheme.danger)
                    }

                    Button("前往下载") {
                        openURL(release.htmlURL) { accepted in
                            if accepted {
                                appState.updates.pendingAutomaticRelease = nil
                                dismiss()
                            } else {
                                openFailed = true
                            }
                        }
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(14), height: 48, fullWidth: true))
                    .accessibilityIdentifier("appUpdates.downloadButton")

                    Button("跳过此版本") {
                        appState.updates.skip(release)
                        dismiss()
                    }
                    .frame(maxWidth: .infinity)
                    .foregroundStyle(OTTheme.inkSecondary)
                }
                .foregroundStyle(OTTheme.ink)
                .padding(24)
            }
            .background(OTTheme.background.ignoresSafeArea())
            .navigationTitle("应用更新")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("稍后") { dismiss() }
                }
            }
        }
        .presentationDetents([.medium, .large])
        .presentationDragIndicator(.visible)
        .presentationCornerRadius(28)
    }
}

private struct ReleaseNotesMarkdownView: View {
    private enum LineKind {
        case heading(String)
        case bullet(String)
        case text(String)
        case spacer
    }

    let markdown: String

    private var lines: [LineKind] {
        let rawLines = markdown.replacingOccurrences(of: "\r\n", with: "\n")
            .split(separator: "\n", omittingEmptySubsequences: false)
            .map(String.init)
        var result: [LineKind] = []
        for raw in rawLines {
            let trimmed = raw.trimmingCharacters(in: .whitespaces)
            if trimmed.isEmpty {
                if let last = result.last, case .spacer = last { continue }
                if !result.isEmpty { result.append(.spacer) }
                continue
            }
            if let heading = parseHeading(trimmed) {
                result.append(.heading(heading))
            } else if trimmed.hasPrefix("- ") || trimmed.hasPrefix("* ") {
                result.append(.bullet(String(trimmed.dropFirst(2))))
            } else {
                result.append(.text(trimmed))
            }
        }
        if let last = result.last, case .spacer = last {
            result.removeLast()
        }
        return result
    }

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            ForEach(Array(lines.enumerated()), id: \.offset) { index, line in
                switch line {
                case .heading(let content):
                    inlineMarkdownText(content)
                        .font(.subheadline.weight(.semibold))
                        .padding(.top, index == 0 ? 0 : 4)
                case .bullet(let content):
                    HStack(alignment: .firstTextBaseline, spacing: 6) {
                        Text(verbatim: "•")
                            .foregroundStyle(OTTheme.inkSecondary)
                        inlineMarkdownText(content)
                    }
                    .font(.subheadline)
                case .text(let content):
                    inlineMarkdownText(content)
                        .font(.subheadline)
                case .spacer:
                    Color.clear.frame(height: 4)
                }
            }
        }
        .textSelection(.enabled)
    }

    private func parseHeading(_ line: String) -> String? {
        let hashes = line.prefix(while: { $0 == "#" })
        guard (1...6).contains(hashes.count) else { return nil }
        let rest = line.dropFirst(hashes.count)
        guard rest.first == " " else { return nil }
        let title = rest.trimmingCharacters(in: .whitespaces)
        return title.isEmpty ? nil : title
    }

    private func inlineMarkdownText(_ source: String) -> Text {
        let options = AttributedString.MarkdownParsingOptions(
            interpretedSyntax: .inlineOnlyPreservingWhitespace
        )
        if let attributed = try? AttributedString(markdown: source, options: options) {
            return Text(attributed)
        }
        return Text(source)
    }
}
