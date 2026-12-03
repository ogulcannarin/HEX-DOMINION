import SwiftUI
import UIKit
import Shared

/// Hosts the shared Compose game; all screens, rules and storage live in the Kotlin `shared` module.
struct GameView: UIViewControllerRepresentable {
    func makeUIViewController(context: Context) -> UIViewController {
        MainViewControllerKt.MainViewController()
    }

    func updateUIViewController(_ controller: UIViewController, context: Context) {}
}

@main
struct HexDominionApp: App {
    var body: some Scene {
        WindowGroup {
            // The game pads itself with safeDrawingPadding, so it may draw under the notch and home bar.
            GameView().ignoresSafeArea()
        }
    }
}
