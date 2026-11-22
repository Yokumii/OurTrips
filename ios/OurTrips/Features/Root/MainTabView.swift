import SwiftUI

/// Root iOS 26 Liquid Glass TabView shell:
/// 4 native tabs (地图 / 旅程 / 日历 / 回顾) with scroll-down minimization,
/// global editorial modals (Moment / Trip / Bill / Space Settings), and full-screen Lightbox.
struct MainTabView: View {
    @Environment(AppState.self) private var appState

    var body: some View {
        @Bindable var state = appState

        TabView(selection: $state.selectedTab) {
            Tab("地图", systemImage: "map.fill", value: MainTab.map) {
                MapTabView()
            }

            Tab("旅程", systemImage: "point.topleft.down.to.point.bottomright.curvepath", value: MainTab.trips) {
                TripsTabView()
            }

            Tab("日历", systemImage: "calendar", value: MainTab.calendar) {
                CalendarTabView()
            }

            Tab("回顾", systemImage: "sparkles", value: MainTab.review) {
                ReviewTabView()
            }
        }
        .tabBarMinimizeBehavior(.onScrollDown)
        // When MapTabView's detail sheet is presented, that sheet hosts these modals directly
        // so UIKit never drops nested presentations from an ancestor controller.
        .appGlobalModals(isActive: appState.mapSelection == nil)
    }
}

/// Shared modal presentation modifier attached to `MainTabView` (when no map detail sheet is open)
/// and to `MapTabView`'s detail sheet (when open) so editors and lightbox always present cleanly.
struct AppGlobalModalsModifier: ViewModifier {
    @Environment(AppState.self) private var appState
    let isActive: Bool

    func body(content: Content) -> some View {
        let momentBinding = Binding<MomentEditorContext?>(
            get: { isActive ? appState.momentEditorContext : nil },
            set: { newValue in
                if isActive {
                    appState.momentEditorContext = newValue
                }
            }
        )
        let tripBinding = Binding<TripEditorContext?>(
            get: { isActive ? appState.tripEditorContext : nil },
            set: { newValue in
                if isActive {
                    appState.tripEditorContext = newValue
                }
            }
        )
        let billBinding = Binding<BillEditorContext?>(
            get: { isActive ? appState.billEditorContext : nil },
            set: { newValue in
                if isActive {
                    appState.billEditorContext = newValue
                }
            }
        )
        let settingsBinding = Binding<Bool>(
            get: { isActive ? appState.showingSpaceSettings : false },
            set: { newValue in
                if isActive {
                    appState.showingSpaceSettings = newValue
                }
            }
        )
        let lightboxBinding = Binding<LightboxState?>(
            get: { isActive ? appState.lightbox : nil },
            set: { newValue in
                if isActive {
                    appState.lightbox = newValue
                }
            }
        )
        let incomingInviteBinding = Binding<PendingInviteLink?>(
            get: { isActive ? appState.incomingInviteSheet : nil },
            set: { newValue in
                if isActive {
                    appState.incomingInviteSheet = newValue
                }
            }
        )
        let videoExportBinding = Binding<TripVideoExportContext?>(
            get: { isActive ? appState.videoExportContext : nil },
            set: { newValue in
                if isActive {
                    appState.videoExportContext = newValue
                }
            }
        )

        content
            .sheet(item: momentBinding, onDismiss: {
                if isActive {
                    appState.handleMomentSheetDismissed()
                }
            }) { ctx in
                MomentEditorSheet(context: ctx)
            }
            .sheet(item: tripBinding) { ctx in
                TripEditorSheet(editingTrip: ctx.editingTrip)
            }
            .sheet(item: billBinding) { ctx in
                BillEditorSheet(defaultTripId: ctx.defaultTripId)
            }
            .sheet(isPresented: settingsBinding) {
                SpaceSettingsSheet(initialTab: appState.spaceSettingsInitialTab)
            }
            .sheet(item: incomingInviteBinding) { invite in
                InviteArrivalSheet(invite: invite)
                    .presentationDetents([.medium, .large])
                    .presentationDragIndicator(.visible)
                    .presentationCornerRadius(28)
            }
            .sheet(item: videoExportBinding) { ctx in
                if let trip = appState.tripsById[ctx.tripId] {
                    TripVideoExportSheet(trip: trip)
                        .presentationDragIndicator(.visible)
                        .presentationCornerRadius(28)
                }
            }
            .fullScreenCover(item: lightboxBinding) { lb in
                PhotoLightboxView(media: lb.media, initialIndex: lb.initialIndex)
            }
    }
}

extension View {
    func appGlobalModals(isActive: Bool) -> some View {
        modifier(AppGlobalModalsModifier(isActive: isActive))
    }
}
