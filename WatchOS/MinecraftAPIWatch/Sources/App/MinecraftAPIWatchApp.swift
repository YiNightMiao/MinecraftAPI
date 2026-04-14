import SwiftUI

@main
struct MinecraftAPIWatchApp: App {
    @StateObject private var store = DashboardStore()
    @Environment(\.scenePhase) private var scenePhase

    var body: some Scene {
        WindowGroup {
            RootTabView()
                .environmentObject(store)
                .task {
                    await store.refreshIfPossible(force: false)
                    store.startPolling()
                }
                .onChange(of: scenePhase) { phase in
                    switch phase {
                    case .active:
                        store.startPolling()
                        Task {
                            await store.refreshIfPossible(force: false)
                        }
                    case .inactive, .background:
                        store.stopPolling()
                    @unknown default:
                        break
                    }
                }
        }
    }
}
