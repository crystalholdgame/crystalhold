import UIKit
import AVFoundation
import FirebaseCore
import FirebaseAppCheck

@main
final class AppDelegate: UIResponder, UIApplicationDelegate {
    var window: UIWindow?

    func application(_ application: UIApplication,
                     didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?) -> Bool {
        // Game sounds mix with the player's own music (Spotify etc.) instead of stopping it.
        try? AVAudioSession.sharedInstance().setCategory(.ambient, mode: .default, options: [.mixWithOthers])
        try? AVAudioSession.sharedInstance().setActive(true)

        // Firebase (ranking + analytics). App Check proves the requests come from the real app.
        if Bundle.main.path(forResource: "GoogleService-Info", ofType: "plist") != nil {
            AppCheck.setAppCheckProviderFactory(AppCheckFactory())
            FirebaseApp.configure()
        }

        let w = UIWindow(frame: UIScreen.main.bounds)
        w.backgroundColor = UIColor(red: 0x15 / 255, green: 0x10 / 255, blue: 0x0B / 255, alpha: 1)
        w.rootViewController = GameViewController()
        w.makeKeyAndVisible()
        window = w
        UIApplication.shared.isIdleTimerDisabled = true
        return true
    }
}

final class AppCheckFactory: NSObject, AppCheckProviderFactory {
    func createProvider(with app: FirebaseApp) -> AppCheckProvider? {
        return AppAttestProvider(app: app)
    }
}
