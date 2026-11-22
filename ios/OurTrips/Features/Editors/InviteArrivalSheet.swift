import SwiftUI

/// Native editorial confirmation sheet shown when a logged-in user opens an invite link
/// (`https://<host>/invite/<CODE>` or `ourtrips://invite/<CODE>`).
struct InviteArrivalSheet: View {
    @Environment(AppState.self) private var appState
    @Environment(\.dismiss) private var dismiss

    let invite: PendingInviteLink

    @State private var preview: InvitePreviewDTO?
    @State private var isLoading = true
    @State private var isAccepting = false
    @State private var isSwitchingOrigin = false
    @State private var errorMessage: String?

    private var hasOriginMismatch: Bool {
        guard let source = invite.sourceOrigin, !source.isEmpty else { return false }
        return source.lowercased() != appState.serverOrigin.lowercased()
    }

    private var existingSpace: SpaceDTO? {
        guard let slug = preview?.spaceSlug else { return nil }
        return appState.spaces.first(where: { $0.slug == slug })
    }

    var body: some View {
        NavigationStack {
            ZStack {
                OTTheme.background.ignoresSafeArea()

                RadialGradient(
                    colors: [Color(hex: 0x3B82F6, alpha: 0.08), .clear],
                    center: .topLeading,
                    startRadius: 10,
                    endRadius: 280
                )
                .ignoresSafeArea()

                RadialGradient(
                    colors: [Color(hex: 0x10B981, alpha: 0.07), .clear],
                    center: .bottomTrailing,
                    startRadius: 10,
                    endRadius: 280
                )
                .ignoresSafeArea()

                ScrollView {
                    VStack(spacing: 18) {
                        // Editorial Invite Header
                        VStack(spacing: 10) {
                            ZStack {
                                Circle()
                                    .fill(OTTheme.inlineFill)
                                    .frame(width: 64, height: 64)
                                    .overlay(Circle().strokeBorder(OTTheme.border, lineWidth: 1))
                                BrandIconView(size: 38, style: .badge, animated: true)
                                    .shadow(color: .black.opacity(0.14), radius: 8, y: 3)
                            }

                            Text("组织空间邀请")
                                .font(.caption.weight(.semibold))
                                .tracking(0.8)
                                .foregroundStyle(OTTheme.accent)
                                .padding(.horizontal, 10)
                                .padding(.vertical, 4)
                                .background(OTTheme.accent.opacity(0.11), in: Capsule())

                            Text(invite.code)
                                .font(.caption.monospaced().weight(.semibold))
                                .foregroundStyle(OTTheme.inkTertiary)
                                .accessibilityIdentifier("inviteSheet.codeLabel")
                        }
                        .padding(.top, 8)

                        // Optional cross-origin server switcher banner
                        if hasOriginMismatch, let sourceOrigin = invite.sourceOrigin {
                            VStack(alignment: .leading, spacing: 8) {
                                Label("邀请链接来自另一台服务器", systemImage: "server.rack")
                                    .font(.caption.weight(.semibold))
                                    .foregroundStyle(OTTheme.warn)
                                Text("链接地址：\(sourceOrigin)\n当前服务器：\(appState.serverOrigin)")
                                    .font(.caption2.monospaced())
                                    .foregroundStyle(OTTheme.inkSecondary)
                                Button {
                                    Task {
                                        isSwitchingOrigin = true
                                        await appState.switchServerOriginForInvite(sourceOrigin, invite: invite)
                                        isSwitchingOrigin = false
                                        dismiss()
                                    }
                                } label: {
                                    HStack(spacing: 6) {
                                        if isSwitchingOrigin {
                                            ProgressView().controlSize(.mini)
                                        } else {
                                            Image(systemName: "arrow.triangle.2.circlepath")
                                        }
                                        Text("切换服务器并处理邀请")
                                    }
                                    .font(.caption.weight(.semibold))
                                }
                                .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 32, horizontalPadding: 12))
                                .disabled(isSwitchingOrigin)
                            }
                            .frame(maxWidth: .infinity, alignment: .leading)
                            .padding(14)
                            .background(OTTheme.warn.opacity(0.08), in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                            .overlay(
                                RoundedRectangle(cornerRadius: 16, style: .continuous)
                                    .strokeBorder(OTTheme.warn.opacity(0.28), lineWidth: 1)
                            )
                        }

                        // Main state card
                        if isLoading {
                            VStack(spacing: 12) {
                                ProgressView()
                                    .controlSize(.regular)
                                Text("正在校验邀请链接…")
                                    .font(.footnote)
                                    .foregroundStyle(OTTheme.inkSecondary)
                            }
                            .frame(maxWidth: .infinity)
                            .padding(.vertical, 32)
                            .otCard(padding: 18, cornerRadius: 20)
                        } else if let preview {
                            validInviteCard(preview)
                        } else {
                            invalidInviteCard
                        }
                    }
                    .padding(.horizontal, 20)
                    .padding(.bottom, 24)
                }
            }
            .navigationTitle("受邀加入空间")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("关闭") {
                        dismiss()
                    }
                    .accessibilityIdentifier("inviteSheet.dismissButton")
                }
            }
            .task(id: invite.id) {
                await loadPreview()
            }
        }
        .accessibilityElement(children: .contain)
        .accessibilityIdentifier("inviteSheet.container")
    }

    private func validInviteCard(_ preview: InvitePreviewDTO) -> some View {
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 6) {
                Text(preview.spaceName)
                    .font(.title2.weight(.bold))
                    .tracking(-0.4)
                    .foregroundStyle(OTTheme.ink)

                HStack(spacing: 8) {
                    Label(String(localized: "受邀身份：\(preview.role.displayName)"), systemImage: "person.badge.key")
                        .font(.caption.weight(.medium))
                        .foregroundStyle(OTTheme.inkSecondary)
                        .padding(.horizontal, 9)
                        .padding(.vertical, 4)
                        .background(OTTheme.inlineFill, in: Capsule())

                    if existingSpace != nil {
                        Label("已是成员", systemImage: "checkmark.circle.fill")
                            .font(.caption.weight(.semibold))
                            .foregroundStyle(OTTheme.good)
                            .padding(.horizontal, 9)
                            .padding(.vertical, 4)
                            .background(OTTheme.good.opacity(0.12), in: Capsule())
                    }
                }
            }

            Text(preview.spaceDescription.isEmpty
                 ? String(localized: "加入后可与成员共享旅行地图、足迹记录、旅程回放与账单统计。")
                 : preview.spaceDescription)
                .font(.footnote)
                .foregroundStyle(OTTheme.inkSecondary)
                .lineSpacing(3)
                .frame(maxWidth: .infinity, alignment: .leading)
                .padding(12)
                .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 12, style: .continuous))

            if let errorMessage {
                HStack(spacing: 8) {
                    Image(systemName: "exclamationmark.circle.fill")
                    Text(errorMessage)
                        .font(.caption)
                    Spacer()
                }
                .foregroundStyle(OTTheme.danger)
                .padding(10)
                .background(OTTheme.danger.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
            }

            VStack(spacing: 8) {
                if let existingSpace {
                    Button {
                        Task {
                            await appState.selectSpace(slug: existingSpace.slug)
                            appState.selectedTab = .map
                            appState.showToast(String(localized: "已切换至「\(existingSpace.name)」"))
                            dismiss()
                        }
                    } label: {
                        Label("直接进入空间", systemImage: "arrow.right.circle.fill")
                            .font(.subheadline.weight(.semibold))
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(14), height: 46, fullWidth: true))
                    .accessibilityIdentifier("inviteSheet.acceptButton")
                } else {
                    Button {
                        Task { await acceptInvite(spaceName: preview.spaceName) }
                    } label: {
                        HStack(spacing: 8) {
                            if isAccepting {
                                ProgressView()
                                    .controlSize(.small)
                                    .tint(OTTheme.background)
                            } else {
                                Image(systemName: "person.2.badge.plus")
                                    .font(.subheadline.weight(.semibold))
                            }
                            Text(isAccepting ? String(localized: "正在加入…") : String(localized: "接受邀请并进入空间"))
                                .font(.subheadline.weight(.semibold))
                        }
                    }
                    .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(14), height: 46, fullWidth: true))
                    .disabled(isAccepting)
                    .accessibilityIdentifier("inviteSheet.acceptButton")
                }

                Button("暂不加入") {
                    dismiss()
                }
                .font(.footnote.weight(.medium))
                .foregroundStyle(OTTheme.inkSecondary)
                .padding(.top, 2)
            }
            .padding(.top, 4)
        }
        .otCard(padding: 18, cornerRadius: 22)
    }

    private var invalidInviteCard: some View {
        VStack(spacing: 12) {
            Image(systemName: "exclamationmark.triangle")
                .font(.system(size: 30, weight: .medium))
                .foregroundStyle(OTTheme.warn)

            Text("无法使用此邀请链接")
                .font(.headline)
                .foregroundStyle(OTTheme.ink)

            Text(errorMessage ?? String(localized: "邀请码无效、已过期或已达到使用上限。"))
                .font(.footnote)
                .foregroundStyle(OTTheme.inkSecondary)
                .multilineTextAlignment(.center)
                .lineSpacing(3)

            Button("知道了") {
                dismiss()
            }
            .font(.subheadline.weight(.semibold))
            .buttonStyle(OTSecondaryButtonStyle(shape: .capsule, height: 40, horizontalPadding: 28))
            .padding(.top, 4)
        }
        .frame(maxWidth: .infinity)
        .otCard(padding: 20, cornerRadius: 22)
    }

    private func loadPreview() async {
        isLoading = true
        errorMessage = nil
        preview = nil
        defer { isLoading = false }

        do {
            preview = try await appState.api.previewInvite(code: invite.code)
        } catch {
            errorMessage = error.localizedDescription
        }
    }

    private func acceptInvite(spaceName: String) async {
        isAccepting = true
        errorMessage = nil
        defer { isAccepting = false }

        do {
            let res = try await appState.api.acceptInvite(code: invite.code)
            appState.spaces = res.spaces
            await appState.selectSpace(slug: res.spaceSlug)
            appState.selectedTab = .map
            appState.showToast(String(localized: "已加入「\(spaceName)」"))
            dismiss()
        } catch let err as APIError {
            if err.isUnauthorized {
                await appState.handleUnauthorizedSession()
                dismiss()
            } else {
                errorMessage = err.localizedDescription
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}
