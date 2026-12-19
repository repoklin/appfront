import SwiftUI

@main
struct iOSApp: App {
    init() {
        KriptaGoogleSignInBridge.shared.install()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}