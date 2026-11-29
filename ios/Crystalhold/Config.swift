import Foundation

/// Ad unit ids for the iOS app. The values below are Google's public TEST ids;
/// replace them with the real iOS ad units from AdMob before the App Store release.
enum Config {
    static let rewardedUnit = "ca-app-pub-3940256099942544/1712485313"
    static let interstitialUnit = "ca-app-pub-3940256099942544/4411468910"

    /// Same product ids as on Google Play, created again in App Store Connect.
    static let nonConsumables = ["remove_ads", "hero_archer", "hero_ice", "hero_fire", "hero_thunder", "hero_laser",
                                 "hero_dragon", "hero_wolfm", "hero_hoop", "hero_goal", "heroes_pack"]
    static let gemPacks: [String: Int] = ["gems_s": 100, "gems_m": 300, "gems_l": 700, "gems_xl": 1600]
}
