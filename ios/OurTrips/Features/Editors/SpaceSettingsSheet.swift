import SwiftUI
import UIKit

/// Space management, Mapbox Token configuration, Organization member/invite admin,
/// creating/joining organizations, server origin switching, and logout.
struct SpaceSettingsSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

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

    // Server origin
    @State private var originDraft = ""

    @State private var feedbackMessage: String? = nil
    @State private var errorMessage: String? = nil

    private var currentSpace: SpaceDTO? { appState.currentSpace }
    private var isAdmin: Bool { currentSpace?.isAdmin ?? false }
    private var isOrganization: Bool { currentSpace?.isOrganization ?? false }

    var body: some View {
        NavigationStack {
            Form {
                if let errorMessage {
                    Section {
                        Text(errorMessage).font(.footnote).foregroundStyle(OTTheme.danger)
                    }
                }
                if let feedbackMessage {
                    Section {
                        Text(feedbackMessage).font(.footnote).foregroundStyle(OTTheme.good)
                    }
                }

                // 1. Current Space General Settings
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
                            Button(savingGeneral ? String(localized: "保存中…") : String(localized: "保存空间设置")) {
                                Task { await saveSpaceSettings(slug: space.slug) }
                            }
                            .disabled(savingGeneral || spaceName.trimmingCharacters(in: .whitespaces).isEmpty)
                        } else {
                            LabeledContent("空间类型", value: space.isOrganization ? String(localized: "组织空间") : String(localized: "个人空间"))
                            LabeledContent("你的角色", value: space.role.displayName)
                            if !space.description.isEmpty {
                                Text(space.description)
                                    .font(.footnote)
                                    .foregroundStyle(OTTheme.inkSecondary)
                            }
                        }

                        Button {
                            Task {
                                await appState.seedDemo()
                                dismiss()
                            }
                        } label: {
                            Label(appState.isSeedingDemo ? String(localized: "正在导入演示旅程…") : String(localized: "一键导入演示旅程"), systemImage: "sparkles")
                        }
                        .disabled(appState.isSeedingDemo)
                    }
                }

                // 2. Members List
                if let members = appState.snapshot?.members, !members.isEmpty {
                    Section("空间成员（\(members.count)）") {
                        ForEach(members) { mem in
                            HStack(spacing: 10) {
                                AuthorAvatarView(name: mem.name, hexColor: mem.avatarColor, size: 30)
                                VStack(alignment: .leading, spacing: 2) {
                                    HStack(spacing: 6) {
                                        Text(mem.name)
                                            .font(.subheadline.weight(.medium))
                                        Text(mem.role.displayName)
                                            .font(.caption2)
                                            .foregroundStyle(OTTheme.inkSecondary)
                                            .padding(.horizontal, 6)
                                            .padding(.vertical, 1)
                                            .background(OTTheme.inlineFill, in: Capsule())
                                    }
                                    Text(mem.email)
                                        .font(.caption2)
                                        .foregroundStyle(OTTheme.inkTertiary)
                                }
                                Spacer()
                                if isAdmin && mem.role != .owner && mem.userId != appState.user?.id {
                                    Button("移除", role: .destructive) {
                                        Task { await removeMember(userId: mem.userId) }
                                    }
                                    .font(.caption)
                                }
                            }
                        }
                    }
                }

                // 3. Organization Invites (Admin only)
                if isOrganization && isAdmin, let slug = currentSpace?.slug {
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
                                        let limitSuffix = inv.maxUses.map { "/\($0)" } ?? ""
                                        Text("\(inv.role.displayName) · 已用 \(inv.usedCount)\(limitSuffix) 次")
                                            .font(.caption2.monospaced())
                                            .foregroundStyle(OTTheme.inkSecondary)
                                    }
                                    Spacer()
                                    Button {
                                        UIPasteboard.general.string = "\(appState.serverOrigin)/invite/\(inv.code)"
                                        feedbackMessage = String(localized: "已复制邀请链接（邀请码：\(inv.code)）")
                                    } label: {
                                        Image(systemName: "doc.on.doc")
                                    }
                                    .buttonStyle(.borderless)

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
                }

                // 4. Create New Organization Space
                Section("新建组织空间（家庭 / 情侣 / 好友）") {
                    TextField("组织名称", text: $newOrgName)
                    TextField("组织简介（可选）", text: $newOrgDesc)
                    Button(creatingOrg ? String(localized: "创建中…") : String(localized: "创建组织空间")) {
                        Task { await createOrganization() }
                    }
                    .disabled(creatingOrg || newOrgName.trimmingCharacters(in: .whitespaces).isEmpty)
                }

                // 5. Join Organization via Invite Code
                Section("通过邀请码加入组织") {
                    HStack {
                        TextField("输入 8 位邀请码", text: $joinCode)
                            .font(.body.monospaced())
                            .textInputAutocapitalization(.characters)
                            .autocorrectionDisabled()
                        Button(joiningOrg ? String(localized: "加入中…") : String(localized: "加入")) {
                            Task { await joinByCode() }
                        }
                        .disabled(joiningOrg || joinCode.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }

                // 6. Server & Account
                Section("服务器与账号") {
                    if let user = appState.user {
                        LabeledContent("当前账号", value: "\(user.name) (\(user.email))")
                    }
                    HStack {
                        TextField("服务器地址", text: $originDraft)
                            .font(.footnote.monospaced())
                            .keyboardType(.URL)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                        Button("切换") {
                            Task {
                                await appState.switchServerOrigin(originDraft)
                                dismiss()
                            }
                        }
                        .disabled(originDraft.trimmingCharacters(in: .whitespaces) == appState.serverOrigin)
                    }

                    Button("退出登录", role: .destructive) {
                        Task {
                            await appState.logout()
                            dismiss()
                        }
                    }
                }
            }
            .navigationTitle("空间与设置")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .confirmationAction) {
                    Button("完成") { dismiss() }
                }
            }
            .task {
                loadInitial()
                if isOrganization && isAdmin, let slug = currentSpace?.slug {
                    await fetchInvites(slug: slug)
                }
            }
        }
    }

    private func loadInitial() {
        if let s = currentSpace {
            spaceName = s.name
            spaceDesc = s.description
            mapboxToken = s.mapboxToken ?? ""
        }
        originDraft = appState.serverOrigin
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
