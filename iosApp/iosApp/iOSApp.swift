import SwiftUI

@main
struct iOSApp: App {
    init() {
        SwiftMathBridge.register()
    }

    var body: some Scene {
        WindowGroup {
            ContentView()
        }
    }
}
