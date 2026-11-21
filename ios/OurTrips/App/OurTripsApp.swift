import SwiftUI

@main
struct OurTripsApp: App {
    @State private var appState = AppState()

    init() {
        MapboxTravelMapView.configureLocalizationIfNeeded()
    }

    var body: some Scene {
        WindowGroup {
            RootContainerView()
                .environment(appState)
                .tint(OTTheme.accent)
                .task {
                    await appState.boot()
                }
        }
    }
}

private struct RootContainerView: View {
    @Environment(AppState.self) private var appState

    var body: some View {
        ZStack {
            if appState.isBooting {
                BootSplashView()
            } else if appState.user == nil {
                AuthGateView()
            } else {
                MainTabView()
            }

            if let toast = appState.toastMessage {
                VStack {
                    Text(toast)
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(OTTheme.ink)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .glassEffect(.regular, in: .capsule)
                        .shadow(color: .black.opacity(0.08), radius: 12, y: 4)
                        .padding(.top, 10)
                    Spacer()
                }
                .transition(.move(edge: .top).combined(with: .opacity))
                .zIndex(999)
                .allowsHitTesting(false)
            }
        }
        .animation(.spring(duration: 0.32), value: appState.toastMessage)
    }
}

private struct BootSplashView: View {
    var body: some View {
        ZStack {
            OTTheme.background.ignoresSafeArea()
            VStack(spacing: 14) {
                Image(systemName: "safari.fill")
                    .font(.system(size: 32, weight: .semibold))
                    .foregroundStyle(OTTheme.background)
                    .frame(width: 60, height: 60)
                    .background(OTTheme.ink, in: RoundedRectangle(cornerRadius: 16, style: .continuous))
                Text("OurTrips")
                    .font(.title3.weight(.semibold))
                    .foregroundStyle(OTTheme.ink)
                ProgressView()
                    .tint(OTTheme.inkSecondary)
                Text("正在同步旅行空间…")
                    .font(.footnote)
                    .foregroundStyle(OTTheme.inkTertiary)
            }
        }
    }
}
