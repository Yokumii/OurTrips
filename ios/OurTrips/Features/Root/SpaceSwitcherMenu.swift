import SwiftUI

/// Liquid Glass Space Switcher pill used in the floating map header and navigation bars.
struct SpaceSwitcherMenu: View {
    @Environment(AppState.self) private var appState

    var body: some View {
        let personal = appState.spaces.filter { $0.type == .personal }
        let orgs = appState.spaces.filter { $0.type == .organization }
        let current = appState.currentSpace

        Menu {
            if !personal.isEmpty {
                Section("个人空间") {
                    ForEach(personal) { space in
                        Button {
                            Task { await appState.selectSpace(slug: space.slug) }
                        } label: {
                            HStack {
                                Label(space.name, systemImage: "person.fill")
                                if space.slug == current?.slug {
                                    Image(systemName: "checkmark")
                                }
                            }
                        }
                    }
                }
            }

            Section("组织空间（多人协作）") {
                if orgs.isEmpty {
                    Text("暂无组织，可在空间设置中新建")
                } else {
                    ForEach(orgs) { space in
                        Button {
                            Task { await appState.selectSpace(slug: space.slug) }
                        } label: {
                            HStack {
                                Label("\(space.name) (\(space.memberCount)人)", systemImage: "person.2.fill")
                                if space.slug == current?.slug {
                                    Image(systemName: "checkmark")
                                }
                            }
                        }
                    }
                }
            }

            Divider()

            Button {
                appState.showingSpaceSettings = true
            } label: {
                Label("空间设置与成员邀请", systemImage: "gearshape")
            }
        } label: {
            HStack(spacing: 7) {
                Image(systemName: (current?.isOrganization ?? false) ? "person.2.fill" : "person.fill")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(OTTheme.background)
                    .frame(width: 24, height: 24)
                    .background(OTTheme.ink, in: Circle())

                Text(current?.name ?? "旅行空间")
                    .font(.subheadline.weight(.medium))
                    .foregroundStyle(OTTheme.ink)
                    .lineLimit(1)

                Image(systemName: "chevron.down")
                    .font(.system(size: 11, weight: .semibold))
                    .foregroundStyle(OTTheme.inkSecondary)
            }
            .padding(.leading, 6)
            .padding(.trailing, 12)
            .frame(height: 38)
            .glassEffect(.regular.interactive(), in: .capsule)
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("spaceSwitcher.menu")
    }
}

/// Compact user avatar glass menu for quick access to settings, new trip, and logout.
struct UserAvatarMenu: View {
    @Environment(AppState.self) private var appState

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
                        appState.showingSpaceSettings = true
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
                AuthorAvatarView(name: user.name, hexColor: user.avatarColor, size: 36)
                    .padding(1)
                    .glassEffect(.regular.interactive(), in: .circle)
            }
        }
        .buttonStyle(.plain)
        .accessibilityIdentifier("userAvatar.menu")
    }
}
