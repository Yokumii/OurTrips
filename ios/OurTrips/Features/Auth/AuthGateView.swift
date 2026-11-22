import SwiftUI

struct AuthGateView: View {
    @Environment(AppState.self) private var appState

    enum Mode: String, CaseIterable {
        case login
        case register

        var label: String {
            switch self {
            case .login: String(localized: "登录")
            case .register: String(localized: "注册")
            }
        }
    }

    @State private var mode: Mode = .login
    @State private var email = ""
    @State private var name = ""
    @State private var password = ""
    @State private var inviteCode = ""
    @State private var showLoginInviteField = false
    @State private var invitePreview: InvitePreviewDTO?
    @State private var invitePreviewError: String?
    @State private var isCheckingInvite = false
    @State private var inviteCheckTask: Task<Void, Never>?
    @State private var appliedInviteId: UUID?

    @State private var isSubmitting = false
    @State private var errorMessage: String?

    var body: some View {
        ZStack {
            // Subtle warm atmospheric gradient echoing Web auth-shell
            OTTheme.background.ignoresSafeArea()
            RadialGradient(
                colors: [Color(hex: 0x3B82F6, alpha: 0.08), .clear],
                center: .topLeading,
                startRadius: 20,
                endRadius: 320
            ).ignoresSafeArea()
            RadialGradient(
                colors: [Color(hex: 0x10B981, alpha: 0.08), .clear],
                center: .bottomTrailing,
                startRadius: 20,
                endRadius: 320
            ).ignoresSafeArea()

            ScrollView {
                VStack(spacing: 20) {
                    Spacer(minLength: 28)

                    // Editorial Brand Header
                    VStack(spacing: 10) {
                        HStack(spacing: 10) {
                            BrandIconView(size: 40, style: .badge, animated: true)
                                .shadow(color: .black.opacity(0.14), radius: 8, y: 3)
                            Text("OurTrips")
                                .font(.title2.weight(.semibold))
                                .tracking(-0.4)
                                .foregroundStyle(OTTheme.ink)
                        }
                        Text("私密多人共享旅行地图。记录个人足迹，或与家人、朋友共建专属组织的旅程与回忆。")
                            .font(.subheadline)
                            .foregroundStyle(OTTheme.inkSecondary)
                            .multilineTextAlignment(.center)
                            .padding(.horizontal, 12)
                    }

                    // Mode Switcher
                    if appState.allowRegistration || !inviteCode.isEmpty {
                        Picker("模式", selection: $mode) {
                            ForEach(Mode.allCases, id: \.self) { m in
                                Text(m.label).tag(m)
                            }
                        }
                        .pickerStyle(.segmented)
                        .padding(.horizontal, 4)
                    }

                    // Invite Banner / First-Run Hint
                    if let invitePreview {
                        VStack(alignment: .leading, spacing: 6) {
                            HStack(alignment: .top, spacing: 8) {
                                Label("受邀加入「\(invitePreview.spaceName)」", systemImage: "person.2.fill")
                                    .font(.subheadline.weight(.semibold))
                                    .foregroundStyle(OTTheme.ink)
                                    .lineLimit(2)
                                Spacer(minLength: 4)
                                Text(invitePreview.role.displayName)
                                    .font(.caption2.weight(.semibold))
                                    .foregroundStyle(OTTheme.accent)
                                    .lineLimit(1)
                                    .fixedSize(horizontal: true, vertical: false)
                                    .padding(.horizontal, 7)
                                    .padding(.vertical, 2)
                                    .background(OTTheme.accent.opacity(0.12), in: Capsule())
                            }
                            Text(invitePreview.spaceDescription.isEmpty
                                 ? String(localized: "登录或注册后将自动加入该组织空间，共同查看与编辑旅程。")
                                 : invitePreview.spaceDescription)
                                .font(.caption)
                                .foregroundStyle(OTTheme.inkSecondary)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(OTTheme.border))
                        .accessibilityElement(children: .combine)
                        .accessibilityIdentifier("auth.inviteBanner")
                    } else if isCheckingInvite && appState.pendingInvite != nil {
                        HStack(spacing: 8) {
                            ProgressView().controlSize(.small)
                            Text("正在校验邀请链接…")
                                .font(.caption)
                                .foregroundStyle(OTTheme.inkSecondary)
                            Spacer()
                        }
                        .padding(12)
                        .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(OTTheme.border))
                    } else if let invitePreviewError, appState.pendingInvite != nil {
                        HStack(spacing: 8) {
                            Image(systemName: "exclamationmark.triangle.fill")
                                .foregroundStyle(OTTheme.warn)
                            Text(invitePreviewError)
                                .font(.caption)
                                .foregroundStyle(OTTheme.inkSecondary)
                            Spacer()
                            Button {
                                appState.clearPendingInvite()
                                inviteCode = ""
                                self.invitePreviewError = nil
                            } label: {
                                Image(systemName: "xmark.circle.fill")
                                    .foregroundStyle(OTTheme.inkTertiary)
                            }
                            .buttonStyle(.plain)
                        }
                        .padding(12)
                        .background(OTTheme.warn.opacity(0.08), in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(OTTheme.warn.opacity(0.28)))
                    } else if !appState.hasUsers {
                        VStack(alignment: .leading, spacing: 4) {
                            Text("首次初始化")
                                .font(.subheadline.weight(.semibold))
                                .foregroundStyle(OTTheme.ink)
                            Text("创建第一个账号后将自动生成你的个人旅行空间，随后可随时新建多人组织并邀请成员。")
                                .font(.caption)
                                .foregroundStyle(OTTheme.inkSecondary)
                        }
                        .frame(maxWidth: .infinity, alignment: .leading)
                        .padding(12)
                        .background(OTTheme.inlineFill, in: RoundedRectangle(cornerRadius: 14, style: .continuous))
                        .overlay(RoundedRectangle(cornerRadius: 14, style: .continuous).strokeBorder(OTTheme.border))
                    }

                    // Main Auth Card
                    VStack(spacing: 14) {
                        if let error = errorMessage ?? appState.errorBanner {
                            HStack(spacing: 8) {
                                Image(systemName: "exclamationmark.circle.fill")
                                Text(error)
                                    .font(.caption)
                                Spacer()
                            }
                            .foregroundStyle(OTTheme.danger)
                            .padding(10)
                            .background(OTTheme.danger.opacity(0.1), in: RoundedRectangle(cornerRadius: 10, style: .continuous))
                        }

                        if mode == .register {
                            LabeledField(title: String(localized: "昵称")) {
                                TextField("例如：阿明", text: $name)
                                    .textContentType(.nickname)
                                    .textInputAutocapitalization(.never)
                            }
                        }

                        LabeledField(title: String(localized: "邮箱")) {
                            TextField(text: $email, prompt: Text(verbatim: "you@example.com")) {
                                EmptyView()
                            }
                            .keyboardType(.emailAddress)
                            .textContentType(.emailAddress)
                            .textInputAutocapitalization(.never)
                            .autocorrectionDisabled()
                            .accessibilityIdentifier("auth.emailField")
                        }

                        LabeledField(title: String(localized: "密码")) {
                            SecureField(mode == .register ? String(localized: "至少 6 位密码") : String(localized: "输入密码"), text: $password)
                                .textContentType(mode == .register ? .newPassword : .password)
                                .accessibilityIdentifier("auth.passwordField")
                        }

                        if mode == .register || showLoginInviteField || !inviteCode.isEmpty {
                            LabeledField(title: mode == .register ? String(localized: "组织邀请码（可选）") : String(localized: "组织邀请码（登录后自动加入）")) {
                                HStack(spacing: 8) {
                                    TextField("例如：ABCD1234", text: $inviteCode)
                                        .font(.body.monospaced())
                                        .textInputAutocapitalization(.characters)
                                        .autocorrectionDisabled()
                                        .accessibilityIdentifier("auth.inviteCodeField")
                                        .onChange(of: inviteCode) { _, newVal in
                                            let extracted = DeepLinkRouter.extractInviteCode(from: newVal, origin: appState.serverOrigin)
                                            if extracted != newVal {
                                                inviteCode = extracted
                                                return
                                            }
                                            scheduleInvitePreview(code: extracted)
                                        }
                                    if mode == .login && inviteCode.isEmpty {
                                        Button {
                                            withAnimation(.easeOut(duration: 0.2)) {
                                                showLoginInviteField = false
                                            }
                                        } label: {
                                            Image(systemName: "xmark.circle.fill")
                                                .foregroundStyle(OTTheme.inkTertiary)
                                        }
                                        .buttonStyle(.plain)
                                    }
                                }
                            }
                            .transition(.opacity.combined(with: .move(edge: .top)))
                        } else {
                            HStack {
                                Button {
                                    withAnimation(.easeOut(duration: 0.2)) {
                                        showLoginInviteField = true
                                    }
                                } label: {
                                    Label("我有组织邀请码", systemImage: "ticket")
                                        .font(.caption.weight(.medium))
                                        .foregroundStyle(OTTheme.inkSecondary)
                                }
                                .buttonStyle(.plain)
                                Spacer()
                            }
                        }

                        Button {
                            Task { await submit() }
                        } label: {
                            HStack(spacing: 8) {
                                if isSubmitting {
                                    ProgressView()
                                        .controlSize(.small)
                                        .tint(OTTheme.background)
                                } else {
                                    Image(systemName: "lock.fill")
                                        .font(.caption.weight(.semibold))
                                }
                                Text(isSubmitting ? String(localized: "处理中…") : (mode == .register ? String(localized: "注册并进入空间") : String(localized: "登录")))
                                    .font(.subheadline.weight(.semibold))
                            }
                        }
                        .buttonStyle(OTPrimaryButtonStyle(shape: .rounded(14), height: 46, fullWidth: true))
                        .disabled(isSubmitting || email.trimmingCharacters(in: .whitespaces).isEmpty || password.isEmpty || (mode == .register && name.trimmingCharacters(in: .whitespaces).isEmpty))
                        .accessibilityIdentifier("auth.submitButton")
                        .padding(.top, 4)

                        if mode == .login && !appState.allowRegistration && inviteCode.isEmpty {
                            Text("当前站点仅限受邀注册，输入组织邀请码后可切换至注册。")
                                .font(.caption)
                                .foregroundStyle(OTTheme.inkTertiary)
                                .multilineTextAlignment(.center)
                        }
                    }
                    .otCard(padding: 18, cornerRadius: 22)

                    Spacer(minLength: 24)
                }
                .padding(.horizontal, 20)
                .frame(maxWidth: 440)
            }
        }
        .onAppear {
            if !appState.hasUsers {
                mode = .register
            }
            applyPendingInviteIfNeeded(appState.pendingInvite)
        }
        .onChange(of: appState.pendingInvite) { _, nextInvite in
            applyPendingInviteIfNeeded(nextInvite)
        }
    }

    private func applyPendingInviteIfNeeded(_ invite: PendingInviteLink?) {
        guard let invite, appliedInviteId != invite.id else { return }
        appliedInviteId = invite.id
        inviteCode = invite.code
        showLoginInviteField = true
        mode = .register
        scheduleInvitePreview(code: invite.code, immediate: true)
    }

    private func scheduleInvitePreview(code: String, immediate: Bool = false) {
        inviteCheckTask?.cancel()
        let cleaned = code.trimmingCharacters(in: .whitespacesAndNewlines)
        guard cleaned.count >= 4 else {
            invitePreview = nil
            invitePreviewError = nil
            isCheckingInvite = false
            return
        }
        isCheckingInvite = true
        invitePreviewError = nil
        inviteCheckTask = Task {
            if !immediate {
                try? await Task.sleep(for: .milliseconds(350))
            }
            guard !Task.isCancelled else { return }
            do {
                let preview = try await appState.api.previewInvite(code: cleaned)
                guard !Task.isCancelled else { return }
                invitePreview = preview
                invitePreviewError = nil
            } catch {
                guard !Task.isCancelled else { return }
                invitePreview = nil
                invitePreviewError = error.localizedDescription
            }
            isCheckingInvite = false
        }
    }

    private func submit() async {
        errorMessage = nil
        isSubmitting = true
        defer { isSubmitting = false }

        let trimmedEmail = email.trimmingCharacters(in: .whitespacesAndNewlines)
        let trimmedCode = inviteCode.trimmingCharacters(in: .whitespacesAndNewlines)

        do {
            if mode == .register {
                let res = try await appState.api.register(
                    email: trimmedEmail,
                    name: name.trimmingCharacters(in: .whitespacesAndNewlines),
                    password: password,
                    inviteCode: trimmedCode.isEmpty ? nil : trimmedCode
                )
                await appState.completeAuthentication(
                    user: res.user,
                    spaces: res.spaces,
                    token: res.token,
                    preferredSlug: res.defaultSpaceSlug
                )
            } else {
                let res = try await appState.api.login(email: trimmedEmail, password: password)
                if !trimmedCode.isEmpty, let token = res.token {
                    await appState.api.setToken(token)
                    if let joined = try? await appState.api.acceptInvite(code: trimmedCode) {
                        await appState.completeAuthentication(
                            user: res.user,
                            spaces: joined.spaces,
                            token: token,
                            preferredSlug: joined.spaceSlug
                        )
                        return
                    }
                }
                await appState.completeAuthentication(
                    user: res.user,
                    spaces: res.spaces,
                    token: res.token
                )
            }
        } catch {
            errorMessage = error.localizedDescription
        }
    }
}

private struct LabeledField<Content: View>: View {
    let title: String
    @ViewBuilder let content: Content

    var body: some View {
        VStack(alignment: .leading, spacing: 6) {
            Text(title)
                .font(.caption.weight(.medium))
                .foregroundStyle(OTTheme.inkSecondary)
            content
                .padding(.horizontal, 12)
                .padding(.vertical, 10)
                .background(OTTheme.background, in: RoundedRectangle(cornerRadius: 11, style: .continuous))
                .overlay(
                    RoundedRectangle(cornerRadius: 11, style: .continuous)
                        .strokeBorder(OTTheme.border, lineWidth: 1)
                )
        }
    }
}
