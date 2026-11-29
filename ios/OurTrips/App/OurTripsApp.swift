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
                .onOpenURL { url in
                    appState.handleIncomingURL(url)
                }
                .onContinueUserActivity(NSUserActivityTypeBrowsingWeb) { userActivity in
                    if let url = userActivity.webpageURL {
                        appState.handleIncomingURL(url)
                    }
                }
                .task {
                    await appState.boot()
                }
        }
    }
}

private struct RootContainerView: View {
    @Environment(AppState.self) private var appState
    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @Environment(\.scenePhase) private var scenePhase

    /// Holds the cold-launch Orbit splash overlay long enough to complete one clean
    /// route-draw + orbital-turn beat, even when logged out or on instant cache loads.
    @State private var splashIntroCompleted = false
    @State private var dismissSplash = false
    @State private var presentedAutomaticRelease: AppRelease?

    private var isUITesting: Bool {
        #if DEBUG
            UITestSupport.isEnabled
        #else
            false
        #endif
    }

    private var shouldShowSplash: Bool {
        if isUITesting {
            return appState.isBooting
        }
        return !dismissSplash || appState.isBooting
    }

    private var canPresentUpdate: Bool {
        scenePhase == .active && !shouldShowSplash && appState.user != nil
            && appState.mapSelection == nil && !appState.showingMapSettings
            && !appState.showingSpaceSettings && appState.momentEditorContext == nil
            && appState.tripEditorContext == nil && appState.billEditorContext == nil
            && appState.videoExportContext == nil && appState.lightbox == nil
            && appState.incomingInviteSheet == nil && appState.playingTripId == nil
            && !appState.isPickingCoordinate
    }

    private func presentPendingUpdateIfReady() {
        guard canPresentUpdate, presentedAutomaticRelease == nil,
            let release = appState.updates.pendingAutomaticRelease
        else { return }
        appState.updates.pendingAutomaticRelease = nil
        presentedAutomaticRelease = release
    }

    var body: some View {
        ZStack {
            // Mount the destination screen underneath as soon as boot finishes
            // so the splash dissolves directly onto live content without flashing.
            if !appState.isBooting {
                if appState.user == nil {
                    AuthGateView()
                } else {
                    MainTabView()
                }
            }

            if shouldShowSplash {
                BootSplashView(showSyncCaption: splashIntroCompleted && appState.isBooting)
                    .transition(
                        .asymmetric(
                            insertion: .identity,
                            removal: .opacity.combined(with: .scale(scale: reduceMotion ? 1.0 : 1.04))
                        )
                    )
                    .zIndex(100)
            }

            if let toast = appState.toastMessage {
                VStack {
                    Text(toast)
                        .font(.footnote.weight(.medium))
                        .foregroundStyle(OTTheme.ink)
                        .multilineTextAlignment(.center)
                        .lineLimit(2)
                        .padding(.horizontal, 16)
                        .padding(.vertical, 10)
                        .glassEffect(.regular, in: .capsule)
                        .shadow(color: .black.opacity(0.08), radius: 12, y: 4)
                        .padding(.horizontal, 20)
                        .padding(.top, 10)
                    Spacer()
                }
                .transition(.move(edge: .top).combined(with: .opacity))
                .zIndex(999)
                .allowsHitTesting(false)
            }
        }
        .animation(.easeOut(duration: 0.36), value: shouldShowSplash)
        .animation(.spring(duration: 0.32), value: appState.toastMessage)
        .sheet(item: $presentedAutomaticRelease) { release in
            AppUpdateSheet(release: release)
        }
        .onChange(of: canPresentUpdate, initial: true) { _, _ in
            presentPendingUpdateIfReady()
        }
        .onChange(of: appState.updates.pendingAutomaticRelease?.id) { _, _ in
            presentPendingUpdateIfReady()
        }
        .task(id: shouldShowSplash) {
            guard !isUITesting, !shouldShowSplash else { return }
            await appState.updates.checkOnLaunch(origin: appState.serverOrigin)
        }
        .task {
            guard !isUITesting else {
                splashIntroCompleted = true
                dismissSplash = true
                return
            }
            // Let the signature Orbit route-trace + 360° turn play cleanly on launch
            let minSplashMs = reduceMotion ? 350 : 1220
            try? await Task.sleep(for: .milliseconds(minSplashMs))
            splashIntroCompleted = true
            if !appState.isBooting {
                withAnimation(.easeOut(duration: 0.36)) {
                    dismissSplash = true
                }
            }
        }
        .onChange(of: appState.isBooting) { _, booting in
            if !booting && splashIntroCompleted && !dismissSplash {
                withAnimation(.easeOut(duration: 0.36)) {
                    dismissSplash = true
                }
            }
        }
    }
}

private struct BootSplashView: View {
    var showSyncCaption: Bool = false

    @Environment(\.accessibilityReduceMotion) private var reduceMotion
    @State private var appeared = false

    var body: some View {
        ZStack {
            OTTheme.background.ignoresSafeArea()

            // Subtle warm atmospheric glows echoing AuthGate & AppIcon
            RadialGradient(
                colors: [Color(hex: 0x3B82F6, alpha: appeared ? 0.08 : 0.0), .clear],
                center: .topTrailing,
                startRadius: 20,
                endRadius: 340
            )
            .ignoresSafeArea()

            RadialGradient(
                colors: [Color(hex: 0x10B981, alpha: appeared ? 0.07 : 0.0), .clear],
                center: .bottomLeading,
                startRadius: 20,
                endRadius: 340
            )
            .ignoresSafeArea()

            VStack(spacing: 16) {
                BrandIconView(size: 82, style: .badge, animated: true, looping: true)
                    .shadow(color: .black.opacity(0.18), radius: 18, y: 8)
                    .scaleEffect(appeared || reduceMotion ? 1.0 : 0.88)
                    .opacity(appeared ? 1.0 : 0.0)

                VStack(spacing: 5) {
                    Text("OurTrips")
                        .font(.title2.weight(.semibold))
                        .tracking(-0.4)
                        .foregroundStyle(OTTheme.ink)

                    Text(showSyncCaption ? String(localized: "正在同步旅行空间…") : String(localized: "共享旅行地图"))
                        .font(.footnote)
                        .foregroundStyle(OTTheme.inkTertiary)
                        .contentTransition(.opacity)
                }
                .opacity(appeared ? 1.0 : 0.0)
                .offset(y: appeared || reduceMotion ? 0 : 8)
            }
        }
        .onAppear {
            if reduceMotion {
                appeared = true
            } else {
                withAnimation(.spring(response: 0.55, dampingFraction: 0.82)) {
                    appeared = true
                }
            }
        }
    }
}
