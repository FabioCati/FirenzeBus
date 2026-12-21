import SwiftUI
import Shared

@main
struct iOSApp: App {
    @State private var store: FirenzeBusStore

    init() {
        IosKoinProvider.shared.start()
        _store = State(initialValue: FirenzeBusStore())
    }

    var body: some Scene {
        WindowGroup {
            ContentView(store: store)
                .preferredColorScheme(store.preferredColorScheme)
        }
    }
}
