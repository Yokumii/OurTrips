import SwiftUI

/// Liquid Glass Space Switcher pill used in the floating map header and navigation bars.
struct SpaceSwitcherMenu: View {
    @Environment(AppState.self) private var appState

    /// When rendered inside a `NavigationStack` `ToolbarItem`, iOS 26 already supplies a native
    /// Liquid Glass platter, so omit the extra custom glass capsule to avoid a double frame.
    var isInToolbar: Bool = false

    var body: some View {
        let personal = appState.spaces.filter { $0.type == .personal }
        let orgs = appState.spaces.filter { $0.type == .organization }
        let current = appState.currentSpace

        let menu = Menu {
            if !personal.isEmpty {
                Section("个人空间") {
                    ForEach(personal) { space in
                        Toggle(isOn: Binding(
                            get: { space.slug == current?.slug },
                            set: { _ in Task { await appState.selectSpace(slug: space.slug) } }
                        )) {
                            Label(space.name, systemImage: "person.fill")
                        }
                    }
                }
            }

            Section("组织空间（多人协作）") {
                if orgs.isEmpty {
                    Text("暂无组织，可在空间设置中新建")
                } else {
                    ForEach(orgs) { space in
                        Toggle(isOn: Binding(
                            get: { space.slug == current?.slug },
                            set: { _ in Task { await appState.selectSpace(slug: space.slug) } }
                        )) {
                            Label("\(space.name) (\(space.memberCount)人)", systemImage: "person.2.fill")
                        }
                    }
                }
            }

            Divider()

            Button {
                appState.openSpaceSettings(tab: .orgs)
            } label: {
                Label("新建组织空间", systemImage: "plus.circle")
            }

            Button {
                appState.openSpaceSettings(tab: .general)
            } label: {
                Label("空间设置与成员邀请", systemImage: "gearshape")
            }
        } label: {
            if isInToolbar {
                HStack(spacing: 6) {
                    Image(systemName: (current?.isOrganization ?? false) ? "person.2.fill" : "person.fill")
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(OTTheme.background)
                        .frame(width: 22, height: 22)
                        .background(OTTheme.ink, in: Circle())

                    Text(current?.name ?? String(localized: "旅行空间"))
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)
                        .truncationMode(.tail)

                    Image(systemName: "chevron.down")
                        .font(.system(size: 10.5, weight: .semibold))
                        .foregroundStyle(OTTheme.inkSecondary)
                }
            } else {
                HStack(spacing: 7) {
                    Image(systemName: (current?.isOrganization ?? false) ? "person.2.fill" : "person.fill")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(OTTheme.background)
                        .frame(width: 24, height: 24)
                        .background(OTTheme.ink, in: Circle())

                    Text(current?.name ?? String(localized: "旅行空间"))
                        .font(.subheadline.weight(.medium))
                        .foregroundStyle(OTTheme.ink)
                        .lineLimit(1)
                        .truncationMode(.tail)

                    Image(systemName: "chevron.down")
                        .font(.system(size: 11, weight: .semibold))
                        .foregroundStyle(OTTheme.inkSecondary)
                }
                .padding(.leading, 6)
                .padding(.trailing, 12)
                .frame(height: 38)
                .glassEffect(.regular.interactive(), in: .capsule)
            }
        }
        .accessibilityIdentifier("spaceSwitcher.menu")

        if isInToolbar {
            menu
        } else {
            menu.buttonStyle(.plain)
        }
    }
}

/// Compact user avatar glass menu for quick access to settings, new trip, and logout.
struct UserAvatarMenu: View {
    @Environment(AppState.self) private var appState
    @State private var loadedAvatar: UIImage?

    var body: some View {
        Menu {
            if let user = appState.user {
                Section("\(user.name) · \(user.email)") {
                    Button {
                        appState.tripEditorContext = TripEditorContext(editingTrip: nil)
                    } label: {
                        Label("创建新旅程", systemImage: "safari")
                    }
                    .disabled(!appState.isActiveSpaceReady)

                    Button {
                        appState.billEditorContext = BillEditorContext(defaultTripId: nil)
                    } label: {
                        Label("记一笔花销", systemImage: "yensign.circle")
                    }
                    .disabled(!appState.isActiveSpaceReady)

                    Button {
                        appState.openSpaceSettings(tab: .general)
                    } label: {
                        Label("空间与账号设置", systemImage: "gearshape")
                    }
                }

                Divider()

                Button(role: .destructive) {
                    Task { await appState.logout() }
                } label: {
                    Label("退出登录", systemImage: "rectangle.portrait.and.arrow.right")
                }
            }
        } label: {
            if let user = appState.user {
                let resolvedImage = loadedAvatar ?? AvatarImageLoader.cachedImage(for: user.email)
                if let resolvedImage {
                    Image(uiImage: resolvedImage)
                        .resizable()
                        .scaledToFill()
                        .frame(width: 38, height: 38)
                        .clipShape(Circle())
                        .shadow(color: .black.opacity(0.14), radius: 5, y: 2)
                } else {
                    let initial = String(user.name.trimmingCharacters(in: .whitespacesAndNewlines).prefix(1)).uppercased()
                    let avatarColor = Color(hexString: user.avatarColor, fallback: OTTheme.ink)
                    Text(initial.isEmpty ? "?" : initial)
                        .font(.system(size: 16, weight: .bold, design: .rounded))
                        .foregroundStyle(.white)
                        .frame(width: 38, height: 38)
                        .glassEffect(.regular.tint(avatarColor).interactive(), in: .circle)
                }
            }
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("userAvatar.menu")
        .task(id: appState.user?.email) {
            let email = appState.user?.email
            if let cached = AvatarImageLoader.cachedImage(for: email) {
                loadedAvatar = cached
                return
            }
            loadedAvatar = await AvatarImageLoader.shared.load(email: email)
        }
    }
}
