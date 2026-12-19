import SwiftUI
import FirebaseAppCheck

@main
struct iOSApp: App {
    init() {
        // App Check provider factories must be installed before FirebaseApp.configure().
        AppCheck.setAppCheckProviderFactory(KriptaAppCheckProviderFactory())
        KriptaGoogleSignInBridge.shared.install()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}