import SwiftUI
import UIKit

/// Space management, Mapbox Token configuration, Organization member/invite admin,
/// creating/joining organizations, and logout.
struct SpaceSettingsSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    var initialTab: SpaceSettingsTab = .general

    @State private var selectedTab: SpaceSettingsTab = .general

    // Current space general editing
    @State private var spaceName = ""
    @State private var spaceDesc = ""
    @State private var mapboxToken = ""
    @State private var savingGeneral = false

    // Invites
    @State private var invites: [SpaceInviteDTO] = []
    @State private var loadingInvites = false
    @State private var newInviteRole = "member"
    @State private var newInviteMaxUses = ""
    @State private var newInviteDays = "7"

    // Create new organization
    @State private var newOrgName = ""
    @State private var newOrgDesc = ""
    @State private var creatingOrg = false

    // Join existing organization via invite code
    @State private var joinCode = ""
    @State private var joiningOrg = false

    @State private var feedbackMessage: String? = nil
    @State private var errorMessage: String? = nil

    private var currentSpace: SpaceDTO? { appState.currentSpace }
    private var isAdmin: Bool { currentSpace?.isAdmin ?? false }
    private var isOrganization: Bool { currentSpace?.isOrganization ?? false }

    var body: some View {
        NavigationStack {
            VStack(spacing: 0) {
                Picker("设置分类", selection: $selectedTab) {
                    ForEach(SpaceSettingsTab.allCases) { tab in
                        Text(tab.label).tag(tab)
                    }
                }
                .pickerStyle(.segmented)
                .padding(.horizontal, 16)
                .padding(.top, 8)
                .padding(.bottom, 6)

                Form {
                    if let errorMessage {
                        Section {
                            Text(errorMessage).font(.footnote).foregroundStyle(OTTheme.danger)
                        }
                        .otFormSurfaceRow()
                    }
                    if let feedbackMessage {
                        Section {
                            Text(feedbackMessage).font(.footnote).foregroundStyle(OTTheme.good)
                        }
                        .otFormSurfaceRow()
                    }

                    switch selectedTab {
                    case .general:
                        generalTabContent
                    case .members:
                        membersTabContent
                    case .orgs:
                        orgsAndAccountTabContent
                    }
                }
                .otEditorialForm()
            }
            .background(OTTheme.background.ignoresSafeArea())
            .navigationTitle("空间与设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
            .task {
                selectedTab = initialTab
                loadInitial()
                if isOrganization && isAdmin, let slug = currentSpace?.slug {
                    await fetchInvites(slug: slug)
                }
            }
        }
    }

    @ViewBuilder
    private var generalTabContent: some View {
        if let space = currentSpace {
            Section("当前空间：\(space.name)") {
                if isAdmin {
                    TextField("空间名称", text: $spaceName)
                    TextField("空间简介", text: $spaceDesc)
                    VStack(alignment: .leading, spacing: 4) {
                        Text("Mapbox Public Token（pk.xxx，可选）")
                            .font(.caption)
                            .foregroundStyle(OTTheme.inkSecondary)
                        TextField("留空则使用全站默认或矢量预览模式", text: $mapboxToken)
                            .font(.footnote.monospaced())
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                    }
                    Button {
                        Task { await saveSpaceSettings(slug: space.slug) }
                    } label: {
                        Text(savingGeneral ? String(localized: "保存中…") : String(localized: "保存空间设置"))
                            .font(.subheadline.weight(.semibold))
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(12), height: 42, fullWidth: true))
                    .disabled(savingGeneral || spaceName.trimmingCharacters(in: .whitespaces).isEmpty)
                    .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
                } else {
                    LabeledContent(
                        "空间类型", value: space.isOrganization ? String(localized: "组织空间") : String(localized: "个人空间"))
                    LabeledContent("你的角色", value: space.role.displayName)
                    if !space.description.isEmpty {
                        Text(space.description)
                            .font(.footnote)
                            .foregroundStyle(OTTheme.inkSecondary)
                    }
                }
            }
            .otFormSurfaceRow()

            Section("演示数据") {
                Button {
                    Task {
                        await appState.seedDemo()
                        dismiss()
                    }
                } label: {
                    Label(
                        appState.isSeedingDemo ? String(localized: "正在导入演示旅程…") : String(localized: "一键导入演示旅程"),
                        systemImage: "sparkles")
                }
                .disabled(appState.isSeedingDemo)
            }
            .otFormSurfaceRow()
        }
    }

    @ViewBuilder
    private var membersTabContent: some View {
        if let members = appState.snapshot?.members, !members.isEmpty {
            Section("空间成员（\(members.count)）") {
                ForEach(members) { mem in
                    HStack(spacing: 10) {
                        AuthorAvatarView(name: mem.name, hexColor: mem.avatarColor, email: mem.email, size: 30)
                        VStack(alignment: .leading, spacing: 2) {
                            HStack(spacing: 6) {
                                Text(mem.name)
                                    .font(.subheadline.weight(.medium))
                                    .foregroundStyle(OTTheme.ink)
                                    .lineLimit(1)
                                    .truncationMode(.tail)
                                Text(mem.role.displayName)
                                    .font(.caption2)
                                    .foregroundStyle(OTTheme.inkSecondary)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                    .padding(.horizontal, 6)
                                    .padding(.vertical, 1)
                                    .background(OTTheme.inlineFill, in: Capsule())
                            }
                            Text(mem.email)
                                .font(.caption2)
                                .foregroundStyle(OTTheme.inkTertiary)
                                .lineLimit(1)
                                .truncationMode(.middle)
                        }
                        Spacer(minLength: 6)
                        if isAdmin && mem.role != .owner && mem.userId != appState.user?.id {
                            Button("移除", role: .destructive) {
                                Task { await removeMember(userId: mem.userId) }
                            }
                            .font(.caption)
                            .lineLimit(1)
                            .fixedSize(horizontal: true, vertical: false)
                        }
                    }
                }
            }
            .otFormSurfaceRow()
        }

        if !isOrganization {
            Section {
                VStack(alignment: .leading, spacing: 8) {
                    Text("当前是个人私有空间，仅自己可见。如需多人共同上传与编辑旅行记录，可新建组织并生成邀请链接。")
                        .font(.footnote)
                        .foregroundStyle(OTTheme.inkSecondary)
                    Button {
                        withAnimation(.easeInOut(duration: 0.2)) {
                            selectedTab = .orgs
                        }
                    } label: {
                        Label("去新建组织空间", systemImage: "plus.circle")
                            .font(.caption.weight(.semibold))
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 14))
                }
                .padding(.vertical, 4)
            }
            .otFormSurfaceRow()
        } else if isAdmin, let slug = currentSpace?.slug {
            Section("组织邀请码") {
                HStack {
                    Picker("角色", selection: $newInviteRole) {
                        Text("普通成员").tag("member")
                        Text("管理员").tag("admin")
                    }
                    .pickerStyle(.segmented)
                }
                HStack {
                    TextField("有效天数（默认 7）", text: $newInviteDays)
                        .keyboardType(.numberPad)
                    Divider()
                    TextField("次数上限（可空）", text: $newInviteMaxUses)
                        .keyboardType(.numberPad)
                }
                Button {
                    Task { await createInvite(slug: slug) }
                } label: {
                    Label("生成新邀请码", systemImage: "link.badge.plus")
                }

                if loadingInvites {
                    ProgressView()
                } else {
                    ForEach(invites) { inv in
                        HStack {
                            VStack(alignment: .leading, spacing: 3) {
                                Text(inv.code)
                                    .font(.subheadline.monospaced().weight(.bold))
                                    .lineLimit(1)
                                let limitSuffix = inv.maxUses.map { "/\($0)" } ?? ""
                                Text("\(inv.role.displayName) · 已用 \(inv.usedCount)\(limitSuffix) 次")
                                    .font(.caption2.monospaced())
                                    .foregroundStyle(OTTheme.inkSecondary)
                                    .lineLimit(1)
                            }
                            Spacer()
                            if let inviteURL = URL(string: "\(appState.serverOrigin)/invite/\(inv.code)") {
                                ShareLink(
                                    item: inviteURL,
                                    subject: Text("邀请你加入 OurTrips 空间「\(currentSpace?.name ?? "OurTrips")」"),
                                    message: Text(
                                        "点击链接加入「\(currentSpace?.name ?? "OurTrips")」，或在 OurTrips 中输入邀请码 \(inv.code)")
                                ) {
                                    Image(systemName: "square.and.arrow.up")
                                }
                                .buttonStyle(.borderless)
                                .accessibilityLabel("分享邀请链接")
                            }

                            Button {
                                UIPasteboard.general.string = "\(appState.serverOrigin)/invite/\(inv.code)"
                                feedbackMessage = String(localized: "已复制邀请链接（邀请码：\(inv.code)）")
                            } label: {
                                Image(systemName: "doc.on.doc")
                            }
                            .buttonStyle(.borderless)
                            .accessibilityLabel("复制邀请链接")

                            Button(role: .destructive) {
                                Task { await revokeInvite(slug: slug, inviteId: inv.id) }
                            } label: {
                                Image(systemName: "trash")
                            }
                            .buttonStyle(.borderless)
                        }
                    }
                }
            }
            .otFormSurfaceRow()
        }
    }

    @ViewBuilder
    private var orgsAndAccountTabContent: some View {
        Section("新建组织空间（家庭 / 情侣 / 好友）") {
            TextField("组织名称", text: $newOrgName)
            TextField("组织简介（可选）", text: $newOrgDesc)
            Button {
                Task { await createOrganization() }
            } label: {
                Text(creatingOrg ? String(localized: "创建中…") : String(localized: "创建组织空间"))
                    .font(.subheadline.weight(.semibold))
            }
            .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(12), height: 42, fullWidth: true))
            .disabled(creatingOrg || newOrgName.trimmingCharacters(in: .whitespaces).isEmpty)
            .listRowInsets(EdgeInsets(top: 8, leading: 16, bottom: 8, trailing: 16))
        }
        .otFormSurfaceRow()

        Section("通过邀请码加入组织") {
            HStack {
                TextField("输入邀请码或粘贴邀请链接", text: $joinCode)
                    .font(.body.monospaced())
                    .textInputAutocapitalization(.characters)
                    .autocorrectionDisabled()
                    .onChange(of: joinCode) { _, newVal in
                        let extracted = DeepLinkRouter.extractInviteCode(from: newVal, origin: appState.serverOrigin)
                        if extracted != newVal {
                            joinCode = extracted
                        }
                    }
                Button(joiningOrg ? String(localized: "加入中…") : String(localized: "加入")) {
                    Task { await joinByCode() }
                }
                .lineLimit(1)
                .fixedSize(horizontal: true, vertical: false)
                .disabled(joiningOrg || joinCode.trimmingCharacters(in: .whitespaces).isEmpty)
            }
        }
        .otFormSurfaceRow()

        Section("账号") {
            if let user = appState.user {
                LabeledContent("当前账号", value: "\(user.name) (\(user.email))")
            }
            Button("退出登录", role: .destructive) {
                Task {
                    await appState.logout()
                    dismiss()
                }
            }
        }
        .otFormSurfaceRow()

        Section("应用") {
            NavigationLink {
                AppUpdateSettingsView()
            } label: {
                Label("应用更新", systemImage: "arrow.down.app")
            }
            .accessibilityIdentifier("appUpdates.settingsLink")
        }
        .otFormSurfaceRow()
    }

    private func loadInitial() {
        if let s = currentSpace {
            spaceName = s.name
            spaceDesc = s.description
            mapboxToken = s.mapboxToken ?? ""
        }
    }

    private func saveSpaceSettings(slug: String) async {
        savingGeneral = true
        errorMessage = nil
        feedbackMessage = nil
        defer { savingGeneral = false }

        let cleanedToken = mapboxToken.trimmingCharacters(in: .whitespacesAndNewlines)
        let patch = UpdateSpaceRequest(
            name: .value(spaceName.trimmingCharacters(in: .whitespacesAndNewlines)),
            description: .value(spaceDesc.trimmingCharacters(in: .whitespacesAndNewlines)),
            mapboxToken: cleanedToken.isEmpty ? .null : .value(cleanedToken)
        )
        do {
            let res = try await appState.api.updateSpace(slug: slug, payload: patch)
            appState.spaces = res.spaces
            await appState.refreshSnapshot(slug: slug)
            feedbackMessage = String(localized: "空间设置已保存")
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func fetchInvites(slug: String) async {
        loadingInvites = true
        defer { loadingInvites = false }
        if let res = try? await appState.api.listInvites(slug: slug) {
            invites = res.invites
        }
    }

    private func createInvite(slug: String) async {
        errorMessage = nil
        feedbackMessage = nil
        let maxUses = Int(newInviteMaxUses.trimmingCharacters(in: .whitespaces))
        let days = Int(newInviteDays.trimmingCharacters(in: .whitespaces))
        do {
            let res = try await appState.api.createInvite(
                slug: slug,
                role: newInviteRole,
                maxUses: (maxUses != nil && maxUses! > 0) ? maxUses : nil,
                expiresInDays: (days != nil && days! > 0) ? days : nil
            )
            invites.insert(res.invite, at: 0)
            feedbackMessage = String(localized: "已生成邀请码：\(res.invite.code)")
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func revokeInvite(slug: String, inviteId: String) async {
        do {
            _ = try await appState.api.deleteInvite(slug: slug, inviteId: inviteId)
            invites.removeAll { $0.id == inviteId }
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func removeMember(userId: String) async {
        guard let slug = currentSpace?.slug else { return }
        do {
            _ = try await appState.api.removeMember(slug: slug, userId: userId)
            await appState.refreshSnapshot(slug: slug)
            feedbackMessage = String(localized: "已移除成员")
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func createOrganization() async {
        creatingOrg = true
        errorMessage = nil
        defer { creatingOrg = false }
        do {
            let res = try await appState.api.createSpace(
                name: newOrgName.trimmingCharacters(in: .whitespacesAndNewlines),
                description: newOrgDesc.trimmingCharacters(in: .whitespacesAndNewlines)
            )
            appState.spaces = res.spaces
            await appState.selectSpace(slug: res.space.slug)
            appState.showToast(String(localized: "已创建组织空间「\(res.space.name)」"))
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func joinByCode() async {
        joiningOrg = true
        errorMessage = nil
        defer { joiningOrg = false }
        do {
            let res = try await appState.api.acceptInvite(code: joinCode)
            appState.spaces = res.spaces
            await appState.selectSpace(slug: res.spaceSlug)
            appState.showToast(String(localized: "已加入组织空间"))
            dismiss()
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
